"""Accenti veri al posto degli apostrofi nella descrizione e nelle note vecchie di manifest.json.

Scritto da Pampa Store il 25/12/2026. Senza --scrivi mostra soltanto; `stable`, `beta` e gli a capo restano com'erano.
    python accenti.py manifest.json [--scrivi]
"""
import collections, json, re, sys
PAROLE = {"e": "è", "piu": "più", "puo": "può", "gia": "già", "cosi": "così", "pero": "però", "cio": "ciò", "giu": "giù", "li": "lì", "se": "sé", "meta": "metà", "eta": "età", "da": "dà"}
PAROLA = re.compile(r"(?i)(?<![\w'’])((?:[a-z]+['’])?)(" + "|".join(PAROLE) + r"|[a-z]+ita|[a-z]*(?:per|fin|poi|alcun|affin|anzi)che)'(?=[\s.,;:!?)»\"\]]|$)")
def giusta(m):
    p = m[2]; n = PAROLE.get(p.lower()) or (p[:-1] + ("é" if p.lower().endswith("e") else "à")); return m[1] + (n[0].upper() if p[0].isupper() else n[0]) + n[1:]
def correggi(t, conta=None):
    def f(m):
        r = giusta(m)
        if conta is not None and r != m[0]: conta[m[0] + " → " + r] += 1
        return r
    return PAROLA.sub(f, t)
def pezzi(d):
    a = d.get("app", d)
    if isinstance(a.get("description"), str): yield a, "description"
    for v in a.get("history") or []:
        if isinstance(v.get("changelog"), str): yield v, "changelog"
if __name__ == "__main__":
    grezzo = open(sys.argv[1], encoding="utf-8", newline="").read(); d = json.loads(grezzo); conta = collections.Counter(); nuovo = grezzo; campi = 0
    for dove, campo in pezzi(d):
        prima = dove[campo]; dopo = correggi(prima, conta)
        if prima == dopo: continue
        for asc in (False, True):
            a, b = (json.dumps(x, ensure_ascii=asc) for x in (prima, dopo))
            if a in nuovo: nuovo = nuovo.replace(a, b, 1); campi += 1; break
        else: sys.exit(f"Non trovo nel file la nota di {dove.get('version', 'descrizione')}")
    e = json.loads(nuovo); via = lambda x: {k: v for k, v in x.get("app", x).items() if k not in ("description", "history")}
    if via(e) != via(d) or [{**v, "changelog": 0} for v in e.get("app", e).get("history") or []] != [{**v, "changelog": 0} for v in d.get("app", d).get("history") or []]: sys.exit("Cambierebbe altro: non scrivo")
    print(f"{sum(conta.values())} accenti in {campi} campi")
    if "--scrivi" in sys.argv and nuovo != grezzo: open(sys.argv[1], "w", encoding="utf-8", newline="").write(nuovo); print("scritto")
