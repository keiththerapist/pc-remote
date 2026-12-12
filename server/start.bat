@echo off
chcp 65001 >nul
title PC Remote Server
cd /d "%~dp0"

if not exist ".venv\Scripts\python.exe" (
    py -m venv .venv
)

if not exist ".venv\Scripts\python.exe" (
    echo Python not found. Install it from https://www.python.org/downloads/
    echo and check "Add Python to PATH".
    pause
    exit /b 1
)

".venv\Scripts\python.exe" -m pip install -q -r requirements.txt
if errorlevel 1 (
    echo Could not install libraries. Check internet and run again.
    pause
    exit /b 1
)

".venv\Scripts\python.exe" main.py
pause
