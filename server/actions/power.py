"""Блокировка, сон, перезагрузка и выключение компьютера."""
import ctypes
import subprocess


def run(action: str) -> None:
    if action == "lock":
        if not ctypes.windll.user32.LockWorkStation():
            raise OSError("Не удалось заблокировать компьютер")
    elif action == "sleep":
        # 0,1,0 = уйти в сон (или в гибернацию, если она включена в настройках Windows)
        subprocess.Popen(["rundll32.exe", "powrprof.dll,SetSuspendState", "0,1,0"])
    elif action == "reboot":
        subprocess.Popen(["shutdown", "/r", "/t", "3", "/c", "Перезагрузка с телефона"])
    elif action == "shutdown":
        subprocess.Popen(["shutdown", "/s", "/t", "3", "/c", "Выключение с телефона"])
    else:
        raise ValueError("Неизвестное действие: " + action)
