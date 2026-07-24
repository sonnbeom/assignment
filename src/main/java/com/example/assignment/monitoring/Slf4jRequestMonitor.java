package com.example.assignment.monitoring;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class Slf4jRequestMonitor implements RequestMonitor {

	private static final Logger MONITORING_LOG = LoggerFactory.getLogger("MONITORING");

	@Override
	public void recordSuccess(List<String> orderIds, long elapsedMs) {
		MONITORING_LOG.info("SUCCESS orderIds={} elapsedMs={}", orderIds, elapsedMs);
	}

	@Override
	public void recordFailure(String reason, List<String> orderIds, long elapsedMs) {
		MONITORING_LOG.info("FAILURE reason={} orderIds={} elapsedMs={}", reason, orderIds, elapsedMs);
	}
}
