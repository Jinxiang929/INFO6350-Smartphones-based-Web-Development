import hmac
import sqlite3
from contextlib import closing
from pathlib import Path
from time import time


def initialize_otp_table(database: Path) -> None:
    with closing(sqlite3.connect(database)) as connection, connection:
        connection.execute("""
            CREATE TABLE IF NOT EXISTS email_challenges (
                challenge_id TEXT PRIMARY KEY,
                email TEXT NOT NULL UNIQUE,
                code_digest BLOB NOT NULL,
                expires_at REAL NOT NULL,
                attempts_left INTEGER NOT NULL DEFAULT 5
            )
        """)


def save_challenge(
    database: Path,
    challenge_id: str,
    email: str,
    code_digest: bytes,
    expires_in: int,
) -> None:
    now = time()
    with closing(sqlite3.connect(database)) as connection, connection:
        connection.execute(
            "DELETE FROM email_challenges WHERE email = ? OR expires_at <= ?",
            (email, now),
        )
        connection.execute(
            """
            INSERT INTO email_challenges (challenge_id, email, code_digest, expires_at)
            VALUES (?, ?, ?, ?)
            """,
            (challenge_id, email, code_digest, now + expires_in),
        )


def consume_challenge(database: Path, challenge_id: str, code_digest: bytes) -> str | None:
    with closing(sqlite3.connect(database)) as connection, connection:
        connection.execute("BEGIN IMMEDIATE")
        row = connection.execute(
            """
            SELECT email, code_digest, expires_at, attempts_left
            FROM email_challenges
            WHERE challenge_id = ?
            """,
            (challenge_id,),
        ).fetchone()

        if row is None:
            return None

        email, expected_digest, expires_at, attempts_left = row
        if expires_at <= time() or attempts_left <= 0:
            return None

        if not hmac.compare_digest(expected_digest, code_digest):
            connection.execute(
                """
                UPDATE email_challenges
                SET attempts_left = attempts_left - 1
                WHERE challenge_id = ?
                """,
                (challenge_id,),
            )
            return None

        connection.execute(
            "DELETE FROM email_challenges WHERE challenge_id = ?",
            (challenge_id,),
        )
        return email
    
def discard_challenge(database: Path, challenge_id: str) -> None:
    with closing(sqlite3.connect(database)) as connection, connection:
        connection.execute(
            "DELETE FROM email_challenges WHERE challenge_id = ?",
            (challenge_id,),
        )