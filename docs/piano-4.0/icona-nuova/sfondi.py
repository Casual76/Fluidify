# Gli sfondi interi (108x108, senza maschera) in SVG, da rendere a 2160 px.
import onde
from onde import *
PAL["notte_tramonto"]=dict(bg=("#000000","#050409"),w=[("#8E45E6","#6B2CC6"),("#D23FC2","#A32DB4"),("#FA4F88","#DB3279"),("#FF9850","#FF6E52")])
FORME["vetro"]=[(55,5.2,64,0.35,-0.19),(65,4.8,60,2.2,-0.19),(74.5,4.2,63,4.1,-0.19),(84,3.4,57,5.8,-0.19)]
if __name__=="__main__":
    for n,p in (("giorno","tramonto"),("notte","notte_tramonto")):
        s=svg(p,"vetro",px=2160,clip="M-9,-9H120V120H-9Z").replace('viewBox="18 18 72 72"','viewBox="0 0 108 108"').replace("scala","scala")
        open(f"sf_{n}.html","w").write(f'<body style="margin:0;background:#000">{s}</body>')
