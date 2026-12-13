package com.opsassistant.manual;

import com.opsassistant.common.type.Channel;
import com.opsassistant.common.type.ClauseKind;
import com.opsassistant.common.type.InfoKey;
import com.opsassistant.seed.load.SeedLoadException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 업무 매뉴얼(마크다운) 파서. 머리말 `## M-01 [REQUIRED_INFO] 기기 정보` 다음에 `대상: …`(필수), `키: …`(REQUIRED_INFO만)
 * 줄이 오고 나머지가 본문이다. 조항 ID는 `<파일 이름(.md 뺀 것)>#<번호>`.
 */
public final class ManualParser {

	public static final String NOTICE = "> 데모용 가상 데이터입니다. 실제 ENSAPIA의 기록이나 규정이 아닙니다.";

	private static final Pattern HEADING = Pattern.compile("^## (M-\\d+) \\[([A-Z_]+)] (.+)$");
	private static final String TARGETS = "대상:";
	private static final String KEY = "키:";

	private ManualParser() {
	}

	public static List<ManualClause> parse(Path file) {
		List<String> lines;
		try {
			lines = Files.readAllLines(file, StandardCharsets.UTF_8);
		} catch (IOException e) {
			throw new SeedLoadException("매뉴얼 파일을 읽지 못함: " + file.getFileName());
		}
		String fileId = file.getFileName().toString().replaceFirst("\\.md$", "");
		if (lines.isEmpty() || !stripBom(lines.get(0)).equals(NOTICE)) {
			throw new SeedLoadException("매뉴얼 " + fileId + "의 첫 줄이 가상 데이터 안내 문구가 아님");
		}
		List<ManualClause> clauses = new ArrayList<>();
		Set<String> numbers = new HashSet<>();
		int i = 1;
		while (i < lines.size()) {
			String line = lines.get(i);
			if (!line.startsWith("## ")) {
				i++;
				continue;
			}
			Matcher m = HEADING.matcher(line);
			if (!m.matches()) {
				throw new SeedLoadException("매뉴얼 " + fileId + " " + (i + 1) + "번째 줄의 조항 머리말 형식이 잘못됨");
			}
			String number = m.group(1);
			if (!numbers.add(number)) {
				throw new SeedLoadException("매뉴얼 " + fileId + "의 조항 번호 " + number + "가 겹침");
			}
			ClauseKind kind = parseEnum(ClauseKind.class, m.group(2), "종류", fileId, number);
			i++;
			List<String> channels = null;
			InfoKey key = null;
			while (i < lines.size() && (lines.get(i).startsWith(TARGETS) || lines.get(i).startsWith(KEY))) {
				String meta = lines.get(i);
				if (meta.startsWith(TARGETS)) {
					channels = new ArrayList<>();
					for (String c : meta.substring(TARGETS.length()).split(",")) {
						channels.add(parseEnum(Channel.class, c.trim(), "대상 채널", fileId, number).name());
					}
				} else {
					key = parseEnum(InfoKey.class, meta.substring(KEY.length()).trim(), "키", fileId, number);
				}
				i++;
			}
			if (channels == null) {
				throw new SeedLoadException("매뉴얼 " + fileId + "#" + number + "에 '대상:' 줄이 없음");
			}
			if (kind == ClauseKind.REQUIRED_INFO && key == null) {
				throw new SeedLoadException("매뉴얼 " + fileId + "#" + number + "(REQUIRED_INFO)에 '키:' 줄이 없음");
			}
			if (kind != ClauseKind.REQUIRED_INFO && key != null) {
				throw new SeedLoadException("매뉴얼 " + fileId + "#" + number + "는 REQUIRED_INFO가 아닌데 '키:' 줄이 있음");
			}
			StringBuilder body = new StringBuilder();
			while (i < lines.size() && !lines.get(i).startsWith("## ")) {
				body.append(lines.get(i)).append('\n');
				i++;
			}
			String text = body.toString().strip();
			if (text.isEmpty()) {
				throw new SeedLoadException("매뉴얼 " + fileId + "#" + number + "의 본문이 비어 있음");
			}
			clauses.add(new ManualClause(fileId + "#" + number, number, kind, m.group(3).strip(), text, key, channels, true));
		}
		return clauses;
	}

	private static <E extends Enum<E>> E parseEnum(Class<E> type, String value, String what, String fileId, String number) {
		try {
			return Enum.valueOf(type, value);
		} catch (IllegalArgumentException e) {
			throw new SeedLoadException("매뉴얼 " + fileId + "#" + number + "의 모르는 " + what + " 값: " + value);
		}
	}

	private static String stripBom(String s) {
		return s.startsWith("﻿") ? s.substring(1) : s;
	}
}
