package com.example.assignment.sender;

import com.example.assignment.dto.OrderSuccessResponse;
import com.example.assignment.service.OrderService;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderSender {

	private final OrderService orderService;

	public OrderSender(OrderService orderService) {
		this.orderService = orderService;
	}

	@PostMapping("/api/orders")
	public ResponseEntity<OrderSuccessResponse> createOrder(@RequestBody String rawXml) {
		OrderSuccessResponse response = orderService.processOrder(rawXml);
		return ResponseEntity.ok(response);
	}
}
