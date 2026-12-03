package com.nimbusmod.fabric;

import com.nimbusmod.client.NimbusClient;
import com.nimbusmod.client.NimbusKeybinds;
import com.nimbusmod.client.NimbusPlatform;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

/** Fabric entry point. Fog and the shaderpack overlay hook in through mixins (see the mixin package). */
public class NimbusFabric implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		NimbusPlatform.configDir = FabricLoader.getInstance().getConfigDir();
		NimbusPlatform.modLoaded = FabricLoader.getInstance()::isModLoaded;
		NimbusClient.init();

		KeyMappingHelper.registerKeyMapping(NimbusKeybinds.openConfig());
		ClientTickEvents.END_CLIENT_TICK.register(client -> NimbusClient.onClientTick());
		HudElementRegistry.addFirst(Identifier.fromNamespaceAndPath(NimbusClient.MOD_ID, "in_cloud"),
				(graphics, delta) -> NimbusClient.drawInCloudTint(graphics));
	}
}
