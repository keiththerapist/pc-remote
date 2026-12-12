"""Список процессов и завершение зависших программ."""
import psutil


def list_processes(limit: int = 80) -> list:
    items = []
    for proc in psutil.process_iter(["pid", "name", "memory_info", "cpu_percent", "status"]):
        try:
            data = proc.info
            memory = data["memory_info"].rss if data["memory_info"] else 0
            items.append({
                "pid": data["pid"],
                "name": data["name"] or "?",
                "memory": memory,
                "cpu": round(data["cpu_percent"] or 0.0, 1),
                "status": data["status"] or "",
            })
        except (psutil.NoSuchProcess, psutil.AccessDenied):
            continue
    items.sort(key=lambda item: item["memory"], reverse=True)
    return items[:limit]


def kill(pid: int) -> str:
    proc = psutil.Process(pid)
    name = proc.name()
    proc.kill()
    return name
