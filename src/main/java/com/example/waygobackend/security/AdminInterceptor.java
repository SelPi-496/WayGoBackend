package com.example.waygobackend.security;

import com.example.waygobackend.model.User;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpMethod;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * Chặn các request cần quyền admin: toàn bộ /api/admin/** (trừ login) và các thao tác
 * ghi (POST/PUT/DELETE) lên danh mục điểm đến, khách sạn, dịch vụ.
 */
@Component
public class AdminInterceptor implements HandlerInterceptor {

    public static final String ATTR_ADMIN = "waygo.admin";

    private final AdminAuthService authService;

    public AdminInterceptor(AdminAuthService authService) {
        this.authService = authService;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String method = request.getMethod();
        if (HttpMethod.OPTIONS.matches(method)) {
            return true;
        }
        String path = request.getRequestURI();
        if (path.equals("/api/admin/login")) {
            return true;
        }
        boolean adminPath = path.startsWith("/api/admin");
        boolean catalogWrite = !HttpMethod.GET.matches(method) && !HttpMethod.HEAD.matches(method)
                && (path.startsWith("/api/destinations") || path.startsWith("/api/hotels") || path.startsWith("/api/services"));
        if (!adminPath && !catalogWrite) {
            return true;
        }

        String header = request.getHeader("Authorization");
        String token = header != null && header.startsWith("Bearer ") ? header.substring(7).trim() : null;
        if (token == null || token.isEmpty()) {
            return reject(response, HttpServletResponse.SC_UNAUTHORIZED, "Thiếu token admin, vui lòng đăng nhập admin");
        }
        User admin = authService.authenticate(token);
        if (admin == null) {
            return reject(response, HttpServletResponse.SC_UNAUTHORIZED, "Token admin không hợp lệ hoặc đã hết hạn");
        }
        request.setAttribute(ATTR_ADMIN, admin);
        return true;
    }

    private boolean reject(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        String body = "{\"data\":null,\"message\":\"" + message + "\",\"success\":false}";
        response.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        return false;
    }
}
