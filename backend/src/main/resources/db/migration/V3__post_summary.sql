-- 글 요약(FR-42). 시드 처리 ⑦에서 글마다 한국어·일본어·영어 요약을 한 번 만들어 둔다.
-- 글 본문에만 달려 있어 재처리(reprocess)로는 지우지 않고, 글을 지우면 함께 지워진다.
CREATE TABLE post_summary (
    post_id     text PRIMARY KEY REFERENCES post (id) ON DELETE CASCADE,
    ko          text        NOT NULL,
    ja          text        NOT NULL,
    en          text        NOT NULL,
    created_at  timestamptz NOT NULL
);
