package com.example.assignment.service;

/**
 * ORDER_TB의 STATUS='N' 미전송 주문을 SHIPMENT_TB로 적재하는 배치 처리 흐름.
 * 시나리오1과 달리 응답할 HTTP 클라이언트가 없으므로, 주문 1건의 실패는
 * 예외로 위로 던지지 않고 이 안에서 잡아 로그만 남기고 나머지 주문 처리를 계속한다.
 */
public interface ShipmentService {

	void processPendingShipments();
}
