package com.nimbusmod.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.nimbusmod.client.NimbusClient;
import com.nimbusmod.client.NimbusPlatform;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * config/nimbus.json: three presets, which one is active, and the menu theme.
 * Changes go straight into the active preset. Edits made outside the game are picked up.
 */
public final class NimbusConfigFile {
	public static final int PRESET_COUNT = 3;

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = NimbusPlatform.configDir.resolve("nimbus.json");

	private static NimbusConfigFile instance;
	private static long loadedStamp = Long.MIN_VALUE;
	private static long nextCheck;

	public int activePreset = 0;
	public NimbusConfig[] presets;
	/** Dark menu (all presets). */
	public boolean darkGui = false;
	/** Soft tick when the mouse moves onto a menu button (all presets). */
	public boolean hoverSounds = true;
	/** File format version; null = old file with the old speed unit. */
	public Integer version;

	/** Active preset. */
	public static NimbusConfig active() {
		NimbusConfigFile file = get();
		return file.presets[file.activePreset];
	}

	public static int activeIndex() {
		return get().activePreset;
	}

	public static NimbusConfigFile get() {
		if (instance == null) {
			load();
		}
		return instance;
	}

	public static void select(int index) {
		get().activePreset = Math.max(0, Math.min(index, PRESET_COUNT - 1));
		save();
	}

	public static void resetActive() {
		NimbusConfigFile file = get();
		NimbusConfig fresh = NimbusConfig.preset(file.activePreset);
		fresh.sanitize();
		file.presets[file.activePreset] = fresh;
		save();
	}

	public static void load() {
		NimbusConfigFile read = null;
		try {
			if (Files.exists(FILE)) {
				try (Reader reader = Files.newBufferedReader(FILE)) {
					read = GSON.fromJson(reader, NimbusConfigFile.class);
				}
				loadedStamp = Files.getLastModifiedTime(FILE).toMillis();
			}
		} catch (IOException | JsonParseException | IllegalStateException e) {
			// A half-edited file can be invalid for a moment: keep what we had.
			NimbusClient.LOGGER.warn("Nimbus: could not read {}: {}", FILE, e.getMessage());
			if (instance != null) {
				return;
			}
		}
		if (read == null) {
			read = new NimbusConfigFile();
			read.version = 2;
		}
		boolean converted = read.version == null;
		read.sanitize();
		instance = read;
		// Save right after the speed conversion so it never runs twice.
		if (converted || !Files.exists(FILE)) {
			save();
		}
	}

	public static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			try (Writer writer = Files.newBufferedWriter(FILE)) {
				GSON.toJson(get(), writer);
			}
			loadedStamp = Files.getLastModifiedTime(FILE).toMillis();
		} catch (IOException e) {
			NimbusClient.LOGGER.warn("Nimbus: could not write {}: {}", FILE, e.getMessage());
		}
	}

	/** Called every frame; checks the file at most once a second. */
	public static void reloadIfChanged() {
		long now = System.currentTimeMillis();
		if (now < nextCheck) {
			return;
		}
		nextCheck = now + 1000;
		try {
			if (Files.exists(FILE) && Files.getLastModifiedTime(FILE).toMillis() != loadedStamp) {
				load();
				NimbusClient.LOGGER.info("Nimbus: reloaded {}", FILE);
			}
		} catch (IOException ignored) {
		}
	}

	private void sanitize() {
		if (this.version == null && this.presets != null) {
			for (NimbusConfig preset : this.presets) {
				if (preset != null) preset.convertSpeed();
			}
		}
		this.version = 2;
		NimbusConfig[] fixed = new NimbusConfig[PRESET_COUNT];
		for (int i = 0; i < PRESET_COUNT; i++) {
			fixed[i] = this.presets != null && i < this.presets.length && this.presets[i] != null ? this.presets[i] : NimbusConfig.preset(i);
			fixed[i].sanitize();
		}
		this.presets = fixed;
		this.activePreset = Math.max(0, Math.min(this.activePreset, PRESET_COUNT - 1));
	}
}
