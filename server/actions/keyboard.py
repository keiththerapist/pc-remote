"""Ввод текста (включая русский) и специальных клавиш через SendInput."""
import ctypes
from ctypes import wintypes

user32 = ctypes.windll.user32

KEYEVENTF_KEYUP = 0x0002
KEYEVENTF_UNICODE = 0x0004


class KEYBDINPUT(ctypes.Structure):
    _fields_ = [
        ("wVk", wintypes.WORD),
        ("wScan", wintypes.WORD),
        ("dwFlags", wintypes.DWORD),
        ("time", wintypes.DWORD),
        ("dwExtraInfo", ctypes.c_size_t),
    ]


class _INPUT_UNION(ctypes.Union):
    _fields_ = [("ki", KEYBDINPUT)]


class INPUT(ctypes.Structure):
    _anonymous_ = ("u",)
    _fields_ = [("type", wintypes.DWORD), ("u", _INPUT_UNION)]


def _send(flags: int, scan: int = 0, vk: int = 0) -> None:
    inp = INPUT()
    inp.type = 1  # INPUT_KEYBOARD
    inp.ki = KEYBDINPUT(vk, scan, flags, 0, 0)
    sent = user32.SendInput(1, ctypes.byref(inp), ctypes.sizeof(INPUT))
    if sent != 1:
        raise OSError("Windows не приняла команду клавиатуры")


def type_text(text: str) -> None:
    """Печатает текст как есть, в том числе кириллицу."""
    for ch in text:
        code = ord(ch)
        if code > 0xFFFF:  # редкие символы вне BMP
            code -= 0x10000
            units = (0xD800 + (code >> 10), 0xDC00 + (code & 0x3FF))
        else:
            units = (code,)
        for unit in units:
            _send(KEYEVENTF_UNICODE, scan=unit)
            _send(KEYEVENTF_UNICODE | KEYEVENTF_KEYUP, scan=unit)


SPECIAL = {
    "ENTER": 0x0D,
    "TAB": 0x09,
    "BACKSPACE": 0x08,
    "ESC": 0x1B,
    "ESCAPE": 0x1B,
    "SPACE": 0x20,
    "DELETE": 0x2E,
    "LEFT": 0x25,
    "UP": 0x26,
    "RIGHT": 0x27,
    "DOWN": 0x28,
    "HOME": 0x24,
    "END": 0x23,
    "PAGEUP": 0x21,
    "PAGEDOWN": 0x22,
    "WIN": 0x5B,
}
for _index in range(1, 13):
    SPECIAL[f"F{_index}"] = 0x6F + _index


def press(name: str) -> None:
    vk = SPECIAL.get(name.upper())
    if vk is None:
        raise ValueError("Неизвестная клавиша: " + name)
    user32.keybd_event(vk, 0, 0, 0)
    user32.keybd_event(vk, 0, KEYEVENTF_KEYUP, 0)


VK_NAMES = {
    "CTRL": 0x11,
    "CONTROL": 0x11,
    "ALT": 0x12,
    "SHIFT": 0x10,
    "WIN": 0x5B,
    "ENTER": 0x0D,
    "TAB": 0x09,
    "ESC": 0x1B,
    "SPACE": 0x20,
    "BACKSPACE": 0x08,
    "DELETE": 0x2E,
    "UP": 0x26,
    "DOWN": 0x28,
    "LEFT": 0x25,
    "RIGHT": 0x27,
    "HOME": 0x24,
    "END": 0x23,
    "PAGEUP": 0x21,
    "PAGEDOWN": 0x22,
}
for _letter in "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789":
    VK_NAMES[_letter] = ord(_letter)
for _index in range(1, 13):
    VK_NAMES[f"F{_index}"] = 0x6F + _index


def combo(keys: list) -> None:
    """Нажимает сочетание клавиш, например ["CTRL", "C"]."""
    codes = []
    for key in keys:
        name = str(key).strip().upper()
        vk = VK_NAMES.get(name)
        if vk is None:
            raise ValueError("Неизвестная клавиша: " + name)
        codes.append(vk)
    if not codes:
        return
    for vk in codes:
        user32.keybd_event(vk, 0, 0, 0)
    for vk in reversed(codes):
        user32.keybd_event(vk, 0, KEYEVENTF_KEYUP, 0)
