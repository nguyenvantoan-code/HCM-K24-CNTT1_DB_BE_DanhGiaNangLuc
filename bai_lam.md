# Bài làm CinemaBox – Database + Backend

Họ tên:Nguyễn Văn Toàn 
Mã sinh viên:N24DTCN085
Lớp:CNTT1

## Pha 1 (không dùng AI)

Tự đánh dấu phần đã xong trước mốc 1 (chỉ để GV tham khảo, không thay cho kết quả chấm):

- [ Hoàn thành ] I1  - [Hoàn thành ] I2  - [Hoàn thành ] I3  - [Hoàn thành ] Endpoint GET /api/movies/{id}/showtimes
- [ Hoàn thành] F1  - [Hoàn thành ] F2  - [ Hoàn thành] F3  - [Hoàn thành ] API khách hàng (tạo, xem, danh sách, validate, lỗi)

Ghi chú (nếu có):

## Pha 2 (được dùng AI)

### Cách bạn chống bán vượt số ghế khi nhiều người đặt cùng lúc

Em sử dụng khóa bi quan (`@Lock(LockModeType.PESSIMISTIC_WRITE)`) ở phương thức `ShowtimeRepository.findByIdForUpdate` kết hợp với `@Transactional` trong `BookingService.create`, cùng với ràng buộc `CHECK (available_seats >= 0)` ngay tại bảng `showtimes` trong `schema.sql`. Khi nhiều yêu cầu cùng đặt một suất chiếu, chỉ một giao dịch giữ khóa trên dòng `showtime` được phép đọc, kiểm tra `availableSeats >= quantity` và trừ ghế trước khi giao dịch kế tiếp vào xử lý. Cách này đã được kiểm chứng bằng test đa luồng `datVeDongThoiLanThanhToanLoi` trong `BookingTest.java` (10 luồng chạy đồng thời qua `ExecutorService` và `CountDownLatch`).

### Cách bạn hoàn tác khi thanh toán lỗi

Toàn bộ quy trình đặt vé trong `BookingService.create` chạy trong một `@Transactional`. Nếu `PaymentGateway.charge` ném `PaymentFailedException` (một `RuntimeException`), Spring tự động rollback toàn bộ giao dịch, khôi phục lại số ghế `available_seats` đã trừ và không lưu bản ghi `Booking` nào, đồng thời `GlobalExceptionHandler` bắt ngoại lệ này để trả về HTTP `402 PAYMENT_FAILED`.

### Test bạn đã viết (tên lớp, tên test, mỗi test kiểm tra điều gì)

- Lớp `Moc1Test`:
  - `sqlInternVaFresherChayHopLe`: chạy và kiểm tra các câu SQL `i1`, `i2`, `i3`, `f2`, `f3` trên H2.
  - `f1RefundsTaoBangVaChanDuLieuSai`: kiểm tra `f1_refunds.sql` tạo bảng và chặn trùng `booking_id`, `amount <= 0`, `status` sai.
  - `apiShowtimesTheoPhim`: kiểm tra `GET /api/movies/{id}/showtimes` trả về đúng 5 trường và `404 NOT_FOUND` khi phim không tồn tại.
  - `apiKhachHangTaoXemVaPhanTrang`: kiểm tra `POST /api/customers`, trùng email `409`, validation `400`, phân trang và lọc `memberLevel`.
- Lớp `BookingTest`:
  - `datVeThanhCongVaGiamGiaGold`: kiểm tra đặt vé `201`, giảm giá 5% làm tròn xuống cho khách `GOLD`, có `paymentRef` và trừ đúng ghế.
  - `datVeSaiDuLieuVaKhongDuGhe`: kiểm tra `quantity` ngoài `[1..5]` trả `400 VALIDATION_FAILED`, không đủ ghế trả `409 NOT_ENOUGH_SEATS`, ID không tồn tại trả `404 NOT_FOUND`.
  - `thanhToanBiTuChoiHoanTacDuLieu`: kiểm tra thanh toán vượt 1.000.000 trả `402 PAYMENT_FAILED`, hoàn tác nguyên vẹn `available_seats` và không lưu vé `CONFIRMED`.
  - `huyVeVaRangBuocDbGheKhongAm`: kiểm tra `POST /api/bookings/{id}/cancel` trả ghế và đổi trạng thái `CANCELLED`, huỷ lần 2 trả `409 INVALID_STATE`, và DB chặn `available_seats < 0`.
  - `datVeDongThoiLanThanhToanLoi`: kiểm tra 10 luồng đặt vé đồng thời (lẫn luồng lỗi thanh toán) đảm bảo không bán vượt ghế và tổng ghế khớp vé `CONFIRMED`.

### Nhật ký dùng AI

| # | Bạn hỏi AI điều gì | AI gợi ý gì | Bạn giữ / sửa / bỏ, vì sao |
|---|---|---|---|
| 1 | Cách cài đặt API đặt vé và xử lý chống bán vượt ghế đồng thời | Dùng `PESSIMISTIC_WRITE` trên `ShowtimeRepository.findByIdForUpdate` kết hợp `@Transactional` | Giữ nguyên vì `application.properties` đã cấu hình `LOCK_TIMEOUT=10000` phù hợp với H2; đã kiểm chứng bằng `BookingTest.datVeDongThoiLanThanhToanLoi` |
| 2 | Cách xử lý lỗi `PAYMENT_FAILED`, `NOT_ENOUGH_SEATS`, `INVALID_STATE` và hoàn tác khi thanh toán lỗi | Tạo custom `RuntimeException` và bắt trong `GlobalExceptionHandler` trả đúng mã HTTP 402/409; để `@Transactional` tự rollback khi ném `PaymentFailedException` | Giữ nguyên vì Spring tự rollback mọi `RuntimeException`, đã kiểm chứng bằng test `thanhToanBiTuChoiHoanTacDuLieu` |
| 3 | Cách viết test đồng thời và test huỷ vé cho `BookingController` | Dùng `ExecutorService`, `CountDownLatch` với `MockMvc` trong class `BookingTest` (không dùng `@Transactional` ở cấp class test) | Giữ và chỉnh số lượng luồng (8 hợp lệ + 2 lỗi thanh toán) để kiểm chứng cả trường hợp lẫn lỗi thanh toán trong cùng một kịch bản đồng thời; chạy `./gradlew.bat test` xanh |
