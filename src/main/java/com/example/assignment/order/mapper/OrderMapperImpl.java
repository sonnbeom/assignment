package com.example.assignment.order.mapper;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import org.springframework.stereotype.Component;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

@Component
public class OrderMapperImpl implements OrderMapper {

	private static final char[] ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
	private static final int NUMBER_RANGE = 999;
	// TODO: 실제 발급받은 지원자 키로 교체 (설정값으로 빼는 것도 나중에)
	private static final String APPLICANT_KEY = "지원자키";

	private final AtomicInteger sequence = new AtomicInteger(0);

	@Override
	public List<OrderLine> map(String rawXml) {
		try {
			DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
			DocumentBuilder builder = factory.newDocumentBuilder();
			// docs/Scenario1.MD 샘플 XML은 감싸는 루트 태그 없이 HEADER/ITEM이 나열만 되어 있어
			// (유효하지 않은 XML) synthetic 루트로 감싼 뒤 파싱한다.
			String wrapped = "<ORDER_REQUEST>" + rawXml + "</ORDER_REQUEST>";
			Document document = builder.parse(new InputSource(new StringReader(wrapped)));

			Map<String, Element> headersByUserId = new HashMap<>();
			NodeList headerNodes = document.getElementsByTagName("HEADER");
			for (int i = 0; i < headerNodes.getLength(); i++) {
				Element header = (Element) headerNodes.item(i);
				headersByUserId.put(text(header, "USER_ID"), header);
			}

			List<OrderLine> lines = new ArrayList<>();
			NodeList itemNodes = document.getElementsByTagName("ITEM");
			for (int i = 0; i < itemNodes.getLength(); i++) {
				Element item = (Element) itemNodes.item(i);
				String userId = text(item, "USER_ID");
				Element header = headersByUserId.get(userId);

				lines.add(new OrderLine(
						generateOrderId(),
						APPLICANT_KEY,
						userId,
						text(item, "ITEM_ID"),
						text(header, "NAME"),
						text(header, "ADDRESS"),
						text(item, "ITEM_NAME"),
						text(item, "PRICE")));
			}
			return lines;
		} catch (Exception e) {
			throw new IllegalStateException("Failed to parse order XML", e);
		}
	}

	private String generateOrderId() {
		int seq = sequence.getAndIncrement() % (ALPHABET.length * NUMBER_RANGE);
		char letter = ALPHABET[seq / NUMBER_RANGE];
		int number = (seq % NUMBER_RANGE) + 1;
		return letter + String.format("%03d", number);
	}

	private String text(Element parent, String tagName) {
		NodeList nodes = parent.getElementsByTagName(tagName);
		return nodes.getLength() > 0 ? nodes.item(0).getTextContent() : null;
	}
}
