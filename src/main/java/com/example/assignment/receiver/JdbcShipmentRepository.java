package com.example.assignment.receiver;

import com.example.assignment.domain.Shipment;
import com.example.assignment.exception.OrderPersistenceException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
@RequiredArgsConstructor
public class JdbcShipmentRepository implements ShipmentRepository {

	private static final String INSERT_SHIPMENT_SQL = """
			INSERT INTO SHIPMENT_TB (SHIPMENT_ID, APPLICANT_KEY, ORDER_ID, ITEM_ID, ADDRESS)
			VALUES (?, ?, ?, ?, ?)
			""";

	private static final String CONFIRM_ORDER_SQL = """
			UPDATE ORDER_TB
			SET STATUS = 'Y'
			WHERE APPLICANT_KEY = ?
			AND ORDER_ID = ?
			""";

	private final JdbcTemplate jdbcTemplate;

	// 주문 1건 = 트랜잭션 1개. SHIPMENT_TB엔 ORDER_ID 기준 유니크 제약이 없어서
	// INSERT와 UPDATE를 하나로 묶어야 "적재는 됐는데 STATUS는 안 바뀐" 반쪽 상태를 막을 수 있다.
	@Override
	@Transactional
	public void saveAndConfirmOrder(Shipment shipment) {
		try {
			jdbcTemplate.update(
					INSERT_SHIPMENT_SQL,
					shipment.shipmentId(),
					shipment.applicantKey(),
					shipment.orderId(),
					shipment.itemId(),
					shipment.address());

			int updatedRows = jdbcTemplate.update(CONFIRM_ORDER_SQL, shipment.applicantKey(), shipment.orderId());
			if (updatedRows != 1) {
				throw new OrderPersistenceException(
						"ORDER_TB STATUS 갱신 결과가 예상과 다릅니다 (ORDER_ID=" + shipment.orderId() + ", 갱신 " + updatedRows + "건).",
						List.of(shipment.orderId()), null);
			}
		} catch (DataAccessException e) {
			throw new OrderPersistenceException(
					"SHIPMENT_TB 적재 중 오류가 발생했습니다 (ORDER_ID=" + shipment.orderId() + ").",
					List.of(shipment.orderId()), e);
		}
	}
}
