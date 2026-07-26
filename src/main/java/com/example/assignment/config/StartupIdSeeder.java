package com.example.assignment.config;

import com.example.assignment.mapper.SequentialOrderIdGenerator;
import com.example.assignment.mapper.SequentialShipmentIdGenerator;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 앱 기동 시 DB에 이미 있는 최댓값 ID를 조회해 채번기 시작값을 이어 붙인다.
 * 재시작마다 A001부터 다시 채번되어 기존 데이터와 충돌하는 걸 막기 위함
 * (원격 DB 계정은 DELETE 권한이 없어 데이터를 지우고 재시작할 수 없음).
 * 시퀀스형 채번기 구현 자체에 종속된 부팅 작업이라 인터페이스가 아니라
 * 구체 클래스에 직접 의존한다(다른 채번 전략엔 필요 없는 동작이라 인터페이스엔 안 넣음).
 */
@Component
public class StartupIdSeeder implements ApplicationRunner {

	private static final String MAX_ORDER_ID_SQL = "SELECT MAX(ORDER_ID) FROM ORDER_TB WHERE APPLICANT_KEY = ?";
	private static final String MAX_SHIPMENT_ID_SQL =
			"SELECT MAX(SHIPMENT_ID) FROM SHIPMENT_TB WHERE APPLICANT_KEY = ?";

	private final JdbcTemplate jdbcTemplate;
	private final SequentialOrderIdGenerator orderIdGenerator;
	private final SequentialShipmentIdGenerator shipmentIdGenerator;
	private final String applicantKey;

	public StartupIdSeeder(
			JdbcTemplate jdbcTemplate,
			SequentialOrderIdGenerator orderIdGenerator,
			SequentialShipmentIdGenerator shipmentIdGenerator,
			@Value("${app.applicant-key}") String applicantKey) {
		this.jdbcTemplate = jdbcTemplate;
		this.orderIdGenerator = orderIdGenerator;
		this.shipmentIdGenerator = shipmentIdGenerator;
		this.applicantKey = applicantKey;
	}

	@Override
	public void run(ApplicationArguments args) {
		String maxOrderId = jdbcTemplate.queryForObject(MAX_ORDER_ID_SQL, String.class, applicantKey);
		orderIdGenerator.seedFrom(maxOrderId);

		String maxShipmentId = jdbcTemplate.queryForObject(MAX_SHIPMENT_ID_SQL, String.class, applicantKey);
		shipmentIdGenerator.seedFrom(maxShipmentId);
	}
}
