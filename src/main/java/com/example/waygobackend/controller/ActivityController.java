package com.example.waygobackend.controller;

import com.example.waygobackend.model.Activity;
import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/activities")
@CrossOrigin(origins = "*")
public class ActivityController {

    private final FirebaseService firebaseService;

    public ActivityController(FirebaseService firebaseService) {
        this.firebaseService = firebaseService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<Activity>>> getActivities(
            @RequestParam(required = false) String tripId,
            @RequestParam(required = false) String destinationId,
            @RequestParam(required = false) Integer day
    ) {
        List<Activity> data;
        if ((tripId != null && !tripId.isBlank())
                || (destinationId != null && !destinationId.isBlank())
                || day != null) {
            data = firebaseService.getActivities(tripId, destinationId, day);
        } else {
            data = firebaseService.getAllActivities();
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách activities thành công", true));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Activity>> getActivityById(@PathVariable String id) {
        Activity data = firebaseService.getActivityById(id);
        if (data == null) {
            return ResponseEntity.ok(new ApiResponse<>(null, "Không tìm thấy activity", false));
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy thông tin activity thành công", true));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Activity>> saveActivity(@RequestBody Activity activity) {
        Activity saved = firebaseService.saveActivity(activity);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Lưu activity thành công", true));
    }

    @PostMapping("/generate-ai")
    public ResponseEntity<ApiResponse<List<Activity>>> generateAiActivities(
            @RequestParam(required = false) String tripId,
            @RequestParam String destinationId,
            @RequestParam(defaultValue = "1") Integer day
    ) {
        List<Activity> data = firebaseService.generateAiActivities(tripId, destinationId, day);
        return ResponseEntity.ok(new ApiResponse<>(data, "Gemini AI đã tạo lịch trình hoạt động thành công", true));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Activity>> updateActivity(@PathVariable String id, @RequestBody Activity activity) {
        Activity updated = firebaseService.updateActivity(id, activity);
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật activity thành công", true));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteActivity(@PathVariable String id) {
        firebaseService.deleteActivity(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa activity thành công", true));
    }
}
