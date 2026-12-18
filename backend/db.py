import os

import psycopg
from psycopg.rows import dict_row

# Le mot de passe est lu dans la variable d'environnement PGPASSWORD.
DATABASE_URL = os.getenv("DATABASE_URL", "postgresql://postgres@localhost:5432/meetingai")

SCHEMA = """
CREATE TABLE IF NOT EXISTS users (
    id SERIAL PRIMARY KEY,
    email TEXT UNIQUE NOT NULL,
    password_hash TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS sessions (
    token_hash TEXT PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    expires_at TIMESTAMPTZ NOT NULL
);
CREATE TABLE IF NOT EXISTS meetings (
    id SERIAL PRIMARY KEY,
    user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    titre TEXT NOT NULL,
    resume TEXT NOT NULL,
    transcript TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE IF NOT EXISTS items (
    id SERIAL PRIMARY KEY,
    meeting_id INTEGER NOT NULL REFERENCES meetings(id) ON DELETE CASCADE,
    kind TEXT NOT NULL CHECK (kind IN ('decision', 'tache')),
    texte TEXT NOT NULL,
    citation TEXT NOT NULL,
    verifie BOOLEAN NOT NULL,
    responsable TEXT,
    echeance TEXT,
    fait BOOLEAN NOT NULL DEFAULT FALSE
);
"""


def connect():
    """Connexion utilisée avec `with` : commit si tout va bien, sinon rollback."""
    return psycopg.connect(DATABASE_URL, row_factory=dict_row, connect_timeout=5,
                           client_encoding="utf8")


def init():
    with connect() as conn:
        conn.execute(SCHEMA)
