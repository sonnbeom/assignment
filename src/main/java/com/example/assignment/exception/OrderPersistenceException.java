package com.example.assignment.exception;

import java.util.List;

public class OrderPersistenceException extends RuntimeException {

	private final List<String> orderIds;

	public OrderPersistenceException(String message, List<String> orderIds, Throwable cause) {
		super(message, cause);
		this.orderIds = orderIds;
	}

	public List<String> getOrderIds() {
		return orderIds;
	}
}
