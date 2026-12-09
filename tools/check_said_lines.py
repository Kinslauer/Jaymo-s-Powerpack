#!/usr/bin/env python3
"""Lists Kingdoms lang keys that sit near a talk-box choice (Menus.Choice.of, new Option, options.add, TalkNet.Ask...) and
have no spoken line under KEY.i_say (SaidLines). Andy 2026-12-09: the player always says something different from the
button. A rough scan: it also lists the asker's own lines, which need nothing. Report only, never fails.

    python3 tools/check_said_lines.py
"""
import re,json,glob,os,sys
ROOT=os.path.join(os.path.dirname(os.path.abspath(__file__)),"..","kingdoms")
os.chdir(ROOT)
lang={}
for f in glob.glob('src/main/resources/assets/jaymoskingdoms/lang/parts/*.json'): lang.update(json.load(open(f)))
said={k[:-6] for k in lang if k.endswith('.i_say')}
MARK=re.compile(r'Choice\.of\(|new Option\(|option\(options|options\.add\(|new TalkNet\.Ask\(|Menus\.ask\(|ZFighterFolk\.ask\(')
SPEECH=re.compile(r'Speech\.|sendSystemMessage|sendOverlayMessage|Callouts\.|\btell\(|\bsay\(|\breply\(|displayClientMessage|LOGGER|\.lore|setHoverName|CustomData|Tooltip')
KEY=re.compile(r'"((?:[a-z_]+)\.jaymoskingdoms\.[a-z0-9_.]+)"')
found={}
for f in glob.glob('src/main/java/**/*.java',recursive=True)+glob.glob('src/client/java/**/*.java',recursive=True):
    src=open(f).read()
    src=re.sub(r'/\*.*?\*/','',src,flags=re.S); src=re.sub(r'//[^\n]*','',src)
    # split members at depth 1
    depth=0; start=0; members=[]
    for i,c in enumerate(src):
        if c=='{':
            depth+=1
            if depth==2: start=i
        elif c=='}':
            if depth==2: members.append(src[start:i])
            depth-=1
    for m in members:
        if not MARK.search(m): continue
        for st in re.split(r';',m):
            if SPEECH.search(st) and 'Choice.of(' not in st: continue
            if re.search(r'\bask\(|new TalkNet\.Ask\(',st) and 'Choice.of(' not in st and 'Option(' not in st:
                continue
            for k in KEY.findall(st):
                ks=[k] if k in lang else [x for x in lang if k.endswith('.') and x.startswith(k) and not x.endswith('.said')]
                for x in ks: found.setdefault(x,os.path.basename(f))
miss={k:(lang[k],loc) for k,loc in found.items() if k not in said}
for k,(v,loc) in sorted(miss.items(),key=lambda x:(x[1][1],x[0])):
    print(f"{loc}: {k} = {v[:90]}")
print(f"{len(miss)} of {len(found)} keys near talk-box choices have no .i_say line (many are the asker's own words: check by eye)")
