import urllib.request, urllib.parse, json, sys, os
def get(title):
    url='https://en.wikipedia.org/w/api.php?action=query&prop=extracts&explaintext=1&redirects=1&format=json&titles='+urllib.parse.quote(title)
    req=urllib.request.Request(url, headers={'User-Agent':'WorldAtlasBuilder/1.0 (educational)'})
    d=json.load(urllib.request.urlopen(req, timeout=60))
    p=next(iter(d['query']['pages'].values()))
    return p.get('extract','')
code=sys.argv[1]; titles=sys.argv[2:]
os.makedirs('/workspace/worldatlas/data-src/lab/'+code, exist_ok=True)
for i,t in enumerate(titles):
    txt=get(t)
    fn='/workspace/worldatlas/data-src/lab/%s/wiki_%d.txt'%(code,i)
    open(fn,'w').write(txt)
    print(t,'->',fn,len(txt),'chars')
