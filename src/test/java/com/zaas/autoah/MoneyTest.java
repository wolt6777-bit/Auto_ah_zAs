package com.zaas.autoah;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MoneyTest {
	@Test
	void parsesFields() {
		assertEquals(20_000_000L, Money.parse("20m"));
		assertEquals(500_000L, Money.parse("500k"));
		assertEquals(9_620_000L, Money.parse("$9.62M"));
		assertEquals(1_500_000_000L, Money.parse("1.5mld"));
		assertEquals(-1L, Money.parse("abc"));
		assertEquals(-1L, Money.parse("0"));
		assertEquals(-1L, Money.parse("1,000"));
		assertEquals(-1L, Money.parse("20mx"));
	}

	@Test
	void readsServerLines() {
		assertEquals(1_000_000L, Money.after(List.of("filipek12121:", "  Cena: $1M"), "Cena:"));
		assertEquals(9_620_000L, Money.after(List.of("$ Kasa: $9.62M"), "Kasa:"));
		assertEquals(15_000L, Money.after(List.of("Cena za całość: $15K"), "Cena za całość:"));
		assertEquals(0L, Money.after(List.of("Kasa: $0"), "Kasa:"));
		assertEquals(-1L, Money.after(List.of("Cena: $1 000"), "Cena:"));
		assertEquals(-1L, Money.after(List.of("Cena: $1,000"), "Cena:"));
		assertEquals(-1L, Money.after(List.of("Shardy: 325"), "Kasa:"));
	}

	@Test
	void formats() {
		assertEquals("9.62M", Money.format(9_620_000L));
		assertEquals("20M", Money.format(20_000_000L));
		assertEquals("15K", Money.format(15_000L));
		assertEquals("500", Money.format(500L));
	}
}
