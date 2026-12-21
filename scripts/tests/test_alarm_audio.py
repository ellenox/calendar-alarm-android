import math
import struct
import unittest
import wave
from pathlib import Path


class AlarmAudioTest(unittest.TestCase):
    def test_bundled_loops_have_sustained_level_without_clipping(self):
        raw = Path(__file__).resolve().parents[2] / "src/main/res/raw"
        for name in ("bell", "chime"):
            with self.subTest(sound=name), wave.open(str(raw / f"{name}.wav")) as audio:
                self.assertEqual(audio.getsampwidth(), 2)
                data = audio.readframes(audio.getnframes())
                samples = [value / 32768 for value, in struct.iter_unpack("<h", data)]
                rms = math.sqrt(sum(x * x for x in samples) / len(samples))
                self.assertGreater(20 * math.log10(rms), -11)
                self.assertLess(max(map(abs, samples)), 0.99)
