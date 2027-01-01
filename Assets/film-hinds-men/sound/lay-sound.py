#!/usr/bin/env python3
"""Lays The Hind's Men's sound under a cut.

    python3 lay-sound.py OUT.m4a                  the sound alone
    python3 lay-sound.py OUT.mp4 PICTURE.mp4      the sound put on that picture (the picture is copied, not re-encoded)

Needs python3 and ffmpeg, nothing else. Run it from this folder. Change two tables, never the sound files:
  cut.csv    the shots in order and how long each one is in the finished cut, in seconds
  cues.csv   which piece starts where. `at` is the moment in the shot, in seconds of the finished cut, where the
             piece's mark lands (the clash, the splash, the bell). If a blow lands later in the picture, change `at`.
"""
import csv, json, re, subprocess, sys, pathlib
HERE = pathlib.Path(__file__).resolve().parent
LOUD, PEAK = -16.0, 0.80
def ff(*a): return subprocess.run(['ffmpeg', '-hide_banner', '-nostats', '-y', *map(str, a)], capture_output=True, text=True)
def main():
    out = pathlib.Path(sys.argv[1]); picture = sys.argv[2] if len(sys.argv) > 2 else None
    start, t = {}, 0.0
    for r in csv.DictReader(open(HERE / 'cut.csv')): start[r['shot']] = t; t += float(r['length'])
    total = t; files, chains = [], []
    for n, r in enumerate(csv.DictReader(open(HERE / 'cues.csv')), 2):
        f = HERE / 'pieces' / (r['piece'] + '.ogg')
        if r['shot'] not in start: sys.exit(f"cues.csv line {n}: no shot {r['shot']} in cut.csv")
        if not f.exists(): sys.exit(f'cues.csv line {n}: no piece {f.name}')
        begin = start[r['shot']] + float(r['at']) - float(r['mark']); skip = max(0.0, -begin); ms = round(max(0.0, begin) * 1000)
        cut = f"atrim=start={skip:.3f},asetpts=PTS-STARTPTS,afade=t=in:d=0.4," if skip else ""
        chains.append(f'[{len(files)}:a]{cut}aresample=48000,volume={float(r["gain_db"]):.2f}dB,adelay={ms}:all=1[a{len(files)}]'); files += [f]
    ins = [x for f in files for x in ('-i', f)]
    graph = ';'.join(chains) + ';' + ''.join(f'[a{i}]' for i in range(len(files))) + f'amix=inputs={len(files)}:normalize=0:duration=longest,apad,atrim=0:{total:.3f},afade=t=out:st={total - 1.6:.3f}:d=1.6'
    raw = out.with_suffix('.raw.wav')
    def check(p):
        if p.returncode: sys.exit(p.stderr[-1500:])
        return p.stderr
    check(ff(*ins, '-filter_complex', graph + '[m]', '-map', '[m]', '-c:a', 'pcm_f32le', raw))
    gain = 0.0
    for _ in range(3):   # bring it to the loudness, with the limiter in
        log = check(ff('-i', raw, '-af', f'volume={gain:.2f}dB,alimiter=limit={PEAK}:level=0:attack=4:release=90,ebur128', '-f', 'null', '-'))
        gain += LOUD - float(re.findall(r'I:\s+(-?[\d.]+) LUFS', log)[-1])
    tail = ['-af', f'volume={gain:.2f}dB,alimiter=limit={PEAK}:level=0:attack=4:release=90', '-ar', '48000', '-c:a', 'aac', '-b:a', '160k', '-movflags', '+faststart']
    if picture: check(ff('-i', picture, '-i', raw, '-map', '0:v:0', '-map', '1:a:0', '-c:v', 'copy', *tail, '-t', f'{total:.3f}', out))
    else: check(ff('-i', raw, *tail, out))
    raw.unlink()
    log = check(ff('-i', out, '-map', '0:a:0', '-af', 'ebur128=peak=true', '-f', 'null', '-'))
    print(f'{out.name}: {total:.2f} s, {len(files)} cues, {re.findall(r"I:\s+(-?[\d.]+) LUFS", log)[-1]} LUFS, peak {re.findall(r"Peak:\s+(-?[\d.]+) dBFS", log)[-1]} dB')
main()
