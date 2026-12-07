package com.example.waygobackend.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Tạo và kiểm tra token admin đơn giản: base64url(userId|hạn) + "." + base64url(HMAC-SHA256).
 * Dùng cho đồ án demo, không thay thế JWT chuẩn production.
 */
@Service
public class AdminTokenService {

    private final byte[] secret;
    private final long ttlMillis;

    public AdminTokenService(
            @Value("${admin.token.secret:}") String configuredSecret,
            @Value("${admin.token.ttl-hours:8}") long ttlHours
    ) {
        if (configuredSecret == null || configuredSecret.isBlank()) {
            // Không cấu hình khóa: sinh ngẫu nhiên, token sẽ mất hiệu lực khi khởi động lại backend
            byte[] random = new byte[32];
            new SecureRandom().nextBytes(random);
            this.secret = random;
        } else {
            this.secret = configuredSecret.getBytes(StandardCharsets.UTF_8);
        }
        this.ttlMillis = ttlHours * 60 * 60 * 1000;
    }

    public String issue(String userId) {
        return issue(userId, System.currentTimeMillis() + ttlMillis);
    }

    String issue(String userId, long expiresAtMillis) {
        String payload = b64(userId + "|" + expiresAtMillis);
        return payload + "." + sign(payload);
    }

    /** Trả về userId nếu token hợp lệ và chưa hết hạn, ngược lại trả null. */
    public String verify(String token) {
        if (token == null) {
            return null;
        }
        int dot = token.indexOf('.');
        if (dot <= 0 || dot == token.length() - 1) {
            return null;
        }
        String payload = token.substring(0, dot);
        String signature = token.substring(dot + 1);
        boolean ok = MessageDigest.isEqual(
                sign(payload).getBytes(StandardCharsets.UTF_8),
                signature.getBytes(StandardCharsets.UTF_8)
        );
        if (!ok) {
            return null;
        }
        try {
            String decoded = new String(Base64.getUrlDecoder().decode(payload), StandardCharsets.UTF_8);
            int sep = decoded.lastIndexOf('|');
            if (sep <= 0) {
                return null;
            }
            long exp = Long.parseLong(decoded.substring(sep + 1));
            if (System.currentTimeMillis() > exp) {
                return null;
            }
            return decoded.substring(0, sep);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private String sign(String payload) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            return Base64.getUrlEncoder().withoutPadding()
                    .encodeToString(mac.doFinal(payload.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException("Không thể ký token admin", e);
        }
    }

    private static String b64(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(value.getBytes(StandardCharsets.UTF_8));
    }
}
