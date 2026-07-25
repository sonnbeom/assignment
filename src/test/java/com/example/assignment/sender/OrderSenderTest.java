package com.example.assignment.sender;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.example.assignment.dto.OrderSuccessResponse;
import com.example.assignment.exception.GlobalExceptionHandler;
import com.example.assignment.exception.OrderFtpTransferException;
import com.example.assignment.exception.OrderPersistenceException;
import com.example.assignment.exception.OrderXmlValidationException;
import com.example.assignment.monitoring.RequestMonitor;
import com.example.assignment.service.OrderService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(OrderSender.class)
@Import(GlobalExceptionHandler.class)
class OrderSenderTest {

	private static final String RAW_XML = "<HEADER></HEADER><ITEM></ITEM>";

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private OrderService orderService;

	@MockitoBean
	private RequestMonitor requestMonitor;

	@Test
	void 정상_흐름이면_200과_응답_바디를_그대로_반환한다() throws Exception {
		OrderSuccessResponse response =
				new OrderSuccessResponse("주문 처리가 완료되었습니다.", "trace-1", List.of("A001"), List.of());
		when(orderService.processOrder(RAW_XML)).thenReturn(response);

		mockMvc.perform(post("/api/orders").content(RAW_XML))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.message").value("주문 처리가 완료되었습니다."))
				.andExpect(jsonPath("$.traceId").value("trace-1"))
				.andExpect(jsonPath("$.orderIds[0]").value("A001"));

		verify(orderService).processOrder(RAW_XML);
	}

	@Test
	void 요청_바디가_가공_없이_그대로_서비스에_전달된다() throws Exception {
		OrderSuccessResponse response = new OrderSuccessResponse("주문 처리가 완료되었습니다.", "trace-1", List.of(), List.of());
		when(orderService.processOrder(eq(RAW_XML))).thenReturn(response);

		mockMvc.perform(post("/api/orders").content(RAW_XML)).andExpect(status().isOk());

		verify(orderService).processOrder(RAW_XML);
	}

	@Test
	void XML_검증_실패_예외는_400으로_변환된다() throws Exception {
		when(orderService.processOrder(RAW_XML)).thenThrow(new OrderXmlValidationException("HEADER 태그가 없습니다."));

		mockMvc.perform(post("/api/orders").content(RAW_XML))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.message").value("HEADER 태그가 없습니다."));
	}

	@Test
	void DB_적재_실패_예외는_500으로_변환된다() throws Exception {
		when(orderService.processOrder(RAW_XML))
				.thenThrow(new OrderPersistenceException("ORDER_TB 적재 중 오류가 발생했습니다.", List.of("A001"), null));

		mockMvc.perform(post("/api/orders").content(RAW_XML))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.orderIds[0]").value("A001"));
	}

	@Test
	void FTP_전송_실패_예외는_500으로_변환된다() throws Exception {
		when(orderService.processOrder(RAW_XML))
				.thenThrow(new OrderFtpTransferException("ORDER_ID=A001 영수증 실패, 관리 필요", List.of("A001"), null));

		mockMvc.perform(post("/api/orders").content(RAW_XML))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.message").value("ORDER_ID=A001 영수증 실패, 관리 필요"));
	}
}
