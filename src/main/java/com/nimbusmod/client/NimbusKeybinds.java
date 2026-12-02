package com.nimbusmod.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.nimbusmod.client.gui.NimbusConfigScreen;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** N opens and closes the Nimbus menu. Rebindable in Controls. */
public final class NimbusKeybinds {
	private static KeyMapping openConfig;
	private NimbusKeybinds() {
	}

	/** The same key closes the menu again. */
	public static KeyMapping openConfig() {
		return openConfig;
	}

	public static void register(final IEventBus modBus) {
		openConfig = new KeyMapping(
				"key.nimbus.open_config",
				InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_N,
				KeyMapping.Category.MISC
		);
		modBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(openConfig));

		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> {
			final Minecraft client = Minecraft.getInstance();
			// Always drain the queue, or an old press opens the menu later.
			boolean pressed = false;
			while (openConfig.consumeClick()) {
				pressed = true;
			}

			if (pressed && client.gui.screen() == null && client.level != null) {
				client.setScreenAndShow(new NimbusConfigScreen(null));
			}
		});
	}
}
