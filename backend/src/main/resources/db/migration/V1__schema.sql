-- ERD(docs/planning/03-erd.md)와 같다. 표·열·형·null·유일·검사·색인을 그대로 옮겼다. 조회용 색인(idx_*) 몇 개는 ERD에 없는 추가다.

-- ===== 3.1 앱과 업데이트 =====

CREATE TABLE app (
    package_id text PRIMARY KEY,
    name_ko    text    NOT NULL,
    name_ja    text    NOT NULL,
    processed  boolean NOT NULL
);

CREATE TABLE app_market (
    package_id       text    NOT NULL REFERENCES app (package_id),
    market           text    NOT NULL CHECK (market IN ('KR', 'JP')),
    collected_count  int     NOT NULL,
    cap_reached      boolean NOT NULL,
    first_review_on  date    NOT NULL,
    range_start      date    NOT NULL,
    range_end        date    NOT NULL,
    PRIMARY KEY (package_id, market)
);

CREATE TABLE app_update (
    id                   text PRIMARY KEY,
    package_id           text    NOT NULL REFERENCES app (package_id),
    kind                 text    NOT NULL CHECK (kind IN ('VERSION', 'EVENT')),
    label                text    NOT NULL,
    base_date            date,
    base_date_estimated  boolean NOT NULL,
    first_seen_on        date,
    planned              boolean NOT NULL,
    synthetic            boolean NOT NULL,
    UNIQUE (package_id, label)
);

CREATE TABLE release_note (
    id            text PRIMARY KEY,
    update_id     text    NOT NULL REFERENCES app_update (id),
    revision      int     NOT NULL,
    content_hash  text    NOT NULL,
    superseded    boolean NOT NULL,
    synthetic     boolean NOT NULL,
    UNIQUE (update_id, revision),
    UNIQUE (update_id, content_hash)
);

CREATE TABLE change_item (
    id               text PRIMARY KEY,
    update_id        text    NOT NULL REFERENCES app_update (id),
    release_note_id  text    REFERENCES release_note (id),
    kind             text    NOT NULL CHECK (kind IN ('GACHA', 'EVENT', 'FEATURE', 'BUGFIX')),
    title            text    NOT NULL,
    description      text    NOT NULL,
    synthetic        boolean NOT NULL
);

-- ===== 4 방문자 (issue가 참조하므로 먼저 만든다) =====

CREATE TABLE visitor (
    id             text PRIMARY KEY,
    first_seen_at  timestamptz NOT NULL,
    last_seen_at   timestamptz NOT NULL
);

-- ===== 3.2 글과 이슈 =====

CREATE TABLE post (
    id            text PRIMARY KEY,
    channel       text    NOT NULL CHECK (channel IN ('REVIEW', 'INQUIRY', 'CUSTOM')),
    package_id    text    NOT NULL REFERENCES app (package_id),
    market        text    CHECK (market IN ('KR', 'JP')),
    lang          text    NOT NULL CHECK (lang IN ('ko', 'ja')),
    posted_on     date    NOT NULL,
    rating        int,
    app_version   text,
    body          text    NOT NULL,
    source_ref    text    UNIQUE,
    seed_role     text    NOT NULL CHECK (seed_role IN ('INITIAL', 'PENDING', 'NONE')),
    seed_order    int,
    answerable    boolean NOT NULL,
    synthetic     boolean NOT NULL,
    excerpt_ko    text,
    CHECK (channel <> 'REVIEW' OR (market IS NOT NULL AND synthetic = false)),
    CHECK (channel <> 'INQUIRY' OR (market IS NULL AND synthetic = true))
);
CREATE INDEX idx_post_scope ON post (package_id, channel, market, posted_on);

CREATE TABLE issue (
    id          text PRIMARY KEY,
    package_id  text        NOT NULL REFERENCES app (package_id),
    title       text        NOT NULL,
    summary     text,
    origin      text        NOT NULL CHECK (origin IN ('FIXED', 'PENDING_REPLAY', 'VISITOR')),
    visitor_id  text        REFERENCES visitor (id),
    created_at  timestamptz NOT NULL,
    CHECK ((origin = 'VISITOR' AND visitor_id IS NOT NULL) OR (origin <> 'VISITOR' AND visitor_id IS NULL))
);
CREATE INDEX idx_issue_package ON issue (package_id);

CREATE TABLE post_judgment (
    post_id              text PRIMARY KEY REFERENCES post (id),
    type_label           text CHECK (type_label IN ('BUG', 'ACCOUNT', 'REPORT', 'OTHER')),
    bug_symptom          text CHECK (bug_symptom IN ('HAS', 'NONE', 'UNKNOWN')),
    symptom_ko           text,
    urgency              text CHECK (urgency IN ('HIGH', 'NORMAL', 'LOW')),
    urgency_reason       text,
    stage                text,
    result               text NOT NULL CHECK (result IN ('ATTACHED', 'NEW_ISSUE', 'HOLD', 'NOT_GROUPED')),
    hold_reason          text CHECK (hold_reason IN
                             ('SYMPTOM_UNKNOWN', 'STAGE_UNKNOWN', 'APP_UNKNOWN', 'INVALID_OUTPUT', 'PROCESS_FAILED')),
    issue_id             text REFERENCES issue (id),
    reason               text,
    issue_summary_after  text
);
CREATE INDEX idx_post_judgment_issue ON post_judgment (issue_id);

CREATE TABLE issue_membership (
    post_id   text PRIMARY KEY REFERENCES post (id),
    issue_id  text NOT NULL REFERENCES issue (id)
);
CREATE INDEX idx_issue_membership_issue ON issue_membership (issue_id);

CREATE TABLE issue_impact (
    issue_id                text PRIMARY KEY REFERENCES issue (id),
    related_change_item_id  text REFERENCES change_item (id),
    reason                  text,
    evidence_insufficient   boolean,
    clause_ids              text[] NOT NULL
);

CREATE TABLE manual_clause (
    id               text PRIMARY KEY,
    number           text    NOT NULL,
    kind             text    NOT NULL CHECK (kind IN
                         ('REQUIRED_INFO', 'ORDER', 'CONDITION', 'HANDOFF', 'PRE_UPDATE', 'ANSWER_GUIDE')),
    title            text    NOT NULL,
    body             text    NOT NULL,
    info_key         text    CHECK (info_key IN ('DEVICE', 'OS_VERSION', 'APP_VERSION', 'REPRO_STEPS')),
    target_channels  text[]  NOT NULL,
    synthetic        boolean NOT NULL
);

CREATE TABLE post_info_check (
    post_id    text NOT NULL REFERENCES post (id),
    info_key   text NOT NULL CHECK (info_key IN ('DEVICE', 'OS_VERSION', 'APP_VERSION', 'REPRO_STEPS')),
    clause_id  text NOT NULL REFERENCES manual_clause (id),
    status     text NOT NULL CHECK (status IN ('CONFIRMED', 'MISSING')),
    PRIMARY KEY (post_id, info_key)
);

CREATE TABLE issue_action (
    id         bigserial PRIMARY KEY,
    issue_id   text NOT NULL REFERENCES issue (id),
    kind       text NOT NULL CHECK (kind IN ('QUESTION', 'NEXT_STEP')),
    text       text NOT NULL,
    clause_id  text NOT NULL REFERENCES manual_clause (id),
    seq        int  NOT NULL,
    owner      text,
    due        text,
    done       boolean
);

-- ===== 3.3 초안 =====

CREATE TABLE draft (
    id         text PRIMARY KEY,
    kind       text  NOT NULL CHECK (kind IN ('TICKET', 'QUESTION', 'ANSWER', 'KNOWN_ISSUE')),
    issue_id   text  NOT NULL REFERENCES issue (id),
    post_id    text  REFERENCES post (id),
    lang       text  CHECK (lang IN ('ko', 'ja')),
    narrative  jsonb NOT NULL,
    CHECK ((kind = 'ANSWER' AND post_id IS NOT NULL) OR (kind <> 'ANSWER' AND post_id IS NULL)),
    UNIQUE (issue_id, kind, post_id)
);
-- post_id가 null인 행은 위 UNIQUE가 막지 못하므로 부분 유일 색인을 함께 둔다(NULLS NOT DISTINCT 대신).
CREATE UNIQUE INDEX uq_draft_issue_kind_no_post ON draft (issue_id, kind) WHERE post_id IS NULL;

-- ===== 3.4 준비 카드 =====

CREATE TABLE prep_card (
    id               text PRIMARY KEY,
    release_note_id  text        NOT NULL UNIQUE REFERENCES release_note (id),
    basis_at         timestamptz NOT NULL
);

CREATE TABLE prep_card_item (
    id                text PRIMARY KEY,
    card_id           text   NOT NULL REFERENCES prep_card (id),
    change_item_id    text   NOT NULL REFERENCES change_item (id),
    seq               int    NOT NULL,
    basis_type        text   NOT NULL CHECK (basis_type IN ('PAST_ISSUE', 'MANUAL', 'NONE')),
    basis_issue_id    text   REFERENCES issue (id),
    basis_clause_ids  text[] NOT NULL,
    basis_reason      text,
    basis_counts      jsonb,
    narrative         jsonb  NOT NULL,
    UNIQUE (card_id, change_item_id)
);

-- ===== 3.5 재생본 =====

CREATE TABLE run (
    id             text PRIMARY KEY,
    kind           text        NOT NULL CHECK (kind IN ('POST', 'PREP_CARD')),
    post_id        text        UNIQUE REFERENCES post (id),
    prep_card_id   text        UNIQUE REFERENCES prep_card (id),
    model          text        NOT NULL,
    executed_at    timestamptz NOT NULL,
    input_tokens   int         NOT NULL,
    output_tokens  int         NOT NULL,
    CHECK ((kind = 'POST' AND post_id IS NOT NULL AND prep_card_id IS NULL)
        OR (kind = 'PREP_CARD' AND prep_card_id IS NOT NULL AND post_id IS NULL))
);

CREATE TABLE run_step (
    run_id   text NOT NULL REFERENCES run (id),
    seq      int  NOT NULL,
    step     text NOT NULL CHECK (step IN ('TYPE', 'CANDIDATES', 'GROUPING', 'ISSUE_UPDATE', 'IMPACT',
                                          'READ_NOTE', 'FIND_ISSUES', 'PICK_BASIS', 'BUILD_CARD')),
    status   text NOT NULL CHECK (status IN ('DONE', 'FAILED', 'SKIPPED')),
    summary  text NOT NULL,
    gap_ms   int  NOT NULL,
    PRIMARY KEY (run_id, seq)
);

-- ===== 4 방문자 상태 =====

CREATE TABLE visitor_replay (
    visitor_id  text        NOT NULL REFERENCES visitor (id),
    post_id     text        NOT NULL REFERENCES post (id),
    applied_at  timestamptz NOT NULL,
    PRIMARY KEY (visitor_id, post_id)
);

CREATE TABLE visitor_post_move (
    id             bigserial PRIMARY KEY,
    visitor_id     text        NOT NULL REFERENCES visitor (id),
    post_id        text        NOT NULL REFERENCES post (id),
    from_issue_id  text        REFERENCES issue (id),
    to_issue_id    text        REFERENCES issue (id),
    to_state       text        NOT NULL CHECK (to_state IN ('ISSUE', 'OTHER')),
    moved_at       timestamptz NOT NULL
);
CREATE INDEX idx_visitor_post_move_visitor_post ON visitor_post_move (visitor_id, post_id);

CREATE TABLE visitor_release_note (
    visitor_id       text        NOT NULL REFERENCES visitor (id),
    update_id        text        NOT NULL REFERENCES app_update (id),
    release_note_id  text        NOT NULL REFERENCES release_note (id),
    registered_at    timestamptz NOT NULL,
    PRIMARY KEY (visitor_id, update_id)
);

CREATE TABLE approval_record (
    id                  bigserial PRIMARY KEY,
    visitor_id          text        NOT NULL REFERENCES visitor (id),
    target_type         text        NOT NULL CHECK (target_type IN ('DRAFT', 'PREP_ITEM')),
    draft_id            text        REFERENCES draft (id),
    prep_card_item_id   text        REFERENCES prep_card_item (id),
    action              text        NOT NULL CHECK (action IN ('APPROVE', 'REJECT')),
    edited              boolean     NOT NULL,
    body_snapshot       jsonb       NOT NULL,
    basis_snapshot      jsonb       NOT NULL,
    counts_snapshot     jsonb,
    counts_version      text,
    reject_reason_code  text        CHECK (reject_reason_code IN
                            ('WRONG_ISSUE', 'INSUFFICIENT_EVIDENCE', 'WRONG_CONTENT', 'NOT_NEEDED', 'OTHER')),
    reject_reason_text  text,
    decided_at          timestamptz NOT NULL,
    superseded          boolean     NOT NULL,
    CHECK ((draft_id IS NOT NULL AND prep_card_item_id IS NULL)
        OR (draft_id IS NULL AND prep_card_item_id IS NOT NULL)),
    CHECK (target_type <> 'DRAFT' OR (counts_version IS NOT NULL AND counts_snapshot IS NOT NULL))
);
CREATE INDEX idx_approval_record_visitor ON approval_record (visitor_id);
CREATE UNIQUE INDEX uq_approval_active_draft ON approval_record (visitor_id, draft_id)
    WHERE superseded = false AND draft_id IS NOT NULL;
CREATE UNIQUE INDEX uq_approval_active_prep_item ON approval_record (visitor_id, prep_card_item_id)
    WHERE superseded = false AND prep_card_item_id IS NOT NULL;

CREATE TABLE visitor_resolution (
    visitor_id    text        NOT NULL REFERENCES visitor (id),
    issue_id      text        NOT NULL REFERENCES issue (id),
    memo          text,
    resolved_at   timestamptz NOT NULL,
    cancelled_at  timestamptz,
    PRIMARY KEY (visitor_id, issue_id)
);
