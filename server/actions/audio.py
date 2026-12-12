"""Громкость, микрофон и устройства вывода Windows."""
import comtypes
from ctypes import POINTER, cast
from typing import Optional

from pycaw.constants import AudioDeviceState
from pycaw.pycaw import IAudioEndpointVolume
from pycaw.utils import AudioUtilities, ERole


def _init_com() -> None:
    try:
        comtypes.CoInitialize()
    except OSError:
        pass


def _speakers():
    _init_com()
    return AudioUtilities.GetSpeakers()


def _mic_volume():
    _init_com()
    device = AudioUtilities.GetMicrophone()
    if not device:
        return None
    interface = device.Activate(IAudioEndpointVolume._iid_, comtypes.CLSCTX_ALL, None)
    return cast(interface, POINTER(IAudioEndpointVolume))


def _sessions():
    _init_com()
    return [s for s in AudioUtilities.GetAllSessions() if s.SimpleAudioVolume]


def _session_name(session) -> str:
    if session.Process:
        try:
            name = session.Process.name()
            return name[:-4] if name.lower().endswith(".exe") else name
        except Exception:
            pass
    return "Системные звуки"


def info() -> dict:
    speakers = _speakers()
    volume = speakers.EndpointVolume
    apps = []
    for session in _sessions():
        simple = session.SimpleAudioVolume
        apps.append({
            "id": session.Identifier,
            "name": _session_name(session),
            "volume": round(simple.GetMasterVolume() * 100),
            "muted": bool(simple.GetMute()),
        })
    apps.sort(key=lambda item: item["name"].lower())

    devices = [
        {"id": device.id, "name": device.FriendlyName}
        for device in AudioUtilities.GetAllDevices()
        if device.state == AudioDeviceState.Active and device.id.startswith("{0.0.0.")
    ]
    mic = _mic_volume()
    return {
        "master": round(volume.GetMasterVolumeLevelScalar() * 100),
        "muted": bool(volume.GetMute()),
        "mic_muted": bool(mic.GetMute()) if mic else False,
        "apps": apps,
        "devices": devices,
        "default": speakers.id,
    }


def _find_session(app_id: str):
    for session in _sessions():
        if session.Identifier == app_id:
            return session
    return None


def set_volume(level: float, app_id: Optional[str] = None) -> None:
    value = max(0.0, min(1.0, float(level) / 100.0))
    if app_id:
        session = _find_session(app_id)
        if session is None:
            raise ValueError("Программа не найдена")
        session.SimpleAudioVolume.SetMasterVolume(value, None)
    else:
        _speakers().EndpointVolume.SetMasterVolumeLevelScalar(value, None)


def set_mute(mute: bool, app_id: Optional[str] = None) -> None:
    value = 1 if mute else 0
    if app_id:
        session = _find_session(app_id)
        if session is None:
            raise ValueError("Программа не найдена")
        session.SimpleAudioVolume.SetMute(value, None)
    else:
        _speakers().EndpointVolume.SetMute(value, None)


def set_mic_mute(mute: bool) -> None:
    mic = _mic_volume()
    if mic is None:
        raise ValueError("Микрофон не найден")
    mic.SetMute(1 if mute else 0, None)


def set_device(device_id: str) -> None:
    known = {device.id for device in AudioUtilities.GetAllDevices()}
    if device_id not in known:
        raise ValueError("Устройство не найдено")
    AudioUtilities.SetDefaultDevice(
        device_id,
        [ERole.eConsole, ERole.eMultimedia, ERole.eCommunications],
    )
