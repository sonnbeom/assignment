package com.example.assignment.mapper;

import com.example.assignment.domain.Order;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class OrderFileFormatter {

	private static final String FIELD_DELIMITER = "^";
	private static final String FILE_NAME_PREFIX = "INSPIEN";
	private static final DateTimeFormatter FILE_TIMESTAMP_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

	private final String participantName;

	public OrderFileFormatter(@Value("${app.participant-name}") String participantName) {
		this.participantName = participantName;
	}

	public String generateFileName() {
		String timestamp = LocalDateTime.now().format(FILE_TIMESTAMP_FORMAT);
		return FILE_NAME_PREFIX + "_" + participantName + "_" + timestamp + ".txt";
	}

	public byte[] buildContent(List<Order> orders) {
		StringBuilder builder = new StringBuilder();
		for (Order order : orders) {
			builder.append(line(order)).append("\n");
		}
		return builder.toString().getBytes(StandardCharsets.UTF_8);
	}

	private String line(Order order) {
		return order.getOrderId() + FIELD_DELIMITER
				+ order.getUserId() + FIELD_DELIMITER
				+ order.getItemId() + FIELD_DELIMITER
				+ order.getApplicantKey() + FIELD_DELIMITER
				+ order.getName() + FIELD_DELIMITER
				+ order.getAddress() + FIELD_DELIMITER
				+ order.getItemName() + FIELD_DELIMITER
				+ order.getPrice();
	}
}
