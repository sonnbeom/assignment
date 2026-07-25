package com.example.assignment.dto;

import java.util.List;

public record OrderErrorResponse(String message, String traceId, List<String> orderIds, String orderIdsDescription) {
}
