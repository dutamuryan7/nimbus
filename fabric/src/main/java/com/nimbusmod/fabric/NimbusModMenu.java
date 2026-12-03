package com.nimbusmod.fabric;

import com.nimbusmod.client.gui.NimbusConfigScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** "Config" button in Mod Menu. Only loaded when Mod Menu is installed. */
public class NimbusModMenu implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return NimbusConfigScreen::new;
	}
}
