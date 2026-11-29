
package com.example.smmbot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

public final class HttpApi {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    private static final String TELEGRAM_URL =
            "https://api.telegram.org/bot" + Config.BOT_TOKEN + "/";

    private HttpApi() {
    }

    private static String postForm(
            String url,
            Map<String, String> params
    ) throws IOException, InterruptedException {

        StringBuilder body = new StringBuilder();

        for (Map.Entry<String, String> entry : params.entrySet()) {

            if (!body.isEmpty()) {
                body.append("&");
            }

            body.append(URLEncoder.encode(
                    entry.getKey(),
                    StandardCharsets.UTF_8
            ));

            body.append("=");

            body.append(URLEncoder.encode(
                    entry.getValue(),
                    StandardCharsets.UTF_8
            ));
        }

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header(
                        "Content-Type",
                        "application/x-www-form-urlencoded"
                )
                .POST(HttpRequest.BodyPublishers.ofString(body.toString()))
                .build();

        HttpResponse<String> response = CLIENT.send(
                request,
                HttpResponse.BodyHandlers.ofString()
        );

        if (response.statusCode() < 200
                || response.statusCode() >= 300) {

            throw new IOException(
                    "HTTP error " + response.statusCode()
                            + ": " + response.body()
            );
        }

        return response.body();
    }

    public static JsonNode telegram(
            String method,
            Map<String, String> params
    ) throws IOException, InterruptedException {

        String response = postForm(
                TELEGRAM_URL + method,
                params
        );

        JsonNode result = MAPPER.readTree(response);

        if (!result.path("ok").asBoolean(false)) {

            throw new IOException(
                    "Telegram API error: "
                            + result.path("description").asText()
            );
        }

        return result.path("result");
    }

    public static void deleteWebhook()
            throws IOException, InterruptedException {

        Map<String, String> params = new LinkedHashMap<>();

        params.put("drop_pending_updates", "false");

        telegram("deleteWebhook", params);

        System.out.println("Telegram webhook removed successfully.");
    }

    public static JsonNode getUpdates(long offset)
            throws IOException, InterruptedException {

        Map<String, String> params = new LinkedHashMap<>();

        params.put("offset", String.valueOf(offset));
        params.put("timeout", "30");
        params.put(
                "allowed_updates",
                "[\"message\",\"channel_post\"]"
        );

        return telegram("getUpdates", params);
    }

    public static void sendMessage(
            long chatId,
            String message
    ) throws IOException, InterruptedException {

        Map<String, String> params = new LinkedHashMap<>();

        params.put("chat_id", String.valueOf(chatId));
        params.put("text", message);

        telegram("sendMessage", params);
    }

    public static JsonNode panelRequest(
            String apiUrl,
            String apiKey,
            Map<String, String> params
    ) throws IOException, InterruptedException {

        Map<String, String> requestParams = new LinkedHashMap<>();

        requestParams.put("key", apiKey);
        requestParams.putAll(params);

        String response = postForm(apiUrl, requestParams);

        return MAPPER.readTree(response);
    }

    public static ObjectNode object() {
        return MAPPER.createObjectNode();
    }

    public static JsonNode parse(String json)
            throws IOException {

        return MAPPER.readTree(json);
    }
}

