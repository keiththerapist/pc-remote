"""Захват звука компьютера (то, что играет в колонках) для трансляции на телефон."""
import numpy as np

SAMPLE_RATE = 22050


def open_loopback():
    """Возвращает объект записи системного звука (Windows loopback)."""
    import soundcard as sc

    speaker = sc.default_speaker()
    if speaker is None:
        raise ValueError("Не найдено устройство вывода звука")
    microphone = sc.get_microphone(id=str(speaker.name), include_loopback=True)
    if microphone is None:
        raise ValueError("Windows не даёт записать звук с этого устройства")
    return microphone.recorder(samplerate=SAMPLE_RATE)


def to_pcm16(data) -> bytes:
    """float32 стерео -> 16-бит моно PCM."""
    mono = data.mean(axis=1)
    return (np.clip(mono, -1.0, 1.0) * 32767).astype(np.int16).tobytes()
