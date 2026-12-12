"""Сервер PC Remote: принимает команды от Android-приложения в локальной сети."""
import asyncio
import base64
import json
import os
import subprocess
import sys
import threading
import time
from pathlib import Path

from typing import Optional
from urllib.parse import quote

from fastapi import FastAPI, HTTPException, Request, Response, WebSocket, WebSocketDisconnect
from fastapi.responses import JSONResponse, StreamingResponse

from actions import audio, keyboard, media, mouse, pc_audio, phone_mic, power, processes, screen, system_info, windows
from clipboard_win import ClipboardHistory, get_text as clipboard_get_text, set_text as clipboard_set_text
from discovery import DiscoveryAdvertiser
from files_service import FileService
from lan import get_local_ip, is_local_address
from security import ActionLog, DeviceStore, PairingCode, ensure_certificate
from scheduler import Scheduler
from tray import Tray
from tv_wake import wake_tv_in_background

BASE = Path(__file__).resolve().parent

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")

app = FastAPI()

PAIR_ATTEMPTS_LIMIT = 5
PAIR_ATTEMPTS_WINDOW = 300  # секунд


class ServerState:
    def __init__(self) -> None:
        self.ip = get_local_ip()
        self.port = 8765
        self.pc_name = os.environ.get("COMPUTERNAME", "PC")
        self.fingerprint = ensure_certificate(self.ip)
        self.pairing = PairingCode()
        self.devices = DeviceStore()
        self.audit = ActionLog()
        self.files = FileService(BASE / "allowed_folders.json")
        self.clipboard = ClipboardHistory(BASE / "clipboard_history.json")
        self.scheduler = Scheduler(
            BASE / "schedules.json",
            on_run=lambda item: self.audit.write(
                "schedule_run",
                "",
                f"{item.get('name', '')}: {item.get('script', '')}" + (f" ОШИБКА: {item['error']}" if item.get("error") else ""),
            ),
        )
        self.connections = {}  # device_id -> {"ws": WebSocket, "name": str}
        self.failed = {}  # ip -> [время неудачных попыток]
        self.loop = None
        self.server = None
        self.discovery = None
        self.tray = None
        self.timer = None
        self.timer_deadline = None
        self.timer_action = ""

    def payload(self) -> dict:
        return {
            "v": 2,
            "ip": self.ip,
            "port": self.port,
            "fp": self.fingerprint,
            "code": self.pairing.current(),
            "name": self.pc_name,
        }

    def too_many_failures(self, ip: str) -> bool:
        now = time.time()
        attempts = [t for t in self.failed.get(ip, []) if now - t < PAIR_ATTEMPTS_WINDOW]
        self.failed[ip] = attempts
        return len(attempts) >= PAIR_ATTEMPTS_LIMIT

    def note_failure(self, ip: str) -> None:
        self.failed.setdefault(ip, []).append(time.time())


state = ServerState()


def check_http_auth(request: Request) -> dict:
    """Проверка для загрузки/скачивания файлов: локальная сеть + токен телефона."""
    client_ip = request.client.host if request.client else ""
    if not is_local_address(client_ip):
        raise HTTPException(status_code=403, detail="Только локальная сеть")
    header = request.headers.get("authorization", "")
    token = header[7:].strip() if header.lower().startswith("bearer ") else ""
    device = state.devices.verify(token)
    if not device:
        raise HTTPException(status_code=401, detail="Нужно сопряжение")
    return device


@app.head("/files/upload")
async def upload_status(request: Request, path: str) -> Response:
    check_http_auth(request)
    target = state.files.resolve(path)
    part = target.with_name(target.name + ".part")
    if part.exists():
        offset = part.stat().st_size
    elif target.exists():
        offset = target.stat().st_size
    else:
        offset = 0
    return Response(headers={
        "X-Offset": str(offset),
        "X-Exists": "1" if target.exists() else "0",
    })


@app.put("/files/upload")
async def upload_file(request: Request, path: str, offset: int = 0) -> JSONResponse:
    device = check_http_auth(request)
    target = state.files.resolve(path)
    target.parent.mkdir(parents=True, exist_ok=True)
    part = target.with_name(target.name + ".part")
    current = part.stat().st_size if part.exists() else 0
    if offset != current:
        return JSONResponse({"error": "offset", "offset": current}, status_code=409)
    with part.open("ab") as handle:
        async for chunk in request.stream():
            handle.write(chunk)
    size = part.stat().st_size
    total = request.headers.get("x-file-size")
    done = total is not None and size >= int(total)
    if done:
        if target.exists():
            target.unlink()
        part.rename(target)
    state.audit.write("file_upload", device["name"], f"{target.name} ({size} байт)")
    return JSONResponse({"size": size, "done": done})


def _file_chunks(path: Path, start: int = 0, length: Optional[int] = None):
    with path.open("rb") as handle:
        handle.seek(start)
        remaining = length
        while remaining is None or remaining > 0:
            size = 64 * 1024 if remaining is None else min(64 * 1024, remaining)
            chunk = handle.read(size)
            if not chunk:
                break
            if remaining is not None:
                remaining -= len(chunk)
            yield chunk


@app.get("/files/download")
async def download_file(request: Request, path: str):
    device = check_http_auth(request)
    target = state.files.resolve(path)
    if not target.is_file():
        raise HTTPException(status_code=404, detail="Файл не найден")
    state.audit.write("file_download", device["name"], target.name)

    size = target.stat().st_size
    headers = {
        "Accept-Ranges": "bytes",
        "Content-Disposition": f"attachment; filename*=UTF-8''{quote(target.name)}",
    }
    range_header = request.headers.get("range", "")
    if range_header.startswith("bytes="):
        try:
            spec = range_header[6:].split(",")[0]
            start_text, end_text = spec.split("-", 1)
            start = int(start_text) if start_text else 0
            end = int(end_text) if end_text else size - 1
        except ValueError:
            raise HTTPException(status_code=416)
        start = max(0, start)
        end = min(end, size - 1)
        if start > end:
            raise HTTPException(status_code=416, headers={"Content-Range": f"bytes */{size}"})
        length = end - start + 1
        headers["Content-Range"] = f"bytes {start}-{end}/{size}"
        headers["Content-Length"] = str(length)
        return StreamingResponse(
            _file_chunks(target, start, length),
            status_code=206,
            media_type="application/octet-stream",
            headers=headers,
        )

    headers["Content-Length"] = str(size)
    return StreamingResponse(
        _file_chunks(target),
        media_type="application/octet-stream",
        headers=headers,
    )


def show_pairing(open_image: bool = False) -> None:
    """Печатает QR-код в консоль и сохраняет картинку pairing_qr.png."""
    import qrcode

    payload = state.payload()
    text = json.dumps(payload, ensure_ascii=False, separators=(",", ":"))
    qr = qrcode.QRCode(border=2)
    qr.add_data(text)
    qr.make(fit=True)

    print()
    print("=" * 60)
    print("  PC REMOTE - сопряжение телефона")
    print("=" * 60)
    print(f"  Компьютер: {payload['name']}")
    print(f"  Адрес:     {payload['ip']}:{payload['port']}")
    print(f"  Код:       {payload['code']}")
    print()
    qr.print_ascii(invert=True)
    print("  Отсканируйте QR камерой телефона в приложении")
    print("  или введите адрес и код вручную.")
    print("=" * 60)

    image_path = BASE / "pairing_qr.png"
    qr.make_image(fill_color="black", back_color="white").save(image_path)
    if open_image and os.name == "nt":
        try:
            os.startfile(str(image_path))  # noqa: только Windows
        except OSError:
            pass


def new_pairing_code() -> None:
    state.pairing.rotate()
    show_pairing(open_image=True)


def start_timer(action: str, seconds: int) -> None:
    """Таймер выключения/перезагрузки/сна. 0 секунд - отмена."""
    cancel_timer()
    if seconds <= 0:
        return
    if action == "shutdown":
        subprocess.run(["shutdown", "/s", "/t", str(seconds), "/c", "Таймер PC Remote"])
    elif action == "reboot":
        subprocess.run(["shutdown", "/r", "/t", str(seconds), "/c", "Таймер PC Remote"])
    elif action == "sleep":
        timer = threading.Timer(seconds, lambda: power.run("sleep"))
        timer.daemon = True
        timer.start()
        state.timer = timer
    else:
        raise ValueError("Неизвестное действие таймера: " + action)
    state.timer_deadline = time.time() + seconds
    state.timer_action = action
    state.audit.write("timer", "", f"{action} через {seconds} с")


def cancel_timer() -> None:
    subprocess.run(["shutdown", "/a"], capture_output=True)
    if state.timer is not None:
        state.timer.cancel()
        state.timer = None
    state.timer_deadline = None
    state.timer_action = ""


def open_log() -> None:
    if state.audit.path.exists():
        os.startfile(str(state.audit.path))
    else:
        print("Журнал пока пуст.")


def _log_command(device_name: str, kind: str, detail: str) -> None:
    state.audit.write("command", device_name, f"{kind}: {detail}")


async def _screen_loop(ws, stop_event, options: dict) -> None:
    while not stop_event.is_set():
        started = time.time()
        try:
            frame = await asyncio.to_thread(
                screen.capture,
                options["monitor"],
                options["quality"],
                options["scale"],
            )
        except Exception as exc:
            try:
                await ws.send_text(json.dumps(
                    {"type": "screen.error", "message": str(exc)}, ensure_ascii=False
                ))
            except Exception:
                pass
            break
        frame["type"] = "screen.frame"
        try:
            await ws.send_text(json.dumps(frame))
        except Exception:
            break
        await asyncio.sleep(max(0.05, 0.15 - (time.time() - started)))


def _stop_screen(connection: dict) -> None:
    stop_event = connection.get("screen_stop")
    if stop_event is not None:
        stop_event.set()
    task = connection.get("screen_task")
    if task is not None:
        task.cancel()
    connection["screen_stop"] = None
    connection["screen_task"] = None


def _start_screen(connection: dict, msg: dict) -> None:
    _stop_screen(connection)
    stop_event = asyncio.Event()
    options = {
        "monitor": int(msg.get("monitor", 1)),
        "quality": int(msg.get("quality", 55)),
        "scale": float(msg.get("scale", 0.6)),
    }
    connection["screen_stop"] = stop_event
    connection["screen_task"] = asyncio.create_task(
        _screen_loop(connection["ws"], stop_event, options)
    )


def _put_latest(queue: asyncio.Queue, data) -> None:
    if queue.full():
        try:
            queue.get_nowait()
        except asyncio.QueueEmpty:
            pass
    try:
        queue.put_nowait(data)
    except asyncio.QueueFull:
        pass


async def _audio_loop(ws, stop_event) -> None:
    loop = asyncio.get_running_loop()
    queue: asyncio.Queue = asyncio.Queue(maxsize=20)

    def reader() -> None:
        try:
            with pc_audio.open_loopback() as recorder:
                while not stop_event.is_set():
                    data = recorder.record(numframes=4096)
                    loop.call_soon_threadsafe(_put_latest, queue, data)
        except Exception as exc:
            loop.call_soon_threadsafe(_put_latest, queue, {"error": str(exc)})

    threading.Thread(target=reader, daemon=True).start()

    while not stop_event.is_set():
        data = await queue.get()
        if isinstance(data, dict):
            try:
                await ws.send_text(json.dumps(
                    {"type": "audio.error", "message": data["error"]}, ensure_ascii=False
                ))
            except Exception:
                pass
            break
        pcm = await asyncio.to_thread(pc_audio.to_pcm16, data)
        chunk = {
            "type": "audio.chunk",
            "data": base64.b64encode(pcm).decode(),
            "rate": pc_audio.SAMPLE_RATE,
        }
        try:
            await ws.send_text(json.dumps(chunk))
        except Exception:
            break


def _stop_audio(connection: dict) -> None:
    stop_event = connection.get("audio_stop")
    if stop_event is not None:
        stop_event.set()
    task = connection.get("audio_task")
    if task is not None:
        task.cancel()
    connection["audio_stop"] = None
    connection["audio_task"] = None


def _start_audio(connection: dict) -> None:
    _stop_audio(connection)
    stop_event = asyncio.Event()
    connection["audio_stop"] = stop_event
    connection["audio_task"] = asyncio.create_task(
        _audio_loop(connection["ws"], stop_event)
    )


def _start_mic(connection: dict) -> None:
    _stop_mic(connection)
    player = phone_mic.MicPlayer()
    player.start()
    connection["mic_player"] = player


def _stop_mic(connection: dict) -> None:
    player = connection.get("mic_player")
    if player is not None:
        player.stop()
    connection["mic_player"] = None


async def handle_message(msg: dict, connection: dict):
    device_name = connection["name"]
    kind = msg.get("type")
    try:
        if kind == "ping":
            return {"type": "pong"}
        if kind == "mouse.move":
            mouse.move(int(msg.get("dx", 0)), int(msg.get("dy", 0)))
        elif kind == "mouse.click":
            button = str(msg.get("button", "left"))
            mouse.click(button)
            _log_command(device_name, kind, button)
        elif kind == "mouse.down":
            mouse.button_press(str(msg.get("button", "left")), True)
        elif kind == "mouse.up":
            mouse.button_press(str(msg.get("button", "left")), False)
        elif kind == "mouse.scroll":
            mouse.scroll(int(msg.get("dy", 0)))
        elif kind == "key.text":
            keyboard.type_text(str(msg.get("text", "")))
        elif kind == "key.special":
            key = str(msg.get("key", ""))
            keyboard.press(key)
            _log_command(device_name, kind, key)
        elif kind == "key.combo":
            keys = [str(k) for k in msg.get("keys", [])]
            keyboard.combo(keys)
            _log_command(device_name, kind, "+".join(keys))
        elif kind == "media":
            action = str(msg.get("action", ""))
            media.run(action)
            _log_command(device_name, kind, action)
        elif kind == "media.info":
            return {"type": "media.info", **await asyncio.to_thread(media.info_sync)}
        elif kind == "media.action":
            action = str(msg.get("action", ""))
            position = msg.get("position")
            ok = await asyncio.to_thread(
                media.control_sync,
                action,
                int(position) if position is not None else None,
            )
            if not ok and action in ("play_pause", "next", "prev"):
                media.run(action)
            _log_command(device_name, kind, action)
            return {"type": "media.action", "ok": True}
        elif kind == "audio.info":
            return {"type": "audio.info", **audio.info()}
        elif kind == "audio.volume":
            audio.set_volume(float(msg.get("level", 0)), msg.get("app") or None)
        elif kind == "audio.mute":
            audio.set_mute(bool(msg.get("mute", False)), msg.get("app") or None)
        elif kind == "audio.mic":
            audio.set_mic_mute(bool(msg.get("mute", False)))
            _log_command(device_name, kind, str(msg.get("mute")))
        elif kind == "audio.device":
            device_id = str(msg.get("id", ""))
            audio.set_device(device_id)
            _log_command(device_name, kind, device_id)
        elif kind == "programs.windows":
            return {"type": "programs.windows", "windows": windows.list_windows()}
        elif kind == "window.action":
            hwnd = int(msg.get("hwnd", 0))
            action = str(msg.get("action", ""))
            windows.window_action(hwnd, action)
            _log_command(device_name, kind, action)
        elif kind == "programs.launch":
            target = str(msg.get("target", ""))
            windows.launch(target)
            _log_command(device_name, kind, target)
        elif kind == "programs.processes":
            return {"type": "programs.processes", "processes": processes.list_processes()}
        elif kind == "process.kill":
            pid = int(msg.get("pid", 0))
            name = processes.kill(pid)
            _log_command(device_name, kind, f"{name} (pid {pid})")
        elif kind == "files.roots":
            return {"type": "files.roots", "roots": state.files.roots()}
        elif kind == "files.list":
            return {"type": "files.list", **state.files.list_dir(str(msg.get("path", "")))}
        elif kind == "files.search":
            items = state.files.search(str(msg.get("query", "")), str(msg.get("path", "")))
            return {"type": "files.search", "items": items}
        elif kind == "file.print":
            target = str(msg.get("path", ""))
            state.files.print_file(target)
            _log_command(device_name, kind, Path(target).name)
        elif kind == "clipboard.get":
            return {
                "type": "clipboard.get",
                "text": clipboard_get_text(),
                "history": state.clipboard.items,
            }
        elif kind == "clipboard.set":
            value = str(msg.get("text", ""))
            clipboard_set_text(value)
            state.clipboard.add(value)
            return {
                "type": "clipboard.get",
                "text": value,
                "history": state.clipboard.items,
            }
        elif kind == "clipboard.clear":
            state.clipboard.clear()
            return {
                "type": "clipboard.get",
                "text": clipboard_get_text(),
                "history": [],
            }
        elif kind == "system.info":
            data = system_info.info()
            data["timer_action"] = state.timer_action
            data["timer_seconds"] = (
                max(0, int(state.timer_deadline - time.time()))
                if state.timer_deadline
                else 0
            )
            return {"type": "system.info", **data}
        elif kind == "system.timer":
            start_timer(str(msg.get("action", "shutdown")), int(msg.get("seconds", 0)))
        elif kind == "system.timer_cancel":
            cancel_timer()
        elif kind == "schedule.list":
            return {"type": "schedule.list", "items": state.scheduler.list()}
        elif kind == "schedule.save":
            item = msg.get("item") or {}
            time_value = str(item.get("time", ""))[:5]
            if len(time_value) != 5 or time_value[2] != ":":
                raise ValueError("Время должно быть в формате ЧЧ:ММ")
            state.scheduler.save({
                "id": str(item.get("id") or time.time()),
                "name": str(item.get("name") or "Сценарий")[:60],
                "time": time_value,
                "days": str(item.get("days") or "daily"),
                "script": str(item.get("script") or ""),
                "enabled": bool(item.get("enabled", True)),
            })
            return {"type": "schedule.list", "items": state.scheduler.list()}
        elif kind == "schedule.delete":
            state.scheduler.delete(str(msg.get("id", "")))
            return {"type": "schedule.list", "items": state.scheduler.list()}
        elif kind == "screen.info":
            return {"type": "screen.info", "monitors": screen.monitors()}
        elif kind == "screen.start":
            _start_screen(connection, msg)
        elif kind == "screen.stop":
            _stop_screen(connection)
        elif kind == "screen.move":
            screen.move(
                float(msg.get("x", 0)),
                float(msg.get("y", 0)),
                int(msg.get("monitor", 1)),
            )
        elif kind == "screen.click":
            button = str(msg.get("button", "left"))
            screen.click(
                float(msg.get("x", 0)),
                float(msg.get("y", 0)),
                int(msg.get("monitor", 1)),
                button,
            )
            _log_command(device_name, "screen.click", button)
        elif kind == "screen.screenshot":
            path = await asyncio.to_thread(screen.screenshot, int(msg.get("monitor", 1)))
            _log_command(device_name, kind, path)
            return {"type": "screen.screenshot", "path": path}
        elif kind == "screen.record":
            try:
                path = await asyncio.to_thread(
                    screen.record,
                    int(msg.get("seconds", 10)),
                    int(msg.get("monitor", 1)),
                )
            except ValueError as exc:
                return {"type": "screen.error", "message": str(exc)}
            _log_command(device_name, kind, path)
            return {"type": "screen.record", "path": path}
        elif kind == "screen.brightness":
            try:
                value = screen.set_brightness(int(msg.get("value", 50)))
            except ValueError as exc:
                return {"type": "screen.error", "message": str(exc)}
            return {"type": "screen.brightness", "value": value}
        elif kind == "audio.start":
            _start_audio(connection)
        elif kind == "audio.stop":
            _stop_audio(connection)
        elif kind == "mic.start":
            _start_mic(connection)
        elif kind == "mic.chunk":
            player = connection.get("mic_player")
            if player is not None:
                pcm = base64.b64decode(str(msg.get("data", "")))
                await asyncio.to_thread(player.feed, pcm)
        elif kind == "mic.stop":
            _stop_mic(connection)
        elif kind == "power":
            action = str(msg.get("action", ""))
            power.run(action)
            _log_command(device_name, kind, action)
        else:
            return {"type": "error", "message": "Неизвестная команда"}
        return None
    except Exception as exc:  # показываем ошибку на телефоне, сервер не падает
        return {"type": "error", "message": str(exc)}


@app.websocket("/ws")
async def ws_endpoint(ws: WebSocket) -> None:
    client_ip = ws.client.host if ws.client else ""
    if not is_local_address(client_ip):
        # Не из домашней сети - отказ. Наружу сервер и так не смотрит.
        await ws.close(code=1008)
        return

    await ws.accept()

    try:
        raw = await asyncio.wait_for(ws.receive_text(), timeout=20)
        first = json.loads(raw)
    except (asyncio.TimeoutError, ValueError, WebSocketDisconnect):
        await ws.close(code=1008)
        return

    device = None
    if first.get("type") == "pair":
        code = str(first.get("code", ""))
        if state.too_many_failures(client_ip) or not state.pairing.verify(code):
            state.note_failure(client_ip)
            state.audit.write("pair_failed", "", f"ip {client_ip}")
            await ws.send_text(json.dumps({"type": "pair_failed", "reason": "Неверный или уже использованный код"}))
            await ws.close(code=1008)
            return
        name = str(first.get("device_name") or "Телефон")[:60]
        device_id, token = state.devices.add(name)
        device = {"id": device_id, "name": name}
        state.audit.write("paired", name, f"id {device_id}, ip {client_ip}")
        await ws.send_text(json.dumps({
            "type": "paired",
            "token": token,
            "device_id": device_id,
            "pc_name": state.pc_name,
        }))
        print(f"\n[+] Телефон сопряжён: {name} (id {device_id})")
        print("    Код использован. Новый код: команда «код» в этом окне.")
    elif first.get("type") == "auth":
        device = state.devices.verify(str(first.get("token", "")))
        if not device:
            state.note_failure(client_ip)
            state.audit.write("auth_failed", "", f"ip {client_ip}")
            await ws.send_text(json.dumps({"type": "auth_failed"}))
            await ws.close(code=1008)
            return
        state.audit.write("auth_ok", device["name"], f"id {device['id']}, ip {client_ip}")
        await ws.send_text(json.dumps({
            "type": "auth_ok",
            "device_id": device["id"],
            "name": device["name"],
            "pc_name": state.pc_name,
        }))
    else:
        await ws.close(code=1008)
        return

    connection = {
        "id": device["id"],
        "name": device["name"],
        "ws": ws,
        "screen_task": None,
        "screen_stop": None,
        "audio_task": None,
        "audio_stop": None,
        "mic_player": None,
    }
    state.connections[device["id"]] = connection
    print(f"\n[+] Подключён телефон: {device['name']}")
    print(f"    Сейчас подключено устройств: {len(state.connections)}")

    try:
        while True:
            msg = json.loads(await ws.receive_text())
            reply = await handle_message(msg, connection)
            if reply:
                await ws.send_text(json.dumps(reply, ensure_ascii=False))
    except WebSocketDisconnect:
        pass
    except ValueError:
        pass
    finally:
        _stop_screen(connection)
        _stop_audio(connection)
        _stop_mic(connection)
        state.connections.pop(device["id"], None)
        state.audit.write("disconnected", device["name"], f"id {device['id']}")
        print(f"\n[-] Отключён телефон: {device['name']}")
        print(f"    Сейчас подключено устройств: {len(state.connections)}")


def kick(target: str) -> None:
    connections = list(state.connections.items())
    if target == "all":
        chosen = connections
    elif target.isdigit():
        index = int(target) - 1
        if index < 0 or index >= len(connections):
            print("Нет устройства с таким номером.")
            return
        chosen = [connections[index]]
    else:
        print("Использование: отключить <номер> или отключить all")
        return

    if not chosen:
        print("Нет подключённых устройств.")
        return

    for device_id, info in chosen:
        ws = info["ws"]
        if state.loop:
            asyncio.run_coroutine_threadsafe(ws.close(code=1000), state.loop)
        state.audit.write("kicked", info["name"], f"id {device_id}")
        print(f"Отключаю: {info['name']}")


def print_devices() -> None:
    connections = list(state.connections.items())
    print("\nПодключены сейчас:")
    if not connections:
        print("  (никого)")
    for index, (device_id, info) in enumerate(connections, start=1):
        print(f"  {index}. {info['name']}  (id {device_id})")
    paired = state.devices.list()
    print("Сопряжены (могут подключаться):")
    if not paired:
        print("  (никого)")
    for device in paired:
        seen = device.get("last_seen") or "ещё не подключался"
        print(f"  - {device['name']}  (id {device['id']}, последний вход: {seen})")
    print()


def print_help() -> None:
    print()
    print("Команды в этом окне:")
    print("  устройства  - показать телефоны")
    print("  отключить N - отключить телефон номер N")
    print("  отключить all - отключить все телефоны")
    print("  код         - показать новый код и QR для сопряжения")
    print("  журнал      - открыть журнал действий")
    print("  выход       - остановить сервер")
    print()


def console_loop() -> None:
    print_help()
    while True:
        try:
            line = input("> ").strip().lower()
        except EOFError:
            return  # консоль закрыта - сервер продолжает работать
        except KeyboardInterrupt:
            os._exit(0)
        if not line:
            continue
        parts = line.split(maxsplit=1)
        command = parts[0]
        argument = parts[1] if len(parts) > 1 else ""
        if command in ("устройства", "devices"):
            print_devices()
        elif command in ("отключить", "kick"):
            kick(argument)
        elif command in ("код", "code"):
            new_pairing_code()
        elif command in ("журнал", "log"):
            open_log()
        elif command in ("выход", "quit", "exit"):
            if state.server:
                state.server.should_exit = True
            return
        elif command in ("помощь", "help"):
            print_help()
        else:
            print("Не знаю такую команду. Введите «помощь».")


def main() -> None:
    import uvicorn

    print(f"Сервер PC Remote запускается на {state.ip}:{state.port} ...")
    state.audit.write("server_start", "", f"{state.ip}:{state.port}")
    show_pairing(open_image=os.environ.get("PC_REMOTE_NO_OPEN") != "1")

    config = uvicorn.Config(
        app,
        host=state.ip,  # только локальный адрес, не 0.0.0.0
        port=state.port,
        ssl_certfile=str(BASE / "cert.pem"),
        ssl_keyfile=str(BASE / "key.pem"),
        log_level="warning",
    )
    server = uvicorn.Server(config)
    state.server = server

    loop = asyncio.new_event_loop()
    asyncio.set_event_loop(loop)
    state.loop = loop

    try:
        state.discovery = DiscoveryAdvertiser(state.pc_name, state.ip, state.port, state.fingerprint)
        print("Автопоиск в домашней сети включён.")
    except Exception as exc:
        print("Автопоиск недоступен:", exc)
        state.discovery = None

    tray = Tray(
        on_qr=lambda: show_pairing(open_image=True),
        on_new_code=new_pairing_code,
        on_devices=print_devices,
        on_log=open_log,
        on_quit=lambda: setattr(state.server, "should_exit", True),
        device_count=lambda: len(state.connections),
    )
    state.tray = tray
    if tray.start():
        print("Значок PC Remote добавлен в трей.")

    wake_tv_in_background()

    threading.Thread(target=console_loop, daemon=True).start()

    state.scheduler.start()

    def clipboard_loop() -> None:
        while True:
            time.sleep(1.5)
            state.clipboard.poll()

    threading.Thread(target=clipboard_loop, daemon=True).start()

    print("Разрешённые папки для файлов:")
    for root in state.files.roots():
        print("  -", root["path"])

    try:
        loop.run_until_complete(server.serve())
    except KeyboardInterrupt:
        pass
    finally:
        if state.discovery:
            try:
                state.discovery.close()
            except Exception:
                pass
        if state.tray:
            state.tray.stop()
        state.audit.write("server_stop")
        print("Сервер остановлен.")


if __name__ == "__main__":
    main()
