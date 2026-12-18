import hashlib
import hmac
import secrets
import tempfile
from contextlib import asynccontextmanager
from pathlib import Path

import psycopg
from fastapi import Depends, FastAPI, File, HTTPException, UploadFile
from fastapi.responses import JSONResponse
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, Field

import analysis
import db


@asynccontextmanager
async def lifespan(_):
    db.init()  # crée les tables au démarrage
    yield


app = FastAPI(title="MeetingAI", lifespan=lifespan)
bearer = HTTPBearer(auto_error=False)


@app.exception_handler(psycopg.OperationalError)
def database_down(_, __):
    return JSONResponse({"detail": "Base de données inaccessible."}, status_code=503)


class Credentials(BaseModel):
    email: str = Field(max_length=200, pattern=r"^\s*[^@\s]+@[^@\s]+\.[^@\s]+\s*$")
    password: str = Field(min_length=8, max_length=100)


class TaskState(BaseModel):
    fait: bool


def sha(text: str) -> str:
    return hashlib.sha256(text.encode()).hexdigest()


def hash_password(password: str, salt: bytes | None = None) -> str:
    salt = salt or secrets.token_bytes(16)
    key = hashlib.scrypt(password.encode(), salt=salt, n=2**14, r=8, p=1)
    return f"{salt.hex()}:{key.hex()}"


def check_password(password: str, stored: str) -> bool:
    salt = bytes.fromhex(stored.split(":")[0])
    return hmac.compare_digest(hash_password(password, salt), stored)


def new_session(conn, user_id: int) -> dict:
    token = secrets.token_urlsafe(32)
    conn.execute(
        "INSERT INTO sessions VALUES (%s, %s, now() + interval '30 days')",
        (sha(token), user_id))
    return {"token": token}


def current_user(auth: HTTPAuthorizationCredentials | None = Depends(bearer)) -> int:
    if auth:
        with db.connect() as conn:
            row = conn.execute(
                "SELECT user_id FROM sessions WHERE token_hash = %s AND expires_at > now()",
                (sha(auth.credentials),)).fetchone()
        if row:
            return row["user_id"]
    raise HTTPException(401, "Session expirée. Reconnectez-vous.")


@app.post("/auth/register")
def register(body: Credentials):
    try:
        with db.connect() as conn:
            user = conn.execute(
                "INSERT INTO users (email, password_hash) VALUES (%s, %s) RETURNING id",
                (body.email.strip().lower(), hash_password(body.password))).fetchone()
            return new_session(conn, user["id"])
    except psycopg.errors.UniqueViolation:
        raise HTTPException(409, "Cet e-mail a déjà un compte.")


@app.post("/auth/login")
def login(body: Credentials):
    with db.connect() as conn:
        user = conn.execute("SELECT id, password_hash FROM users WHERE email = %s",
                            (body.email.strip().lower(),)).fetchone()
        if not user or not check_password(body.password, user["password_hash"]):
            raise HTTPException(401, "E-mail ou mot de passe incorrect.")
        return new_session(conn, user["id"])


@app.post("/auth/logout")
def logout(auth: HTTPAuthorizationCredentials | None = Depends(bearer)):
    if auth:
        with db.connect() as conn:
            conn.execute("DELETE FROM sessions WHERE token_hash = %s",
                         (sha(auth.credentials),))
    return {"ok": True}


def load_meeting(conn, meeting_id: int, user_id: int) -> dict:
    meeting = conn.execute(
        "SELECT id, titre, resume, transcript FROM meetings WHERE id = %s AND user_id = %s",
        (meeting_id, user_id)).fetchone()
    if not meeting:
        raise HTTPException(404, "Réunion introuvable.")
    rows = conn.execute("SELECT * FROM items WHERE meeting_id = %s ORDER BY id",
                        (meeting_id,)).fetchall()
    meeting["decisions"] = [r for r in rows if r["kind"] == "decision"]
    meeting["taches"] = [r for r in rows if r["kind"] == "tache"]
    report = analysis.Analysis(
        titre=meeting["titre"], resume=meeting["resume"],
        decisions=[analysis.Decision(texte=r["texte"], verifie=r["verifie"])
                   for r in meeting["decisions"]],
        taches=[analysis.Task(tache=r["texte"], responsable=r["responsable"],
                              echeance=r["echeance"], verifie=r["verifie"])
                for r in meeting["taches"]])
    meeting["compte_rendu"] = analysis.build_report(report)
    return meeting


def save(result: analysis.Result, user_id: int) -> dict:
    with db.connect() as conn:  # tout est enregistré, ou rien
        meeting_id = conn.execute(
            "INSERT INTO meetings (user_id, titre, resume, transcript) "
            "VALUES (%s, %s, %s, %s) RETURNING id",
            (user_id, result.titre, result.resume, result.transcript)).fetchone()["id"]
        rows = [(meeting_id, "decision", d.texte, d.citation, d.verifie, None, None)
                for d in result.decisions]
        rows += [(meeting_id, "tache", t.tache, t.citation, t.verifie,
                  t.responsable, t.echeance) for t in result.taches]
        for row in rows:
            conn.execute(
                "INSERT INTO items (meeting_id, kind, texte, citation, verifie, "
                "responsable, echeance) VALUES (%s, %s, %s, %s, %s, %s, %s)", row)
        return load_meeting(conn, meeting_id, user_id)


@app.get("/meetings")
def list_meetings(q: str = "", user: int = Depends(current_user)):
    with db.connect() as conn:
        return conn.execute(
            "SELECT id, titre, to_char(created_at, 'DD/MM/YYYY HH24:MI') AS date "
            "FROM meetings WHERE user_id = %s AND (%s::text = '' "
            "OR strpos(lower(titre || ' ' || resume || ' ' || transcript), lower(%s)) > 0) "
            "ORDER BY created_at DESC LIMIT 100", (user, q.strip(), q.strip())).fetchall()


@app.get("/meetings/{meeting_id}")
def get_meeting(meeting_id: int, user: int = Depends(current_user)):
    with db.connect() as conn:
        return load_meeting(conn, meeting_id, user)


@app.delete("/meetings/{meeting_id}")
def delete_meeting(meeting_id: int, user: int = Depends(current_user)):
    with db.connect() as conn:
        done = conn.execute("DELETE FROM meetings WHERE id = %s AND user_id = %s",
                            (meeting_id, user)).rowcount
    if not done:
        raise HTTPException(404, "Réunion introuvable.")
    return {"ok": True}


@app.post("/tasks/{item_id}")
def set_task(item_id: int, body: TaskState, user: int = Depends(current_user)):
    with db.connect() as conn:
        done = conn.execute(
            "UPDATE items SET fait = %s FROM meetings m WHERE items.id = %s "
            "AND items.kind = 'tache' AND m.id = items.meeting_id AND m.user_id = %s",
            (body.fait, item_id, user)).rowcount
    if not done:
        raise HTTPException(404, "Tâche introuvable.")
    return {"ok": True}


@app.post("/analyze/text")
def analyze_text(body: analysis.TextIn, user: int = Depends(current_user)):
    return save(analysis.analyze(body.transcript), user)


@app.post("/analyze/audio")
def analyze_audio(file: UploadFile = File(...), user: int = Depends(current_user)):
    suffix = Path(file.filename or "").suffix.lower()
    if suffix not in analysis.AUDIO_EXT:
        raise HTTPException(415, "Format audio non pris en charge.")
    content = file.file.read(analysis.MAX_AUDIO_BYTES + 1)
    if len(content) > analysis.MAX_AUDIO_BYTES:
        raise HTTPException(413, "Fichier audio trop volumineux (maximum 100 Mo).")
    with tempfile.TemporaryDirectory() as folder:
        path = Path(folder) / f"audio{suffix}"
        path.write_bytes(content)
        try:
            text = analysis.transcribe(str(path))
        except Exception as exc:
            raise HTTPException(422, f"Audio illisible : {exc}")
    return save(analysis.analyze(text), user)
