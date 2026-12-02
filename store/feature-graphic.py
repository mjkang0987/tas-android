from PIL import Image, ImageDraw, ImageFont, ImageChops
import os
W,H=1024,500
a,b=(0x7C,0x4E,0xE7),(0x5A,0x1F,0xBE)
bg=Image.new('RGB',(W,H))
px=bg.load()
for y in range(H):
    for x in range(W):
        t=(x/W*0.6+y/H*0.4)
        px[x,y]=tuple(round(a[i]+(b[i]-a[i])*t) for i in range(3))
icon=Image.open('store/play-icon-512.png').convert('RGB')
# 흰 의자만 마스크로: 밝기가 높은 곳
g=icon.convert('L')
mask=g.point(lambda v: 0 if v<170 else min(255,(v-170)*3))
bbox=mask.getbbox(); mask=mask.crop(bbox)
s=230/mask.height; mask=mask.resize((round(mask.width*s),230),Image.LANCZOS)
white=Image.new('RGB',mask.size,'white')
bg.paste(white,(140,(H-230)//2),mask)
F=os.path.expanduser('~/Library/Fonts/')
d=ImageDraw.Draw(bg)
d.text((450,130),'TAS',font=ImageFont.truetype(F+'Pretendard-Black.otf',110),fill='white')
d.text((454,268),'매장 예약·고객 관리',font=ImageFont.truetype(F+'Pretendard-Bold.otf',48),fill='white')
d.text((456,336),'로그인 없이 바로, 데이터는 내 기기에',font=ImageFont.truetype(F+'Pretendard-Medium.otf',30),fill=(232,224,252))
bg.save('store/feature-graphic.png',optimize=True)
