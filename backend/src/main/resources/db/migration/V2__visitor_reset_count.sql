-- 되돌리기 횟수(FR-37). 재생 스트림이 열린 뒤 되돌리기가 있었으면 끝에서 반영하지 않는다(API 1.6).
ALTER TABLE visitor ADD COLUMN reset_count integer NOT NULL DEFAULT 0;
