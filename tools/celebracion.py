"""Genera el sonido de la bienvenida: pasos, zumbido del salto y un "siuuu" de tribuna. Uso: python celebracion.py salida.wav"""
import sys, wave
import numpy as np

SR = 44100
rng = np.random.default_rng(7)
out = np.zeros(int(SR * 3.6))
JUMP, LAND = 1.10, 1.80            # los mismos tiempos que la animación (Celebration.kt)

def add(at, sound, gain):
    i = int(at * SR); n = min(len(sound), len(out) - i); out[i:i + n] += sound[:n] * gain

def shaped_noise(n, centre, width):
    """Ruido cuya banda se mueve: centre y width en Hz por muestra."""
    x = rng.standard_normal(n); y = np.zeros(n); a = b = 0.0
    r = np.exp(-np.pi * width / SR); c = 2 * r * np.cos(2 * np.pi * centre / SR); g = 1 - r
    for i in range(n):
        y[i] = g[i] * x[i] + c[i] * a - r[i] ** 2 * b; b, a = a, y[i]
    return y / (np.abs(y).max() + 1e-9)

def voice(length, pitch):
    """Una voz: /s/ corta y luego i -> u, con tono que sube y cae."""
    n = int(length * SR); t = np.arange(n) / n
    f0 = pitch * (1 + 0.10 * np.sin(np.pi * np.minimum(t * 1.6, 1)) - 0.16 * t ** 2) * (1 + 0.012 * np.sin(2 * np.pi * 5.5 * t * length + rng.uniform(0, 6)))
    phase = 2 * np.pi * np.cumsum(f0) / SR
    k = 1 / (1 + np.exp(-(t - 0.24) * 22))                       # paso de la i a la u
    formants = [(300 + 30 * k, 90, 1.0), (2250 - 1450 * k, 150, 0.75), (2950 - 650 * k, 220, 0.30)]
    y = np.zeros(n)
    for h in range(1, 26):
        f = f0 * h
        amp = sum(g / (1 + ((f - c) / (w * 1.4)) ** 2) for c, w, g in formants) / h ** 0.35
        y += np.where(f < 9000, amp, 0) * np.sin(h * phase)
    env = np.minimum(t / 0.04, 1) * np.minimum((1 - t) / 0.35, 1)
    return y * env / 3

# Pasos de la carrera
for i in range(6):
    n = int(0.07 * SR); t = np.arange(n) / SR
    add(0.05 + i * 0.18, np.sin(2 * np.pi * (95 - 500 * t) * t) * np.exp(-t * 60), 0.16 + 0.03 * i)
# Zumbido del salto
n = int(0.72 * SR); t = np.linspace(0, 1, n)
add(JUMP - 0.03, shaped_noise(n, 350 + 1900 * np.sin(np.pi * t) ** 1.5, np.full(n, 420.0)) * np.sin(np.pi * t) ** 2, 0.38)
# Caída
n = int(0.3 * SR); t = np.arange(n) / SR
add(LAND, np.sin(2 * np.pi * (75 - 90 * t) * t) * np.exp(-t * 16), 0.6)
# "Siuuu": una voz al frente y la tribuna detrás
n = int(0.17 * SR); t = np.linspace(0, 1, n)
add(LAND - 0.12, shaped_noise(n, np.full(n, 6200.0), np.full(n, 2600.0)) * np.sin(np.pi * t), 0.30)
add(LAND + 0.02, voice(1.45, 178), 0.55)
for _ in range(16):
    add(LAND + rng.uniform(0.0, 0.12), voice(rng.uniform(1.2, 1.6), rng.choice([130, 165, 196, 250]) * rng.uniform(0.94, 1.06)), 0.10)
n = int(1.7 * SR); t = np.linspace(0, 1, n)
add(LAND, shaped_noise(n, np.full(n, 900.0), np.full(n, 900.0)) * np.minimum(t * 8, 1) * (1 - t) ** 1.5, 0.12)
# Eco de estadio
for delay, gain in [(0.11, 0.25), (0.23, 0.16), (0.37, 0.09)]:
    d = int(delay * SR); out[d:] += out[:-d].copy() * gain
out = np.tanh(out / np.abs(out).max() * 1.5) * 0.8
out[-int(0.15 * SR):] *= np.linspace(1, 0, int(0.15 * SR))
with wave.open(sys.argv[1], "wb") as f:
    f.setnchannels(1); f.setsampwidth(2); f.setframerate(SR); f.writeframes((out * 32767).astype("<i2").tobytes())
