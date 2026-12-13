-- 되돌리기와 서버 재시작 뒤에도 같은 날의 실행 한도를 유지한다.
CREATE TABLE live_play_daily_usage (
    usage_day date NOT NULL,
    scope_id text NOT NULL,
    attempts integer NOT NULL CHECK (attempts > 0),
    PRIMARY KEY (usage_day, scope_id)
);
