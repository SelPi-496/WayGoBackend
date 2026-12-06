package com.example.waygobackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Activity {
    private String id;
    private String destinationId;
    private Integer day;
    private String time;
    private String title;
    private String place;
    private String cost;
    private Long syncedAt;
}
