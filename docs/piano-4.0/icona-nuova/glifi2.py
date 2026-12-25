import glifi
from glifi import *
def scala(g,k): return affinity.scale(g,k,k,origin=(C,C))
def onda2():
    # onda di spessore vivo: piena al centro, piu' sottile alle punte
    L=50;A=12.8;N=300;pts=[]
    f=lambda t:(C-L/2+L*t, C-A*math.sin(2*math.pi*t))
    g=unary_union([Point(f(i/N)).buffer(4.6+1.9*math.sin(math.pi*i/N),quad_segs=24) for i in range(N+1)])
    return g.buffer(3.2,quad_segs=Q).buffer(-3.2,quad_segs=Q)
def play_onda2(y0=6.0,A=4.6,lam=34,ph=0.6,w=2.4,tilt=0):
    t=affinity.translate(play(6.8,28),C-5.2,C)
    f=lambda u:(20+68*u, C+y0+tilt*(u-.5)*68-A*math.sin(2*math.pi*(u*68/lam)+ph))
    cut=LineString(curve(f,0,1,300)).buffer(w,cap_style="flat",quad_segs=Q)
    return rnd(t.difference(cut),1.5)
def goccia2(): return scala(goccia(),0.93)
def effe_play(onda=False):
    w=11.5; x=39.5; top=35.5; bot=74; R=11
    corner=[(x+R-R*math.cos(a),top+R-R*math.sin(a)) for a in [math.pi/2*i/40 for i in range(41)]]
    if onda:
        x1=x+R; L=73.5-x1
        arm=[(x1+L*u, top-3.4*math.sin(2*math.pi*u)) for u in [i/80 for i in range(81)]]
    else: arm=[(73,top)]
    g=LineString([(x,bot)]+corner+arm).buffer(w/2,quad_segs=Q)
    p=affinity.translate(play(3.6,13.2),59.2,60.8)
    return centra(unary_union([g,p]),0.4)
def barre2():
    w=8.4; g=11.6
    h=[6.6,15,22.5,12,8]
    xs=[C+(i-2)*g for i in range(5)]
    dy=[1.5,-1.5,0,2,-1]
    b=[pill(x,C+d-k+w/2,C+d+k-w/2,w) for x,k,d in zip(xs,h,dy)]
    neck=LineString(curve(lambda u:(xs[0]+(xs[-1]-xs[0])*u, C+1.5*math.sin(2*math.pi*u)),0,1)).buffer(1.6,quad_segs=Q)
    u=unary_union(b+[neck])
    return u.buffer(1.5,quad_segs=Q).buffer(-1.5,quad_segs=Q)
def nota2():
    head=affinity.rotate(affinity.scale(Point(0,0).buffer(1,quad_segs=64),11.4,9.4),-18); head=affinity.translate(head,46,69)
    stem=box(51.0,34,57.4,68.5)
    # bandiera a onda: nasce dallo stelo, scende e torna su come un'onda che si rompe
    sup=bez((51,28),(55,38),(76,37),(74.5,57.5)); inf=bez((74.5,57.5),(70.5,49.5),(63,48.5),(57.4,47))
    flag=Polygon(sup+inf+[(51,47)])
    u=unary_union([head,stem,flag])
    return centra(u.buffer(3.4,quad_segs=Q).buffer(-3.4-1.5,quad_segs=Q).buffer(1.5,quad_segs=Q),1)
glifi.GLIFI.clear()
glifi.GLIFI.update({"onda2":onda2,"play a":play_onda2,"play b":lambda:play_onda2(5,5.2,40,1.0,2.4,-0.06),"play c":lambda:play_onda2(3.5,4.2,46,0.2,2.5,0.16),
"goccia2":goccia2,"F play":effe_play,"F onda":lambda:effe_play(True),"nota2":nota2})
