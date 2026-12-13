import csv, re, collections, sys, json
from pathlib import Path
HERE = Path(__file__).resolve().parent  # 실행 위치와 관계없이 이 폴더에 결과를 쓴다
CATS = {
 "결제·아이템 미지급/환불": r"課金|購入|反映され|届か|もらえな|受け取れ|返金|支払|決済|ポイントが(消|減|入)|결제|환불|미지급|지급(이|되지|안)|안\s?들어|구매|충전|캐시|코인이 (사라|없어)",
 "가챠·확률·가격": r"ガチャ|確率|高すぎ|高い|値段|価格|渋|天井|가챠|뽑기|확률|비싸|가격|과금",
 "버그·접속·성능": r"落ち|不具合|バグ|重い|重た|ログインでき|エラー|起動し|固ま|フリーズ|繋がら|つながら|通信|튕|버그|오류|에러|접속|렉|멈|로딩|안\s?켜",
 "계정·데이터 유실": r"引き継|データが?(消|飛)|アカウント|垢|復旧|계정|데이터|복구|초기화",
 "유저 매너·신고·괴롭힘": r"通報|荒らし|迷惑|嫌がらせ|暴言|悪口|晒|出会い|ナンパ|いじめ|ブロック|신고|욕설|비매너|사칭|괴롭|차단|성희롱",
 "운영·문의 대응 불만": r"問い?合わせ|返信|返事|運営|サポート|対応が|문의|답변|고객센터|운영",
 "이벤트·콘텐츠": r"イベント|コラボ|アイテム|이벤트|콜라보|아이템",
 "광고": r"広告|광고",
}
rows=list(csv.DictReader(open(sys.argv[1])))
since=sys.argv[2] if len(sys.argv)>2 else "0000"
rows=[r for r in rows if r["date"]>=since]
for r in rows:
    r["cats"]=[c for c,p in CATS.items() if re.search(p,r["body"])]
def table(rs,label):
    n=len(rs)
    if n==0:
        print(f"\n## {label}: n=0 (건너뜀)"); return
    cnt=collections.Counter(c for r in rs for c in r["cats"])
    none=sum(1 for r in rs if not r["cats"])
    print(f"\n## {label}: n={n}")
    for c in CATS: print(f"  {c:<22} {cnt[c]:>4} ({cnt[c]/n*100:4.1f}%)")
    print(f"  {'(미분류)':<22} {none:>4} ({none/n*100:4.1f}%)")
table(rows,"전체")
low=[r for r in rows if int(r["rating"])<=2]
table(low,"별점 1~2점")
by=collections.defaultdict(list)
for r in low: by[r["app"]].append(r)
for a,rs in by.items(): table(rs,f"[{a}] 별점 1~2점")
json.dump(rows,open(HERE/"classified.json","w"),ensure_ascii=False)
