package com.zaas.autoah;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Lista: fraza do /ah, maksymalna cena kupna i cena wystawienia. */
public final class ListScreen extends Screen {
	private static final int ROWS = 5;
	private static final int ROW_H = 24;

	private final AutoAhConfig config;
	private int page;
	private int left;
	private int top;

	public ListScreen(AutoAhConfig config) {
		super(Component.literal("Auto_ah_zAs"));
		this.config = config;
	}

	@Override
	protected void init() {
		left = width / 2 - 156;
		top = Math.max(8, height / 2 - 100);
		page = Math.max(0, Math.min(page, pages() - 1));

		for (int row = 0; row < ROWS; row++) {
			int i = page * ROWS + row;
			if (i >= config.items.size()) {
				break;
			}
			WantedItem item = config.items.get(i);
			int y = top + 32 + row * ROW_H;
			box(left + 22, y, 140, item.query, text -> item.query = text, text -> !text.isBlank());
			box(left + 168, y, 58, item.maxBuy, text -> item.maxBuy = text, text -> Text.money(text) > 0);
			box(left + 232, y, 58, item.sell, text -> item.sell = text, text -> Text.money(text) > 0);
			addRenderableWidget(Button.builder(Component.literal("X"), b -> {
				config.items.remove(item);
				rebuildWidgets();
			}).bounds(left + 294, y, 18, 18).build());
		}

		int y = top + 32 + ROWS * ROW_H + 6;
		addRenderableWidget(Button.builder(Component.literal("Dodaj z ręki"), b -> addHeld())
				.bounds(left, y, 110, 20).build());
		addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1)).bounds(left + 116, y, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1)).bounds(left + 140, y, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Gotowe"), b -> onClose())
				.bounds(left + 212, y, 100, 20).build());
	}

	private void box(int x, int y, int w, String value, Consumer<String> save, Predicate<String> valid) {
		EditBox box = new EditBox(font, x, y, w, 18, Component.empty());
		box.setMaxLength(64);
		box.setValue(value);
		box.setTextColor(valid.test(value) ? 0xFFEDEDED : 0xFFFF6666);
		box.setResponder(text -> {
			save.accept(text);
			box.setTextColor(valid.test(text) ? 0xFFEDEDED : 0xFFFF6666);
		});
		addRenderableWidget(box);
	}

	private int pages() {
		return Math.max(1, (config.items.size() + ROWS - 1) / ROWS);
	}

	private void turn(int by) {
		page += by;
		rebuildWidgets();
	}

	private void addHeld() {
		if (minecraft.player == null) {
			return;
		}
		ItemStack held = minecraft.player.getMainHandItem();
		if (!held.isEmpty()) {
			config.items.add(WantedItem.from(held));
			page = pages() - 1;
			rebuildWidgets();
		}
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		super.render(g, mouseX, mouseY, partial);
		g.drawCenteredString(font, "Auto_ah_zAs  " + (page + 1) + "/" + pages(), width / 2, top, 0xFFE24A4A);
		g.drawString(font, "Szukaj (/ah)", left + 22, top + 20, 0xFF8C93A3, false);
		g.drawString(font, "Kup max", left + 168, top + 20, 0xFF8C93A3, false);
		g.drawString(font, "Wystaw za", left + 232, top + 20, 0xFF8C93A3, false);
		for (int row = 0; row < ROWS; row++) {
			int i = page * ROWS + row;
			if (i >= config.items.size()) {
				break;
			}
			ItemStack icon = config.items.get(i).icon();
			int y = top + 33 + row * ROW_H;
			g.renderItem(icon, left, y);
			g.renderItemDecorations(font, icon, left, y);
		}
	}

	@Override
	public void removed() {
		config.save();
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
