package com.example.assignment.service;

import com.example.assignment.domain.Order;
import com.example.assignment.domain.Shipment;
import com.example.assignment.exception.OrderPersistenceException;
import com.example.assignment.mapper.ShipmentMapper;
import com.example.assignment.receiver.PendingOrderRepository;
import com.example.assignment.receiver.ShipmentRepository;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class ShipmentServiceImpl implements ShipmentService {

	private static final Logger MONITORING_LOG = LoggerFactory.getLogger("MONITORING");
	private static final Logger DB_ERROR_LOG = LoggerFactory.getLogger("DB_ERROR");

	private final PendingOrderRepository pendingOrderRepository;
	private final ShipmentMapper shipmentMapper;
	private final ShipmentRepository shipmentRepository;
	private final String applicantKey;

	public ShipmentServiceImpl(
			PendingOrderRepository pendingOrderRepository,
			ShipmentMapper shipmentMapper,
			ShipmentRepository shipmentRepository,
			@Value("${app.applicant-key}") String applicantKey) {
		this.pendingOrderRepository = pendingOrderRepository;
		this.shipmentMapper = shipmentMapper;
		this.shipmentRepository = shipmentRepository;
		this.applicantKey = applicantKey;
	}

	@Override
	public void processPendingShipments() {
		List<Order> pendingOrders = pendingOrderRepository.findPendingOrders(applicantKey);

		int successCount = 0;
		int failCount = 0;
		for (Order order : pendingOrders) {
			try {
				Shipment shipment = shipmentMapper.map(order);
				shipmentRepository.saveAndConfirmOrder(shipment);
				successCount++;
			} catch (OrderPersistenceException e) {
				DB_ERROR_LOG.error("배송 적재 실패: orderId={}, message={}", order.getOrderId(), e.getMessage(), e);
				failCount++;
			}
		}

		MONITORING_LOG.info("배치 완료: 대상 {}건, 성공 {}건, 실패 {}건", pendingOrders.size(), successCount, failCount);
	}
}
