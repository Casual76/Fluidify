from onde import *
f=path(affinity.translate(scala(effe_play(),.86),0,-1.5)); pl=play_c(21,0,-2); im=play_c(26.5,0,-3,7)
FO=[("1","Solo onde",lambda p,px:svg(p,"onde4",px=px)),("2","Onde e F",lambda p,px:svg(p,"basse",f,px)),
("3","Onde e Play",lambda p,px:svg(p,"basse",pl,px)),("4","Play che galleggia",lambda p,px:svg(p,"medie",im,px,dietro=1))]
CO=[("A","Tramonto","tramonto"),("B","Viola e rosa","iris"),("C","Notte","notte"),("D","Mare","aurora")]
css='''body{margin:0;background:#E9E8F0;font-family:"Segoe UI Variable Display","Segoe UI";color:#17161d;width:1080px}
h2{font-size:38px;margin:0;padding:34px 40px 0}.g{display:grid;grid-template-columns:1fr 1fr;gap:24px;padding:22px 32px 6px}
.c{background:#F8F7FC;border-radius:34px;padding:24px 26px;display:flex;flex-direction:column;align-items:center}.t{display:flex;align-items:baseline;gap:14px;align-self:flex-start;margin-bottom:16px}.t b{font-size:52px;line-height:1}.t span{font-size:29px;font-weight:600}
.r{display:flex;gap:22px;align-items:flex-end}.q{display:grid;grid-template-columns:repeat(4,1fr);gap:18px;padding:22px 32px 36px}.q .c{padding:20px 12px 22px}.q .t{align-self:center;gap:8px;margin-bottom:14px}.q .t b{font-size:38px}.q .t span{font-size:24px}'''
h=f'<meta charset="utf-8"><style>{css}</style><h2>Il disegno</h2><div class="g">'
for k,n,fn in FO: h+=f'<div class="c"><div class="t"><b>{k}</b><span>{n}</span></div><div class="r">{fn("tramonto",300)}{fn("tramonto",84)}</div></div>'
h+='</div><h2>I colori</h2><div class="q">'
for k,n,p in CO: h+=f'<div class="c"><div class="t"><b>{k}</b><span>{n}</span></div>{FO[1][2](p,196)}</div>'
h+='</div>'
open("tavola3.html","w",encoding="utf-8").write(h)
