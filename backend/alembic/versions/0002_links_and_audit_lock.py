"""link users to ambulances, and make audit_events append-only

Revision ID: 0002
Revises: 0001
"""
from alembic import op

revision = "0002"
down_revision = "0001"
branch_labels = None
depends_on = None


def upgrade() -> None:
    # The Docker image already has PostGIS in the main database. The test database needs it too.
    op.execute("CREATE EXTENSION IF NOT EXISTS postgis")

    # users and ambulances point at each other, so this link waits until both tables exist.
    op.create_foreign_key(
        "fk_users_ambulance_id_ambulances", "users", "ambulances", ["ambulance_id"], ["id"]
    )

    op.execute(
        """
        CREATE FUNCTION block_audit_change() RETURNS trigger LANGUAGE plpgsql AS $$
        BEGIN
            RAISE EXCEPTION 'audit_events is append-only';
        END;
        $$
        """
    )
    op.execute(
        """
        CREATE TRIGGER audit_events_append_only
        BEFORE UPDATE OR DELETE OR TRUNCATE ON audit_events
        FOR EACH STATEMENT EXECUTE FUNCTION block_audit_change()
        """
    )


def downgrade() -> None:
    op.execute("DROP TRIGGER audit_events_append_only ON audit_events")
    op.execute("DROP FUNCTION block_audit_change()")
    op.drop_constraint("fk_users_ambulance_id_ambulances", "users", type_="foreignkey")
