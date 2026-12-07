package com.example.waygobackend.service;

import com.example.waygobackend.model.Activity;
import com.example.waygobackend.model.Destination;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class GeminiService {

    private static final Logger log = LoggerFactory.getLogger(GeminiService.class);

    @Value("${gemini.api.key:}")
    private String apiKey;

    @Value("${gemini.api.model:gemini-3.5-flash-lite}")
    private String model;

    @Value("${gemini.api.url:https://generativelanguage.googleapis.com/v1beta/models}")
    private String apiUrl;

    private final Gson gson = new Gson();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public boolean isConfigured() {
        return apiKey != null && !apiKey.isBlank();
    }

    public List<Destination> recommendWithGemini(
            List<Destination> availableDestinations,
            Integer budgetMillions,
            String companion,
            String moods,
            String note
    ) {
        if (!isConfigured() || availableDestinations == null || availableDestinations.isEmpty()) {
            return List.of();
        }
        try {
            String prompt = buildRecommendPrompt(availableDestinations, budgetMillions, companion, moods, note);
            String rawText = callGemini(prompt, 0.4, true);
            if (rawText == null || rawText.isBlank()) {
                return List.of();
            }
            return parseRecommendResponse(rawText, availableDestinations);
        } catch (Exception e) {
            log.warn("Không thể gọi Gemini API cho gợi ý điểm đến, dùng fallback: {}", e.getMessage());
            return List.of();
        }
    }

    public List<Activity> generateActivitiesWithGemini(
            String destinationId,
            String destinationName,
            String destinationPlace,
            int day
    ) {
        if (isConfigured()) {
            try {
                String prompt = buildActivityPrompt(destinationName, destinationPlace, day);
                String rawText = callGemini(prompt, 0.5, true);
                if (rawText != null && !rawText.isBlank()) {
                    List<Activity> parsed = parseActivityResponse(rawText, destinationId, day);
                    if (!parsed.isEmpty()) {
                        return parsed;
                    }
                }
            } catch (Exception e) {
                log.warn("Không thể gọi Gemini API tạo lịch trình, dùng fallback: {}", e.getMessage());
            }
        }
        return fallbackGenerateActivities(destinationId, destinationName, day);
    }

    public String chatWithGemini(String userMessage) {
        if (userMessage == null || userMessage.isBlank()) {
            return "Xin chào! Tôi là trợ lý du lịch WayGo AI. Bạn muốn hỏi thông tin về điểm đến, chi phí hay lịch trình ở đâu tại Việt Nam?";
        }
        if (isConfigured()) {
            try {
                String prompt = "Bạn là trợ lý du lịch thân thiện của ứng dụng WayGo AI tại Việt Nam. "
                        + "Hãy trả lời ngắn gọn, thực tế, dễ hiểu bằng tiếng Việt (khoảng 2-4 câu) cho câu hỏi sau của người dùng:\n\n"
                        + userMessage.trim();
                String reply = callGemini(prompt, 0.5, false);
                if (reply != null && !reply.isBlank()) {
                    return reply.trim();
                }
            } catch (Exception e) {
                log.warn("Không thể gọi Gemini API chat, dùng fallback: {}", e.getMessage());
            }
        }
        return fallbackChatResponse(userMessage);
    }

    private String callGemini(String prompt, double temperature, boolean jsonResponse) throws Exception {
        Map<String, Object> generationConfig = new HashMap<>();
        generationConfig.put("temperature", temperature);
        if (jsonResponse) {
            generationConfig.put("responseMimeType", "application/json");
        }
        Map<String, Object> requestPayload = Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", generationConfig
        );

        String baseUrl = apiUrl.endsWith("/") ? apiUrl.substring(0, apiUrl.length() - 1) : apiUrl;
        String endpoint = baseUrl + "/" + model.trim() + ":generateContent?key="
                + URLEncoder.encode(apiKey.trim(), StandardCharsets.UTF_8);

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(endpoint))
                .timeout(Duration.ofSeconds(20))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(gson.toJson(requestPayload), StandardCharsets.UTF_8))
                .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        if (response.statusCode() != 200) {
            log.warn("Gemini API trả về HTTP {}: {}", response.statusCode(), response.body());
            return null;
        }
        return extractCandidateText(response.body());
    }

    private String extractCandidateText(String responseBody) {
        JsonObject root = JsonParser.parseString(responseBody).getAsJsonObject();
        JsonArray candidates = root.getAsJsonArray("candidates");
        if (candidates == null || candidates.isEmpty()) {
            return null;
        }
        JsonObject content = candidates.get(0).getAsJsonObject().getAsJsonObject("content");
        if (content == null) {
            return null;
        }
        JsonArray parts = content.getAsJsonArray("parts");
        if (parts == null || parts.isEmpty()) {
            return null;
        }
        for (JsonElement element : parts) {
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject part = element.getAsJsonObject();
            JsonElement thoughtEl = part.get("thought");
            boolean isThought = thoughtEl != null && !thoughtEl.isJsonNull() && thoughtEl.getAsBoolean();
            JsonElement textEl = part.get("text");
            if (!isThought && textEl != null && !textEl.isJsonNull()) {
                return stripMarkdownFences(textEl.getAsString());
            }
        }
        JsonElement fallbackText = parts.get(0).getAsJsonObject().get("text");
        if (fallbackText == null || fallbackText.isJsonNull()) {
            return null;
        }
        return stripMarkdownFences(fallbackText.getAsString());
    }

    private String stripMarkdownFences(String rawText) {
        String text = rawText == null ? "" : rawText.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) {
                text = text.substring(firstNewline + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
            text = text.trim();
        }
        return text;
    }

    private String buildRecommendPrompt(
            List<Destination> destinations,
            Integer budgetMillions,
            String companion,
            String moods,
            String note
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Bạn là chuyên gia tư vấn du lịch WayGo AI tại Việt Nam.\n");
        sb.append("Dưới đây là danh sách các điểm đến hiện có trong hệ thống:\n");
        for (Destination d : destinations) {
            sb.append("- id: \"").append(d.getId()).append("\"")
              .append(", name: \"").append(d.getName()).append("\"")
              .append(", place: \"").append(d.getPlace()).append("\"")
              .append(", price: \"").append(d.getPrice()).append("\"")
              .append(", topLabel: \"").append(d.getTopLabel()).append("\"")
              .append(", reason: \"").append(d.getReason()).append("\"\n");
        }
        sb.append("\nThông tin yêu cầu của người dùng:\n");
        sb.append("- Ngân sách dự kiến: ").append(budgetMillions != null ? budgetMillions + " triệu VNĐ/người" : "Linh hoạt").append("\n");
        sb.append("- Đi cùng: ").append(companion != null && !companion.isBlank() ? companion : "Không chỉ định").append("\n");
        sb.append("- Sở thích (moods): ").append(moods != null && !moods.isBlank() ? moods : "Không chỉ định").append("\n");
        sb.append("- Mong muốn đặc biệt: ").append(note != null && !note.isBlank() ? note : "Không có").append("\n\n");
        sb.append("Hãy chọn ra đúng 3 điểm đến phù hợp nhất từ danh sách trên (chỉ sử dụng đúng các giá trị 'id' có trong danh sách), ");
        sb.append("sắp xếp theo mức độ phù hợp giảm dần. ");
        sb.append("Trả về duy nhất một mảng JSON (JSON array) có đúng cấu trúc sau, không kèm văn bản ngoài JSON:\n");
        sb.append("[\n");
        sb.append("  {\"id\": \"danang\", \"match\": \"97%\", \"aiReason\": \"Lời giải thích ngắn gọn 1-2 câu bằng tiếng Việt giải thích trực tiếp vì sao nơi này hợp với ngân sách, người đi cùng và mong muốn của bạn.\"}\n");
        sb.append("]");
        return sb.toString();
    }

    private List<Destination> parseRecommendResponse(String rawText, List<Destination> availableDestinations) {
        JsonElement parsed = JsonParser.parseString(rawText);
        if (!parsed.isJsonArray()) {
            return List.of();
        }
        JsonArray items = parsed.getAsJsonArray();
        List<Destination> result = new ArrayList<>();
        Set<String> seenIds = new HashSet<>();

        for (JsonElement el : items) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String id = getJsonString(obj, "id", "");
            String match = getJsonString(obj, "match", "95%");
            String aiReason = getJsonString(obj, "aiReason", "");

            if (id.isEmpty() || seenIds.contains(id.toLowerCase(Locale.ROOT))) continue;
            if (!match.endsWith("%")) {
                match = match + "%";
            }

            for (Destination d : availableDestinations) {
                if (id.equalsIgnoreCase(d.getId())) {
                    seenIds.add(d.getId().toLowerCase(Locale.ROOT));
                    Destination copy = new Destination(
                            d.getId(),
                            d.getFirebaseId(),
                            d.getName(),
                            d.getPlace(),
                            d.getRating(),
                            d.getPrice(),
                            match,
                            !aiReason.isBlank() ? aiReason : d.getReason(),
                            d.getTopLabel(),
                            d.getImageUrl(),
                            d.getSyncedAt(),
                            d.getIsDeleted()
                    );
                    result.add(copy);
                    break;
                }
            }
        }
        return result;
    }

    private String buildActivityPrompt(String destinationName, String destinationPlace, int day) {
        return "Bạn là hướng dẫn viên bản địa WayGo AI.\n"
                + "Hãy thiết kế 3 hoạt động du lịch thực tế, hấp dẫn cho Ngày " + day
                + " tại \"" + destinationName + "\" (" + destinationPlace + ").\n"
                + "Trả về duy nhất một mảng JSON gồm đúng 3 phần tử theo cấu trúc:\n"
                + "[\n"
                + "  {\"time\": \"08:00\", \"title\": \"Tên hoạt động\", \"place\": \"Địa điểm cụ thể\", \"cost\": \"150.000đ\"}\n"
                + "]";
    }

    private List<Activity> parseActivityResponse(String rawText, String destinationId, int day) {
        JsonElement parsed = JsonParser.parseString(rawText);
        if (!parsed.isJsonArray()) {
            return List.of();
        }
        JsonArray items = parsed.getAsJsonArray();
        List<Activity> result = new ArrayList<>();
        long now = System.currentTimeMillis();
        int idx = 1;
        for (JsonElement el : items) {
            if (!el.isJsonObject()) continue;
            JsonObject obj = el.getAsJsonObject();
            String time = getJsonString(obj, "time", "09:00");
            String title = getJsonString(obj, "title", "");
            String place = getJsonString(obj, "place", "");
            String cost = getJsonString(obj, "cost", "Miễn phí");
            if (title.isBlank()) continue;

            String actId = "act_ai_" + destinationId + "_d" + day + "_" + idx;
            result.add(new Activity(actId, destinationId, day, time, title, place, cost, now));
            idx++;
        }
        return result;
    }

    private List<Activity> fallbackGenerateActivities(String destinationId, String destinationName, int day) {
        long now = System.currentTimeMillis();
        String placeName = destinationName != null && !destinationName.isBlank() ? destinationName : destinationId;
        return List.of(
                new Activity(
                        "act_ai_" + destinationId + "_d" + day + "_1",
                        destinationId,
                        day,
                        "08:30",
                        "Cà phê sáng & ngắm cảnh tại " + placeName,
                        "Trung tâm " + placeName,
                        "120.000đ",
                        now
                ),
                new Activity(
                        "act_ai_" + destinationId + "_d" + day + "_2",
                        destinationId,
                        day,
                        "14:00",
                        "Tham quan điểm nổi bật ngày " + day,
                        "Khu du lịch " + placeName,
                        "250.000đ",
                        now
                ),
                new Activity(
                        "act_ai_" + destinationId + "_d" + day + "_3",
                        destinationId,
                        day,
                        "19:00",
                        "Thưởng thức ẩm thực địa phương",
                        "Phố ẩm thực " + placeName,
                        "350.000đ",
                        now
                )
        );
    }

    private String fallbackChatResponse(String userMessage) {
        String q = userMessage.toLowerCase(Locale.ROOT);
        if (q.contains("đà nẵng") || q.contains("da nang")) {
            return "Đà Nẵng nổi bật với biển Mỹ Khê, bán đảo Sơn Trà và Bà Nà Hills. Bạn nên đi 3 ngày với ngân sách khoảng 3–5 triệu/người để kết hợp tắm biển và thưởng thức hải sản.";
        }
        if (q.contains("hội an") || q.contains("hoi an")) {
            return "Hội An đẹp nhất vào buổi chiều tối khi phố cổ lên đèn. Bạn đừng bỏ lỡ cao lầu, cơm gà Hội An và trải nghiệm thả hoa đăng trên sông Hoài.";
        }
        if (q.contains("hạ long") || q.contains("ha long")) {
            return "Ở Vịnh Hạ Long, lựa chọn lý tưởng nhất là tour du thuyền 2 ngày 1 đêm kết hợp chèo kayak qua hang Luồn và ngắm bình minh trên vịnh.";
        }
        if (q.contains("đà lạt") || q.contains("da lat")) {
            return "Đà Lạt có khí hậu se lạnh quanh năm, rất hợp nghỉ dưỡng cuối tuần với các quán cà phê view đồi thông và ẩm thực chợ đêm.";
        }
        if (q.contains("phú quốc") || q.contains("phu quoc")) {
            return "Phú Quốc thích hợp cho kỳ nghỉ biển 4–5 ngày với hoạt động lặn ngắm san hô, ngắm hoàng hôn và nghỉ dưỡng tại các resort ven biển.";
        }
        if (q.contains("chi phí") || q.contains("giá") || q.contains("ngân sách") || q.contains("tiền")) {
            return "Với các chuyến đi nội địa 3–4 ngày, ngân sách phổ biến thường từ 3 đến 6 triệu/người tùy khách sạn và vé máy bay. Bạn có thể dùng mục WAYGO AI để lọc điểm đến theo đúng mức ngân sách mong muốn!";
        }
        return "WayGo AI đã ghi nhận câu hỏi của bạn! Bạn có thể dùng tính năng 'Tìm chuyến đi hợp mood' để AI đề xuất điểm đến phù hợp ngân sách, hoặc bấm 'Nhờ Gemini AI tạo lịch trình' bên trong từng chuyến đi nhé.";
    }

    private String getJsonString(JsonObject obj, String member, String defaultValue) {
        if (obj.has(member) && !obj.get(member).isJsonNull()) {
            return obj.get(member).getAsString().trim();
        }
        return defaultValue;
    }
}
