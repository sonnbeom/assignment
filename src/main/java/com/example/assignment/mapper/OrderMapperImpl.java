package com.example.assignment.mapper;

import com.example.assignment.domain.Order;
import com.example.assignment.exception.OrderXmlValidationException;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

@Component
public class OrderMapperImpl implements OrderMapper {

	private static final Logger MAPPING_ERROR_LOG = LoggerFactory.getLogger("MAPPING_ERROR");

	private static final String SYNTHETIC_ROOT_OPEN = "<ORDER_REQUEST>";
	private static final String SYNTHETIC_ROOT_CLOSE = "</ORDER_REQUEST>";
	private static final String TAG_HEADER = "HEADER";
	private static final String TAG_ITEM = "ITEM";
	private static final String TAG_USER_ID = "USER_ID";
	private static final String TAG_NAME = "NAME";
	private static final String TAG_ADDRESS = "ADDRESS";
	private static final String TAG_ITEM_ID = "ITEM_ID";
	private static final String TAG_ITEM_NAME = "ITEM_NAME";
	private static final String TAG_PRICE = "PRICE";

	// PRICE는 0 이상의 정수만 허용 (앞자리 0 불가, 소수점/음수/비숫자 불가)
	private static final Pattern PRICE_PATTERN = Pattern.compile("^(0|[1-9][0-9]*)$");

	private final OrderIdGenerator orderIdGenerator;
	private final String applicantKey;

	public OrderMapperImpl(
			OrderIdGenerator orderIdGenerator,
			@Value("${app.applicant-key}") String applicantKey) {
		this.orderIdGenerator = orderIdGenerator;
		this.applicantKey = applicantKey;
	}

	@Override
	public OrderMappingResult map(String rawXml) {
		Document document = parse(rawXml);
		Map<String, List<Element>> headerElementsByUserId = groupHeadersByUserId(document);
		Map<String, List<Element>> itemElementsByUserId = groupItemsByUserId(document);

		Map<String, Element> validHeadersByUserId = new LinkedHashMap<>();
		Map<String, MappingExclusionReason> invalidHeaderReasonByUserId = new LinkedHashMap<>();
		classifyHeaders(headerElementsByUserId, validHeadersByUserId, invalidHeaderReasonByUserId);

		logUnusedHeaders(validHeadersByUserId, itemElementsByUserId);

		List<Order> orders = new ArrayList<>();
		List<MappingExclusion> excludedItems = new ArrayList<>();
		for (Map.Entry<String, List<Element>> entry : itemElementsByUserId.entrySet()) {
			String userId = entry.getKey();
			List<Element> items = entry.getValue();
			processItemGroup(userId, items, validHeadersByUserId, invalidHeaderReasonByUserId, orders, excludedItems);
		}

		return new OrderMappingResult(orders, excludedItems);
	}

	private Document parse(String rawXml) {
		try {
			// docs/mail.MD 확인: 실제 요청 XML은 감싸는 루트 태그 없이 HEADER/ITEM이 나열만 되어 있어
			// (유효하지 않은 XML) synthetic 루트로 감싼 뒤 파싱한다.
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			DocumentBuilder builder = factory.newDocumentBuilder();
			String wrapped = SYNTHETIC_ROOT_OPEN + rawXml + SYNTHETIC_ROOT_CLOSE;
			return builder.parse(new InputSource(new StringReader(wrapped)));
		} catch (ParserConfigurationException | SAXException | IOException e) {
			throw new OrderXmlValidationException("주문 요청 XML을 파싱할 수 없습니다.", e);
		}
	}

	private Map<String, List<Element>> groupHeadersByUserId(Document document) {
		NodeList headerNodes = document.getElementsByTagName(TAG_HEADER);
		if (headerNodes.getLength() == 0) {
			throw new OrderXmlValidationException("HEADER가 최소 1건 이상 필요합니다.");
		}
		Map<String, List<Element>> grouped = new LinkedHashMap<>();
		for (int i = 0; i < headerNodes.getLength(); i++) {
			Element header = (Element) headerNodes.item(i);
			String userId = textOf(header, TAG_USER_ID);
			addToGroup(grouped, userId, header);
		}
		return grouped;
	}

	private Map<String, List<Element>> groupItemsByUserId(Document document) {
		NodeList itemNodes = document.getElementsByTagName(TAG_ITEM);
		if (itemNodes.getLength() == 0) {
			throw new OrderXmlValidationException("ITEM이 최소 1건 이상 필요합니다.");
		}
		Map<String, List<Element>> grouped = new LinkedHashMap<>();
		for (int i = 0; i < itemNodes.getLength(); i++) {
			Element item = (Element) itemNodes.item(i);
			String userId = textOf(item, TAG_USER_ID);
			addToGroup(grouped, userId, item);
		}
		return grouped;
	}

	private void addToGroup(Map<String, List<Element>> grouped, String userId, Element element) {
		List<Element> group = grouped.get(userId);
		if (group == null) {
			group = new ArrayList<>();
			grouped.put(userId, group);
		}
		group.add(element);
	}

	private void classifyHeaders(
			Map<String, List<Element>> headerElementsByUserId,
			Map<String, Element> validHeadersByUserId,
			Map<String, MappingExclusionReason> invalidHeaderReasonByUserId) {
		for (Map.Entry<String, List<Element>> entry : headerElementsByUserId.entrySet()) {
			String userId = entry.getKey();
			List<Element> headers = entry.getValue();
			if (headers.size() > 1) {
				invalidHeaderReasonByUserId.put(userId, MappingExclusionReason.DUPLICATE_HEADER);
				continue;
			}
			Element header = headers.get(0);
			String name = textOf(header, TAG_NAME);
			String address = textOf(header, TAG_ADDRESS);
			if (name.isBlank() || address.isBlank()) {
				invalidHeaderReasonByUserId.put(userId, MappingExclusionReason.INVALID_HEADER_FIELD);
				continue;
			}
			validHeadersByUserId.put(userId, header);
		}
	}

	private void logUnusedHeaders(
			Map<String, Element> validHeadersByUserId, Map<String, List<Element>> itemElementsByUserId) {
		for (Map.Entry<String, Element> entry : validHeadersByUserId.entrySet()) {
			String userId = entry.getKey();
			if (!itemElementsByUserId.containsKey(userId)) {
				MAPPING_ERROR_LOG.warn("미사용 HEADER: userId={}에 대응하는 ITEM이 없습니다.", userId);
			}
		}
	}

	private void processItemGroup(
			String userId,
			List<Element> items,
			Map<String, Element> validHeadersByUserId,
			Map<String, MappingExclusionReason> invalidHeaderReasonByUserId,
			List<Order> orders,
			List<MappingExclusion> excludedItems) {

		MappingExclusionReason invalidHeaderReason = invalidHeaderReasonByUserId.get(userId);
		if (invalidHeaderReason != null) {
			excludeAll(userId, items, invalidHeaderReason, excludedItems);
			return;
		}

		Element header = validHeadersByUserId.get(userId);
		if (header == null) {
			excludeAll(userId, items, MappingExclusionReason.ORPHAN_ITEM, excludedItems);
			return;
		}

		List<MappingExclusionReason> itemReasons = validateItems(items);
		if (!itemReasons.isEmpty()) {
			for (MappingExclusionReason reason : itemReasons) {
				excludeAll(userId, items, reason, excludedItems);
			}
			return;
		}

		for (Element item : items) {
			orders.add(toOrder(userId, item, header));
		}
	}

	// 그룹 내 ITEM 필드 부실과 PRICE 형식 위반은 서로 독립적으로 검사한다.
	// 둘 다 위반이면 두 사유 모두 반환해서, 각 사유마다 그룹 전체를 배제하는 배제 레코드를 남긴다.
	private List<MappingExclusionReason> validateItems(List<Element> items) {
		boolean hasItemFieldViolation = false;
		boolean hasPriceViolation = false;
		for (Element item : items) {
			String itemId = textOf(item, TAG_ITEM_ID);
			String itemName = textOf(item, TAG_ITEM_NAME);
			if (itemId.isBlank() || itemName.isBlank()) {
				hasItemFieldViolation = true;
			}
			String price = textOf(item, TAG_PRICE);
			if (!PRICE_PATTERN.matcher(price).matches()) {
				hasPriceViolation = true;
			}
		}

		List<MappingExclusionReason> reasons = new ArrayList<>();
		if (hasItemFieldViolation) {
			reasons.add(MappingExclusionReason.INVALID_ITEM_FIELD);
		}
		if (hasPriceViolation) {
			reasons.add(MappingExclusionReason.INVALID_PRICE_FORMAT);
		}
		return reasons;
	}

	private void excludeAll(
			String userId, List<Element> items, MappingExclusionReason reason, List<MappingExclusion> excludedItems) {
		for (Element item : items) {
			String itemId = textOf(item, TAG_ITEM_ID);
			String message = buildExclusionMessage(reason, userId);
			excludedItems.add(new MappingExclusion(userId, itemId, reason, message));
			MAPPING_ERROR_LOG.warn(
					"주문 매핑 배제: userId={}, itemId={}, reason={}, message={}", userId, itemId, reason, message);
		}
	}

	private Order toOrder(String userId, Element item, Element header) {
		return new Order(
				orderIdGenerator.generate(),
				applicantKey,
				userId,
				textOf(item, TAG_ITEM_ID),
				textOf(header, TAG_NAME),
				textOf(header, TAG_ADDRESS),
				textOf(item, TAG_ITEM_NAME),
				textOf(item, TAG_PRICE));
	}

	private String buildExclusionMessage(MappingExclusionReason reason, String userId) {
		switch (reason) {
			case ORPHAN_ITEM:
				return "USER_ID=" + userId + "에 대응하는 HEADER가 없습니다.";
			case DUPLICATE_HEADER:
				return "USER_ID=" + userId + "의 HEADER가 2건 이상 중복되어 해당 그룹을 배제합니다.";
			case INVALID_HEADER_FIELD:
				return "USER_ID=" + userId + "의 HEADER에 NAME 또는 ADDRESS가 누락되어 해당 그룹을 배제합니다.";
			case INVALID_ITEM_FIELD:
				return "USER_ID=" + userId + " 그룹 내 ITEM에 ITEM_ID 또는 ITEM_NAME이 누락되어 해당 그룹을 배제합니다.";
			case INVALID_PRICE_FORMAT:
				return "USER_ID=" + userId + " 그룹 내 ITEM의 PRICE 형식이 올바르지 않아 해당 그룹을 배제합니다.";
			default:
				return "알 수 없는 배제 사유입니다.";
		}
	}

	private String textOf(Element parent, String tagName) {
		NodeList nodes = parent.getElementsByTagName(tagName);
		if (nodes.getLength() == 0) {
			return "";
		}
		String text = nodes.item(0).getTextContent();
		return text == null ? "" : text;
	}
}
