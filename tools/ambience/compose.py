"""
Makes the music moods for the app's Ambience (ADR 0008): three original four-minute tracks per mood, written as
Opus files plus the ambience.json manifest the app reads. Everything here is generated from fixed seeds, so the
tracks are this project's own work (CC0) and the same every run.

    python tools/ambience/compose.py OUT_DIR            all 21 tracks and ambience.json
    python tools/ambience/compose.py OUT_DIR calm 0     one track, for trying changes

Needs numpy and ffmpeg with libopus. The "Ambience music" workflow runs it and publishes the release.
"""
import hashlib
import json
import os
import subprocess
import sys
import zlib

import numpy as np
SR = 44100
DUR = 240.0
N = int(SR * DUR)

def note_hz(n):  # MIDI
    return 440.0 * 2 ** ((n - 69) / 12)

def env_seg(n, attack, release):
    e = np.ones(n, np.float32)
    a = int(attack * SR); r = int(release * SR)
    # Equal-power curves: two overlapping chords keep the same loudness, no dip between them.
    if a: e[:a] = np.sin(np.linspace(0, np.pi / 2, a, dtype=np.float32))
    if r: e[-r:] *= np.cos(np.linspace(0, np.pi / 2, r, dtype=np.float32))
    return e

def pad_voice(freq, n, rng, harmonics=5, bright=0.5, detune=0.004):
    t = np.arange(n, dtype=np.float32) / SR
    out = np.zeros((2, n), np.float32)
    for side in (0, 1):
        for d in (-detune, detune):
            f = freq * (1 + d + (side - 0.5) * detune * 0.6)
            ph = rng.uniform(0, 2 * np.pi)
            for h in range(1, harmonics + 1):
                amp = (1.0 / h) * (bright ** (h - 1))
                out[side] += amp * np.sin(2 * np.pi * f * h * t + ph * h).astype(np.float32)
    # slow tremolo-ish swell
    lfo = 0.8 + 0.2 * np.sin(2 * np.pi * rng.uniform(0.03, 0.08) * t + rng.uniform(0, 6.28))
    return out * lfo.astype(np.float32)

def bell(freq, n, decay=3.0, inharm=(1, 2.01, 3.03, 4.2), amps=(1, .45, .25, .12)):
    t = np.arange(n, dtype=np.float32) / SR
    s = np.zeros(n, np.float32)
    for r, a in zip(inharm, amps):
        s += a * np.sin(2 * np.pi * freq * r * t) * np.exp(-t * (1 + r) / decay)
    att = min(n, int(0.01 * SR)); s[:att] *= np.linspace(0, 1, att)
    return s

def pluck(freq, n, rng, damp=0.996):
    period = int(SR / freq)
    buf = rng.uniform(-1, 1, period).astype(np.float32)
    out = np.zeros(n, np.float32)
    # Karplus-Strong, vectorised per period
    pos = 0
    while pos < n:
        m = min(period, n - pos)
        out[pos:pos + m] = buf[:m]
        nb = damp * 0.5 * (buf + np.roll(buf, -1))
        buf = nb
        pos += period
    return out

def lowpass(x, hz):
    # A gentle zero-phase low-pass in the frequency domain: cheap, and fine for ambience.
    X = np.fft.rfft(x); f = np.fft.rfftfreq(len(x), 1 / SR)
    X *= 1 / np.sqrt(1 + (f / hz) ** 2)
    return np.fft.irfft(X, len(x)).astype(np.float32)

def bandpass_noise(n, lo, hi, rng, color=0.0):
    x = rng.standard_normal(n).astype(np.float32)
    X = np.fft.rfft(x); f = np.fft.rfftfreq(n, 1 / SR)
    mask = ((f >= lo) & (f <= hi)).astype(np.float32)
    # soft edges
    mask = np.convolve(mask, np.hanning(401) / np.hanning(401).sum(), mode='same')
    if color:
        X *= np.where(f > 1, (np.maximum(f, 1.0) / 1000.0) ** (-color / 2), 0)
    return np.fft.irfft(X * mask, n).astype(np.float32)

def reverb(stereo, rng, secs=4.0, wet=0.45):
    n = stereo.shape[1]
    ir_n = int(secs * SR)
    t = np.arange(ir_n) / SR
    out = np.empty_like(stereo)
    size = 1 << int(np.ceil(np.log2(n + ir_n)))
    for c in range(2):
        ir = rng.standard_normal(ir_n) * np.exp(-t * 6.9 / secs)
        ir = lowpass(ir.astype(np.float32), 5000)
        ir /= np.sqrt((ir ** 2).sum())
        y = np.fft.irfft(np.fft.rfft(stereo[c], size) * np.fft.rfft(ir, size), size)[:n]
        out[c] = (1 - wet) * stereo[c] + wet * y.astype(np.float32)
    return out

def slow_rand(n, rng, secs=8.0, lo=0.0, hi=1.0):
    k = int(n / (secs * SR)) + 3
    pts = rng.uniform(lo, hi, k)
    x = np.linspace(0, k - 1, n)
    i = np.floor(x).astype(int); fr = x - i
    fr = fr * fr * (3 - 2 * fr)
    return (pts[i] * (1 - fr) + pts[np.minimum(i + 1, k - 1)] * fr).astype(np.float32)

# Moods: root (midi), chord list (intervals), chord seconds, pad brightness, extras
CH = {
 'm9': [0, 7, 10, 14, 15], 'maj7': [0, 7, 11, 16], 'maj9': [0, 7, 11, 14, 16], 'add9': [0, 7, 14, 16],
 'm7': [0, 7, 10, 15], 'sus2': [0, 7, 14], 'sus4': [0, 7, 12, 17], '7b9': [0, 10, 13, 16], 'm': [0, 7, 12, 15],
 'maj': [0, 7, 12, 16], 'm11': [0, 10, 15, 17, 26], 'dim': [0, 6, 12, 15], 'lyd': [0, 7, 11, 18],
}
MOODS = {
 'sci_fi':   dict(prog=[[(0,'m9'),(-4,'lyd'),(3,'maj7'),(-2,'sus2')], [(0,'m11'),(5,'maj9'),(-5,'lyd'),(2,'m7')], [(0,'sus2'),(-4,'maj7'),(-7,'lyd'),(-2,'add9')]],
                  roots=[50, 48, 52], chord_s=24, bright=0.55, extra='arp', octave_bass=True),
 'fantasy':  dict(prog=[[(0,'maj'),(5,'add9'),(-3,'m7'),(7,'sus4')], [(0,'add9'),(-5,'maj'),(-3,'m'),(-7,'maj9')], [(0,'sus2'),(2,'m7'),(5,'maj9'),(7,'maj')]],
                  roots=[50, 55, 53], chord_s=20, bright=0.5, extra='harp', octave_bass=True),
 'drama':    dict(prog=[[(0,'m'),(-4,'maj7'),(3,'maj'),(-2,'maj')], [(0,'m9'),(-7,'m7'),(-4,'maj9'),(-5,'sus4')], [(0,'m7'),(5,'m9'),(-2,'add9'),(-4,'maj7')]],
                  roots=[48, 50, 45], chord_s=22, bright=0.45, extra='piano', octave_bass=True),
 'thriller': dict(prog=[[(0,'m'),(1,'maj'),(0,'m'),(6,'dim')], [(0,'sus2'),(-1,'m'),(0,'sus2'),(6,'m')], [(0,'m'),(3,'dim'),(0,'m'),(-1,'maj')]],
                  roots=[45, 43, 47], chord_s=18, bright=0.35, extra='pulse', octave_bass=True),
 'mystery':  dict(prog=[[(0,'m9'),(-4,'lyd'),(-7,'m9'),(-5,'7b9')], [(0,'m7'),(5,'m9'),(-2,'maj7'),(-5,'7b9')], [(0,'m11'),(-3,'maj9'),(2,'m7'),(-5,'7b9')]],
                  roots=[52, 50, 48], chord_s=20, bright=0.4, extra='vibes', octave_bass=True),
 'calm':     dict(prog=[[(0,'maj9'),(-3,'m7'),(5,'maj7'),(7,'sus4')], [(0,'add9'),(4,'m7'),(5,'maj9'),(-5,'add9')], [(0,'maj7'),(2,'m9'),(5,'add9'),(7,'sus2')]],
                  roots=[53, 55, 50], chord_s=24, bright=0.4, extra='piano_soft', octave_bass=False),
}

def compose_music(mood, k):
    cfg = MOODS[mood]
    rng = np.random.default_rng(zlib.crc32(f"{mood}-{k}".encode()))
    prog = cfg['prog'][k]; root = cfg['roots'][k]; cs = cfg['chord_s']
    mix = np.zeros((2, N), np.float32)
    seg = int(cs * SR); over = int(6 * SR)
    pos = 0; ci = 0
    chords_at = []
    while pos < N:
        off, kind = prog[ci % len(prog)]
        n = min(seg + over, N - pos)
        e = env_seg(n, 6.0 if pos else 0.5, min(6.0, n / SR / 2))
        notes = [root + off + iv for iv in CH[kind]]
        chords_at.append((pos, n, notes))
        for i, m in enumerate(notes):
            v = pad_voice(note_hz(m), n, rng, harmonics=5, bright=cfg['bright']) * (0.16 / (1 + i * 0.15))
            mix[:, pos:pos + n] += v * e
        if cfg['octave_bass']:
            b = pad_voice(note_hz(root + off - 12), n, rng, harmonics=3, bright=0.3) * 0.18
            mix[:, pos:pos + n] += b * e
        pos += seg; ci += 1
    # filter movement on pads
    sweep = slow_rand(N, rng, 20, 0.0, 1.0)
    for c in range(2):
        lo = lowpass(mix[c], 700); hi = mix[c] - lo
        mix[c] = lo + hi * (0.35 + 0.65 * sweep)
    extra = cfg['extra']
    def place(sig, at, pan, gain):
        n = min(len(sig), N - at)
        if n <= 0: return
        mix[0, at:at + n] += sig[:n] * gain * (1 - pan)
        mix[1, at:at + n] += sig[:n] * gain * pan
    for (p0, n, notes) in chords_at:
        top = [m + 12 for m in notes]
        if extra == 'arp':
            step = rng.choice([0.375, 0.5])
            if rng.uniform() < 0.7:
                start = p0 + int(rng.uniform(2, 8) * SR); cnt = int(rng.integers(8, 20))
                for j in range(cnt):
                    m = top[j % len(top)] + 12 * (j // len(top) % 2)
                    s = bell(note_hz(m), int(1.5 * SR), decay=0.8, inharm=(1, 2, 3), amps=(1, .2, .05))
                    place(s, start + int(j * step * SR), 0.5 + 0.35 * np.sin(j * 0.7), 0.05 * (1 - j / cnt) ** 0.5)
        elif extra == 'harp':
            if rng.uniform() < 0.75:
                start = p0 + int(rng.uniform(2, 10) * SR)
                for j, m in enumerate(sorted(top + [top[0] + 12, top[1] + 12])):
                    s = pluck(note_hz(m), int(4 * SR), rng)
                    place(s, start + int(j * 0.18 * SR), 0.3 + 0.4 * j / 6, 0.09)
        elif extra in ('piano', 'piano_soft', 'vibes'):
            cnt = int(rng.integers(2, 6))
            for j in range(cnt):
                m = top[int(rng.integers(0, len(top)))] + (12 if rng.uniform() < 0.3 else 0)
                if extra == 'vibes':
                    s = bell(note_hz(m), int(4 * SR), decay=2.5, inharm=(1, 4.0, 10.0), amps=(1, .25, .05))
                    s *= (1 + 0.3 * np.sin(2 * np.pi * 5 * np.arange(len(s)) / SR)).astype(np.float32)
                else:
                    s = bell(note_hz(m), int(5 * SR), decay=2.0 if extra == 'piano' else 2.8,
                             inharm=(1, 2, 3, 4), amps=(1, .35, .12, .05))
                place(s, p0 + int(rng.uniform(1, cs) * SR), rng.uniform(0.3, 0.7), 0.07 if extra != 'piano_soft' else 0.05)
        elif extra == 'pulse':
            pass
    if extra == 'pulse':
        t = np.arange(N) / SR
        beat = 1.25
        ph = (t % beat) / beat
        thump = np.exp(-ph * 30) * np.sin(2 * np.pi * 50 * t)
        thump2 = np.exp(-((ph - 0.22) % 1) * 30) * np.sin(2 * np.pi * 46 * t) * 0.6
        presence = slow_rand(N, rng, 25, 0.0, 1.0) ** 2
        pulse = ((thump + thump2) * presence * 0.22).astype(np.float32)
        mix += pulse
        # high, thin, uneasy string
        hi = bandpass_noise(N, 2500, 3200, rng) * slow_rand(N, rng, 15, 0, 1) ** 3 * 0.25
        mix[0] += hi; mix[1] += np.roll(hi, 900)
    mix = reverb(mix, rng, secs=5.0 if mood != 'thriller' else 4.0, wet=0.5)
    return mix

def compose_forest(k):
    rng = np.random.default_rng(1000 + k)
    t = np.arange(N) / SR
    mix = np.zeros((2, N), np.float32)
    # leaves and wind through trees
    for c in range(2):
        leaves = bandpass_noise(N, 800, 6000, rng, color=1.0)
        leaves /= np.abs(leaves).max() + 1e-9
        mix[c] += leaves * (0.08 + 0.4 * slow_rand(N, rng, 6, 0, 1) ** 2) * 0.4
        wind = bandpass_noise(N, 80, 500, rng, color=2.0); wind /= np.abs(wind).max() + 1e-9
        mix[c] += wind * slow_rand(N, rng, 10, 0.1, 0.5)
    if k != 1:  # a distant stream in two of three
        s = bandpass_noise(N, 300, 3000, rng, color=0.5); s /= np.abs(s).max() + 1e-9
        mix[0] += s * 0.18; mix[1] += np.roll(s, 3000) * 0.18
    # birds: a few species, each a chirp pattern
    species = [(rng.uniform(2500, 4500), rng.uniform(0.5, 1.5), int(rng.integers(2, 6))) for _ in range(4)]
    for (f0, sweep, notes) in species:
        at = rng.uniform(0, 10)
        while at < DUR - 5:
            pan = rng.uniform(0.1, 0.9); dist = rng.uniform(0.2, 1.0)
            for j in range(notes):
                d = rng.uniform(0.06, 0.18); n = int(d * SR)
                tt = np.arange(n) / SR
                f = f0 * (1 + sweep * (tt / d - 0.5) * (1 if j % 2 else -1) * 0.4)
                ph = 2 * np.pi * np.cumsum(f) / SR
                s = (np.sin(ph) * np.sin(np.pi * tt / d) ** 2).astype(np.float32)
                p0 = int((at + j * (d + rng.uniform(0.03, 0.1))) * SR)
                if p0 + n < N:
                    mix[0, p0:p0 + n] += s * 0.3 * dist * (1 - pan)
                    mix[1, p0:p0 + n] += s * 0.3 * dist * pan
            at += rng.exponential(9.0) + 2
    mix = reverb(mix, rng, secs=2.5, wet=0.3)
    return mix

def finish(mix, path_wav):
    # fades so tracks join softly, level to the ambience target, gentle limit
    f = int(4 * SR)
    ramp = np.sin(np.linspace(0, np.pi / 2, f)) ** 2
    mix[:, :f] *= ramp; mix[:, -f:] *= ramp[::-1]
    mix -= mix.mean(axis=1, keepdims=True)
    rms = np.sqrt((mix ** 2).mean())
    mix *= 0.063 / rms
    peak = np.abs(mix).max()
    if peak > 0.9:
        mix = np.tanh(mix / 0.9) * 0.9
    pcm = (np.clip(mix, -1, 1) * 32767).astype('<i2').T.copy()
    pcm.tofile(path_wav)
    return float(np.sqrt((mix ** 2).mean())), float(np.abs(mix).max())

MOOD_NAMES = ['sci_fi', 'fantasy', 'drama', 'thriller', 'mystery', 'calm', 'forest']


def render(out_dir, mood, k):
    mix = compose_forest(k) if mood == 'forest' else compose_music(mood, k)
    raw = os.path.join(out_dir, f'{mood}-{k + 1}.raw')
    rms, peak = finish(mix, raw)
    ogg = os.path.join(out_dir, f'{mood}-{k + 1}.ogg')
    subprocess.run(['ffmpeg', '-y', '-loglevel', 'error', '-f', 's16le', '-ar', str(SR), '-ac', '2', '-i', raw,
                    '-c:a', 'libopus', '-b:a', '96k', '-map_metadata', '-1', ogg], check=True)
    os.remove(raw)
    print(mood, k + 1, f'rms={rms:.4f} peak={peak:.3f} size={os.path.getsize(ogg)}', flush=True)


def manifest(out_dir):
    tracks = []
    for f in sorted(os.listdir(out_dir)):
        if not f.endswith('.ogg'):
            continue
        with open(os.path.join(out_dir, f), 'rb') as fh:
            data = fh.read()
        tracks.append(dict(mood=f.rsplit('-', 1)[0], file=f, size=len(data), md5=hashlib.md5(data).hexdigest(),
                           license='CC0-1.0', source='tools/ambience/compose.py'))
    with open(os.path.join(out_dir, 'ambience.json'), 'w') as fh:
        json.dump(dict(version=1, tracks=tracks), fh, indent=1)


if __name__ == '__main__':
    out_dir = sys.argv[1]
    os.makedirs(out_dir, exist_ok=True)
    if len(sys.argv) > 2:
        render(out_dir, sys.argv[2], int(sys.argv[3]))
    else:
        for mood in MOOD_NAMES:
            for k in range(3):
                render(out_dir, mood, k)
        manifest(out_dir)
