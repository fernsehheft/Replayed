package com.fernsehheft.replayed.platform.fabric.screen;

import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.SpriteIconButton;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Small icon button on the title screen, left of "Singleplayer", that opens the saved replays.
 * It mirrors the language button, which sits at the same distance left of "Options".
 */
public final class TitleScreenButton {
	private static final Identifier ICON = Identifier.fromNamespaceAndPath("replayed", "icon/replays");

	private TitleScreenButton() {
	}

	public static void add(Minecraft client, Screen titleScreen, int width, int height) {
		SpriteIconButton button = SpriteIconButton.builder(Component.translatable("replayed.browser.title"),
						pressed -> client.setScreen(new ReplayBrowserScreen(titleScreen)), true)
				.width(20)
				.sprite(ICON, 15, 15)
				.withTootip()
				.build();
		button.setPosition(width / 2 - 124, height / 4 + 48);
		Screens.getButtons(titleScreen).add(button);
	}
}
