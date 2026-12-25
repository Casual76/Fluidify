from guarda import ic
css='''body{margin:0;background:#E9E8F0;font-family:"Segoe UI Variable Display","Segoe UI";color:#17161d;width:1080px}.g{padding:28px 32px;display:grid;gap:24px}
.c{border-radius:36px;overflow:hidden;display:grid;grid-template-columns:1fr 1fr}.t{grid-column:1/3;background:#F8F7FC;padding:22px 30px 6px;display:flex;align-items:baseline;gap:16px}.t b{font-size:52px;line-height:1}.t span{font-size:30px;font-weight:600}
.h{display:flex;gap:20px;align-items:flex-end;justify-content:center;padding:20px 0 28px}'''
h=f'<meta charset="utf-8"><style>{css}</style><div class="g">'
for k,n in (("1","Vetro limpido"),("2","Vetro a metà"),("3","Vetro bianco")):
    h+=f'<div class="c"><div class="t"><b>{k}</b><span>{n}</span></div><div class="h" style="background:#F8F7FC">{ic(f"v{k}_giorno.png",330)}{ic(f"v{k}_giorno.png",96)}</div><div class="h" style="background:#2A2933">{ic(f"v{k}_notte.png",330)}{ic(f"v{k}_notte.png",96)}</div></div>'
open("tavola4.html","w",encoding="utf-8").write(h+'</div>')
