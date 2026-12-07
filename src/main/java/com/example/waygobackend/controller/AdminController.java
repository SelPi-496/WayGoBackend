package com.example.waygobackend.controller;

import com.example.waygobackend.dto.AdminLoginRequest;
import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.model.Booking;
import com.example.waygobackend.model.Destination;
import com.example.waygobackend.model.User;
import com.example.waygobackend.security.AdminAuthService;
import com.example.waygobackend.security.AdminInterceptor;
import com.example.waygobackend.security.UserAuthService;
import com.example.waygobackend.service.FirebaseService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/admin")
@CrossOrigin(origins = "*")
public class AdminController {

    static final Set<String> REVENUE_STATUSES = Set.of("Đã thanh toán", "Đã hoàn thành");
    static final Set<String> BOOKING_STATUSES = Set.of(
            "Chờ xác nhận", "Chờ thanh toán", "Đã xác nhận", "Đã thanh toán", "Đã hoàn thành", "Đã hủy");

    private final FirebaseService firebaseService;
    private final AdminAuthService authService;
    private final UserAuthService userAuthService;

    public AdminController(
            FirebaseService firebaseService,
            AdminAuthService authService,
            UserAuthService userAuthService
    ) {
        this.firebaseService = firebaseService;
        this.authService = authService;
        this.userAuthService = userAuthService;
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<Map<String, Object>>> login(@RequestBody AdminLoginRequest request) {
        String token = authService.login(request.getEmail(), request.getPassword());
        if (token == null) {
            return ResponseEntity.status(401)
                    .body(new ApiResponse<>(null, "Sai email, mật khẩu hoặc tài khoản không có quyền admin", false));
        }
        User admin = firebaseService.loginUser(request.getEmail());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("token", token);
        data.put("userId", admin != null ? admin.getId() : null);
        data.put("displayName", admin != null ? admin.getDisplayName() : null);
        return ResponseEntity.ok(new ApiResponse<>(data, "Đăng nhập admin thành công", true));
    }

    @GetMapping("/stats")
    public ResponseEntity<ApiResponse<Map<String, Object>>> stats() {
        List<Booking> bookings = activeBookings();
        List<User> users = firebaseService.getAllUsers();

        long revenue = 0;
        Map<String, Integer> byStatus = new LinkedHashMap<>();
        for (Booking b : bookings) {
            String status = b.getStatus() != null ? b.getStatus() : "Không rõ";
            byStatus.merge(status, 1, Integer::sum);
            if (REVENUE_STATUSES.contains(status)) {
                revenue += parseMoney(b.getPrice());
            }
        }

        Map<String, Integer> saveCount = new LinkedHashMap<>();
        for (User u : users) {
            if (u.getSavedDestinationIds() != null) {
                for (String id : u.getSavedDestinationIds()) {
                    saveCount.merge(id, 1, Integer::sum);
                }
            }
        }
        List<Map<String, Object>> top = new ArrayList<>();
        saveCount.entrySet().stream()
                .sorted(Map.Entry.<String, Integer>comparingByValue(Comparator.reverseOrder()))
                .limit(3)
                .forEach(e -> {
                    Destination d = firebaseService.getDestinationById(e.getKey());
                    Map<String, Object> row = new LinkedHashMap<>();
                    row.put("id", e.getKey());
                    row.put("name", d != null ? d.getName() : e.getKey());
                    row.put("saves", e.getValue());
                    top.add(row);
                });

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("destinations", firebaseService.getAllDestinations().size());
        data.put("hotels", firebaseService.getAllHotels().size());
        data.put("services", firebaseService.getAllServices().size());
        data.put("users", users.size());
        data.put("bookings", bookings.size());
        data.put("revenue", revenue);
        data.put("bookingsByStatus", byStatus);
        data.put("topDestinations", top);
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy thống kê thành công", true));
    }

    @GetMapping("/bookings")
    public ResponseEntity<ApiResponse<List<Booking>>> bookings() {
        return ResponseEntity.ok(new ApiResponse<>(activeBookings(), "Lấy danh sách đặt chỗ thành công", true));
    }

    @PutMapping("/bookings/{id}/status")
    public ResponseEntity<ApiResponse<Booking>> updateBookingStatus(
            @PathVariable String id,
            @RequestBody Map<String, String> body
    ) {
        String status = body.get("status");
        if (status == null || !BOOKING_STATUSES.contains(status)) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse<>(null, "Trạng thái không hợp lệ", false));
        }
        Booking booking = firebaseService.getBookingById(id);
        if (booking == null) {
            return ResponseEntity.status(404).body(new ApiResponse<>(null, "Không tìm thấy đặt chỗ", false));
        }
        booking.setStatus(status);
        Booking saved = firebaseService.updateBooking(id, booking);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Cập nhật trạng thái đặt chỗ thành công", true));
    }

    @GetMapping("/users")
    public ResponseEntity<ApiResponse<List<User>>> users() {
        return ResponseEntity.ok(new ApiResponse<>(firebaseService.getAllUsers(), "Lấy danh sách người dùng thành công", true));
    }

    @PutMapping("/users/{id}/role")
    public ResponseEntity<ApiResponse<User>> setRole(
            @PathVariable String id,
            @RequestBody Map<String, String> body,
            HttpServletRequest request
    ) {
        String role = "admin".equalsIgnoreCase(body.get("role")) ? "admin" : "user";
        User target = firebaseService.getUserById(id);
        if (target == null) {
            return ResponseEntity.status(404).body(new ApiResponse<>(null, "Không tìm thấy người dùng", false));
        }
        if ("user".equals(role) && "admin".equals(target.getRole()) && adminCount() <= 1) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse<>(null, "Không thể hạ quyền admin cuối cùng", false));
        }
        User updated = firebaseService.setUserRole(id, role);
        if ("admin".equals(role)) {
            authService.ensureCredentials(id);
        } else {
            authService.removeCredentials(id);
        }
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật vai trò thành công", true));
    }

    @DeleteMapping("/users/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteUser(@PathVariable String id, HttpServletRequest request) {
        User self = (User) request.getAttribute(AdminInterceptor.ATTR_ADMIN);
        if (self != null && id.equals(self.getId())) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse<>(null, "Không thể tự xóa tài khoản đang đăng nhập", false));
        }
        User target = firebaseService.getUserById(id);
        if (target != null && "admin".equals(target.getRole()) && adminCount() <= 1) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse<>(null, "Không thể xóa admin cuối cùng", false));
        }
        firebaseService.deleteUser(id);
        authService.removeCredentials(id);
        userAuthService.removeCredentials(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa người dùng thành công", true));
    }

    private List<Booking> activeBookings() {
        return firebaseService.getAllBookings().stream()
                .filter(b -> !Boolean.TRUE.equals(b.getIsDeleted()))
                .toList();
    }

    private long adminCount() {
        return firebaseService.getAllUsers().stream().filter(u -> "admin".equals(u.getRole())).count();
    }

    public static long parseMoney(String price) {
        if (price == null) {
            return 0;
        }
        String digits = price.replaceAll("[^0-9]", "");
        if (digits.isEmpty() || digits.length() > 15) {
            return 0;
        }
        return Long.parseLong(digits);
    }
}
