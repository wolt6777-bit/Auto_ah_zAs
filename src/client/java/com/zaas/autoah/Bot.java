package com.zaas.autoah;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Szukaj, kup, wystaw. Stałe odstępy między akcjami, żeby nie zasypywać serwera. */
public final class Bot {
	private static final String SERVER = "banansmp.pl";

	private enum State { OFF, SEARCH, SCAN, CONFIRM, BOUGHT, EQUIP, SELL, SELL_CONFIRM, SOLD }

	private final AutoAhConfig config;
	private State state = State.OFF;
	private int wait;
	private int age;
	private int stable;
	private int closedTicks;
	private boolean marketSeen;
	private int index = -1;
	private WantedItem wanted;
	private final boolean[] wasEmpty = new boolean[36];
	private int countBefore;
	private int boughtSlot;

	public Bot(AutoAhConfig config) {
		this.config = config;
	}

	public boolean running() {
		return state != State.OFF;
	}

	public void toggle(Minecraft client) {
		if (running()) {
			stop(client, "wyłączony");
		} else if (client.player != null) {
			if (!onServer(client)) {
				say(client, "działa tylko na " + SERVER);
			} else if (config.items.stream().noneMatch(WantedItem::ready)) {
				say(client, "dodaj przedmiot i obie ceny (Alt+K)");
			} else {
				say(client, "włączony");
				index = -1;
				go(State.SEARCH, 0);
			}
		}
	}

	public void stop(Minecraft client, String reason) {
		if (running()) {
			state = State.OFF;
			say(client, reason);
		}
	}

	private static boolean onServer(Minecraft client) {
		ServerData server = client.getCurrentServer();
		if (server == null) {
			return false;
		}
		String host = server.ip.toLowerCase(Locale.ROOT).split(":")[0];
		return host.equals(SERVER) || host.endsWith("." + SERVER);
	}

	private static void say(Minecraft client, String text) {
		if (client.player != null) {
			client.player.displayClientMessage(Component.literal("[Auto_ah] " + text), false);
		}
	}

	private void go(State next, int delay) {
		state = next;
		wait = delay;
		age = 0;
		stable = 0;
		closedTicks = 0;
		marketSeen = false;
	}

	public void tick(Minecraft client) {
		if (!running()) {
			return;
		}
		LocalPlayer player = client.player;
		if (player == null || client.gameMode == null || !player.isAlive() || !onServer(client)) {
			stop(client, "zatrzymany");
			return;
		}
		if (wait > 0) {
			wait--;
			return;
		}
		age++;
		switch (state) {
			case SEARCH -> search(client, player);
			case SCAN -> scan(client, player);
			case CONFIRM -> confirm(client, player);
			case BOUGHT -> bought(client, player);
			case EQUIP -> equip(client, player);
			case SELL -> sell(client, player);
			case SELL_CONFIRM -> sellConfirm(client);
			case SOLD -> sold(client, player);
			default -> {
			}
		}
	}

	private void search(Minecraft client, LocalPlayer player) {
		if (client.screen instanceof AbstractContainerScreen<?>) {
			player.closeContainer();
			wait = 10;
			return;
		}
		if (client.screen != null) {
			return;
		}
		List<WantedItem> ready = config.items.stream().filter(WantedItem::ready).toList();
		if (ready.isEmpty()) {
			stop(client, "lista jest pusta");
			return;
		}
		long balance = balance(client);
		if (balance < 0) {
			stop(client, "nie widzę \"Kasa:\" w tabelce");
			return;
		}
		if (balance < ready.stream().mapToLong(w -> Text.money(w.maxBuy)).min().orElse(0)) {
			stop(client, "za mało kasy");
			return;
		}
		if (player.getInventory().getFreeSlot() < 0) {
			stop(client, "pełne eq");
			return;
		}
		index = (index + 1) % ready.size();
		wanted = ready.get(index);
		player.connection.sendCommand("ah " + wanted.query.trim());
		go(State.SCAN, 5);
	}

	private void scan(Minecraft client, LocalPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		int refresh = client.screen instanceof AbstractContainerScreen<?> ? find(menu, "Odśwież") : -1;
		if (refresh < 0) {
			stable = 0;
			if (marketSeen && client.screen == null && ++closedTicks > 10) {
				stop(client, "zamknąłeś rynek, stop");
			} else if (age > 100) {
				stop(client, "rynek się nie otworzył");
			}
			return;
		}
		marketSeen = true;
		closedTicks = 0;
		if (++stable < 8) {
			return;
		}
		long maxBuy = Text.money(wanted.maxBuy);
		long balance = balance(client);
		String own = player.getName().getString() + ":";
		int best = -1;
		long bestPrice = Long.MAX_VALUE;
		for (int slot = 0; slot < menu.slots.size() - 36; slot++) {
			ItemStack stack = menu.getSlot(slot).getItem();
			List<String> lore = Text.lore(stack);
			if (lore.stream().noneMatch(line -> line.contains("aby kupić"))
					|| lore.stream().anyMatch(line -> line.trim().equals(own))) {
				continue;
			}
			long price = Text.moneyAfter(lore, "Cena:");
			if (price > 0 && price <= maxBuy && price <= balance && price < bestPrice && wanted.matches(stack)) {
				best = slot;
				bestPrice = price;
			}
		}
		if (best >= 0) {
			for (int i = 0; i < 36; i++) {
				wasEmpty[i] = player.getInventory().getItem(i).isEmpty();
			}
			countBefore = count(player);
			click(client, player, best);
			go(State.CONFIRM, 4);
		} else if (config.items.stream().filter(WantedItem::ready).count() == 1) {
			click(client, player, refresh);
			go(State.SCAN, 20);
			marketSeen = true;
		} else {
			go(State.SEARCH, 20);
		}
	}

	private void confirm(Minecraft client, LocalPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		int button = client.screen instanceof AbstractContainerScreen<?> ? find(menu, "Potwierdź zakup") : -1;
		if (button < 0) {
			if (age > 60) {
				go(State.SEARCH, 20);
			}
			return;
		}
		// w oknie potwierdzenia musi leżeć ten sam przedmiot, a cena (jeśli widać) się zgadzać
		for (int slot = 0; slot < menu.slots.size() - 36; slot++) {
			ItemStack stack = menu.getSlot(slot).getItem();
			if (slot != button && !stack.isEmpty() && WantedItem.id(stack).equals(wanted.item)
					&& Text.plain(stack.getHoverName()).equals(wanted.name)
					&& stack.getCount() == wanted.count
					&& Text.moneyAfter(Text.lore(stack), "Cena:") <= Text.money(wanted.maxBuy)) {
				click(client, player, button);
				go(State.BOUGHT, 5);
				return;
			}
		}
		if (age > 20) {
			stop(client, "w potwierdzeniu jest inny przedmiot, nie kupuję");
		}
	}

	private void bought(Minecraft client, LocalPlayer player) {
		for (int i = 0; i < 36; i++) {
			if (wasEmpty[i] && wanted.matches(player.getInventory().getItem(i))) {
				boughtSlot = i;
				say(client, "kupione: " + wanted.name);
				go(State.EQUIP, 10);
				return;
			}
		}
		if (age > 100) {
			if (count(player) > countBefore) {
				stop(client, "kupione, ale nie mogę go odróżnić w eq. Wystaw ręcznie");
			} else {
				go(State.SEARCH, 20);
			}
		}
	}

	private void equip(Minecraft client, LocalPlayer player) {
		if (client.screen != null) {
			player.closeContainer();
			wait = 10;
			return;
		}
		if (boughtSlot < 9) {
			player.getInventory().setSelectedSlot(boughtSlot);
		} else {
			client.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, boughtSlot,
					player.getInventory().getSelectedSlot(), ClickType.SWAP, player);
		}
		go(State.SELL, 20);
	}

	private void sell(Minecraft client, LocalPlayer player) {
		if (!wanted.matches(player.getMainHandItem())) {
			stop(client, "nie mam przedmiotu w ręce, wystaw ręcznie");
			return;
		}
		String price = wanted.sell.toLowerCase(Locale.ROOT).replace(" ", "").replace("$", "");
		player.connection.sendCommand("wystaw " + price);
		go(State.SELL_CONFIRM, 5);
	}

	private void sellConfirm(Minecraft client) {
		if (client.screen != null && Text.plain(client.screen.getTitle()).contains("wystawienia")) {
			AbstractButton button = findButton(client.screen, "Potwierdź");
			if (button != null && ++stable >= 6) {
				button.onPress(new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0));
				go(State.SOLD, 10);
				return;
			}
		}
		if (age > 100) {
			stop(client, "nie pojawiło się okno wystawiania");
		}
	}

	private void sold(Minecraft client, LocalPlayer player) {
		if (player.getMainHandItem().isEmpty()) {
			say(client, "wystawione za " + wanted.sell);
			go(State.SEARCH, 40);
		} else if (age > 100) {
			stop(client, "nie udało się wystawić (limit ofert?)");
		}
	}

	private static void click(Minecraft client, LocalPlayer player, int slot) {
		client.gameMode.handleInventoryMouseClick(player.containerMenu.containerId, slot, 0, ClickType.PICKUP, player);
	}

	/** Slot (w górnej części okna) z przedmiotem o danej nazwie, albo -1. */
	private static int find(AbstractContainerMenu menu, String name) {
		for (int slot = 0; slot < menu.slots.size() - 36; slot++) {
			ItemStack stack = menu.getSlot(slot).getItem();
			if (!stack.isEmpty() && Text.plain(stack.getHoverName()).trim().equals(name)) {
				return slot;
			}
		}
		return -1;
	}

	private static AbstractButton findButton(GuiEventListener node, String label) {
		if (node instanceof AbstractButton button && Text.plain(button.getMessage()).trim().equals(label)) {
			return button;
		}
		if (node instanceof ContainerEventHandler container) {
			for (GuiEventListener child : container.children()) {
				AbstractButton found = findButton(child, label);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}

	private int count(LocalPlayer player) {
		int total = 0;
		for (int i = 0; i < 36; i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (!stack.isEmpty() && WantedItem.id(stack).equals(wanted.item)) {
				total += stack.getCount();
			}
		}
		return total;
	}

	/** Kasa z tabelki po prawej, -1 gdy jej nie widać. */
	private static long balance(Minecraft client) {
		if (client.level == null) {
			return -1;
		}
		Scoreboard board = client.level.getScoreboard();
		Objective sidebar = board.getDisplayObjective(DisplaySlot.SIDEBAR);
		if (sidebar == null) {
			return -1;
		}
		List<String> lines = new ArrayList<>();
		for (PlayerScoreEntry entry : board.listPlayerScores(sidebar)) {
			PlayerTeam team = board.getPlayersTeam(entry.owner());
			Component line = PlayerTeam.formatNameForTeam(team, entry.ownerName());
			lines.add(Text.plain(line));
		}
		return Text.moneyAfter(lines, "Kasa:");
	}
}
