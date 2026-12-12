"""Автопоиск сервера в локальной сети (mDNS / Bonjour)."""
import socket

SERVICE_TYPE = "_pcremote._tcp.local."


class DiscoveryAdvertiser:
    """Объявляет сервер в сети, чтобы приложение находило ПК само."""

    def __init__(self, name: str, ip: str, port: int, fingerprint: str) -> None:
        from zeroconf import ServiceInfo, Zeroconf

        self._zeroconf = Zeroconf()
        safe_name = name.replace(".", "-")
        self._info = ServiceInfo(
            SERVICE_TYPE,
            f"{safe_name}.{SERVICE_TYPE}",
            addresses=[socket.inet_aton(ip)],
            port=port,
            properties={"v": "2", "name": name, "fp": fingerprint},
            server=f"{socket.gethostname()}.local.",
        )
        self._zeroconf.register_service(self._info)

    def close(self) -> None:
        try:
            self._zeroconf.unregister_service(self._info)
        finally:
            self._zeroconf.close()
