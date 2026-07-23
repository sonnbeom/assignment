package com.example.assignment.order.service;

import com.example.assignment.order.mapper.OrderLine;
import com.example.assignment.order.mapper.OrderMapper;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class OrderService {

	private final OrderMapper orderMapper;

	public OrderService(OrderMapper orderMapper) {
		this.orderMapper = orderMapper;
	}

	public List<OrderLine> createOrder(String rawXml) {
		return orderMapper.map(rawXml);
	}
}
