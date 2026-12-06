package com.example.waygobackend.config;

import com.example.waygobackend.model.ApiResponse;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiResponse<Void>> handleException(Exception e) {
        String message = e.getMessage() != null ? e.getMessage() : "Lỗi hệ thống";
        return ResponseEntity.ok(new ApiResponse<>(null, message, false));
    }
}
