# WayGoBackend

Backend REST API cho ứng dụng du lịch **WayGo**, xây dựng bằng **Java + Spring Boot 4.1.2** và lưu trữ dữ liệu trên **Firebase Cloud Firestore**.

Tài liệu này bao gồm cả **đặc tả Backend (phục vụ báo cáo)** và **hướng dẫn chi tiết để cập nhật & tích hợp `WayGoFrontend` (Android Kotlin)**.

---

## 1. Kiến trúc tổng thể & Base URL

```text
Android Client (WayGoFrontend: Room SQLite + Retrofit + Firebase Auth)
        │
        │  HTTP / JSON (REST API, port 8080)
        ▼
Spring Boot Backend (WayGoBackend)
        ├── Controller Layer (Destination, Trip, Booking, User, Hotel, Activity, Service, Review, Seed)
        ├── Service Layer    (FirebaseService + GeminiService [3 tính năng AI] + WriteBatch Seeder)
        └── Config Layer     (FirebaseConfig, FirebaseDataSeeder, GlobalExceptionHandler)
        │
        ├── Firebase Admin SDK ──► Cloud Firestore (8 Collections, 92 bản ghi mẫu)
        └── REST HTTPS         ──► Google Gemini API (gemini-3.5-flash-lite)
```

### Kết nối từ `WayGoFrontend` (`RetrofitClient.kt`)
- **Android Emulator:** `http://10.0.2.2:8080/api/` *(hiện đã cấu hình sẵn trong `RetrofitClient.kt`)*
- **Thiết bị Android thật (cùng Wi-Fi với máy chạy Backend):** `http://<IP_LAN_MAY_TINH>:8080/api/`
- **CORS:** Tất cả Controller đều bật `@CrossOrigin(origins = "*")`.

### Định dạng Response chuẩn (`ApiResponse<T>`)
Mọi API (kể cả khi phát sinh lỗi thông qua `GlobalExceptionHandler` hoặc khi không tìm thấy bản ghi) đều trả về HTTP `200 OK` với cấu trúc JSON đồng nhất để tương thích với `RemoteDataSource.kt` bên Android:

```json
{
  "data": { ... },
  "message": "Thông báo kết quả",
  "success": true
}
```

- Kotlin tương ứng (`data/model/ApiResponse.kt`):
  ```kotlin
  data class ApiResponse<T>(
      val data: T?,
      val message: String?,
      val success: Boolean
  )
  ```

---

## 2. Công nghệ & Cấu trúc thư mục Backend

- **Ngôn ngữ & Framework:** Java, Spring Boot `4.1.2` (`spring-boot-starter-webmvc`), Gradle
- **Cơ sở dữ liệu:** Firebase Cloud Firestore (`com.google.firebase:firebase-admin:9.2.0`)
- **Tiện ích:** Lombok, JUnit 5

```text
src/main/java/com/example/waygobackend/
├── WayGoBackendApplication.java
├── config/
│   ├── FirebaseConfig.java           # Khởi tạo FirebaseApp và Firestore bean
│   ├── FirebaseDataSeeder.java       # Tự động seed dữ liệu Firestore khi server khởi động
│   └── GlobalExceptionHandler.java   # Bắt lỗi tập trung trả về ApiResponse JSON
├── controller/
│   ├── DestinationController.java    # /api/destinations (+ /recommend)
│   ├── TripController.java           # /api/trips
│   ├── BookingController.java        # /api/bookings
│   ├── UserController.java           # /api/users (+ /login, /register, /favorites)
│   ├── HotelController.java          # /api/hotels
│   ├── ActivityController.java       # /api/activities
│   ├── ServiceController.java        # /api/services
│   ├── ReviewController.java         # /api/reviews
│   └── SeedController.java           # /api/seed
├── dto/
│   ├── LoginRequest.java
│   └── RegisterRequest.java
├── model/
│   ├── ApiResponse.java
│   ├── Destination.java
│   ├── Trip.java
│   ├── Booking.java
│   ├── User.java
│   ├── Hotel.java
│   ├── Activity.java
│   ├── ServiceItem.java
│   └── Review.java
└── service/
    ├── FirebaseService.java          # CRUD Firestore, Favorites & WriteBatch Seed Data
    └── GeminiService.java            # 3 tính năng Google Gemini AI: Gợi ý điểm đến, Sinh lịch trình ngày, Chat hỏi đáp du lịch
```

---

## 3. Đặc tả 8 Models (Java Backend ↔ Kotlin Android)

Tất cả các trường thời gian (`syncedAt`, `createdAt`) đều dùng kiểu `Long` (epoch milliseconds).

### 3.1. `Destination` (Collection: `destinations` — 8 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | Khóa chính (VD: `"danang"`, `"hoian"`, `"halong"`) |
| `firebaseId` | `String?` | Document ID trên Firestore |
| `name` | `String` | Tên điểm đến |
| `place` | `String` | Mô tả ngắn / vị trí |
| `rating` | `String` | Điểm đánh giá (VD: `"4.9"`) |
| `price` | `String` | Giá tham khảo (VD: `"1.290.000đ"`) |
| `match` | `String` | Độ phù hợp (VD: `"96%"`, được tính động khi gọi `/recommend`) |
| `reason` | `String` | Lý do gợi ý |
| `topLabel` | `String` | Nhãn nổi bật |
| `imageUrl` | `String?` | URL ảnh minh họa |
| `syncedAt` | `Long` | Thời điểm đồng bộ (ms) |
| `isDeleted` | `Boolean` | Cờ xóa mềm (`false`) |

### 3.2. `User` (Collection: `users` — 4 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | Khóa chính (ưu tiên dùng `firebaseUid`) |
| `firebaseUid` | `String?` | UID từ Firebase Authentication |
| `email` | `String` | Email người dùng |
| `displayName` | `String?` | Tên hiển thị |
| `photoUrl` | `String?` | Ảnh đại diện |
| `phone` | `String?` | **Thêm mới** — Số điện thoại |
| `savedDestinationIds` | `List<String>` | **Thêm mới** — Danh sách ID điểm đến đã thả tim |
| `savedHotelIds` | `List<String>` | **Thêm mới** — Danh sách ID khách sạn đã thả tim |
| `syncedAt` | `Long` | Thời điểm đồng bộ (ms) |
| `createdAt` | `Long` | Thời điểm tạo (ms) |

### 3.3. `Trip` (Collection: `trips` — 6 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | Khóa chính |
| `firebaseId` | `String?` | Document ID trên Firestore |
| `destinationId` | `String` | Tham chiếu `Destination.id` |
| `range` | `String` | Khoảng thời gian (VD: `"13–15 tháng 8"`) |
| `days` | `Int` / `Integer` | Số ngày |
| `status` | `String` | `"Sắp tới"`, `"Đang lên kế hoạch"`, `"Bản nháp"`, `"Đã hoàn thành"` |
| `userId` | `String?` | Tham chiếu `User.id` |
| `syncedAt` | `Long` | Thời điểm đồng bộ (ms) |
| `isDeleted` | `Boolean` | Cờ xóa mềm (`false`) |
| `createdAt` | `Long` | Thời điểm tạo (ms) |

### 3.4. `Booking` (Collection: `bookings` — 8 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | Khóa chính |
| `firebaseId` | `String?` | Document ID trên Firestore |
| `tripId` | `String` | Tham chiếu `Trip.id` |
| `service` | `String` | Tên dịch vụ (khách sạn, vé máy bay, tour, ẩm thực...) |
| `price` | `String` | Giá dịch vụ (VD: `"1.890.000đ"`) |
| `status` | `String` | `"Đã xác nhận"`, `"Đã thanh toán"`, `"Chờ xác nhận"`, `"Chờ thanh toán"` |
| `syncedAt` | `Long` | Thời điểm đồng bộ (ms) |
| `isDeleted` | `Boolean` | Cờ xóa mềm (`false`) |
| `createdAt` | `Long` | Thời điểm tạo (ms) |

### 3.5. `Hotel` (Collection: `hotels` — 9 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | `String` (VD: `"hotel_01"`) |
| `destinationId` | `String` | Tham chiếu `Destination.id` |
| `name` | `String` | Tên khách sạn |
| `area` | `String` | Khu vực / khoảng cách |
| `rating` | `String` | Điểm đánh giá |
| `reviews` | `String` | Số lượt đánh giá |
| `price` | `Long` | Giá hiện tại (VNĐ) |
| `oldPrice` | `Long` | Giá gốc trước giảm (VNĐ) |
| `badge` | `String` | Nhãn nổi bật |
| `amenity` | `String` | Tiện ích |
| `imageUrl` | `String?` | URL ảnh |
| `syncedAt` | `Long` | Thời điểm đồng bộ (ms) |

### 3.6. `Activity` (Collection: `activities` — 10 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | `String` (VD: `"act_01"`) |
| `destinationId` | `String` | Tham chiếu `Destination.id` |
| `day` | `Int` / `Integer` | Ngày thứ mấy trong lịch trình (`1..4`) |
| `time` | `String` | Giờ thực hiện (VD: `"08:00"`) |
| `title` | `String` | Tên hoạt động |
| `place` | `String` | Địa điểm |
| `cost` | `String` | Chi phí dự kiến |
| `syncedAt` | `Long` | Thời điểm đồng bộ (ms) |
| *(dotColor)* | `Int` *(chỉ local Android)* | Backend không trả field này — đặt mặc định `= 0` trong `Activity.kt` |

### 3.7. `ServiceItem` (Collection: `services` — 15 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | Khóa chính (VD: `"srv_01"`..`"srv_15"`) |
| `category` | `String` | `"Khách sạn"`, `"Vé máy bay"`, `"Tour"`, `"Ẩm thực"`, `"Trải nghiệm ẩn"` |
| `destinationId` | `String` | Tham chiếu `Destination.id` |
| `title` | `String` | Tên dịch vụ |
| `note` | `String` | Mô tả ngắn (giờ bay, thời lượng...) |
| `price` | `String` | Giá hiển thị (VD: `"1.290.000đ"`) |
| `rating` | `String` | Điểm đánh giá (VD: `"4.9"`) |
| `imageUrl` | `String?` | URL ảnh minh họa |
| `syncedAt` | `Long` | Thời điểm đồng bộ (ms) |

### 3.8. `Review` (Collection: `reviews` — 6 mẫu)
| Field | Kiểu Java / Kotlin | Ghi chú |
|---|---|---|
| `id` | `String` | Khóa chính (VD: `"rev_01"`..`"rev_06"`) |
| `destinationId` | `String` | Tham chiếu `Destination.id` |
| `userId` | `String` | Tham chiếu `User.id` |
| `authorName` | `String` | Tên người đánh giá (VD: `"Trần Minh Anh · Hà Nội"`) |
| `rating` | `String` | Số sao (VD: `"5.0"`) |
| `comment` | `String` | Nội dung đánh giá |
| `timeAgo` | `String` | Thời gian hiển thị (VD: `"2 tuần trước"`, mặc định `"Vừa xong"`) |
| `createdAt` | `Long` | Thời điểm tạo (ms) |

---

## 4. Chi tiết API Endpoints & Dữ liệu mẫu

### 4.1. Seed Data (`/api/seed`)
| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` / `POST` | `/api/seed` | Khởi tạo dữ liệu mẫu cho các collection còn trống |
| `GET` / `POST` | `/api/seed?force=true` | Xóa dữ liệu cũ và khôi phục lại toàn bộ **92 bản ghi mẫu chuẩn** (đầy đủ khách sạn & dịch vụ cho cả 8 điểm đến) |

**Response (`POST /api/seed?force=true`):**
```json
{
  "data": {
    "destinations": 8,
    "users": 5,
    "trips": 6,
    "bookings": 8,
    "hotels": 19,
    "activities": 10,
    "services": 30,
    "reviews": 6
  },
  "message": "Khởi tạo dữ liệu mẫu trên Firebase Firestore thành công",
  "success": true
}
```

### 4.2. Destinations (`/api/destinations`)
Danh sách ID mẫu: `danang`, `hoian`, `halong`, `dalat`, `phuquoc`, `sapa`, `nhatrang`, `hue`.

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/destinations` | Lấy tất cả điểm đến (lọc theo `?keyword=...` trên `name` hoặc `place`) |
| `GET` | `/api/destinations/recommend` | **AI Advisor:** Gợi ý & xếp hạng điểm đến theo `?budget=6&companion=Cặp đôi&moods=Biển,Ẩm thực&note=...` |
| `GET` | `/api/destinations/{id}` | Chi tiết điểm đến theo `id` |
| `POST` | `/api/destinations` | Tạo mới điểm đến |
| `PUT` | `/api/destinations/{id}` | Cập nhật điểm đến |
| `DELETE` | `/api/destinations/{id}` | Xóa điểm đến |

### 4.3. Trips (`/api/trips`)
Danh sách ID mẫu: `trip_01` → `trip_06`.

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/trips` | Lấy tất cả trips (hoặc lọc theo `?userId=user_01`) |
| `GET` | `/api/trips/{id}` | Lấy chi tiết 1 trip |
| `POST` | `/api/trips` | Tạo trip mới (giữ `id` nếu client truyền, hoặc tự sinh ID Firestore) |
| `PUT` | `/api/trips/{id}` | Cập nhật trip |
| `DELETE` | `/api/trips/{id}` | Xóa trip |

### 4.4. Bookings (`/api/bookings`)
Danh sách ID mẫu: `booking_01` → `booking_08`.

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/bookings` | Lấy tất cả bookings (hoặc lọc theo `?tripId=trip_01`) |
| `GET` | `/api/bookings/{id}` | Chi tiết 1 booking |
| `POST` | `/api/bookings` | Tạo booking mới |
| `PUT` | `/api/bookings/{id}` | Cập nhật booking (ví dụ đổi `status` sang `"Đã thanh toán"`) |
| `DELETE` | `/api/bookings/{id}` | Xóa booking |

### 4.5. Users & Favorites (`/api/users`)
Danh sách ID mẫu: `user_01` → `user_04`.

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/users` | Lấy danh sách toàn bộ người dùng |
| `GET` | `/api/users/{id}` | Lấy thông tin 1 user theo `id` |
| `POST` | `/api/users` | Lưu/đồng bộ user lên Firestore (tự giữ lại `phone` & danh sách yêu thích cũ nếu payload không gửi) |
| `PUT` | `/api/users/{id}` | Cập nhật hồ sơ user (`displayName`, `email`, `phone`, `photoUrl`...) |
| `POST` | `/api/users/login` | Đăng nhập kiểm tra mật khẩu **PBKDF2-SHA256** (`LoginRequest` → `{user, adminToken}`, sai mật khẩu trả `401`) |
| `POST` | `/api/users/register` | Đăng ký user mới (`RegisterRequest`, chặn trùng email trả `409`, băm mật khẩu lưu ở `user_credentials`) |
| `POST` | `/api/users/{id}/favorites/destinations/{destinationId}` | Toggle thả tim / bỏ lưu điểm đến |
| `POST` | `/api/users/{id}/favorites/hotels/{hotelId}` | Toggle thả tim / bỏ lưu khách sạn |
| `GET` | `/api/users/{id}/favorites/destinations` | Lấy danh sách `Destination` đã lưu của user |
| `POST` | `/api/users/chat` | **Gemini AI Chat:** Hỏi đáp trợ lý du lịch (`{"message": "..."}`) |
| `DELETE` | `/api/users/{id}` | Xóa user |

### 4.6. Hotels (`/api/hotels`) & Activities (`/api/activities`)
Danh sách ID mẫu: `hotel_01` → `hotel_09`, `act_01` → `act_10`.

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/hotels` | Lấy tất cả khách sạn (hoặc lọc `?destinationId=danang`) |
| `GET` | `/api/hotels/{id}` | Chi tiết 1 khách sạn theo `id` |
| `POST` | `/api/hotels` | Lưu khách sạn mới |
| `PUT` | `/api/hotels/{id}` | Cập nhật khách sạn |
| `DELETE` | `/api/hotels/{id}` | Xóa khách sạn |
| `GET` | `/api/activities` | Lấy tất cả hoạt động (lọc `?destinationId=danang&day=1`) |
| `GET` | `/api/activities/{id}` | Chi tiết 1 hoạt động theo `id` |
| `POST` | `/api/activities` | Lưu hoạt động mới |
| `POST` | `/api/activities/generate-ai` | **Gemini AI:** Tự động sinh 3 hoạt động cho ngày `?destinationId=...&day=1` và lưu Firestore |
| `PUT` | `/api/activities/{id}` | Cập nhật hoạt động |
| `DELETE` | `/api/activities/{id}` | Xóa hoạt động khỏi lịch trình |

### 4.7. Services (`/api/services`) & Reviews (`/api/reviews`)
Danh sách ID mẫu: `srv_01` → `srv_15`, `rev_01` → `rev_06`.

| Method | Endpoint | Mô tả |
|---|---|---|
| `GET` | `/api/services` | Lấy dịch vụ (lọc theo `?category=...&destinationId=...&keyword=...`) |
| `GET` | `/api/services/{id}` | Chi tiết 1 dịch vụ |
| `POST` | `/api/services` | Tạo dịch vụ mới |
| `PUT` | `/api/services/{id}` | Cập nhật dịch vụ |
| `DELETE` | `/api/services/{id}` | Xóa dịch vụ |
| `GET` | `/api/reviews` | Lấy đánh giá (lọc theo `?destinationId=...&userId=...`, sắp xếp mới nhất) |
| `POST` | `/api/reviews` | Gửi đánh giá mới |
| `DELETE` | `/api/reviews/{id}` | Xóa đánh giá |

---

## 5. Hướng dẫn tích hợp bên `WayGoFrontend` (Android Kotlin)

### Bước 1: Cập nhật & Tạo mới Models (`data/model/`)
- **`Hotel.kt`**: Đổi `id: Int` → `id: String`, thêm `destinationId: String = ""`, `syncedAt: Long = 0`.
- **`Activity.kt`**: Đổi `id: Int` → `id: String`, thêm `destinationId: String = ""`, `day: Int = 1`, `syncedAt: Long = 0`, `dotColor: Int = 0`.
- **`User.kt`**: Bổ sung `phone: String? = null`, `savedDestinationIds: List<String> = emptyList()`, `savedHotelIds: List<String> = emptyList()`.
- **`ServiceItem.kt`**: Bổ sung `id: String`, `category: String`, `destinationId: String`, `rating: String`, `syncedAt: Long = 0`.
- **Tạo mới `Review.kt`**:
  ```kotlin
  data class Review(
      val id: String = "",
      val destinationId: String,
      val userId: String,
      val authorName: String,
      val rating: String,
      val comment: String,
      val timeAgo: String = "Vừa xong",
      val createdAt: Long = System.currentTimeMillis()
  )
  ```

### Bước 2: Cập nhật `WaygoApi.kt` & `RemoteDataSource.kt`
Bổ sung đầy đủ các endpoints cho 9 controllers (`destinations` + `recommend`, `trips`, `bookings`, `users` + `login`/`register`/`favorites`, `hotels` CRUD, `activities` CRUD, `services` CRUD, `reviews` CRUD, `seed`).

### Bước 3: Đồng bộ trong `RepositoryImpl.kt` & UI
- Gọi `POST /api/users` ngay sau khi đăng nhập / đăng ký Firebase Auth thành công.
- Dùng `GET /api/destinations/recommend` cho AI Advisor (`TripPlannerFragment`).
- Dùng `GET /api/services?category=...&keyword=...` cho `ServiceFragment`, và gọi `POST /api/bookings` khi chọn dịch vụ / đặt phòng khách sạn.
- Dùng `GET /api/reviews` và `POST /api/reviews` cho đánh giá cộng đồng và đếm số lượng đánh giá trên Profile.
- Dùng `POST /api/users/{id}/favorites/...` cho nút thả tim và `GET /api/users/{id}/favorites/destinations` cho màn hình Địa điểm đã lưu.
- Dùng `PUT /api/users/{id}` cho màn hình Cài đặt tài khoản (`ProfileDetailFragment`).

---

## 6. Hướng dẫn cài đặt & chạy Backend

1. **Đặt file Firebase Admin SDK JSON** vào `src/main/resources/`, rồi copy `application.properties.example` thành `application.properties` (file này đã nằm trong `.gitignore`):
   ```properties
   spring.application.name=WayGoBackend
   server.port=8080
   firebase.credentials=classpath:waygo-9ff8d-firebase-adminsdk-fbsvc-5bd09fdac3.json
   firebase.auto-seed=true

   # Google Gemini AI Configuration
   gemini.api.key=${GEMINI_API_KEY:}
   gemini.api.model=gemini-3.5-flash-lite
   gemini.api.url=https://generativelanguage.googleapis.com/v1beta/models
   ```
2. **Cấu hình Google Gemini API Key (an toàn khi push lên GitHub):**
   - Mở `src/main/resources/application.properties` (đã nằm trong `.gitignore` nên không bị đẩy lên GitHub) và điền key vào dòng `gemini.api.key`:
     ```properties
     gemini.api.key=AIzaSy...
     ```
   - Hoặc truyền qua biến môi trường trước khi chạy server:
     ```bash
     export GEMINI_API_KEY="AIzaSy..."
     ```
   - Khi gọi 3 tính năng AI (`GET /api/destinations/recommend`, `POST /api/activities/generate-ai`, `POST /api/users/chat`), `GeminiService` sẽ gửi prompt tiếng Việt tới `gemini-3.5-flash-lite`, nhận kết quả và xử lý lưu/hiển thị. Nếu chưa gắn API key hoặc gặp lỗi mạng, hệ thống tự động chuyển sang cơ chế fallback để app luôn chạy ổn định khi demo.
3. **Khởi chạy server:**
   ```bash
   ./gradlew bootRun
   ```
   Server chạy tại `http://localhost:8080`.
4. **Kiểm tra nhanh dữ liệu mẫu bằng trình duyệt / curl:**
   - Xem điểm đến: `GET http://localhost:8080/api/destinations`
   - Test Gemini AI gợi ý: `GET "http://localhost:8080/api/destinations/recommend?budget=6&companion=C%E1%BA%B7p%20%C4%91%C3%B4i&moods=Bi%E1%BB%83n,%E1%BA%A8m%20th%E1%BB%B1c&note=y%C3%AAn%20t%C4%A9nh"`
   - Reset lại đủ 92 bản ghi mẫu: `POST http://localhost:8080/api/seed?force=true`
5. **Chạy unit test:**
   ```bash
   ./gradlew test
   ```

---

## 7. Kịch bản Demo Thuyết trình Báo cáo (7 bước)

1. **Chuẩn bị (Reset dữ liệu chuẩn):** Mở app → tab **Cá nhân → Cài đặt tài khoản** → bấm **"Khôi phục 92 bản ghi mẫu (Reset Demo)"** (hoặc gọi `POST /api/seed?force=true`). Khi đặt khách sạn/dịch vụ theo Kế hoạch (Trip) đã chọn và xóa kế hoạch qua `DELETE /api/trips/{id}`, các `bookings` gắn với `tripId` đó sẽ tự động được cascade-delete đồng bộ.
2. **Khám phá & Tìm kiếm:** Ở tab **Khám phá**, cho xem 8 điểm đến tải từ Firestore, thử tìm `"Đà Nẵng"` hoặc `"Phố cổ"`, bấm tim lưu địa điểm và mở chi tiết để xem/viết đánh giá cộng đồng (`/api/reviews`).
3. **Gemini AI Tư vấn điểm đến:** Bấm banner **"Tìm chuyến đi hợp mood"** → chọn ngày, người đi cùng, kéo ngân sách, nhập mong muốn → bấm **"Để Gemini tìm điểm đến"** để xem Top 3 điểm đến + lời giải thích do Gemini viết → bấm tạo kế hoạch (`POST /api/trips`).
4. **Gemini AI Tự sinh lịch trình & CRUD hoạt động:** Vào chuyến đi vừa tạo (hoặc chọn ngày trống), bấm **"✨ Nhờ Gemini AI tạo lịch trình ngày này"** (`POST /api/activities/generate-ai`) để AI tự tạo 3 hoạt động trong ngày, sau đó thử bấm nút `...` để **Sửa / Xóa** một hoạt động.
5. **Đặt Khách sạn & 5 Danh mục Dịch vụ:** Mở tab **Đặt chỗ** (hoặc 5 danh mục ở Khám phá), lọc khách sạn / tìm dịch vụ, bấm **"Đặt trước ngay"** (`POST /api/bookings`) và nhận mã đặt chỗ thật.
6. **Thanh toán / Hủy đơn đặt chỗ:** Ngay đầu tab **Đặt chỗ** (hoặc **Cá nhân → Đơn đặt chỗ của tôi**), chạm vào đơn vừa tạo để bấm **"Xác nhận thanh toán"** (`PUT /api/bookings/{id}`) hoặc **"Hủy đặt chỗ"** (`DELETE /api/bookings/{id}`).
7. **Đăng nhập, Chat Trợ lý Gemini AI & Tài khoản:** Trên màn hình **Đăng nhập/Đăng ký** ban đầu, thử nút điền nhanh tài khoản Demo (`khiem.nguyen@waygo.vn` / `WayGo@123` hoặc `admin@waygo.vn` / `Admin@123`), vào **Cá nhân → Trợ giúp & hỗ trợ → Bắt đầu trò chuyện** để hỏi đáp với Gemini AI, và thử cập nhật Số điện thoại trong **Cài đặt tài khoản** (`PUT /api/users/{id}`).

## 8. Chế độ Admin (quản trị) & Xác thực người dùng

Hệ thống hỗ trợ xác thực mật khẩu thật cho cả User và Admin.

### 8.1. Cách hoạt động
- User có trường `role` (`user` mặc định, `admin`). API công khai **không** thể tự nâng quyền: `role` chỉ đổi qua `PUT /api/admin/users/{id}/role`.
- Mật khẩu được băm **PBKDF2-SHA256** kèm salt ngẫu nhiên 16 byte và lưu ở collection riêng (`user_credentials` cho người dùng thường, `admin_credentials` cho admin), hoàn toàn tách biệt khỏi document `users` nên không lộ qua API.
- `POST /api/users/login` trả `{user, adminToken}` (nếu đăng nhập bằng tài khoản admin thì cấp luôn `adminToken`, sai email/mật khẩu trả `401`). `POST /api/users/register` kiểm tra định dạng, mật khẩu ≥ 6 ký tự (sai trả `400`) và chống trùng email (`409`).
- `POST /api/admin/login` trả về token dạng `payload.signature` (HMAC-SHA256, hết hạn sau `admin.token.ttl-hours`, mặc định 8 giờ).
- `AdminInterceptor` yêu cầu header `Authorization: Bearer <token>` cho:
  - toàn bộ `/api/admin/**` (trừ `/api/admin/login`);
  - các thao tác ghi (`POST`/`PUT`/`DELETE`) lên `/api/destinations`, `/api/hotels`, `/api/services`. Các `GET` vẫn mở cho app người dùng.
- Thiếu hoặc sai token trả `401`.

### 8.2. Cấu hình (`application.properties`, file này bị `.gitignore`)
```properties
admin.default-password=Admin@123
admin.token.secret=<chuỗi-ngẫu-nhiên-dài>
admin.token.ttl-hours=8
user.default-password=WayGo@123
```
- Tài khoản user mẫu (`user_01`..`user_04`, VD: `khiem.nguyen@waygo.vn`) dùng mật khẩu mặc định `WayGo@123` (tự khởi tạo khi server khởi động hoặc khi Reset Demo).
- Tài khoản admin mặc định: `admin@waygo.vn` (id `user_admin`), được tạo tự động khi backend khởi động nếu chưa có.
- Mật khẩu admin ban đầu lấy từ `admin.default-password` (`Admin@123`). **Hãy đổi cả mật khẩu và `admin.token.secret` khi triển khai thật.** Nếu để trống `admin.token.secret`, backend sinh khóa ngẫu nhiên (token mất hiệu lực khi khởi động lại).
- Khi thăng một user thành admin, user đó dùng mật khẩu mặc định admin hoặc mật khẩu `user_credentials` hiện có của mình.

### 8.3. API admin
| Method | Endpoint | Chức năng |
|---|---|---|
| `POST` | `/api/admin/login` | Đăng nhập admin `{email, password}` → `{token, userId, displayName}` |
| `GET` | `/api/admin/stats` | Thống kê: số lượng, doanh thu, đặt chỗ theo trạng thái, top điểm đến |
| `GET` | `/api/admin/bookings` | Tất cả đặt chỗ |
| `PUT` | `/api/admin/bookings/{id}/status` | Đổi trạng thái `{status}` |
| `GET` | `/api/admin/users` | Danh sách người dùng |
| `PUT` | `/api/admin/users/{id}/role` | Đổi vai trò `{role: "admin"\|"user"}` (không hạ admin cuối cùng) |
| `DELETE` | `/api/admin/users/{id}` | Xóa người dùng (không tự xóa mình, không xóa admin cuối cùng) |
| `POST`/`PUT`/`DELETE` | `/api/destinations`, `/api/hotels`, `/api/services` | CRUD danh mục (cần token admin) |

Thử nhanh:
```bash
TOKEN=$(curl -s -X POST localhost:8080/api/admin/login -H 'Content-Type: application/json' \
  -d '{"email":"admin@waygo.vn","password":"Admin@123"}' | python3 -c "import sys,json;print(json.load(sys.stdin)['data']['token'])")
curl -s localhost:8080/api/admin/stats -H "Authorization: Bearer $TOKEN"
```

> Lưu ý: cơ chế token tự xây dựng, băm PBKDF2 phù hợp đồ án demo. Triển khai thật nên dùng JWT chuẩn và HTTPS.
