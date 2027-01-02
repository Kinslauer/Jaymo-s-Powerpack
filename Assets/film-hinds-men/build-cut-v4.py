#!/usr/bin/env python3
"""Builds the picture of The Hind's Men from the takes, and writes sound-v4/cut.csv to match.

    python3 build-cut-v4.py OUT.mp4

SHOTS: shot, take, from and to in the take's own seconds, gamma, and the pictures left out: (first, last) in seconds
of the finished shot before anything is left out. Takes were filmed at half speed, so 2 s of take is 1 s of film.
"""
import subprocess, sys, pathlib
HERE = pathlib.Path(__file__).resolve().parent
FILM = HERE.parent.parent / 'game' / 'film'
SHOTS = [
    ('L01', 't6', 2.3, 11.96, 1.3, []),                                # starts once his speech line is gone
    ('N02B', 't1', 2.4, 15.8, 1.25, []),                               # the lighthouse's own beam lit; N02L t2 is the same shot dark
    ('N04', 't2', 0, 15.2, 1.3, []),                                   # out before a body fills the lens
    ('L03', 't3', 0, 8, 1.3, []),
    ('N05', 't14', 0.666, 9.1327, 1.4, []),                            # the captain is knocked down, not killed, and stays down
    ('L05', 't6', 0, 8.2, 1.3, [(1.133, 1.233)]),                      # the gold outline of the interact key round a fallen man
    ('N07', 't2', 0.8, 9.6, 1.2, []),
    ('L07', 't2', 0, 10.2, 1.3, [(1.333, 1.4)]),                       # a cut head fills the lens
    ('N09', 't13', 0.6, 13.0, 1.5, []),                                # L08 is left out: it has him alive again after this
    ('N13', 't6', 0.6, 13.2, 1.3, []),                                 # out before the dome blinks
    ('N15a', 't4', 1.0, 14.4, 1.4, []),
    ('N15b', 't6', 0.2, 10.2, 1.9, [(0.167, 0.3), (0.734, 0.734), (2.234, 2.234), (3.034, 3.034), (3.767, 3.767)]),   # ink covers the lens
    ('L10c', 't2', 0, 8.4, 1.25, []), ('L11', 't1', 0, 8.4, 1.2, []),
    ('N17', 't12', 0, 13.9, 1.6, []),
    ('L13', 't1', 0, 12, 1.25, []), ('L14', 't2', 0, 18, 1.05, []),
]
FPS = 30
def main():
    ins, chains, rows = [], [], []
    for i, (shot, take, a, b, gamma, out) in enumerate(SHOTS):
        ins += ['-i', str(FILM / f'hind-{shot}-{take}.mp4')]
        total = round((b - a) / 2 * FPS)
        gone = [(round(x * FPS), round(y * FPS)) for x, y in out]
        left = total - sum(y - x + 1 for x, y in gone)
        drop = ''.join(f"*not(between(n,{x},{y}))" for x, y in gone)
        chains.append(f"[{i}:v]trim={a}:{b},setpts=(PTS-STARTPTS)/2,fps={FPS},tpad=stop_mode=clone:stop=3,select='lt(n,{total}){drop}',"
                      f"setpts=N/{FPS}/TB,eq=gamma={gamma},scale=1280:720,setsar=1,format=yuv420p[v{i}]")
        rows.append((shot, left))
    graph = ';'.join(chains) + ';' + ''.join(f'[v{i}]' for i in range(len(SHOTS))) + f'concat=n={len(SHOTS)}:v=1[v]'
    subprocess.run(['nice', '-n', '19', 'ionice', '-c', '3', 'ffmpeg', '-y', '-v', 'error', *ins, '-filter_complex_threads', '2', '-filter_complex', graph,
                    '-map', '[v]', '-r', str(FPS), '-c:v', 'libx264', '-crf', '22', '-preset', 'veryfast', '-threads', '2', '-g', '30', '-movflags', '+faststart', sys.argv[1]], check=True, stdin=subprocess.DEVNULL)
    with open(HERE / 'sound-v4' / 'cut.csv', 'w') as f:
        f.write('shot,length\n'); t = 0
        for shot, n in rows: f.write(f'{shot},{n / FPS:.4f}\n'); print(shot, f'starts {t / FPS:.3f}', f'lasts {n / FPS:.3f}'); t += n
    print('pictures', t, f'{t / FPS:.3f} s')
main()
