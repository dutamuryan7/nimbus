package com.nimbusmod.client;

import com.nimbusmod.client.config.NimbusConfigFile;
import com.nimbusmod.client.gui.NimbusConfigScreen;
import com.nimbusmod.client.render.NimbusClouds;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import com.nimbusmod.client.compat.NimbusIrisCompat;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@Mod(value = NimbusClient.MOD_ID, dist = Dist.CLIENT)
public class NimbusClient {
	public static final String MOD_ID = "nimbus";
	/** How far you can see deep inside a cloud, in blocks (FOG_VIEW in cloud.vsh). */
	private static final float FOG_VIEW = 3f;
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	public NimbusClient(final IEventBus modBus, final ModContainer container) {
		NimbusConfigFile.get();
		NimbusKeybinds.register(modBus);
		// Shaderpack overlay: drawn after the level and Iris' final pass.
		NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterLevel.class, event -> NimbusClouds.renderOverlay());
		// Inside a cloud the vanilla fog closes in and takes the cloud's colour.
		NeoForge.EVENT_BUS.addListener(ViewportEvent.RenderFog.class, event -> {
			float a = NimbusClouds.inCloudFog();
			if (a > 0f) {
				var fog = event.getFogData();
				fog.environmentalStart = Mth.lerp(a, fog.environmentalStart, 0f);
				fog.environmentalEnd = Mth.lerp(a, fog.environmentalEnd, FOG_VIEW);
				fog.skyEnd = Mth.lerp(a, fog.skyEnd, FOG_VIEW);
			}
		});
		NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeFogColor.class, event -> {
			float a = NimbusClouds.inCloudFog();
			if (a > 0f) {
				float[] c = NimbusClouds.inCloudFogColor();
				event.setRed(Mth.lerp(a, event.getRed(), c[0]));
				event.setGreen(Mth.lerp(a, event.getGreen(), c[1]));
				event.setBlue(Mth.lerp(a, event.getBlue(), c[2]));
			}
		});
		// Screen tint: also shown with F1, and the one effect that always survives a shaderpack.
		modBus.addListener(RegisterGuiLayersEvent.class, event -> event.registerBelowAll(
				Identifier.fromNamespaceAndPath(MOD_ID, "in_cloud"), (graphics, delta) -> {
					float a = NimbusClouds.inCloudFog();
					if (a > 0f) {
						float[] c = NimbusClouds.inCloudFogColor();
						float opacity = a * (NimbusIrisCompat.isShaderPackInUse() ? 0.85f : 0.35f);
						graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(),
								ARGB.colorFromFloat(opacity, c[0], c[1], c[2]));
					}
				}));
		// "Config" button in the NeoForge mod list.
		container.registerExtensionPoint(IConfigScreenFactory.class,
				(mod, parent) -> new NimbusConfigScreen(parent));
		LOGGER.info("Nimbus loaded");
	}
}
