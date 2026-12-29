package com.zaas.autoah;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

public final class AutoAhClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		License.load();
		AutoAhConfig config = AutoAhConfig.load();
		Bot bot = new Bot(config);

		KeyMapping.Category category = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("auto_ah_zas", "main"));
		KeyMapping toggle = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.auto_ah_zas.toggle", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_J, category));
		KeyMapping gui = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.auto_ah_zas.gui", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, category));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (toggle.consumeClick()) {
				if (License.valid() || bot.running()) {
					bot.toggle(client);
				} else if (client.player != null && client.screen == null) {
					client.setScreen(new LicenseScreen());
				}
			}
			while (gui.consumeClick()) {
				if (client.player != null && client.screen == null && altDown(client)) {
					bot.stop(client, "wyłączony na czas edycji listy");
					client.setScreen(License.valid() ? new ListScreen(config) : new LicenseScreen());
				}
			}
			License.tick(client);
			if (bot.running() && !License.valid()) {
				bot.stop(client, "licencja wyłączona");
			}
			bot.tick(client);
		});

		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath("auto_ah_zas", "status"), (g, delta) -> bot.renderHud(g));

		// ESC, klawisz eq i bind start/stop zatrzymują bota także przy otwartym oknie
		ScreenEvents.AFTER_INIT.register((client, screen, width, height) ->
				ScreenKeyboardEvents.beforeKeyPress(screen).register((current, event) -> {
					if (bot.running() && (event.key() == GLFW.GLFW_KEY_ESCAPE || toggle.matches(event)
							|| client.options.keyInventory.matches(event))) {
						bot.stop(client, "wyłączony");
					}
				}));
	}

	private static boolean altDown(Minecraft client) {
		return InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_LEFT_ALT)
				|| InputConstants.isKeyDown(client.getWindow(), GLFW.GLFW_KEY_RIGHT_ALT);
	}
}
