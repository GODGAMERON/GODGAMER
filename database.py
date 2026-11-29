
import logging
from datetime import datetime, timezone

import asyncpg

from config import DATABASE_URL, DEFAULT_QUANTITY

logger = logging.getLogger(__name__)

_pool = None


# =========================================================
# DATABASE CONNECTION
# =========================================================

async def init_db():
    global _pool

    if _pool is not None:
        return

    database_url = DATABASE_URL.replace(
        "postgres://", "postgresql://", 1
    )

    _pool = await asyncpg.create_pool(
        dsn=database_url,
        min_size=1,
        max_size=10,
        command_timeout=60,
        timeout=60,
    )

    try:
        await _create_tables()
        logger.info("Database initialized successfully.")
    except Exception:
        await _pool.close()
        _pool = None
        logger.exception("Database initialization failed.")
        raise


async def close_db():
    global _pool

    if _pool is not None:
        await _pool.close()
        _pool = None
        logger.info("Database connection pool closed.")


async def get_pool():
    if _pool is None:
        raise RuntimeError(
            "Database pool is not initialized. Call init_db() first."
        )
    return _pool


# =========================================================
# TABLES AND MIGRATIONS
# =========================================================

async def _create_tables():
    pool = await get_pool()

    async with pool.acquire() as conn:
        await conn.execute("""
            CREATE TABLE IF NOT EXISTS channels (
                id BIGSERIAL PRIMARY KEY,
                chat_id BIGINT UNIQUE NOT NULL,
                username TEXT UNIQUE,
                title TEXT,
                channel_type TEXT NOT NULL DEFAULT 'public',
                invite_link TEXT,
                quantity BIGINT NOT NULL DEFAULT 500,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                automation_enabled BOOLEAN NOT NULL DEFAULT TRUE,
                added_by BIGINT,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            );

            CREATE TABLE IF NOT EXISTS smm_panels (
                id BIGSERIAL PRIMARY KEY,
                name TEXT UNIQUE NOT NULL,
                api_url TEXT NOT NULL,
                api_key TEXT NOT NULL,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                last_balance NUMERIC,
                currency TEXT,
                added_by BIGINT,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            );

            CREATE TABLE IF NOT EXISTS channel_services (
                id BIGSERIAL PRIMARY KEY,
                channel_id BIGINT NOT NULL
                    REFERENCES channels(id) ON DELETE CASCADE,
                panel_id BIGINT NOT NULL
                    REFERENCES smm_panels(id),
                service_id TEXT NOT NULL,
                service_name TEXT,
                quantity BIGINT NOT NULL DEFAULT 500,
                priority INTEGER NOT NULL DEFAULT 1,
                min_quantity BIGINT,
                max_quantity BIGINT,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                UNIQUE(channel_id, panel_id, service_id)
            );

            CREATE TABLE IF NOT EXISTS admins (
                id BIGSERIAL PRIMARY KEY,
                user_id BIGINT UNIQUE NOT NULL,
                is_active BOOLEAN NOT NULL DEFAULT TRUE,
                added_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            );

            CREATE TABLE IF NOT EXISTS admin_permissions (
                id BIGSERIAL PRIMARY KEY,
                admin_id BIGINT NOT NULL
                    REFERENCES admins(id) ON DELETE CASCADE,
                permission TEXT NOT NULL,
                is_allowed BOOLEAN NOT NULL DEFAULT FALSE,
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                UNIQUE(admin_id, permission)
            );

            CREATE TABLE IF NOT EXISTS channel_posts (
                id BIGSERIAL PRIMARY KEY,
                channel_id BIGINT NOT NULL
                    REFERENCES channels(id) ON DELETE CASCADE,
                telegram_message_id BIGINT NOT NULL,
                post_url TEXT,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                UNIQUE(channel_id, telegram_message_id)
            );

            CREATE TABLE IF NOT EXISTS orders (
                id BIGSERIAL PRIMARY KEY,
                post_id BIGINT
                    REFERENCES channel_posts(id) ON DELETE SET NULL,
                channel_service_id BIGINT
                    REFERENCES channel_services(id) ON DELETE SET NULL,
                panel_id BIGINT
                    REFERENCES smm_panels(id) ON DELETE SET NULL,
                external_order_id TEXT,
                service_id TEXT,
                quantity BIGINT NOT NULL DEFAULT 0,
                charge NUMERIC,
                status TEXT NOT NULL DEFAULT 'submitting',
                error_message TEXT,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            );

            CREATE TABLE IF NOT EXISTS quantity_logs (
                id BIGSERIAL PRIMARY KEY,
                channel_id BIGINT
                    REFERENCES channels(id) ON DELETE SET NULL,
                old_quantity BIGINT,
                new_quantity BIGINT NOT NULL,
                changed_by BIGINT,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            );

            CREATE INDEX IF NOT EXISTS idx_channels_active
                ON channels(is_active);

            CREATE INDEX IF NOT EXISTS idx_services_channel
                ON channel_services(channel_id);

            CREATE INDEX IF NOT EXISTS idx_services_panel
                ON channel_services(panel_id);

            CREATE INDEX IF NOT EXISTS idx_orders_status
                ON orders(status);

            CREATE INDEX IF NOT EXISTS idx_orders_external
                ON orders(external_order_id);

            CREATE INDEX IF NOT EXISTS idx_orders_created
                ON orders(created_at DESC);

            CREATE INDEX IF NOT EXISTS idx_posts_channel
                ON channel_posts(channel_id);
        """)

        # Safe additions for older database versions.
        migrations = [
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS username TEXT",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS title TEXT",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS channel_type TEXT DEFAULT 'public'",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS invite_link TEXT",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS quantity BIGINT DEFAULT 500",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS is_active BOOLEAN DEFAULT TRUE",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS automation_enabled BOOLEAN DEFAULT TRUE",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS added_by BIGINT",
            "ALTER TABLE channels ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT NOW()",

            "ALTER TABLE smm_panels ADD COLUMN IF NOT EXISTS last_balance NUMERIC",
            "ALTER TABLE smm_panels ADD COLUMN IF NOT EXISTS currency TEXT",
            "ALTER TABLE smm_panels ADD COLUMN IF NOT EXISTS added_by BIGINT",
            "ALTER TABLE smm_panels ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT NOW()",

            "ALTER TABLE channel_services ADD COLUMN IF NOT EXISTS quantity BIGINT DEFAULT 500",
            "ALTER TABLE channel_services ADD COLUMN IF NOT EXISTS service_name TEXT",
            "ALTER TABLE channel_services ADD COLUMN IF NOT EXISTS priority INTEGER DEFAULT 1",
            "ALTER TABLE channel_services ADD COLUMN IF NOT EXISTS min_quantity BIGINT",
            "ALTER TABLE channel_services ADD COLUMN IF NOT EXISTS max_quantity BIGINT",
            "ALTER TABLE channel_services ADD COLUMN IF NOT EXISTS is_active BOOLEAN DEFAULT TRUE",
            "ALTER TABLE channel_services ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT NOW()",

            "ALTER TABLE admins ADD COLUMN IF NOT EXISTS is_active BOOLEAN DEFAULT TRUE",
            "ALTER TABLE admin_permissions ADD COLUMN IF NOT EXISTS permission TEXT",
            "ALTER TABLE admin_permissions ADD COLUMN IF NOT EXISTS is_allowed BOOLEAN DEFAULT FALSE",
            "ALTER TABLE admin_permissions ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT NOW()",

            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS post_id BIGINT",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS channel_service_id BIGINT",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS panel_id BIGINT",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS external_order_id TEXT",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS service_id TEXT",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS quantity BIGINT DEFAULT 0",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS charge NUMERIC",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS status TEXT DEFAULT 'submitting'",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS error_message TEXT",
            "ALTER TABLE orders ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ DEFAULT NOW()",
        ]

        for statement in migrations:
            await conn.execute(statement)

        # Older databases may have used channel_username.
        channel_columns = await conn.fetch("""
            SELECT column_name
            FROM information_schema.columns
            WHERE table_name = 'channels'
        """)
        column_names = {row["column_name"] for row in channel_columns}

        if "channel_username" in column_names:
            await conn.execute("""
                UPDATE channels
                SET username = channel_username
                WHERE username IS NULL
                  AND channel_username IS NOT NULL
            """)

        await conn.execute("""
            CREATE UNIQUE INDEX IF NOT EXISTS idx_channels_chat_id
            ON channels(chat_id);

            CREATE UNIQUE INDEX IF NOT EXISTS idx_channels_username_lower
            ON channels(LOWER(username))
            WHERE username IS NOT NULL;

            CREATE UNIQUE INDEX IF NOT EXISTS idx_orders_post_service
            ON orders(post_id, channel_service_id)
            WHERE post_id IS NOT NULL
              AND channel_service_id IS NOT NULL;

            CREATE UNIQUE INDEX IF NOT EXISTS idx_admin_permissions_unique
            ON admin_permissions(admin_id, permission);
        """)


# =========================================================
# CHANNEL FUNCTIONS
# =========================================================

async def add_channel(
    username=None,
    chat_id=None,
    title=None,
    channel_type="public",
    invite_link=None,
    added_by=None,
):
    """
    Supports both:
      add_channel(username, chat_id, title, ...)
      add_channel(chat_id, title, channel_type="private", ...)
    """

    # Compatibility with the private_channels.py positional call.
    if (
        isinstance(username, int)
        and isinstance(chat_id, str)
        and title is None
    ):
        title = chat_id
        chat_id = username
        username = None

    if chat_id is None:
        raise ValueError("chat_id is required.")

    if username:
        username = str(username).strip().lstrip("@").lower() or None

    if title is not None:
        title = str(title).strip()

    if channel_type not in ("public", "private"):
        channel_type = "public"

    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            INSERT INTO channels (
                chat_id, username, title, channel_type,
                invite_link, quantity, is_active,
                automation_enabled, added_by
            )
            VALUES ($1, $2, $3, $4, $5, $6, TRUE, TRUE, $7)
            ON CONFLICT (chat_id) DO UPDATE SET
                username = COALESCE(EXCLUDED.username, channels.username),
                title = COALESCE(EXCLUDED.title, channels.title),
                channel_type = EXCLUDED.channel_type,
                invite_link = COALESCE(EXCLUDED.invite_link, channels.invite_link),
                updated_at = NOW()
            RETURNING *
        """,
            int(chat_id),
            username,
            title,
            channel_type,
            invite_link,
            max(1, int(DEFAULT_QUANTITY)),
            added_by,
        )

    return dict(row) if row else None


async def get_channel(identifier):
    pool = await get_pool()

    async with pool.acquire() as conn:
        if isinstance(identifier, int):
            row = await conn.fetchrow("""
                SELECT * FROM channels
                WHERE id = $1 OR chat_id = $1
                ORDER BY CASE WHEN id = $1 THEN 0 ELSE 1 END
                LIMIT 1
            """, identifier)
        else:
            value = str(identifier).strip()
            value = value.lstrip("@")

            row = await conn.fetchrow("""
                SELECT * FROM channels
                WHERE LOWER(COALESCE(username, '')) = LOWER($1)
                   OR invite_link = $2
                LIMIT 1
            """, value, str(identifier).strip())

    return dict(row) if row else None


async def get_all_channels(active_only=False):
    pool = await get_pool()

    async with pool.acquire() as conn:
        if active_only:
            rows = await conn.fetch("""
                SELECT * FROM channels
                WHERE is_active = TRUE
                ORDER BY id
            """)
        else:
            rows = await conn.fetch("""
                SELECT * FROM channels
                ORDER BY id
            """)

    return [dict(row) for row in rows]


async def remove_channel(identifier):
    channel = await get_channel(identifier)
    if not channel:
        return False

    pool = await get_pool()

    async with pool.acquire() as conn:
        result = await conn.execute("""
            UPDATE channels
            SET is_active = FALSE,
                automation_enabled = FALSE,
                updated_at = NOW()
            WHERE id = $1
        """, channel["id"])

    return result.endswith("1")


async def update_channel_status(identifier, is_active):
    channel = await get_channel(identifier)
    if not channel:
        return False

    pool = await get_pool()

    async with pool.acquire() as conn:
        result = await conn.execute("""
            UPDATE channels
            SET is_active = $2,
                updated_at = NOW()
            WHERE id = $1
        """, channel["id"], bool(is_active))

    return result.endswith("1")


async def set_channel_automation(identifier, enabled):
    channel = await get_channel(identifier)
    if not channel:
        return False

    pool = await get_pool()

    async with pool.acquire() as conn:
        result = await conn.execute("""
            UPDATE channels
            SET automation_enabled = $2,
                updated_at = NOW()
            WHERE id = $1
        """, channel["id"], bool(enabled))

    return result.endswith("1")


async def set_quantity(channel_id, quantity, changed_by=None):
    quantity = int(quantity)
    if quantity <= 0:
        raise ValueError("Quantity must be greater than zero.")

    pool = await get_pool()

    async with pool.acquire() as conn:
        async with conn.transaction():
            old = await conn.fetchval(
                "SELECT quantity FROM channels WHERE id = $1",
                channel_id,
            )

            if old is None:
                return False

            await conn.execute("""
                UPDATE channels
                SET quantity = $2, updated_at = NOW()
                WHERE id = $1
            """, channel_id, quantity)

            await conn.execute("""
                INSERT INTO quantity_logs (
                    channel_id, old_quantity, new_quantity, changed_by
                )
                VALUES ($1, $2, $3, $4)
            """, channel_id, old, quantity, changed_by)

    return True


async def get_quantity(channel_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        return await conn.fetchval(
            "SELECT quantity FROM channels WHERE id = $1",
            channel_id,
        )


# =========================================================
# PANEL FUNCTIONS
# =========================================================

async def add_panel(name, api_url, api_key, added_by=None):
    name = str(name).strip()
    api_url = str(api_url).strip()
    api_key = str(api_key).strip()

    if not name or not api_url or not api_key:
        raise ValueError("Panel name, API URL and API key are required.")

    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            INSERT INTO smm_panels (name, api_url, api_key, added_by)
            VALUES ($1, $2, $3, $4)
            ON CONFLICT (name) DO UPDATE SET
                api_url = EXCLUDED.api_url,
                api_key = EXCLUDED.api_key,
                is_active = TRUE,
                updated_at = NOW()
            RETURNING *
        """, name, api_url, api_key, added_by)

    return dict(row) if row else None


async def get_panel(panel_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            SELECT *, is_active AS active
            FROM smm_panels
            WHERE id = $1
        """, int(panel_id))

    return dict(row) if row else None


async def get_panel_by_name(name):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            SELECT *, is_active AS active
            FROM smm_panels
            WHERE LOWER(name) = LOWER($1)
        """, str(name).strip())

    return dict(row) if row else None


async def get_all_panels(active_only=False):
    pool = await get_pool()

    async with pool.acquire() as conn:
        if active_only:
            rows = await conn.fetch("""
                SELECT *, is_active AS active
                FROM smm_panels
                WHERE is_active = TRUE
                ORDER BY id
            """)
        else:
            rows = await conn.fetch("""
                SELECT *, is_active AS active
                FROM smm_panels
                ORDER BY id
            """)

    return [dict(row) for row in rows]


async def remove_panel(panel_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        result = await conn.execute("""
            UPDATE smm_panels
            SET is_active = FALSE, updated_at = NOW()
            WHERE id = $1
        """, int(panel_id))

    return result.endswith("1")


async def update_panel_balance(panel_id, balance, currency=None):
    pool = await get_pool()

    async with pool.acquire() as conn:
        result = await conn.execute("""
            UPDATE smm_panels
            SET last_balance = $2,
                currency = COALESCE($3, currency),
                updated_at = NOW()
            WHERE id = $1
        """, int(panel_id), balance, currency)

    return result.endswith("1")


# =========================================================
# CHANNEL SERVICE FUNCTIONS
# =========================================================

async def add_channel_service(
    channel_id,
    panel_id,
    service_id,
    service_name=None,
    priority=1,
    min_quantity=None,
    max_quantity=None,
    quantity=None,
):
    quantity = int(
        quantity if quantity is not None else DEFAULT_QUANTITY
    )

    if quantity <= 0:
        raise ValueError("Service quantity must be greater than zero.")

    service_id = str(service_id).strip()
    if not service_id:
        raise ValueError("Service ID is required.")

    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            INSERT INTO channel_services (
                channel_id, panel_id, service_id, service_name,
                priority, min_quantity, max_quantity, quantity, is_active
            )
            VALUES ($1, $2, $3, $4, $5, $6, $7, $8, TRUE)
            ON CONFLICT (channel_id, panel_id, service_id)
            DO UPDATE SET
                service_name = COALESCE(
                    EXCLUDED.service_name, channel_services.service_name
                ),
                priority = EXCLUDED.priority,
                min_quantity = EXCLUDED.min_quantity,
                max_quantity = EXCLUDED.max_quantity,
                quantity = EXCLUDED.quantity,
                is_active = TRUE,
                updated_at = NOW()
            RETURNING *
        """,
            int(channel_id),
            int(panel_id),
            service_id,
            service_name,
            int(priority),
            min_quantity,
            max_quantity,
            quantity,
        )

    return dict(row) if row else None


async def get_channel_services(channel_id, active_only=True):
    pool = await get_pool()

    async with pool.acquire() as conn:
        rows = await conn.fetch("""
            SELECT
                cs.*,
                cs.is_active AS active,
                p.name AS panel_name,
                p.api_url,
                p.api_key,
                p.is_active AS panel_active
            FROM channel_services cs
            JOIN smm_panels p ON p.id = cs.panel_id
            WHERE cs.channel_id = $1
              AND ($2 = FALSE OR (cs.is_active = TRUE AND p.is_active = TRUE))
            ORDER BY cs.priority ASC, cs.id ASC
        """, int(channel_id), bool(active_only))

    return [dict(row) for row in rows]


async def set_channel_service_quantity(
    channel_id,
    service_id,
    quantity,
    panel_id=None,
):
    quantity = int(quantity)

    if quantity <= 0:
        raise ValueError("Quantity must be greater than zero.")

    pool = await get_pool()

    async with pool.acquire() as conn:
        if panel_id is None:
            result = await conn.execute("""
                UPDATE channel_services
                SET quantity = $3, updated_at = NOW()
                WHERE channel_id = $1
                  AND service_id = $2
                  AND is_active = TRUE
            """, int(channel_id), str(service_id), quantity)
        else:
            result = await conn.execute("""
                UPDATE channel_services
                SET quantity = $4, updated_at = NOW()
                WHERE channel_id = $1
                  AND service_id = $2
                  AND panel_id = $3
                  AND is_active = TRUE
            """,
                int(channel_id),
                str(service_id),
                int(panel_id),
                quantity,
            )

    return int(result.split()[-1]) > 0


async def remove_channel_service(
    channel_id,
    service_id,
    panel_id=None,
):
    pool = await get_pool()

    async with pool.acquire() as conn:
        if panel_id is None:
            result = await conn.execute("""
                UPDATE channel_services
                SET is_active = FALSE, updated_at = NOW()
                WHERE channel_id = $1
                  AND service_id = $2
                  AND is_active = TRUE
            """, int(channel_id), str(service_id))
        else:
            result = await conn.execute("""
                UPDATE channel_services
                SET is_active = FALSE, updated_at = NOW()
                WHERE channel_id = $1
                  AND service_id = $2
                  AND panel_id = $3
                  AND is_active = TRUE
            """,
                int(channel_id),
                str(service_id),
                int(panel_id),
            )

    return int(result.split()[-1]) > 0


# =========================================================
# ADMIN AND PERMISSION FUNCTIONS
# =========================================================

async def add_admin(user_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            INSERT INTO admins (user_id, is_active)
            VALUES ($1, TRUE)
            ON CONFLICT (user_id) DO UPDATE SET is_active = TRUE
            RETURNING *
        """, int(user_id))

    return dict(row) if row else None


async def remove_admin(user_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        result = await conn.execute("""
            UPDATE admins
            SET is_active = FALSE
            WHERE user_id = $1
        """, int(user_id))

    return result.endswith("1")


async def get_admin(user_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            SELECT *
            FROM admins
            WHERE user_id = $1 AND is_active = TRUE
        """, int(user_id))

    return dict(row) if row else None


async def get_all_admins():
    pool = await get_pool()

    async with pool.acquire() as conn:
        rows = await conn.fetch("""
            SELECT *
            FROM admins
            ORDER BY added_at DESC
        """)

    return [dict(row) for row in rows]


async def set_admin_permission(admin_id, permission, is_allowed):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            INSERT INTO admin_permissions (
                admin_id, permission, is_allowed, updated_at
            )
            SELECT id, $2, $3, NOW()
            FROM admins
            WHERE id = $1 AND is_active = TRUE
            ON CONFLICT (admin_id, permission)
            DO UPDATE SET
                is_allowed = EXCLUDED.is_allowed,
                updated_at = NOW()
            RETURNING *
        """, int(admin_id), str(permission), bool(is_allowed))

    return dict(row) if row else None


# Backward-compatible plural function name.
async def set_admin_permissions(admin_id, permission, is_allowed):
    return await set_admin_permission(
        admin_id, permission, is_allowed
    )


async def get_admin_permissions(admin_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        rows = await conn.fetch("""
            SELECT permission, is_allowed
            FROM admin_permissions
            WHERE admin_id = $1
        """, int(admin_id))

    return {
        row["permission"]: bool(row["is_allowed"])
        for row in rows
    }


# =========================================================
# CHANNEL POST FUNCTIONS
# =========================================================

async def record_post(channel_id, telegram_message_id, post_url=None):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            INSERT INTO channel_posts (
                channel_id, telegram_message_id, post_url
            )
            VALUES ($1, $2, $3)
            ON CONFLICT (channel_id, telegram_message_id)
            DO NOTHING
            RETURNING *
        """,
            int(channel_id),
            int(telegram_message_id),
            post_url,
        )

    return dict(row) if row else None


async def get_post(channel_id, telegram_message_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            SELECT *
            FROM channel_posts
            WHERE channel_id = $1
              AND telegram_message_id = $2
        """, int(channel_id), int(telegram_message_id))

    return dict(row) if row else None


# =========================================================
# ORDER FUNCTIONS
# =========================================================

async def create_order(
    service_id,
    quantity,
    panel_id=None,
    post_id=None,
    channel_service_id=None,
    external_order_id=None,
    charge=None,
    status="submitting",
):
    quantity = int(quantity)

    if quantity <= 0:
        raise ValueError("Order quantity must be greater than zero.")

    pool = await get_pool()

    async with pool.acquire() as conn:
        if post_id is not None and channel_service_id is not None:
            row = await conn.fetchrow("""
                INSERT INTO orders (
                    service_id, quantity, panel_id, post_id,
                    channel_service_id, external_order_id,
                    charge, status
                )
                VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
                ON CONFLICT (post_id, channel_service_id)
                WHERE post_id IS NOT NULL
                  AND channel_service_id IS NOT NULL
                DO NOTHING
                RETURNING *
            """,
                str(service_id),
                quantity,
                panel_id,
                post_id,
                channel_service_id,
                external_order_id,
                charge,
                status,
            )
        else:
            row = await conn.fetchrow("""
                INSERT INTO orders (
                    service_id, quantity, panel_id, post_id,
                    channel_service_id, external_order_id,
                    charge, status
                )
                VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
                RETURNING *
            """,
                str(service_id),
                quantity,
                panel_id,
                post_id,
                channel_service_id,
                external_order_id,
                charge,
                status,
            )

    return dict(row) if row else None


async def update_order_status(
    order_id,
    status,
    external_order_id=None,
    charge=None,
    error_message=None,
):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            UPDATE orders
            SET status = $2,
                external_order_id = COALESCE($3, external_order_id),
                charge = COALESCE($4, charge),
                error_message = $5,
                updated_at = NOW()
            WHERE id = $1
            RETURNING *
        """,
            int(order_id),
            str(status),
            str(external_order_id) if external_order_id is not None else None,
            charge,
            error_message,
        )

    return dict(row) if row else None


async def get_order(order_id):
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            SELECT
                o.*,
                p.name AS panel_name,
                p.api_url,
                p.api_key,
                cs.service_name
            FROM orders o
            LEFT JOIN smm_panels p ON p.id = o.panel_id
            LEFT JOIN channel_services cs ON cs.id = o.channel_service_id
            WHERE o.id = $1
        """, int(order_id))

    return dict(row) if row else None


async def get_orders(limit=20, status=None):
    pool = await get_pool()
    limit = max(1, min(int(limit), 500))

    async with pool.acquire() as conn:
        if status:
            rows = await conn.fetch("""
                SELECT
                    o.*,
                    p.name AS panel_name
                FROM orders o
                LEFT JOIN smm_panels p ON p.id = o.panel_id
                WHERE LOWER(o.status) = LOWER($1)
                ORDER BY o.created_at DESC
                LIMIT $2
            """, str(status), limit)
        else:
            rows = await conn.fetch("""
                SELECT
                    o.*,
                    p.name AS panel_name
                FROM orders o
                LEFT JOIN smm_panels p ON p.id = o.panel_id
                ORDER BY o.created_at DESC
                LIMIT $1
            """, limit)

    return [dict(row) for row in rows]


# =========================================================
# REPORT FUNCTIONS
# =========================================================

async def get_report_summary(hours=24, channel_id=None):
    hours = max(1, int(hours))
    pool = await get_pool()

    async with pool.acquire() as conn:
        row = await conn.fetchrow("""
            SELECT
                COUNT(*)::BIGINT AS total_orders,

                COUNT(*) FILTER (
                    WHERE LOWER(status) IN ('completed', 'complete')
                )::BIGINT AS completed_orders,

                COUNT(*) FILTER (
                    WHERE LOWER(status) IN (
                        'pending', 'processing', 'in_progress',
                        'partial', 'submitting'
                    )
                )::BIGINT AS pending_orders,

                COUNT(*) FILTER (
                    WHERE LOWER(status) IN (
                        'failed', 'canceled', 'cancelled', 'refunded'
                    )
                )::BIGINT AS failed_orders,

                COALESCE(SUM(quantity), 0)::BIGINT AS total_quantity,

                COALESCE(SUM(charge), 0) AS total_spent

            FROM orders o
            LEFT JOIN channel_posts cp ON cp.id = o.post_id
            WHERE o.created_at >= NOW() - ($1 * INTERVAL '1 hour')
              AND ($2::BIGINT IS NULL OR cp.channel_id = $2)
        """, hours, channel_id)

    return dict(row) if row else {}


async def get_report(hours=24, channel_id=None):
    return await get_report_summary(
        hours=hours,
        channel_id=channel_id,
    )


# =========================================================
# DATABASE HEALTH
# =========================================================

async def database_health():
    pool = await get_pool()

    async with pool.acquire() as conn:
        return await conn.fetchval("SELECT 1")


logger.info("Database module loaded.")
