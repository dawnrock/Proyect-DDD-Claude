#!/usr/bin/env python3
"""Música de fondo de un vídeo de portfolio (#189, #190) generada con Google Lyria RealTime.

Una sola sesión de Lyria que va creciendo por fases y cambia a un clímax épico justo antes de la frase final del
vídeo. Lyria tarda unos segundos en reaccionar a un cambio de prompt, así que después se busca en el audio dónde
arranca de verdad el golpe y se desplaza la pista para que caiga en el segundo exacto del inicio del último
fotograma (timing.json). Escribe <vídeo>/audio/music.wav (fuera de git) con la duración del vídeo, fundido de
entrada y de salida.

La clave de Gemini no la ve el script: la red del entorno añade la cabecera x-goog-api-key en las peticiones a
generativelanguage.googleapis.com (secreto de red del entorno). El SDK exige una clave, así que recibe una de relleno.

    python3 portfolio/video/music-lyria.py <vídeo> [--bpm 88] [--seed 7]
Requisitos: pip install google-genai numpy, y ffmpeg.
"""

import argparse
import asyncio
import json
import os
import subprocess
import sys
import wave
from pathlib import Path

import numpy as np

SAMPLE_RATE = 48000
CHANNELS = 2
SAMPLE_WIDTH = 2
VIDEOS = Path(__file__).resolve().parent

# Fases de la música, en segundos relativos al golpe (drop). Cada una: prompts con peso, densidad y brillo.
PHASES = [
    (None, [("cinematic ambient intro, soft sustained low strings, sparse piano notes, subtle pulse, minor key", 1.0)], 0.2, 0.3),
    (-0.55, [("cinematic tension building, steady pulsing string ostinato, light percussion, minor key", 1.0)], 0.4, 0.4),
    (-14.0, [("epic orchestral build-up, rising strings, timpani rolls, growing intensity, crescendo", 1.0)], 0.65, 0.5),
    (-2.5, [("epic orchestral climax, full orchestra, powerful brass, choir, big cinematic drums, triumphant", 1.0)], 0.95, 0.75),
]


def read_timing(video_dir: Path) -> tuple[float, float]:
    timing = json.loads((video_dir / "timing.json").read_text(encoding="utf-8"))
    drop = timing["frames"][-1]["start"]
    html = (video_dir / "index.html").read_text(encoding="utf-8")
    marker = 'id="root"'
    root = html[html.index(marker): html.index(">", html.index(marker))]
    total = float(root.split('data-duration="')[1].split('"')[0])
    return drop, total


def phase_starts(drop: float):
    starts = []
    for offset, prompts, density, brightness in PHASES:
        if offset is None:
            at = 0.0
        elif offset > -1:  # fracción del tiempo hasta el golpe
            at = drop * -offset
        else:
            at = drop + offset
        starts.append((max(0.0, at), prompts, density, brightness))
    return starts


async def generate(seconds: float, drop: float, bpm: int, seed: int) -> bytes:
    from google import genai
    from google.genai import types

    client = genai.Client(api_key=os.environ.get("GEMINI_API_KEY", "proxy-injected"),
                          http_options={"api_version": "v1alpha"})
    target = int(seconds * SAMPLE_RATE * CHANNELS * SAMPLE_WIDTH)
    bytes_per_second = SAMPLE_RATE * CHANNELS * SAMPLE_WIDTH
    phases = phase_starts(drop)
    buf = bytearray()

    async with client.aio.live.music.connect(model="models/lyria-realtime-exp") as session:
        async def apply(prompts, density, brightness, first=False):
            await session.set_weighted_prompts(
                prompts=[types.WeightedPrompt(text=text, weight=weight) for text, weight in prompts])
            config = {"density": density, "brightness": brightness}
            if first:
                config.update({"bpm": bpm, "seed": seed, "temperature": 1.0})
            await session.set_music_generation_config(config=types.LiveMusicGenerationConfig(**config))

        _, prompts, density, brightness = phases[0]
        await apply(prompts, density, brightness, first=True)
        await session.play()
        next_phase = 1

        async def collect():
            nonlocal next_phase
            while len(buf) < target:
                async for message in session.receive():
                    content = message.server_content
                    if content and content.audio_chunks:
                        for chunk in content.audio_chunks:
                            buf.extend(chunk.data)
                        position = len(buf) / bytes_per_second
                        while next_phase < len(phases) and position >= phases[next_phase][0]:
                            _, p, d, b = phases[next_phase]
                            await apply(p, d, b)
                            print(f"music: fase {next_phase} en {position:.1f} s", file=sys.stderr)
                            next_phase += 1
                        if len(buf) >= target:
                            return

        await asyncio.wait_for(collect(), timeout=seconds + 30)
    return bytes(buf[:target])


def onset(samples: np.ndarray, drop: float) -> float:
    """El segundo, cerca del golpe previsto, donde la energía salta más."""
    mono = samples.reshape(-1, CHANNELS).astype(np.float32).mean(axis=1) / 32768.0
    hop = SAMPLE_RATE // 20
    rms = np.sqrt(np.convolve(mono ** 2, np.ones(hop) / hop, mode="valid")[::hop] + 1e-12)
    db = 20 * np.log10(rms)
    best, best_time = -1e9, drop
    for i in range(int((drop - 2) * 20), min(len(db) - 30, int((drop + 9) * 20))):
        before = db[max(0, i - 60):i].mean()
        after = db[i:i + 30].mean()
        if after - before > best:
            best, best_time = after - before, i / 20
    print(f"music: golpe detectado en {best_time:.2f} s (+{best:.1f} dB)", file=sys.stderr)
    return best_time


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("video")
    parser.add_argument("--bpm", type=int, default=88)
    parser.add_argument("--seed", type=int, default=7)
    args = parser.parse_args()
    video_dir = VIDEOS / args.video
    drop, total = read_timing(video_dir)
    margin = 10.0
    raw = asyncio.run(generate(total + margin, drop, args.bpm, args.seed))
    samples = np.frombuffer(raw, dtype=np.int16)
    shift = onset(samples, drop) - drop
    start = int(round(max(0.0, shift) * SAMPLE_RATE)) * CHANNELS
    aligned = samples[start:]
    if shift < 0:
        aligned = np.concatenate([np.zeros(int(round(-shift * SAMPLE_RATE)) * CHANNELS, dtype=np.int16), aligned])
    aligned = aligned[: int(total * SAMPLE_RATE) * CHANNELS]
    work = video_dir / "audio" / "music-raw.wav"
    work.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(work), "wb") as w:
        w.setnchannels(CHANNELS)
        w.setsampwidth(SAMPLE_WIDTH)
        w.setframerate(SAMPLE_RATE)
        w.writeframes(aligned.tobytes())
    output = video_dir / "audio" / "music.wav"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(work), "-af",
                    f"afade=t=in:d=3,afade=t=out:st={total - 2.5:.3f}:d=2.5", str(output)], check=True)
    work.unlink()
    print(f"music: {output} · {total:.2f} s · golpe en {drop:.2f} s (desplazado {shift:+.2f} s)")


if __name__ == "__main__":
    main()
