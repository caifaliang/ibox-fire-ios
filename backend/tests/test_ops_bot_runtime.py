"""ops bot runtime: timeout + summary helpers."""
import os
import sys
import time

import pytest

sys.path.insert(0, os.path.dirname(os.path.dirname(os.path.abspath(__file__))))

from api import ops_accounts as oa


def test_wake_ttl_is_120():
    assert oa._WAKE_TTL_S == 120.0


def test_agent_stale_is_90():
    assert oa._AGENT_STALE_S == 90.0


def test_bot_summary_online():
    s = oa._bot_summary(
        {
            "online": True,
            "agent_alive": True,
            "host": "PC1",
            "detail": "healthy",
            "wake": {"status": "ok", "message": "done"},
        }
    )
    assert "机器人在线" in s
    assert "PC1" in s


def test_bot_summary_agent_alive_qq_offline():
    s = oa._bot_summary(
        {
            "online": False,
            "agent_alive": True,
            "host": "PC2",
            "detail": "qq down",
            "wake": None,
        }
    )
    assert "看门狗在线·QQ离线" in s


def test_bot_summary_agent_dead():
    s = oa._bot_summary(
        {
            "online": False,
            "agent_alive": False,
            "host": "",
            "detail": "no heartbeat",
            "wake": None,
        }
    )
    assert "看门狗离线" in s


def test_bot_public_marks_timeout(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_BOT_FILE", str(tmp_path / "bot_runtime.json"))
    monkeypatch.setattr(oa, "_redis", lambda: None)
    now = time.time()
    state = {
        "online": False,
        "detail": "x",
        "agent_seen_at": now,
        "host": "h",
        "wake": {
            "id": "w1",
            "requested_at": now - 121,
            "status": "running",
            "message": "…",
            "finished_at": None,
        },
    }
    oa._bot_save(state)
    pub = oa._bot_public(oa._bot_load())
    assert pub["wake"]["status"] == "timeout"
    msg = pub["wake"]["message"]
    assert "timeout" in msg.lower() or f"{int(oa._WAKE_TTL_S)}s" in msg
    assert pub.get("summary")
    assert "唤醒" in pub["summary"] or "timeout" in pub["summary"].lower()


def test_qr_store_roundtrip(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_DIR", str(tmp_path))
    monkeypatch.setattr(oa, "_BOT_QR_FILE", str(tmp_path / "agent_qr.png"))
    png = b"\x89PNG\r\n\x1a\n" + b"0" * 80
    path = oa._store_agent_qr(png)
    assert os.path.isfile(path)
    assert oa._load_agent_qr_bytes() == png


def test_qr_reject_small(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_DIR", str(tmp_path))
    monkeypatch.setattr(oa, "_BOT_QR_FILE", str(tmp_path / "agent_qr.png"))
    with pytest.raises(ValueError):
        oa._store_agent_qr(b"tiny")


def test_qr_reject_huge(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_DIR", str(tmp_path))
    monkeypatch.setattr(oa, "_BOT_QR_FILE", str(tmp_path / "agent_qr.png"))
    huge = b"\x89PNG\r\n\x1a\n" + b"0" * (oa._BOT_QR_MAX_BYTES)
    with pytest.raises(ValueError):
        oa._store_agent_qr(huge)


def test_qr_stale_mtime(monkeypatch, tmp_path):
    monkeypatch.setattr(oa, "_DIR", str(tmp_path))
    qr_path = str(tmp_path / "agent_qr.png")
    monkeypatch.setattr(oa, "_BOT_QR_FILE", qr_path)
    png = b"\x89PNG\r\n\x1a\n" + b"0" * 80
    oa._store_agent_qr(png)
    monkeypatch.setattr(os.path, "getmtime", lambda p: time.time() - oa._BOT_QR_TTL_S - 1)
    assert oa._load_agent_qr_bytes() is None
