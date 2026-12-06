package com.example.waygobackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.ArrayList;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class User {
    private String id;
    private String firebaseUid;
    private String email;
    private String displayName;
    private String photoUrl;
    private String phone;
    private List<String> savedDestinationIds = new ArrayList<>();
    private List<String> savedHotelIds = new ArrayList<>();
    private Long syncedAt;
    private Long createdAt;

    public User(String id, String firebaseUid, String email, String displayName, String photoUrl, Long syncedAt, Long createdAt) {
        this.id = id;
        this.firebaseUid = firebaseUid;
        this.email = email;
        this.displayName = displayName;
        this.photoUrl = photoUrl;
        this.syncedAt = syncedAt;
        this.createdAt = createdAt;
    }
}
