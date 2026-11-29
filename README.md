
# Telegram SMM Automation Bot

Java 17 based Telegram SMM automation bot using PostgreSQL.

## Requirements

- Java 17
- Maven 3.9+
- PostgreSQL
- Telegram Bot Token

## Environment Variables

Set these variables in Railway:

- `BOT_TOKEN`
- `OWNER_ID`
- `DATABASE_URL`
- `POLL_SECONDS` (default: 25)
- `STATUS_INTERVAL_SECONDS` (default: 60)

## Project Structure

```text
src/main/java/com/example/smmbot/
    Config.java
    Database.java
    HttpApi.java
    Automation.java
    Commands.java
    Main.java
```

## Build

```bash
mvn clean package -DskipTests
```

## Run

```bash
java -jar target/telegram-smm-bot-1.0.0.jar
```

## Railway

Deploy using the Dockerfile in the project root.
Configure the required environment variables in Railway.

Note: Verify all bot commands, panel API compatibility, and database behavior before production use.
