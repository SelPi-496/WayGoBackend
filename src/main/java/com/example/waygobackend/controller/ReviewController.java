package com.example.waygobackend.controller;

import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.model.Review;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/reviews")
@CrossOrigin(origins = "*")
public class ReviewController {

    private final FirebaseService firebaseService;

    public ReviewController(FirebaseService firebaseService) {
        this.firebaseService = firebaseService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<Review>>> getReviews(
            @RequestParam(required = false) String destinationId,
            @RequestParam(required = false) String userId
    ) {
        List<Review> data = firebaseService.getReviews(destinationId, userId);
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách reviews thành công", true));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Review>> saveReview(@RequestBody Review review) {
        Review saved = firebaseService.saveReview(review);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Lưu review thành công", true));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteReview(@PathVariable String id) {
        firebaseService.deleteReview(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa review thành công", true));
    }
}
