package com.opsassistant.seed.process;

import com.opsassistant.seed.prompt.CandidateIssue;
import java.util.List;

/** 2단계 결과: 후보 이슈 목록(순서대로)과 화면용 결과 한 줄. */
public record CandidateResult(List<CandidateIssue> candidates, String line) {
}
