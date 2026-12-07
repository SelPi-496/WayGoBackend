package com.example.waygobackend.service;

import com.example.waygobackend.model.Activity;
import com.example.waygobackend.model.Booking;
import com.example.waygobackend.model.Destination;
import com.example.waygobackend.model.Hotel;
import com.example.waygobackend.model.Review;
import com.example.waygobackend.model.ServiceItem;
import com.example.waygobackend.model.Trip;
import com.example.waygobackend.model.User;
import com.google.cloud.firestore.DocumentReference;
import com.google.cloud.firestore.DocumentSnapshot;
import com.google.cloud.firestore.Firestore;
import com.google.cloud.firestore.Query;
import com.google.cloud.firestore.QueryDocumentSnapshot;
import com.google.cloud.firestore.QuerySnapshot;
import com.google.cloud.firestore.WriteBatch;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;

@Service
public class FirebaseService {

    private final Firestore db;
    private final GeminiService geminiService;

    public FirebaseService(Firestore db, GeminiService geminiService) {
        this.db = db;
        this.geminiService = geminiService;
    }

    private static final String COLLECTION_USERS = "users";
    private static final String COLLECTION_TRIPS = "trips";
    private static final String COLLECTION_BOOKINGS = "bookings";
    private static final String COLLECTION_DESTINATIONS = "destinations";
    private static final String COLLECTION_HOTELS = "hotels";
    private static final String COLLECTION_ACTIVITIES = "activities";
    private static final String COLLECTION_SERVICES = "services";
    private static final String COLLECTION_REVIEWS = "reviews";

    // ========== Batch Seeding ==========

    /**
     * Khởi tạo dữ liệu mẫu cho 8 collections trên Cloud Firestore bằng WriteBatch.
     * Nếu force = true, xóa dữ liệu cũ và ghi lại toàn bộ bộ dữ liệu chuẩn.
     */
    public Map<String, Integer> seedAllData(boolean force) {
        try {
            Map<String, Integer> summary = new LinkedHashMap<>();
            summary.put(COLLECTION_DESTINATIONS, seedIfNeeded(COLLECTION_DESTINATIONS, force, this::defaultDestinations, Destination::getId));
            summary.put(COLLECTION_USERS, seedIfNeeded(COLLECTION_USERS, force, this::defaultUsers, User::getId));
            summary.put(COLLECTION_TRIPS, seedIfNeeded(COLLECTION_TRIPS, force, this::defaultTrips, Trip::getId));
            summary.put(COLLECTION_BOOKINGS, seedIfNeeded(COLLECTION_BOOKINGS, force, this::defaultBookings, Booking::getId));
            summary.put(COLLECTION_HOTELS, seedIfNeeded(COLLECTION_HOTELS, force, this::defaultHotels, Hotel::getId));
            summary.put(COLLECTION_ACTIVITIES, seedIfNeeded(COLLECTION_ACTIVITIES, force, this::defaultActivities, Activity::getId));
            summary.put(COLLECTION_SERVICES, seedIfNeeded(COLLECTION_SERVICES, force, this::defaultServices, ServiceItem::getId));
            summary.put(COLLECTION_REVIEWS, seedIfNeeded(COLLECTION_REVIEWS, force, this::defaultReviews, Review::getId));
            return summary;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi khởi tạo dữ liệu mẫu trên Firestore: " + e.getMessage(), e);
        }
    }

    private <T> int seedIfNeeded(
            String collection,
            boolean force,
            Supplier<List<T>> dataSupplier,
            Function<T, String> idExtractor
    ) throws InterruptedException, ExecutionException {
        if (force) {
            clearCollection(collection);
        } else {
            QuerySnapshot existing = db.collection(collection).get().get();
            if (!existing.isEmpty()) {
                return existing.size();
            }
        }
        List<T> items = dataSupplier.get();
        batchWrite(collection, items, idExtractor);
        return items.size();
    }

    private void clearCollection(String collection) throws InterruptedException, ExecutionException {
        List<QueryDocumentSnapshot> docs = db.collection(collection).get().get().getDocuments();
        if (docs.isEmpty()) {
            return;
        }
        WriteBatch batch = db.batch();
        for (QueryDocumentSnapshot doc : docs) {
            batch.delete(doc.getReference());
        }
        batch.commit().get();
    }

    private <T> List<T> batchWrite(String collection, List<T> items, Function<T, String> idExtractor)
            throws InterruptedException, ExecutionException {
        WriteBatch batch = db.batch();
        for (T item : items) {
            DocumentReference ref = db.collection(collection).document(idExtractor.apply(item));
            batch.set(ref, item);
        }
        batch.commit().get();
        return new ArrayList<>(items);
    }

    // ========== Destinations ==========

    public List<Destination> getAllDestinations() {
        List<Destination> list = queryCollection(db.collection(COLLECTION_DESTINATIONS), Destination.class, this::populateDestinationIds,
                "Lỗi lấy destinations: ");
        if (list.isEmpty()) {
            return seedDefaultDestinations();
        }
        return list;
    }

    public List<Destination> recommendDestinations(Integer budgetMillions, String companion, String moods, String note) {
        List<Destination> all = getAllDestinations();
        List<Destination> geminiResult = geminiService.recommendWithGemini(all, budgetMillions, companion, moods, note);
        if (geminiResult != null && !geminiResult.isEmpty()) {
            return geminiResult;
        }
        return fallbackRecommendDestinations(all, budgetMillions, companion, moods, note);
    }

    private List<Destination> fallbackRecommendDestinations(
            List<Destination> all,
            Integer budgetMillions,
            String companion,
            String moods,
            String note
    ) {
        List<Map.Entry<Destination, Integer>> scored = new ArrayList<>();

        for (Destination d : all) {
            int score = 80;

            long price = parsePriceVnd(d.getPrice());
            if (budgetMillions != null && budgetMillions > 0 && price > 0) {
                long budgetTotal = budgetMillions * 1_000_000L;
                if (price <= budgetTotal * 0.30) {
                    score += 8;
                } else if (price <= budgetTotal * 0.50) {
                    score += 4;
                } else if (price > budgetTotal) {
                    score -= 10;
                }
            }

            String haystack = (safeLower(d.getName()) + " " + safeLower(d.getPlace()) + " "
                    + safeLower(d.getReason()) + " " + safeLower(d.getTopLabel())).trim();

            if (companion != null && !companion.isBlank()) {
                String compLower = companion.trim().toLowerCase(Locale.ROOT);
                if (compLower.contains("cặp đôi")
                        && (haystack.contains("cặp đôi") || haystack.contains("lãng mạn"))) {
                    score += 6;
                } else if (compLower.contains("gia đình") && haystack.contains("gia đình")) {
                    score += 6;
                } else if ((compLower.contains("bạn bè") || compLower.contains("một mình"))
                        && (haystack.contains("khám phá") || haystack.contains("thịnh hành") || haystack.contains("năng động"))) {
                    score += 5;
                } else if (haystack.contains(compLower)) {
                    score += 5;
                }
            }

            if (moods != null && !moods.isBlank()) {
                for (String rawMood : moods.split(",")) {
                    String token = rawMood.trim().toLowerCase(Locale.ROOT);
                    if (!token.isBlank() && haystack.contains(token)) {
                        score += 5;
                    }
                }
            }

            if (note != null && !note.isBlank()) {
                for (String rawWord : note.split("[,\\s.;!?]+")) {
                    String token = rawWord.trim().toLowerCase(Locale.ROOT);
                    if (token.length() >= 2 && haystack.contains(token)) {
                        score += 5;
                    }
                }
            }

            int clampedScore = Math.max(75, Math.min(99, score));
            Destination copy = new Destination(
                    d.getId(),
                    d.getFirebaseId(),
                    d.getName(),
                    d.getPlace(),
                    d.getRating(),
                    d.getPrice(),
                    clampedScore + "%",
                    d.getReason(),
                    d.getTopLabel(),
                    d.getImageUrl(),
                    d.getSyncedAt(),
                    d.getIsDeleted()
            );
            scored.add(Map.entry(copy, clampedScore));
        }

        scored.sort(Comparator.<Map.Entry<Destination, Integer>>comparingInt(Map.Entry::getValue).reversed());
        List<Destination> result = new ArrayList<>(scored.size());
        for (Map.Entry<Destination, Integer> entry : scored) {
            result.add(entry.getKey());
        }
        return result;
    }

    private long parsePriceVnd(String priceStr) {
        if (priceStr == null || priceStr.isBlank()) {
            return 0L;
        }
        String digits = priceStr.replaceAll("[^0-9]", "");
        if (digits.isEmpty()) {
            return 0L;
        }
        try {
            return Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private String safeLower(String value) {
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }

    public Destination getDestinationById(String id) {
        return getDocumentById(COLLECTION_DESTINATIONS, id, Destination.class, this::populateDestinationIds,
                "Lỗi lấy destination: ");
    }

    public Destination saveDestination(Destination destination) {
        try {
            long now = System.currentTimeMillis();
            destination.setSyncedAt(now);
            if (destination.getIsDeleted() == null) {
                destination.setIsDeleted(false);
            }
            DocumentReference docRef = resolveDocRef(COLLECTION_DESTINATIONS, destination.getId());
            destination.setId(docRef.getId());
            destination.setFirebaseId(docRef.getId());
            docRef.set(destination).get();
            return destination;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi lưu destination: " + e.getMessage(), e);
        }
    }

    public void deleteDestination(String id) {
        deleteDocument(COLLECTION_DESTINATIONS, id, "Lỗi xóa destination: ");
    }

    private List<Destination> seedDefaultDestinations() {
        try {
            return batchWrite(COLLECTION_DESTINATIONS, defaultDestinations(), Destination::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed destinations: " + e.getMessage(), e);
        }
    }

    private void populateDestinationIds(Destination d, String docId) {
        if (d.getId() == null) {
            d.setId(docId);
        }
        if (d.getFirebaseId() == null) {
            d.setFirebaseId(docId);
        }
    }

    // ========== Users ==========

    public List<User> getAllUsers() {
        List<User> list = queryCollection(db.collection(COLLECTION_USERS), User.class, this::populateUserId,
                "Lỗi lấy danh sách users: ");
        if (list.isEmpty()) {
            return seedDefaultUsers();
        }
        return list;
    }

    public User getUserById(String id) {
        return getDocumentById(COLLECTION_USERS, id, User.class, this::populateUserId, "Lỗi lấy user: ");
    }

    public User saveUser(User user) {
        try {
            long now = System.currentTimeMillis();
            String docId;
            boolean hasExplicitId = true;
            if (user.getId() != null && !user.getId().isBlank()) {
                docId = user.getId();
            } else if (user.getFirebaseUid() != null && !user.getFirebaseUid().isBlank()) {
                docId = user.getFirebaseUid();
            } else {
                docId = db.collection(COLLECTION_USERS).document().getId();
                hasExplicitId = false;
            }

            User existing = hasExplicitId ? getUserById(docId) : null;
            if (existing == null && user.getEmail() != null && !user.getEmail().isBlank()) {
                User byEmail = loginUser(user.getEmail());
                if (byEmail != null) {
                    existing = byEmail;
                    docId = byEmail.getId();
                }
            }
            // Role chỉ do admin thay đổi qua /api/admin, API công khai không được phép nâng quyền
            user.setRole(existing != null ? existing.getRole() : "user");
            if (existing != null) {
                if (user.getPhone() == null) {
                    user.setPhone(existing.getPhone());
                }
                if (user.getPhotoUrl() == null) {
                    user.setPhotoUrl(existing.getPhotoUrl());
                }
                if (user.getDisplayName() == null || user.getDisplayName().isBlank()) {
                    user.setDisplayName(existing.getDisplayName());
                }
                if (user.getEmail() == null || user.getEmail().isBlank()) {
                    user.setEmail(existing.getEmail());
                }
                if (user.getSavedDestinationIds() == null || user.getSavedDestinationIds().isEmpty()) {
                    user.setSavedDestinationIds(existing.getSavedDestinationIds());
                }
                if (user.getSavedHotelIds() == null || user.getSavedHotelIds().isEmpty()) {
                    user.setSavedHotelIds(existing.getSavedHotelIds());
                }
                if (user.getCreatedAt() == null || user.getCreatedAt() == 0) {
                    user.setCreatedAt(existing.getCreatedAt());
                }
            }

            if (user.getSavedDestinationIds() == null) {
                user.setSavedDestinationIds(new ArrayList<>());
            }
            if (user.getSavedHotelIds() == null) {
                user.setSavedHotelIds(new ArrayList<>());
            }

            user.setId(docId);
            if (user.getFirebaseUid() == null || user.getFirebaseUid().isBlank()) {
                user.setFirebaseUid(docId);
            }
            if (user.getCreatedAt() == null || user.getCreatedAt() == 0) {
                user.setCreatedAt(now);
            }
            user.setSyncedAt(now);
            db.collection(COLLECTION_USERS).document(docId).set(user).get();
            return user;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi lưu user: " + e.getMessage(), e);
        }
    }

    public User updateUser(String id, User user) {
        try {
            long now = System.currentTimeMillis();
            User existing = getUserById(id);
            User target = existing != null ? existing : new User();

            target.setId(id);
            if (target.getFirebaseUid() == null || target.getFirebaseUid().isBlank()) {
                target.setFirebaseUid(
                        user.getFirebaseUid() != null && !user.getFirebaseUid().isBlank()
                                ? user.getFirebaseUid()
                                : id
                );
            }
            if (user.getEmail() != null) {
                target.setEmail(user.getEmail());
            }
            if (user.getDisplayName() != null) {
                target.setDisplayName(user.getDisplayName());
            }
            if (user.getPhone() != null) {
                target.setPhone(user.getPhone());
            }
            if (user.getPhotoUrl() != null) {
                target.setPhotoUrl(user.getPhotoUrl());
            }
            if (user.getSavedDestinationIds() != null && !user.getSavedDestinationIds().isEmpty()) {
                target.setSavedDestinationIds(new ArrayList<>(user.getSavedDestinationIds()));
            } else if (target.getSavedDestinationIds() == null) {
                target.setSavedDestinationIds(new ArrayList<>());
            }
            if (user.getSavedHotelIds() != null && !user.getSavedHotelIds().isEmpty()) {
                target.setSavedHotelIds(new ArrayList<>(user.getSavedHotelIds()));
            } else if (target.getSavedHotelIds() == null) {
                target.setSavedHotelIds(new ArrayList<>());
            }
            if (target.getCreatedAt() == null || target.getCreatedAt() == 0) {
                target.setCreatedAt(now);
            }
            target.setSyncedAt(now);

            db.collection(COLLECTION_USERS).document(id).set(target).get();
            return target;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi cập nhật user: " + e.getMessage(), e);
        }
    }

    public User loginUser(String email) {
        if (email == null || email.isBlank()) {
            return null;
        }
        String normalized = email.trim();
        for (User u : getAllUsers()) {
            if (u.getEmail() != null && u.getEmail().equalsIgnoreCase(normalized)) {
                return u;
            }
        }
        return null;
    }

    public User registerUser(String email, String displayName) {
        if (email == null || email.isBlank()) {
            throw new IllegalArgumentException("Email không được để trống");
        }
        User existing = loginUser(email);
        if (existing != null) {
            return existing;
        }
        long now = System.currentTimeMillis();
        User newUser = new User();
        newUser.setEmail(email.trim());
        newUser.setDisplayName(displayName != null ? displayName.trim() : null);
        newUser.setCreatedAt(now);
        newUser.setSyncedAt(now);
        return saveUser(newUser);
    }

    public User toggleFavoriteDestination(String userId, String destinationId) {
        try {
            long now = System.currentTimeMillis();
            User user = getOrCreateUserForFavorite(userId, now);
            List<String> saved = new ArrayList<>(
                    user.getSavedDestinationIds() != null ? user.getSavedDestinationIds() : List.of()
            );
            if (saved.contains(destinationId)) {
                saved.remove(destinationId);
            } else {
                saved.add(destinationId);
            }
            user.setSavedDestinationIds(saved);
            user.setSyncedAt(now);
            db.collection(COLLECTION_USERS).document(userId).set(user).get();
            return user;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi cập nhật địa điểm yêu thích: " + e.getMessage(), e);
        }
    }

    public User toggleFavoriteHotel(String userId, String hotelId) {
        try {
            long now = System.currentTimeMillis();
            User user = getOrCreateUserForFavorite(userId, now);
            List<String> saved = new ArrayList<>(
                    user.getSavedHotelIds() != null ? user.getSavedHotelIds() : List.of()
            );
            if (saved.contains(hotelId)) {
                saved.remove(hotelId);
            } else {
                saved.add(hotelId);
            }
            user.setSavedHotelIds(saved);
            user.setSyncedAt(now);
            db.collection(COLLECTION_USERS).document(userId).set(user).get();
            return user;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi cập nhật khách sạn yêu thích: " + e.getMessage(), e);
        }
    }

    public List<Destination> getFavoriteDestinations(String userId) {
        User user = getUserById(userId);
        if (user == null || user.getSavedDestinationIds() == null || user.getSavedDestinationIds().isEmpty()) {
            return List.of();
        }
        List<String> savedIds = user.getSavedDestinationIds();
        List<Destination> result = new ArrayList<>();
        for (Destination d : getAllDestinations()) {
            if (savedIds.contains(d.getId())) {
                result.add(d);
            }
        }
        return result;
    }

    private User getOrCreateUserForFavorite(String userId, long now) {
        User user = getUserById(userId);
        if (user == null) {
            user = new User();
            user.setId(userId);
            user.setFirebaseUid(userId);
            user.setEmail("");
            user.setCreatedAt(now);
        }
        return user;
    }

    /** Đảm bảo luôn có tài khoản admin mặc định, kể cả khi Firestore đã có dữ liệu từ trước. */
    public void ensureDefaultAdminUser() {
        try {
            if (getUserById("user_admin") == null) {
                db.collection(COLLECTION_USERS).document("user_admin")
                        .set(defaultAdminUser(System.currentTimeMillis())).get();
            }
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi tạo admin mặc định: " + e.getMessage(), e);
        }
    }

    public User setUserRole(String id, String role) {
        try {
            User user = getUserById(id);
            if (user == null) {
                return null;
            }
            user.setRole("admin".equalsIgnoreCase(role) ? "admin" : "user");
            user.setSyncedAt(System.currentTimeMillis());
            db.collection(COLLECTION_USERS).document(id).set(user).get();
            return user;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi đổi vai trò user: " + e.getMessage(), e);
        }
    }

    public void deleteUser(String id) {
        deleteDocument(COLLECTION_USERS, id, "Lỗi xóa user: ");
    }

    private List<User> seedDefaultUsers() {
        try {
            return batchWrite(COLLECTION_USERS, defaultUsers(), User::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed users: " + e.getMessage(), e);
        }
    }

    private void populateUserId(User u, String docId) {
        if (u.getId() == null) {
            u.setId(docId);
        }
        if (u.getSavedDestinationIds() == null) {
            u.setSavedDestinationIds(new ArrayList<>());
        }
        if (u.getSavedHotelIds() == null) {
            u.setSavedHotelIds(new ArrayList<>());
        }
    }

    // ========== Trips ==========

    public List<Trip> getAllTrips() {
        List<Trip> list = queryCollection(db.collection(COLLECTION_TRIPS), Trip.class, this::populateTripIds,
                "Lỗi lấy tất cả trips: ");
        if (list.isEmpty()) {
            return seedDefaultTrips();
        }
        return list;
    }

    public List<Trip> getTripsByUser(String userId) {
        return queryCollection(db.collection(COLLECTION_TRIPS).whereEqualTo("userId", userId), Trip.class,
                this::populateTripIds, "Lỗi lấy trips: ");
    }

    public Trip getTripById(String id) {
        return getDocumentById(COLLECTION_TRIPS, id, Trip.class, this::populateTripIds, "Lỗi lấy trip: ");
    }

    public String createTrip(Trip trip) {
        try {
            long now = System.currentTimeMillis();
            if (trip.getCreatedAt() == null || trip.getCreatedAt() == 0) {
                trip.setCreatedAt(now);
            }
            trip.setSyncedAt(now);
            if (trip.getIsDeleted() == null) {
                trip.setIsDeleted(false);
            }
            DocumentReference docRef = resolveDocRef(COLLECTION_TRIPS, trip.getId());
            trip.setId(docRef.getId());
            trip.setFirebaseId(docRef.getId());
            docRef.set(trip).get();
            return docRef.getId();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi tạo trip: " + e.getMessage(), e);
        }
    }

    public void updateTrip(String id, Trip trip) {
        try {
            long now = System.currentTimeMillis();
            trip.setId(id);
            trip.setFirebaseId(id);
            if (trip.getCreatedAt() == null || trip.getCreatedAt() == 0) {
                trip.setCreatedAt(now);
            }
            trip.setSyncedAt(now);
            if (trip.getIsDeleted() == null) {
                trip.setIsDeleted(false);
            }
            db.collection(COLLECTION_TRIPS).document(id).set(trip).get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi cập nhật trip: " + e.getMessage(), e);
        }
    }

    public void deleteTrip(String id) {
        try {
            List<QueryDocumentSnapshot> bookingDocs = db.collection(COLLECTION_BOOKINGS)
                    .whereEqualTo("tripId", id)
                    .get()
                    .get()
                    .getDocuments();
            List<QueryDocumentSnapshot> activityDocs = db.collection(COLLECTION_ACTIVITIES)
                    .whereEqualTo("tripId", id)
                    .get()
                    .get()
                    .getDocuments();
            WriteBatch batch = db.batch();
            batch.delete(db.collection(COLLECTION_TRIPS).document(id));
            for (QueryDocumentSnapshot doc : bookingDocs) {
                batch.delete(doc.getReference());
            }
            for (QueryDocumentSnapshot doc : activityDocs) {
                batch.delete(doc.getReference());
            }
            batch.commit().get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi xóa trip: " + e.getMessage(), e);
        }
    }

    private List<Trip> seedDefaultTrips() {
        try {
            return batchWrite(COLLECTION_TRIPS, defaultTrips(), Trip::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed trips: " + e.getMessage(), e);
        }
    }

    private void populateTripIds(Trip t, String docId) {
        if (t.getId() == null) {
            t.setId(docId);
        }
        if (t.getFirebaseId() == null) {
            t.setFirebaseId(docId);
        }
    }

    // ========== Bookings ==========

    public List<Booking> getAllBookings() {
        List<Booking> list = queryCollection(db.collection(COLLECTION_BOOKINGS), Booking.class, this::populateBookingIds,
                "Lỗi lấy tất cả bookings: ");
        if (list.isEmpty()) {
            return seedDefaultBookings();
        }
        return list;
    }

    public List<Booking> getBookingsByTrip(String tripId) {
        return queryCollection(db.collection(COLLECTION_BOOKINGS).whereEqualTo("tripId", tripId), Booking.class,
                this::populateBookingIds, "Lỗi lấy bookings: ");
    }

    public Booking getBookingById(String id) {
        return getDocumentById(COLLECTION_BOOKINGS, id, Booking.class, this::populateBookingIds, "Lỗi lấy booking: ");
    }

    public String createBooking(Booking booking) {
        try {
            long now = System.currentTimeMillis();
            if (booking.getCreatedAt() == null || booking.getCreatedAt() == 0) {
                booking.setCreatedAt(now);
            }
            booking.setSyncedAt(now);
            if (booking.getIsDeleted() == null) {
                booking.setIsDeleted(false);
            }
            DocumentReference docRef = resolveDocRef(COLLECTION_BOOKINGS, booking.getId());
            booking.setId(docRef.getId());
            booking.setFirebaseId(docRef.getId());
            docRef.set(booking).get();
            return docRef.getId();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi tạo booking: " + e.getMessage(), e);
        }
    }

    public Booking updateBooking(String id, Booking booking) {
        try {
            long now = System.currentTimeMillis();
            booking.setId(id);
            booking.setFirebaseId(id);
            if (booking.getCreatedAt() == null || booking.getCreatedAt() == 0) {
                booking.setCreatedAt(now);
            }
            booking.setSyncedAt(now);
            if (booking.getIsDeleted() == null) {
                booking.setIsDeleted(false);
            }
            db.collection(COLLECTION_BOOKINGS).document(id).set(booking).get();
            return booking;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi cập nhật booking: " + e.getMessage(), e);
        }
    }

    public void deleteBooking(String id) {
        deleteDocument(COLLECTION_BOOKINGS, id, "Lỗi xóa booking: ");
    }

    private List<Booking> seedDefaultBookings() {
        try {
            return batchWrite(COLLECTION_BOOKINGS, defaultBookings(), Booking::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed bookings: " + e.getMessage(), e);
        }
    }

    private void populateBookingIds(Booking b, String docId) {
        if (b.getId() == null) {
            b.setId(docId);
        }
        if (b.getFirebaseId() == null) {
            b.setFirebaseId(docId);
        }
    }

    // ========== Hotels ==========

    public List<Hotel> getAllHotels() {
        List<Hotel> list = queryCollection(db.collection(COLLECTION_HOTELS), Hotel.class, this::populateHotelId,
                "Lỗi lấy danh sách hotels: ");
        if (list.isEmpty()) {
            return seedDefaultHotels();
        }
        return list;
    }

    public List<Hotel> getHotelsByDestination(String destinationId) {
        List<Hotel> all = getAllHotels();
        List<Hotel> filtered = new ArrayList<>();
        for (Hotel h : all) {
            if (destinationId.equalsIgnoreCase(h.getDestinationId())) {
                filtered.add(h);
            }
        }
        return filtered;
    }

    public Hotel getHotelById(String id) {
        return getDocumentById(COLLECTION_HOTELS, id, Hotel.class, this::populateHotelId, "Lỗi lấy hotel: ");
    }

    public Hotel saveHotel(Hotel hotel) {
        try {
            hotel.setSyncedAt(System.currentTimeMillis());
            DocumentReference docRef = resolveDocRef(COLLECTION_HOTELS, hotel.getId());
            hotel.setId(docRef.getId());
            docRef.set(hotel).get();
            return hotel;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi lưu hotel: " + e.getMessage(), e);
        }
    }

    public Hotel updateHotel(String id, Hotel hotel) {
        hotel.setId(id);
        return saveHotel(hotel);
    }

    public void deleteHotel(String id) {
        deleteDocument(COLLECTION_HOTELS, id, "Lỗi xóa hotel: ");
    }

    private List<Hotel> seedDefaultHotels() {
        try {
            return batchWrite(COLLECTION_HOTELS, defaultHotels(), Hotel::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed hotels: " + e.getMessage(), e);
        }
    }

    private void populateHotelId(Hotel h, String docId) {
        if (h.getId() == null) {
            h.setId(docId);
        }
    }

    // ========== Activities ==========

    public List<Activity> getAllActivities() {
        List<Activity> list = queryCollection(db.collection(COLLECTION_ACTIVITIES), Activity.class, this::populateActivityId,
                "Lỗi lấy danh sách activities: ");
        if (list.isEmpty()) {
            return seedDefaultActivities();
        }
        return list;
    }

    public List<Activity> getActivities(String tripId, String destinationId, Integer day) {
        List<Activity> all = getAllActivities();
        List<Activity> filtered = new ArrayList<>();
        boolean filterByTrip = tripId != null && !tripId.isBlank();
        String trimmedTripId = filterByTrip ? tripId.trim() : null;
        for (Activity act : all) {
            boolean matchDay = day == null || day.equals(act.getDay());
            if (filterByTrip) {
                if (trimmedTripId.equals(act.getTripId()) && matchDay) {
                    filtered.add(act);
                }
            } else {
                boolean matchDest = destinationId == null || destinationId.isBlank()
                        || destinationId.equalsIgnoreCase(act.getDestinationId());
                if (matchDest && matchDay) {
                    filtered.add(act);
                }
            }
        }
        return filtered;
    }

    public Activity getActivityById(String id) {
        return getDocumentById(COLLECTION_ACTIVITIES, id, Activity.class, this::populateActivityId, "Lỗi lấy activity: ");
    }

    public Activity saveActivity(Activity activity) {
        try {
            activity.setSyncedAt(System.currentTimeMillis());
            DocumentReference docRef = resolveDocRef(COLLECTION_ACTIVITIES, activity.getId());
            activity.setId(docRef.getId());
            docRef.set(activity).get();
            return activity;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi lưu activity: " + e.getMessage(), e);
        }
    }

    public Activity updateActivity(String id, Activity activity) {
        activity.setId(id);
        return saveActivity(activity);
    }

    public void deleteActivity(String id) {
        deleteDocument(COLLECTION_ACTIVITIES, id, "Lỗi xóa activity: ");
    }

    public List<Activity> generateAiActivities(String tripId, String destinationId, Integer day) {
        String destId = (destinationId == null || destinationId.isBlank()) ? "danang" : destinationId.trim();
        int targetDay = (day == null || day < 1) ? 1 : day;
        String resolvedTripId = (tripId != null && !tripId.isBlank()) ? tripId.trim() : null;
        Destination dest = getDestinationById(destId);
        String destName = dest != null && dest.getName() != null ? dest.getName() : destId;
        String destPlace = dest != null && dest.getPlace() != null ? dest.getPlace() : "Việt Nam";

        List<Activity> generated = geminiService.generateActivitiesWithGemini(destId, destName, destPlace, targetDay);
        int idx = 1;
        for (Activity act : generated) {
            act.setTripId(resolvedTripId);
            if (resolvedTripId != null) {
                act.setId("act_ai_" + resolvedTripId + "_d" + targetDay + "_" + idx);
            }
            saveActivity(act);
            idx++;
        }
        return getActivities(resolvedTripId, destId, targetDay);
    }

    public String chatWithAi(String message) {
        return geminiService.chatWithGemini(message);
    }

    private List<Activity> seedDefaultActivities() {
        try {
            return batchWrite(COLLECTION_ACTIVITIES, defaultActivities(), Activity::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed activities: " + e.getMessage(), e);
        }
    }

    private void populateActivityId(Activity a, String docId) {
        if (a.getId() == null) {
            a.setId(docId);
        }
    }

    // ========== Services ==========

    public List<ServiceItem> getAllServices() {
        List<ServiceItem> list = queryCollection(db.collection(COLLECTION_SERVICES), ServiceItem.class, this::populateServiceId,
                "Lỗi lấy danh sách services: ");
        if (list.isEmpty()) {
            return seedDefaultServices();
        }
        return list;
    }

    public List<ServiceItem> getServices(String category, String destinationId, String keyword) {
        List<ServiceItem> all = getAllServices();
        String query = keyword != null && !keyword.isBlank() ? keyword.trim().toLowerCase(Locale.ROOT) : null;
        List<ServiceItem> filtered = new ArrayList<>();
        for (ServiceItem item : all) {
            boolean matchCategory = category == null || category.isBlank()
                    || category.equalsIgnoreCase(item.getCategory());
            boolean matchDest = destinationId == null || destinationId.isBlank()
                    || destinationId.equalsIgnoreCase(item.getDestinationId());
            boolean matchKeyword = query == null
                    || safeLower(item.getTitle()).contains(query)
                    || safeLower(item.getNote()).contains(query);
            if (matchCategory && matchDest && matchKeyword) {
                filtered.add(item);
            }
        }
        return filtered;
    }

    public ServiceItem getServiceById(String id) {
        return getDocumentById(COLLECTION_SERVICES, id, ServiceItem.class, this::populateServiceId, "Lỗi lấy service: ");
    }

    public ServiceItem saveService(ServiceItem item) {
        try {
            item.setSyncedAt(System.currentTimeMillis());
            DocumentReference docRef = resolveDocRef(COLLECTION_SERVICES, item.getId());
            item.setId(docRef.getId());
            docRef.set(item).get();
            return item;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi lưu service: " + e.getMessage(), e);
        }
    }

    public ServiceItem updateService(String id, ServiceItem item) {
        item.setId(id);
        return saveService(item);
    }

    public void deleteService(String id) {
        deleteDocument(COLLECTION_SERVICES, id, "Lỗi xóa service: ");
    }

    private List<ServiceItem> seedDefaultServices() {
        try {
            return batchWrite(COLLECTION_SERVICES, defaultServices(), ServiceItem::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed services: " + e.getMessage(), e);
        }
    }

    private void populateServiceId(ServiceItem s, String docId) {
        if (s.getId() == null) {
            s.setId(docId);
        }
    }

    // ========== Reviews ==========

    public List<Review> getAllReviews() {
        List<Review> list = queryCollection(db.collection(COLLECTION_REVIEWS), Review.class, this::populateReviewId,
                "Lỗi lấy danh sách reviews: ");
        if (list.isEmpty()) {
            return seedDefaultReviews();
        }
        return list;
    }

    public List<Review> getReviews(String destinationId, String userId) {
        List<Review> all = getAllReviews();
        List<Review> filtered = new ArrayList<>();
        for (Review r : all) {
            boolean matchDest = destinationId == null || destinationId.isBlank()
                    || destinationId.equalsIgnoreCase(r.getDestinationId());
            boolean matchUser = userId == null || userId.isBlank()
                    || userId.equalsIgnoreCase(r.getUserId());
            if (matchDest && matchUser) {
                filtered.add(r);
            }
        }
        filtered.sort(Comparator.comparing(
                (Review r) -> r.getCreatedAt() != null ? r.getCreatedAt() : 0L
        ).reversed());
        return filtered;
    }

    public Review saveReview(Review review) {
        try {
            long now = System.currentTimeMillis();
            if (review.getCreatedAt() == null || review.getCreatedAt() == 0) {
                review.setCreatedAt(now);
            }
            if (review.getTimeAgo() == null || review.getTimeAgo().isBlank()) {
                review.setTimeAgo("Vừa xong");
            }
            DocumentReference docRef = resolveDocRef(COLLECTION_REVIEWS, review.getId());
            review.setId(docRef.getId());
            docRef.set(review).get();
            return review;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi lưu review: " + e.getMessage(), e);
        }
    }

    public void deleteReview(String id) {
        deleteDocument(COLLECTION_REVIEWS, id, "Lỗi xóa review: ");
    }

    private List<Review> seedDefaultReviews() {
        try {
            return batchWrite(COLLECTION_REVIEWS, defaultReviews(), Review::getId);
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException("Lỗi seed reviews: " + e.getMessage(), e);
        }
    }

    private void populateReviewId(Review r, String docId) {
        if (r.getId() == null) {
            r.setId(docId);
        }
    }

    // ========== Generic Firestore Helpers ==========

    private DocumentReference resolveDocRef(String collection, String id) {
        if (id != null && !id.isBlank()) {
            return db.collection(collection).document(id);
        }
        return db.collection(collection).document();
    }

    private <T> List<T> queryCollection(
            Query query,
            Class<T> clazz,
            BiConsumer<T, String> idPopulator,
            String errorPrefix
    ) {
        try {
            QuerySnapshot snapshot = query.get().get();
            List<T> list = new ArrayList<>();
            for (DocumentSnapshot doc : snapshot.getDocuments()) {
                T item = doc.toObject(clazz);
                if (item != null) {
                    idPopulator.accept(item, doc.getId());
                    list.add(item);
                }
            }
            return list;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(errorPrefix + e.getMessage(), e);
        }
    }

    private <T> T getDocumentById(
            String collection,
            String id,
            Class<T> clazz,
            BiConsumer<T, String> idPopulator,
            String errorPrefix
    ) {
        try {
            DocumentSnapshot doc = db.collection(collection).document(id).get().get();
            if (doc.exists()) {
                T item = doc.toObject(clazz);
                if (item != null) {
                    idPopulator.accept(item, doc.getId());
                }
                return item;
            }
            return null;
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(errorPrefix + e.getMessage(), e);
        }
    }

    private void deleteDocument(String collection, String id, String errorPrefix) {
        try {
            db.collection(collection).document(id).delete().get();
        } catch (InterruptedException | ExecutionException e) {
            throw new RuntimeException(errorPrefix + e.getMessage(), e);
        }
    }

    // ========== Sample Datasets ==========

    private List<Destination> defaultDestinations() {
        long now = System.currentTimeMillis();
        return List.of(
                new Destination("danang", "danang", "Đà Nẵng", "Thành phố biển đáng sống", "4.9", "1.290.000đ", "96%",
                        "Biển đẹp · Ẩm thực phong phú · Đúng ngân sách", "Đang thịnh hành",
                        "/images/dest_danang.jpg", now, false),
                new Destination("hoian", "hoian", "Hội An", "Phố cổ rực rỡ sắc màu", "4.8", "890.000đ", "91%",
                        "Văn hóa đặc sắc · Không gian lãng mạn", "Phù hợp cặp đôi",
                        "/images/dest_hoian.jpg", now, false),
                new Destination("halong", "halong", "Vịnh Hạ Long", "Kỳ quan giữa biển trời", "4.9", "1.650.000đ", "87%",
                        "Thiên nhiên kỳ vĩ · Trải nghiệm thư giãn", "Kỳ quan thiên nhiên",
                        "/images/dest_halong.jpg", now, false),
                new Destination("dalat", "dalat", "Đà Lạt", "Thành phố ngàn hoa mộng mơ", "4.8", "950.000đ", "93%",
                        "Khí hậu mát mẻ · Cà phê view đồi thông", "Nghỉ dưỡng cuối tuần",
                        "/images/dest_dalat.jpg", now, false),
                new Destination("phuquoc", "phuquoc", "Phú Quốc", "Đảo ngọc nắng vàng biển xanh", "4.9", "2.150.000đ", "90%",
                        "Resort ven biển · Lặn ngắm san hô", "Yêu thích nhất",
                        "/images/dest_phuquoc.jpg", now, false),
                new Destination("sapa", "sapa", "Sa Pa", "Thị trấn sương mù Tây Bắc", "4.7", "1.120.000đ", "85%",
                        "Ruộng bậc thang · Chinh phục Fansipan", "Khám phá thiên nhiên",
                        "/images/dest_sapa.jpg", now, false),
                new Destination("nhatrang", "nhatrang", "Nha Trang", "Vịnh biển năng động miền Trung", "4.7", "1.350.000đ", "88%",
                        "Tắm bùn khoáng · VinWonders · Hải sản tươi", "Gia đình yêu thích",
                        "/images/dest_nhatrang.jpg", now, false),
                new Destination("hue", "hue", "Cố đô Huế", "Di sản cung đình bên sông Hương", "4.8", "780.000đ", "86%",
                        "Đại Nội cổ kính · Ẩm thực cung đình tinh tế", "Văn hóa lịch sử",
                        "/images/dest_hue.jpg", now, false)
        );
    }

    private List<User> defaultUsers() {
        long now = System.currentTimeMillis();
        return List.of(
                new User("user_01", "user_01", "khiem.nguyen@waygo.vn", "Nguyễn Thành Khiêm", null,
                        "0912 345 678", new ArrayList<>(List.of("danang", "hoian")), new ArrayList<>(List.of("hotel_01")), now, now),
                new User("user_02", "user_02", "minhanh.tran@waygo.vn", "Trần Minh Anh", null,
                        "0987 654 321", new ArrayList<>(List.of("dalat", "hoian")), new ArrayList<>(List.of("hotel_04")), now, now),
                new User("user_03", "user_03", "hoangnam.le@waygo.vn", "Lê Hoàng Nam", null,
                        "0903 111 222", new ArrayList<>(List.of("phuquoc")), new ArrayList<>(), now, now),
                new User("user_04", "user_04", "thuha.pham@waygo.vn", "Phạm Thu Hà", null,
                        "0938 444 555", new ArrayList<>(List.of("sapa", "halong")), new ArrayList<>(), now, now),
                defaultAdminUser(now)
        );
    }

    private User defaultAdminUser(long now) {
        User admin = new User("user_admin", "user_admin", "admin@waygo.vn", "Quản trị viên WayGo", null,
                "0900 000 000", new ArrayList<>(), new ArrayList<>(), now, now);
        admin.setRole("admin");
        return admin;
    }

    private List<Trip> defaultTrips() {
        long now = System.currentTimeMillis();
        return List.of(
                new Trip("trip_01", "trip_01", "danang", "13–15 tháng 8", 3, "Sắp tới", "user_01", now, false, now),
                new Trip("trip_02", "trip_02", "hoian", "23–27 tháng 8", 5, "Đang lên kế hoạch", "user_01", now, false, now),
                new Trip("trip_03", "trip_03", "halong", "05–08 tháng 9", 4, "Bản nháp", "user_01", now, false, now),
                new Trip("trip_04", "trip_04", "dalat", "12–15 tháng 10", 4, "Sắp tới", "user_02", now, false, now),
                new Trip("trip_05", "trip_05", "phuquoc", "20–24 tháng 11", 5, "Đã hoàn thành", "user_03", now, false, now),
                new Trip("trip_06", "trip_06", "sapa", "01–04 tháng 12", 4, "Đang lên kế hoạch", "user_04", now, false, now)
        );
    }

    private List<Booking> defaultBookings() {
        long now = System.currentTimeMillis();
        return List.of(
                new Booking("booking_01", "booking_01", "trip_01", "Khách sạn: Sala Beach Hotel (2 đêm)", "3.780.000đ", "Đã xác nhận", now, false, now),
                new Booking("booking_02", "booking_02", "trip_01", "Vé máy bay: Hà Nội → Đà Nẵng", "1.290.000đ", "Đã thanh toán", now, false, now),
                new Booking("booking_03", "booking_03", "trip_01", "Tour: Sơn Trà & Ngũ Hành Sơn", "790.000đ", "Chờ xác nhận", now, false, now),
                new Booking("booking_04", "booking_04", "trip_01", "Ẩm thực: Food tour Đà Nẵng", "490.000đ", "Đã xác nhận", now, false, now),
                new Booking("booking_05", "booking_05", "trip_02", "Khách sạn: Anantara Hội An Resort", "4.200.000đ", "Đã xác nhận", now, false, now),
                new Booking("booking_06", "booking_06", "trip_02", "Trải nghiệm: Đạp xe làng rau Trà Quế", "280.000đ", "Đã thanh toán", now, false, now),
                new Booking("booking_07", "booking_07", "trip_03", "Tour: Du thuyền kỳ quan Hạ Long 2N1Đ", "2.890.000đ", "Chờ thanh toán", now, false, now),
                new Booking("booking_08", "booking_08", "trip_05", "Vé máy bay: TP.HCM → Phú Quốc", "1.450.000đ", "Đã hoàn thành", now, false, now)
        );
    }

    private List<Hotel> defaultHotels() {
        long now = System.currentTimeMillis();
        return List.of(
                new Hotel("hotel_01", "danang", "Sala Beach Hotel", "Mỹ Khê · Cách biển 120 m", "4.9", "1.284", 1_890_000L, 2_300_000L, "Được yêu thích", "Hồ bơi vô cực · Ăn sáng", "/images/hotel_01.jpg", now),
                new Hotel("hotel_02", "danang", "Naman Retreat", "Ngũ Hành Sơn · Cách 4,2 km", "4.8", "896", 2_450_000L, 2_900_000L, "Nghỉ dưỡng cao cấp", "Bãi biển riêng · Spa", "/images/hotel_02.jpg", now),
                new Hotel("hotel_03", "danang", "The Ocean Suites", "Sơn Trà · Cách biển 350 m", "4.7", "642", 1_320_000L, 1_650_000L, "Giá tốt hôm nay", "View biển · Xe đưa đón", "/images/hotel_03.jpg", now),
                new Hotel("hotel_04", "hoian", "Anantara Hội An", "Ven sông Thu Bồn · Cách 800 m", "4.9", "1.120", 2_650_000L, 3_100_000L, "Được yêu thích", "Hồ bơi sân vườn · Ăn sáng", "/images/hotel_04.jpg", now),
                new Hotel("hotel_05", "hoian", "La Siesta Resort", "Phố cổ · Cách 1,1 km", "4.8", "954", 1_950_000L, 2_400_000L, "Nghỉ dưỡng cao cấp", "Spa · Xe đạp miễn phí", "/images/hotel_05.jpg", now),
                new Hotel("hotel_06", "hoian", "Silk Sense River Resort", "Cẩm An · Cách biển 600 m", "4.7", "518", 1_480_000L, 1_850_000L, "Giá tốt hôm nay", "View sông · Xe đưa đón", "/images/hotel_06.jpg", now),
                new Hotel("hotel_07", "halong", "Oakwood Hạ Long", "Bãi Cháy · Hướng vịnh", "4.8", "735", 2_100_000L, 2_600_000L, "Được yêu thích", "Biệt thự hướng vịnh · Ăn sáng", "/images/hotel_07.jpg", now),
                new Hotel("hotel_08", "halong", "Vinpearl Resort & Spa", "Đảo Rều · Bãi biển riêng", "4.9", "1.410", 2_890_000L, 3_400_000L, "Nghỉ dưỡng cao cấp", "Bãi biển riêng · Spa", "/images/hotel_08.jpg", now),
                new Hotel("hotel_09", "halong", "Citadines Marina", "Hùng Thắng · Gần bến du thuyền", "4.7", "489", 1_250_000L, 1_550_000L, "Giá tốt hôm nay", "Hồ bơi trong nhà · Phòng gym", "/images/hotel_09.jpg", now),
                new Hotel("hotel_10", "dalat", "Ana Mandara Villas Đà Lạt", "Phường 5 · Đồi thông yên tĩnh", "4.9", "1.045", 2_350_000L, 2_800_000L, "Được yêu thích", "Biệt thự Pháp cổ · Ăn sáng", "/images/hotel_10.jpg", now),
                new Hotel("hotel_11", "dalat", "MerPerle Dalat Hotel", "Hùng Vương · Cách hồ Xuân Hương 1,5 km", "4.8", "764", 1_550_000L, 1_950_000L, "Giá tốt hôm nay", "Hồ bơi nước ấm · Spa", "/images/hotel_11.jpg", now),
                new Hotel("hotel_12", "phuquoc", "JW Marriott Phu Quoc", "Bãi Kem · Bãi biển riêng", "4.9", "1.620", 3_850_000L, 4_500_000L, "Nghỉ dưỡng cao cấp", "Hồ bơi vô cực · Bãi biển riêng", "/images/hotel_12.jpg", now),
                new Hotel("hotel_13", "phuquoc", "Seashells Phu Quoc Hotel", "Dương Đông · Sát chợ đêm", "4.7", "912", 1_690_000L, 2_100_000L, "Được yêu thích", "Hồ bơi hướng biển · Ăn sáng", "/images/hotel_13.jpg", now),
                new Hotel("hotel_14", "sapa", "Hotel de la Coupole Sapa", "Trung tâm Sapa · Gần ga tàu leo núi", "4.9", "1.310", 2_790_000L, 3_300_000L, "Được yêu thích", "Hồ bơi nước nóng · Spa", "/images/hotel_14.jpg", now),
                new Hotel("hotel_15", "sapa", "Topas Ecolodge Sapa", "Bản Lếch · View ruộng bậc thang", "4.8", "688", 2_450_000L, 2_900_000L, "Nghỉ dưỡng cao cấp", "Hồ bơi vô cực săn mây · Xe đưa đón", "/images/hotel_15.jpg", now),
                new Hotel("hotel_16", "nhatrang", "InterContinental Nha Trang", "Trần Phú · Đối diện biển", "4.9", "1.180", 2_590_000L, 3_100_000L, "Được yêu thích", "Hồ bơi hướng vịnh · Ăn sáng", "/images/hotel_16.jpg", now),
                new Hotel("hotel_17", "nhatrang", "Amiana Resort Nha Trang", "Vịnh Nha Trang · Bãi tắm riêng", "4.8", "845", 2_250_000L, 2_750_000L, "Nghỉ dưỡng cao cấp", "Hồ bơi nước biển · Tắm bùn", "/images/hotel_17.jpg", now),
                new Hotel("hotel_18", "hue", "Azerai La Residence Huế", "Sông Hương · Nhìn sang Đại Nội", "4.9", "920", 2_490_000L, 2_950_000L, "Được yêu thích", "Hồ bơi ven sông · Spa", "/images/hotel_18.jpg", now),
                new Hotel("hotel_19", "hue", "Indochine Palace Huế", "Hùng Vương · Trung tâm thành phố", "4.7", "615", 1_390_000L, 1_750_000L, "Giá tốt hôm nay", "Hồ bơi ngoài trời · Ăn sáng", "/images/hotel_19.jpg", now)
        );
    }

    private List<Activity> defaultActivities() {
        long now = System.currentTimeMillis();
        return List.of(
                new Activity("act_01", "trip_01", "danang", 1, "08:00", "Cà phê buổi sáng", "43 Factory Coffee Roaster", "120.000đ", now),
                new Activity("act_02", "trip_01", "danang", 1, "10:30", "Khám phá bán đảo Sơn Trà", "Chùa Linh Ứng · 8,4 km", "Miễn phí", now),
                new Activity("act_03", "trip_01", "danang", 1, "15:00", "Tắm biển Mỹ Khê", "Bãi biển Mỹ Khê", "200.000đ", now),
                new Activity("act_04", "trip_01", "danang", 1, "19:00", "Ăn tối bên sông Hàn", "Nhà hàng Madame Lân", "550.000đ", now),
                new Activity("act_05", "trip_02", "hoian", 2, "08:30", "Dạo phố cổ buổi sáng", "Chùa Cầu, Hội An", "80.000đ", now),
                new Activity("act_06", "trip_02", "hoian", 2, "11:30", "Thưởng thức cao lầu", "Chợ Hội An", "180.000đ", now),
                new Activity("act_07", "trip_02", "hoian", 2, "16:30", "Thả hoa đăng", "Sông Hoài", "150.000đ", now),
                new Activity("act_08", "trip_01", "danang", 3, "07:30", "Khởi hành lên Bà Nà", "Cáp treo Bà Nà Hills", "900.000đ", now),
                new Activity("act_09", "trip_01", "danang", 3, "10:00", "Check-in Cầu Vàng", "Vườn Thiên Thai", "Đã gồm vé", now),
                new Activity("act_10", "trip_01", "danang", 4, "08:00", "Ăn sáng & mua đặc sản", "Chợ Hàn, Đà Nẵng", "450.000đ", now)
        );
    }

    private List<ServiceItem> defaultServices() {
        long now = System.currentTimeMillis();
        return List.of(
                // Khách sạn
                new ServiceItem("srv_01", "Khách sạn", "danang", "Sala Beach Hotel", "Mỹ Khê · Hồ bơi vô cực", "1.890.000đ", "4.9", "/images/hotel_01.jpg", now),
                new ServiceItem("srv_02", "Khách sạn", "danang", "Naman Retreat", "Bãi biển riêng · Spa", "2.450.000đ", "4.8", "/images/hotel_02.jpg", now),
                new ServiceItem("srv_03", "Khách sạn", "danang", "The Ocean Suites", "View biển · Ăn sáng", "1.320.000đ", "4.7", "/images/hotel_03.jpg", now),
                // Vé máy bay
                new ServiceItem("srv_04", "Vé máy bay", "danang", "Hà Nội → Đà Nẵng", "08:15 – 09:40 · Bay thẳng", "1.290.000đ", "4.9", "/images/srv_flight_coast.jpg", now),
                new ServiceItem("srv_05", "Vé máy bay", "danang", "TP.HCM → Đà Nẵng", "10:30 – 11:55 · Bay thẳng", "990.000đ", "4.8", "/images/srv_flight_island.jpg", now),
                new ServiceItem("srv_06", "Vé máy bay", "hoian", "Hà Nội → Hội An", "14:10 – 15:35 · Đến Đà Nẵng", "1.450.000đ", "4.7", "/images/srv_flight_coast.jpg", now),
                // Tour
                new ServiceItem("srv_07", "Tour", "danang", "Sơn Trà & Ngũ Hành Sơn", "8 giờ · Nhóm tối đa 10 khách", "790.000đ", "4.9", "/images/srv_07.jpg", now),
                new ServiceItem("srv_08", "Tour", "hoian", "Một ngày làm người Hội An", "6 giờ · Có hướng dẫn viên", "650.000đ", "4.8", "/images/srv_08.jpg", now),
                new ServiceItem("srv_09", "Tour", "halong", "Du thuyền kỳ quan Hạ Long", "2 ngày 1 đêm · Trọn gói", "2.890.000đ", "4.9", "/images/srv_09.jpg", now),
                // Ẩm thực
                new ServiceItem("srv_10", "Ẩm thực", "danang", "Food tour Đà Nẵng", "4 điểm ăn · 3 giờ", "490.000đ", "4.9", "/images/srv_10.jpg", now),
                new ServiceItem("srv_11", "Ẩm thực", "hoian", "Lớp nấu cao lầu", "Chợ Hội An · Bao gồm nguyên liệu", "620.000đ", "4.8", "/images/srv_11.jpg", now),
                new ServiceItem("srv_12", "Ẩm thực", "halong", "Bữa tối hải sản bên vịnh", "Set menu · 2 khách", "890.000đ", "4.7", "/images/srv_12.jpg", now),
                // Trải nghiệm ẩn
                new ServiceItem("srv_13", "Trải nghiệm ẩn", "danang", "Ngắm bình minh cùng ngư dân", "05:00 · Bãi biển Mân Thái", "350.000đ", "4.9", "/images/srv_13.jpg", now),
                new ServiceItem("srv_14", "Trải nghiệm ẩn", "hoian", "Đạp xe xuyên làng rau", "07:30 · Trà Quế, Hội An", "280.000đ", "4.8", "/images/srv_14.jpg", now),
                new ServiceItem("srv_15", "Trải nghiệm ẩn", "halong", "Chèo kayak qua hang Luồn", "15:00 · Vịnh Hạ Long", "450.000đ", "4.9", "/images/srv_15.jpg", now),
                // Đà Lạt
                new ServiceItem("srv_16", "Vé máy bay", "dalat", "TP.HCM → Đà Lạt (Liên Khương)", "07:30 – 08:25 · Bay thẳng", "890.000đ", "4.8", "/images/srv_flight_highland.jpg", now),
                new ServiceItem("srv_17", "Tour", "dalat", "Săn mây Cầu Đất & Đồi chè", "04:30 – 10:30 · Có xe đưa đón", "450.000đ", "4.9", "/images/srv_17.jpg", now),
                new ServiceItem("srv_18", "Ẩm thực", "dalat", "Food tour lẩu gà lá é & bánh căn", "Chợ đêm Đà Lạt · 4 điểm ăn", "380.000đ", "4.8", "/images/srv_18.jpg", now),
                // Phú Quốc
                new ServiceItem("srv_19", "Vé máy bay", "phuquoc", "Hà Nội → Phú Quốc", "09:00 – 11:10 · Bay thẳng", "1.650.000đ", "4.8", "/images/srv_flight_island.jpg", now),
                new ServiceItem("srv_20", "Tour", "phuquoc", "Cano 4 đảo & Cáp treo Hòn Thơm", "Cả ngày · Gồm bữa trưa hải sản", "1.150.000đ", "4.9", "/images/srv_20.jpg", now),
                new ServiceItem("srv_21", "Trải nghiệm ẩn", "phuquoc", "Ngắm hoàng hôn Sunset Sanato & câu mực đêm", "17:00 – 21:00 · Trên tàu gỗ", "550.000đ", "4.8", "/images/srv_21.jpg", now),
                // Sapa
                new ServiceItem("srv_22", "Tour", "sapa", "Chinh phục đỉnh Fansipan trọn gói", "Cáp treo + Tàu hỏa Mường Hoa", "1.120.000đ", "4.9", "/images/srv_22.jpg", now),
                new ServiceItem("srv_23", "Ẩm thực", "sapa", "Lẩu cá hồi & thắng cố bản địa", "Set 2 khách · Trung tâm Sapa", "540.000đ", "4.8", "/images/srv_23.jpg", now),
                new ServiceItem("srv_24", "Trải nghiệm ẩn", "sapa", "Trekking bản Tả Van & tắm lá thuốc người Dao", "5 giờ · Có hướng dẫn viên bản địa", "480.000đ", "4.9", "/images/srv_24.jpg", now),
                // Nha Trang
                new ServiceItem("srv_25", "Vé máy bay", "nhatrang", "Hà Nội → Nha Trang (Cam Ranh)", "08:00 – 09:55 · Bay thẳng", "1.350.000đ", "4.8", "/images/srv_flight_coast.jpg", now),
                new ServiceItem("srv_26", "Tour", "nhatrang", "Lặn ngắm san hô Hòn Mun & Vịnh San Hô", "1 ngày · Bao gồm dụng cụ lặn", "690.000đ", "4.9", "/images/srv_26.jpg", now),
                new ServiceItem("srv_27", "Trải nghiệm ẩn", "nhatrang", "Tắm bùn khoáng nóng I-Resort", "Gói khoáng nóng + thảo dược", "420.000đ", "4.8", "/images/srv_27.jpg", now),
                // Huế
                new ServiceItem("srv_28", "Vé máy bay", "hue", "TP.HCM → Huế (Phú Bài)", "09:15 – 10:40 · Bay thẳng", "1.050.000đ", "4.8", "/images/srv_flight_highland.jpg", now),
                new ServiceItem("srv_29", "Tour", "hue", "Đại Nội – Lăng Tự Đức – Chùa Thiên Mụ", "1 ngày · Hướng dẫn viên lịch sử", "620.000đ", "4.9", "/images/srv_29.jpg", now),
                new ServiceItem("srv_30", "Ẩm thực", "hue", "Thưởng thức ẩm thực cung đình & nghe ca Huế", "Du thuyền sông Hương · Buổi tối", "490.000đ", "4.9", "/images/srv_30.jpg", now)
        );
    }

    private List<Review> defaultReviews() {
        long now = System.currentTimeMillis();
        return List.of(
                new Review("rev_01", "danang", "user_01", "Nguyễn Thành Khiêm · TP.HCM", "5.0",
                        "Biển Mỹ Khê buổi sáng rất sạch và trong, hải sản gần khu Sơn Trà tươi ngon mà giá hợp lý.", "2 tuần trước", now - 1_200_000_000L),
                new Review("rev_02", "danang", "user_02", "Trần Minh Anh · Hà Nội", "4.9",
                        "Cà phê sáng và lịch trình đi Bà Nà Hills rất trọn vẹn, đường đi thuận tiện.", "1 tháng trước", now - 2_400_000_000L),
                new Review("rev_03", "hoian", "user_01", "Nguyễn Thành Khiêm · TP.HCM", "4.9",
                        "Phố cổ buổi tối lên đèn lung linh, thả hoa đăng trên sông Hoài cực kỳ đáng nhớ.", "3 tuần trước", now - 1_800_000_000L),
                new Review("rev_04", "halong", "user_04", "Phạm Thu Hà · Hải Phòng", "5.0",
                        "Chèo kayak qua hang Luồn và ngủ đêm trên du thuyền giữa vịnh là trải nghiệm tuyệt vời.", "1 tháng trước", now - 2_600_000_000L),
                new Review("rev_05", "dalat", "user_02", "Trần Minh Anh · Hà Nội", "4.8",
                        "Không khí se lạnh, nhiều quán cà phê view đồi thông yên tĩnh để nghỉ ngơi cuối tuần.", "2 tháng trước", now - 4_000_000_000L),
                new Review("rev_06", "phuquoc", "user_03", "Lê Hoàng Nam · Cần Thơ", "4.9",
                        "Nước biển xanh ngắt, hoàng hôn ở Phú Quốc thật sự rất đẹp và đồ ăn phong phú.", "1 tháng trước", now - 2_800_000_000L)
        );
    }
}
