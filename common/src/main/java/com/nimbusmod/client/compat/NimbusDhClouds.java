package com.nimbusmod.client.compat;

import com.nimbusmod.client.NimbusPlatform;
import com.nimbusmod.client.config.NimbusConfig;
import com.nimbusmod.client.config.NimbusConfigFile;

/**
 * Distant Horizons draws its own far clouds, which would show next to Nimbus. While Nimbus draws, they are
 * hidden through DH's API override; that is never saved, and clearing it gives back the player's own DH setting.
 */
public final class NimbusDhClouds {
	private static final boolean DH_LOADED = NimbusPlatform.modLoaded.test("distanthorizons");
	/** What was last sent to DH: null = nothing yet (or the player's own setting). */
	private static Boolean hidden;

	private NimbusDhClouds() {
	}

	/** Called every client tick; only talks to DH when the answer changes. graphics().genericRendering() is deprecated with no replacement yet. */
	@SuppressWarnings("deprecation")
	public static void update() {
		if (!DH_LOADED) return;
		NimbusConfig config = NimbusConfigFile.active();
		boolean nimbusDraws = !config.useVanillaClouds
				&& !(NimbusIrisCompat.isShaderPackInUse() && config.shaderMode == NimbusConfig.ShaderMode.VANILLA);
		if (Boolean.valueOf(nimbusDraws).equals(hidden)) return;
		try {
			var configs = com.seibel.distanthorizons.api.DhApi.Delayed.configs;
			if (configs == null) return; // DH not ready yet, try next tick
			var clouds = configs.graphics().genericRendering().cloudRenderingEnabled();
			if (nimbusDraws) clouds.setValue(false, "Nimbus");
			else clouds.clearValue();
			hidden = nimbusDraws;
		} catch (Throwable t) {
			hidden = nimbusDraws; // an API that doesn't match: stop trying
		}
	}
}
