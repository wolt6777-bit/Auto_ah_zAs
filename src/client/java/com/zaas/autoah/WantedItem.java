package com.zaas.autoah;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.HolderLookup;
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
	/** Model, mikstura, skin głowy i zaklęcia sklejone w jeden napis. */
	String looks;
	/** Cały przedmiot, tylko do narysowania identycznej ikony. */
	JsonElement data;
	String query = "";
	String maxBuy = "";
	String sell = "";
	String minDurability = "90";

	private transient ItemStack icon;

	public static WantedItem from(ItemStack stack, HolderLookup.Provider registries) {
		WantedItem wanted = new WantedItem();
		wanted.item = id(stack);
		wanted.name = Text.plain(stack.getHoverName());
		wanted.count = stack.getCount();
		wanted.lore = Text.lore(stack);
		wanted.looks = looks(stack);
		wanted.data = ItemStack.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), stack)
				.result().orElse(null);
		wanted.query = wanted.name;
		return wanted;
	}

	/** Czy fraza, ceny i trwałość są wpisane poprawnie. */
	public boolean ready() {
		return !query.isBlank() && Money.parse(maxBuy) > 0 && Money.parse(sell) > 0 && durability() >= 0;
	}

	int durability() {
		try {
			int value = Integer.parseInt(minDurability.trim());
			return value >= 0 && value <= 100 ? value : -1;
		} catch (NumberFormatException e) {
			return -1;
		}
	}

	/** null, gdy oferta pasuje do wzoru, a w przeciwnym razie powód odrzucenia. */
	public String mismatch(ItemStack stack) {
		if (stack.isEmpty() || !Objects.equals(item, id(stack))) {
			return "inny przedmiot";
		}
		if (stack.getCount() != count) {
			return "inna ilość (" + stack.getCount() + " zamiast " + count + ")";
		}
		if (!Objects.equals(name, Text.plain(stack.getHoverName()))) {
			return "inna nazwa";
		}
		if (!Objects.equals(looks, looks(stack))) {
			return "inny wygląd lub zaklęcia";
		}
		if (!hasLore(Text.lore(stack))) {
			return "inny opis";
		}
		if (stack.isDamageableItem()
				&& 100 * (stack.getMaxDamage() - stack.getDamageValue()) / stack.getMaxDamage() < durability()) {
			return "za mała trwałość";
		}
		return null;
	}

	/** Przedmiot w oknie potwierdzenia: opis i cena mogą tam być pominięte, ale nie mogą się kłócić. */
	boolean matchesPreview(ItemStack stack) {
		if (stack.isEmpty() || stack.getCount() != count || !Objects.equals(item, id(stack))
				|| !Objects.equals(name, Text.plain(stack.getHoverName())) || !Objects.equals(looks, looks(stack))) {
			return false;
		}
		List<String> shown = Text.lore(stack);
		return (shown.isEmpty() || hasLore(shown)) && Money.after(shown, "Cena:") <= Money.parse(maxBuy);
	}

	/** Czy wszystkie linie wzoru są po kolei w opisie (oferta ma dopisane sprzedawcę, cenę itd.). */
	private boolean hasLore(List<String> offered) {
		int next = 0;
		for (String line : offered) {
			if (next < lore.size() && lore.get(next).equals(line)) {
				next++;
			}
		}
		return next == lore.size();
	}

	ItemStack icon(HolderLookup.Provider registries) {
		if (icon == null && data != null) {
			icon = ItemStack.CODEC.parse(registries.createSerializationContext(JsonOps.INSTANCE), data)
					.result().orElse(null);
		}
		if (icon == null) {
			icon = new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item)), count);
		}
		return icon;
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

		StringBuilder skin = new StringBuilder();
		var profile = stack.get(DataComponents.PROFILE);
		if (profile != null) {
			for (var property : profile.partialProfile().properties().get("textures")) {
				skin.append(property.value());
			}
		}

		return stack.get(DataComponents.ITEM_MODEL) + "|" + stack.get(DataComponents.CUSTOM_MODEL_DATA)
				+ "|" + potionId + "|" + enchantments + "|" + skin;
	}
}
