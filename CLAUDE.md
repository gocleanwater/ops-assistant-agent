@AGENTS.md

## Claude 전용 메모

- 공통 규칙은 위에서 불러온 `AGENTS.md`가 기준이다. 이 파일에는 Claude에만 해당하는 내용만 적는다.
- 폴더 안에서 작업할 때는 그 폴더의 `CLAUDE.md`도 함께 따른다. `backend/`에서 Claude는 **구현 담당**이다.
- 지금은 기획 단계다. 사용자가 구현 시작을 말하기 전에는 코드 작성, 의존성 설치, 프로젝트 생성을 하지 않는다.
- 아이디어와 설계 결정은 `docs/planning/00-design.md`가 기준이다. 예전 "유저 글 한 건씩 분류·처리(A·B·C)" 구조로 되돌아가지 않는다.
- superpowers 같은 플러그인이 정한 기본 문서 위치(`docs/superpowers/specs/`, `docs/superpowers/plans/`)를 쓰지 않는다. 설계·계획 문서는 `docs/planning/` 아래에 둔다.
- 사수 체크인 메시지는 대화로만 전달하고 저장소에 파일로 남기지 않는다.
- 커밋과 PR에 Claude를 작성자, `Co-Authored-By`, "Generated with Claude Code" 문구로 넣지 않는다(AGENTS.md의 커밋 작성자 규칙).
