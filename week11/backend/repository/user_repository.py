import sqlite3
from contextlib import closing
from pathlib import Path


def initialize_database(database: Path) -> None:
    database.parent.mkdir(parents=True, exist_ok=True)
    with closing(sqlite3.connect(database)) as connection, connection:
        connection.execute("""
            CREATE TABLE IF NOT EXISTS users (
                id INTEGER PRIMARY KEY,
                email TEXT NOT NULL UNIQUE,
                password_hash TEXT NOT NULL
            )
        """)


def create_user(database: Path, email: str, password_hash: str) -> bool:
    with closing(sqlite3.connect(database)) as connection, connection:
        result = connection.execute(
            """
            INSERT INTO users (email, password_hash)
            VALUES (?, ?)
            ON CONFLICT(email) DO NOTHING
            """,
            (email, password_hash),
        )
        return result.rowcount == 1


def find_password_hash(database: Path, email: str) -> str | None:
    with closing(sqlite3.connect(database)) as connection:
        row = connection.execute(
            "SELECT password_hash FROM users WHERE email = ?",
            (email,),
        ).fetchone()
    return row[0] if row is not None else None