package com.example.assignment.monitoring;

import org.slf4j.MDC;

public final class TraceIdContext {

	public static final String MDC_KEY = "traceId";

	private TraceIdContext() {
	}

	public static String current() {
		return MDC.get(MDC_KEY);
	}
}
