package com.example.assignment.dto;

import java.util.List;

public record OrderSuccessResponse(
		String message, String traceId, List<String> orderIds, List<ExcludedItemResponse> excludedItems) {
}
