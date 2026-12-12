"""Раздаёт готовый APK по домашней Wi-Fi, чтобы установить его на телефон."""
import http.server
import socket
import sys
from pathlib import Path

BASE = Path(__file__).resolve().parent
APK = BASE / "pc-remote.apk"
FIRST_PORT = 8000

if hasattr(sys.stdout, "reconfigure"):
    sys.stdout.reconfigure(encoding="utf-8", errors="replace")


def local_ip() -> str:
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        s.close()


PAGE = (
    "<!doctype html><html lang='ru'><meta charset='utf-8'>"
    "<meta name='viewport' content='width=device-width, initial-scale=1'>"
    "<title>PC Remote</title>"
    "<body style='font-family:sans-serif;background:#0B1220;color:#E3EAF5;"
    "text-align:center;padding:40px'>"
    "<h1>PC Remote</h1>"
    "<p>Нажмите кнопку, чтобы скачать приложение.</p>"
    "<a href='/pc-remote.apk' style='display:inline-block;background:#7DD3FC;"
    "color:#00344A;padding:20px 30px;border-radius:14px;font-size:20px;"
    "text-decoration:none'>Скачать APK</a>"
    "<p style='color:#B6C4DA;margin-top:30px'>После скачивания откройте файл "
    "на телефоне и разрешите установку.</p></body></html>"
)


class Handler(http.server.BaseHTTPRequestHandler):
    def do_GET(self) -> None:
        if self.path == "/":
            body = PAGE.encode("utf-8")
            self.send_response(200)
            self.send_header("Content-Type", "text/html; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
        elif self.path == "/pc-remote.apk":
            data = APK.read_bytes()
            self.send_response(200)
            self.send_header("Content-Type", "application/vnd.android.package-archive")
            self.send_header("Content-Disposition", 'attachment; filename="pc-remote.apk"')
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)
        else:
            self.send_error(404)

    def log_message(self, fmt: str, *args) -> None:
        print("  запрос:", fmt % args)


def main() -> None:
    if not APK.exists():
        print("Нет файла pc-remote.apk. Сначала соберите приложение.")
        return

    ip = local_ip()
    server = None
    for port in range(FIRST_PORT, FIRST_PORT + 10):
        try:
            server = http.server.ThreadingHTTPServer((ip, port), Handler)
            break
        except OSError:
            continue
    if server is None:
        print("Не удалось занять порт. Закройте другие программы и попробуйте снова.")
        return

    url = f"http://{ip}:{server.server_address[1]}/"
    print()
    print("=" * 60)
    print("  Скачивание APK на телефон")
    print("=" * 60)
    print(f"  Откройте на телефоне: {url}")
    print("  Или отсканируйте QR-код камерой телефона.")
    print()
    try:
        import qrcode

        qr = qrcode.QRCode(border=2)
        qr.add_data(url)
        qr.make(fit=True)
        qr.print_ascii(invert=True)
        qr_path = BASE / "apk_qr.png"
        qr.make_image(fill_color="black", back_color="white").save(qr_path)
        print(f"  QR сохранён: {qr_path}")
    except Exception as exc:
        print(f"  (QR не создан: {exc})")
    print("=" * 60)
    print("  Не закрывайте это окно, пока телефон не скачает файл.")
    print("  Остановить: Ctrl+C")
    print()
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        print("\nОстановлено.")


if __name__ == "__main__":
    main()
