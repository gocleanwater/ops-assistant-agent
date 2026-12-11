package com.opsassistant.replay;

import com.opsassistant.common.type.RunKind;

/**
 * 실행 종류별 "재생 끝에서 반영하기"(API 1.6, 기능명세서 4.5). {@link RunStreamer}는 종류와 관계없이 같은 코드로 저장된 단계를 흘리고, 대상 검사와
 * 끝의 반영만 이 인터페이스에 맡긴다. 글 재생은 {@link PostRunCompletion}, 준비 카드 등록(4-5)은 다음 작업이 구현해 빈으로 등록한다.
 * 종류마다 빈은 하나다.
 */
public interface RunCompletion {

	/** 이 구현이 맡는 실행 종류. */
	RunKind kind();

	/**
	 * 공개 재생 대상인지(API 1.6, 기능명세서 4.5). false면 스트림을 열지 않고 404 NOT_FOUND로 끝낸다. 읽기만 하고 방문자 상태를 바꾸지 않는다.
	 * 글 재생: 연결된 글이 seed_role = PENDING. 준비 카드: 예정 업데이트의 준비 카드.
	 */
	boolean isPublicTarget(Run run);

	/**
	 * 마지막 단계를 보낸 뒤, run.completed를 보내기 직전에 부른다. 호출자({@link RunStreamer})가 쓰기 트랜잭션을 열고 그 방문자의 visitor 행을
	 * 잠근 뒤 부르므로, 구현은 반영 여부를 확인하고 한 번만 반영한다(이미 반영했으면 바꾸지 않고 applied=false). 돌려준 객체가 run.completed의
	 * data로 그대로 JSON 직렬화된다(글: runId·applied·affectedIssueIds·post, 준비 카드: runId·applied·prepCardId).
	 */
	Object complete(Run run, String visitorId);

	/**
	 * 스트림을 연 뒤 그 방문자가 되돌리기를 해서(FR-37) 반영하지 않을 때 {@link #complete} 대신 부른다. 같은 잠금·트랜잭션 안이다. 방문자 상태를
	 * 바꾸지 않고 applied=false인 run.completed data를 돌려준다.
	 */
	Object notApplied(Run run, String visitorId);
}
