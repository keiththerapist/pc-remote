"""Расписание: запуск сценариев в заданное время."""
import json
import threading
from datetime import datetime
from pathlib import Path

from actions.script_runner import run_script


class Scheduler:
    def __init__(self, path: Path, on_run=None) -> None:
        self.path = path
        self.on_run = on_run
        self._lock = threading.Lock()
        self.items = self._load()
        self._last_minute = ""
        self._stop = threading.Event()
        self._thread = None

    def _load(self) -> list:
        if self.path.exists():
            try:
                return json.loads(self.path.read_text(encoding="utf-8"))
            except (ValueError, OSError):
                pass
        return []

    def _save(self) -> None:
        try:
            self.path.write_text(json.dumps(self.items, ensure_ascii=False, indent=2), encoding="utf-8")
        except OSError:
            pass

    def list(self) -> list:
        with self._lock:
            return list(self.items)

    def save(self, item: dict) -> None:
        with self._lock:
            self.items = [entry for entry in self.items if entry["id"] != item["id"]] + [item]
            self.items.sort(key=lambda entry: entry.get("time", ""))
            self._save()

    def delete(self, item_id: str) -> None:
        with self._lock:
            self.items = [entry for entry in self.items if entry["id"] != item_id]
            self._save()

    def start(self) -> None:
        self._thread = threading.Thread(target=self._loop, daemon=True)
        self._thread.start()

    def stop(self) -> None:
        self._stop.set()

    def _loop(self) -> None:
        while not self._stop.wait(15):
            now = datetime.now()
            minute = now.strftime("%H:%M")
            if minute == self._last_minute:
                continue
            self._last_minute = minute
            weekday = now.weekday()  # 0 = понедельник
            for item in self.list():
                if not item.get("enabled", True) or item.get("time") != minute:
                    continue
                mode = item.get("days", "daily")
                if mode == "weekdays" and weekday >= 5:
                    continue
                if mode == "weekends" and weekday < 5:
                    continue
                try:
                    run_script(item.get("script", ""))
                    if self.on_run:
                        self.on_run(item)
                except Exception as exc:
                    if self.on_run:
                        self.on_run({**item, "error": str(exc)})
