from PIL import Image, ImageDraw, ImageFont, ImageFilter
import sys, os
F='/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf'
S=1024
RED=(232,58,58); NAVY1=(14,24,52); NAVY2=(34,62,120); WHITE=(245,247,252)

def gradient(w,h,c1,c2):
    g=Image.new('RGB',(w,h))
    d=ImageDraw.Draw(g)
    for y in range(h):
        t=y/(h-1); d.line([(0,y),(w,y)],fill=tuple(int(c2[i]*(1-t)+c1[i]*t) for i in range(3)))
    return g

def tv(size):
    """Fernseher auf transparentem Grund, Zeichnung in 1024er-Raster"""
    im=Image.new('RGBA',(S,S),(0,0,0,0)); d=ImageDraw.Draw(im)
    # Antennen
    d.line([(512,330),(380,150)],fill=WHITE,width=34)
    d.line([(512,330),(660,170)],fill=WHITE,width=34)
    d.ellipse((350,120,410,180),fill=RED); d.ellipse((630,140,690,200),fill=RED)
    # Gehäuse mit Schatten
    sh=Image.new('RGBA',(S,S),(0,0,0,0)); ImageDraw.Draw(sh).rounded_rectangle((170,330,854,830),90,fill=(0,0,0,140))
    sh=sh.filter(ImageFilter.GaussianBlur(28)); im.alpha_composite(sh,(0,24)); d=ImageDraw.Draw(im)
    d.rounded_rectangle((170,320,854,820),90,fill=WHITE)
    # Bildschirm
    d.rounded_rectangle((225,375,799,765),60,fill=NAVY1)
    # Play
    d.polygon([(445,470),(445,670),(615,570)],fill=RED)
    # Füße
    d.rounded_rectangle((300,815,370,880),18,fill=WHITE); d.rounded_rectangle((654,815,724,880),18,fill=WHITE)
    # LIVE-Plakette
    d.rounded_rectangle((600,250,880,350),50,fill=RED,outline=WHITE,width=10)
    d.text((740,301),"LIVE",font=ImageFont.truetype(F,62),fill=WHITE,anchor='mm')
    return im

art=tv(S)
bg=gradient(S,S,NAVY1,NAVY2).convert('RGBA')

# quadratisches Symbol mit abgerundeten Ecken (Vorschau + Legacy-Icon)
full=bg.copy(); full.alpha_composite(art.resize((int(S*.86),)*2,Image.LANCZOS),(int(S*.07),int(S*.08)))
mask=Image.new('L',(S,S),0); ImageDraw.Draw(mask).rounded_rectangle((0,0,S-1,S-1),200,fill=255)
icon=Image.new('RGBA',(S,S),(0,0,0,0)); icon.paste(full,(0,0),mask)
icon.save('preview_icon.png')

# Banner 1280x720 (Fire-TV-Startbildschirm), später auf 320x180 skaliert
W,H=1280,720
ban=gradient(W,H,NAVY1,NAVY2).convert('RGBA')
ban.alpha_composite(art.resize((600,600),Image.LANCZOS),(40,70))
d=ImageDraw.Draw(ban)
d.text((660,250),"ÖR",font=ImageFont.truetype(F,210),fill=WHITE)
d.text((668,480),"Live-TV",font=ImageFont.truetype(F,110),fill=RED)
ban.convert('RGB').save('preview_banner.png')

out=sys.argv[1]
def save(img,path,size):
    os.makedirs(os.path.dirname(path),exist_ok=True); img.resize(size,Image.LANCZOS).save(path)
for n,s in [('mdpi',48),('hdpi',72),('xhdpi',96),('xxhdpi',144),('xxxhdpi',192)]:
    save(icon,f'{out}/mipmap-{n}/ic_launcher.png',(s,s))
save(ban.convert('RGB'),f'{out}/drawable-xhdpi/banner.png',(320,180))
save(ban.convert('RGB'),f'{out}/drawable-xxhdpi/banner.png',(480,270))
