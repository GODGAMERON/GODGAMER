
package com.example.smmbot;

import com.fasterxml.jackson.databind.JsonNode;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class Automation {

    private Automation() {
    }

    private static final class OrderStatusTask {
        final long orderDbId;
        final String panelOrderId;
        final String apiUrl;
        final String apiKey;

        OrderStatusTask(
                long orderDbId,
                String panelOrderId,
                String apiUrl,
                String apiKey
        ) {
            this.orderDbId = orderDbId;
            this.panelOrderId = panelOrderId;
            this.apiUrl = apiUrl;
            this.apiKey = apiKey;
        }
    }

    public static void processChannelPost(JsonNode post) {
        try {
            JsonNode chat = post.path("chat");

            long telegramChannelId = chat.path("id").asLong();
            long postId = post.path("message_id").asLong();

            if (telegramChannelId == 0 || postId == 0) {
                return;
            }

            String username = chat.path("username").asText("");
            String targetUrl = createTargetUrl(
                    telegramChannelId,
                    username,
                    postId
            );

            if (targetUrl.isEmpty()) {
                System.err.println(
                        "Could not create target URL for channel "
                                + telegramChannelId
                );
                return;
            }

            processAssignedServices(
                    telegramChannelId,
                    postId,
                    targetUrl
            );

        } catch (Exception e) {
            System.err.println(
                    "Channel post processing failed: " + e.getMessage()
            );
            e.printStackTrace();
        }
    }

    private static String createTargetUrl(
            long channelId,
            String username,
            long postId
    ) {
        if (username != null && !username.trim().isEmpty()) {
            String cleanUsername = username.trim().replaceFirst("^@", "");

            return "https://t.me/"
                    + cleanUsername
                    + "/"
                    + postId;
        }

        String channelIdText = String.valueOf(channelId);

        if (channelIdText.startsWith("-100")) {
            String internalId = channelIdText.substring(4);

            if (!internalId.isEmpty()) {
                return "https://t.me/c/"
                        + internalId
                        + "/"
                        + postId;
            }
        }

        return "";
    }

    private static void processAssignedServices(
            long telegramChannelId,
            long postId,
            String targetUrl
    ) throws SQLException {

        String query = """
                SELECT
                    c.id AS channel_db_id,
                    cs.service_id AS service_db_id,
                    cs.quantity,
                    s.service_id AS panel_service_id,
                    p.api_url,
                    p.api_key
                FROM channels c
                JOIN channel_services cs ON cs.channel_id = c.id
                JOIN services s ON s.id = cs.service_id
                JOIN panels p ON p.id = s.panel_id
                WHERE c.channel_id = ?
                  AND c.is_active = TRUE
                  AND cs.is_active = TRUE
                  AND s.is_active = TRUE
                  AND p.is_active = TRUE
                ORDER BY cs.id
                """;

        List<Map<String, Object>> assignedServices = new ArrayList<>();

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setLong(1, telegramChannelId);

            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    Map<String, Object> service = new LinkedHashMap<>();

                    service.put("channelDbId", rs.getLong("channel_db_id"));
                    service.put("serviceDbId", rs.getLong("service_db_id"));
                    service.put("quantity", rs.getLong("quantity"));
                    service.put(
                            "panelServiceId",
                            rs.getString("panel_service_id")
                    );
                    service.put("apiUrl", rs.getString("api_url"));
                    service.put("apiKey", rs.getString("api_key"));

                    assignedServices.add(service);
                }
            }
        }

        for (Map<String, Object> service : assignedServices) {
            createOrder(
                    (Long) service.get("channelDbId"),
                    (Long) service.get("serviceDbId"),
                    postId,
                    (Long) service.get("quantity"),
                    targetUrl,
                    (String) service.get("panelServiceId"),
                    (String) service.get("apiUrl"),
                    (String) service.get("apiKey")
            );
        }
    }

    private static void createOrder(
            long channelDbId,
            long serviceDbId,
            long postId,
            long quantity,
            String targetUrl,
            String panelServiceId,
            String apiUrl,
            String apiKey
    ) {

        if (quantity <= 0 || targetUrl == null || targetUrl.isEmpty()) {
            return;
        }

        long orderDbId;

        String insert = """
                INSERT INTO orders (
                    channel_id,
                    service_id,
                    post_id,
                    quantity,
                    target_url,
                    status
                )
                VALUES (?, ?, ?, ?, ?, 'pending')
                ON CONFLICT (channel_id, post_id, service_id)
                DO NOTHING
                RETURNING id
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(insert)) {

            statement.setLong(1, channelDbId);
            statement.setLong(2, serviceDbId);
            statement.setLong(3, postId);
            statement.setLong(4, quantity);
            statement.setString(5, targetUrl);

            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    return;
                }

                orderDbId = rs.getLong("id");
            }

        } catch (SQLException e) {
            System.err.println(
                    "Could not create order: " + e.getMessage()
            );
            return;
        }

        try {
            Map<String, String> params = new LinkedHashMap<>();

            params.put("action", "add");
            params.put("service", panelServiceId);
            params.put("link", targetUrl);
            params.put("quantity", String.valueOf(quantity));

            JsonNode result = HttpApi.panelRequest(
                    apiUrl,
                    apiKey,
                    params
            );

            if (result == null || result.has("error")) {
                String error = result == null
                        ? "Empty response from panel"
                        : result.path("error").asText("Panel returned an error");

                updateOrder(orderDbId, "failed", null, null, null, error);
                return;
            }

            String panelOrderId = result.path("order").asText("");

            if (panelOrderId.isEmpty()) {
                updateOrder(
                        orderDbId,
                        "failed",
                        null,
                        null,
                        null,
                        "Panel did not return an order ID"
                );
                return;
            }

            savePanelOrder(orderDbId, panelOrderId);

        } catch (Exception e) {
            updateOrder(
                    orderDbId,
                    "failed",
                    null,
                    null,
                    null,
                    e.getMessage()
            );
        }
    }

    private static void savePanelOrder(
            long orderDbId,
            String panelOrderId
    ) throws SQLException {

        String query = """
                UPDATE orders
                SET panel_order_id = ?,
                    status = 'processing',
                    error_message = NULL,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setString(1, panelOrderId);
            statement.setLong(2, orderDbId);

            statement.executeUpdate();
        }
    }

    private static void updateOrder(
            long orderDbId,
            String status,
            BigDecimal charge,
            Long startCount,
            Long remains,
            String error
    ) {

        String query = """
                UPDATE orders
                SET status = ?,
                    charge = COALESCE(?, charge),
                    start_count = COALESCE(?, start_count),
                    remains = COALESCE(?, remains),
                    error_message = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setString(1, status);
            statement.setBigDecimal(2, charge);

            if (startCount == null) {
                statement.setNull(3, java.sql.Types.BIGINT);
            } else {
                statement.setLong(3, startCount);
            }

            if (remains == null) {
                statement.setNull(4, java.sql.Types.BIGINT);
            } else {
                statement.setLong(4, remains);
            }

            statement.setString(5, error);
            statement.setLong(6, orderDbId);

            statement.executeUpdate();

        } catch (SQLException e) {
            System.err.println(
                    "Order update failed: " + e.getMessage()
            );
        }
    }

    public static void checkPendingOrders() {

        String query = """
                SELECT
                    o.id,
                    o.panel_order_id,
                    p.api_url,
                    p.api_key
                FROM orders o
                JOIN services s ON s.id = o.service_id
                JOIN panels p ON p.id = s.panel_id
                WHERE o.panel_order_id IS NOT NULL
                  AND o.status IN ('pending', 'processing', 'partial')
                ORDER BY o.id
                """;

        List<OrderStatusTask> tasks = new ArrayList<>();

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query);
             ResultSet rs = statement.executeQuery()) {

            while (rs.next()) {
                tasks.add(new OrderStatusTask(
                        rs.getLong("id"),
                        rs.getString("panel_order_id"),
                        rs.getString("api_url"),
                        rs.getString("api_key")
                ));
            }

        } catch (SQLException e) {
            System.err.println(
                    "Could not load pending orders: " + e.getMessage()
            );
            return;
        }

        for (OrderStatusTask task : tasks) {
            checkSingleOrder(task);
        }
    }

    private static void checkSingleOrder(OrderStatusTask task) {

        Map<String, String> params = new LinkedHashMap<>();

        params.put("action", "status");
        params.put("order", task.panelOrderId);

        try {
            JsonNode result = HttpApi.panelRequest(
                    task.apiUrl,
                    task.apiKey,
                    params
            );

            if (result == null || result.has("error")) {
                System.err.println(
                        "Panel status error for order "
                                + task.orderDbId
                );
                return;
            }

            String status = result.path("status")
                    .asText("processing")
                    .trim()
                    .toLowerCase();

            if (!isKnownStatus(status)) {
                System.err.println(
                        "Unknown status for order " + task.orderDbId
                );
                return;
            }

            if (status.equals("cancelled")) {
                status = "canceled";
            }

            BigDecimal charge = result.hasNonNull("charge")
                    ? result.path("charge").decimalValue()
                    : null;

            Long startCount = result.hasNonNull("start_count")
                    ? result.path("start_count").asLong()
                    : null;

            Long remains = result.hasNonNull("remains")
                    ? result.path("remains").asLong()
                    : null;

            updateOrder(
                    task.orderDbId,
                    status,
                    charge,
                    startCount,
                    remains,
                    null
            );

        } catch (Exception e) {
            System.err.println(
                    "Status check failed for order "
                            + task.orderDbId
                            + ": "
                            + e.getMessage()
            );
        }
    }

    private static boolean isKnownStatus(String status) {
        return status.equals("pending")
                || status.equals("processing")
                || status.equals("completed")
                || status.equals("partial")
                || status.equals("canceled")
                || status.equals("cancelled")
                || status.equals("failed");
    }
}

