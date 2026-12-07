package com.example.waygobackend.dto;

import com.example.waygobackend.model.User;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Kết quả trả về khi đăng nhập hoặc đăng ký user thành công.
 * Nếu tài khoản có vai trò admin, adminToken sẽ được cấp sẵn để dùng ngay các API /api/admin/**.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AuthResponse {
    private User user;
    private String adminToken;
}
