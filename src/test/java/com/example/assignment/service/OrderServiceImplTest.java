package com.example.assignment.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.example.assignment.domain.Order;
import com.example.assignment.dto.OrderSuccessResponse;
import com.example.assignment.exception.OrderFtpTransferException;
import com.example.assignment.exception.OrderPersistenceException;
import com.example.assignment.mapper.MappingExclusion;
import com.example.assignment.mapper.MappingExclusionReason;
import com.example.assignment.mapper.OrderMapper;
import com.example.assignment.mapper.OrderMappingResult;
import com.example.assignment.monitoring.RequestMonitor;
import com.example.assignment.receiver.FtpReceiver;
import com.example.assignment.receiver.OrderRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderServiceImplTest {

	private static final String RAW_XML = "<HEADER></HEADER><ITEM></ITEM>";
	private static final int CONNECT_TIMEOUT_MS = 2000;
	private static final int DATA_TIMEOUT_MS = 3000;
	private static final int RETRY_TIMEOUT_MS = 1500;
	private static final int RETRY_COUNT = 2;

	private OrderMapper orderMapper;
	private OrderRepository orderRepository;
	private FtpReceiver ftpReceiver;
	private RequestMonitor requestMonitor;
	private OrderServiceImpl orderService;

	@BeforeEach
	void setUp() {
		orderMapper = mock(OrderMapper.class);
		orderRepository = mock(OrderRepository.class);
		ftpReceiver = mock(FtpReceiver.class);
		requestMonitor = mock(RequestMonitor.class);
		orderService = new OrderServiceImpl(
				orderMapper,
				orderRepository,
				ftpReceiver,
				requestMonitor,
				CONNECT_TIMEOUT_MS,
				DATA_TIMEOUT_MS,
				RETRY_TIMEOUT_MS,
				RETRY_COUNT);
	}

	private Order sampleOrder(String orderId) {
		return new Order(orderId, "TESTKEY", "USER1", "ITEM1", "홍길동", "서울특별시 금천구", "청바지", "21000");
	}

	@Test
	void 정상_흐름이면_성공_응답을_반환하고_recordSuccess가_호출된다() {
		Order order = sampleOrder("A001");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of());
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);

		OrderSuccessResponse response = orderService.processOrder(RAW_XML);

		assertThat(response.orderIds()).containsExactly("A001");
		assertThat(response.excludedItems()).isEmpty();
		verify(orderRepository).insertAll(List.of(order));
		verify(orderRepository).confirmSent(List.of(order));
		verify(requestMonitor).recordSuccess(eq(List.of("A001")), anyLong());
	}

	@Test
	void orders가_비어있으면_DB와_FTP를_건너뛰고_바로_성공_응답을_반환한다() {
		MappingExclusion exclusion =
				new MappingExclusion("USER2", "ITEM2", MappingExclusionReason.ORPHAN_ITEM, "대응 HEADER 없음");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(), List.of(exclusion));
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);

		OrderSuccessResponse response = orderService.processOrder(RAW_XML);

		assertThat(response.orderIds()).isEmpty();
		assertThat(response.excludedItems()).hasSize(1);
		verifyNoInteractions(orderRepository);
		verifyNoInteractions(ftpReceiver);
		verify(requestMonitor).recordSuccess(eq(List.of()), anyLong());
	}

	@Test
	void insertAll이_실패하면_예외가_그대로_전파되고_FTP는_호출되지_않는다() {
		Order order = sampleOrder("A001");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of());
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);
		doThrow(new OrderPersistenceException("ORDER_TB 적재 중 오류가 발생했습니다.", List.of("A001"), null))
				.when(orderRepository)
				.insertAll(List.of(order));

		assertThatThrownBy(() -> orderService.processOrder(RAW_XML)).isInstanceOf(OrderPersistenceException.class);

		verifyNoInteractions(ftpReceiver);
	}

	@Test
	void FTP_1차_시도가_성공하면_재시도_없이_confirmSent가_호출된다() {
		Order order = sampleOrder("A001");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of());
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);

		orderService.processOrder(RAW_XML);

		verify(ftpReceiver, times(1)).send(List.of(order), CONNECT_TIMEOUT_MS, DATA_TIMEOUT_MS);
		verify(ftpReceiver, never()).send(List.of(order), RETRY_TIMEOUT_MS, RETRY_TIMEOUT_MS);
		verify(orderRepository).confirmSent(List.of(order));
	}

	@Test
	void FTP_1차_실패후_재시도에서_성공하면_confirmSent가_호출된다() {
		Order order = sampleOrder("A001");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of());
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);
		doThrow(new OrderFtpTransferException("FTP 서버 연결에 실패했습니다.", List.of("A001"), null))
				.doNothing()
				.when(ftpReceiver)
				.send(anyList(), anyInt(), anyInt());

		orderService.processOrder(RAW_XML);

		verify(ftpReceiver, times(1)).send(List.of(order), CONNECT_TIMEOUT_MS, DATA_TIMEOUT_MS);
		verify(ftpReceiver, times(1)).send(List.of(order), RETRY_TIMEOUT_MS, RETRY_TIMEOUT_MS);
		verify(orderRepository).confirmSent(List.of(order));
	}

	@Test
	void FTP가_1차와_재시도_전부_실패하면_영수증_실패_메시지와_함께_예외가_전파되고_confirmSent는_호출되지_않는다() {
		Order order = sampleOrder("A001");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of());
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);
		doThrow(new OrderFtpTransferException("FTP 서버 연결에 실패했습니다.", List.of("A001"), null))
				.when(ftpReceiver)
				.send(anyList(), anyInt(), anyInt());

		assertThatThrownBy(() -> orderService.processOrder(RAW_XML))
				.isInstanceOf(OrderFtpTransferException.class)
				.hasMessageContaining("ORDER_ID=A001 영수증 실패, 관리 필요");

		verify(ftpReceiver, times(1)).send(List.of(order), CONNECT_TIMEOUT_MS, DATA_TIMEOUT_MS);
		verify(ftpReceiver, times(RETRY_COUNT)).send(List.of(order), RETRY_TIMEOUT_MS, RETRY_TIMEOUT_MS);
		verify(orderRepository, never()).confirmSent(anyList());
	}

	@Test
	void confirmSent가_실패하면_FTP는_성공했어도_예외가_전파되고_recordSuccess는_호출되지_않는다() {
		Order order = sampleOrder("A001");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of());
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);
		doThrow(new OrderPersistenceException("ORDER_TB STATUS 갱신 중 오류가 발생했습니다.", List.of("A001"), null))
				.when(orderRepository)
				.confirmSent(List.of(order));

		assertThatThrownBy(() -> orderService.processOrder(RAW_XML)).isInstanceOf(OrderPersistenceException.class);

		verify(requestMonitor, never()).recordSuccess(anyList(), anyLong());
	}

	@Test
	void orders와_excludedItems가_둘_다_있으면_부분_성공_메시지가_반환된다() {
		Order order = sampleOrder("A001");
		MappingExclusion exclusion =
				new MappingExclusion("USER2", "ITEM2", MappingExclusionReason.ORPHAN_ITEM, "대응 HEADER 없음");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of(exclusion));
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);

		OrderSuccessResponse response = orderService.processOrder(RAW_XML);

		assertThat(response.message()).isEqualTo("일부 주문은 정상 처리되었고, 일부는 검증에 실패하여 제외되었습니다.");
	}

	@Test
	void excludedItems가_ExcludedItemResponse로_정확히_변환된다() {
		Order order = sampleOrder("A001");
		MappingExclusion exclusion =
				new MappingExclusion("USER2", "ITEM2", MappingExclusionReason.ORPHAN_ITEM, "대응 HEADER 없음");
		OrderMappingResult mappingResult = new OrderMappingResult(List.of(order), List.of(exclusion));
		when(orderMapper.map(RAW_XML)).thenReturn(mappingResult);

		OrderSuccessResponse response = orderService.processOrder(RAW_XML);

		assertThat(response.excludedItems()).hasSize(1);
		var excludedItemResponse = response.excludedItems().get(0);
		assertThat(excludedItemResponse.userId()).isEqualTo("USER2");
		assertThat(excludedItemResponse.itemId()).isEqualTo("ITEM2");
		assertThat(excludedItemResponse.reason()).isEqualTo("ORPHAN_ITEM");
		assertThat(excludedItemResponse.message()).isEqualTo("대응 HEADER 없음");
	}
}
