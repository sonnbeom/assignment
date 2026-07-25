package com.example.assignment.mapper;

import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;

@Component
public class SequentialOrderIdGenerator implements OrderIdGenerator {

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
}
