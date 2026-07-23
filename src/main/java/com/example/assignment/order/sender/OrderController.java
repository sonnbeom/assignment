package com.example.assignment.order.sender;

import com.example.assignment.order.mapper.OrderLine;
import com.example.assignment.order.service.OrderService;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OrderController {

	private final OrderService orderService;

	public OrderController(OrderService orderService) {
		this.orderService = orderService;
	}

	@PostMapping("/api/orders")
	public ResponseEntity<List<OrderLine>> createOrder(@RequestBody String rawXml) {
		List<OrderLine> lines = orderService.createOrder(rawXml);
		return ResponseEntity.ok(lines);
	}
}
