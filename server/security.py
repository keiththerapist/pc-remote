"""Безопасность: TLS-сертификат, одноразовый код сопряжения, токены телефонов."""
import hashlib
import ipaddress
import json
import secrets
import socket
import threading
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional, Tuple

from cryptography import x509
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import rsa
from cryptography.x509.oid import NameOID

BASE = Path(__file__).resolve().parent
CERT_FILE = BASE / "cert.pem"
KEY_FILE = BASE / "key.pem"
DEVICES_FILE = BASE / "devices.json"


def ensure_certificate(ip: str) -> str:
    """Создаёт самоподписанный сертификат (если его нет) и возвращает SHA-256 отпечаток."""
    if CERT_FILE.exists() and KEY_FILE.exists():
        cert = x509.load_pem_x509_certificate(CERT_FILE.read_bytes())
    else:
        key = rsa.generate_private_key(public_exponent=65537, key_size=2048)
        name = x509.Name([x509.NameAttribute(NameOID.COMMON_NAME, "PC Remote Server")])
        now = datetime.now(timezone.utc)
        san = [x509.IPAddress(ipaddress.ip_address(ip)), x509.DNSName(socket.gethostname())]
        cert = (
            x509.CertificateBuilder()
            .subject_name(name)
            .issuer_name(name)
            .public_key(key.public_key())
            .serial_number(x509.random_serial_number())
            .not_valid_before(now - timedelta(days=1))
            .not_valid_after(now + timedelta(days=3650))
            .add_extension(x509.SubjectAlternativeName(san), critical=False)
            .sign(key, hashes.SHA256())
        )
        CERT_FILE.write_bytes(cert.public_bytes(serialization.Encoding.PEM))
        KEY_FILE.write_bytes(
            key.private_bytes(
                serialization.Encoding.PEM,
                serialization.PrivateFormat.TraditionalOpenSSL,
                serialization.NoEncryption(),
            )
        )
    return hashlib.sha256(cert.public_bytes(serialization.Encoding.DER)).hexdigest()


class PairingCode:
    """Одноразовый код. После успешного сопряжения становится недействительным."""

    def __init__(self) -> None:
        self._lock = threading.Lock()
        self.code = self._new()
        self.used = False

    @staticmethod
    def _new() -> str:
        return f"{secrets.randbelow(1_000_000):06d}"

    def verify(self, code: str) -> bool:
        with self._lock:
            if self.used or not secrets.compare_digest(self.code, code):
                return False
            self.used = True
            return True

    def current(self) -> str:
        with self._lock:
            return self.code

    def rotate(self) -> str:
        with self._lock:
            self.code = self._new()
            self.used = False
            return self.code


class DeviceStore:
    """Список сопряжённых телефонов. Токены хранятся только в виде хешей."""

    def __init__(self, path: Path = DEVICES_FILE) -> None:
        self.path = path
        self._lock = threading.Lock()
        self.devices = []
        if path.exists():
            try:
                self.devices = json.loads(path.read_text(encoding="utf-8")).get("devices", [])
            except (ValueError, OSError):
                self.devices = []

    def _save(self) -> None:
        self.path.write_text(
            json.dumps({"devices": self.devices}, ensure_ascii=False, indent=2),
            encoding="utf-8",
        )

    def add(self, name: str) -> Tuple[str, str]:
        token = secrets.token_urlsafe(32)
        device_id = secrets.token_hex(4)
        now = datetime.now().isoformat(timespec="seconds")
        device = {
            "id": device_id,
            "name": name,
            "token_hash": hashlib.sha256(token.encode()).hexdigest(),
            "created": now,
            "last_seen": now,
        }
        with self._lock:
            self.devices.append(device)
            self._save()
        return device_id, token

    def verify(self, token: str) -> Optional[dict]:
        digest = hashlib.sha256(token.encode()).hexdigest()
        with self._lock:
            for device in self.devices:
                if secrets.compare_digest(device["token_hash"], digest):
                    device["last_seen"] = datetime.now().isoformat(timespec="seconds")
                    self._save()
                    return {"id": device["id"], "name": device["name"]}
        return None

    def list(self) -> list:
        with self._lock:
            return [
                {
                    "id": d["id"],
                    "name": d["name"],
                    "created": d.get("created", ""),
                    "last_seen": d.get("last_seen", ""),
                }
                for d in self.devices
            ]

    def remove(self, device_id: str) -> bool:
        with self._lock:
            before = len(self.devices)
            self.devices = [d for d in self.devices if d["id"] != device_id]
            if len(self.devices) != before:
                self._save()
                return True
        return False


class ActionLog:
    """Журнал действий: подключения и важные команды (без содержимого клавиш)."""

    def __init__(self, path: Path = BASE / "actions.log", max_bytes: int = 1_000_000) -> None:
        self.path = path
        self.max_bytes = max_bytes
        self._lock = threading.Lock()

    def write(self, event: str, device: str = "", detail: str = "") -> None:
        entry = {
            "time": datetime.now().isoformat(timespec="seconds"),
            "event": event,
            "device": device,
            "detail": detail,
        }
        line = json.dumps(entry, ensure_ascii=False)
        with self._lock:
            try:
                if self.path.exists() and self.path.stat().st_size > self.max_bytes:
                    backup = self.path.with_name(self.path.name + ".1")
                    if backup.exists():
                        backup.unlink()
                    self.path.rename(backup)
                with self.path.open("a", encoding="utf-8") as handle:
                    handle.write(line + "\n")
            except OSError:
                pass
