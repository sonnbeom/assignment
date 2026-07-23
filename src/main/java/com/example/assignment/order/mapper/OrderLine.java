package com.example.assignment.order.mapper;

public record OrderLine(
		String orderId,
		String applicantKey,
		String userId,
		String itemId,
		String name,
		String address,
		String itemName,
		String price) {
}
