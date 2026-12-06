package com.example.waygobackend.controller;

import com.example.waygobackend.model.ApiResponse;
import com.example.waygobackend.model.Booking;
import com.example.waygobackend.service.FirebaseService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/bookings")
@CrossOrigin(origins = "*")
public class BookingController {

    private final FirebaseService firebaseService;

    public BookingController(FirebaseService firebaseService) {
        this.firebaseService = firebaseService;
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<Booking>>> getBookingsByTrip(@RequestParam(required = false) String tripId) {
        List<Booking> data;
        if (tripId != null && !tripId.isBlank()) {
            data = firebaseService.getBookingsByTrip(tripId);
        } else {
            data = firebaseService.getAllBookings();
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy danh sách bookings thành công", true));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<Booking>> getBookingById(@PathVariable String id) {
        Booking data = firebaseService.getBookingById(id);
        if (data == null) {
            return ResponseEntity.ok(new ApiResponse<>(null, "Không tìm thấy booking", false));
        }
        return ResponseEntity.ok(new ApiResponse<>(data, "Lấy booking thành công", true));
    }

    @PostMapping
    public ResponseEntity<ApiResponse<Booking>> createBooking(@RequestBody Booking booking) {
        String id = firebaseService.createBooking(booking);
        booking.setId(id);
        return ResponseEntity.ok(new ApiResponse<>(booking, "Tạo booking thành công", true));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<Booking>> updateBooking(@PathVariable String id, @RequestBody Booking booking) {
        Booking updated = firebaseService.updateBooking(id, booking);
        return ResponseEntity.ok(new ApiResponse<>(updated, "Cập nhật booking thành công", true));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<ApiResponse<Void>> deleteBooking(@PathVariable String id) {
        firebaseService.deleteBooking(id);
        return ResponseEntity.ok(new ApiResponse<>(null, "Xóa booking thành công", true));
    }
}
