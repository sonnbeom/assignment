package com.example.assignment.exception;

import java.util.List;

public class OrderFtpTransferException extends RuntimeException {

	private final List<String> orderIds;

	public OrderFtpTransferException(String message, List<String> orderIds, Throwable cause) {
		super(message, cause);
		this.orderIds = orderIds;
	}

	public List<String> getOrderIds() {
		return orderIds;
	}
}
