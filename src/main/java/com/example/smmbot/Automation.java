
package com.example.smmbot;

import com.fasterxml.jackson.databind.JsonNode;

import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Automation {

    private Automation() {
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
            String targetUrl = username.isEmpty()
                    ? ""
                    : "https://t.me/" + username + "/" + postId;

            processAssignedServices(
                    telegramChannelId,
                    postId,
                    targetUrl
            );

        } catch (Exception e) {
            System.err.println("Channel post processing failed: " + e.getMessage());
            e.printStackTrace();
        }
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
                    s.name AS service_name,
                    p.id AS panel_id,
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
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setLong(1, telegramChannelId);

            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {

                    long channelDbId = rs.getLong("channel_db_id");
                    long serviceDbId = rs.getLong("service_db_id");
                    long quantity = rs.getLong("quantity");

                    String panelServiceId =
                            rs.getString("panel_service_id");

                    String apiUrl = rs.getString("api_url");
                    String apiKey = rs.getString("api_key");

                    createOrder(
                            channelDbId,
                            serviceDbId,
                            postId,
                            quantity,
                            targetUrl,
                            panelServiceId,
                            apiUrl,
                            apiKey
                    );
                }
            }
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
            System.err.println("Could not create order: " + e.getMessage());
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

            if (result.has("error")) {
                updateOrder(
                        orderDbId,
                        "failed",
                        null,
                        result.path("error").asText()
                );
                return;
            }

            String panelOrderId = result.path("order").asText("");

            if (panelOrderId.isEmpty()) {
                updateOrder(
                        orderDbId,
                        "failed",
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
            String error
    ) {

        String query = """
                UPDATE orders
                SET status = ?,
                    charge = COALESCE(?, charge),
                    error_message = ?,
                    updated_at = CURRENT_TIMESTAMP
                WHERE id = ?
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setString(1, status);
            statement.setBigDecimal(2, charge);
            statement.setString(3, error);
            statement.setLong(4, orderDbId);

            statement.executeUpdate();

        } catch (SQLException e) {
            System.err.println("Order update failed: " + e.getMessage());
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

        try (Connection connection = Database.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(query)) {

            while (rs.next()) {

                long orderDbId = rs.getLong("id");
                String panelOrderId = rs.getString("panel_order_id");

                Map<String, String> params = new LinkedHashMap<>();

                params.put("action", "status");
                params.put("order", panelOrderId);

                try {
                    JsonNode result = HttpApi.panelRequest(
                            rs.getString("api_url"),
                            rs.getString("api_key"),
                            params
                    );

                    String status = result.path("status").asText("processing")
                            .toLowerCase();

                    if (!isKnownStatus(status)) {
                        status = "processing";
                    }

                    BigDecimal charge = result.hasNonNull("charge")
                            ? result.path("charge").decimalValue()
                            : null;

                    updateOrder(orderDbId, status, charge, null);

                } catch (Exception e) {
                    System.err.println(
                            "Status check failed for order "
                                    + orderDbId + ": " + e.getMessage()
                    );
                }
            }

        } catch (SQLException e) {
            System.err.println("Could not load pending orders: " + e.getMessage());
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
