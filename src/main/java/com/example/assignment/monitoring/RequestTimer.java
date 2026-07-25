package com.example.assignment.monitoring;

/**
 * 요청 처리 소요시간(elapsedMs) 측정. TraceIdFilter가 요청 시작/종료 시점에 start()/clear()를 호출하고,
 * Service(성공 시)와 GlobalExceptionHandler(실패 시)는 elapsedMs()만 읽는다.
 */
public final class RequestTimer {

	private static final ThreadLocal<Long> START = new ThreadLocal<>();

	private RequestTimer() {
	}

	static void start() {
		START.set(System.currentTimeMillis());
	}

	static void clear() {
		START.remove();
	}

	public static long elapsedMs() {
		Long start = START.get();
		return start == null ? -1 : System.currentTimeMillis() - start;
	}
}
