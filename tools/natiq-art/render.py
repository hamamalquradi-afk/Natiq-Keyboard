# SPDX-License-Identifier: GPL-3.0-only
"""Original NATIQ vector studies. Run from repository root with Pillow and numpy."""
from pathlib import Path
from math import sin, cos, pi, tau
import colorsys, random, hashlib, re, io
import numpy as np
from PIL import Image, ImageDraw

out = Path('themes/v1')
out.mkdir(parents=True, exist_ok=True)
spec = next(Path('docs/natiq/v1.0').glob('*MASTER_SPECIFICATION*')).read_text()
arabic = re.findall(r'^\d+\. (.+)$', spec.split('## تصنيفات الثيمات')[1], re.M)[:30]
names = 'Light Fashion Emoji Cute Neon Minimal Romance Mystery Sports Skulls Anime Stardom Beauty Wildlife Islamic Cinema Landscapes Cars Games Galaxies Technology Gold Flowers Oceans Music Food Cartoons Festivals Crystal Sci-Fi'.split()
titles = 'Horizon Mosaic Orbit Ribbons Cascade Echo Garden Summit Prism Bloom Eclipse Tides Solstice Nova Pulse Drift Comet'.split()
ar = 'أفق فسيفساء مدار شرائط شلال صدى حديقة قمة منشور تفتح كسوف أمواج انقلاب توهج نبض انجراف مذنب'.split()
# Each category has a dedicated original outline, in 10x10 design coordinates.
icons = [
'50 61 65 95 56 59 45 05 44','30 42 62 70 92 73 65 89 29 45 33 12',
'31 71 93 97 79 39 17 13','20 43 63 80 98 59 18','60 15 45 39 94 54',
'11 91 99 19','15 12 31 53 71 92 95 59','50 62 44 46 68 98 59 27 14 31',
'32 72 94 97 79 39 17 14','31 71 93 96 77 79 39 37 16 13',
'09 12 34 40 54 71 74 92 88 56 38','50 64 94 76 89 57 29 36 04 44',
'30 62 64 74 79 29 24 34','14 32 43 63 72 94 86 89 55 29 26',
'30 50 70 70 72 92 94 76 78 58 38 36 16 14 32','12 92 98 18',
'18 43 55 70 99 09','03 23 41 71 83 94 97 07',
'04 21 71 94 89 66 36 19','13 42 61 92 95 68 39 17',
'22 72 77 27','09 12 35 50 65 92 99','51 63 91 85 98 65 59 45 18 25 11 43',
'08 15 33 61 92 64 55 67 99 69 38','28 21 81 86 77 66 75 64 62 32 39 19 08',
'15 34 61 92 86 69 29','11 39 57 79 91 63 33','30 42 62 73 78 59 38 33 42',
'13 31 71 93 59','59 21 43 50 63 91']
assert len(names)==len(icons)==len(arabic)==30
def rgb(h,s,v):
    return tuple(round(c*255) for c in colorsys.hsv_to_rgb(h%1,s,v))
def paint(c,j):
    r=random.Random(300*c+j)
    h=(c*.618+j*.109)%1
    a,b=rgb(h,.68,.16),rgb(h+.09,.74,.46)
    ink=rgb(h+.47,.45,.99)
    y,x=np.mgrid[0:400,0:800]/400.
    u,v=x-r.uniform(.35,1.65),y-r.uniform(.2,.8)
    radius=np.hypot(u,v)
    angle=np.arctan2(v,u)
    wave=sin(j+1)*.3*np.sin(x*5+c)+v
    z=[wave, np.floor(x*9)+np.floor(y*9),radius*3, wave*4, u*4+np.sin(y*6),
       np.abs(u*v)*5, np.sin(x*11)*np.cos(y*9),np.abs(u)+v, u-v, np.sin(angle*6)*radius*3,
       radius+angle*.4, np.sin(wave*9),angle*4, radius*5+angle*2, np.abs(u)*5, x+y, u*3+y*y][j]
    f=(.45+.27*np.cos(z*3.1+c)+.24*np.cos(radius*6))[:,:,None]
    image=Image.fromarray((np.array(a)*(1-f)+np.array(b)*f).astype('uint8'))
    d=ImageDraw.Draw(image,'RGBA')
    for i in range(8+c%9):
        xx,yy=r.randrange(800),r.randrange(400)
        R=r.randrange(24,170)
        if j%4==0:
            d.line([(t, yy+R*sin(t/140+c+i*.14)) for t in range(0,810,5)],ink+(48,),2)
        elif j%4==1:
            d.regular_polygon((xx,yy,R),3+c%6,rotation=i*13,outline=ink+(52,),width=2)
        elif j%4==2:
            d.arc((xx-R,yy-R,xx+R,yy+R),i*32,i*32+208,ink+(65,),3)
        else:
            d.polygon([(xx-R,yy+80),(xx,yy-R),(xx+R,yy+80)],ink+(18,))
    for i in range(1+j%5):
        X,Y,S=(r.randint(90,710),r.randint(80,320),r.randint(7,16)) if i else (200+(c*53+j*91)%400,190,24)
        def p(t):return (X+(int(t[0])-5)*S,Y+(int(t[1])-5)*S)
        pts=list(map(p,icons[c].split()))
        d.polygon(pts,ink+(36,))
        d.line(pts+[pts[0]],ink+(166,),max(2,S//5),joint='curve')
        if c in (2,3,9,10,26):
            for t in ('34','74'):d.ellipse((p(t),p(str(int(t)+11))),ink+(200,))
            d.arc((p('36'),p('78')),0,180,ink+(208,),3)
        if c==15:d.polygon([p('43'),p('75'),p('47')],ink+(170,))
        if c==17:
            for t in ('16','66'):d.ellipse((p(t),p(str(int(t)+22))),ink+(180,))
        if c in (8,14,20):d.regular_polygon((X,Y,2*S),5 if c==8 else 4,outline=ink+(190,),width=3)
    data=io.BytesIO()
    image.save(data,format='WEBP',quality=84)
    return data.getvalue(), [bytes(t).hex() for t in (a,rgb(h,.48,.29),rgb(h+.09,.5,.38),ink)]
rows=[]
for c in range(30):
    for j in range(17 if c<8 else 16):
        data,colors=paint(c,j)
        key=f'{c:02}-{j:02}'
        (out/(key+'.webp')).write_bytes(data)
        rows.append('|'.join([key,names[c],arabic[c],titles[j],ar[j],str(max(0,j-(11 if c<8 else 10))),str(len(data)),hashlib.sha256(data).hexdigest(),*colors]))
assert len(set(x.split('|')[7] for x in rows))==488
assert sum(int(x.split('|')[5])>0 for x in rows)==150
Path('app/src/preview/assets/natiq-gallery.tsv').write_text('\n'.join(rows)+'\n')
