package com.example.waygobackend.controller;

import com.example.waygobackend.dto.AuthResponse;
import com.example.waygobackend.dto.LoginRequest;
import com.example.waygobackend.dto.RegisterRequest;
import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.model.Destination;
import com.example.waygobackend.model.User;
import com.example.waygobackend.security.UserAuthService;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/users")
@CrossOrigin(origins = "*")
public class UserController {

    private final FirebaseService firebaseService;
    private final UserAuthService userAuthService;

    public UserController(FirebaseService firebaseService, UserAuthService userAuthService) {
        this.firebaseService = firebaseService;
        this.userAuthService = userAuthService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<User>>> getAllUsers() {
        List<User> data = firebaseService.getAllUsers();
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách users thành công", true));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<User>> getUserById(@PathVariable String id) {
        User data = firebaseService.getUserById(id);
        if (data == null) {
            return ResponseEntity.ok(new ApiResponse<>(null, "Không tìm thấy user", false));
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy thông tin user thành công", true));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<User>> saveUser(@RequestBody User user) {
        User saved = firebaseService.saveUser(user);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Lưu thông tin user thành công", true));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<User>> updateUser(@PathVariable String id, @RequestBody User user) {
        User updated = firebaseService.updateUser(id, user);
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật thông tin user thành công", true));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@RequestBody LoginRequest request) {
        if (request == null || request.getEmail() == null || request.getEmail().isBlank()
                || request.getPassword() == null || request.getPassword().isBlank()) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse<>(null, "Vui lòng nhập đầy đủ email và mật khẩu", false));
        }
        AuthResponse auth = userAuthService.authenticate(request.getEmail(), request.getPassword());
        if (auth == null) {
            return ResponseEntity.status(401)
                    .body(new ApiResponse<>(null, "Email hoặc mật khẩu không chính xác", false));
        }
        return ResponseEntity.ok(new ApiResponse<>(auth, "Đăng nhập thành công", true));
    }

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<AuthResponse>> register(@RequestBody RegisterRequest request) {
        if (request == null) {
            return ResponseEntity.badRequest()
                    .body(new ApiResponse<>(null, "Thiếu thông tin đăng ký", false));
        }
        try {
            AuthResponse auth = userAuthService.register(
                    request.getEmail(), request.getPassword(), request.getDisplayName());
            return ResponseEntity.ok(new ApiResponse<>(auth, "Đăng ký tài khoản thành công", true));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(new ApiResponse<>(null, e.getMessage(), false));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(new ApiResponse<>(null, e.getMessage(), false));
        }
    }

    @PostMapping("/{id}/favorites/destinations/{destinationId}")
    public ResponseEntity<ApiResponse<User>> toggleFavoriteDestination(
            @PathVariable String id,
            @PathVariable String destinationId
    ) {
        User updated = firebaseService.toggleFavoriteDestination(id, destinationId);
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật địa điểm yêu thích thành công", true));
    }

    @PostMapping("/{id}/favorites/hotels/{hotelId}")
    public ResponseEntity<ApiResponse<User>> toggleFavoriteHotel(
            @PathVariable String id,
            @PathVariable String hotelId
    ) {
        User updated = firebaseService.toggleFavoriteHotel(id, hotelId);
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật khách sạn yêu thích thành công", true));
    }

    @GetMapping("/{id}/favorites/destinations")
    public ResponseEntity<ApiResponse<List<Destination>>> getFavoriteDestinations(@PathVariable String id) {
        List<Destination> data = firebaseService.getFavoriteDestinations(id);
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách địa điểm yêu thích thành công", true));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteUser(@PathVariable String id) {
        firebaseService.deleteUser(id);
        userAuthService.removeCredentials(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa user thành công", true));
    }

    @PostMapping("/chat")
    public ResponseEntity<ApiResponse<String>> chatWithAi(@RequestBody java.util.Map<String, String> body) {
        String message = body != null ? body.get("message") : "";
        String reply = firebaseService.chatWithAi(message);
        return ResponseEntity.ok(new ApiResponse<>(reply, "Phản hồi từ WayGo Gemini AI", true));
    }
}
