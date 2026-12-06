package com.example.waygobackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class ServiceItem {
    private String id;
    private String category;
    private String destinationId;
    private String title;
    private String note;
    private String price;
    private String rating;
    private String imageUrl;
    private Long syncedAt;
}
