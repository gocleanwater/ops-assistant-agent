package com.opsassistant.visitor;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;
import java.util.regex.Pattern;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * 방문자 ID 해석 (API 0.1). X-Visitor-Id 헤더를 받는다. 헤더를 못 보내는 SSE 경로(GET /api/v1/runs/{runId}/events)에서만 쿼리
 * ?visitorId=를 받는다. 그 밖의 경로에서 헤더 없이 쿼리만 오면 400 VISITOR_ID_REQUIRED. 읽기(GET) 요청이면 이미 있는 방문자 행의
 * last_seen_at을 고친다({@link VisitorService#touch}).
 */
public class VisitorIdArgumentResolver implements HandlerMethodArgumentResolver {

	public static final String HEADER = "X-Visitor-Id";
	public static final String QUERY_PARAM = "visitorId";

	/** 표준 형식 8-4-4-4-12 16진수만 받는다(UUID.fromString은 부호·자리 수가 다른 값도 받는다). */
	private static final Pattern CANONICAL_UUID = Pattern
			.compile("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");
	private static final Pattern SSE_PATH = Pattern.compile("/api/v1/runs/[^/]+/events");

	private final VisitorService visitors;

	public VisitorIdArgumentResolver(VisitorService visitors) {
		this.visitors = visitors;
	}

	@Override
	public boolean supportsParameter(MethodParameter parameter) {
		return VisitorId.class.equals(parameter.getParameterType());
	}

	@Override
	public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
			NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
		String raw = webRequest.getHeader(HEADER);
		if ((raw == null || raw.isBlank()) && isSseRoute(webRequest)) {
			raw = webRequest.getParameter(QUERY_PARAM);
		}
		String id = normalize(raw);
		if (isRead(webRequest)) {
			// 읽기만 하는 방문자도 보존 기간(NFR-06) 안에 온 것으로 남긴다. 쓰기 요청은 VisitorService.lock이 고친다.
			visitors.touch(id);
		}
		return new VisitorId(id);
	}

	private static boolean isRead(NativeWebRequest webRequest) {
		HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
		return request != null && "GET".equals(request.getMethod());
	}

	static boolean isSseRoute(NativeWebRequest webRequest) {
		HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
		if (request == null || !"GET".equals(request.getMethod())) {
			return false;
		}
		String path = request.getRequestURI().substring(request.getContextPath().length());
		return SSE_PATH.matcher(path).matches();
	}

	static String normalize(String raw) {
		if (raw == null || !CANONICAL_UUID.matcher(raw).matches()) {
			throw new ApiException(ErrorCode.VISITOR_ID_REQUIRED);
		}
		return raw.toLowerCase(Locale.ROOT);
	}
}
