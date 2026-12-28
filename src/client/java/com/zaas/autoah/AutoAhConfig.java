package com.zaas.autoah;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Ustawienia w config/auto_ah_zas.json. */
public final class AutoAhConfig {
	static final Path DIR = FabricLoader.getInstance().getConfigDir();
	private static final Path FILE = DIR.resolve("auto_ah_zas.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	List<WantedItem> items = new ArrayList<>();
	/** Pauza między odświeżeniami, w tickach (20 = 1 s). */
	int refreshTicks = 20;
	/** Ile zakupów na jedno włączenie, 0 = bez limitu. */
	int buyLimit = 0;

	public static AutoAhConfig load() {
		if (Files.exists(FILE)) {
			try (Reader reader = Files.newBufferedReader(FILE)) {
				AutoAhConfig config = GSON.fromJson(reader, AutoAhConfig.class);
				if (config != null) {
					return config;
				}
			} catch (IOException | JsonParseException e) {
				System.err.println("[Auto_ah_zAs] Nie mogę wczytać ustawień: " + e.getMessage());
			}
		}
		return new AutoAhConfig();
	}

	public void save() {
		try (Writer writer = Files.newBufferedWriter(FILE)) {
			GSON.toJson(this, writer);
		} catch (IOException e) {
			System.err.println("[Auto_ah_zAs] Nie mogę zapisać ustawień: " + e.getMessage());
		}
	}
}
