#!/usr/bin/env python3
"""가상 문의 본문과 실제 리뷰 본문이 N자(기본 20자) 이상 똑같이 이어지는지 검사한다 (FR-47).

사용: check_seed_overlap.py <inquiries.jsonl> <reviews.csv> [--min 20]

공백·줄바꿈도 한 글자로 센다. 겹치면 문의 ID, 겹친 길이, 리뷰가 CSV의 몇 번째 데이터 행인지만 출력하고
(겹친 문장 자체는 출력하지 않는다) 종료 코드 1, 없으면 "overlap: 0"과 종료 코드 0.
"""
import argparse
import csv
import json
import sys


def load_inquiries(path):
    inquiries = []
    with open(path, encoding="utf-8") as f:
        for line_no, line in enumerate(f, start=1):
            line = line.strip()
            if not line:
                continue
            try:
                obj = json.loads(line)
            except json.JSONDecodeError:
                sys.exit("문의 파일 %d번째 줄이 JSON이 아닙니다" % line_no)
            inquiries.append((obj["id"], obj["body"]))
    return inquiries


def build_grams(inquiries, n):
    """n글자 조각 -> [(문의 인덱스, 시작 위치)]"""
    grams = {}
    for qi, (_, body) in enumerate(inquiries):
        for i in range(len(body) - n + 1):
            grams.setdefault(body[i:i + n], []).append((qi, i))
    return grams


def longest_run(a, i, b, j):
    k = 0
    while i + k < len(a) and j + k < len(b) and a[i + k] == b[j + k]:
        k += 1
    return k


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("inquiries")
    parser.add_argument("reviews")
    parser.add_argument("--min", type=int, default=20, dest="min_len")
    args = parser.parse_args()
    n = args.min_len

    inquiries = load_inquiries(args.inquiries)
    grams = build_grams(inquiries, n)

    csv.field_size_limit(sys.maxsize)
    hits = []  # (문의 ID, 길이, 행 번호)
    with open(args.reviews, encoding="utf-8-sig", newline="") as f:
        for row_no, row in enumerate(csv.DictReader(f), start=1):
            body = row.get("body") or ""
            best = {}  # 문의 인덱스 -> 가장 긴 겹침
            for j in range(len(body) - n + 1):
                for qi, i in grams.get(body[j:j + n], ()):
                    length = longest_run(inquiries[qi][1], i, body, j)
                    if length > best.get(qi, 0):
                        best[qi] = length
            for qi, length in best.items():
                hits.append((inquiries[qi][0], length, row_no))

    for inquiry_id, length, row_no in hits:
        print("%s length=%d review_row=%d" % (inquiry_id, length, row_no))
    print("overlap: %d" % len(hits))
    return 1 if hits else 0


if __name__ == "__main__":
    sys.exit(main())
