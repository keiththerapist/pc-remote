"""Экран: снимки, управление курсором, скриншоты, запись, яркость."""
import base64
import io
import shutil
import subprocess
import time
from pathlib import Path

import mss

user32 = None


def _user32():
    global user32
    if user32 is None:
        import ctypes

        user32 = ctypes.windll.user32
    return user32


SCREENSHOT_DIR = Path.home() / "Pictures" / "PC Remote"
VIDEO_DIR = Path.home() / "Videos" / "PC Remote"


def monitors() -> list:
    with mss.mss() as sct:
        result = []
        for index, monitor in enumerate(sct.monitors[1:], start=1):
            result.append({
                "index": index,
                "left": monitor["left"],
                "top": monitor["top"],
                "width": monitor["width"],
                "height": monitor["height"],
                "primary": bool(monitor.get("is_primary")),
            })
        return result


def _bounds(monitor: int) -> dict:
    with mss.mss() as sct:
        return sct.monitors[monitor if 0 < monitor < len(sct.monitors) else 1]


def capture(monitor: int = 1, quality: int = 55, scale: float = 0.6) -> dict:
    from PIL import Image

    bounds = _bounds(monitor)
    with mss.mss() as sct:
        shot = sct.grab(bounds)
    image = Image.frombytes("RGB", shot.size, shot.bgra, "raw", "BGRX")
    scale = max(0.2, min(1.0, float(scale)))
    if scale < 0.99:
        image = image.resize(
            (max(1, int(image.width * scale)), max(1, int(image.height * scale)))
        )
    buffer = io.BytesIO()
    image.save(buffer, "JPEG", quality=max(20, min(90, int(quality))))
    return {
        "data": base64.b64encode(buffer.getvalue()).decode(),
        "width": bounds["width"],
        "height": bounds["height"],
        "monitor": monitor,
    }


def _position(x_ratio: float, y_ratio: float, monitor: int) -> tuple:
    bounds = _bounds(monitor)
    x = bounds["left"] + int(max(0.0, min(1.0, x_ratio)) * bounds["width"])
    y = bounds["top"] + int(max(0.0, min(1.0, y_ratio)) * bounds["height"])
    _user32().SetCursorPos(x, y)
    return x, y


def move(x_ratio: float, y_ratio: float, monitor: int = 1) -> None:
    _position(x_ratio, y_ratio, monitor)


def click(x_ratio: float, y_ratio: float, monitor: int = 1, button: str = "left") -> None:
    from actions import mouse

    _position(x_ratio, y_ratio, monitor)
    mouse.click(button)


def screenshot(monitor: int = 1) -> str:
    from PIL import Image

    bounds = _bounds(monitor)
    with mss.mss() as sct:
        shot = sct.grab(bounds)
    image = Image.frombytes("RGB", shot.size, shot.bgra, "raw", "BGRX")
    SCREENSHOT_DIR.mkdir(parents=True, exist_ok=True)
    path = SCREENSHOT_DIR / f"screen-{time.strftime('%Y%m%d-%H%M%S')}.png"
    image.save(path)
    return str(path)


def record(seconds: int = 10, monitor: int = 1) -> str:
    ffmpeg = shutil.which("ffmpeg")
    if not ffmpeg:
        raise ValueError(
            "Для записи экрана нужен ffmpeg. Установите его с ffmpeg.org и добавьте в PATH."
        )
    bounds = _bounds(monitor)
    VIDEO_DIR.mkdir(parents=True, exist_ok=True)
    path = VIDEO_DIR / f"record-{time.strftime('%Y%m%d-%H%M%S')}.mp4"
    seconds = max(1, min(120, int(seconds)))
    subprocess.run(
        [
            ffmpeg, "-y", "-f", "gdigrab", "-framerate", "15",
            "-offset_x", str(bounds["left"]), "-offset_y", str(bounds["top"]),
            "-video_size", f"{bounds['width']}x{bounds['height']}",
            "-i", "desktop", "-t", str(seconds),
            "-c:v", "libx264", "-preset", "ultrafast", str(path),
        ],
        capture_output=True,
    )
    if not path.exists():
        raise ValueError("ffmpeg не смог записать видео")
    return str(path)


def set_brightness(value: int) -> int:
    import screen_brightness_control as sbc

    try:
        level = max(0, min(100, int(value)))
        sbc.set_brightness(level)
        levels = sbc.get_brightness()
        return int(levels[0]) if levels else level
    except Exception as exc:
        raise ValueError("Яркость не поддерживается на этом мониторе: " + str(exc))
