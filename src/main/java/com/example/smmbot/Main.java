
package com.example.smmbot;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

public class Main {

    private static final AtomicBoolean RUNNING = new AtomicBoolean(true);

    private static final ScheduledExecutorService SCHEDULER =
            Executors.newScheduledThreadPool(2);

    public static void main(String[] args) {

        System.out.println("Starting Telegram SMM Bot...");

        Runtime.getRuntime().addShutdownHook(
                new Thread(Main::shutdown)
        );

        try {
            Database.initialize();

            System.out.println("Database connected successfully.");

            // Remove any existing webhook before long polling.
            HttpApi.deleteWebhook();

            startAutomation();
            startTelegramPolling();

        } catch (Exception e) {
            System.err.println("Bot startup failed.");
            e.printStackTrace();
            System.exit(1);
        }
    }

    private static void startAutomation() {

        SCHEDULER.scheduleWithFixedDelay(
                () -> {
                    try {
                        Automation.checkPendingOrders();
                    } catch (Exception e) {
                        System.err.println(
                                "Order automation error: " + e.getMessage()
                        );
                    }
                },
                10,
                Config.STATUS_INTERVAL_SECONDS,
                TimeUnit.SECONDS
        );

        System.out.println("Order status automation started.");
    }

    private static void startTelegramPolling() throws Exception {

        long offset = 0;

        System.out.println("Telegram polling started.");

        while (RUNNING.get()) {

            try {
                JsonNode updates = HttpApi.getUpdates(offset);

                if (updates == null || !updates.isArray()) {
                    Thread.sleep(1000);
                    continue;
                }

                for (JsonNode update : updates) {

                    if (!RUNNING.get()) {
                        break;
                    }

                    long updateId = update.path("update_id").asLong(-1);

                    try {
                        if (update.has("message")) {
                            Commands.handle(update.path("message"));
                        }

                        if (update.has("channel_post")) {
                            Automation.processChannelPost(
                                    update.path("channel_post")
                            );
                        }

                        // Advance offset only after processing this update.
                        if (updateId >= 0) {
                            offset = updateId + 1;
                        }

                    } catch (Exception e) {
                        System.err.println(
                                "Update processing error: " + e.getMessage()
                        );
                        e.printStackTrace();

                        // Avoid repeatedly processing the same bad update.
                        if (updateId >= 0) {
                            offset = updateId + 1;
                        }
                    }
                }

            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;

            } catch (Exception e) {
                System.err.println(
                        "Telegram polling error: " + e.getMessage()
                );

                try {
                    Thread.sleep(Config.POLL_SECONDS * 1000L);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
        }
    }

    private static void shutdown() {

        System.out.println("Stopping Telegram SMM Bot...");

        RUNNING.set(false);

        SCHEDULER.shutdown();

        try {
            if (!SCHEDULER.awaitTermination(10, TimeUnit.SECONDS)) {
                SCHEDULER.shutdownNow();
            }
        } catch (InterruptedException e) {
            SCHEDULER.shutdownNow();
            Thread.currentThread().interrupt();
        }

        System.out.println("Bot stopped.");
    }
}

