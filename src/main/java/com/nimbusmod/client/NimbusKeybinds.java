package com.nimbusmod.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import org.lwjgl.glfw.GLFW;

/** N opens and closes the Nimbus menu. Rebindable in Controls. The loader registers it. */
public final class NimbusKeybinds {
	private static KeyMapping openConfig;

	private NimbusKeybinds() {
	}

	/** The same key closes the menu again. */
	public static KeyMapping openConfig() {
		return openConfig;
	}

	static void create() {
		openConfig = new KeyMapping("key.nimbus.open_config", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_N, KeyMapping.Category.MISC);
	}
}
