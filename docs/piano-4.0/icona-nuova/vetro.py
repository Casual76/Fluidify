# La F di vetro: rifrazione, brina, bordo di luce e ombra, calcolati sulla distanza dal bordo.
import sys,os
from glifi2 import *
import numpy as np
from scipy import ndimage as nd
from PIL import Image, ImageDraw
N=2160; K=N/108
def f_vetro(w=13.2,s=.94):
    x=39.2;top=35.2;bot=75;R=11.5
    corner=[(x+R-R*math.cos(a),top+R-R*math.sin(a)) for a in [math.pi/2*i/60 for i in range(61)]]
    g=LineString([(x,bot)]+corner+[(74,top)]).buffer(w/2,quad_segs=64)
    p=affinity.translate(play(4.2,14.6),60.6,62.2)
    return scala(centra(unary_union([g,p]),.4),s)
def maschera(g):
    im=Image.new("L",(N,N),0);d=ImageDraw.Draw(im)
    for p in (g.geoms if hasattr(g,"geoms") else [g]): d.polygon([(x*K,y*K) for x,y in p.exterior.coords],fill=255)
    return np.asarray(im,np.float32)/255
def smooth(a,b,x): t=np.clip((x-a)/(b-a),0,1);return t*t*(3-2*t)
def vetro(bg,m,velo=.30,brina=.5,piega=7.0,bordo=1.0,ombra=.34,bis=4.2,tinta=(1,1,1),sfuma=.30):
    """bg HxWx3 in 0..1. velo: quanto bianco nel corpo; brina: sfocatura (dp); piega: rifrazione al bordo (dp)."""
    ins=nd.distance_transform_edt(m>.5)/K
    d=nd.gaussian_filter(ins,.18*K)
    gy,gx=np.gradient(d,1/K); n=np.hypot(gx,gy)+1e-6; nx,ny=gx/n,gy/n    # verso l'interno
    t=np.clip(ins/bis,0,1)
    forza=(1-t)**2.0*np.clip(n,0,1)
    yy,xx=np.mgrid[0:N,0:N].astype(np.float32)
    sx=xx+nx*forza*piega*K; sy=yy+ny*forza*piega*K
    # l'ombra del vetro sullo sfondo, che si vede anche attraverso
    sh=nd.shift(nd.gaussian_filter(m,1.7*K),(1.5*K,0),order=1)
    sotto=bg*(1-(ombra*sh)[...,None]*np.array([.85,.95,.7]))
    bl=np.stack([nd.gaussian_filter(bg[...,c],brina*K) for c in range(3)],-1)
    rif=np.stack([nd.map_coordinates(bl[...,c],[sy,sx],order=1,mode="nearest") for c in range(3)],-1)
    # il vetro ravviva i colori che raccoglie
    lum=rif@np.array([.3,.59,.11]); rif=np.clip(lum[...,None]+(rif-lum[...,None])*1.18,0,1)
    v=velo*(1+sfuma*.4-sfuma*(yy/N-.25)/.5)
    corpo=rif+(np.array(tinta)-rif)*np.clip(v,0,1)[...,None]
    # luce: da sinistra in alto, con il riflesso opposto in basso a destra
    lx,ly=-.55,-.835; dot=-(nx*lx+ny*ly)*-1
    ext=-(nx*lx+ny*ly)                              # >0 dove il bordo guarda la luce
    filo=np.exp(-((ins-.42)/.42)**2)
    alone=np.exp(-(ins/1.9)**1.4)
    luce=filo*(.42+.58*np.clip(ext,0,1)**1.3+.42*np.clip(-ext,0,1)**2)+alone*(.26*np.clip(ext,0,1)+.10*np.clip(-ext,0,1))
    scuro=np.exp(-((ins-1.5)/1.0)**2)*np.clip(-ext,0,1)*.13
    corpo=corpo*(1-scuro[...,None])
    corpo=corpo+(1-corpo)*np.clip(luce*bordo,0,1)[...,None]
    a=nd.gaussian_filter(m,.5)[...,None]
    return np.clip(sotto*(1-a)+corpo*a,0,1)
def carica(n): return np.asarray(Image.open(f"sf_{n}.png").convert("RGB"),np.float32)/255
def salva(a,f,lato=1080): Image.fromarray((a*255+.5).astype(np.uint8)).resize((lato,lato),Image.LANCZOS).save(f)
if __name__=="__main__":
    g=f_vetro(); print("raggio",round(max(math.hypot(x-C,y-C) for p in g.geoms for x,y in p.exterior.coords),1),[round(v,1) for v in g.bounds])
    m=maschera(g)
    k,modo=sys.argv[1],sys.argv[2]
    LIV={"giorno":{"1":dict(velo=.14,brina=.25),"2":dict(velo=.38,brina=.45),"3":dict(velo=.66,brina=.9)},
         "notte":{"1":dict(velo=.17,brina=.25,tinta=(.80,.74,1),sfuma=.5),"2":dict(velo=.42,brina=.45,tinta=(.88,.84,1),sfuma=.5),"3":dict(velo=.72,brina=.9,tinta=(.96,.94,1),sfuma=.35)}}[modo]
    salva(vetro(carica(modo),m,**LIV[k]),f"v{k}_{modo}.png")
