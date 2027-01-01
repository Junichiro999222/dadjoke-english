# いかちゃん（モンゴウイカ）のドット絵（32x32）。左半分を文字で描き、左右に展開してから、腕の高さを変え、右下の影と非対称の部分を足す。
from PIL import Image
# K=輪郭 W=体 L,B=体の影 D=目の光 P=ほお M=胴の茶色 N=胴の影 O=胴の濃い影 S=波模様 G=ひれのふち
P={'.':None,'K':'#14285A','W':'#FFFFFF','L':'#DDF1FA','B':'#9CCBE6','D':'#4A93DC','P':'#FFECF1','M':'#8F8378','N':'#766A62','O':'#584E4E','S':'#F4EFE2','G':'#C8F4FF'}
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
# 胴はモンゴウイカ。茶色の地に、短い波模様と白い点。すそに明るいひれのふち
tone={'W':'M','L':'N','B':'O'}
for y in range(11):
    for x in range(7,25):
        if g[y][x]=='W': s[y][x]=tone[s[y][x]]
for y in (11,):
    for x in range(7,25):
        if g[y][x]=='W': s[y][x]='G' if x<22 else 'B'
MARK='''
................
.......NN.......
......NNS.......
.....SNNNSNN....
....NNNSNNNNS...
...NSSNNNSSNNN..
...NNNSNNNNSNNN.
..SNNNNNSNNNNSN.
..NNSSNNNSSNNNN.
..NNNNSNNNNSSNS.
SNNSSNNNNSNNNNSN
'''.strip().split('\n')
for y,r in enumerate(MARK):
    for i,c in enumerate(r):
        x=i+8
        if c=='S' and s[y][x] in 'MNO': s[y][x]='S'
# 背中のまん中は色が濃い
for y,x in [(1,15),(1,16),(2,14),(2,15),(3,15),(3,16),(4,16),(5,15),(5,16),(6,16),(7,15),(8,15)]:
    if s[y][x]=='M': s[y][x]='O'
    elif s[y][x]=='N': s[y][x]='O'
for y in (17,):
    s[y][13]='W'; s[y][18]='W'; s[y][12]='K'; s[y][19]='K'
im=Image.new('RGBA',(32,32),(0,0,0,0))
for y in range(32):
    for x in range(32):
        c=P[s[y][x]]
        if c: im.putpixel((x,y),tuple(int(c[i:i+2],16) for i in (1,3,5))+(255,))
im.save('ika.png')
