package com.example.assignment.mapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.assignment.domain.Order;
import com.example.assignment.exception.OrderXmlValidationException;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderMapperImplTest {

	private static final String APPLICANT_KEY = "TESTKEY";

	private OrderIdGenerator orderIdGenerator;
	private OrderMapperImpl mapper;

	@BeforeEach
	void setUp() {
		orderIdGenerator = mock(OrderIdGenerator.class);
		when(orderIdGenerator.generate()).thenReturn("A001", "A002", "A003", "A004", "A005", "A006");
		mapper = new OrderMapperImpl(orderIdGenerator, APPLICANT_KEY);
	}

	@Test
	void 정상_케이스_HEADER와_매칭ITEM이_유효하면_주문으로_변환된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).hasSize(1);
		assertThat(result.excludedItems()).isEmpty();

		Order order = result.orders().get(0);
		assertThat(order.getOrderId()).isEqualTo("A001");
		assertThat(order.getApplicantKey()).isEqualTo(APPLICANT_KEY);
		assertThat(order.getUserId()).isEqualTo("USER1");
		assertThat(order.getItemId()).isEqualTo("ITEM1");
		assertThat(order.getName()).isEqualTo("홍길동");
		assertThat(order.getAddress()).isEqualTo("서울특별시 금천구");
		assertThat(order.getItemName()).isEqualTo("청바지");
		assertThat(order.getPrice()).isEqualTo("21000");
	}

	@Test
	void 고아_ITEM은_그_ITEM만_배제된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER2</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).isEmpty();
		assertThat(result.excludedItems()).hasSize(1);

		MappingExclusion exclusion = result.excludedItems().get(0);
		assertThat(exclusion.userId()).isEqualTo("USER2");
		assertThat(exclusion.itemId()).isEqualTo("ITEM1");
		assertThat(exclusion.reason()).isEqualTo(MappingExclusionReason.ORPHAN_ITEM);
	}

	@Test
	void 헤더_중복이면_그룹_전체가_배제된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동2</NAME>
					<ADDRESS>서울특별시 구로구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM2</ITEM_ID>
					<ITEM_NAME>티셔츠</ITEM_NAME>
					<PRICE>15800</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).isEmpty();
		assertThat(result.excludedItems()).hasSize(2);
		for (MappingExclusion exclusion : result.excludedItems()) {
			assertThat(exclusion.reason()).isEqualTo(MappingExclusionReason.DUPLICATE_HEADER);
		}
	}

	@Test
	void HEADER_필드_부실이면_그룹_전체가_배제된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME></NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM2</ITEM_ID>
					<ITEM_NAME>티셔츠</ITEM_NAME>
					<PRICE>15800</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).isEmpty();
		assertThat(result.excludedItems()).hasSize(2);
		for (MappingExclusion exclusion : result.excludedItems()) {
			assertThat(exclusion.reason()).isEqualTo(MappingExclusionReason.INVALID_HEADER_FIELD);
		}
	}

	@Test
	void HEADER에_NAME만_없으면_메시지에_NAME만_명시된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME></NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.excludedItems()).hasSize(1);
		MappingExclusion exclusion = result.excludedItems().get(0);
		assertThat(exclusion.message()).contains("필드(NAME)");
		assertThat(exclusion.message()).doesNotContain("ADDRESS");
	}

	@Test
	void HEADER에_ADDRESS만_없으면_메시지에_ADDRESS만_명시된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS></ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.excludedItems()).hasSize(1);
		MappingExclusion exclusion = result.excludedItems().get(0);
		assertThat(exclusion.message()).contains("필드(ADDRESS)");
		assertThat(exclusion.message()).doesNotContain("NAME)");
	}

	@Test
	void ITEM_필드_부실이면_정상ITEM을_포함해_그룹_전체가_배제된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME></ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM2</ITEM_ID>
					<ITEM_NAME>티셔츠</ITEM_NAME>
					<PRICE>15800</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).isEmpty();
		assertThat(result.excludedItems()).hasSize(2);
		for (MappingExclusion exclusion : result.excludedItems()) {
			assertThat(exclusion.reason()).isEqualTo(MappingExclusionReason.INVALID_ITEM_FIELD);
		}
	}

	@Test
	void ITEM_필드가_멀쩡해도_같은_그룹의_다른_ITEM_때문에_배제되면_연좌_메시지를_받는다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME></ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM2</ITEM_ID>
					<ITEM_NAME>티셔츠</ITEM_NAME>
					<PRICE>15800</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.excludedItems()).hasSize(2);
		MappingExclusion violator = null;
		MappingExclusion bystander = null;
		for (MappingExclusion exclusion : result.excludedItems()) {
			if (exclusion.itemId().equals("ITEM1")) {
				violator = exclusion;
			}
			if (exclusion.itemId().equals("ITEM2")) {
				bystander = exclusion;
			}
		}

		assertThat(violator.message()).contains("필드(ITEM_NAME)");
		assertThat(bystander.message()).contains("다른 ITEM의 필수 필드 누락으로");
	}

	@Test
	void PRICE_형식_위반_4종은_모두_배제된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<HEADER>
					<USER_ID>USER2</USER_ID>
					<NAME>유관순</NAME>
					<ADDRESS>서울특별시 구로구</ADDRESS>
				</HEADER>
				<HEADER>
					<USER_ID>USER3</USER_ID>
					<NAME>안중근</NAME>
					<ADDRESS>서울특별시 강남구</ADDRESS>
				</HEADER>
				<HEADER>
					<USER_ID>USER4</USER_ID>
					<NAME>윤봉길</NAME>
					<ADDRESS>서울특별시 서초구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>021000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER2</USER_ID>
					<ITEM_ID>ITEM2</ITEM_ID>
					<ITEM_NAME>티셔츠</ITEM_NAME>
					<PRICE>21000.5</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER3</USER_ID>
					<ITEM_ID>ITEM3</ITEM_ID>
					<ITEM_NAME>운동화</ITEM_NAME>
					<PRICE>-21000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER4</USER_ID>
					<ITEM_ID>ITEM4</ITEM_ID>
					<ITEM_NAME>모자</ITEM_NAME>
					<PRICE>이만원</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).isEmpty();
		assertThat(result.excludedItems()).hasSize(4);
		for (MappingExclusion exclusion : result.excludedItems()) {
			assertThat(exclusion.reason()).isEqualTo(MappingExclusionReason.INVALID_PRICE_FORMAT);
		}
	}

	@Test
	void PRICE가_0이면_유효로_허용된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>사은품</ITEM_NAME>
					<PRICE>0</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).hasSize(1);
		assertThat(result.excludedItems()).isEmpty();
		assertThat(result.orders().get(0).getPrice()).isEqualTo("0");
	}

	@Test
	void ITEM_필드_부실과_PRICE_위반이_동시에_있으면_두_사유_모두_기록된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME></ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM2</ITEM_ID>
					<ITEM_NAME>티셔츠</ITEM_NAME>
					<PRICE>021000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).isEmpty();
		assertThat(result.excludedItems()).hasSize(4);

		boolean hasItemFieldReason = false;
		boolean hasPriceReason = false;
		for (MappingExclusion exclusion : result.excludedItems()) {
			if (exclusion.reason() == MappingExclusionReason.INVALID_ITEM_FIELD) {
				hasItemFieldReason = true;
			}
			if (exclusion.reason() == MappingExclusionReason.INVALID_PRICE_FORMAT) {
				hasPriceReason = true;
			}
		}
		assertThat(hasItemFieldReason).isTrue();
		assertThat(hasPriceReason).isTrue();
	}

	@Test
	void 그룹_내_ITEM_ID_중복은_허용된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).hasSize(2);
		assertThat(result.excludedItems()).isEmpty();
	}

	@Test
	void ITEM_없는_HEADER는_배제_아니고_다른_그룹은_정상_처리된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<HEADER>
					<USER_ID>USER2</USER_ID>
					<NAME>유관순</NAME>
					<ADDRESS>서울특별시 구로구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).hasSize(1);
		assertThat(result.excludedItems()).isEmpty();
	}

	@Test
	void 모든_그룹이_배제돼도_예외없이_빈_orders를_정상_반환한다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME></NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		OrderMappingResult result = mapper.map(xml);

		assertThat(result.orders()).isEmpty();
		assertThat(result.excludedItems()).hasSize(1);
	}

	@Test
	void XML_파싱이_불가능하면_예외를_던진다() {
		String brokenXml = "<HEADER><USER_ID>USER1</USER_ID>";

		assertThatThrownBy(() -> mapper.map(brokenXml)).isInstanceOf(OrderXmlValidationException.class);
	}

	@Test
	void HEADER가_0건이면_예외를_던진다() {
		String xml = """
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		assertThatThrownBy(() -> mapper.map(xml))
				.isInstanceOf(OrderXmlValidationException.class)
				.hasMessage("HEADER가 최소 1건 이상 필요합니다.");
	}

	@Test
	void ITEM이_0건이면_예외를_던진다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				""";

		assertThatThrownBy(() -> mapper.map(xml))
				.isInstanceOf(OrderXmlValidationException.class)
				.hasMessage("ITEM이 최소 1건 이상 필요합니다.");
	}

	@Test
	void 배제된_그룹은_ORDER_ID를_채번하지_않는다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동2</NAME>
					<ADDRESS>서울특별시 구로구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		mapper.map(xml);

		verify(orderIdGenerator, never()).generate();
	}

	@Test
	void 유효한_그룹만_정확히_채번된다() {
		String xml = """
				<HEADER>
					<USER_ID>USER1</USER_ID>
					<NAME>홍길동</NAME>
					<ADDRESS>서울특별시 금천구</ADDRESS>
				</HEADER>
				<ITEM>
					<USER_ID>USER1</USER_ID>
					<ITEM_ID>ITEM1</ITEM_ID>
					<ITEM_NAME>청바지</ITEM_NAME>
					<PRICE>21000</PRICE>
				</ITEM>
				""";

		mapper.map(xml);

		verify(orderIdGenerator, times(1)).generate();
	}
}
