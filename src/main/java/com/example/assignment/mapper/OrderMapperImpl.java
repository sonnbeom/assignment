package com.example.assignment.mapper;

import com.example.assignment.domain.Order;
import com.example.assignment.exception.OrderXmlValidationException;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.parsers.ParserConfigurationException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;

@Component
public class OrderMapperImpl implements OrderMapper {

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

	private final OrderIdGenerator orderIdGenerator;
	private final String applicantKey;

	public OrderMapperImpl(
			OrderIdGenerator orderIdGenerator,
			@Value("${app.applicant-key}") String applicantKey) {
		this.orderIdGenerator = orderIdGenerator;
		this.applicantKey = applicantKey;
	}

	@Override
	public List<Order> map(String rawXml) {
		Document document = parse(rawXml);
		Map<String, Element> headersByUserId = extractHeaders(document);
		return extractItems(document, headersByUserId);
	}

	private Document parse(String rawXml) {
		try {
			// docs/Scenario1.MD 샘플 XML은 감싸는 루트 태그 없이 HEADER/ITEM이 나열만 되어 있어
			// (유효하지 않은 XML) synthetic 루트로 감싼 뒤 파싱한다.
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			DocumentBuilder builder = factory.newDocumentBuilder();
			String wrapped = SYNTHETIC_ROOT_OPEN + rawXml + SYNTHETIC_ROOT_CLOSE;
			return builder.parse(new InputSource(new StringReader(wrapped)));
		} catch (ParserConfigurationException | SAXException | IOException e) {
			throw new OrderXmlValidationException("주문 요청 XML을 파싱할 수 없습니다.", e);
		}
	}

	private Map<String, Element> extractHeaders(Document document) {
		NodeList headerNodes = document.getElementsByTagName(TAG_HEADER);
		if (headerNodes.getLength() == 0) {
			throw new OrderXmlValidationException("HEADER가 최소 1건 이상 필요합니다.");
		}

		Map<String, Element> headersByUserId = new LinkedHashMap<>();
		for (int i = 0; i < headerNodes.getLength(); i++) {
			Element header = (Element) headerNodes.item(i);
			String userId = requireText(header, TAG_USER_ID, "HEADER.USER_ID");
			headersByUserId.put(userId, header);
		}
		return headersByUserId;
	}

	private List<Order> extractItems(Document document, Map<String, Element> headersByUserId) {
		NodeList itemNodes = document.getElementsByTagName(TAG_ITEM);
		if (itemNodes.getLength() == 0) {
			throw new OrderXmlValidationException("ITEM이 최소 1건 이상 필요합니다.");
		}

		List<Order> orders = new ArrayList<>();
		for (int i = 0; i < itemNodes.getLength(); i++) {
			Element item = (Element) itemNodes.item(i);
			orders.add(toOrder(item, headersByUserId));
		}
		return orders;
	}

	private Order toOrder(Element item, Map<String, Element> headersByUserId) {
		String userId = requireText(item, TAG_USER_ID, "ITEM.USER_ID");
		Element header = headersByUserId.get(userId);
		if (header == null) {
			throw new OrderXmlValidationException("ITEM.USER_ID=" + userId + "에 대응하는 HEADER가 없습니다.");
		}

		return new Order(
				orderIdGenerator.generate(),
				applicantKey,
				userId,
				requireText(item, TAG_ITEM_ID, "ITEM.ITEM_ID"),
				requireText(header, TAG_NAME, "HEADER.NAME"),
				requireText(header, TAG_ADDRESS, "HEADER.ADDRESS"),
				requireText(item, TAG_ITEM_NAME, "ITEM.ITEM_NAME"),
				requireText(item, TAG_PRICE, "ITEM.PRICE"));
	}

	private String requireText(Element parent, String tagName, String fieldLabel) {
		NodeList nodes = parent.getElementsByTagName(tagName);
		if (nodes.getLength() == 0 || nodes.item(0).getTextContent().isBlank()) {
			throw new OrderXmlValidationException(fieldLabel + " 값이 비어 있습니다.");
		}
		return nodes.item(0).getTextContent();
	}
}
