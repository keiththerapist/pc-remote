"""Показатели компьютера: процессор, память, диски, сеть, температура, батарея."""
import socket
import time

import psutil

_last_net = None
_last_time = None


def info() -> dict:
    global _last_net, _last_time

    memory = psutil.virtual_memory()
    data = {
        "cpu": psutil.cpu_percent(interval=None),
        "ram_used": memory.used,
        "ram_total": memory.total,
        "ram_percent": memory.percent,
        "disks": [],
        "net_down": 0,
        "net_up": 0,
        "temps": [],
        "battery": None,
        "macs": [],
    }

    for part in psutil.disk_partitions(all=False):
        try:
            usage = psutil.disk_usage(part.mountpoint)
        except OSError:
            continue
        data["disks"].append({
            "name": part.device.rstrip("\\") or part.mountpoint,
            "mount": part.mountpoint,
            "total": usage.total,
            "used": usage.used,
            "percent": usage.percent,
        })

    net = psutil.net_io_counters()
    now = time.time()
    if _last_net is not None and _last_time is not None:
        delta = max(0.001, now - _last_time)
        data["net_down"] = int(max(0, net.bytes_recv - _last_net.bytes_recv) / delta)
        data["net_up"] = int(max(0, net.bytes_sent - _last_net.bytes_sent) / delta)
    _last_net = net
    _last_time = now

    try:
        for name, entries in psutil.sensors_temperatures().items():
            for entry in entries:
                if entry.current:
                    data["temps"].append({
                        "name": entry.label or name,
                        "value": round(entry.current, 1),
                    })
    except Exception:
        pass
    data["temps"] = data["temps"][:5]

    try:
        battery = psutil.sensors_battery()
        if battery is not None:
            data["battery"] = {
                "percent": round(battery.percent),
                "plugged": bool(battery.power_plugged),
            }
    except Exception:
        pass

    interface_stats = psutil.net_if_stats()
    for name, addrs in psutil.net_if_addrs().items():
        stats = interface_stats.get(name)
        if stats is not None and not stats.isup:
            continue
        mac = next((a.address for a in addrs if a.family == psutil.AF_LINK), "")
        ip = next((a.address for a in addrs if a.family == socket.AF_INET), "")
        if mac and ip:
            data["macs"].append({"name": name, "mac": mac, "ip": ip})

    return data
