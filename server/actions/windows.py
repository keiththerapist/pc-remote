"""Окна Windows и запуск программ."""
import ctypes
import os
import webbrowser
from ctypes import wintypes

user32 = ctypes.windll.user32

SW_MINIMIZE = 6
SW_MAXIMIZE = 3
SW_RESTORE = 9
WM_CLOSE = 0x0010


def list_windows() -> list:
    result = []
    enum_proc = ctypes.WINFUNCTYPE(wintypes.BOOL, wintypes.HWND, wintypes.LPARAM)

    def callback(hwnd, _lparam):
        if not user32.IsWindowVisible(hwnd):
            return True
        length = user32.GetWindowTextLengthW(hwnd)
        if length == 0:
            return True
        buffer = ctypes.create_unicode_buffer(length + 1)
        user32.GetWindowTextW(hwnd, buffer, length + 1)
        title = buffer.value.strip()
        if title:
            result.append({
                "hwnd": int(hwnd),
                "title": title,
                "minimized": bool(user32.IsIconic(hwnd)),
            })
        return True

    user32.EnumWindows(enum_proc(callback), 0)
    return result


def window_action(hwnd: int, action: str) -> None:
    handle = wintypes.HWND(hwnd)
    if not user32.IsWindow(handle):
        raise ValueError("Окно не найдено (возможно, оно уже закрыто)")
    if action == "minimize":
        user32.ShowWindow(handle, SW_MINIMIZE)
    elif action == "maximize":
        user32.ShowWindow(handle, SW_MAXIMIZE)
        user32.SetForegroundWindow(handle)
    elif action == "restore":
        user32.ShowWindow(handle, SW_RESTORE)
        user32.SetForegroundWindow(handle)
    elif action == "close":
        user32.PostMessageW(handle, WM_CLOSE, 0, 0)
    else:
        raise ValueError("Неизвестное действие с окном: " + action)


def launch(target: str) -> None:
    value = target.strip()
    if not value:
        raise ValueError("Пустая команда запуска")
    if value.startswith(("http://", "https://")):
        webbrowser.open(value)
    else:
        # ShellExecute: откроет программу, файл, папку или настройки Windows.
        os.startfile(value)
