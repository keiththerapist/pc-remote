"""Р”РѕСЃС‚СѓРї Рє С„Р°Р№Р»Р°Рј С‚РѕР»СЊРєРѕ РІРЅСѓС‚СЂРё СЂР°Р·СЂРµС€С‘РЅРЅС‹С… РїР°РїРѕРє."""
import json
import os
from pathlib import Path


def _default_folders() -> list:
    home = Path.home()
    candidates = [
        home / "Documents",
        home / "Downloads",
        home / "Desktop",
        home / "Pictures",
    ]
    return [str(path) for path in candidates if path.exists()]


class FileService:
    def __init__(self, config_path: Path) -> None:
        self.config_path = config_path
        self.root_paths = self._load_roots()

    def _load_roots(self) -> list:
        if self.config_path.exists():
            try:
                data = json.loads(self.config_path.read_text(encoding="utf-8"))
                return [Path(item).resolve() for item in data if Path(item).exists()]
            except (ValueError, OSError):
                pass
        folders = _default_folders()
        try:
            self.config_path.write_text(
                json.dumps(folders, ensure_ascii=False, indent=2),
                encoding="utf-8",
            )
        except OSError:
            pass
        return [Path(item).resolve() for item in folders]

    def roots(self) -> list:
        return [{"name": root.name or str(root), "path": str(root)} for root in self.root_paths]

    def is_allowed(self, path: Path) -> bool:
        for root in self.root_paths:
            if path == root or root in path.parents:
                return True
        return False

    def resolve(self, value: str) -> Path:
        if not value:
            raise ValueError("РќРµ СѓРєР°Р·Р°РЅ РїСѓС‚СЊ")
        path = Path(value)
        if not path.is_absolute():
            if not self.root_paths:
                raise ValueError("РќРµС‚ СЂР°Р·СЂРµС€С‘РЅРЅС‹С… РїР°РїРѕРє")
            path = self.root_paths[0] / path
        resolved = path.resolve()
        if not self.is_allowed(resolved):
            raise ValueError("Р”РѕСЃС‚СѓРї Рє СЌС‚РѕР№ РїР°РїРєРµ Р·Р°РїСЂРµС‰С‘РЅ")
        return resolved

    def list_dir(self, value: str) -> dict:
        path = self.resolve(value)
        if not path.is_dir():
            raise ValueError("Р­С‚Рѕ РЅРµ РїР°РїРєР°")
        items = []
        try:
            entries = sorted(path.iterdir(), key=lambda item: (not item.is_dir(), item.name.lower()))
        except OSError as exc:
            raise ValueError("РќРµ СѓРґР°Р»РѕСЃСЊ РѕС‚РєСЂС‹С‚СЊ РїР°РїРєСѓ: " + str(exc))
        for entry in entries[:500]:
            try:
                stat = entry.stat()
            except OSError:
                continue
            items.append({
                "name": entry.name,
                "path": str(entry),
                "is_dir": entry.is_dir(),
                "size": stat.st_size,
                "modified": int(stat.st_mtime),
            })
        parent = path.parent
        return {
            "path": str(path),
            "parent": str(parent) if self.is_allowed(parent) and parent != path else "",
            "items": items,
        }

    def search(self, query: str, value: str = "") -> list:
        text = query.strip().lower()
        if not text:
            return []
        if value:
            bases = [self.resolve(value)]
        else:
            bases = list(self.root_paths)
        results = []
        for base in bases:
            for dirpath, dirnames, filenames in os.walk(base, onerror=lambda _err: None):
                dirnames[:] = [name for name in dirnames if not name.startswith(".")]
                for name in dirnames + filenames:
                    if text in name.lower():
                        full = Path(dirpath) / name
                        try:
                            is_dir = full.is_dir()
                            size = 0 if is_dir else full.stat().st_size
                        except OSError:
                            continue
                        results.append({
                            "name": name,
                            "path": str(full),
                            "is_dir": is_dir,
                            "size": size,
                        })
                        if len(results) >= 100:
                            return results
        return results

    def print_file(self, value: str) -> None:
        path = self.resolve(value)
        if not path.is_file():
            raise ValueError("Р­С‚Рѕ РЅРµ С„Р°Р№Р»")
        os.startfile(str(path), "print")

