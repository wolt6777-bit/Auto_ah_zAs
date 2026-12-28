package com.zaas.autoah;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/** Przedmiot z listy: wzór wyglądu plus fraza i ceny z GUI. */
public final class WantedItem {
	String item;
	String name;
	int count = 1;
	List<String> lore = new ArrayList<>();
	/** Model, custom model data, mikstura i zaklęcia sklejone w jeden napis. */
	String looks;
	String query = "";
	String maxBuy = "";
	String sell = "";

	public static WantedItem from(ItemStack stack) {
		WantedItem wanted = new WantedItem();
		wanted.item = id(stack);
		wanted.name = Text.plain(stack.getHoverName());
		wanted.count = stack.getCount();
		wanted.lore = Text.lore(stack);
		wanted.looks = looks(stack);
		wanted.query = wanted.name;
		return wanted;
	}

	/** Czy ceny i fraza są wpisane poprawnie. */
	public boolean ready() {
		return !query.isBlank() && Text.money(maxBuy) > 0 && Text.money(sell) > 0;
	}

	/**
	 * Ten sam item, ilość, nazwa i wygląd, a wszystkie linie wzoru po kolei obecne w opisie
	 * (oferta na rynku ma dopisane sprzedawcę, cenę itd.).
	 */
	public boolean matches(ItemStack stack) {
		if (stack.isEmpty() || stack.getCount() != count || !Objects.equals(item, id(stack))) {
			return false;
		}
		if (!Objects.equals(name, Text.plain(stack.getHoverName())) || !Objects.equals(looks, looks(stack))) {
			return false;
		}
		int next = 0;
		for (String line : Text.lore(stack)) {
			if (next < lore.size() && lore.get(next).equals(line)) {
				next++;
			}
		}
		return next == lore.size();
	}

	public ItemStack icon() {
		return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item)), count);
	}

	static String id(ItemStack stack) {
		return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
	}

	private static String looks(ItemStack stack) {
		List<String> enchantments = new ArrayList<>();
		var stored = stack.getEnchantments();
		for (var holder : stored.keySet()) {
			enchantments.add(holder.getRegisteredName() + ":" + stored.getLevel(holder));
		}
		Collections.sort(enchantments);

		var potion = stack.get(DataComponents.POTION_CONTENTS);
		String potionId = potion == null || potion.potion().isEmpty()
				? "" : potion.potion().get().getRegisteredName();

		return stack.get(DataComponents.ITEM_MODEL) + "|" + stack.get(DataComponents.CUSTOM_MODEL_DATA)
				+ "|" + potionId + "|" + enchantments;
	}
}
