"""Puts films, verdicts and what was mended on one page: page.py <out folder> <folder of films>...
Each films folder holds report.json (scene.py) and, once judged, verdicts.json: {scene: {verdict, why, clips: [..]}}.
Text round the films comes from crew/page.html and the out folder's words.json."""
import json
import os
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor

HERE = os.path.dirname(os.path.abspath(__file__))


def reel(job):
    """A scene's clips in one film small enough for a phone. Gives back where each begins and ends."""
    sources, out = job
    marks, at, parts, chain = [], 0.0, [], ""
    for i, src in enumerate(sources):
        still = src.endswith(".jpg")
        length = 3.0 if still else float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", src], capture_output=True, text=True).stdout)
        parts += (["-loop", "1", "-t", "3"] if still else []) + ["-i", src]
        chain += f"[{i}:v]scale=854:480:force_original_aspect_ratio=decrease,pad=854:480:-1:-1,setsar=1,fps=20,format=yuv420p[v{i}];"
        marks.append([round(at, 2), round(at + length, 2)]); at += length
    chain += "".join(f"[v{i}]" for i in range(len(sources))) + f"concat=n={len(sources)}:v=1[v]"
    if not os.path.exists(out):
        subprocess.run(["ffmpeg", "-y", "-loglevel", "error", *parts, "-filter_complex", chain, "-map", "[v]", "-c:v", "libx264", "-crf", "29", "-preset", "slow",
                        "-g", "20", "-movflags", "+faststart", "-an", out], check=True)
    return marks


def build(out, folders):
    os.makedirs(out + "/films", exist_ok=True)
    scenes, jobs = [], []
    for folder in folders:
        verdicts = json.load(open(folder + "/verdicts.json")) if os.path.exists(folder + "/verdicts.json") else {}
        for r in json.load(open(folder + "/report.json")):
            v = verdicts.get(r["name"])
            if not v:
                continue
            clips = [(os.path.join(folder, os.path.basename(c["file"])), c["label"]) for c in r["clips"]]
            clips = [c for c in clips if os.path.exists(c[0])]
            scenes.append(dict(name=r["name"], area=r["file"][:-3], needs=r["needs"], verdict=v["verdict"], why=v["why"], best=v.get("best", 0), clips=[dict(sees=c[1]) for c in clips]))
            if clips:
                jobs.append(([c[0] for c in clips], f"{out}/films/{r['name']}.mp4", scenes[-1]))
    with ThreadPoolExecutor(2) as pool:
        for job, marks in zip(jobs, pool.map(lambda j: reel(j[:2]), jobs)):
            for clip, mark in zip(job[2]["clips"], marks):
                clip["at"] = mark
    words = json.load(open(out + "/words.json"))
    page = open(HERE + "/page.html").read()
    data = json.dumps(dict(words, scenes=scenes), ensure_ascii=False).replace("<", "\\u003c")
    open(out + "/index.html", "w").write(page.replace("/*DATA*/null", data))
    print(len(scenes), "scenes,", len(jobs), "films")


if __name__ == "__main__":
    build(sys.argv[1], sys.argv[2:])
