package com.example.assignment.order.mapper;

import java.util.List;

/**
 * HEADER(1) : ITEM(N) 관계의 원본 XML을 USER_ID 기준으로 조인해
 * ORDER_TB 적재용 플랫 라인 목록으로 변환한다.
 */
public interface OrderMapper {

	List<OrderLine> map(String rawXml);
}
