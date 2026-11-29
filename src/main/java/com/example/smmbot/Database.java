
package com.example.smmbot;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;

public final class Database {

    private Database() {
    }

    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(Config.JDBC_URL);
    }

    public static void initialize() throws SQLException {

        String[] queries = {

            """
            CREATE TABLE IF NOT EXISTS admins (
                user_id BIGINT PRIMARY KEY,
                added_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """,

            """
            CREATE TABLE IF NOT EXISTS admin_permissions (
                user_id BIGINT NOT NULL REFERENCES admins(user_id)
                    ON DELETE CASCADE,
                permission VARCHAR(100) NOT NULL,
                PRIMARY KEY (user_id, permission)
            )
            """,

            """
            CREATE TABLE IF NOT EXISTS panels (
                id BIGSERIAL PRIMARY KEY,
                name VARCHAR(255) NOT NULL,
                api_url TEXT NOT NULL,
                api_key TEXT NOT NULL,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """,

            """
            CREATE TABLE IF NOT EXISTS services (
                id BIGSERIAL PRIMARY KEY,
                panel_id BIGINT NOT NULL REFERENCES panels(id)
                    ON DELETE CASCADE,
                service_id VARCHAR(100) NOT NULL,
                name TEXT NOT NULL,
                type VARCHAR(100),
                category TEXT,
                rate NUMERIC(18,6),
                min_quantity BIGINT DEFAULT 1,
                max_quantity BIGINT DEFAULT 0,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                UNIQUE(panel_id, service_id)
            )
            """,

            """
            CREATE TABLE IF NOT EXISTS channels (
                id BIGSERIAL PRIMARY KEY,
                channel_id BIGINT UNIQUE,
                channel_username VARCHAR(255),
                channel_title TEXT,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
            )
            """,

            """
            CREATE TABLE IF NOT EXISTS channel_services (
                id BIGSERIAL PRIMARY KEY,
                channel_id BIGINT NOT NULL REFERENCES channels(id)
                    ON DELETE CASCADE,
                service_id BIGINT NOT NULL REFERENCES services(id)
                    ON DELETE CASCADE,
                quantity BIGINT NOT NULL DEFAULT 1,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                UNIQUE(channel_id, service_id),
                CHECK (quantity > 0)
            )
            """,

            """
            CREATE TABLE IF NOT EXISTS orders (
                id BIGSERIAL PRIMARY KEY,
                channel_id BIGINT NOT NULL REFERENCES channels(id),
                service_id BIGINT NOT NULL REFERENCES services(id),
                post_id BIGINT NOT NULL,
                panel_order_id VARCHAR(100),
                quantity BIGINT NOT NULL,
                target_url TEXT,
                status VARCHAR(50) NOT NULL DEFAULT 'pending',
                charge NUMERIC(18,6),
                start_count BIGINT,
                remains BIGINT,
                error_message TEXT,
                created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                UNIQUE(channel_id, post_id, service_id)
            )
            """,

            """
            CREATE INDEX IF NOT EXISTS idx_orders_status
            ON orders(status)
            """,

            """
            CREATE INDEX IF NOT EXISTS idx_orders_created
            ON orders(created_at)
            """,

            """
            CREATE INDEX IF NOT EXISTS idx_orders_channel
            ON orders(channel_id)
            """,

            """
            CREATE INDEX IF NOT EXISTS idx_channels_active
            ON channels(is_active)
            """,

            """
            CREATE INDEX IF NOT EXISTS idx_channel_services_active
            ON channel_services(is_active)
            """,

            """
            CREATE INDEX IF NOT EXISTS idx_orders_panel_order
            ON orders(panel_order_id)
            """,

            """
            CREATE TABLE IF NOT EXISTS bot_settings (
                setting_key VARCHAR(100) PRIMARY KEY,
                setting_value TEXT
            )
            """
        };

        try (Connection connection = getConnection();
             Statement statement = connection.createStatement()) {

            for (int i = 0; i < queries.length; i++) {
                try {
                    statement.execute(queries[i]);
                } catch (SQLException e) {
                    throw new SQLException(
                        "Database initialization failed at query "
                        + (i + 1) + ": " + e.getMessage(),
                        e
                    );
                }
            }
        }

        System.out.println("Database initialized successfully.");
    }
}
