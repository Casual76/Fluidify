"""python firma.py <apk dalla VM> <apk 40 provato> <uscita>
Rimette le librerie native gia' provate se quelle della VM sono diverse, allinea a 16 KB, firma con la chiave di rilascio, confronta."""
import sys,os,zipfile,hashlib,subprocess,struct
R="C:/VibeCoded Projects/Fluidify/"; BT="C:/Users/casua/AppData/Local/Android/Sdk/build-tools/37.0.0/"
J="C:/Program Files/Android/Android Studio/jbr/bin/java.exe"
src,old,out=sys.argv[1:4]; tmp=out+".tmp"; al=out+".al"
h=lambda b:hashlib.sha256(b).hexdigest()
a,b=zipfile.ZipFile(src),zipfile.ZipFile(old)
sig=lambda n:n.startswith("META-INF/") and n.rsplit(".",1)[-1] in("RSA","SF","MF","EC")
A=[i for i in a.infolist() if not sig(i.filename)]; bn={i.filename for i in b.infolist()}
swap=0
with zipfile.ZipFile(tmp,"w") as z:
    for i in A:
        d=a.read(i)
        if i.filename.startswith("lib/"):
            assert i.filename in bn, "libreria nuova: "+i.filename
            o=b.read(i.filename)
            if o!=d: swap+=1; d=o
        n=zipfile.ZipInfo(i.filename,(1981,1,1,1,1,2)); n.compress_type=i.compress_type; n.external_attr=i.external_attr; z.writestr(n,d,compresslevel=9)
print("librerie rimesse da quello provato:",swap)
subprocess.run([BT+"zipalign.exe","-P","16","-f","4",tmp,al],check=True)
P=dict(l.strip().split("=",1) for l in open(R+"keystore.properties",encoding="utf-8") if "=" in l and not l.startswith("#"))
P={k.strip():v.strip().replace("\\:",":").replace("\\\\","\\") for k,v in P.items()}
ks=P["storeFile"]; ks=ks if os.path.isabs(ks) else R+ks
env=dict(os.environ,KSP=P["storePassword"],KKP=P["keyPassword"])
r=subprocess.run([J,"-jar",BT+"lib/apksigner.jar","sign","--ks",ks,"--ks-key-alias",P["keyAlias"],"--ks-pass","env:KSP","--key-pass","env:KKP","--v1-signing-enabled","false","--v2-signing-enabled","true","--v3-signing-enabled","false","--v4-signing-enabled","false","--out",out,al],env=env,capture_output=True,text=True)
print("firma:", "ok" if r.returncode==0 else "ERRORE (dettagli non mostrati)")
os.remove(tmp);os.remove(al)
if r.returncode: sys.exit(1)
v=subprocess.run([J,"-jar",BT+"lib/apksigner.jar","verify","--verbose","--print-certs",out],capture_output=True,text=True).stdout
for l in v.splitlines():
    if "Verified using" in l and "true" in l or "SHA-256 digest" in l and "certificate" in l: print(" ",l)
print("  certificato giusto:", "825738500ce9605429ffba3c4019228f992f2c37d1b70a2230a7ce2c25637e43" in v)
print("  allineamento 16 KB:", subprocess.run([BT+"zipalign.exe","-c","-P","16","4",out]).returncode==0)
n=zipfile.ZipFile(out); N={i.filename:n.read(i) for i in n.infolist()}; O={i.filename:b.read(i) for i in b.infolist()}
print("solo nel nuovo:",sorted(set(N)-set(O))); print("solo nel 40:",sorted(set(O)-set(N)))
print("diverse:"); [print("  ",k,len(O[k]),"->",len(N[k])) for k in sorted(set(N)&set(O)) if N[k]!=O[k]]
d=open(out,"rb").read(); print("SHA-256",h(d),"byte",len(d))
