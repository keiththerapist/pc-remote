"""Определение адреса компьютера в локальной сети."""
import ipaddress
import socket


def get_local_ip() -> str:
    """Возвращает IP компьютера в домашней сети (например, 192.168.1.5)."""
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        # Пакеты не отправляются: Windows просто выбирает нужный сетевой интерфейс.
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        s.close()


def is_local_address(ip: str) -> bool:
    """True, если адрес клиента принадлежит локальной сети."""
    try:
        addr = ipaddress.ip_address(ip)
    except ValueError:
        return False
    return addr.is_private or addr.is_loopback
