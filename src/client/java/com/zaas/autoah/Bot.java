package com.zaas.autoah;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Szukaj, kup, wystaw. Stałe odstępy między akcjami, żeby nie zasypywać serwera. */
public final class Bot {
	private static final String SERVER = "banansmp.pl";

	private enum State {
		OFF("wyłączony"), SEARCH("otwieram rynek"), SCAN("szukam"), CONFIRM("potwierdzam zakup"),
		BOUGHT("czekam na przedmiot"), EQUIP("biorę do ręki"), SELL("wystawiam"),
		SELL_CONFIRM("potwierdzam wystawienie"), SOLD("kończę wystawianie");

		private final String label;

		State(String label) {
			this.label = label;
		}
	}

	private final AutoAhConfig config;
	private State state = State.OFF;
	private int wait;
	private int age;
	private int stable;
	private int failures;
	private int index;
	private WantedItem wanted;

	private final boolean[] wasEmpty = new boolean[36];
	private int countBefore;
	private long balanceBefore;
	private long price;
	private int boughtSlot;
	private int handSlot;
	private int previousSlot;
	private boolean swapBack;

	private int boughtTotal;
	private int listedTotal;
	private long spent;
	private long listed;
	private final Set<String> reported = new HashSet<>();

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
			} else if (readyItems().isEmpty()) {
				say(client, "dodaj przedmiot i obie ceny (Alt+K)");
			} else {
				say(client, "włączony");
				index = -1;
				failures = 0;
				boughtTotal = 0;
				listedTotal = 0;
				spent = 0;
				listed = 0;
				wanted = null;
				reported.clear();
				go(State.SEARCH, 0);
			}
		}
	}

	public void stop(Minecraft client, String reason) {
		if (!running()) {
			return;
		}
		state = State.OFF;
		say(client, reason);
		if (boughtTotal > 0) {
			say(client, "kupione " + boughtTotal + " za " + Money.format(spent)
					+ ", wystawione " + listedTotal + " za " + Money.format(listed));
		}
	}

	/** Zatrzymanie z powodu czegoś nieoczekiwanego: zapisuje, co było na ekranie. */
	private void fail(Minecraft client, String reason) {
		writeDebug(client, reason);
		stop(client, reason + " (szczegóły: config/auto_ah_zas_debug.txt)");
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
	}

	private List<WantedItem> readyItems() {
		return config.items.stream().filter(WantedItem::ready).toList();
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
			if (age > 200) {
				stop(client, "inne okno jest otwarte, stop");
			}
			return;
		}
		if (config.buyLimit > 0 && boughtTotal >= config.buyLimit) {
			stop(client, "limit zakupów osiągnięty");
			return;
		}
		List<WantedItem> ready = readyItems();
		if (ready.isEmpty()) {
			stop(client, "lista jest pusta");
			return;
		}
		long balance = balance(client);
		if (balance < 0) {
			if (age > 60) {
				fail(client, "nie widzę \"Kasa:\" w tabelce");
			}
			return;
		}
		if (balance < ready.stream().mapToLong(w -> Money.parse(w.maxBuy)).min().orElse(0)) {
			stop(client, "za mało kasy");
			return;
		}
		if (player.getInventory().getFreeSlot() < 0) {
			stop(client, "pełne eq");
			return;
		}
		index = (index + 1) % ready.size();
		wanted = ready.get(index);
		if (hasPartialStack(player)) {
			// kupiony przedmiot połączyłby się z nim i nie dałoby się go wystawić osobno
			stop(client, "masz niepełny stack \"" + wanted.name + "\", odłóż go do skrzyni");
			return;
		}
		player.connection.sendCommand("ah " + wanted.query.trim());
		go(State.SCAN, 5);
	}

	private void scan(Minecraft client, LocalPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		int refresh = client.screen instanceof AbstractContainerScreen<?> ? find(menu, "Odśwież") : -1;
		if (refresh < 0) {
			stable = 0;
			if (age > 100) {
				if (++failures >= 3) {
					fail(client, "rynek się nie otwiera");
				} else {
					go(State.SEARCH, 40);
				}
			}
			return;
		}
		failures = 0;
		if (++stable < 8) {
			return;
		}
		long maxBuy = Money.parse(wanted.maxBuy);
		long balance = balance(client);
		String own = player.getName().getString() + ":";
		int best = -1;
		long bestPrice = Long.MAX_VALUE;
		String rejected = null;
		for (int slot = 0; slot < menu.slots.size() - 36; slot++) {
			ItemStack stack = menu.getSlot(slot).getItem();
			List<String> lore = Text.lore(stack);
			if (lore.stream().noneMatch(line -> line.contains("aby kupić"))
					|| lore.stream().anyMatch(line -> line.trim().equals(own) || line.trim().endsWith(" " + own))) {
				continue;
			}
			long offered = Money.after(lore, "Cena:");
			if (offered <= 0 || offered > maxBuy || offered > balance) {
				continue;
			}
			String reason = wanted.mismatch(stack);
			if (reason == null) {
				if (offered < bestPrice) {
					best = slot;
					bestPrice = offered;
				}
			} else if (!reason.equals("inny przedmiot")) {
				rejected = reason;
			}
		}
		if (best >= 0) {
			for (int i = 0; i < 36; i++) {
				wasEmpty[i] = player.getInventory().getItem(i).isEmpty();
			}
			countBefore = count(player);
			balanceBefore = balance;
			price = bestPrice;
			click(client, player, best);
			go(State.CONFIRM, 4);
			return;
		}
		if (rejected != null && reported.add(wanted.name + "|" + rejected)) {
			// pomaga znaleźć, czemu bot "nie widzi" oferty
			writeDebug(client, "odrzucona tania oferta: " + rejected);
			say(client, "pomijam tanią ofertę \"" + wanted.name + "\": " + rejected);
		}
		if (readyItems().size() == 1) {
			click(client, player, refresh);
			go(State.SCAN, config.refreshTicks);
		} else {
			go(State.SEARCH, config.refreshTicks);
		}
	}

	private void confirm(Minecraft client, LocalPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		int button = client.screen instanceof AbstractContainerScreen<?> ? find(menu, "Potwierdź zakup") : -1;
		if (button < 0) {
			stable = 0;
			if (age > 60) {
				// oferta zniknęła, zanim otworzyło się potwierdzenie
				go(State.SEARCH, 20);
			}
			return;
		}
		if (++stable < 6) {
			return;
		}
		for (int slot = 0; slot < menu.slots.size() - 36; slot++) {
			if (slot != button && wanted.matchesPreview(menu.getSlot(slot).getItem())) {
				click(client, player, button);
				go(State.BOUGHT, 5);
				return;
			}
		}
		fail(client, "w potwierdzeniu widzę co innego, nie kupuję");
	}

	private void bought(Minecraft client, LocalPlayer player) {
		for (int i = 0; i < 36; i++) {
			if (wasEmpty[i] && wanted.mismatch(player.getInventory().getItem(i)) == null) {
				boughtSlot = i;
				boughtTotal++;
				spent += price;
				say(client, "kupione: " + wanted.name + " za " + Money.format(price));
				player.playSound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F, 1.0F);
				go(State.EQUIP, 10);
				return;
			}
		}
		if (age > 100) {
			long balance = balance(client);
			if (count(player) > countBefore) {
				fail(client, "coś przyszło do eq, ale nie mogę tego odróżnić. Wystaw ręcznie");
			} else if (balance >= 0 && price > balanceBefore / 100 && balanceBefore - balance >= price / 2) {
				fail(client, "kasa zeszła, a przedmiotu nie ma. Sprawdź odbiór na rynku");
			} else {
				go(State.SEARCH, 20);
			}
		}
	}

	private void equip(Minecraft client, LocalPlayer player) {
		if (client.screen instanceof AbstractContainerScreen<?>) {
			player.closeContainer();
			wait = 10;
			return;
		}
		if (client.screen != null) {
			if (age > 200) {
				stop(client, "inne okno jest otwarte, wystaw ręcznie");
			}
			return;
		}
		Inventory inventory = player.getInventory();
		previousSlot = inventory.getSelectedSlot();
		handSlot = boughtSlot;
		swapBack = false;
		if (boughtSlot >= 9) {
			handSlot = previousSlot;
			for (int i = 0; i < 9; i++) {
				if (inventory.getItem(i).isEmpty()) {
					handSlot = i;
					break;
				}
			}
			swapBack = !inventory.getItem(handSlot).isEmpty();
			client.gameMode.handleInventoryMouseClick(
					player.inventoryMenu.containerId, boughtSlot, handSlot, ClickType.SWAP, player);
		}
		inventory.setSelectedSlot(handSlot);
		go(State.SELL, 20);
	}

	private void sell(Minecraft client, LocalPlayer player) {
		if (wanted.mismatch(player.getMainHandItem()) != null) {
			fail(client, "nie mam przedmiotu w ręce, wystaw ręcznie");
			return;
		}
		long balance = balance(client);
		long tolerance = Math.max(balanceBefore / 100, 1000);
		if (balance >= 0 && balanceBefore - balance > Money.parse(wanted.maxBuy) + tolerance) {
			fail(client, "zeszło więcej kasy niż Twój limit, sprawdź");
			return;
		}
		String amount = wanted.sell.toLowerCase(Locale.ROOT).replace(" ", "").replace("$", "");
		player.connection.sendCommand("wystaw " + amount);
		go(State.SELL_CONFIRM, 5);
	}

	private void sellConfirm(Minecraft client) {
		if (client.screen != null && Text.plain(client.screen.getTitle()).contains("wystawienia")) {
			List<AbstractWidget> widgets = new ArrayList<>();
			collect(client.screen, widgets);
			AbstractButton confirm = button(widgets, "Potwierdź");
			if (confirm != null && ++stable >= 6) {
				long shown = Money.after(lines(widgets), "Cena za całość:");
				long intended = Money.parse(wanted.sell);
				if (shown >= 0 && Math.abs(shown - intended) > intended / 100) {
					fail(client, "okno pokazuje inną cenę (" + Money.format(shown) + "), nie potwierdzam");
					return;
				}
				confirm.onPress(new KeyEvent(GLFW.GLFW_KEY_ENTER, 0, 0));
				go(State.SOLD, 10);
				return;
			}
		}
		if (age > 100) {
			fail(client, "nie pojawiło się okno wystawiania");
		}
	}

	private void sold(Minecraft client, LocalPlayer player) {
		if (!player.getMainHandItem().isEmpty()) {
			if (age > 100) {
				fail(client, "nie udało się wystawić (limit ofert?)");
			}
			return;
		}
		listedTotal++;
		listed += Money.parse(wanted.sell);
		say(client, "wystawione za " + Money.format(Money.parse(wanted.sell)));
		if (client.screen != null) {
			client.setScreen(null);
		}
		if (swapBack) {
			// oddaj na hotbar to, co leżało tam przed wystawianiem
			client.gameMode.handleInventoryMouseClick(
					player.inventoryMenu.containerId, boughtSlot, handSlot, ClickType.SWAP, player);
		}
		player.getInventory().setSelectedSlot(previousSlot);
		go(State.SEARCH, 40);
	}

	private static void click(Minecraft client, LocalPlayer player, int slot) {
		client.gameMode.handleInventoryMouseClick(player.containerMenu.containerId, slot, 0, ClickType.PICKUP, player);
	}

	/** Slot przycisku (w górnej części okna) o danej nazwie, albo -1. Oferty są pomijane. */
	private static int find(AbstractContainerMenu menu, String name) {
		for (int slot = 0; slot < menu.slots.size() - 36; slot++) {
			ItemStack stack = menu.getSlot(slot).getItem();
			if (!stack.isEmpty() && Text.plain(stack.getHoverName()).contains(name)
					&& Text.lore(stack).stream().noneMatch(line -> line.contains("aby kupić"))) {
				return slot;
			}
		}
		return -1;
	}

	private static void collect(GuiEventListener node, List<AbstractWidget> out) {
		if (node instanceof AbstractWidget widget) {
			out.add(widget);
		}
		if (node instanceof ContainerEventHandler container) {
			for (GuiEventListener child : container.children()) {
				collect(child, out);
			}
		}
	}

	private static AbstractButton button(List<AbstractWidget> widgets, String label) {
		for (AbstractWidget widget : widgets) {
			if (widget instanceof AbstractButton button && Text.plain(button.getMessage()).trim().equals(label)) {
				return button;
			}
		}
		return null;
	}

	private static List<String> lines(List<AbstractWidget> widgets) {
		List<String> lines = new ArrayList<>();
		for (AbstractWidget widget : widgets) {
			lines.addAll(List.of(Text.plain(widget.getMessage()).split("\n")));
		}
		return lines;
	}

	private boolean hasPartialStack(LocalPlayer player) {
		Inventory inventory = player.getInventory();
		// 0-35 eq, 40 druga ręka
		for (int i = 0; i <= 40; i++) {
			ItemStack stack = inventory.getItem(i);
			if (!stack.isEmpty() && stack.getCount() < stack.getMaxStackSize()
					&& WantedItem.id(stack).equals(wanted.item)
					&& Text.plain(stack.getHoverName()).equals(wanted.name)) {
				return true;
			}
		}
		return false;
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

	/** Linie tabelki po prawej. */
	private static List<String> sidebar(Minecraft client) {
		List<String> lines = new ArrayList<>();
		if (client.level == null || client.player == null) {
			return lines;
		}
		Scoreboard board = client.level.getScoreboard();
		Objective objective = null;
		PlayerTeam own = board.getPlayersTeam(client.player.getScoreboardName());
		if (own != null) {
			DisplaySlot slot = DisplaySlot.teamColorToSlot(own.getColor());
			if (slot != null) {
				objective = board.getDisplayObjective(slot);
			}
		}
		if (objective == null) {
			objective = board.getDisplayObjective(DisplaySlot.SIDEBAR);
		}
		if (objective == null) {
			return lines;
		}
		for (PlayerScoreEntry entry : board.listPlayerScores(objective)) {
			Component line = entry.display() != null ? entry.display()
					: PlayerTeam.formatNameForTeam(board.getPlayersTeam(entry.owner()), entry.ownerName());
			lines.add(Text.plain(line));
		}
		return lines;
	}

	/** Kasa z tabelki, -1 gdy jej nie widać. */
	private static long balance(Minecraft client) {
		return Money.after(sidebar(client), "Kasa:");
	}

	private void writeDebug(Minecraft client, String reason) {
		StringBuilder out = new StringBuilder("powód: " + reason + "\nstan: " + state + "\n");
		if (wanted != null) {
			out.append("wzór: ").append(wanted.name).append(" x").append(wanted.count)
					.append("\n  opis: ").append(wanted.lore).append("\n  wygląd: ").append(wanted.looks).append('\n');
		}
		if (client.screen != null) {
			out.append("okno: ").append(Text.plain(client.screen.getTitle())).append('\n');
			List<AbstractWidget> widgets = new ArrayList<>();
			collect(client.screen, widgets);
			lines(widgets).forEach(line -> out.append("  widget: ").append(line).append('\n'));
		}
		if (client.player != null) {
			AbstractContainerMenu menu = client.player.containerMenu;
			for (int slot = 0; slot < menu.slots.size() - 36; slot++) {
				ItemStack stack = menu.getSlot(slot).getItem();
				if (!stack.isEmpty()) {
					out.append("slot ").append(slot).append(": ").append(WantedItem.id(stack))
							.append(" x").append(stack.getCount()).append(" \"")
							.append(Text.plain(stack.getHoverName())).append("\" ").append(Text.lore(stack)).append('\n');
				}
			}
		}
		out.append("tabelka: ").append(sidebar(client)).append('\n');
		try {
			Files.writeString(AutoAhConfig.DIR.resolve("auto_ah_zas_debug.txt"), out);
		} catch (IOException e) {
			System.err.println("[Auto_ah_zAs] Nie mogę zapisać debug: " + e.getMessage());
		}
	}

	/** Pasek stanu w lewym górnym rogu. */
	public void renderHud(GuiGraphics g) {
		Minecraft client = Minecraft.getInstance();
		if (!running() || client.options.hideGui) {
			return;
		}
		String first = "Auto_ah: " + state.label + (wanted == null ? "" : " (" + wanted.name + ")");
		String second = "kupione " + boughtTotal + " za " + Money.format(spent)
				+ " | wystawione " + listedTotal + " za " + Money.format(listed);
		int width = Math.max(client.font.width(first), client.font.width(second)) + 8;
		g.fill(4, 4, 4 + width, 28, 0xC0101318);
		g.drawString(client.font, first, 8, 7, 0xFFE24A4A, false);
		g.drawString(client.font, second, 8, 17, 0xFFEDEDED, false);
	}
}
