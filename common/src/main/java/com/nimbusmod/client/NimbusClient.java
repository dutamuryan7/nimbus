package com.nimbusmod.client;

import com.nimbusmod.client.compat.NimbusDhClouds;
import com.nimbusmod.client.compat.NimbusIrisCompat;
import com.nimbusmod.client.config.NimbusConfigFile;
import com.nimbusmod.client.gui.NimbusConfigScreen;
import com.nimbusmod.client.render.NimbusClouds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Loader-neutral hooks. Each loader entry point (see the neoforge package) calls these from its own events. */
public final class NimbusClient {
	public static final String MOD_ID = "nimbus";
	/** How far you can see deep inside a cloud, in blocks (FOG_VIEW in cloud.vsh). */
	private static final float FOG_VIEW = 3f;
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	private NimbusClient() {
	}

	/** Call once NimbusPlatform is filled. */
	public static void init() {
		NimbusConfigFile.get();
		NimbusKeybinds.create();
		LOGGER.info("Nimbus loaded");
	}

	public static void onClientTick() {
		final Minecraft client = Minecraft.getInstance();
		NimbusDhClouds.update();
		// Always drain the queue, or an old press opens the menu later.
		boolean pressed = false;
		while (NimbusKeybinds.openConfig().consumeClick()) {
			pressed = true;
		}
		if (pressed && client.gui.screen() == null && client.level != null) {
			client.setScreenAndShow(new NimbusConfigScreen(null));
		}
	}

	/** Inside a cloud the vanilla fog closes in. */
	public static void applyFog(FogData fog) {
		float a = NimbusClouds.inCloudFog();
		if (a > 0f) {
			fog.environmentalStart = Mth.lerp(a, fog.environmentalStart, 0f);
			fog.environmentalEnd = Mth.lerp(a, fog.environmentalEnd, FOG_VIEW);
			fog.skyEnd = Mth.lerp(a, fog.skyEnd, FOG_VIEW);
		}
	}

	/** Fog takes the cloud's colour; changes rgb in place. */
	public static void applyFogColor(float[] rgb) {
		float a = NimbusClouds.inCloudFog();
		if (a > 0f) {
			float[] c = NimbusClouds.inCloudFogColor();
			for (int i = 0; i < 3; i++) rgb[i] = Mth.lerp(a, rgb[i], c[i]);
		}
	}

	/** Screen tint: also shown with F1, and the one effect that always survives a shaderpack. Draw below all HUD. */
	public static void drawInCloudTint(GuiGraphicsExtractor graphics) {
		float a = NimbusClouds.inCloudFog();
		if (a > 0f) {
			float[] c = NimbusClouds.inCloudFogColor();
			float opacity = a * (NimbusIrisCompat.isShaderPackInUse() ? 0.85f : 0.35f);
			graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), ARGB.colorFromFloat(opacity, c[0], c[1], c[2]));
		}
	}
}
