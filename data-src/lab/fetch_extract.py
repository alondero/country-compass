import urllib.request, urllib.parse, json, os, sys
UA="WorldAtlasBuilder/1.0 (educational app; dev@example.org)"
def get(title):
    q=urllib.parse.urlencode({"action":"query","prop":"extracts","explaintext":1,"redirects":1,"format":"json","formatversion":2,"titles":title})
    req=urllib.request.Request("https://en.wikipedia.org/w/api.php?"+q, headers={"User-Agent":UA})
    d=json.load(urllib.request.urlopen(req,timeout=60))
    p=d["query"]["pages"][0]
    return p.get("extract","")
for arg in sys.argv[1:]:
    code,title=arg.split("=",1)
    t=get(title)
    d=f"/workspace/worldatlas/data-src/lab/{code}"
    os.makedirs(d,exist_ok=True)
    fn=d+"/flag.txt"
    open(fn,"w").write(t)
    print(code,title,len(t))
