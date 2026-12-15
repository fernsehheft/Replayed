package com.fernsehheft.replayed.platform.fabric.screen;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/** Small dialog with a text field to rename a saved replay. */
class RenameReplayScreen extends Screen {
	private final Screen parent;
	private final String initialName;
	private final Consumer<String> onDone;
	private EditBox nameField;

	RenameReplayScreen(Screen parent, String initialName, Consumer<String> onDone) {
		super(Component.translatable("replayed.browser.rename.title"));
		this.parent = parent;
		this.initialName = initialName;
		this.onDone = onDone;
	}

	@Override
	protected void init() {
		nameField = new EditBox(font, width / 2 - 100, height / 2 - 20, 200, 20, Component.translatable("replayed.browser.rename.title"));
		nameField.setMaxLength(64);
		nameField.setValue(nameField.getValue().isEmpty() ? initialName : nameField.getValue());
		addRenderableWidget(nameField);
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> confirm())
				.bounds(width / 2 - 100, height / 2 + 10, 98, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, button -> onClose())
				.bounds(width / 2 + 2, height / 2 + 10, 98, 20).build());
		setInitialFocus(nameField);
	}

	private void confirm() {
		String name = nameField.getValue().trim();
		minecraft.setScreen(parent);
		if (!name.isEmpty()) {
			onDone.accept(name);
		}
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.key() == GLFW.GLFW_KEY_ENTER || event.key() == GLFW.GLFW_KEY_KP_ENTER) {
			confirm();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredString(font, title, width / 2, height / 2 - 40, 0xFFFFFFFF);
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}
}
