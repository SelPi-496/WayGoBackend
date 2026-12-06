package com.example.waygobackend.controller;

import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class SeedController {

    private final FirebaseService firebaseService;

    public SeedController(FirebaseService firebaseService) {
        this.firebaseService = firebaseService;
    }

    @RequestMapping(value = "/api/seed", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<ApiResponse<Map<String, Integer>>> seedData(
            @RequestParam(defaultValue = "false") boolean force
    ) {
        Map<String, Integer> result = firebaseService.seedAllData(force);
        return ResponseEntity.ok(new ApiResponse<>(result, "Khởi tạo dữ liệu mẫu trên Firebase Firestore thành công", true));
    }
}
