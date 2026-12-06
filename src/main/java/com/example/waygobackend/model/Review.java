package com.example.waygobackend.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class Review {
    private String id;
    private String destinationId;
    private String userId;
    private String authorName;
    private String rating;
    private String comment;
    private String timeAgo;
    private Long createdAt;
}
