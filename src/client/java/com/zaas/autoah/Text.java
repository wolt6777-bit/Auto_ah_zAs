package com.zaas.autoah;

import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.List;

/** Czytanie nazw i opisów bez kolorów. */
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
}
