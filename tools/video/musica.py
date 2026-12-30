"""Banda sonora de cada video, sintetizada desde cero. Uso: python musica.py <video> celebracion.wav salida.wav"""
import json, os, sys, wave
import numpy as np
J = json.load(open(os.path.join(os.path.dirname(os.path.abspath(__file__)), 'videos.json'), encoding='utf-8')); V = J['videos'][sys.argv[1]]
SCENES, at_ = [], 0.0                                                                           # (inicio, nombre, sonidos)
for k in V['lista']: SCENES.append((at_, k, J['escenas'][k])); at_ += J['escenas'][k]['dur']
SR, END, BEAT = 44100, at_, 0.5
P, X = V['fiesta'], SCENES[-1][0]                                                               # empieza la fiesta y empieza el final
rng = np.random.default_rng(7)
music = np.zeros((int(SR * END), 2)); fx = np.zeros_like(music); kicks = []
def add(bus, at, y, gain, pan=0.0):
    i = int(at * SR); n = min(len(y), len(bus) - i)
    if n > 0: bus[i:i + n] += y[:n, None] * gain * np.array([min(1, 1 - pan), min(1, 1 + pan)])
def T(d): return np.arange(int(d * SR)) / SR
def hz(m): return 440 * 2 ** ((m - 69) / 12)
def band(y, lo, hi):
    f = np.fft.rfft(y); q = np.fft.rfftfreq(len(y), 1 / SR); f *= 1 / (1 + (lo / np.maximum(q, 1)) ** 4) / (1 + (q / hi) ** 4); return np.fft.irfft(f, len(y))
def edge(y, a=.004, r=.02):
    n, m = int(a * SR), int(r * SR); y = y.copy(); y[:n] *= np.linspace(0, 1, n); y[-m:] *= np.linspace(1, 0, m); return y
def noise(d, lo, hi): y = band(rng.standard_normal(int(d * SR)), lo, hi); return y / np.abs(y).max()
def kick(): t = T(.32); return edge(np.sin(2 * np.pi * (46 * t + 5.2 * (1 - np.exp(-t * 32)))) * np.exp(-t * 9), .001)
def clap(): t = T(.22); return edge(noise(.22, 900, 6500) * (np.exp(-t * 24) + .6 * np.exp(-((t - .012) / .004) ** 2)))
def hat(d=.05): return edge(noise(d, 7000, 16000) * np.exp(-T(d) * 60), .001, .01)
def pluck(m, d=.45):
    t = T(d); f = hz(m); return edge(sum(np.sin(2 * np.pi * f * k * t) * np.exp(-t * (6 + 4 * k)) / k ** 1.2 for k in range(1, 7)), .002)
def bell(m, d=1.6): t = T(d); f = hz(m); return edge((np.sin(2 * np.pi * f * t) + .35 * np.sin(2 * np.pi * f * 3.0 * t) * np.exp(-t * 9)) * np.exp(-t * 3), .002, .1)
def bass(m, d): t = T(d); f = hz(m); return edge(np.tanh(1.6 * (np.sin(2 * np.pi * f * t) + .35 * np.sin(4 * np.pi * f * t))) * np.exp(-t * 2.2), .004, .03)
def pad(ms, d):
    t = T(d); y = sum(np.sin(2 * np.pi * hz(m) * k * (1 + dt) * t + rng.uniform(0, 6)) / k ** 1.6 for m in ms for k in range(1, 5) for dt in (-.003, .003)); return edge(y / len(ms), .12, .25)
CH = [(48, [60, 64, 67]), (43, [59, 62, 67]), (45, [60, 64, 69]), (41, [60, 65, 69])]      # Do, Sol, La menor, Fa
# Misterio: notas sueltas hasta que empieza la fiesta (o la carrera)
runs = [s for s, k, _ in SCENES if k == 'intro']
for i in range(int(((runs[0] if runs else P) - .1) / BEAT)): m = [57, 60, 64, 60][i % 4]; add(music, i * BEAT + .1, pluck(m, .5), .30, .3 * (-1) ** i); add(music, i * BEAT + .1, hat(), .10)
# Carrera: redoble que sube hasta la caída
for r in runs:
    for i in range(14): add(music, r + .05 + i * .125, clap(), .05 + .018 * i)
# Fiesta
beats = int(round((X - P) / BEAT))
for b in range(beats):
    s = P + b * BEAT; root, notes = CH[b // 4 % 4]
    if b % 32 != 31: add(music, s, kick(), .85); kicks.append(s)
    if b % 2: add(music, s, clap(), .34)
    for h in range(4): add(music, s + h * .125, hat(), .13 if h == 2 else .06, .25)
    for o in (.25, .375 if b % 2 else .25): add(music, s + o, bass(root, .22), .22)
    add(music, s, bass(root, .2), .30)
    if b % 4 == 0: add(music, s, pad(notes, min(2.0, X - s + .2)), .11)
    arp = [notes[0] + 12, notes[1] + 12, notes[2] + 12, notes[1] + 12]
    if b >= 4:
        for h, m in enumerate([arp[(b % 2) * 2], None, arp[(b % 2) * 2 + 1], arp[2] if b % 4 == 3 else None]):
            if m: add(music, s + h * .125, pluck(m), .20, -.3 if h else .3)
    if b >= 4 and b % 4 == 0 and s + 1 < X:                                                     # melodía sencilla
        for i, m in enumerate([[76, 79, 84], [74, 79, 83], [76, 81, 84], [77, 81, 84]][b // 4 % 4]): add(music, s + [0, .375, .75][i], bell(m, .9), .13, .2)
# Final: caja de música
for i, (root, notes) in enumerate([CH[3], CH[1], CH[0]]):
    s = X + i * 2; d = 2.0 if i < 2 else 1.5
    add(music, s, pad(notes, d + .2), .16); add(music, s, bass(root, 1.2), .20)
    for j, m in enumerate([notes[0], notes[2], notes[1] + 12, notes[2] + 12]): add(music, s + j * BEAT * (1 if i < 2 else .6), bell(m + 12), .17, .3 * (-1) ** j)
add(music, X + 4, bell(96, 1.5), .12)
# Bombeo: la música cede un poco en cada bombo
pump = np.ones(len(music)); n = int(.22 * SR)
for s in kicks: i = int(s * SR); pump[i:i + n] = np.minimum(pump[i:i + n], np.linspace(.62, 1, n)[:len(pump) - i])
music *= pump[:, None]
# Efectos: los tiempos de cada escena están en videos.json
def tap(): t = T(.06); return edge(np.sin(2 * np.pi * (1500 - 7000 * t) * t) * np.exp(-t * 70), .001, .01)
def pop(up=1): t = T(.16); return edge(np.sin(2 * np.pi * (380 * t + up * 1700 * t ** 2)) * np.exp(-t * 14), .002)
with wave.open(sys.argv[2]) as f: cheer = np.frombuffer(f.readframes(f.getnframes()), '<i2') / 32768
for n, (s, name, q) in enumerate(SCENES):
    if n and name != 'intro': t = T(.5); add(fx, s - .2, noise(.5, 400, 5000) * np.sin(np.pi * t / .5) ** 2, .20)
    for o in q.get('toque', []): add(fx, s + o, tap(), .40)
    for o in q.get('pop', []): add(fx, s + o, pop(), .22)
    for o in q.get('golpe', []): add(fx, s + o, edge(np.sin(2 * np.pi * 62 * T(.3)) * np.exp(-T(.3) * 12)), .35)
    if 'teclas' in q:
        a, count, gap = q['teclas']
        for i in range(count): add(fx, s + a + i * gap, noise(.03, 1800, 7000) * np.exp(-T(.03) * 160), .22)
    if 'voz' in q:
        for i in range(q['voz'][1]): add(fx, s + q['voz'][0] + i * .14, bell(72 + 2 * (i % 3), .2), .07)
    if 'festejo' in q: add(fx, s, cheer, .85)
for s in (2.0, 2.5, 3.5, 4.5): add(fx, X + s, kick(), .28); add(fx, X + s + .16, kick(), .18)     # latidos
add(fx, X + 2, bell(88), .16)
mix = music * .8 + fx
d = int(.19 * SR); mix[d:] += mix[:-d, ::-1] * .10                                             # un poco de sala
mix = np.tanh(mix / np.percentile(np.abs(mix), 99.9) * 1.25) * .84
n = int(.7 * SR); mix[-n:] *= np.linspace(1, 0, n)[:, None]
with wave.open(sys.argv[3], 'wb') as f: f.setnchannels(2); f.setsampwidth(2); f.setframerate(SR); f.writeframes((mix * 32767).astype('<i2').tobytes())
