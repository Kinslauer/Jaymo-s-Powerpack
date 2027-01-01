#!/usr/bin/env python3
"""The crew's hands: crew.py state | screen | keys <find> | key <name> [ms] | click <x> <y> [button] | press "<button text>" | type <text>
| look <yaw> <pitch> | cmd <command as player> | op <command as server> | shot <name> | film <name> <seconds> | wait <seconds>"""
import json,sys,time,urllib.request,urllib.parse,os,subprocess
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from rcon import rcon
HERE=os.environ.get("CREW_HOME",os.path.expanduser("~/night")); PORT=int(os.environ.get("CREW_PORT","8791"))
def call(path,t=60,**q):
    u=f"http://127.0.0.1:{PORT}/{path}?"+urllib.parse.urlencode(q)
    try: return json.load(urllib.request.urlopen(u,timeout=t))
    except urllib.error.HTTPError as e: return json.load(e)
    except OSError as e: return {"error":"the game is not answering: "+str(e)}
op=lambda c: rcon(c)
state=lambda **q: call("state",**q)
def press(text,button="left"):
    for p in call("screen").get("parts",[]):
        if text.lower() in (p.get("text") or "").lower(): return call("mouse",button=button,x=p["at"][0],y=p["at"][1])
    return {"error":f"no button '{text}'"}
def shot(name):
    png=f"{HERE}/shots/{name}.png"; r=call("shot",file=png)
    if "error" in r: return r
    jpg=png[:-3]+"jpg"; subprocess.run(["ffmpeg","-y","-loglevel","error","-i",png,"-q:v","4",jpg]); os.remove(png); return {"file":jpg}
def film_start(name,every=100): 
    d=f"{HERE}/films/{name}"; subprocess.run(["rm","-rf",d]); return call("film",dir=d,every=every)
def film_end(name,slow=1):
    """The frames made into a film. Without a single frame (the game hung or is gone) there is no "file" in the answer."""
    call("cut"); time.sleep(1.5); d=f"{HERE}/films/{name}"
    lines=[l.split() for l in open(d+"/stamps.txt")] if os.path.exists(d+"/stamps.txt") else []
    st=sorted((int(l[0]),int(l[1])) for l in lines if len(l)==2); st=[s for s in st if os.path.exists(f"{d}/{s[0]:05d}.png")]
    if not st: subprocess.run(["rm","-rf",d]); return {"error":"not one frame was taken","frames":0,"seconds":0}
    with open(d+"/list.txt","w") as f:
        for i,(n,t) in enumerate(st):
            dur=(st[i+1][1]-t if i+1<len(st) else 200)/1000/slow; f.write(f"file '{n:05d}.png'\nduration {max(dur,.01):.3f}\n")
    out=d+".mp4"; subprocess.run(["ffmpeg","-y","-loglevel","error","-f","concat","-i",d+"/list.txt","-vf","fps=20,format=yuv420p","-crf","24",out],check=True); subprocess.run(["rm","-rf",d]); return {"file":out,"frames":len(st),"seconds":round(st[-1][1]/1000/slow,2)}
def sheet(name,n=12,cols=4):
    src=f"{HERE}/films/{name}.mp4"; dur=float(subprocess.run(["ffprobe","-v","error","-show_entries","format=duration","-of","csv=p=0",src],capture_output=True,text=True).stdout)
    out=f"{HERE}/shots/{name}-sheet.jpg"; subprocess.run(["ffmpeg","-y","-loglevel","error","-i",src,"-vf",f"fps={n/dur},scale=480:-1,tile={cols}x{-(-n//cols)}","-frames:v","1","-q:v","4",out]); return {"file":out}
def serving():
    try: rcon("list"); return True
    except OSError: return False
def join(limit=240):
    """Waits for the title screen, joins the crew's server and waits until the player stands in the world."""
    end=time.time()+limit; asked=0
    while time.time()<end:
        s=state()
        if s.get("pos") and not s.get("loading"): return s
        here=s.get("screen") or ""
        if "error" not in s and not s.get("loading") and time.time()-asked>(5 if "Disconnected" in here else 45) and "ConnectScreen" not in here and serving(): call("join"); asked=time.time()
        time.sleep(2)
    return {"error":"never got in","last":s}
def main(a):
    c,r=a[0],a[1:]
    if c=="state": return state(**dict(x.split("=") for x in r))
    if c=="screen": return call("screen")
    if c=="keys": return call("keys",q=" ".join(r))
    if c=="key": return call("key",key=r[0] if "." in r[0] else "key.keyboard."+r[0],ms=r[1] if len(r)>1 else 80)
    if c=="click": return call("mouse",x=r[0],y=r[1],button=r[2] if len(r)>2 else "left")
    if c=="press": return press(" ".join(r))
    if c=="type": return call("type",text=" ".join(r))
    if c=="look": return call("look",yaw=r[0],pitch=r[1],ms=r[2] if len(r)>2 else 0)
    if c=="cmd": return call("cmd",c=" ".join(r))
    if c=="op": return op(" ".join(r))
    if c=="shot": return shot(r[0])
    if c=="film": film_start(r[0]); time.sleep(float(r[1])); return film_end(r[0])
    if c=="sheet": return sheet(r[0])
    if c=="raw": return call(r[0],**dict(x.split("=",1) for x in r[1:]))
    if c=="join": return join(float(r[0]) if r else 240)
    if c=="wait": time.sleep(float(r[0])); return "ok"
if __name__=="__main__":
    for part in " ".join(sys.argv[1:]).split(" ;; "):
        x=main(part.split()); print(x if isinstance(x,str) else json.dumps(x,ensure_ascii=False,indent=1))
