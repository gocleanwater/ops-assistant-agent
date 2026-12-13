package com.opsassistant.snapshot;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import org.hibernate.resource.jdbc.spi.StatementInspector;

/** Hibernate가 보내는 SQL을 모아 두는 테스트 도구. 글 본문을 읽는지 확인할 때 쓴다. */
public class SqlRecorder implements StatementInspector {

	static final List<String> SQL = new CopyOnWriteArrayList<>();

	@Override
	public String inspect(String sql) {
		SQL.add(sql);
		return sql;
	}
}
