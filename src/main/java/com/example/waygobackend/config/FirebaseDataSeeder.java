package com.example.waygobackend.config;

import com.example.waygobackend.security.UserAuthService;
import com.example.waygobackend.service.FirebaseService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class FirebaseDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(FirebaseDataSeeder.class);

    @Value("${firebase.auto-seed:true}")
    private boolean autoSeed;

    private final FirebaseService firebaseService;
    private final UserAuthService userAuthService;

    public FirebaseDataSeeder(FirebaseService firebaseService, UserAuthService userAuthService) {
        this.firebaseService = firebaseService;
        this.userAuthService = userAuthService;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!autoSeed) {
            return;
        }
        try {
            Map<String, Integer> counts = firebaseService.seedAllData(false);
            log.info("Firebase Firestore auto-seed hoàn tất (số document mỗi collection): {}", counts);
            firebaseService.ensureDefaultAdminUser();
            userAuthService.ensureSeededUserCredentials(false);
        } catch (Exception e) {
            log.warn("Không thể tự động seed dữ liệu Firebase Firestore khi khởi động: {}", e.getMessage());
        }
    }
}
