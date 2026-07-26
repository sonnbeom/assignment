package com.example.assignment.config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * 프로젝트 루트의 .env를 읽어 System property로 주입한다.
 * java.util.Properties(ISO-8859-1 고정)를 거치지 않고 UTF-8로 직접 읽어서
 * 한글 값(PARTICIPANT_NAME 등)이 깨지지 않게 한다.
 * Spring의 EnvironmentPostProcessor SPI는 Boot 4.1에서 deprecated 처리되어
 * 자동 등록 메커니즘을 신뢰할 수 없어, main()에서 직접 호출하는 방식으로 대체한다.
 */
public final class DotenvLoader {

	private static final String ENV_FILE = ".env";

	private DotenvLoader() {
	}

	public static void load() {
		Path envFile = Path.of(ENV_FILE);
		if (!Files.exists(envFile)) {
			return;
		}
		try {
			List<String> lines = Files.readAllLines(envFile, StandardCharsets.UTF_8);
			for (String line : lines) {
				String trimmed = line.trim();
				if (trimmed.isEmpty() || trimmed.startsWith("#")) {
					continue;
				}
				int separatorIndex = trimmed.indexOf('=');
				if (separatorIndex < 0) {
					continue;
				}
				String key = trimmed.substring(0, separatorIndex).trim();
				String value = trimmed.substring(separatorIndex + 1).trim();
				if (System.getProperty(key) == null && System.getenv(key) == null) {
					System.setProperty(key, value);
				}
			}
		} catch (IOException e) {
			throw new IllegalStateException(".env 파일을 읽는 중 오류가 발생했습니다.", e);
		}
	}
}
