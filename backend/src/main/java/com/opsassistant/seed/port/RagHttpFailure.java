package com.opsassistant.seed.port;

public final class RagHttpFailure extends PortCallException {
	private final int status;

	public RagHttpFailure(String path, int status) {
		super("RAG 호출 실패: " + path + " HTTP " + status, null);
		this.status = status;
	}

	public int status() {
		return status;
	}
}
