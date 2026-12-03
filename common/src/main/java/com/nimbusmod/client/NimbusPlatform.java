package com.nimbusmod.client;

import java.nio.file.Path;
import java.util.function.Predicate;

/** The few things only the mod loader knows. The loader entry point fills these before anything else runs. */
public final class NimbusPlatform {
	public static Path configDir;
	public static Predicate<String> modLoaded;

	private NimbusPlatform() {
	}
}
