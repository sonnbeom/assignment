package com.example.assignment.monitoring;

import java.util.List;

public interface RequestMonitor {

	void recordSuccess(List<String> orderIds, long elapsedMs);

	void recordFailure(String reason, List<String> orderIds, long elapsedMs);
}
