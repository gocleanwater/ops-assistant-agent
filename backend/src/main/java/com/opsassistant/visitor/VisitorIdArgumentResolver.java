package com.opsassistant.visitor;

import com.opsassistant.common.error.ApiException;
import com.opsassistant.common.error.ErrorCode;
import java.util.Locale;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

public class VisitorIdArgumentResolver implements HandlerMethodArgumentResolver {

	public static final String HEADER = "X-Visitor-Id";
	public static final String QUERY_PARAM = "visitorId";

	@Override
	public boolean supportsParameter(MethodParameter parameter) {
		return VisitorId.class.equals(parameter.getParameterType());
	}

	@Override
	public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
			NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
		String raw = webRequest.getHeader(HEADER);
		if (raw == null || raw.isBlank()) {
			raw = webRequest.getParameter(QUERY_PARAM);
		}
		return new VisitorId(normalize(raw));
	}

	static String normalize(String raw) {
		if (raw == null || raw.length() != 36) {
			throw new ApiException(ErrorCode.VISITOR_ID_REQUIRED);
		}
		try {
			UUID.fromString(raw);
		} catch (IllegalArgumentException e) {
			throw new ApiException(ErrorCode.VISITOR_ID_REQUIRED);
		}
		return raw.toLowerCase(Locale.ROOT);
	}
}
