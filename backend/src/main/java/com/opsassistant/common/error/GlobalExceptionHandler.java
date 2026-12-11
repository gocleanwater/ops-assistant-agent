package com.opsassistant.common.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.web.servlet.NoHandlerFoundException;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

	@ExceptionHandler(ApiException.class)
	ResponseEntity<ErrorResponse> handleApi(ApiException e) {
		return respond(e.code(), e.getMessage());
	}

	/** 04-api.md 0.2: 잘못된 값, 읽을 수 없는 본문, 지원하지 않는 Content-Type은 모두 400 INVALID_REQUEST. */
	@ExceptionHandler({
			MethodArgumentTypeMismatchException.class,
			MissingServletRequestParameterException.class,
			HttpMessageNotReadableException.class,
			HttpMediaTypeNotSupportedException.class,
			BindException.class,
			HandlerMethodValidationException.class,
			HttpRequestMethodNotSupportedException.class})
	ResponseEntity<ErrorResponse> handleInvalid(Exception e) {
		return respond(ErrorCode.INVALID_REQUEST, ErrorCode.INVALID_REQUEST.defaultMessage());
	}

	@ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
	ResponseEntity<ErrorResponse> handleNotFound(Exception e) {
		return respond(ErrorCode.NOT_FOUND, ErrorCode.NOT_FOUND.defaultMessage());
	}

	@ExceptionHandler(Exception.class)
	ResponseEntity<ErrorResponse> handleOther(Exception e, HttpServletRequest request) {
		// 예외 메시지에는 본문 텍스트가 들어갈 수 있으므로 종류와 경로, 스택만 남긴다.
		Throwable safe = new StackOnlyThrowable(e.getClass().getName(), e.getStackTrace());
		log.error("처리하지 못한 예외 type={} path={}", e.getClass().getSimpleName(), request.getRequestURI(), safe);
		return respond(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.defaultMessage());
	}

	private static ResponseEntity<ErrorResponse> respond(ErrorCode code, String message) {
		return ResponseEntity.status(code.status()).body(ErrorResponse.of(code, message));
	}

	/** 메시지와 원인 없이 클래스 이름과 스택만 가진 로그용 예외. */
	private static final class StackOnlyThrowable extends Throwable {

		StackOnlyThrowable(String typeName, StackTraceElement[] stack) {
			super(typeName, null, false, true);
			setStackTrace(stack);
		}
	}
}
