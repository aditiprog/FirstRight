"""Reads the database address from settings and the tables from app/models.py."""
from logging.config import fileConfig

from alembic import context
from sqlalchemy import text

import app.models  # noqa: F401  (fills Base.metadata)
from app.db import Base, engine

if context.config.config_file_name:
    fileConfig(context.config.config_file_name, disable_existing_loggers=False)

# Tables that belong to PostGIS. Without this, autogenerate would try to delete them.
EXTENSION_TABLES = text(
    "SELECT c.relname FROM pg_class c JOIN pg_depend d ON d.objid = c.oid "
    "WHERE d.classid = 'pg_class'::regclass AND d.deptype = 'e' AND c.relkind = 'r'"
)

with engine.connect() as connection:
    extension_tables = set(connection.scalars(EXTENSION_TABLES))
    connection.rollback()

    def include_name(name, type_, parent_names) -> bool:
        return not (type_ == "table" and name in extension_tables)

    context.configure(
        connection=connection, target_metadata=Base.metadata, include_name=include_name
    )
    with context.begin_transaction():
        context.run_migrations()
