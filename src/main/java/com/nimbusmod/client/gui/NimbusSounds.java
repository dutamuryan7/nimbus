package com.nimbusmod.client.gui;

import com.nimbusmod.client.config.NimbusConfigFile;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Util;

/** Menu sounds: a soft tick when the mouse moves onto a button, and "can't" on a locked one. Both use the vanilla click. */
final class NimbusSounds {
	private static long last = Long.MIN_VALUE;
	private static long lastAt;

	private NimbusSounds() {
	}

	/**
	 * Call every frame while a button is under the mouse. Ticks once when it is a new button (by position, so a rebuilt
	 * screen does not tick again) or the mouse has been away for a moment.
	 */
	static void hover(int x, int y) {
		long key = (long) x << 32 | y & 0xFFFFFFFFL;
		long now = Util.getMillis();
		if ((key != last || now - lastAt > 120L) && NimbusConfigFile.get().hoverSounds && !soundsModMuted()) {
			play(2.0F, 0.08F, 0);
		}
		last = key;
		lastAt = now;
	}

	/** Two low clicks going down, for a locked control. */
	static void refuse() {
		play(0.6F, 0.25F, 0);
		play(0.5F, 0.25F, 1);
	}

	private static void play(float pitch, float volume, int delayTicks) {
		var sound = SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), pitch, volume);
		if (delayTicks > 0) {
			Minecraft.getInstance().getSoundManager().playDelayed(sound, delayTicks);
		} else {
			Minecraft.getInstance().getSoundManager().play(sound);
		}
	}

	// Soft link to the Sounds mod: it has no single "UI sounds" switch, so its inventory scroll tick stands in.
	private static boolean looked;
	private static Class<?> ui;
	private static Method get;
	private static Field scroll;
	private static Field enabled;

	private static boolean soundsModMuted() {
		if (!looked) {
			looked = true;
			try {
				ui = Class.forName("dev.imb11.sounds.config.UISoundsConfig");
				get = Class.forName("dev.imb11.sounds.config.SoundsConfig").getMethod("get", Class.class);
				scroll = ui.getField("inventoryScrollSoundEffect");
				enabled = Class.forName("dev.imb11.sounds.api.config.ConfiguredSound").getField("enabled");
			} catch (ReflectiveOperationException | LinkageError e) {
				get = null;
			}
		}
		if (get == null) return false;
		try { // read fresh: the config object can be swapped when it is saved
			return !enabled.getBoolean(scroll.get(get.invoke(null, ui)));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}
}
