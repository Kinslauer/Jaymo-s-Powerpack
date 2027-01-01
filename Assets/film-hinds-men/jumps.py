import re,sys
r=[]
for l in open(sys.argv[1]):
    m=re.search(r"pts_time:([\d.]+)",l)
    if m: d={}; r.append((float(m[1]),d)); continue
    m=re.match(r"lavfi.signalstats.(YAVG|YDIF)=([\d.]+)",l)
    if m: d[m[1]]=float(m[2])
for i in range(1,len(r)):
    v=r[i][1]["YDIF"]; n=sorted(r[j][1]["YDIF"] for j in range(max(0,i-10),min(len(r),i+11)) if j!=i); med=n[len(n)//2]
    if v>6 and v>2.5*med: print("%.3f dif %.1f med %.1f y %.1f"%(r[i][0],v,med,r[i][1]["YAVG"]))
