# Secondo giro: onde colorate che salgono dal basso, inclinate.
import glifi2
from glifi2 import *
from tavola import SQ
uid=[0]
def wave_pts(base,A,lam,ph,tilt):
    return [(x, base+tilt*(x-C)-A*math.sin(2*math.pi*x/lam+ph)) for x in [ -4+116*i/220 for i in range(221)]]
def d_wave(p): return "M"+" L".join(f"{x:.2f},{y:.2f}" for x,y in p)+" L112,112 L-4,112Z"
def d_line(p): return "M"+" L".join(f"{x:.2f},{y:.2f}" for x,y in p)
PAL={
 "tramonto":dict(bg=("#5B4BE8","#8A5CF6"),w=[("#A855F7","#8B3FE8"),("#E14BD0","#B936C9"),("#FF5F93","#EE3F86"),("#FFA45C","#FF7A59")]),
 "iris":dict(bg=("#5145E0","#7468FF"),w=[("#8A6CFA","#6C4CEB"),("#B26BFA","#8F49E8"),("#E070E8","#BE4BD6"),("#FF8CC0","#F2629F")]),
 "notte":dict(bg=("#1B1638","#0E0B1F"),w=[("#5B45E0","#3A2AA8"),("#9A4BF0","#6A2CC4"),("#E24CC4","#A42C9C"),("#FF7A8A","#E04A78")]),
 "aurora":dict(bg=("#5A3FE0","#7B5CF8"),w=[("#6A6BFF","#4A50F0"),("#3F93FF","#2B72F0"),("#2CC7F2","#1FA3E6"),("#7BF0DC","#3FD6CF")]),
}
FORME={ # base, ampiezza, lunghezza, fase, inclinazione
 "onde4":[(43,5.4,64,0.2,-0.20),(55,5.0,58,2.0,-0.20),(67,4.6,62,3.9,-0.20),(79,4.0,56,5.6,-0.20)],
 "medie":[(56,5.0,62,0.4,-0.19),(65,4.6,58,2.3,-0.19),(74,4.2,62,4.2,-0.19),(83,3.4,56,5.9,-0.19)],
 "basse":[(60,4.6,60,0.4,-0.18),(68,4.2,56,2.3,-0.18),(76,3.8,60,4.2,-0.18),(84,3.2,54,5.9,-0.18)],
}
def svg(pal,forma,glifo=None,px=300,dietro=None,clip=SQ,ombra_glifo=True):
    uid[0]+=1;u=uid[0];p=PAL[pal];W=FORME[forma]
    defs=f'<clipPath id="c{u}"><path d="{clip}"/></clipPath><linearGradient id="b{u}" gradientUnits="userSpaceOnUse" x1="30" y1="18" x2="70" y2="90"><stop stop-color="{p["bg"][0]}"/><stop offset="1" stop-color="{p["bg"][1]}"/></linearGradient><filter id="s{u}" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="2.6"/></filter><filter id="g{u}" x="-30%" y="-30%" width="160%" height="160%"><feGaussianBlur stdDeviation="1.8"/></filter><linearGradient id="h{u}" gradientUnits="userSpaceOnUse" x1="18" y1="0" x2="90" y2="0"><stop stop-color="#fff" stop-opacity=".05"/><stop offset=".5" stop-color="#fff" stop-opacity=".55"/><stop offset="1" stop-color="#fff" stop-opacity=".12"/></linearGradient>'
    lu=.0 if pal=="notte_tramonto" else (.10 if pal=="notte" else .26)
    defs+=f'<radialGradient id="l{u}" gradientUnits="userSpaceOnUse" cx="32" cy="16" r="58"><stop stop-color="#fff" stop-opacity="{lu}"/><stop offset=".45" stop-color="#fff" stop-opacity="{lu*.38:.3f}"/><stop offset="1" stop-color="#fff" stop-opacity="0"/></radialGradient>'
    b=f'<rect width="108" height="108" fill="url(#b{u})"/><rect width="108" height="108" fill="url(#l{u})"/>'
    g=""
    if glifo:
        sh=f'<path d="{glifo}" transform="translate(0 1.6)" fill="#2A1466" opacity=".32" filter="url(#g{u})" fill-rule="evenodd"/>' if ombra_glifo else ""
        g=sh+f'<path d="{glifo}" fill="#fff" fill-rule="evenodd"/>'
    for i,(par,(a,z)) in enumerate(zip(W,p["w"])):
        if glifo and dietro==i: b+=g
        pts=wave_pts(*par); y0=min(y for _,y in pts)
        defs+=f'<linearGradient id="w{u}_{i}" gradientUnits="userSpaceOnUse" x1="50" y1="{y0:.1f}" x2="56" y2="{y0+34:.1f}"><stop stop-color="{a}"/><stop offset="1" stop-color="{z}"/></linearGradient>'
        b+=f'<path d="{d_wave(pts)}" transform="translate(0 -1.6)" fill="#1E0F5C" opacity=".30" filter="url(#s{u})"/><path d="{d_wave(pts)}" fill="url(#w{u}_{i})"/><path d="{d_line([(x,y+.35) for x,y in pts])}" fill="none" stroke="url(#h{u})" stroke-width=".7"/>'
    if glifo and dietro is None: b+=g
    return f'<svg width="{px}" height="{px}" viewBox="18 18 72 72"><defs>{defs}</defs><g clip-path="url(#c{u})">{b}</g></svg>'
def play_c(s,dx=0,dy=0,r=6): return path(affinity.translate(play(r,s),C-s*.21+dx,C+dy))
