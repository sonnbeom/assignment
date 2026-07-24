package com.example.assignment.exception;

public class OrderXmlValidationException extends RuntimeException {

	public OrderXmlValidationException(String message) {
		super(message);
	}

	public OrderXmlValidationException(String message, Throwable cause) {
		super(message, cause);
	}
}
