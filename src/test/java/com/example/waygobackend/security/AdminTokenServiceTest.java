package com.example.waygobackend.security;

import com.example.waygobackend.controller.AdminController;
import com.example.waygobackend.dto.AuthResponse;
import com.example.waygobackend.model.User;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class AdminTokenServiceTest {

    private final AdminTokenService service = new AdminTokenService("test-secret", 8);

    @Test
    void validTokenReturnsUserId() {
        String token = service.issue("user_admin");
        assertEquals("user_admin", service.verify(token));
    }

    @Test
    void tamperedTokenIsRejected() {
        String token = service.issue("user_admin");
        String tampered = token.substring(0, token.length() - 2) + "xx";
        assertNull(service.verify(tampered));
        assertNull(service.verify("garbage"));
        assertNull(service.verify(null));
    }

    @Test
    void expiredTokenIsRejected() {
        String expired = service.issue("user_admin", System.currentTimeMillis() - 1000);
        assertNull(service.verify(expired));
    }

    @Test
    void tokenSignedWithOtherSecretIsRejected() {
        String token = new AdminTokenService("other-secret", 8).issue("user_admin");
        assertNull(service.verify(token));
    }

    @Test
    void passwordHashMatchesOnlyCorrectPassword() {
        String salt = java.util.Base64.getEncoder().encodeToString(new byte[]{1, 2, 3, 4, 5, 6, 7, 8});
        String hash = AdminAuthService.hash("Admin@123", salt);
        assertTrue(AdminAuthService.matches("Admin@123", salt, hash));
        assertFalse(AdminAuthService.matches("sai-mat-khau", salt, hash));
    }

    @Test
    void parseMoneyHandlesVietnameseFormat() {
        assertEquals(3780000L, AdminController.parseMoney("3.780.000đ"));
        assertEquals(0L, AdminController.parseMoney(null));
        assertEquals(0L, AdminController.parseMoney("miễn phí"));
    }

    @Test
    void userPasswordHashAndAuthResponseWorkCorrectly() {
        String salt1 = java.util.Base64.getEncoder().encodeToString(new byte[]{10, 20, 30, 40, 50, 60, 70, 80});
        String salt2 = java.util.Base64.getEncoder().encodeToString(new byte[]{11, 22, 33, 44, 55, 66, 77, 88});
        String hash1 = AdminAuthService.hash("WayGo@123", salt1);
        String hash2 = AdminAuthService.hash("WayGo@123", salt2);

        assertNotEquals(hash1, hash2);
        assertTrue(AdminAuthService.matches("WayGo@123", salt1, hash1));
        assertFalse(AdminAuthService.matches("wrong-pass", salt1, hash1));

        User admin = new User();
        admin.setId("user_admin");
        admin.setRole("admin");
        AuthResponse response = new AuthResponse(admin, "tok.sig");
        assertEquals("user_admin", response.getUser().getId());
        assertEquals("tok.sig", response.getAdminToken());
    }
}
