"""Database operation for changing one admin permission."""

import logging

logger = logging.getLogger(__name__)


async def set_admin_permission(admin_id, permission, is_allowed):
    """
    Insert or update one permission for an existing admin.

    admin_id: internal admins.id value (not Telegram user_id)
    permission: permission key, for example "channel_management"
    is_allowed: True to enable, False to disable
    """
    # Import lazily to avoid circular imports during module loading.
    from database import get_pool

    db = get_pool()
    if db is None:
        raise RuntimeError("Database pool is not initialized. Call init_db() first.")

    async with db.acquire() as conn:
        return await conn.fetchrow(
            """
            INSERT INTO admin_permissions (
                admin_id, permission, is_allowed
            )
            VALUES ($1, $2, $3)
            ON CONFLICT (admin_id, permission)
            DO UPDATE SET
                is_allowed = EXCLUDED.is_allowed,
                updated_at = NOW()
            RETURNING *
            """,
            admin_id,
            permission,
            bool(is_allowed),
        )
