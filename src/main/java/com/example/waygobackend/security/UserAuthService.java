package com.example.waygobackend.security;

import com.example.waygobackend.dto.AuthResponse;
import com.example.waygobackend.model.User;
import com.example.waygobackend.service.FirebaseService;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;

/**
 * Xác thực tài khoản người dùng bằng PBKDF2-SHA256 lưu tại collection riêng user_credentials
 * (tách khỏi document users để không bao giờ lộ salt/hash ra API công khai).
 */
@Service
public class UserAuthService {

    private static final String COLLECTION = "user_credentials";
    private static final Set<String> SEEDED_USER_IDS = Set.of("user_01", "user_02", "user_03", "user_04");

    private final Firestore db;
    private final FirebaseService firebaseService;
    private final AdminAuthService adminAuthService;
    private final AdminTokenService tokenService;
    private final String defaultUserPassword;

    public UserAuthService(
            Firestore db,
            FirebaseService firebaseService,
            AdminAuthService adminAuthService,
            AdminTokenService tokenService,
            @Value("${user.default-password:WayGo@123}") String defaultUserPassword
    ) {
        this.db = db;
        this.firebaseService = firebaseService;
        this.adminAuthService = adminAuthService;
        this.tokenService = tokenService;
        this.defaultUserPassword = defaultUserPassword;
    }

    /** Lưu mật khẩu đã băm PBKDF2-SHA256 kèm salt ngẫu nhiên vào user_credentials. */
    public void setPassword(String userId, String rawPassword) {
        if (userId == null || userId.isBlank() || rawPassword == null || rawPassword.isBlank()) {
            throw new IllegalArgumentException("Thông tin mật khẩu không hợp lệ");
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String saltB64 = Base64.getEncoder().encodeToString(salt);
        Map<String, Object> data = new HashMap<>();
        data.put("salt", saltB64);
        data.put("hash", AdminAuthService.hash(rawPassword, saltB64));
        data.put("updatedAt", System.currentTimeMillis());
        try {
            db.collection(COLLECTION).document(userId).set(data).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi lưu mật khẩu người dùng: " + e.getMessage(), e);
        }
    }

    /** Khởi tạo mật khẩu mặc định cho các tài khoản mẫu và admin khi seed/khởi động. */
    public void ensureSeededUserCredentials(boolean force) {
        if (defaultUserPassword != null && !defaultUserPassword.isBlank()) {
            for (String id : SEEDED_USER_IDS) {
                if (force || loadCredentials(id) == null) {
                    setPassword(id, defaultUserPassword);
                }
            }
        }
        adminAuthService.ensureCredentials("user_admin", force);
    }

    /**
     * Kiểm tra email & mật khẩu thật.
     * Trả về AuthResponse (kèm adminToken nếu tài khoản có role=admin), hoặc null nếu sai thông tin.
     */
    public AuthResponse authenticate(String email, String password) {
        if (email == null || email.isBlank() || password == null || password.isBlank()) {
            return null;
        }
        User user = firebaseService.loginUser(email);
        if (user == null) {
            return null;
        }
        if ("admin".equals(user.getRole())) {
            String adminToken = adminAuthService.login(email, password);
            if (adminToken != null) {
                return new AuthResponse(user, adminToken);
            }
            Map<String, Object> userCreds = loadCredentials(user.getId());
            if (verifyCredentials(password, userCreds)) {
                return new AuthResponse(user, tokenService.issue(user.getId()));
            }
            return null;
        }

        Map<String, Object> creds = loadCredentials(user.getId());
        if (creds == null && SEEDED_USER_IDS.contains(user.getId())
                && defaultUserPassword != null && !defaultUserPassword.isBlank()) {
            setPassword(user.getId(), defaultUserPassword);
            creds = loadCredentials(user.getId());
        }
        if (!verifyCredentials(password, creds)) {
            return null;
        }
        return new AuthResponse(user, null);
    }

    /** Đăng ký tài khoản mới có kiểm tra hợp lệ & chống trùng email. */
    public AuthResponse register(String email, String password, String displayName) {
        if (email == null || email.isBlank() || !email.trim().contains("@")) {
            throw new IllegalArgumentException("Địa chỉ email không hợp lệ");
        }
        if (displayName == null || displayName.isBlank()) {
            throw new IllegalArgumentException("Họ và tên không được để trống");
        }
        if (password == null || password.length() < 6) {
            throw new IllegalArgumentException("Mật khẩu phải có ít nhất 6 ký tự");
        }
        User existing = firebaseService.loginUser(email);
        if (existing != null) {
            throw new IllegalStateException("Email này đã được đăng ký. Vui lòng đăng nhập.");
        }
        User created = firebaseService.registerUser(email.trim(), displayName.trim());
        setPassword(created.getId(), password);
        return new AuthResponse(created, null);
    }

    public void removeCredentials(String userId) {
        if (userId == null || userId.isBlank()) {
            return;
        }
        try {
            db.collection(COLLECTION).document(userId).delete().get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi xóa mật khẩu người dùng: " + e.getMessage(), e);
        }
    }

    private Map<String, Object> loadCredentials(String userId) {
        try {
            DocumentSnapshot doc = db.collection(COLLECTION).document(userId).get().get();
            return doc.exists() ? doc.getData() : null;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi đọc mật khẩu người dùng: " + e.getMessage(), e);
        }
    }

    private boolean verifyCredentials(String rawPassword, Map<String, Object> creds) {
        if (creds == null) {
            return false;
        }
        String salt = (String) creds.get("salt");
        String hash = (String) creds.get("hash");
        return salt != null && hash != null && AdminAuthService.matches(rawPassword, salt, hash);
    }
}
