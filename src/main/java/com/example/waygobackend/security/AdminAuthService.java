package com.example.waygobackend.security;

import com.example.waygobackend.model.User;
import com.example.waygobackend.service.FirebaseService;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutionException;

/**
 * Đăng nhập admin: mật khẩu được băm PBKDF2 và lưu ở collection riêng admin_credentials
 * (không nằm trong document user nên không bao giờ lộ qua API người dùng).
 */
@Service
public class AdminAuthService {

    private static final String COLLECTION = "admin_credentials";
    private static final String DEFAULT_ADMIN_ID = "user_admin";

    private final Firestore db;
    private final FirebaseService firebaseService;
    private final AdminTokenService tokenService;
    private final String defaultPassword;

    public AdminAuthService(
            Firestore db,
            FirebaseService firebaseService,
            AdminTokenService tokenService,
            @Value("${admin.default-password:}") String defaultPassword
    ) {
        this.db = db;
        this.firebaseService = firebaseService;
        this.tokenService = tokenService;
        this.defaultPassword = defaultPassword;
    }

    /** Trả về token nếu đúng email + mật khẩu của một tài khoản có role admin, ngược lại null. */
    public String login(String email, String password) {
        if (email == null || password == null || password.isBlank()) {
            return null;
        }
        User user = firebaseService.loginUser(email);
        if (user == null || !"admin".equals(user.getRole())) {
            return null;
        }
        Map<String, Object> credentials = loadCredentials(user.getId());
        if (credentials == null && DEFAULT_ADMIN_ID.equals(user.getId())) {
            ensureCredentials(user.getId());
            credentials = loadCredentials(user.getId());
        }
        if (credentials == null) {
            return null;
        }
        String salt = (String) credentials.get("salt");
        String hash = (String) credentials.get("hash");
        if (salt == null || hash == null || !matches(password, salt, hash)) {
            return null;
        }
        return tokenService.issue(user.getId());
    }

    /** Kiểm tra token còn hiệu lực và tài khoản vẫn là admin. */
    public User authenticate(String token) {
        String userId = tokenService.verify(token);
        if (userId == null) {
            return null;
        }
        User user = firebaseService.getUserById(userId);
        return user != null && "admin".equals(user.getRole()) ? user : null;
    }

    /** Tạo mật khẩu mặc định cho admin nếu chưa có (dùng khi seed hoặc khi thăng quyền user). */
    public void ensureCredentials(String userId) {
        ensureCredentials(userId, false);
    }

    /** Tạo (hoặc ghi đè khi force=true) mật khẩu mặc định cho admin. */
    public void ensureCredentials(String userId, boolean force) {
        if (defaultPassword == null || defaultPassword.isBlank()) {
            return;
        }
        if (!force && loadCredentials(userId) != null) {
            return;
        }
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        String saltB64 = Base64.getEncoder().encodeToString(salt);
        Map<String, Object> data = new HashMap<>();
        data.put("salt", saltB64);
        data.put("hash", hash(defaultPassword, saltB64));
        try {
            db.collection(COLLECTION).document(userId).set(data).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi tạo mật khẩu admin: " + e.getMessage(), e);
        }
    }

    public void removeCredentials(String userId) {
        try {
            db.collection(COLLECTION).document(userId).delete().get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi xóa mật khẩu admin: " + e.getMessage(), e);
        }
    }

    private Map<String, Object> loadCredentials(String userId) {
        try {
            DocumentSnapshot doc = db.collection(COLLECTION).document(userId).get().get();
            return doc.exists() ? doc.getData() : null;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi đọc mật khẩu admin: " + e.getMessage(), e);
        }
    }

    static boolean matches(String password, String saltB64, String expectedHash) {
        return MessageDigest.isEqual(
                hash(password, saltB64).getBytes(StandardCharsets.UTF_8),
                expectedHash.getBytes(StandardCharsets.UTF_8)
        );
    }

    static String hash(String password, String saltB64) {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), Base64.getDecoder().decode(saltB64), 65536, 256);
            byte[] bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
            return Base64.getEncoder().encodeToString(bytes);
        } catch (Exception e) {
            throw new IllegalStateException("Không thể băm mật khẩu", e);
        }
    }
}
