package com.opsassistant.support;

import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 테스트용 로컬 HTTP 서버(JDK HttpServer). 외부 네트워크를 쓰지 않는다. 응답을 순서대로 꺼내 주고 받은 요청을 기록한다.
 */
public class LocalHttpServer implements AutoCloseable {

	public record Recorded(String method, String path, Map<String, List<String>> headers, String body) {
		public String header(String name) {
			for (Map.Entry<String, List<String>> e : headers.entrySet()) {
				if (e.getKey() != null && e.getKey().equalsIgnoreCase(name)) {
					return e.getValue().get(0);
				}
			}
			return null;
		}
	}

	public record Reply(int status, String body, long delayMs) {
		public static Reply json(int status, String body) {
			return new Reply(status, body, 0);
		}
	}

	private final HttpServer server;
	private final Deque<Reply> replies = new ArrayDeque<>();
	private final List<Recorded> requests = new CopyOnWriteArrayList<>();

	public LocalHttpServer() {
		try {
			server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
		} catch (IOException e) {
			throw new IllegalStateException(e);
		}
		server.createContext("/", exchange -> {
			String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
			requests.add(new Recorded(exchange.getRequestMethod(), exchange.getRequestURI().getPath(),
					Map.copyOf(exchange.getRequestHeaders()), body));
			Reply reply;
			synchronized (replies) {
				reply = replies.isEmpty() ? Reply.json(500, "{\"detail\":\"no scripted reply\"}") : replies.poll();
			}
			if (reply.delayMs() > 0) {
				try {
					Thread.sleep(reply.delayMs());
				} catch (InterruptedException ignored) {
					Thread.currentThread().interrupt();
				}
			}
			byte[] bytes = reply.body().getBytes(StandardCharsets.UTF_8);
			exchange.getResponseHeaders().add("Content-Type", "application/json");
			try {
				exchange.sendResponseHeaders(reply.status(), bytes.length);
				try (OutputStream out = exchange.getResponseBody()) {
					out.write(bytes);
				}
			} catch (IOException ignored) {
				// 클라이언트가 시간 초과로 끊은 경우
			}
		});
		server.start();
	}

	public LocalHttpServer enqueue(Reply reply) {
		synchronized (replies) {
			replies.add(reply);
		}
		return this;
	}

	public LocalHttpServer enqueue(int status, String body) {
		return enqueue(Reply.json(status, body));
	}

	public String baseUrl() {
		return "http://127.0.0.1:" + server.getAddress().getPort();
	}

	public List<Recorded> requests() {
		return new ArrayList<>(requests);
	}

	@Override
	public void close() {
		server.stop(0);
	}
}
