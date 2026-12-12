"""Включение телевизора Android TV по сети через ADB.

Телевизор должен один раз разрешить отладку с этого компьютера
(на экране телевизора: «Всегда разрешать» → ОК).
Настройки хранятся в tv.json рядом с этим файлом.
"""
import json
import os
import shutil
import subprocess
import threading
import time
from pathlib import Path

BASE = Path(__file__).resolve().parent
CONFIG_PATH = BASE / "tv.json"


def load_config() -> dict:
    config = {"enabled": False, "host": "", "port": 5555, "adb": ""}
    try:
        raw = json.loads(CONFIG_PATH.read_text(encoding="utf-8"))
        if isinstance(raw, dict):
            config.update(raw)
    except (OSError, ValueError):
        pass
    return config


def find_adb(configured: str) -> str:
    if configured and Path(configured).is_file():
        return configured
    found = shutil.which("adb")
    if found:
        return found
    candidates = []
    for variable in ("ANDROID_HOME", "ANDROID_SDK_ROOT"):
        root = os.environ.get(variable)
        if root:
            candidates.append(Path(root) / "platform-tools" / "adb.exe")
    local_properties = BASE.parent / "android" / "local.properties"
    try:
        for line in local_properties.read_text(encoding="utf-8").splitlines():
            if line.startswith("sdk.dir="):
                sdk = line.split("=", 1)[1].strip().replace("\\", "/")
                candidates.append(Path(sdk) / "platform-tools" / "adb.exe")
    except OSError:
        pass
    candidates.append(
        Path(os.environ.get("LOCALAPPDATA", "")) / "Android" / "Sdk" / "platform-tools" / "adb.exe"
    )
    for candidate in candidates:
        if candidate.is_file():
            return str(candidate)
    return ""


def _run(adb: str, args: list, timeout: int = 20) -> subprocess.CompletedProcess:
    return subprocess.run([adb] + args, capture_output=True, text=True, timeout=timeout)


def wake_tv() -> bool:
    config = load_config()
    if not config.get("enabled"):
        return False
    host = str(config.get("host", "")).strip()
    if not host:
        print("ТВ: не указан адрес в tv.json")
        return False
    adb = find_adb(str(config.get("adb", "")))
    if not adb:
        print("ТВ: adb не найден")
        return False
    target = f"{host}:{int(config.get('port', 5555))}"
    for attempt in range(1, 4):
        try:
            _run(adb, ["connect", target])
            result = _run(adb, ["-s", target, "shell", "input", "keyevent", "224"])
            if result.returncode == 0:
                print("ТВ: команда включения отправлена")
                return True
            message = (result.stderr or result.stdout).strip()
            print("ТВ: телевизор не ответил:", message[:200])
        except (OSError, subprocess.SubprocessError) as error:
            print("ТВ: ошибка", error)
        if attempt < 3:
            time.sleep(10)
    print("ТВ: включить не удалось")
    return False


def wake_tv_in_background(delay: float = 5.0) -> None:
    """Запускает включение телевизора в фоне, чтобы не задерживать сервер."""

    def run() -> None:
        time.sleep(delay)
        wake_tv()

    threading.Thread(target=run, daemon=True).start()
