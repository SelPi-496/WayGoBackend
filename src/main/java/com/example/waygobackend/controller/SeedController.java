package com.example.waygobackend.controller;

import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.security.UserAuthService;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@CrossOrigin(origins = "*")
public class SeedController {

    private final FirebaseService firebaseService;
    private final UserAuthService userAuthService;

    public SeedController(FirebaseService firebaseService, UserAuthService userAuthService) {
        this.firebaseService = firebaseService;
        this.userAuthService = userAuthService;
    }

    @RequestMapping(value = "/api/seed", method = {RequestMethod.GET, RequestMethod.POST})
    public ResponseEntity<ApiResponse<Map<String, Integer>>> seedData(
            @RequestParam(defaultValue = "false") boolean force
    ) {
        Map<String, Integer> result = firebaseService.seedAllData(force);
        userAuthService.ensureSeededUserCredentials(force);
        return ResponseEntity.ok(new ApiResponse<>(result, "Khởi tạo dữ liệu mẫu trên Firebase Firestore thành công", true));
    }
}
