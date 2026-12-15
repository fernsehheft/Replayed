package com.fernsehheft.replayed.platform.fabric.compat;

import com.fernsehheft.replayed.platform.fabric.screen.ReplayedConfigScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Opens the Replayed settings from Mod Menu. Only loaded when Mod Menu is installed. */
public class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return ReplayedConfigScreen::new;
	}
}
