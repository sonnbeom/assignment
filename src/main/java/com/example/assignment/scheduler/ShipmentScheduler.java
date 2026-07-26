package com.example.assignment.scheduler;

import com.example.assignment.monitoring.TraceIdContext;
import com.example.assignment.service.ShipmentService;
import java.util.UUID;
import org.slf4j.MDC;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 5분 주기 배치 트리거. HTTP 요청이 아니라 TraceIdFilter를 안 타므로,
 * 배치 실행 1회당 traceId를 직접 발급해 MDC에 심는다.
 * 실제 처리 로직은 없음 — ShipmentService에 위임(OrderSender와 같은 얇은 진입점 원칙).
 */
@Component
public class ShipmentScheduler {

	private final ShipmentService shipmentService;

	public ShipmentScheduler(ShipmentService shipmentService) {
		this.shipmentService = shipmentService;
	}

	@Scheduled(fixedDelayString = "${app.scheduler.shipment.fixed-delay-ms}")
	public void run() {
		String traceId = UUID.randomUUID().toString();
		try {
			MDC.put(TraceIdContext.MDC_KEY, traceId);
			shipmentService.processPendingShipments();
		} finally {
			MDC.remove(TraceIdContext.MDC_KEY);
		}
	}
}
