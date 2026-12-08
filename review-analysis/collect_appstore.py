import json, urllib.request, csv, time, sys
from pathlib import Path
HERE = Path(__file__).resolve().parent  # 실행 위치와 관계없이 이 폴더에 결과를 쓴다
APPS = [
 ("ポケコロ",451684733,"jp"),("ポケコロツイン",1475221397,"jp"),("リヴリーアイランド",1553045339,"jp"),
 ("ハロースイートデイズ",1230053723,"jp"),("ポケユニ",6757843721,"jp"),
 ("헬로키티 스윗파티",1230053723,"kr"),("리블리 아일랜드",1553045339,"kr"),
 ("Hello Kitty Dream Village",1230053723,"us"),("Livly Island",1553045339,"us"),("Twin Tales",6670240994,"us"),
]
rows=[]
for name,aid,c in APPS:
    n=0
    for p in range(1,11):
        url=f"https://itunes.apple.com/{c}/rss/customerreviews/page={p}/id={aid}/sortby=mostrecent/json"
        try:
            d=json.load(urllib.request.urlopen(url,timeout=20))
        except Exception as e:
            print(name,c,p,"ERR",e,file=sys.stderr); break
        es=d.get("feed",{}).get("entry",[])
        if isinstance(es,dict): es=[es]
        es=[e for e in es if "im:rating" in e]
        if not es: break
        for e in es:
            rows.append(dict(app=name,country=c,id=e["id"]["label"],date=e["updated"]["label"][:10],
              rating=int(e["im:rating"]["label"]),version=e.get("im:version",{}).get("label",""),
              title=e["title"]["label"],body=e["content"]["label"].replace("\n"," ")))
            n+=1
        time.sleep(0.3)
    print(name,c,n)
if not rows: sys.exit("수집된 리뷰가 없습니다")
with open(HERE/"reviews_appstore.csv","w",newline="") as f:
    w=csv.DictWriter(f,fieldnames=rows[0].keys()); w.writeheader(); w.writerows(rows)
print("total",len(rows))
