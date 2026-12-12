"""Выполнение сценариев: те же шаги, что у макросов в приложении."""
import time

from actions import audio, keyboard, media, power, windows


def run_script(script: str) -> None:
    for raw in script.split(";"):
        step = raw.strip()
        if not step:
            continue
        upper = step.upper()
        if upper.startswith("WAIT"):
            value = step[4:].strip().lstrip(":").strip()
            milliseconds = int(value) if value.isdigit() else 300
            time.sleep(min(10_000, max(0, milliseconds)) / 1000)
        elif upper.startswith("TEXT:"):
            keyboard.type_text(step[5:])
        elif upper.startswith("COMBO:"):
            keys = [part.strip() for part in step[6:].split("+") if part.strip()]
            keyboard.combo(keys)
        elif upper.startswith("MEDIA:"):
            media.run(step[6:].strip().lower())
        elif upper.startswith("POWER:"):
            power.run(step[6:].strip().lower())
        elif upper.startswith("LAUNCH:"):
            windows.launch(step[7:].strip())
        elif upper.startswith("VOLUME:"):
            audio.set_volume(float(step[7:].strip()))
        elif upper.startswith("MUTE:"):
            audio.set_mute(step[5:].strip().lower() in ("on", "1", "true", "вкл"))
        else:
            keyboard.press(step)
