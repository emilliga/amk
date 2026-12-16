"""Render the code-native phrase icons for owner selection (bundled Egyptian font used by KeyButton)."""
from PIL import Image, ImageDraw, ImageFont, ImageOps
from pathlib import Path
import sys
EYE=[('M',2,11),('Q',12,2,22,11),('Q',12,20,2,11),('M',2,5),('Q',12,0,22,5),('M',10,16),('L',10,21),('L',7,22),('M',15,16),('Q',23,23,21,17)]
def render(output):
    image=Image.new('RGB',(1200,780),'#142024'); d=ImageDraw.Draw(image)
    font='C:/Windows/Fonts/segoeui.ttf'
    title=ImageFont.truetype(font,34); small=ImageFont.truetype(font,24)
    d.text((40,24),'AMK · phrase translation icon options',font=title,fill='#ddede4')
    def path(commands,x,y,s):
        pos=start=None
        for c in commands:
            if c[0]=='M':pos=(c[1],c[2]);start=pos;continue
            if c[0]=='Z': points=[pos,start];pos=start
            elif c[0]=='L':points=[pos,(c[1],c[2])];pos=points[-1]
            else:
                a=pos;b=(c[1],c[2]);end=(c[3],c[4]);points=[((1-t)**2*a[0]+2*(1-t)*t*b[0]+t*t*end[0],(1-t)**2*a[1]+2*(1-t)*t*b[1]+t*t*end[1]) for t in [i/30 for i in range(31)]];pos=end
            d.line([(x+a*s,y+b*s) for a,b in points],fill='#30152f',width=max(2,round(s*2.2)),joint='curve')
    for x,label in [(30,'A · Owl'),(620,'B · Viper')]:
        d.text((x+15,93),label,font=title,fill='#ddede4')
        d.rounded_rectangle((x,155,x+550,665),radius=24,fill='#234f63')
        d.text((x+35,175),'sonrisa…                 smile…',font=title,fill='#b3dfc3')
        d.text((x+95,220),'ES                         EN',font=small,fill='#b3dfc3')
        glyph='𓅓' if label.startswith('A') else '𓆑'
        glyph_font=ImageFont.truetype(str(Path(__file__).resolve().parents[1]/'assets/fonts/NotoSansEgyptianHieroglyphs-Regular.ttf'),240)
        box=glyph_font.getbbox(glyph); mask=Image.new('L',(box[2]-box[0]+16,box[3]-box[1]+16));ImageDraw.Draw(mask).text((8-box[0],8-box[1]),glyph,font=glyph_font,fill=255,stroke_width=6)
        mask=ImageOps.mirror(mask);mask.thumbnail((58,58),Image.Resampling.LANCZOS);image.paste('#30152f',(x+20+(58-mask.width)//2,267+(58-mask.height)//2),mask)
        path(EYE,x+464,272,2.2)
        d.ellipse((x+464+9*2.2,272+7*2.2,x+464+15*2.2,272+15*2.2),fill='#30152f')
        for row,letters in enumerate(['qwertyuiop','asdfghjkl','zxcvbnm']):
            for col,char in enumerate(letters):
                xx=x+12+col*52+(row*13); yy=350+row*91
                d.rounded_rectangle((xx,yy,xx+45,yy+78),radius=9,fill='#30152f');d.text((xx+12,yy+16),char,font=title,fill='#b3dfc3')
        d.text((x+18,681),'Faces toward the eye · matching line style',font=small,fill='#b3c5c0')
    d.text((40,733),'Tap icon → phrase previews. Tap a translated word with … → replace the phrase.',font=small,fill='#ddede4')
    image.save(output)
if __name__=='__main__':render(Path(sys.argv[1]))
