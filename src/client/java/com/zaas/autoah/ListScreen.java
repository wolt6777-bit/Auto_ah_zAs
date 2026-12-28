package com.zaas.autoah;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** Lista: fraza do /ah, maksymalna cena kupna, cena wystawienia i minimalna trwałość. */
public final class ListScreen extends Screen {
	private static final int ROWS = 5;
	private static final int ROW_H = 24;
	private static final int[] PAUSES = {20, 30, 40, 60};
	private static final int[] LIMITS = {0, 1, 3, 5, 10};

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
		left = width / 2 - 147;
		top = Math.max(4, height / 2 - 108);
		page = Math.max(0, Math.min(page, pages() - 1));

		for (int row = 0; row < ROWS; row++) {
			int i = page * ROWS + row;
			if (i >= config.items.size()) {
				break;
			}
			WantedItem item = config.items.get(i);
			int y = top + 32 + row * ROW_H;
			box(left + 22, y, 104, item.query, text -> item.query = text, text -> !text.isBlank());
			box(left + 130, y, 52, item.maxBuy, text -> item.maxBuy = text, text -> Money.parse(text) > 0);
			box(left + 186, y, 52, item.sell, text -> item.sell = text, text -> Money.parse(text) > 0);
			if (icon(item).isDamageableItem()) {
				box(left + 242, y, 30, item.minDurability, text -> item.minDurability = text,
						text -> text.matches("\\s*(100|\\d{1,2})\\s*"));
			}
			addRenderableWidget(Button.builder(Component.literal("X"), b -> {
				config.items.remove(item);
				rebuildWidgets();
			}).bounds(left + 276, y, 18, 18).build());
		}

		int y = top + 32 + ROWS * ROW_H + 4;
		addRenderableWidget(Button.builder(Component.literal("Dodaj z ręki"), b -> addHeld())
				.bounds(left, y, 110, 20).build());
		addRenderableWidget(Button.builder(Component.literal("<"), b -> turn(-1)).bounds(left + 116, y, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal(">"), b -> turn(1)).bounds(left + 140, y, 20, 20).build());
		addRenderableWidget(Button.builder(Component.literal("Gotowe"), b -> onClose())
				.bounds(left + 194, y, 100, 20).build());

		addRenderableWidget(Button.builder(pauseLabel(), b -> {
			config.refreshTicks = next(PAUSES, config.refreshTicks);
			b.setMessage(pauseLabel());
		}).bounds(left, y + 24, 145, 20).build());
		addRenderableWidget(Button.builder(limitLabel(), b -> {
			config.buyLimit = next(LIMITS, config.buyLimit);
			b.setMessage(limitLabel());
		}).bounds(left + 149, y + 24, 145, 20).build());
	}

	private Component pauseLabel() {
		return Component.literal("Pauza: " + config.refreshTicks / 20.0 + " s");
	}

	private Component limitLabel() {
		return Component.literal("Limit zakupów: " + (config.buyLimit == 0 ? "brak" : config.buyLimit));
	}

	private static int next(int[] values, int current) {
		for (int i = 0; i < values.length; i++) {
			if (values[i] == current) {
				return values[(i + 1) % values.length];
			}
		}
		return values[0];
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

	private ItemStack icon(WantedItem item) {
		return item.icon(minecraft.player.registryAccess());
	}

	private int pages() {
		return Math.max(1, (config.items.size() + ROWS - 1) / ROWS);
	}

	private void turn(int by) {
		page += by;
		rebuildWidgets();
	}

	private void addHeld() {
		ItemStack held = minecraft.player.getMainHandItem();
		if (!held.isEmpty()) {
			config.items.add(WantedItem.from(held, minecraft.player.registryAccess()));
			page = pages() - 1;
			rebuildWidgets();
		}
	}

	/** Ostrzeżenie pod listą, albo null. */
	private String warning() {
		for (WantedItem item : config.items) {
			long buy = Money.parse(item.maxBuy);
			long sell = Money.parse(item.sell);
			if (buy > 0 && sell > 0 && sell <= buy) {
				return "Uwaga: \"" + item.name + "\" wystawiasz nie drożej niż kupujesz";
			}
		}
		for (WantedItem item : config.items) {
			if (icon(item).getMaxStackSize() > item.count) {
				return "Wzory, które się stackują, odłóż do skrzyni";
			}
		}
		return null;
	}

	@Override
	public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
		super.render(g, mouseX, mouseY, partial);
		g.drawCenteredString(font, "Auto_ah_zAs  " + (page + 1) + "/" + pages(), width / 2, top, 0xFFE24A4A);
		g.drawString(font, "Szukaj (/ah)", left + 22, top + 20, 0xFF8C93A3, false);
		g.drawString(font, "Kup max", left + 130, top + 20, 0xFF8C93A3, false);
		g.drawString(font, "Wystaw", left + 186, top + 20, 0xFF8C93A3, false);
		g.drawString(font, "Trw.%", left + 242, top + 20, 0xFF8C93A3, false);
		for (int row = 0; row < ROWS; row++) {
			int i = page * ROWS + row;
			if (i >= config.items.size()) {
				break;
			}
			ItemStack icon = icon(config.items.get(i));
			int y = top + 33 + row * ROW_H;
			g.renderItem(icon, left, y);
			g.renderItemDecorations(font, icon, left, y);
			if (mouseX >= left && mouseX < left + 16 && mouseY >= y && mouseY < y + 16) {
				g.setTooltipForNextFrame(font, icon, mouseX, mouseY);
			}
		}
		String warning = warning();
		if (warning != null) {
			g.drawCenteredString(font, warning, width / 2, top + 32 + ROWS * ROW_H + 52, 0xFFE8B85A);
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
