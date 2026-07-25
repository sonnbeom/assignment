package com.example.assignment.domain;

import java.util.ArrayList;
import java.util.List;
import lombok.Getter;

/**
 * RECRUIT.ORDER_TB 한 행에 대응하는 도메인 모델 (schema/ddl.sql 참고).
 * STATUS는 생성 시점엔 비어 있다가 FTP 전송 확인 후에만 바뀐다 (docs/order_seq.MD).
 */
@Getter
public class Order {

	private final String orderId;
	private final String applicantKey;
	private final String userId;
	private final String itemId;
	private final String name;
	private final String address;
	private final String itemName;
	private final String price;
	private OrderStatus status;

	public Order(
			String orderId,
			String applicantKey,
			String userId,
			String itemId,
			String name,
			String address,
			String itemName,
			String price) {
		this.orderId = orderId;
		this.applicantKey = applicantKey;
		this.userId = userId;
		this.itemId = itemId;
		this.name = name;
		this.address = address;
		this.itemName = itemName;
		this.price = price;
	}

	public void confirmSent() {
		this.status = OrderStatus.N;
	}

	public static List<String> idsOf(List<Order> orders) {
		List<String> orderIds = new ArrayList<>();
		for (Order order : orders) {
			orderIds.add(order.getOrderId());
		}
		return orderIds;
	}
}
