package com.example.waygobackend.controller;

import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.model.ServiceItem;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/services")
@CrossOrigin(origins = "*")
public class ServiceController {

    private final FirebaseService firebaseService;

    public ServiceController(FirebaseService firebaseService) {
        this.firebaseService = firebaseService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<ServiceItem>>> getServices(
            @RequestParam(required = false) String category,
            @RequestParam(required = false) String destinationId,
            @RequestParam(required = false) String keyword
    ) {
        List<ServiceItem> data = firebaseService.getServices(category, destinationId, keyword);
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách services thành công", true));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ServiceItem>> getServiceById(@PathVariable String id) {
        ServiceItem data = firebaseService.getServiceById(id);
        if (data == null) {
            return ResponseEntity.ok(new ApiResponse<>(null, "Không tìm thấy service", false));
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy thông tin service thành công", true));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<ServiceItem>> saveService(@RequestBody ServiceItem serviceItem) {
        ServiceItem saved = firebaseService.saveService(serviceItem);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Lưu service thành công", true));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ServiceItem>> updateService(
            @PathVariable String id,
            @RequestBody ServiceItem serviceItem
    ) {
        ServiceItem updated = firebaseService.updateService(id, serviceItem);
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật service thành công", true));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteService(@PathVariable String id) {
        firebaseService.deleteService(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa service thành công", true));
    }
}
