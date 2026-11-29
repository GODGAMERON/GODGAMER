# Telegram SMM Automation Bot — Java

Java 17, Maven, PostgreSQL, Telegram Bot API long polling, and standard SMM API v2.

## Included behavior
- Owner-only admin management. Admins cannot create/remove admins or edit Owner.
- Granular admin permissions: channel_management, quantity_management, reports,
  panel_management, service_management, order_management, automation_management,
  system_management.
- Multiple panels and services, per-channel service mapping and independent quantity.
- Each new channel post creates a separate order for each active mapped service.
  A pending order does not block orders for later posts.
- Background polling of pending/processing/partial orders.
- PostgreSQL tables are initialized automatically.

## Railway
1. Push this project to GitHub and deploy it on Railway.
2. Add Railway PostgreSQL.
3. Add variables: BOT_TOKEN, OWNER_ID, DATABASE_URL.
4. Build: `mvn clean package`
5. Start: `java -jar target/telegram-smm-bot-1.0.0.jar`

`DATABASE_URL` must be a PostgreSQL JDBC-compatible URL. Railway commonly provides
`postgresql://...`; use `?sslmode=require` if needed.

## First setup and important limitations
- Add the bot as administrator in every channel it must monitor.
- `/addchannel @username` creates a placeholder row. You must set its numeric
  Telegram channel ID in PostgreSQL before channel posts can be matched:
  `UPDATE channels SET channel_id=-1001234567890 WHERE channel_username='channelname';`
  Obtain the ID from a channel-post update/log or a Telegram ID utility.
- Add a panel: `/addpanel NAME API_URL API_KEY`
- Sync services: `/syncservices PANEL_DB_ID`
- Assign a service: `/assign CHANNEL_DB_ID SERVICE_DB_ID QUANTITY`
- Panel API must support common SMM API v2 form actions `services`, `add`, `status`.
  Different panel response formats may require adjustment in `HttpApi.java` and
  `Automation.java`.
- Test using a separate bot and database before replacing a live Python deployment.
  This is a fresh Java implementation with a normalized schema, not a migration
  of the existing Python database. Back up and migrate old data deliberately.
- Private channel numeric IDs can be entered directly in the `channels.channel_id`
  column after creating the channel row. Bot must be channel administrator.
- Keep API keys and bot token private.
