package com.nimbusmod.neoforge;

import com.nimbusmod.client.NimbusClient;
import com.nimbusmod.client.NimbusKeybinds;
import com.nimbusmod.client.NimbusPlatform;
import com.nimbusmod.client.gui.NimbusConfigScreen;
import com.nimbusmod.client.render.NimbusClouds;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

/** NeoForge entry point: the only file that knows about NeoForge. */
@Mod(value = NimbusClient.MOD_ID, dist = Dist.CLIENT)
public class NimbusNeoForge {
	public NimbusNeoForge(final IEventBus modBus, final ModContainer container) {
		NimbusPlatform.configDir = FMLPaths.CONFIGDIR.get();
		NimbusPlatform.modLoaded = ModList.get()::isLoaded;
		NimbusClient.init();

		modBus.addListener(RegisterKeyMappingsEvent.class, event -> event.register(NimbusKeybinds.openConfig()));
		NeoForge.EVENT_BUS.addListener(ClientTickEvent.Post.class, event -> NimbusClient.onClientTick());
		// Shaderpack overlay: drawn after the level and Iris' final pass.
		NeoForge.EVENT_BUS.addListener(RenderLevelStageEvent.AfterLevel.class, event -> NimbusClouds.renderOverlay());
		NeoForge.EVENT_BUS.addListener(ViewportEvent.RenderFog.class, event -> NimbusClient.applyFog(event.getFogData()));
		NeoForge.EVENT_BUS.addListener(ViewportEvent.ComputeFogColor.class, event -> {
			float[] rgb = {event.getRed(), event.getGreen(), event.getBlue()};
			NimbusClient.applyFogColor(rgb);
			event.setRed(rgb[0]);
			event.setGreen(rgb[1]);
			event.setBlue(rgb[2]);
		});
		modBus.addListener(RegisterGuiLayersEvent.class, event -> event.registerBelowAll(
				Identifier.fromNamespaceAndPath(NimbusClient.MOD_ID, "in_cloud"), (graphics, delta) -> NimbusClient.drawInCloudTint(graphics)));
		// "Config" button in the NeoForge mod list.
		container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new NimbusConfigScreen(parent));
	}
}
