import json
import uuid

import pytest
from fastapi.testclient import TestClient

import analysis
import main

TEXT = ("Sami : on valide le lancement le 5 mars. "
        "Lina : je prépare la maquette avant vendredi.")
FAKE = {
    "titre": "Lancement", "resume": "Date validée.",
    "decisions": [{"texte": "Lancement le 5 mars",
                   "citation": "on valide le lancement le 5 mars"}],
    "taches": [
        {"tache": "Maquette", "responsable": "Lina", "echeance": "vendredi",
         "citation": "je prépare la maquette avant vendredi"},
        {"tache": "Budget", "responsable": "Karim",
         "citation": "Karim fera le budget demain"},
    ],
}


@pytest.fixture
def client(monkeypatch):
    monkeypatch.setattr(analysis, "call_llm", lambda _: json.dumps(FAKE))
    monkeypatch.setattr(analysis, "transcribe", lambda _: TEXT)
    with TestClient(main.app) as c:
        yield c


def account(client):
    body = {"email": f"{uuid.uuid4().hex}@test.tn", "password": "motdepasse1"}
    token = client.post("/auth/register", json=body).json()["token"]
    return body, {"Authorization": f"Bearer {token}"}


def test_accounts(client):
    body, auth = account(client)
    assert client.post("/auth/register", json=body).status_code == 409
    assert client.post("/auth/login", json=body).status_code == 200
    wrong = {**body, "password": "mauvais-mot"}
    assert client.post("/auth/login", json=wrong).status_code == 401
    assert client.get("/meetings").status_code == 401
    client.post("/auth/logout", headers=auth)
    assert client.get("/meetings", headers=auth).status_code == 401


def test_meeting_life_cycle(client):
    _, auth = account(client)
    m = client.post("/analyze/text", json={"transcript": TEXT}, headers=auth).json()
    assert m["taches"][0]["responsable"] == "Lina"
    assert m["taches"][1]["responsable"] is None
    assert not m["taches"][1]["verifie"]
    task = m["taches"][0]["id"]
    assert client.post(f"/tasks/{task}", json={"fait": True}, headers=auth).status_code == 200
    saved = client.get(f"/meetings/{m['id']}", headers=auth).json()
    assert saved["taches"][0]["fait"]
    assert len(client.get("/meetings?q=maquette", headers=auth).json()) == 1
    assert client.get("/meetings?q=absent", headers=auth).json() == []
    assert client.delete(f"/meetings/{m['id']}", headers=auth).status_code == 200
    assert client.get(f"/meetings/{m['id']}", headers=auth).status_code == 404


def test_users_are_isolated(client):
    _, owner = account(client)
    _, other = account(client)
    m = client.post("/analyze/audio", files={"file": ("a.m4a", b"x")}, headers=owner).json()
    assert client.get("/meetings", headers=other).json() == []
    assert client.get(f"/meetings/{m['id']}", headers=other).status_code == 404
    assert client.delete(f"/meetings/{m['id']}", headers=other).status_code == 404
    task = m["taches"][0]["id"]
    assert client.post(f"/tasks/{task}", json={"fait": True}, headers=other).status_code == 404


def test_bad_input(client):
    _, auth = account(client)
    assert client.post("/analyze/text", json={"transcript": "ok"}, headers=auth).status_code == 422
    bad = client.post("/analyze/audio", files={"file": ("a.exe", b"x")}, headers=auth)
    assert bad.status_code == 415
