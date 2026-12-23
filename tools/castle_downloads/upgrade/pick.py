"""Split only the chunks touching a box: one raw .nbt per chunk."""
import sys,os,glob,zlib,gzip
src,out=sys.argv[1:3];x0,z0,x1,z1=map(int,sys.argv[3:7]);os.makedirs(out,exist_ok=True);n=0
for p in glob.glob(os.path.join(src,'r.*.mca')):
    f=open(p,'rb').read();_,rx,rz,_=os.path.basename(p).split('.');rx,rz=int(rx),int(rz)
    if len(f)<8192: continue
    for i in range(1024):
        off=int.from_bytes(f[i*4:i*4+3],'big')
        if not off: continue
        cx=(rx*32+i%32)*16;cz=(rz*32+i//32)*16
        if cx+16<=x0 or cx>=x1 or cz+16<=z0 or cz>=z1: continue
        o=off*4096;ln=int.from_bytes(f[o:o+4],'big');c=f[o+4];d=f[o+5:o+4+ln]
        d=zlib.decompress(d) if c==2 else gzip.decompress(d) if c==1 else d
        open(os.path.join(out,f'{os.path.basename(p)}.{i}.nbt'),'wb').write(d);n+=1
print(out,n)
