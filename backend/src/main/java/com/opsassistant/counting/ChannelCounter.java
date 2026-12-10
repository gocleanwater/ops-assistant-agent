package com.opsassistant.counting;

import com.opsassistant.common.type.Channel;
import java.util.Collection;

/** 채널별 건수: "실제 리뷰 n건 · 가상 문의 n건". */
public final class ChannelCounter {

	private ChannelCounter() {
	}

	public static ChannelCounts of(Collection<PostFact> issuePosts) {
		int review = 0;
		int inquiry = 0;
		for (PostFact p : issuePosts) {
			if (p.channel() == Channel.REVIEW) {
				review++;
			} else if (p.channel() == Channel.INQUIRY) {
				inquiry++;
			}
		}
		return new ChannelCounts(review, inquiry);
	}
}
