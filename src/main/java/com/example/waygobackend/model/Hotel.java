package com.example.waygobackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Hotel {
    private String id;
    private String destinationId;
    private String name;
    private String area;
    private String rating;
    private String reviews;
    private Long price;
    private Long oldPrice;
    private String badge;
    private String amenity;
    private String imageUrl;
    private Long syncedAt;
}
