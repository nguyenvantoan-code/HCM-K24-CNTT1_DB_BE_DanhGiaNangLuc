package vn.rikkei.cinemabox;

import static org.hamcrest.Matchers.hasItem;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class Moc1Test {
    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Test
    void sqlInternVaFresherChayHopLe() throws Exception {
        for (String path : List.of(
                "sql/intern/i1_phim_tuoi_lon.sql",
                "sql/intern/i2_suat_phim_hanh_dong.sql",
                "sql/intern/i3_ve_ngay_05_12.sql",
                "sql/fresher/f2_doanh_thu_theo_ngay.sql",
                "sql/fresher/f3_phong_nhieu_suat.sql")) {
            String sql = Files.readString(Path.of(path));
            List<Map<String, Object>> rows = assertDoesNotThrow(() -> jdbcTemplate.queryForList(sql), path);
            assertFalse(rows.isEmpty(), "File " + path + " phải trả về dữ liệu trên data.sql");
        }
    }
    @Test
    void f1RefundsTaoBangVaChanDuLieuSai() throws Exception {
        jdbcTemplate.execute("DROP TABLE IF EXISTS refunds");
        String ddl = Files.readString(Path.of("sql/fresher/f1_refunds.sql"));
        jdbcTemplate.execute(ddl);

        jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (1, 50000, 'Bận việc')");
        String status = jdbcTemplate.queryForObject(
                "SELECT status FROM refunds WHERE booking_id = 1", String.class);
        org.junit.jupiter.api.Assertions.assertEquals("PENDING", status);

        assertThrows(DataAccessException.class, () ->
                jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (1, 50000, 'Lần 2')"));

        assertThrows(DataAccessException.class, () ->
                jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason) VALUES (2, 0, 'Lỗi tiền')"));
        assertThrows(DataAccessException.class, () ->
                jdbcTemplate.update("INSERT INTO refunds (booking_id, amount, reason, status) VALUES (2, 10000, 'Lỗi status', 'DONE')"));
    }
    @Test
    void apiShowtimesTheoPhim() throws Exception {
        mvc.perform(get("/api/movies/1/showtimes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").exists())
                .andExpect(jsonPath("$[0].roomName").exists())
                .andExpect(jsonPath("$[0].startTime").exists())
                .andExpect(jsonPath("$[0].price").exists())
                .andExpect(jsonPath("$[0].availableSeats").exists());
        mvc.perform(get("/api/movies/9999/showtimes"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").value("NOT_FOUND"));
    }
    @Test
    void apiKhachHangTaoXemVaPhanTrang() throws Exception {
        String body = """
                {
                  "fullName": "Nguyễn Văn Test",
                  "email": "test.moc1@example.com",
                  "phone": "0912345678"
                }
                """;
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.memberLevel").value("STANDARD"))
                .andExpect(jsonPath("$.email").value("test.moc1@example.com"));
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("CONFLICT"));
        String badBody = """
                {
                  "fullName": "   ",
                  "email": "khong-hop-le",
                  "phone": "0112345678"
                }
                """;
        mvc.perform(post("/api/customers")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(badBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("VALIDATION_FAILED"))
                .andExpect(jsonPath("$.details[*].field", hasItem("fullName")))
                .andExpect(jsonPath("$.details[*].field", hasItem("email")))
                .andExpect(jsonPath("$.details[*].field", hasItem("phone")));
        mvc.perform(get("/api/customers?memberLevel=GOLD"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(6));

        mvc.perform(get("/api/customers?page=-1"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));

        mvc.perform(get("/api/customers?memberLevel=VIP"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("BAD_REQUEST"));
    }
}
