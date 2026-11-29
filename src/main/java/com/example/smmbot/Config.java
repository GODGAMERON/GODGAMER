
package com.example.smmbot;

public final class Config {

    private Config() {
    }

    public static final String BOT_TOKEN =
            required("BOT_TOKEN");

    public static final long OWNER_ID =
            Long.parseLong(required("OWNER_ID"));

    public static final String DATABASE_URL =
            required("DATABASE_URL");

    public static final int POLL_SECONDS =
            integerEnv("POLL_SECONDS", 25);

    public static final int STATUS_INTERVAL_SECONDS =
            integerEnv("STATUS_INTERVAL_SECONDS", 60);

    public static final String JDBC_URL =
            normalizeDatabaseUrl(DATABASE_URL);

    private static String required(String name) {
        String value = System.getenv(name);

        if (value == null || value.trim().isEmpty()) {
            throw new IllegalStateException(
                    "Missing environment variable: " + name
            );
        }

        return value.trim();
    }

    private static int integerEnv(String name, int defaultValue) {
        String value = System.getenv(name);

        if (value == null || value.trim().isEmpty()) {
            return defaultValue;
        }

        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException e) {
            throw new IllegalStateException(
                    "Invalid integer environment variable: " + name
            );
        }
    }

    private static String normalizeDatabaseUrl(String url) {
        if (url.startsWith("postgres://")) {
            return url.replaceFirst(
                    "^postgres://",
                    "jdbc:postgresql://"
            );
        }

        if (url.startsWith("postgresql://")) {
            return url.replaceFirst(
                    "^postgresql://",
                    "jdbc:postgresql://"
            );
        }

        return url;
    }
}
