package com.example.assignment.domain;

/**
 * RECRUIT.SHIPMENT_TB 한 행에 대응하는 도메인 모델 (schema/ddl.sql 참고).
 * Order와 달리 상태 변화가 없어 record로 표현한다.
 */
public record Shipment(String shipmentId, String applicantKey, String orderId, String itemId, String address) {
}
