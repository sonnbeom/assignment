package com.example.assignment.mapper;

/**
 * HEADER(1) : ITEM(N) 관계의 원본 XML을 USER_ID 기준으로 조인해
 * ORDER_TB 적재용 Order 목록과 배제 항목 목록으로 변환한다.
 */
public interface OrderMapper {

	OrderMappingResult map(String rawXml);
}
