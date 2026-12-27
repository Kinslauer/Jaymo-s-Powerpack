"""Prints where the samples went: python3 -I report.py <file> [min%]"""
import sys, collections, re
f=sys.argv[1]; floor=float(sys.argv[2]) if len(sys.argv)>2 else 1.0
mode=sys.argv[3] if len(sys.argv)>3 else "tree"
def short(x):
    p=x.split("."); return ".".join(p[-2:])
rows=[]; total=0
for line in open(f):
    k,_,v=line.rstrip("\n").rpartition(" ")
    if not k: continue
    rows.append((k.split(";"),int(v))); total+=int(v)
if not total: print("  (no samples)"); sys.exit()
class N:
    __slots__=("n","c","s")
    def __init__(s): s.n=0; s.c={}; s.s=0
if mode=="waits":
    # who made the server thread wait for a chunk: the frames under getChunk
    w=collections.Counter(); n=0
    skip=("ServerChunkCache","LevelReader.","Level.getChunk","mixinextras$","wrapOperation$","wrapMethod$")
    for st,v in rows:
        g=[i for i,x in enumerate(st) if "ServerChunkCache.getChunk" in x and "Now" not in x]
        if g and any("managedBlock" in x for x in st[g[0]:]):
            n+=v; up=[short(x) for x in st[:g[0]] if not any(k in x for k in skip)]
            w[" < ".join(up[-13:][::-1])]+=v
    print("  server thread waiting on a chunk: %.1f%% of %d samples"%(n*100/total,total))
    for k,v in w.most_common(14): print("  %5.1f%% %s"%(v*100/total,k[:760]))
elif mode in ("tree","sub"):
    root=N()
    for st,v in rows:
        if mode=="sub":
            g=[i for i,x in enumerate(st) if sys.argv[4] in x]
            if not g: continue
            st=st[g[0]:]
        c=root; c.n+=v
        for x in st:
            x=short(x)
            if x.startswith(("wrapOperation$","lambda$")) and False: continue
            c=c.c.setdefault(x,N()); c.n+=v
        c.s+=v
    def show(n,name,d):
        # runs of single children are folded
        chain=[name]
        while True:
            big=[(k,m) for k,m in n.c.items() if m.n*100/total>=floor]
            if len(big)==1 and big[0][1].n>=n.n*0.93: n=big[0][1]; chain.append(big[0][0])
            else: break
        if len(chain)>5: chain=chain[:2]+["..%d.."%(len(chain)-4)]+chain[-2:]
        print("  "*d+"%5.1f%% %s"%(n.n*100/total," > ".join(chain)))
        for k,m in sorted(big,key=lambda x:-x[1].n): show(m,k,d+1)
    show(root,"all (%d)"%total,0)
else:
    inc=collections.Counter()
    for st,v in rows:
        for x in set(st): inc[x]+=v
    ours=[(k,v) for k,v in inc.most_common() if not k.startswith(("net.minecraft.","java.","jdk.","sun.","com.mojang","it.unimi"))]
    print("  mod frames, inclusive:"); 
    for k,v in ours[:int(sys.argv[4]) if len(sys.argv)>4 else 45]: print("  %5.1f%% %s"%(v*100/total,k))
    h=collections.Counter()
    for st,v in rows:
        for x in {re.search(r"(\w+)\$(\w+)$",y).group(0) for y in st if re.search(r"\.(?:handler|wrap\w+|redirect|modify\w*|md\w+)\$\w+\$(\w+)$",y)}: h[x]+=v
