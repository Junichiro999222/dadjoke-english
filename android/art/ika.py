# いかちゃんのドット絵（32x32）。左半分を文字で描き、左右に展開してから、腕の高さを変え、右下の影と非対称の部分を足す。
from PIL import Image
P={'.':None,'K':'#14285A','W':'#FFFFFF','L':'#C9F1FF','B':'#7FCBF5','D':'#4A93DC','C':'#3FD6E8','T':'#1FA3CF','P':'#FFECF1','Y':'#FFE14D'}
H=[
"..............KK",
"............KKWW",
"...........KWWWW",
"..........KWWWWW",
".........KWWWWWW",
"........KWWWWWWW",
".KKK....KWWWWWWW",
"KWWWK..KWWWWWWWW",
"KWWWWK.KWWWWWWWW",
"KWKKWK.KWWWWWWWW",
".K.KWWKKWWWWWWWW",
"...KWWKKBBWWWWWW",
"...KWWK.KKKBBBBB",
"..KWWWK.KWWKKKKK",
"..KWWK.KWWWWWWWW",
"..KWWK.KWWWWWWWW",
"..KWWK.KWWWWKKWW",
"..KWWWKKWWWWKLWW",
"...KWWWKWWWWKKWW",
"...KWWWWWWWWKKWW",
"....KWWWWWWWKKWW",
".....KKWWWPPKDWW",
".......KWPPPWWWW",
".......KWWWWWWWW",
"........KWWWWWWW",
"......KKKKWWWWWW",
".....KWWWWKKKWWK",
"....KWWWWKWWWKKW",
"....KWWWKKWWWKWW",
".....KKK.KWWKKWW",
"..........KK..KW",
"...............K",
]
assert len(H)==32 and all(len(r)==16 for r in H),[(i,len(r)) for i,r in enumerate(H) if len(r)!=16]
g=[list(r+r[::-1]) for r in H]
# 腕は左右で高さを変える（いかちゃんの右腕＝向かって左を高く、左腕を低く）
o=[r[:] for r in g]
for left,up in ((True,-2),(False,2)):
    col=lambda i: i if left else 31-i
    for y in range(4,24):
        for i in range(7): g[y][col(i)]='.'
    for y in range(6,22):
        for i in range(7):
            if o[y][col(i)]!='.': g[y+up][col(i)]=o[y][col(i)]
    for y in range(13,23): g[y][col(7)]='K'
    for y in (19,20): g[y+up][col(7)]='W'
# 光は左上から。白の右側と下側に、段階的に影を入れる
import copy
s=copy.deepcopy(g)
for y in range(32):
    for x in range(32):
        if g[y][x]!='W': continue
        r=next((k for k in range(1,9) if x+k>31 or g[y][x+k] in 'K.'),9)
        d=next((k for k in range(1,9) if y+k>31 or g[y+k][x] in 'K.'),9)
        hat=y<12; face=13<=y<=25 and 7<x<24
        eye=face and 13<=y<=22 and x<22
        if eye: r=min(9,24-x)
        if r==1 or (d==1 and not eye): s[y][x]='B'
        elif r==2 and (x>16): s[y][x]='L'
        elif d==2 and not eye: s[y][x]='L'
# 頭のてっぺんの水玉（いかちゃんの目印）と、ほおの色
for x,y in [(10,5),(11,5),(9,6),(10,6),(11,6),(12,6),(9,7),(10,7),(11,7),(12,7),(10,8),(11,8),(18,3),(19,3),(18,4),(19,4),(19,7),(20,7),(18,8),(19,8),(20,8),(21,8),(19,9),(20,9)]: s[y][x]='C'
for x,y in [(12,7),(11,8),(19,4),(21,8),(20,9)]: s[y][x]='T'
for y in (17,):
    s[y][13]='W'; s[y][18]='W'; s[y][12]='K'; s[y][19]='K'
im=Image.new('RGBA',(32,32),(0,0,0,0))
for y in range(32):
    for x in range(32):
        c=P[s[y][x]]
        if c: im.putpixel((x,y),tuple(int(c[i:i+2],16) for i in (1,3,5))+(255,))
im.save('ika.png')
