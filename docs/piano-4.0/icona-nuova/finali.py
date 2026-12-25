import glifi2
from glifi2 import *
import tavola
from tavola import icona, mono
def play_onda3():
    t=affinity.translate(play(6.8,28),C-5.2,C)
    lam=39;k=2*math.pi/lam;ph=math.pi-k*(65-20)+2*math.pi
    f=lambda u:(20+68*u, C+6.6-4.4*math.sin(k*68*u+ph))
    cut=LineString(curve(f,0,1,300)).buffer(2.4,cap_style="flat",quad_segs=Q)
    return rnd(t.difference(cut),1.5)
F={"A":("F con il Play",effe_play),"B":("Play con l'onda",play_onda3),"C":("Onda",onda2),"D":("Goccia con il Play",goccia2)}
P={k:path(f()) for k,(n,f) in F.items()}
if __name__=="__main__":
    css='''body{margin:0;background:#E9E8F0;font-family:"Segoe UI Variable Display","Segoe UI";color:#17161d;width:1080px}
    .g{display:grid;grid-template-columns:1fr 1fr;gap:28px;padding:32px}
    .c{background:#F8F7FC;border-radius:36px;padding:34px 34px 30px;display:flex;flex-direction:column;align-items:center}
    .t{display:flex;align-items:baseline;gap:14px;align-self:flex-start;margin-bottom:22px}.t b{font-size:56px;line-height:1}.t span{font-size:29px;font-weight:600}
    .r{display:flex;gap:16px;margin-top:30px;align-items:center}.n{background:#17161d;border-radius:18px;width:84px;height:84px;display:flex;align-items:center;justify-content:center}
    .o{grid-column:1/3;display:flex;align-items:center;gap:26px;padding:6px 10px;font-size:26px}.o img{width:92px;height:92px;border-radius:26px}'''
    h=f'<meta charset="utf-8"><style>{css}</style><div class="g">'
    for k,(n,_) in F.items():
        d=P[k]
        h+=f'<div class="c"><div class="t"><b>{k}</b><span>{n}</span></div>{icona(d,"serie",300)}<div class="r">{icona(d,"chiara",84)}{icona(d,"scura",84)}{icona(d,"tinta",84)}<div class="n">{mono(d,44,"#fff")}</div></div></div>'
    h+='<div class="o"><img src="oggi.png"><span>L\'icona di oggi, quella di Square</span></div></div>'
    open("finali.html","w",encoding="utf-8").write(h)
