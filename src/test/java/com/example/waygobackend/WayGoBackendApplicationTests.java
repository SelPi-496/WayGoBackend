package com.example.waygobackend;

import com.example.waygobackend.service.FirebaseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest
class WayGoBackendApplicationTests {

    @Autowired
    private FirebaseService firebaseService;

    @Test
    void contextLoads() {
        assertNotNull(firebaseService);
    }

}
