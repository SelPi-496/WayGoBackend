package com.example.waygobackend.controller;

import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.model.Hotel;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/hotels")
@CrossOrigin(origins = "*")
public class HotelController {

    private final FirebaseService firebaseService;

    public HotelController(FirebaseService firebaseService) {
        this.firebaseService = firebaseService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<Hotel>>> getHotels(@RequestParam(required = false) String destinationId) {
        List<Hotel> data;
        if (destinationId != null && !destinationId.isBlank()) {
            data = firebaseService.getHotelsByDestination(destinationId);
        } else {
            data = firebaseService.getAllHotels();
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách hotels thành công", true));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Hotel>> getHotelById(@PathVariable String id) {
        Hotel data = firebaseService.getHotelById(id);
        if (data == null) {
            return ResponseEntity.ok(new ApiResponse<>(null, "Không tìm thấy hotel", false));
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy thông tin hotel thành công", true));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Hotel>> saveHotel(@RequestBody Hotel hotel) {
        Hotel saved = firebaseService.saveHotel(hotel);
        return ResponseEntity.ok(new ApiResponse<>(saved, "Lưu thông tin hotel thành công", true));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Hotel>> updateHotel(@PathVariable String id, @RequestBody Hotel hotel) {
        Hotel updated = firebaseService.updateHotel(id, hotel);
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật hotel thành công", true));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteHotel(@PathVariable String id) {
        firebaseService.deleteHotel(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa hotel thành công", true));
    }
}
