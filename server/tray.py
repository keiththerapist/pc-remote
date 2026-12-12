"""Значок сервера в системном трее Windows."""
import threading
from typing import Callable, Optional


def _make_image():
    from PIL import Image, ImageDraw

    image = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle((2, 2, 62, 62), radius=14, fill=(11, 18, 32, 255))
    draw.rounded_rectangle((12, 16, 52, 40), radius=5, fill=(125, 211, 252, 255))
    draw.rectangle((16, 20, 48, 34), fill=(11, 18, 32, 255))
    draw.rectangle((26, 42, 38, 46), fill=(125, 211, 252, 255))
    draw.rectangle((20, 48, 44, 51), fill=(125, 211, 252, 255))
    return image


class Tray:
    """Иконка в трее с меню. Если трей недоступен, сервер работает без него."""

    def __init__(
        self,
        on_qr: Callable[[], None],
        on_new_code: Callable[[], None],
        on_devices: Callable[[], None],
        on_log: Callable[[], None],
        on_quit: Callable[[], None],
        device_count: Callable[[], int],
    ) -> None:
        self.on_qr = on_qr
        self.on_new_code = on_new_code
        self.on_devices = on_devices
        self.on_log = on_log
        self.on_quit = on_quit
        self.device_count = device_count
        self._icon = None

    def start(self) -> bool:
        try:
            import pystray

            menu = pystray.Menu(
                pystray.MenuItem(
                    "Показать QR-код",
                    lambda icon, item: self.on_qr(),
                    default=True,
                ),
                pystray.MenuItem(
                    lambda item: f"Подключено телефонов: {self.device_count()}",
                    None,
                    enabled=False,
                ),
                pystray.MenuItem("Новый код сопряжения", lambda icon, item: self.on_new_code()),
                pystray.MenuItem("Устройства (в консоли)", lambda icon, item: self.on_devices()),
                pystray.MenuItem("Открыть журнал", lambda icon, item: self.on_log()),
                pystray.MenuItem("Выход", lambda icon, item: self._quit()),
            )
            self._icon = pystray.Icon("pc_remote", _make_image(), "PC Remote", menu)
            threading.Thread(target=self._icon.run, daemon=True).start()
            return True
        except Exception as exc:  # трей не критичен для работы
            print("Значок в трее недоступен:", exc)
            return False

    def _quit(self) -> None:
        self.stop()
        self.on_quit()

    def stop(self) -> None:
        icon: Optional[object] = self._icon
        self._icon = None
        if icon is not None:
            try:
                icon.stop()
            except Exception:
                pass
