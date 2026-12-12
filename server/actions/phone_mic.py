"""Воспроизведение звука с микрофона телефона на компьютере."""
import queue
import threading

import numpy as np
import soundcard as sc

SAMPLE_RATE = 16000


class MicPlayer:
    def __init__(self, samplerate: int = SAMPLE_RATE) -> None:
        self.samplerate = samplerate
        self._queue: queue.Queue = queue.Queue(maxsize=50)
        self._stop = threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)

    def start(self) -> None:
        self._thread.start()

    def _run(self) -> None:
        try:
            speaker = sc.default_speaker()
            with speaker.player(samplerate=self.samplerate) as player:
                while not self._stop.is_set():
                    try:
                        data = self._queue.get(timeout=0.3)
                    except queue.Empty:
                        continue
                    if data is None:
                        break
                    player.play(data)
        except Exception:
            pass

    def feed(self, pcm: bytes) -> None:
        data = np.frombuffer(pcm, dtype=np.int16).astype(np.float32) / 32767.0
        try:
            self._queue.put_nowait(data)
        except queue.Full:
            pass

    def stop(self) -> None:
        self._stop.set()
        try:
            self._queue.put_nowait(None)
        except queue.Full:
            pass
