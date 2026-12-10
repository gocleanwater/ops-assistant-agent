package com.opsassistant.counting;

import com.opsassistant.common.type.IssueOrigin;

/** 이슈 한 건. visitorId는 origin VISITOR일 때만. */
public record IssueFact(String id, IssueOrigin origin, String visitorId, String title) {
}
