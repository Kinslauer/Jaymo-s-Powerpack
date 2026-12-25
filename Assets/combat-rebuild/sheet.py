import sys,glob,re
from PIL import Image,ImageDraw
tag,out=sys.argv[1],sys.argv[2]; size=int(sys.argv[3]) if len(sys.argv)>3 else 240; H=size*9//16
fs=[]
for f in glob.glob('*%s-*.png'%tag):
    m=re.search(r'-(rest|\d\d)\.png$',f)
    if m: fs.append((-1 if m[1]=='rest' else int(m[1]),f))
fs.sort(); cols=6
im=Image.new('RGB',(cols*size,((len(fs)+cols-1)//cols)*H))
d=ImageDraw.Draw(im)
for i,(t,f) in enumerate(fs):
    x,y=i%cols*size,i//cols*H
    im.paste(Image.open(f).convert('RGB').resize((size,H)),(x,y)); d.text((x+4,y+4),str(t),fill=(255,0,0))
im.save(out)
