import sys, os, math
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), "lib"))
from shapely import affinity
from shapely.geometry import LineString, Point, Polygon, box
from shapely.ops import unary_union
Q=32; C=54.0
def rnd(p,r_out,r_in=0):
    """angoli convessi arrotondati di r_out, concavi di r_in"""
    if r_in: p=p.buffer(r_in,quad_segs=Q).buffer(-r_in,quad_segs=Q)
    return p.buffer(-r_out,quad_segs=Q).buffer(r_out,quad_segs=Q)
def pill(x,y0,y1,w): return LineString([(x,y0),(x,y1)]).buffer(w/2,quad_segs=Q)
def curve(f,a,b,n=160): return [f(a+(b-a)*i/n) for i in range(n+1)]
def bez(p0,p1,p2,p3,n=60):
    o=[]
    for i in range(n+1):
        t=i/n;u=1-t
        o.append(tuple(u**3*p0[k]+3*u*u*t*p1[k]+3*u*t*t*p2[k]+t**3*p3[k] for k in (0,1)))
    return o
def centra(g,dx=0,dy=0):
    x0,y0,x1,y1=g.bounds
    return affinity.translate(g,C-(x0+x1)/2+dx,C-(y0+y1)/2+dy)
def play(r=6.5,s=25.5):
    # triangolo col baricentro ottico al centro
    k=r
    t=Polygon([(-s*0.62,-s),(-s*0.62,s),(s*1.12,0)])
    return rnd(t,k)
def onda():
    A=12.5; L=52
    pts=curve(lambda t:(C-L/2+L*t, C-A*math.sin(2*math.pi*t*1.0)),0,1)
    return LineString(pts).buffer(5.6,quad_segs=Q)
def play_onda():
    t=affinity.translate(play(6.5,27),C-4.5,C)
    cut=LineString(curve(lambda u:(20+68*u, C+1.2-5.2*math.sin(2*math.pi*(u*68/36.0)-0.35)),0,1)).buffer(2.35,cap_style="flat",quad_segs=Q)
    return rnd(t.difference(cut),1.1)
def goccia():
    R=20.5; cy=60; top=22
    # goccia: cerchio + punta con lati concavi appena
    l=bez((C,top),(C+3.2,top+9),(C+R,cy-15),(C+R,cy))
    r=[(2*C-x,y) for x,y in reversed(l)]
    d=unary_union([Point(C,cy).buffer(R,quad_segs=64),Polygon(l+[(C-R,cy)]+r)]).buffer(0.01)
    d=rnd(d,2.4)
    p=affinity.translate(play(3.0,10.8),C-1.4,cy+0.2)
    return centra(d.difference(p))
def barre():
    w=8.6; g=12.6
    h=[9,21,14.5,6.5]; dy=[2,0,0,-1.5]
    xs=[C+(i-1.5)*g for i in range(4)]
    b=[pill(x,C+d-k+w/2,C+d+k-w/2,w) for x,k,d in zip(xs,h,dy)]
    pts=curve(lambda u:(xs[0]+(xs[-1]-xs[0])*u, C+1.6*math.sin(2*math.pi*u)),0,1)
    neck=LineString(pts).buffer(2.3,quad_segs=Q)
    u=unary_union(b+[neck])
    return u.buffer(1.9,quad_segs=Q).buffer(-1.9,quad_segs=Q)
def nota():
    head=affinity.rotate(affinity.scale(Point(0,0).buffer(1,quad_segs=64),11.2,9.2),-20)
    head=affinity.translate(head,45,69)
    stem=LineString([(53,67),(53,33)]).buffer(3.6,quad_segs=Q)
    # bandiera: un'onda che scende e si gonfia in fondo
    up=bez((50,29.5),(56,36),(75,35),(73.5,55)); lo=bez((73.5,55),(69,46),(60,46),(53,48))
    flag=Polygon(up+lo+[(50,48)])
    u=unary_union([head,stem,flag])
    return centra(rnd(u,1.7,3.0),1.0)
def effe():
    stem=LineString([(38,34),(38,75)]).buffer(5.3,quad_segs=Q)
    def arm(y,L,A,ph=0): return LineString(curve(lambda u:(38+L*u, y-A*math.sin(2*math.pi*u)),0,1)).buffer(5.3,quad_segs=Q)
    u=unary_union([stem,arm(36,34,4.6),arm(55,25,3.6)])
    return centra(u.buffer(3.2,quad_segs=Q).buffer(-3.2,quad_segs=Q),0.5)
GLIFI={"onda":onda,"play_onda":play_onda,"goccia":goccia,"barre":barre,"nota":nota,"effe":effe}
def path(g):
    g=g.simplify(0.012)
    ps=list(g.geoms) if hasattr(g,"geoms") else [g]
    d=""
    for p in ps:
        for ring in [p.exterior]+list(p.interiors):
            c=list(ring.coords)[:-1]
            d+="M"+" L".join(f"{x:.2f},{y:.2f}" for x,y in c)+"Z "
    return d
if __name__=="__main__":
    for n,f in GLIFI.items():
        g=f(); x0,y0,x1,y1=g.bounds
        far=max(math.hypot(x-C,y-C) for p in (g.geoms if hasattr(g,"geoms") else [g]) for x,y in p.exterior.coords)
        print(f"{n:10} {x1-x0:5.1f} x {y1-y0:5.1f}  raggio max {far:4.1f} (<=33)")
