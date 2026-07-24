package com.example.assignment.service;

import com.example.assignment.domain.Order;
import com.example.assignment.dto.ExcludedItemResponse;
import com.example.assignment.dto.OrderSuccessResponse;
import com.example.assignment.exception.OrderFtpTransferException;
import com.example.assignment.mapper.MappingExclusion;
import com.example.assignment.mapper.OrderMapper;
import com.example.assignment.mapper.OrderMappingResult;
import com.example.assignment.monitoring.RequestMonitor;
import com.example.assignment.monitoring.RequestTimer;
import com.example.assignment.monitoring.TraceIdContext;
import com.example.assignment.receiver.FtpReceiver;
import com.example.assignment.receiver.OrderRepository;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * docs/order_seq.MD 흐름 구현체.
 * 이 클래스에는 @Transactional을 붙이지 않는다 — insertAll과 confirmSent는
 * JdbcOrderRepository 안에서 각각 별도 트랜잭션으로 커밋되어야 하고, 그 사이 FTP 전송은
 * DB 트랜잭션에 참여할 수 없다(STATUS NULL→N 2단계 쓰기가 설계의 핵심).
 */
@Service
public class OrderServiceImpl implements OrderService {

	private static final String SUCCESS_MESSAGE = "주문 처리가 완료되었습니다.";
	private static final String EMPTY_ORDERS_MESSAGE =
			"유효한 주문 데이터가 없어 DB 적재 및 FTP 전송 없이 처리를 종료했습니다.";

	private final OrderMapper orderMapper;
	private final OrderRepository orderRepository;
	private final FtpReceiver ftpReceiver;
	private final RequestMonitor requestMonitor;
	private final int connectTimeoutMs;
	private final int dataTimeoutMs;
	private final int retryTimeoutMs;
	private final int retryCount;

	public OrderServiceImpl(
			OrderMapper orderMapper,
			OrderRepository orderRepository,
			FtpReceiver ftpReceiver,
			RequestMonitor requestMonitor,
			@Value("${app.ftp.connect-timeout-ms}") int connectTimeoutMs,
			@Value("${app.ftp.data-timeout-ms}") int dataTimeoutMs,
			@Value("${app.ftp.retry-timeout-ms}") int retryTimeoutMs,
			@Value("${app.ftp.retry-count}") int retryCount) {
		this.orderMapper = orderMapper;
		this.orderRepository = orderRepository;
		this.ftpReceiver = ftpReceiver;
		this.requestMonitor = requestMonitor;
		this.connectTimeoutMs = connectTimeoutMs;
		this.dataTimeoutMs = dataTimeoutMs;
		this.retryTimeoutMs = retryTimeoutMs;
		this.retryCount = retryCount;
	}

	@Override
	public OrderSuccessResponse processOrder(String rawXml) {
		OrderMappingResult mappingResult = orderMapper.map(rawXml);
		List<Order> orders = mappingResult.orders();

		if (orders.isEmpty()) {
			List<String> emptyOrderIds = Collections.emptyList();
			requestMonitor.recordSuccess(emptyOrderIds, RequestTimer.elapsedMs());
			return buildResponse(EMPTY_ORDERS_MESSAGE, emptyOrderIds, mappingResult.excludedItems());
		}

		// ① ORDER_TB INSERT (STATUS=NULL). 실패 시 OrderPersistenceException 그대로 전파.
		orderRepository.insertAll(orders);

		// ② FTP 1차 시도 + ③ 재시도. 전부 실패하면 OrderFtpTransferException 그대로 전파.
		sendToFtpWithRetry(orders);

		// FTP 성공 후에만 도달. UPDATE STATUS='N'. 실패 시 OrderPersistenceException 그대로 전파.
		orderRepository.confirmSent(orders);

		List<String> orderIds = Order.idsOf(orders);
		requestMonitor.recordSuccess(orderIds, RequestTimer.elapsedMs());
		return buildResponse(SUCCESS_MESSAGE, orderIds, mappingResult.excludedItems());
	}

	private void sendToFtpWithRetry(List<Order> orders) {
		try {
			ftpReceiver.send(orders, connectTimeoutMs, dataTimeoutMs);
			return;
		} catch (OrderFtpTransferException firstFailure) {
			OrderFtpTransferException lastFailure = firstFailure;
			for (int attempt = 1; attempt <= retryCount; attempt++) {
				try {
					ftpReceiver.send(orders, retryTimeoutMs, retryTimeoutMs);
					return;
				} catch (OrderFtpTransferException retryFailure) {
					lastFailure = retryFailure;
				}
			}
			throw buildFinalFtpFailure(orders, lastFailure);
		}
	}

	private OrderFtpTransferException buildFinalFtpFailure(
			List<Order> orders, OrderFtpTransferException lastFailure) {
		List<String> orderIds = Order.idsOf(orders);
		StringBuilder orderIdList = new StringBuilder();
		for (int i = 0; i < orderIds.size(); i++) {
			if (i > 0) {
				orderIdList.append(", ");
			}
			orderIdList.append(orderIds.get(i));
		}
		String message = "ORDER_ID=" + orderIdList + " 영수증 실패, 관리 필요";
		return new OrderFtpTransferException(message, orderIds, lastFailure);
	}

	private OrderSuccessResponse buildResponse(
			String message, List<String> orderIds, List<MappingExclusion> excludedItems) {
		List<ExcludedItemResponse> excludedItemResponses = new ArrayList<>();
		for (MappingExclusion exclusion : excludedItems) {
			excludedItemResponses.add(new ExcludedItemResponse(
					exclusion.userId(), exclusion.itemId(), exclusion.reason().name(), exclusion.message()));
		}
		String traceId = TraceIdContext.current();
		return new OrderSuccessResponse(message, traceId, orderIds, excludedItemResponses);
	}
}
