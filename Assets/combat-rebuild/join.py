import sys
from PIL import Image
out,rows=sys.argv[1],int(sys.argv[2])
a=[Image.open(f) for f in sys.argv[3:]]
a=[i.crop((0,0,i.width,min(i.height,168*rows))) for i in a]
im=Image.new('RGB',(1800,sum(i.height+6 for i in a)));y=0
for i in a: im.paste(i,(0,y)); y+=i.height+6
im.save(out)
