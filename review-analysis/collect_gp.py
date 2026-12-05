import csv
from google_play_scraper import reviews, Sort
APPS=[("ポケコロ","jp.cocone.pocketcolony","ja","jp"),("ポケコロツイン","jp.cocone.p2","ja","jp"),
("ポケユニ","jp.cocone.p4","ja","jp"),("リヴリーアイランド","jp.cocone.livly","ja","jp"),
("ハロースイートデイズ","jp.cocone.sweetdays","ja","jp"),
("헬로키티 스윗파티","jp.cocone.sweetdays","ko","kr"),("리블리 아일랜드","jp.cocone.livly","ko","kr")]
rows=[]
for name,pid,lang,c in APPS:
    rs,_=reviews(pid,lang=lang,country=c,sort=Sort.NEWEST,count=500)
    for r in rs:
        rows.append(dict(app=name,store="google_play",lang=lang,id=r["reviewId"],date=str(r["at"])[:10],
          rating=r["score"],version=r.get("appVersion") or "",body=(r["content"] or "").replace("\n"," "),
          dev_reply="Y" if r.get("replyContent") else "N"))
    print(name,lang,len(rs), "oldest", str(rs[-1]["at"])[:10] if rs else "-")
with open("reviews_gp.csv","w",newline="") as f:
    w=csv.DictWriter(f,fieldnames=rows[0].keys()); w.writeheader(); w.writerows(rows)
print("total",len(rows))
