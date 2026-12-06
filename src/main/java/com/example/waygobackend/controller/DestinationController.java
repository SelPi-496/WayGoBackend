package com.example.waygobackend.controller;

import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.model.Destination;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Locale;

@RestController
@RequestMapping("/api/destinations")
@CrossOrigin(origins = "*")
public class DestinationController {

    private final FirebaseService firebaseService;

    public DestinationController(FirebaseService firebaseService) {
        this.firebaseService = firebaseService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<Destination>>> getAll(@RequestParam(required = false) String keyword) {
        List<Destination> data = firebaseService.getAllDestinations();
        if (keyword != null && !keyword.isBlank()) {
            String query = keyword.trim().toLowerCase(Locale.ROOT);
            data = data.stream()
                    .filter(d -> containsIgnoreCase(d.getName(), query)
                            || containsIgnoreCase(d.getPlace(), query))
                    .toList();
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách destinations thành công", true));
    }

    @GetMapping("/recommend")
    public ResponseEntity<ApiResponse<List<Destination>>> recommend(
            @RequestParam(required = false) Integer budget,
            @RequestParam(required = false) String companion,
            @RequestParam(required = false) String moods,
            @RequestParam(required = false) String note
    ) {
        List<Destination> data = firebaseService.recommendDestinations(budget, companion, moods, note);
        return ResponseEntity.ok(new ApiResponse<>(data, "Gợi ý điểm đến thành công", true));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Destination>> getById(@PathVariable String id) {
        Destination data = firebaseService.getDestinationById(id);
        if (data == null) {
            return ResponseEntity.ok(new ApiResponse<>(null, "Không tìm thấy destination", false));
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy destination thành công", true));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Destination>> create(@RequestBody Destination destination) {
        Destination saved = firebaseService.saveDestination(destination);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Tạo destination thành công", true));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Destination>> update(@PathVariable String id, @RequestBody Destination destination) {
        destination.setId(id);
        Destination saved = firebaseService.saveDestination(destination);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Cập nhật destination thành công", true));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> delete(@PathVariable String id) {
        firebaseService.deleteDestination(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa destination thành công", true));
    }

    private boolean containsIgnoreCase(String source, String lowerQuery) {
        return source != null && source.toLowerCase(Locale.ROOT).contains(lowerQuery);
    }
}
