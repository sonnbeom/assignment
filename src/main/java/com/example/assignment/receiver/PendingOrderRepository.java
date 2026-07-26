package com.example.assignment.receiver;

import com.example.assignment.domain.Order;
import java.util.List;

/**
 * 시나리오2 전용 조회 인터페이스 — 시나리오1의 OrderRepository와 분리해서
 * 연계처(배치)가 추가돼도 OrderRepository/OrderService는 이 메서드의 존재를 몰라도 되게 한다.
 */
public interface PendingOrderRepository {

	List<Order> findPendingOrders(String applicantKey);
}
