package com.zaas.autoah;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Czytanie nazw, opisów i kwot. */
public final class Text {
	private Text() {
	}

	public static String plain(Component component) {
		return ChatFormatting.stripFormatting(component.getString());
	}

	public static List<String> lore(ItemStack stack) {
		ItemLore lore = stack.get(DataComponents.LORE);
		List<String> lines = new ArrayList<>();
		if (lore != null) {
			for (Component line : lore.lines()) {
				lines.add(plain(line));
			}
		}
		return lines;
	}

	/** "$9.62M", "500k" itd. Zwraca -1, gdy zapis jest niepewny (np. z przecinkiem). */
	public static long money(String text) {
		String s = text.trim().toLowerCase(Locale.ROOT).replace("$", "").replace(" ", "");
		long multiplier = 1;
		if (s.endsWith("b")) {
			multiplier = 1_000_000_000L;
		} else if (s.endsWith("m")) {
			multiplier = 1_000_000L;
		} else if (s.endsWith("k")) {
			multiplier = 1_000L;
		}
		if (multiplier > 1) {
			s = s.substring(0, s.length() - 1);
		}
		if (!s.matches("\\d{1,12}(\\.\\d{1,3})?")) {
			return -1;
		}
		return new BigDecimal(s).multiply(BigDecimal.valueOf(multiplier)).longValue();
	}

	/** Kwota po etykiecie, np. "Cena:" albo "Kasa:". */
	public static long moneyAfter(List<String> lines, String label) {
		for (String line : lines) {
			int at = line.indexOf(label);
			if (at >= 0) {
				return money(line.substring(at + label.length()));
			}
		}
		return -1;
	}
}
