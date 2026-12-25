import sys
from glifi import *
def squircle(n=5,a=36):
    pts=[]
    for i in range(240):
        t=2*math.pi*i/240; c,s=math.cos(t),math.sin(t)
        pts.append((C+a*math.copysign(abs(c)**(2/n),c),C+a*math.copysign(abs(s)**(2/n),s)))
    return "M"+" L".join(f"{x:.2f},{y:.2f}" for x,y in pts)+"Z"
SQ=squircle(4.6)
FAM={"serie":(("#7B71EE","#4D42C4"),("#FFFFFF","#FFFFFF")),"chiara":(("#FFFFFF","#E8E7F2"),("#6F65E8","#4C41C2")),
"scura":(("#1E1D24","#09090C"),("#ACA4FF","#6A5FE9")),"tinta":(("#D9D6FF","#B4AEF8"),("#4338B4","#2E2589"))}
uid=0
def icona(d,fam,px,scala=1):
    global uid; uid+=1
    (a,b),(c,e)=FAM[fam]
    return f'''<svg width="{px}" height="{px}" viewBox="18 18 72 72"><defs><linearGradient id="b{uid}" gradientUnits="userSpaceOnUse" x1="0" y1="18" x2="0" y2="90"><stop stop-color="{a}"/><stop offset="1" stop-color="{b}"/></linearGradient><linearGradient id="f{uid}" gradientUnits="userSpaceOnUse" x1="0" y1="30" x2="0" y2="78"><stop stop-color="{c}"/><stop offset="1" stop-color="{e}"/></linearGradient></defs><path d="{SQ}" fill="url(#b{uid})"/><path d="{d}" fill="url(#f{uid})" fill-rule="evenodd"/></svg>'''
def mono(d,px,col): return f'<svg width="{px}" height="{px}" viewBox="24 24 60 60"><path d="{d}" fill="{col}" fill-rule="evenodd"/></svg>'
if __name__=="__main__":
    out='<body style="margin:0;padding:24px;background:#EDECF3;font:14px Segoe UI;width:1100px">'
    for n,f in GLIFI.items():
        d=path(f())
        out+=f'<div style="display:flex;align-items:center;gap:22px;margin-bottom:18px"><b style="width:80px">{n}</b>{icona(d,"serie",170)}'
        for k in ("chiara","scura","tinta"): out+=icona(d,k,96)
        out+=icona(d,"serie",48)+icona(d,"scura",48)+f'<span style="background:#15151a;padding:10px;border-radius:8px">{mono(d,24,"#fff")} {mono(d,18,"#fff")}</span></div>'
    open("tavola.html","w",encoding="utf-8").write(out)
