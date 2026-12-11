package com.opsassistant.manual;

import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.InfoKey;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.util.List;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "manual_clause")
public class ManualClause {

	@Id
	private String id;

	private String number;

	@Enumerated(EnumType.STRING)
	private ClauseKind kind;

	private String title;

	private String body;

	@Enumerated(EnumType.STRING)
	private InfoKey infoKey;

	@JdbcTypeCode(SqlTypes.ARRAY)
	private List<String> targetChannels;

	private boolean synthetic;

	protected ManualClause() {
	}

	public ManualClause(String id, String number, ClauseKind kind, String title, String body, InfoKey infoKey, List<String> targetChannels, boolean synthetic) {
		this.id = id;
		this.number = number;
		this.kind = kind;
		this.title = title;
		this.body = body;
		this.infoKey = infoKey;
		this.targetChannels = targetChannels;
		this.synthetic = synthetic;
	}

	public String getId() {
		return id;
	}

	public String getNumber() {
		return number;
	}

	public ClauseKind getKind() {
		return kind;
	}

	public String getTitle() {
		return title;
	}

	public String getBody() {
		return body;
	}

	public InfoKey getInfoKey() {
		return infoKey;
	}

	public List<String> getTargetChannels() {
		return targetChannels;
	}

	public boolean getSynthetic() {
		return synthetic;
	}

}
