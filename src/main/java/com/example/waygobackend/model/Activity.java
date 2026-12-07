package com.example.waygobackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Activity {
    private String id;
    private String tripId;
    private String destinationId;
    private Integer day;
    private String time;
    private String title;
    private String place;
    private String cost;
    private Long syncedAt;

    public Activity(String id, String destinationId, Integer day, String time, String title, String place, String cost, Long syncedAt) {
        this(id, null, destinationId, day, time, title, place, cost, syncedAt);
    }
}
