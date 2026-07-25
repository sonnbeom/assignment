package com.example.assignment.exception;

import com.example.assignment.dto.OrderErrorResponse;
import com.example.assignment.monitoring.RequestMonitor;
import com.example.assignment.monitoring.RequestTimer;
import com.example.assignment.monitoring.TraceIdContext;
import java.util.Collections;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class GlobalExceptionHandler {

	private static final Logger MAPPING_ERROR_LOG = LoggerFactory.getLogger("MAPPING_ERROR");
	private static final Logger DB_ERROR_LOG = LoggerFactory.getLogger("DB_ERROR");
	private static final Logger FTP_ERROR_LOG = LoggerFactory.getLogger("FTP_ERROR");

	private final RequestMonitor requestMonitor;

	public GlobalExceptionHandler(RequestMonitor requestMonitor) {
		this.requestMonitor = requestMonitor;
	}

	private static final String PERSISTENCE_ORDER_IDS_DESCRIPTION =
			"ORDER_TB 적재에 실패하여 트랜잭션이 롤백되었습니다. 해당 주문은 DB에 저장되지 않았습니다.";
	private static final String FTP_ORDER_IDS_DESCRIPTION =
			"ORDER_TB에는 STATUS=NULL로 적재되었으나 FTP 전송에 실패했습니다. 해당 주문은 관리자 확인이 필요합니다.";

	@ExceptionHandler(OrderXmlValidationException.class)
	public ResponseEntity<OrderErrorResponse> handleValidation(OrderXmlValidationException e) {
		MAPPING_ERROR_LOG.warn("주문 요청 XML 검증 실패: {}", e.getMessage(), e);
		return respond(HttpStatus.BAD_REQUEST, e.getMessage(), Collections.emptyList(), null);
	}

	@ExceptionHandler(OrderPersistenceException.class)
	public ResponseEntity<OrderErrorResponse> handlePersistence(OrderPersistenceException e) {
		DB_ERROR_LOG.error("주문 DB 적재 실패: orderIds={}, message={}", e.getOrderIds(), e.getMessage(), e);
		return respond(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage(), e.getOrderIds(), PERSISTENCE_ORDER_IDS_DESCRIPTION);
	}

	@ExceptionHandler(OrderFtpTransferException.class)
	public ResponseEntity<OrderErrorResponse> handleFtp(OrderFtpTransferException e) {
		FTP_ERROR_LOG.error("주문 FTP 전송 실패: orderIds={}, message={}", e.getOrderIds(), e.getMessage(), e);
		return respond(HttpStatus.INTERNAL_SERVER_ERROR, e.getMessage(), e.getOrderIds(), FTP_ORDER_IDS_DESCRIPTION);
	}

	private ResponseEntity<OrderErrorResponse> respond(
			HttpStatus status, String message, List<String> orderIds, String orderIdsDescription) {
		requestMonitor.recordFailure(message, orderIds, RequestTimer.elapsedMs());
		String traceId = TraceIdContext.current();
		return ResponseEntity.status(status)
				.body(new OrderErrorResponse(message, traceId, orderIds, orderIdsDescription));
	}
}
