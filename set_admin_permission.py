
import logging

logger = logging.getLogger(__name__)


async def set_admin_permission(
    admin_id: int,
    permission: str,
    is_allowed: bool,
):
    """
    Admin ki ek permission database mein add/update karta hai.

    admin_id: admins table ka internal ID
    permission: permission ka naam
    is_allowed: True = ON, False = OFF
    """

    from database import get_pool

    db = get_pool()

    if db is None:
        raise RuntimeError(
            "Database pool is not initialized. "
            "Call init_db() first."
        )

    async with db.acquire() as conn:
        result = await conn.fetchrow(
            """
            INSERT INTO admin_permissions (
                admin_id,
                permission,
                is_allowed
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

    logger.info(
        "Admin permission updated: admin_id=%s permission=%s allowed=%s",
        admin_id,
        permission,
        is_allowed,
    )

    return result
