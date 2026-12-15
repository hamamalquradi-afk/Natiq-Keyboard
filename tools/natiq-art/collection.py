# SPDX-License-Identifier: GPL-3.0-only
"""Original NATIQ vector compositions, deterministic edition 1. Run from repository root."""
from pathlib import Path
import hashlib,random,colorsys,math,sys
from math import sin,cos,pi
from PIL import Image,ImageDraw,ImageFont,ImageFilter,ImageOps
import numpy as np
from scipy.fft import dctn
from scipy.spatial.distance import pdist,squareform
out=Path('themes/v2')
base=Path('app/src/preview/assets/plates')
sheets=Path(sys.argv[1]);sheets.mkdir(parents=True,exist_ok=True)
groups=[
('Royal','ملكية وفاخرة',60,38),('Arabesque','زخارف عربية وهندسية',60,172),
('Neon','نيون وإضاءات',50,297),('Crystal','زجاج وكريستال',40,198),
('Botanical','ورود وفراشات',50,342),('Horizon','طبيعة ومناظر',40,144),
('Cosmos','فضاء ومجرات',35,245),('Circuit','تقنية وأمن سيبراني',35,185),
('Playroom','شبابية ولطيفة',40,316),('Metal','رخام ومعادن',25,28),
('Midnight','داكنة وعصرية',15,213),('Kinetic','متحركة وتفاعلية',50,278)]
titles='Halo Crown Cove Mirror Orbit Cascade Pavilion Veil Blossom Compass Temple Opal'.split()
arabic='هالة تاج خليج مرآة مدار شلال رواق ستار زهرة بوصلة معبد أوبال'.split()
def digest(b):return hashlib.sha256(b).hexdigest()
def hexcolor(t):return '%02x%02x%02x'%t
def hsv(h,s,v):return tuple(round(i*255) for i in colorsys.hsv_to_rgb(h%360/360,s,v))
def rgb(c):return tuple(bytes.fromhex(c))
def points(x,y,r,n,angle=0,inner=1):
 return [(x+cos(angle+i*pi/n)*r*(inner if i%2 else 1),y+sin(angle+i*pi/n)*r*(inner if i%2 else 1)) for i in range(2*n)]
def circle(x,y,r):return (x-r,y-r,x+r,y+r)
def spread(x,y,rad,n,angle):
 for i in range(n):
  a=angle+2*pi*i/n
  yield x+rad*cos(a),y+rad*sin(a),a
def art(g,j,seed,h):
 R=random.Random(seed);rand=R.uniform;pick=R.choice
 hue=h+rand(-38,38);b=hsv(hue,.7,.12);a=hsv(hue+pick([30,85,140,180]),.62,.86)
 ink=hsv(hue,.47,1);gold=(255,205,109);white=(255,253,239)
 if g==0:ink=gold;a=hsv(pick([320,211,157,21]),.81,.63)
 if g==10:b=(1,2,4);a=hsv(hue,.4,.27)
 if g==9:ink=hsv(hue,.18,1)
 x,y=rand(80,720),rand(40,360)
 Y,X=np.mgrid[0:400,0:800].astype('float32')
 t=rand(0,pi);v=(X-400)*cos(t)+(Y-200)*sin(t)
 glow=np.exp(-((X-x)**2+(Y-y)**2)/rand(18000,99000))
 f=.09+.11*np.cos(v/140)+.6*glow
 if g==9:
  z=v+25*np.sin(X/rand(27,80)+Y/60)+6*np.sin(Y/17+X/22)+2*np.sin(X/5)
  f=.14+.45*np.cos(z/42)**2+.36*np.abs(np.cos(z/14))**26
 if g==5:f=.92-Y/700+.08*np.cos(X/200)
 img=Image.fromarray(np.clip(np.array(b)+(np.array(a)-b)*f[:,:,None],0,255).astype('uint8'))
 d=ImageDraw.Draw(img,'RGBA')
 angle=rand(-1.6,1.6);n=R.randint(5,12);r=rand(60,155)
 def star(x,y,r,n,phi,c):
  d.polygon(points(x,y,r,n,phi,.55),fill=c+(52,),outline=c+(205,),width=2)
  d.polygon(points(x,y,r*.66,n,phi+pi/n,.66),outline=white+(171,))
  d.ellipse(circle(x,y,r*.18),fill=c+(208,))
 if g==0:
  for i in range(3):
   inset=8+i*7;d.rounded_rectangle((inset,inset,800-inset,400-inset),22+i*8,outline=gold+(182,),width=1+i%2)
  for u,w in [(47,47),(753,47),(47,353),(753,353)]:star(u,w,25,8,angle,ink)
  for u,w,phi in spread(x,y,r*.82,n,angle):
   d.line((x,y,u,w),gold+(180,),4);star(u,w,r*.28,5,phi,white)
  for k in range(2):d.ellipse(circle(x,y,r*(1.2+k*.09)),outline=gold+(202,),width=2)
  star(x,y,r*.65,n,angle,ink)
  for k in range(2+j%5):
   pts=[(i,(60+j%4*80)+15*k+(45+8*(j%7))*sin(i/(62+j%6*21)+angle+k*.3)) for i in range(0,801,3)]
   d.line(pts,gold+(133,),2)
   for u,w in pts[::5]:d.ellipse(circle(u,w,3),white+(191,))
  if j%3==1:
   for k in range(7):
    u=65+110*k;w=61+82*sin(k*2+angle)**2
    d.line((u,0,u,w),gold,2);star(u,w,19,4,0,gold)
  if j%3==2:
   for k in range(10):d.arc((x-285-k*7,42-k*2,x+285+k*7,760),185,355,gold+(134,),2)
 elif g==1:
  size=rand(47,92)
  for m in range(-2,12):
   for q in range(-1,7):
    u=m*size*1.8+(q%2)*size+x%size;w=q*size*1.52+y%size
    star(u,w,size,4+(n%4)*2,angle,ink if (q+m)%2 else a)
    for z in [0,pi/4]:d.polygon(points(u,w,.91*size,4,z+angle,.71),outline=gold+(139,),width=2)
  star(x,y,r,12,0,gold)
 elif g in (2,11):
  for k in range(n+4):
   c=hsv(hue+k*rand(9,30),.85,1)
   if j%4==0:pts=points(x,y,22+k*20,3+j%6,angle+k*.045,.74)
   elif j%4==1:pts=[(u,y+sin(u/105+angle+k*.13)*(35+8*k)+k*8-55) for u in range(0,801,4)]
   elif j%4==2:pts=[(x,y),(rand(0,800),pick([0,400])),(rand(0,800),pick([0,400]))]
   else:pts=[(x+cos(t/22+angle+k*.67)*t*2,y+sin(t/22+angle+k*.67)*t) for t in range(200)]
   for width,al in [(11,30),(5,99),(2,220)]:d.line(pts,c+(al,),width)
  if g==11:
   for i in range(28):star(rand(0,800),rand(0,400),rand(4,22),4,angle,white)
 elif g==3:
  for k in range(18):
   u,w=rand(0,800),rand(0,400);size=rand(19,110)
   poly=points(u,w,size,R.randint(3,5),rand(-1,1),.85)
   for i in range(len(poly)):d.polygon([poly[i-1],poly[i],(u,w)],pick([a,ink,white])+(R.randint(25,115),),outline=white+(93,))
   d.line(poly[:3],white+(172,),2)
 elif g==4:
  for k in range(13):
   u,w=rand(0,800),rand(0,400);size=rand(18,67)
   c=hsv(hue+rand(-44,44),.47,1)
   d.line((u,w,u-37,420),ink+(84,),3)
   if (k+j)%4==0:
    for side in [-1,1]:
     for f in [-1,1]:
      d.ellipse(circle(u+side*size*.48,w+f*size*.38,size*(.54 if f<0 else .37)),c+(183,),outline=white,width=2)
      star(u+side*size*.48,w+f*size*.38,size*.23,5,angle,gold)
    d.line((u,w-size*.62,u,w+size*.55),white,4)
   else:
    for i,o,phi in spread(u,w,size*.49,n,angle):
     d.ellipse(circle(i,o,size*.36),c+(157,),outline=white+(141,))
    star(u,w,size*.32,9,angle,gold)
 elif g==5:
  hue+=j%4*37
  if j%4==2:d.rectangle((0,0,800,400),(255,126,77,122))
  d.ellipse(circle(x,y*.65,r*.46),fill=(255,232,171,225))
  for m in range(5):
   ridge=[(u,rand(-52,52)+135+58*m+47*sin(u/100+angle*m)) for u in range(-60,890,45)]
   c=hsv(hue+m*13,.65,.69-.123*m)
   d.polygon(ridge+[(898,450),(-70,450)],c)
   if m in (2,3):
    for u,w in ridge:
     for off in range(3):d.polygon([(u+off*8-14,w+25),(u+off*8,w-rand(10,56)),(u+off*8+14,w+25)],c)
  if j%3==1:
   d.rectangle((0,300,800,400),hsv(hue,.6,.29))
   for i in range(80):
    u=rand(0,800);w=rand(300,400);d.line((u,w,u+rand(8,80),w),white+(51,),1)
  if j%3==2:
   for k in range(15): d.polygon([(k*55,400),(k*55+28,rand(190,360)),(k*55+54,400)],b)
 elif g==6:
  for i in range(350):d.ellipse(circle(rand(0,800),rand(0,400),rand(.3,2)),white+(R.randint(66,220),))
  for i in range(4):
   u,w,size=(x,y,r) if not i else (rand(0,800),rand(0,400),rand(14,57))
   for k in range(80,0,-1):d.ellipse(circle(u-size*(80-k)/260,w-size*(80-k)/300,size*k/80),hsv(hue+i*48+k,.66,1-k/97))
   d.ellipse((u-size*1.65,w-size*.33,u+size*1.65,w+size*.33),outline=white+(167,),width=3)
 elif g==7:
  for i in range(45):
   u,w=R.randrange(0,800,20),R.randrange(0,400,20)
   z=pick([1,-1]);v=u+rand(30,130)*z
   d.line([(u,w),(v,w),(v+z*30,w-30)],ink+(127,),2)
   d.ellipse(circle(u,w,4),fill=b,outline=ink)
  d.rounded_rectangle((x-r,y-r,x+r,y+r),16,b,outline=ink,width=4)
  star(x,y,r*.75,n,angle,ink)
 elif g==8:
  for i in range(23):
   u,w=rand(0,800),rand(0,400);size=rand(20,66)
   c=hsv(hue+i*42,.37,1)
   if i%3==0:star(u,w,size,5,angle,c);continue
   for side in [-1,1]:d.ellipse(circle(u+side*size*.59,w-size*.65,size*.32),c,outline=white,width=2)
   d.ellipse(circle(u,w,size),c,outline=white,width=3)
   for side in [-1,1]:
    d.ellipse(circle(u+side*size*.33,w,size*.074),b)
    d.ellipse(circle(u+side*size*.55,w+size*.21,size*.11),(255,135,151,162))
   d.arc(circle(u,w,size*.29),34,146,b,2)
 elif g==9:
  for k in range(4):d.arc(circle(x,y,r+k*16),j*11,j*11+230,white+(141,),3)
 elif g==10:
  for k in range(n):
   u,w=x+k*15,y-k*6
   if j%3==0:d.rounded_rectangle((u-r,w-r,u+r,w+r),k*5,outline=ink+(111,),width=2)
   elif j%3==1:d.arc(circle(x,y,10+20*k),30*k,30*k+236,ink+(145,),3)
   else:d.polygon(points(400,200,r+20*k,3+j%5,angle+k*.11,.67),outline=ink+(150,),width=2)
  d.line((0,y,800,y),white+(145,),1)
 return img
def preview(im,fields):
 bg=im.resize((400,200)); d=ImageDraw.Draw(bg,'RGBA')
 rad,stroke,font,opacity,shadow=map(int,fields[16:21])
 tf=ImageFont.truetype('/usr/share/fonts/truetype/dejavu/DejaVuSans'+('-Bold' if font==1 else '')+'.ttf',16)
 for i,row in enumerate(['ضصثقفغعهخح','QWERTYUIOP','ASDFGHJKL↵']):
  for k,ch in enumerate(row):
   x,y=6+k*39,37+i*53;c=rgb(fields[10 if ch=='↵' else 9])
   d.rounded_rectangle((x,y,x+35,y+46),rad,fill=c+(int(opacity*2.55),),outline=rgb(fields[21])+(193,),width=stroke)
   d.text((x+18,y+21),ch,font=tf,anchor='mm',fill='white')
 d.text((13,12),'✦    NATIQ      │      Aa      │      ض',font=tf,fill='white',stroke_width=1,stroke_fill='black')
 return bg
rows=[];features=[];low=[];descs=set()
for g,(en,ar,count,h) in enumerate(groups):
 sheet=Image.new('RGB',(1200,((count+4)//5)*145),'#10131e')
 lines=[]
 for j in range(count):
  seed=110000+g*100+j;R=random.Random(seed);id=f'd11-{g:02}-{j:03}'
  path=out/(id+'.webp')
  art(g,j,seed,h).save(path,quality=85,method=4)
  im=Image.open(path).convert('RGB')
  thumb=base/(id+'.webp');im.resize((192,96),Image.Resampling.LANCZOS).save(thumb,quality=85)
  hue=h+R.randrange(-45,46)
  colors=[hsv(hue,.64,.13),hsv(hue,.52,.195),hsv(hue+33,.6,.33),hsv(hue+24,.68,.44)]
  attrs=[R.choice([0,4,7,11,18,28]),R.choice([0,1,1,2]),R.randrange(4),R.randint(77,91),R.randrange(5)]
  fields=list(map(str,[id,en,ar,titles[j%12]+' '+str(j//12+1),arabic[j%12]+' '+str(j//12+1),1+j%7 if g==11 else 0,path.stat().st_size,digest(path.read_bytes()),*map(hexcolor,colors),'2026-12-15','GPL-3.0-only',thumb.stat().st_size,digest(thumb.read_bytes()),*attrs,hexcolor(hsv(hue,.24,.98)),R.randint(20,77),R.randint(5,16),seed,1,4206]))
  assert tuple(fields[8:12]+fields[16:24]) not in descs
  descs.add(tuple(fields[8:12]+fields[16:24]))
  lines.append('|'.join(fields))
  pic=preview(im,fields);sheet.paste(pic.resize((234,117)),(j%5*240,j//5*145))
  ImageDraw.Draw(sheet).text((j%5*240+10,j//5*145+119),id+'   '+fields[3],fill='white')
  mat=np.array(im.convert('L').resize((32,32)),float)
  d=dctn(mat,norm='ortho')[:8,:8].flatten()[1:];features.append(d>np.median(d))
  low.append(np.array(im.resize((24,12)),float).flatten())
 sheet.save(sheets/(en+'.jpg'),quality=90)
 page=base/(en+'.tsv');page.write_text('\n'.join(lines)+'\n')
 rows.append(f'{en}|{count}|{digest(page.read_bytes())}')
 print(en,count,flush=True)
(base/'index').write_text('2|1|4206\n'+'\n'.join(rows)+'\n')
D=squareform(pdist(features,'hamming'))*63;L=squareform(pdist(low,'cityblock'))/len(low[0])
pairs=[(round(D[i,j]),float(round(L[i,j],1)),i,j) for i in range(500) for j in range(i) if D[i,j]<=9 or L[i,j]<10]
print('near candidates',sorted(pairs)[:20],len(pairs))
(sheets/'pairs.txt').write_text(str(sorted(pairs)))
