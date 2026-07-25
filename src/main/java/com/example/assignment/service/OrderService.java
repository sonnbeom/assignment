package com.example.assignment.service;

import com.example.assignment.dto.OrderSuccessResponse;

/**
 * 주문 요청 XML을 매핑 → ORDER_TB 적재 → FTP 전송까지 동기로 오케스트레이션한다.
 * 매핑/DB/FTP 실패는 예외로 표현되며 이 메서드는 그 예외들을 catch하지 않고 그대로 던진다 —
 * GlobalExceptionHandler가 한 곳에서 잡아 실패 응답으로 변환한다.
 */
public interface OrderService {

	OrderSuccessResponse processOrder(String rawXml);
}
