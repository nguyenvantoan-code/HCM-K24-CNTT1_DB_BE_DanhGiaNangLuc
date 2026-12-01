package vn.rikkei.cinemabox;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import vn.rikkei.cinemabox.booking.Booking;
import vn.rikkei.cinemabox.booking.BookingRepository;
import vn.rikkei.cinemabox.customer.Customer;
import vn.rikkei.cinemabox.customer.CustomerRepository;
import vn.rikkei.cinemabox.movie.Movie;
import vn.rikkei.cinemabox.movie.MovieRepository;
import vn.rikkei.cinemabox.showtime.Room;
import vn.rikkei.cinemabox.showtime.RoomRepository;
import vn.rikkei.cinemabox.showtime.Showtime;
import vn.rikkei.cinemabox.showtime.ShowtimeRepository;

@SpringBootTest
@AutoConfigureMockMvc
class BookingTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private MovieRepository movieRepository;

    @Autowired
    private RoomRepository roomRepository;

    @Autowired
    private ShowtimeRepository showtimeRepository;

    @Autowired
    private BookingRepository bookingRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Customer taoKhach(String email, String level) {
        Customer c = new Customer();
        c.setFullName("Khách Test");
        c.setEmail(email);
        c.setMemberLevel(level);
        return customerRepository.save(c);
    }

    private Showtime taoSuatChieu(long price, int availableSeats) {
        Movie movie = movieRepository.findById(1L).orElseThrow();
        Room room = roomRepository.findById(1L).orElseThrow();
        Showtime s = new Showtime();
        s.setMovie(movie);
        s.setRoom(room);
        s.setStartTime(LocalDateTime.of(2026, 12, 20, 19, 0));
        s.setPrice(price);
        s.setAvailableSeats(availableSeats);
        return showtimeRepository.save(s);
    }

    @Test
    void datVeThanhCongVaGiamGiaGold() throws Exception {
        Customer gold = taoKhach("gold." + System.nanoTime() + "@example.com", "GOLD");
        Showtime showtime = taoSuatChieu(101_000L, 10);

        String body = """
                { "customerId": %d, "showtimeId": %d, "quantity": 2 }
                """.formatted(gold.getId(), showtime.getId());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(191_900))
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.paymentRef").isNotEmpty());

        Showtime sauDat = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(8, sauDat.getAvailableSeats());
    }

    @Test
    void datVeSaiDuLieuVaKhongDuGhe() throws Exception {
        Customer c = taoKhach("std." + System.nanoTime() + "@example.com", "STANDARD");
        Showtime showtime = taoSuatChieu(100_000L, 2);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 6 }
                                """.formatted(c.getId(), showtime.getId())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"));

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 3 }
                                """.formatted(c.getId(), showtime.getId())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("NOT_ENOUGH_SEATS"));

        assertEquals(2, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": 999999, "showtimeId": %d, "quantity": 1 }
                                """.formatted(showtime.getId())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }

    @Test
    void thanhToanBiTuChoiHoanTacDuLieu() throws Exception {
        Customer c = taoKhach("failpay." + System.nanoTime() + "@example.com", "STANDARD");
        Showtime showtime = taoSuatChieu(300_000L, 10);

        mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 4 }
                                """.formatted(c.getId(), showtime.getId())))
                .andExpect(status().isPaymentRequired())
                .andExpect(jsonPath("$.error").value("PAYMENT_FAILED"));

        Showtime sauLoi = showtimeRepository.findById(showtime.getId()).orElseThrow();
        assertEquals(10, sauLoi.getAvailableSeats());

        long soVeConfirmed = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(showtime.getId()) && "CONFIRMED".equals(b.getStatus()))
                .count();
        assertEquals(0, soVeConfirmed);
    }

    @Test
    void huyVeVaRangBuocDbGheKhongAm() throws Exception {
        Customer c = taoKhach("cancel." + System.nanoTime() + "@example.com", "STANDARD");
        Showtime showtime = taoSuatChieu(100_000L, 6);

        MvcResult res = mvc.perform(post("/api/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "customerId": %d, "showtimeId": %d, "quantity": 2 }
                                """.formatted(c.getId(), showtime.getId())))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(res.getResponse().getContentAsString());
        long bookingId = json.get("id").asLong();
        assertEquals(4, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        assertEquals(6, showtimeRepository.findById(showtime.getId()).orElseThrow().getAvailableSeats());

        mvc.perform(post("/api/bookings/" + bookingId + "/cancel"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("INVALID_STATE"));

        assertThrows(DataAccessException.class, () ->
                jdbcTemplate.update("UPDATE showtimes SET available_seats = -1 WHERE id = ?", showtime.getId()));
    }

    @Test
    void datVeDongThoiLanThanhToanLoi() throws Exception {
        Customer c = taoKhach("concurrent." + System.nanoTime() + "@example.com", "STANDARD");
        int gheBanDau = 5;
        Showtime showtime = taoSuatChieu(400_000L, gheBanDau);

        int totalThreads = 10;
        ExecutorService pool = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(totalThreads);
        List<Integer> statusCodes = Collections.synchronizedList(new ArrayList<>());

        for (int i = 0; i < totalThreads; i++) {
            int qty = (i < 8) ? 1 : 3;
            pool.submit(() -> {
                ready.countDown();
                try {
                    start.await();
                    MvcResult r = mvc.perform(post("/api/bookings")
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .content("""
                                            { "customerId": %d, "showtimeId": %d, "quantity": %d }
                                            """.formatted(c.getId(), showtime.getId(), qty)))
                            .andReturn();
                    statusCodes.add(r.getResponse().getStatus());
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    done.countDown();
                }
            });
        }

        assertTrue(ready.await(5, TimeUnit.SECONDS));
        start.countDown();
        assertTrue(done.await(15, TimeUnit.SECONDS));
        pool.shutdown();

        Showtime sauCung = showtimeRepository.findById(showtime.getId()).orElseThrow();
        List<Booking> veConfirmed = bookingRepository.findAll().stream()
                .filter(b -> b.getShowtime().getId().equals(showtime.getId()) && "CONFIRMED".equals(b.getStatus()))
                .toList();

        int tongVeDaBan = veConfirmed.stream().mapToInt(Booking::getQuantity).sum();
        assertTrue(sauCung.getAvailableSeats() >= 0, "available_seats không bao giờ âm");
        assertEquals(gheBanDau, sauCung.getAvailableSeats() + tongVeDaBan,
                "Ghế ban đầu phải bằng ghế còn lại + tổng vé CONFIRMED");
        assertEquals(5, tongVeDaBan, "Với 8 luồng hợp lệ 1 vé vào suất 5 ghế, phải bán đủ 5 vé");
        for (Booking b : veConfirmed) {
            assertNotNull(b.getPaymentRef());
        }
        assertTrue(statusCodes.stream().allMatch(s -> s == 201 || s == 409 || s == 402));
    }
}
