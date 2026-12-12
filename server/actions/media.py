"""Громкость и управление воспроизведением через мультимедийные клавиши Windows."""
import asyncio
import base64
import io
from datetime import timedelta
from typing import Optional

import ctypes

user32 = ctypes.windll.user32

VK = {
    "mute": 0xAD,
    "vol_down": 0xAE,
    "vol_up": 0xAF,
    "next": 0xB0,
    "prev": 0xB1,
    "stop": 0xB2,
    "play_pause": 0xB3,
}

KEYEVENTF_KEYUP = 0x0002


def run(action: str) -> None:
    vk = VK.get(action)
    if vk is None:
        raise ValueError("Неизвестное действие: " + action)
    user32.keybd_event(vk, 0, 0, 0)
    user32.keybd_event(vk, 0, KEYEVENTF_KEYUP, 0)


# --- Данные и управление текущим плеером (Windows Media Session) ---

_session_manager = None

EMPTY = {
    "title": "",
    "artist": "",
    "album": "",
    "playing": False,
    "position": 0,
    "duration": 0,
    "cover": "",
}


async def _session():
    global _session_manager
    from winsdk.windows.media.control import (
        GlobalSystemMediaTransportControlsSessionManager,
    )

    if _session_manager is None:
        _session_manager = await GlobalSystemMediaTransportControlsSessionManager.request_async()
    session = _session_manager.get_current_session()
    if session is None:
        # Плеер мог закрыться или открыться заново - обновим список.
        _session_manager = await GlobalSystemMediaTransportControlsSessionManager.request_async()
        session = _session_manager.get_current_session()
    return session


def _shrink(data: bytes) -> bytes:
    """Уменьшает обложку, чтобы она быстро передавалась по Wi-Fi."""
    try:
        from PIL import Image

        image = Image.open(io.BytesIO(data)).convert("RGB")
        image.thumbnail((240, 240))
        out = io.BytesIO()
        image.save(out, "JPEG", quality=80)
        return out.getvalue()
    except Exception:
        return data


async def info() -> dict:
    try:
        session = await _session()
        if session is None:
            return dict(EMPTY)
        props = await session.try_get_media_properties_async()
        playback = session.get_playback_info()
        timeline = session.get_timeline_properties()

        cover = ""
        if props.thumbnail is not None:
            try:
                from winsdk.windows.storage.streams import DataReader

                stream = await props.thumbnail.open_read_async()
                reader = DataReader(stream)
                await reader.load_async(stream.size)
                raw = bytes(reader.read_buffer(stream.size))
                cover = base64.b64encode(_shrink(raw)).decode()
            except Exception:
                cover = ""

        from winsdk.windows.media.control import (
            GlobalSystemMediaTransportControlsSessionPlaybackStatus as Status,
        )

        return {
            "title": props.title or "",
            "artist": props.artist or "",
            "album": props.album_title or "",
            "playing": playback.playback_status == Status.PLAYING,
            "position": int(timeline.position.total_seconds() * 1000),
            "duration": int(timeline.end_time.total_seconds() * 1000),
            "cover": cover,
        }
    except Exception:
        return dict(EMPTY)


async def control(action: str, position_ms: Optional[int] = None) -> bool:
    try:
        session = await _session()
        if session is None:
            return False
        if action == "play_pause":
            return bool(await session.try_toggle_play_pause_async())
        if action == "next":
            return bool(await session.try_skip_next_async())
        if action == "prev":
            return bool(await session.try_skip_previous_async())
        if action == "seek" and position_ms is not None:
            try:
                return bool(await session.try_change_playback_position_async(
                    timedelta(milliseconds=int(position_ms))
                ))
            except (TypeError, ValueError):
                return bool(await session.try_change_playback_position_async(
                    int(position_ms) * 10000
                ))
    except Exception:
        return False
    return False


# Синхронные обёртки: медиа-сессия Windows капризна к чужому event loop,
# поэтому запрос выполняется в отдельном потоке со своим циклом.
def info_sync() -> dict:
    return asyncio.run(info())


def control_sync(action: str, position_ms: Optional[int] = None) -> bool:
    return asyncio.run(control(action, position_ms))
