package com.opsassistant.visitor;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 한 방문자의 상태를 지운다(FR-37). 지우는 곳은 방문자 표 다섯 개와 그 방문자가 만든 이슈(origin = VISITOR)뿐이고
 * 고정 데이터 표의 행은 건드리지 않는다. 방문자 행 자체는 남기고 되돌리기 횟수(reset_count)를 1 올린다.
 */
@Service
public class ResetService {

	private static final String OWN_ISSUES = "(select id from issue where origin = 'VISITOR' and visitor_id = ?)";

	private final VisitorService visitors;
	private final JdbcTemplate jdbc;

	public ResetService(VisitorService visitors, JdbcTemplate jdbc) {
		this.visitors = visitors;
		this.jdbc = jdbc;
	}

	@Transactional
	public void reset(String visitorId) {
		// 횟수를 올려 이미 열려 있던 재생 스트림이 끝에서 반영하지 않게 한다(RunStreamer).
		visitors.lock(visitorId).incrementResetCount();
		eraseState(visitorId);
	}

	/** 호출하는 쪽이 이미 방문자 행을 잠근 트랜잭션 안에서만 부른다. */
	@Transactional(propagation = Propagation.MANDATORY)
	public void eraseState(String visitorId) {
		// 방문자 이슈를 가리키는 행은 이슈보다 먼저 지운다.
		jdbc.update("delete from approval_record where visitor_id = ?", visitorId);
		jdbc.update("delete from approval_record where draft_id in (select id from draft where issue_id in "
				+ OWN_ISSUES + ")", visitorId);
		jdbc.update("delete from visitor_resolution where visitor_id = ?", visitorId);
		jdbc.update("delete from visitor_replay where visitor_id = ?", visitorId);
		jdbc.update("delete from visitor_release_note where visitor_id = ?", visitorId);
		jdbc.update("delete from visitor_post_move where visitor_id = ?", visitorId);
		jdbc.update("delete from visitor_post_move where from_issue_id in " + OWN_ISSUES
				+ " or to_issue_id in " + OWN_ISSUES, visitorId, visitorId);
		jdbc.update("delete from visitor_resolution where issue_id in " + OWN_ISSUES, visitorId);
		jdbc.update("delete from draft where issue_id in " + OWN_ISSUES, visitorId);
		jdbc.update("delete from issue_action where issue_id in " + OWN_ISSUES, visitorId);
		jdbc.update("delete from issue_impact where issue_id in " + OWN_ISSUES, visitorId);
		jdbc.update("delete from issue_membership where issue_id in " + OWN_ISSUES, visitorId);
		jdbc.update("delete from issue where origin = 'VISITOR' and visitor_id = ?", visitorId);
	}
}
