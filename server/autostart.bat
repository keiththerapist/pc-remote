@echo off
rem Запуск сервера PC Remote без окна (для автозапуска)
cd /d "%~dp0"
".venv\Scripts\python.exe" main.py >> autostart.log 2>&1
