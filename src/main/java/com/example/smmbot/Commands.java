
package com.example.smmbot;

import com.fasterxml.jackson.databind.JsonNode;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;

public final class Commands {

    private Commands() {
    }

    public static void handle(JsonNode message) {

        try {
            JsonNode from = message.path("from");
            JsonNode chat = message.path("chat");

            if (!from.hasNonNull("id") || !chat.hasNonNull("id")) {
                return;
            }

            long userId = from.path("id").asLong();
            long chatId = chat.path("id").asLong();

            String text = message.path("text").asText("").trim();

            if (!text.startsWith("/")) {
                return;
            }

            String[] parts = text.split("\\s+");
            String command = parts[0].split("@")[0].toLowerCase();

            switch (command) {

                case "/start" -> reply(chatId,
                        "Welcome to Telegram SMM Bot.\nUse /help to see commands.");

                case "/help" -> showHelp(chatId);

                case "/addchannel" -> addChannel(userId, chatId, parts);

                case "/addpanel" -> addPanel(userId, chatId, parts);

                case "/syncservices" -> syncServices(userId, chatId, parts);

                case "/assign" -> assignService(userId, chatId, parts);

                case "/channels" -> listChannels(userId, chatId);

                case "/panels" -> listPanels(userId, chatId);

                case "/services" -> listServices(userId, chatId, parts);

                case "/addadmin" -> addAdmin(userId, chatId, parts);

                case "/removeadmin" -> removeAdmin(userId, chatId, parts);

                default -> reply(chatId, "Unknown command. Use /help.");
            }

        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private static void showHelp(long chatId) throws Exception {

        String help = """
                TELEGRAM SMM BOT COMMANDS

                /addchannel @username
                /addpanel NAME API_URL API_KEY
                /syncservices PANEL_ID
                /assign CHANNEL_ID SERVICE_ID QUANTITY
                /channels
                /panels
                /services PANEL_ID

                OWNER ONLY:
                /addadmin USER_ID
                /removeadmin USER_ID

                Example:
                /assign 1 5 100
                """;

        reply(chatId, help);
    }

    private static boolean isOwner(long userId) {
        return userId == Config.OWNER_ID;
    }

    private static boolean isAdmin(long userId) throws SQLException {

        if (isOwner(userId)) {
            return true;
        }

        String query = "SELECT 1 FROM admins WHERE user_id = ?";

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setLong(1, userId);

            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static boolean hasPermission(
            long userId,
            String permission
    ) throws SQLException {

        if (isOwner(userId)) {
            return true;
        }

        String query = """
                SELECT 1
                FROM admin_permissions
                WHERE user_id = ?
                  AND permission = ?
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setLong(1, userId);
            statement.setString(2, permission);

            try (ResultSet rs = statement.executeQuery()) {
                return rs.next();
            }
        }
    }

    private static boolean requirePermission(
            long userId,
            long chatId,
            String permission
    ) throws Exception {

        if (!hasPermission(userId, permission)) {
            reply(chatId, "You do not have permission to use this command.");
            return false;
        }

        return true;
    }

    private static void addChannel(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requirePermission(userId, chatId, "channel_management")) {
            return;
        }

        if (parts.length < 2) {
            reply(chatId, "Usage: /addchannel @username");
            return;
        }

        String username = parts[1].replace("@", "").trim();

        String query = """
                INSERT INTO channels (
                    channel_username,
                    is_active
                )
                VALUES (?, TRUE)
                ON CONFLICT (channel_id)
                DO NOTHING
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setString(1, username);
            statement.executeUpdate();

            reply(chatId,
                    "Channel saved as active: @" + username
                    + "\nImportant: Set its numeric Telegram channel ID in the database before automation can match posts.");
        }
    }

    private static void addPanel(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requirePermission(userId, chatId, "panel_management")) {
            return;
        }

        if (parts.length < 4) {
            reply(chatId, "Usage: /addpanel NAME API_URL API_KEY");
            return;
        }

        String name = parts[1];
        String apiUrl = parts[2];
        String apiKey = parts[3];

        String query = """
                INSERT INTO panels (name, api_url, api_key, is_active)
                VALUES (?, ?, ?, TRUE)
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setString(1, name);
            statement.setString(2, apiUrl);
            statement.setString(3, apiKey);

            statement.executeUpdate();

            reply(chatId, "Panel added successfully: " + name);
        }
    }

    private static void syncServices(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requirePermission(userId, chatId, "service_management")) {
            return;
        }

        if (parts.length < 2) {
            reply(chatId, "Usage: /syncservices PANEL_ID");
            return;
        }

        long panelId = Long.parseLong(parts[1]);

        String apiUrl;
        String apiKey;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT api_url, api_key FROM panels WHERE id = ? AND is_active = TRUE"
             )) {

            statement.setLong(1, panelId);

            try (ResultSet rs = statement.executeQuery()) {
                if (!rs.next()) {
                    reply(chatId, "Panel not found or inactive.");
                    return;
                }

                apiUrl = rs.getString("api_url");
                apiKey = rs.getString("api_key");
            }
        }

        Map<String, String> params = new LinkedHashMap<>();
        params.put("action", "services");

        JsonNode services = HttpApi.panelRequest(
                apiUrl,
                apiKey,
                params
        );

        if (!services.isArray()) {
            reply(chatId, "Panel returned an invalid services response.");
            return;
        }

        int count = 0;

        String insert = """
                INSERT INTO services (
                    panel_id,
                    service_id,
                    name,
                    type,
                    category,
                    rate,
                    min_quantity,
                    max_quantity,
                    is_active
                )
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, TRUE)
                ON CONFLICT (panel_id, service_id)
                DO UPDATE SET
                    name = EXCLUDED.name,
                    type = EXCLUDED.type,
                    category = EXCLUDED.category,
                    rate = EXCLUDED.rate,
                    min_quantity = EXCLUDED.min_quantity,
                    max_quantity = EXCLUDED.max_quantity,
                    is_active = TRUE
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(insert)) {

            for (JsonNode service : services) {

                String serviceId = service.path("service").asText("");
                String name = service.path("name").asText("Unknown");
                String type = service.path("type").asText("");
                String category = service.path("category").asText("");

                if (serviceId.isEmpty()) {
                    continue;
                }

                statement.setLong(1, panelId);
                statement.setString(2, serviceId);
                statement.setString(3, name);
                statement.setString(4, type);
                statement.setString(5, category);

                if (service.hasNonNull("rate")) {
                    statement.setBigDecimal(6, service.path("rate").decimalValue());
                } else {
                    statement.setNull(6, java.sql.Types.NUMERIC);
                }

                statement.setLong(7, service.path("min").asLong(1));
                statement.setLong(8, service.path("max").asLong(0));

                statement.addBatch();
                count++;
            }

            statement.executeBatch();
        }

        reply(chatId, "Services synced successfully. Total: " + count);
    }

    private static void assignService(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requirePermission(userId, chatId, "quantity_management")) {
            return;
        }

        if (parts.length < 4) {
            reply(chatId, "Usage: /assign CHANNEL_ID SERVICE_ID QUANTITY");
            return;
        }

        long channelId = Long.parseLong(parts[1]);
        long serviceId = Long.parseLong(parts[2]);
        long quantity = Long.parseLong(parts[3]);

        if (quantity <= 0) {
            reply(chatId, "Quantity must be greater than zero.");
            return;
        }

        String query = """
                INSERT INTO channel_services (
                    channel_id,
                    service_id,
                    quantity,
                    is_active
                )
                VALUES (?, ?, ?, TRUE)
                ON CONFLICT (channel_id, service_id)
                DO UPDATE SET
                    quantity = EXCLUDED.quantity,
                    is_active = TRUE
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setLong(1, channelId);
            statement.setLong(2, serviceId);
            statement.setLong(3, quantity);

            statement.executeUpdate();

            reply(chatId, "Service assigned successfully.\nQuantity: " + quantity);
        }
    }

    private static void listChannels(
            long userId,
            long chatId
    ) throws Exception {

        if (!requirePermission(userId, chatId, "channel_management")) {
            return;
        }

        StringBuilder result = new StringBuilder("CHANNELS\n\n");

        try (Connection connection = Database.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT id, channel_username, channel_id, is_active FROM channels ORDER BY id"
             )) {

            while (rs.next()) {
                result.append("ID: ").append(rs.getLong("id"))
                        .append("\nUsername: @")
                        .append(rs.getString("channel_username"))
                        .append("\nTelegram ID: ")
                        .append(rs.getObject("channel_id"))
                        .append("\nActive: ")
                        .append(rs.getBoolean("is_active"))
                        .append("\n\n");
            }
        }

        reply(chatId, result.toString());
    }

    private static void listPanels(
            long userId,
            long chatId
    ) throws Exception {

        if (!requirePermission(userId, chatId, "panel_management")) {
            return;
        }

        StringBuilder result = new StringBuilder("SMM PANELS\n\n");

        try (Connection connection = Database.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT id, name, is_active FROM panels ORDER BY id"
             )) {

            while (rs.next()) {
                result.append("ID: ").append(rs.getLong("id"))
                        .append("\nName: ").append(rs.getString("name"))
                        .append("\nActive: ").append(rs.getBoolean("is_active"))
                        .append("\n\n");
            }
        }

        reply(chatId, result.toString());
    }

    private static void listServices(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requirePermission(userId, chatId, "service_management")) {
            return;
        }

        if (parts.length < 2) {
            reply(chatId, "Usage: /services PANEL_ID");
            return;
        }

        long panelId = Long.parseLong(parts[1]);

        StringBuilder result = new StringBuilder("SERVICES\n\n");

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT id, service_id, name, rate FROM services WHERE panel_id = ? ORDER BY id"
             )) {

            statement.setLong(1, panelId);

            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    result.append("Database ID: ").append(rs.getLong("id"))
                            .append("\nPanel Service ID: ")
                            .append(rs.getString("service_id"))
                            .append("\nName: ").append(rs.getString("name"))
                            .append("\nRate: ").append(rs.getBigDecimal("rate"))
                            .append("\n\n");
                }
            }
        }

        reply(chatId, result.toString());
    }

    private static void addAdmin(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!isOwner(userId)) {
            reply(chatId, "Only the owner can add admins.");
            return;
        }

        if (parts.length < 2) {
            reply(chatId, "Usage: /addadmin USER_ID");
            return;
        }

        long adminId = Long.parseLong(parts[1]);

        if (adminId == Config.OWNER_ID) {
            reply(chatId, "Owner cannot be added as an admin.");
            return;
        }

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO admins(user_id) VALUES (?) ON CONFLICT DO NOTHING"
             )) {

            statement.setLong(1, adminId);
            statement.executeUpdate();
        }

        reply(chatId,
                "Admin added: " + adminId
                + "\nNo permissions have been assigned yet.");
    }

    private static void removeAdmin(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!isOwner(userId)) {
            reply(chatId, "Only the owner can remove admins.");
            return;
        }

        if (parts.length < 2) {
            reply(chatId, "Usage: /removeadmin USER_ID");
            return;
        }

        long adminId = Long.parseLong(parts[1]);

        if (adminId == Config.OWNER_ID) {
            reply(chatId, "Owner cannot be removed.");
            return;
        }

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "DELETE FROM admins WHERE user_id = ?"
             )) {

            statement.setLong(1, adminId);
            int deleted = statement.executeUpdate();

            reply(chatId, deleted > 0
                    ? "Admin removed successfully."
                    : "Admin not found.");
        }
    }

    private static void reply(
            long chatId,
            String message
    ) throws Exception {

        HttpApi.sendMessage(chatId, message);
    }
}
