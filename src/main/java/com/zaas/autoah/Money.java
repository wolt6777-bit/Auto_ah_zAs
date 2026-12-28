package com.zaas.autoah;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Kwoty w zapisie serwera: "$9.62M", "500k", "20m". Bez zależności od gry, więc ma testy. */
public final class Money {
	// po liczbie nie może stać jej dalszy ciąg ("1,000", "1 000") ani obca litera
	private static final Pattern NUMBER = Pattern.compile(
			"(\\d{1,12}(?:\\.\\d{1,3})?)(mld|k|m|b)?(?![\\p{L}\\d]|[.,]\\d|\\s\\d{3})");

	private Money() {
	}

	/** Cały tekst musi być dodatnią kwotą (pola w GUI). Zwraca -1, gdy nie jest. */
	public static long parse(String text) {
		Matcher m = NUMBER.matcher(text.trim().toLowerCase(Locale.ROOT).replace("$", "").replace(" ", ""));
		if (!m.matches()) {
			return -1;
		}
		long value = value(m);
		return value > 0 ? value : -1;
	}

	/** Kwota po etykiecie, np. "Cena:" albo "Kasa:". Zwraca -1, gdy nie da się jej pewnie odczytać. */
	public static long after(List<String> lines, String label) {
		for (String line : lines) {
			int at = line.indexOf(label);
			if (at < 0) {
				continue;
			}
			String rest = line.substring(at + label.length()).toLowerCase(Locale.ROOT).strip();
			if (rest.startsWith("$")) {
				rest = rest.substring(1).strip();
			}
			Matcher m = NUMBER.matcher(rest);
			return m.lookingAt() ? value(m) : -1;
		}
		return -1;
	}

	public static String format(long value) {
		if (value >= 1_000_000_000L) {
			return shorten(value, 1_000_000_000L) + "B";
		}
		if (value >= 1_000_000L) {
			return shorten(value, 1_000_000L) + "M";
		}
		if (value >= 1_000L) {
			return shorten(value, 1_000L) + "K";
		}
		return Long.toString(value);
	}

	private static String shorten(long value, long unit) {
		return BigDecimal.valueOf(value).divide(BigDecimal.valueOf(unit), 2, RoundingMode.DOWN)
				.stripTrailingZeros().toPlainString();
	}

	private static long value(Matcher m) {
		String suffix = m.group(2);
		long unit = suffix == null ? 1 : switch (suffix) {
			case "k" -> 1_000L;
			case "m" -> 1_000_000L;
			default -> 1_000_000_000L;
		};
		return new BigDecimal(m.group(1)).multiply(BigDecimal.valueOf(unit)).longValue();
	}
}
