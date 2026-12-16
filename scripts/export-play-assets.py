from pathlib import Path
from PIL import Image,ImageDraw,ImageFont
r=Path(__file__).resolve().parents[1]
out=r/'branding/play-store';out.mkdir(parents=True,exist_ok=True)
master=Image.open(r/'branding/amk-icon-master.png').convert('RGB')
master.resize((512,512),Image.Resampling.LANCZOS).save(out/'icon-512.png')
canvas=Image.new('RGB',(1024,500),(2,79,80));canvas.paste(master.resize((400,400),Image.Resampling.LANCZOS),(48,50))
d=ImageDraw.Draw(canvas)
fonts=Path('C:/Windows/Fonts')
font=lambda size,bold=False:ImageFont.truetype(str(fonts/('segoeuib.ttf' if bold else 'segoeui.ttf')),size)
d.text((503,91),'AMK',font=font(96,True),fill=(255,255,255))
d.text((507,222),'Your languages.',font=font(36),fill=(224,247,239))
d.text((507,270),'One keyboard.',font=font(36),fill=(224,247,239))
d.text((507,371),'Offline · Eight languages',font=font(23),fill=(193,239,217))
canvas.save(out/'feature-1024x500.png')
for name,size,limit in [('icon-512.png',(512,512),1024*1024),('feature-1024x500.png',(1024,500),15*1024*1024)]:
 p=out/name
 with Image.open(p) as im:assert im.size==size
 assert p.stat().st_size<limit
print('Store assets use the existing logo, exported at Play dimensions.')
