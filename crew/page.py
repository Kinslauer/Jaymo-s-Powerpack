"""Puts films, verdicts and what was mended on one page: page.py <out folder> <folder of films>...
Each films folder holds report.json (scene.py) and, once judged, verdicts.json: {scene: {verdict, why, clips: [..]}}.
Text round the films comes from crew/page.html and the out folder's words.json."""
import json
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))


def small(job):
    """A film small enough to watch on a phone, and its middle picture."""
    src, out = job
    if src.endswith(".jpg"):
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", src, "-vf", "scale=960:-2", "-q:v", "5", out + ".jpg"], check=True)
        return
    if not os.path.exists(out + ".mp4"):
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-i", src, "-vf", "scale=854:-2,fps=20", "-c:v", "libx264", "-crf", "29",
                        "-preset", "slow", "-pix_fmt", "yuv420p", "-movflags", "+faststart", "-an", out + ".mp4"], check=True)
    length = float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", src], capture_output=True, text=True).stdout or 1)
    subprocess.run(["ffmpeg", "-y", "-loglevel", "error", "-ss", str(length * .55), "-i", src, "-frames:v", "1", "-vf", "scale=640:-2", "-q:v", "6", out + ".jpg"], check=True)


def build(out, folders):
    os.makedirs(out + "/films", exist_ok=True)
    scenes, jobs = [], []
    for folder in folders:
        verdicts = json.load(open(folder + "/verdicts.json")) if os.path.exists(folder + "/verdicts.json") else {}
        for r in json.load(open(folder + "/report.json")):
            v = verdicts.get(r["name"])
            if not v:
                continue
            clips = []
            for i, c in enumerate(r["clips"]):
                src = os.path.join(folder, os.path.basename(c["file"]))
                if not os.path.exists(src):
                    continue
                name = os.path.splitext(os.path.basename(src))[0]
                jobs.append((src, f"{out}/films/{name}"))
                clips.append(dict(f=name, still=src.endswith(".jpg"), sees=c["label"]))
            scenes.append(dict(name=r["name"], area=r["file"][:-3], prs=r["prs"], needs=r["needs"], verdict=v["verdict"], why=v["why"], clips=clips,
                               checks=[[k["what"], k["ok"]] for k in r["checks"]]))
    with ThreadPoolExecutor(2) as pool:
        list(pool.map(small, jobs))
    words = json.load(open(out + "/words.json"))
    page = open(HERE + "/page.html").read()
    data = json.dumps(dict(words, scenes=scenes), ensure_ascii=False).replace("<", "\\u003c")
    open(out + "/index.html", "w").write(page.replace("/*DATA*/null", data))
    print(len(scenes), "scenes,", len(jobs), "films")


if __name__ == "__main__":
    build(sys.argv[1], sys.argv[2:])
