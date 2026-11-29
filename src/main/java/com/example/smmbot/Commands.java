
package com.example.smmbot;

import com.fasterxml.jackson.databind.JsonNode;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

public final class Commands {

    private Commands() {
    }

    private static final Set<String> PERMISSIONS = Set.of(
            "channel_management",
            "quantity_management",
            "reports",
            "panel_management",
            "service_management",
            "order_management",
            "automation_management",
            "system_management"
    );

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
                case "/setchannelid" -> setChannelId(userId, chatId, parts);

                case "/addpanel" -> addPanel(userId, chatId, parts);
                case "/syncservices" -> syncServices(userId, chatId, parts);
                case "/assign" -> assignService(userId, chatId, parts);

                case "/channels" -> listChannels(userId, chatId);
                case "/panels" -> listPanels(userId, chatId);
                case "/services" -> listServices(userId, chatId, parts);

                case "/addadmin" -> addAdmin(userId, chatId, parts);
                case "/removeadmin" -> removeAdmin(userId, chatId, parts);
                case "/setpermission" -> setPermission(userId, chatId, parts);
                case "/removepermission" -> removePermission(userId, chatId, parts);
                case "/permissions" -> listPermissions(userId, chatId, parts);

                default -> reply(chatId, "Unknown command. Use /help.");
            }

        } catch (NumberFormatException e) {
            safeReply(message, "Invalid number. Please check your command arguments.");
        } catch (Exception e) {
            e.printStackTrace();
            safeReply(message, "Command failed: " + e.getMessage());
        }
    }

    private static void safeReply(JsonNode message, String text) {
        try {
            long chatId = message.path("chat").path("id").asLong();
            if (chatId != 0) {
                reply(chatId, text);
            }
        } catch (Exception ignored) {
            System.err.println("Could not send command error message.");
        }
    }

    private static void showHelp(long chatId) throws Exception {

        String help = """
                TELEGRAM SMM BOT COMMANDS

                CHANNELS:
                /addchannel @username
                /setchannelid CHANNEL_DB_ID TELEGRAM_CHANNEL_ID
                /channels

                PANELS:
                /addpanel NAME API_URL API_KEY
                /panels
                /syncservices PANEL_ID
                /services PANEL_ID

                SERVICE ASSIGNMENT:
                /assign CHANNEL_DB_ID SERVICE_DB_ID QUANTITY

                OWNER ONLY - ADMINS:
                /addadmin USER_ID
                /removeadmin USER_ID
                /setpermission USER_ID PERMISSION
                /removepermission USER_ID PERMISSION
                /permissions USER_ID

                AVAILABLE PERMISSIONS:
                channel_management
                quantity_management
                reports
                panel_management
                service_management
                order_management
                automation_management
                system_management

                Example:
                /assign 1 5 100
                /setpermission 123456 reports
                """;

        reply(chatId, help);
    }

    private static boolean isOwner(long userId) {
        return userId == Config.OWNER_ID;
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
                FROM admins a
                JOIN admin_permissions ap ON ap.user_id = a.user_id
                WHERE a.user_id = ?
                  AND ap.permission = ?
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
            reply(chatId, "You do not have permission: " + permission);
            return false;
        }

        return true;
    }

    private static boolean requireOwner(
            long userId,
            long chatId
    ) throws Exception {

        if (!isOwner(userId)) {
            reply(chatId, "Only the owner can use this command.");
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

        if (username.isEmpty()) {
            reply(chatId, "Invalid channel username.");
            return;
        }

        String select = """
                SELECT id FROM channels
                WHERE LOWER(channel_username) = LOWER(?)
                LIMIT 1
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement find = connection.prepareStatement(select)) {

            find.setString(1, username);

            try (ResultSet rs = find.executeQuery()) {

                if (rs.next()) {

                    long id = rs.getLong("id");

                    try (PreparedStatement update = connection.prepareStatement(
                            "UPDATE channels SET is_active = TRUE WHERE id = ?"
                    )) {
                        update.setLong(1, id);
                        update.executeUpdate();
                    }

                    reply(chatId,
                            "Channel already exists and is now active.\n"
                                    + "Database ID: " + id
                                    + "\nUsername: @" + username);
                    return;
                }
            }

            String insert = """
                    INSERT INTO channels (
                        channel_username,
                        is_active
                    )
                    VALUES (?, TRUE)
                    RETURNING id
                    """;

            try (PreparedStatement statement =
                         connection.prepareStatement(insert)) {

                statement.setString(1, username);

                try (ResultSet rs = statement.executeQuery()) {
                    if (rs.next()) {
                        reply(chatId,
                                "Channel added successfully and is active.\n"
                                        + "Database ID: " + rs.getLong("id")
                                        + "\nUsername: @" + username
                                        + "\nNow set its Telegram ID using /setchannelid.");
                    }
                }
            }
        }
    }

    private static void setChannelId(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requirePermission(userId, chatId, "channel_management")) {
            return;
        }

        if (parts.length < 3) {
            reply(chatId,
                    "Usage: /setchannelid CHANNEL_DB_ID TELEGRAM_CHANNEL_ID");
            return;
        }

        long channelDbId = Long.parseLong(parts[1]);
        long telegramChannelId = Long.parseLong(parts[2]);

        if (telegramChannelId >= 0) {
            reply(chatId,
                    "Telegram channel ID should normally be a negative number, such as -1001234567890.");
            return;
        }

        String query = """
                UPDATE channels
                SET channel_id = ?,
                    is_active = TRUE
                WHERE id = ?
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setLong(1, telegramChannelId);
            statement.setLong(2, channelDbId);

            int updated = statement.executeUpdate();

            reply(chatId, updated > 0
                    ? "Telegram channel ID saved successfully. Channel is active."
                    : "Channel database ID not found.");

        } catch (SQLException e) {
            if ("23505".equals(e.getSQLState())) {
                reply(chatId, "This Telegram channel ID is already assigned to another channel.");
            } else {
                throw e;
            }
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

        JsonNode services = HttpApi.panelRequest(apiUrl, apiKey, params);

        if (!services.isArray()) {
            reply(chatId, "Panel returned an invalid services response.");
            return;
        }

        int count = 0;

        String insert = """
                INSERT INTO services (
                    panel_id, service_id, name, type, category,
                    rate, min_quantity, max_quantity, is_active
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

                if (serviceId.isEmpty()) {
                    continue;
                }

                statement.setLong(1, panelId);
                statement.setString(2, serviceId);
                statement.setString(3, name);
                statement.setString(4, service.path("type").asText(""));
                statement.setString(5, service.path("category").asText(""));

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
            reply(chatId, "Usage: /assign CHANNEL_DB_ID SERVICE_DB_ID QUANTITY");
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
                    channel_id, service_id, quantity, is_active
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

            int changed = statement.executeUpdate();

            reply(chatId, changed > 0
                    ? "Service assigned successfully.\nQuantity: " + quantity
                    : "Service assignment failed.");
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
                result.append("Database ID: ").append(rs.getLong("id"))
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

        if (!requireOwner(userId, chatId)) {
            return;
        }

        if (parts.length < 2) {
            reply(chatId, "Usage: /addadmin USER_ID");
            return;
        }

        long adminId = Long.parseLong(parts[1]);

        if (adminId <= 0 || adminId == Config.OWNER_ID) {
            reply(chatId, "Invalid admin ID. Owner cannot be added as an admin.");
            return;
        }

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "INSERT INTO admins(user_id) VALUES (?) ON CONFLICT DO NOTHING"
             )) {

            statement.setLong(1, adminId);
            int inserted = statement.executeUpdate();

            reply(chatId, inserted > 0
                    ? "Admin added successfully: " + adminId
                    : "This user is already an admin: " + adminId);
        }
    }

    private static void removeAdmin(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requireOwner(userId, chatId)) {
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
                    ? "Admin removed successfully. Their permissions were also removed."
                    : "Admin not found.");
        }
    }

    private static void setPermission(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requireOwner(userId, chatId)) {
            return;
        }

        if (parts.length < 3) {
            reply(chatId, "Usage: /setpermission USER_ID PERMISSION");
            return;
        }

        long adminId = Long.parseLong(parts[1]);
        String permission = parts[2].toLowerCase();

        if (!PERMISSIONS.contains(permission)) {
            reply(chatId, "Invalid permission.\nAvailable:\n"
                    + String.join("\n", PERMISSIONS));
            return;
        }

        if (adminId == Config.OWNER_ID) {
            reply(chatId, "Owner already has all permissions.");
            return;
        }

        try (Connection connection = Database.getConnection()) {

            try (PreparedStatement check = connection.prepareStatement(
                    "SELECT 1 FROM admins WHERE user_id = ?"
            )) {
                check.setLong(1, adminId);

                try (ResultSet rs = check.executeQuery()) {
                    if (!rs.next()) {
                        reply(chatId, "Admin not found. Add admin first using /addadmin.");
                        return;
                    }
                }
            }

            String query = """
                    INSERT INTO admin_permissions(user_id, permission)
                    VALUES (?, ?)
                    ON CONFLICT (user_id, permission) DO NOTHING
                    """;

            try (PreparedStatement statement = connection.prepareStatement(query)) {
                statement.setLong(1, adminId);
                statement.setString(2, permission);
                statement.executeUpdate();
            }
        }

        reply(chatId,
                "Permission assigned successfully.\n"
                        + "Admin: " + adminId
                        + "\nPermission: " + permission);
    }

    private static void removePermission(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requireOwner(userId, chatId)) {
            return;
        }

        if (parts.length < 3) {
            reply(chatId, "Usage: /removepermission USER_ID PERMISSION");
            return;
        }

        long adminId = Long.parseLong(parts[1]);
        String permission = parts[2].toLowerCase();

        if (!PERMISSIONS.contains(permission)) {
            reply(chatId, "Invalid permission name.");
            return;
        }

        String query = """
                DELETE FROM admin_permissions
                WHERE user_id = ? AND permission = ?
                """;

        try (Connection connection = Database.getConnection();
             PreparedStatement statement = connection.prepareStatement(query)) {

            statement.setLong(1, adminId);
            statement.setString(2, permission);

            int deleted = statement.executeUpdate();

            reply(chatId, deleted > 0
                    ? "Permission removed successfully."
                    : "This permission was not assigned to that admin.");
        }
    }

    private static void listPermissions(
            long userId,
            long chatId,
            String[] parts
    ) throws Exception {

        if (!requireOwner(userId, chatId)) {
            return;
        }

        if (parts.length < 2) {
            reply(chatId, "Usage: /permissions USER_ID");
            return;
        }

        long adminId = Long.parseLong(parts[1]);

        StringBuilder result = new StringBuilder();
        result.append("ADMIN PERMISSIONS\n\n");
        result.append("Admin ID: ").append(adminId).append("\n");

        try (Connection connection = Database.getConnection()) {

            try (PreparedStatement check = connection.prepareStatement(
                    "SELECT 1 FROM admins WHERE user_id = ?"
            )) {
                check.setLong(1, adminId);

                try (ResultSet rs = check.executeQuery()) {
                    if (!rs.next()) {
                        reply(chatId, "Admin not found.");
                        return;
                    }
                }
            }

            try (PreparedStatement statement = connection.prepareStatement(
                    "SELECT permission FROM admin_permissions WHERE user_id = ? ORDER BY permission"
            )) {

                statement.setLong(1, adminId);

                try (ResultSet rs = statement.executeQuery()) {

                    boolean found = false;

                    while (rs.next()) {
                        found = true;
                        result.append("✓ ")
                                .append(rs.getString("permission"))
                                .append("\n");
                    }

                    if (!found) {
                        result.append("No permissions assigned.");
                    }
                }
            }
        }

        reply(chatId, result.toString());
    }

    private static void reply(
            long chatId,
            String message
    ) throws Exception {

        HttpApi.sendMessage(chatId, message);
    }
}

