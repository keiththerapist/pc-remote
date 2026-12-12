"""Буфер обмена Windows и его история."""
import ctypes
import json
import threading
from ctypes import wintypes
from datetime import datetime
from pathlib import Path

user32 = ctypes.windll.user32
kernel32 = ctypes.windll.kernel32

CF_UNICODETEXT = 13
GMEM_MOVEABLE = 0x0002

user32.OpenClipboard.argtypes = [wintypes.HWND]
user32.OpenClipboard.restype = wintypes.BOOL
user32.CloseClipboard.restype = wintypes.BOOL
user32.GetClipboardData.argtypes = [wintypes.UINT]
user32.GetClipboardData.restype = wintypes.HANDLE
user32.SetClipboardData.argtypes = [wintypes.UINT, wintypes.HANDLE]
user32.SetClipboardData.restype = wintypes.HANDLE
kernel32.GlobalAlloc.argtypes = [wintypes.UINT, ctypes.c_size_t]
kernel32.GlobalAlloc.restype = wintypes.HGLOBAL
kernel32.GlobalLock.argtypes = [wintypes.HGLOBAL]
kernel32.GlobalLock.restype = ctypes.c_void_p
kernel32.GlobalUnlock.argtypes = [wintypes.HGLOBAL]
kernel32.GlobalUnlock.restype = wintypes.BOOL


def get_text() -> str:
    if not user32.OpenClipboard(None):
        return ""
    try:
        if not user32.IsClipboardFormatAvailable(CF_UNICODETEXT):
            return ""
        handle = user32.GetClipboardData(CF_UNICODETEXT)
        if not handle:
            return ""
        pointer = kernel32.GlobalLock(handle)
        if not pointer:
            return ""
        try:
            return ctypes.wstring_at(pointer)
        finally:
            kernel32.GlobalUnlock(handle)
    finally:
        user32.CloseClipboard()


def set_text(text: str) -> None:
    data = text.encode("utf-16-le") + b"\x00\x00"
    if not user32.OpenClipboard(None):
        raise OSError("Буфер обмена занят другой программой")
    try:
        user32.EmptyClipboard()
        handle = kernel32.GlobalAlloc(GMEM_MOVEABLE, len(data))
        if not handle:
            raise OSError("Не хватило памяти для буфера обмена")
        pointer = kernel32.GlobalLock(handle)
        ctypes.memmove(pointer, data, len(data))
        kernel32.GlobalUnlock(handle)
        user32.SetClipboardData(CF_UNICODETEXT, handle)
    finally:
        user32.CloseClipboard()


class ClipboardHistory:
    """История текста из буфера обмена (сохраняется между запусками)."""

    def __init__(self, path: Path, limit: int = 30) -> None:
        self.path = path
        self.limit = limit
        self._lock = threading.Lock()
        self.items = self._load()
        self._last = get_text()

    def _load(self) -> list:
        if not self.path.exists():
            return []
        try:
            return json.loads(self.path.read_text(encoding="utf-8"))[: self.limit]
        except (ValueError, OSError):
            return []

    def _save(self) -> None:
        try:
            self.path.write_text(json.dumps(self.items, ensure_ascii=False, indent=2), encoding="utf-8")
        except OSError:
            pass

    def poll(self) -> None:
        try:
            text = get_text()
        except Exception:
            return
        if text and text != self._last and len(text) < 100_000:
            self._last = text
            self.add(text)

    def add(self, text: str) -> None:
        if not text:
            return
        with self._lock:
            self.items = [item for item in self.items if item.get("text") != text]
            self.items.insert(0, {
                "text": text,
                "time": datetime.now().isoformat(timespec="seconds"),
            })
            self.items = self.items[: self.limit]
            self._save()

    def clear(self) -> None:
        with self._lock:
            self.items = []
            self._save()
