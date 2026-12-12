@echo off
chcp 65001 >nul
title PC Remote - отправка APK на телефон
cd /d "%~dp0"

if not exist "server\.venv\Scripts\python.exe" (
    echo Сначала запустите server\start.bat, чтобы установить библиотеки.
    pause
    exit /b 1
)

"server\.venv\Scripts\python.exe" send_apk.py
pause
