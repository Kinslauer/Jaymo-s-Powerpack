# Run from kingdoms/src/main/resources/assets/jaymoskingdoms/sounds/voice: python3 ../../../../../../../tools/gen_murmur.py villager murmur
# Cuts soft murmur syllables from each villager voice's own clips (our TTS lines): 4 per voice.
import subprocess, wave, numpy as np, os, sys, glob
src = sys.argv[1]; out = sys.argv[2]; tmp = '/tmp/murmur/work'
os.makedirs(tmp, exist_ok=True); os.makedirs(out, exist_ok=True)
voices = ["charon","iapetus","wavenet_d","neural2_d","neural2_j","studio_q","algenib","algenib_old","sadaltager_old","enceladus_old","charon_old","wavenet_d_old","kore","leda","despina","sulafat","gacrux","vindemiatrix"]
SR = 24000; LEN = int(0.11 * SR); FADE = int(0.025 * SR)
def load(p):
    w = os.path.join(tmp, 'in.wav')
    subprocess.run(['ffmpeg','-v','error','-y','-i',p,'-ac','1','-ar',str(SR),w], check=True)
    with wave.open(w) as f: return np.frombuffer(f.readframes(f.getnframes()), dtype=np.int16).astype(np.float32) / 32768
for v in voices:
    clips = sorted(glob.glob(f'{src}/{v}_greet_*.ogg') + glob.glob(f'{src}/{v}_yes_*.ogg') + glob.glob(f'{src}/{v}_no_*.ogg'))
    if not clips: print('no clips', v); continue
    picks = []
    for c in clips:
        a = load(c)
        # loud windows (voiced parts), spaced apart
        hop = LEN // 2
        e = np.array([np.sqrt(np.mean(a[i:i+LEN]**2)) for i in range(0, max(1, len(a)-LEN), hop)])
        if len(e) == 0: continue
        for i in np.argsort(-e)[:2]:
            s = i * hop
            picks.append((e[i], a[s:s+LEN].copy()))
        if len(picks) >= 8: break
    picks.sort(key=lambda p: -p[0])
    chosen = [p[1] for p in picks[::2][:4]] if len(picks) >= 8 else [p[1] for p in picks[:4]]
    for n, seg in enumerate(chosen, 1):
        env = np.ones(len(seg)); env[:FADE] = np.linspace(0, 1, FADE); env[-FADE:] = np.linspace(1, 0, FADE)
        seg = seg * env
        seg = seg / (np.max(np.abs(seg)) + 1e-6) * 0.5
        w = os.path.join(tmp, 'seg.wav')
        with wave.open(w, 'wb') as f:
            f.setnchannels(1); f.setsampwidth(2); f.setframerate(SR); f.writeframes((seg * 32767).astype(np.int16).tobytes())
        # muffled, as words heard through a murmur, not read out
        subprocess.run(['ffmpeg','-v','error','-y','-i',w,'-af','lowpass=f=1800,volume=0.9','-c:a','libvorbis','-q:a','2',
                        os.path.join(out, f'{v}_{n}.ogg')], check=True)
    print(v, len(chosen))
