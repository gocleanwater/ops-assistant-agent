package com.opsassistant.post;

import com.opsassistant.common.type.InfoKey;
import com.opsassistant.common.type.InfoStatus;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

@Entity
@Table(name = "post_info_check")
public class PostInfoCheck {

	@EmbeddedId
	private PostInfoCheckId id;

	private String clauseId;

	@Enumerated(EnumType.STRING)
	private InfoStatus status;

	protected PostInfoCheck() {
	}

	public PostInfoCheck(String postId, InfoKey infoKey, String clauseId, InfoStatus status) {
		this.id = new PostInfoCheckId(postId, infoKey);
		this.clauseId = clauseId;
		this.status = status;
	}

	public String getPostId() {
		return id.postId();
	}

	public InfoKey getInfoKey() {
		return id.infoKey();
	}

	public String getClauseId() {
		return clauseId;
	}

	public InfoStatus getStatus() {
		return status;
	}

	public PostInfoCheckId getId() {
		return id;
	}

}
