package com.example.assignment.mapper;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

@Component
public class SequentialShipmentIdGenerator implements ShipmentIdGenerator {

	private static final char[] ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ".toCharArray();
	private static final int NUMBER_RANGE = 999;
	private static final int SEQUENCE_SIZE = ALPHABET.length * NUMBER_RANGE;

	private final AtomicInteger sequence = new AtomicInteger(0);

	@Override
	public String generate() {
		int seq = sequence.getAndIncrement() % SEQUENCE_SIZE;
		char letter = ALPHABET[seq / NUMBER_RANGE];
		int number = (seq % NUMBER_RANGE) + 1;
		return letter + String.format("%03d", number);
	}

	// 재시작 시 A001부터 다시 채번되어 DB에 이미 있는 값과 충돌하는 걸 막기 위해,
	// 부팅 시점에 DB의 최댓값 이후로 이어 붙인다(StartupIdSeeder가 DB 조회 후 호출).
	public void seedFrom(String maxExistingId) {
		if (maxExistingId == null || maxExistingId.isBlank()) {
			return;
		}
		char letter = maxExistingId.charAt(0);
		int number = Integer.parseInt(maxExistingId.substring(1));
		int seq = (letter - 'A') * NUMBER_RANGE + (number - 1);
		sequence.set(seq + 1);
	}
}
