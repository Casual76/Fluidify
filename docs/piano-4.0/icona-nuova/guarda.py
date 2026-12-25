import sys; sys.path.insert(0,"lib")
from tavola import SQ
def ic(f,px,u=[0]):
    u[0]+=1
    return f'<svg width="{px}" height="{px}" viewBox="18 18 72 72"><clipPath id="k{u[0]}"><path d="{SQ}"/></clipPath><image href="{f}" width="108" height="108" clip-path="url(#k{u[0]})"/></svg>'
if __name__=="__main__":
    h='<body style="margin:0;padding:16px;background:#E9E8F0;width:1180px">'
    for m in ("giorno","notte"):
        h+=f'<div style="display:flex;gap:14px;align-items:flex-end;padding:14px;background:{"#E9E8F0" if m=="giorno" else "#23222b"}">'
        for k in "123": h+=ic(f"v{k}_{m}.png",300)+ic(f"v{k}_{m}.png",56)
        h+='</div>'
    open("guarda.html","w").write(h)
