package com.fernsehheft.replayed.platform.fabric.screen;

import com.fernsehheft.replayed.core.camera.CameraMode;
import com.fernsehheft.replayed.core.config.ReplayMode;
import com.fernsehheft.replayed.core.config.ReplayedConfig;
import com.fernsehheft.replayed.core.config.TransitionStyle;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.mojang.serialization.Codec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.Options;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;
import java.util.function.IntFunction;

/**
 * Settings screen, opened from Mod Menu or with {@code /replayed config}.
 *
 * <p>Built from vanilla option widgets so it looks and behaves like the game's own settings. Edits
 * go to a copy of the config, which is saved and applied when the screen closes.
 */
public class ReplayedConfigScreen extends OptionsSubScreen {
	private final ReplayedConfig working;

	public ReplayedConfigScreen(Screen parent) {
		super(parent, Minecraft.getInstance().options, Component.translatable("replayed.config.title"));
		this.working = ReplayedFabricClient.get().config().copy();
	}

	@Override
	protected void addOptions() {
		list.addHeader(Component.translatable("replayed.config.section.sequence"));
		list.addSmall(
				enumOption("replayMode", Arrays.asList(ReplayMode.values()), working.replayMode,
						mode -> mode.name().toLowerCase(Locale.ROOT), value -> working.replayMode = value),
				intOption("startDelay", 0, ReplayedConfig.MAX_START_DELAY_TICKS, working.postDeathTicks,
						ReplayedConfigScreen::seconds, value -> working.postDeathTicks = value));
		list.addSmall(
				enumOption("introAnimation", Arrays.asList(TransitionStyle.values()), working.introAnimation,
						TransitionStyle::id, value -> working.introAnimation = value),
				intOption("introLength", ReplayedConfig.MIN_TRANSITION_TICKS, ReplayedConfig.MAX_TRANSITION_TICKS,
						working.introTicks, ReplayedConfigScreen::seconds, value -> working.introTicks = value));
		list.addSmall(
				enumOption("outroAnimation", Arrays.stream(TransitionStyle.values()).filter(TransitionStyle::usableAsOutro).toList(),
						working.outroAnimation, TransitionStyle::id, value -> working.outroAnimation = value),
				intOption("outroLength", ReplayedConfig.MIN_TRANSITION_TICKS, ReplayedConfig.MAX_TRANSITION_TICKS,
						working.outroTicks, ReplayedConfigScreen::seconds, value -> working.outroTicks = value));

		list.addHeader(Component.translatable("replayed.config.section.overlay"));
		list.addSmall(
				enumOption("defaultCamera", Arrays.asList(CameraMode.values()), working.defaultCamera,
						CameraMode::id, value -> working.defaultCamera = value),
				booleanOption("cinematicBars", working.cinematicBars, value -> working.cinematicBars = value),
				booleanOption("showDeathMessage", working.showDeathMessage, value -> working.showDeathMessage = value),
				booleanOption("showTime", working.showTime, value -> working.showTime = value));

		list.addHeader(Component.translatable("replayed.config.section.recording"));
		list.addSmall(
				intOption("bufferSeconds", ReplayedConfig.MIN_BUFFER_SECONDS, ReplayedConfig.MAX_BUFFER_SECONDS,
						working.bufferSeconds, value -> Component.translatable("replayed.config.unit.seconds", value),
						value -> working.bufferSeconds = value),
				intOption("entityRadius", ReplayedConfig.MIN_ENTITY_RADIUS, ReplayedConfig.MAX_ENTITY_RADIUS,
						working.entityRadius, value -> Component.translatable("replayed.config.unit.blocks", value),
						value -> working.entityRadius = value),
				booleanOption("recordItems", working.recordItems, value -> working.recordItems = value));

		list.addHeader(Component.translatable("replayed.config.section.saving"));
		list.addSmall(
				CycleButton.onOffBuilder(working.autoSave)
						.withTooltip(value -> Tooltip.create(Component.translatable("replayed.config.autoSave.tooltip")))
						.create(Component.translatable("replayed.config.autoSave"), (button, value) -> working.autoSave = value),
				Button.builder(Component.translatable("replayed.config.browser"),
						button -> minecraft.setScreen(new ReplayBrowserScreen(this))).build());
	}

	@Override
	public void removed() {
		super.removed();
		ReplayedFabricClient.get().applyConfig(working.sanitize());
	}

	// Option builders -----------------------------------------------------------------------------

	private static String key(String name) {
		return "replayed.config." + name;
	}

	private static <T> OptionInstance.TooltipSupplier<T> tooltip(String name) {
		return OptionInstance.cachedConstantTooltip(Component.translatable(key(name) + ".tooltip"));
	}

	private static OptionInstance<Boolean> booleanOption(String name, boolean initial, Consumer<Boolean> setter) {
		return OptionInstance.createBoolean(key(name), tooltip(name), initial, setter);
	}

	private static <T extends Enum<T>> OptionInstance<T> enumOption(String name, List<T> values, T initial,
			java.util.function.Function<T, String> id, Consumer<T> setter) {
		Codec<T> codec = Codec.STRING.xmap(text -> values.stream().filter(v -> v.name().equals(text)).findFirst().orElse(initial), Enum::name);
		return new OptionInstance<>(
				key(name),
				tooltip(name),
				// Cycle buttons put "caption: " in front by themselves, so only the value is returned.
				(caption, value) -> Component.translatable(key(name) + "." + id.apply(value)),
				new OptionInstance.Enum<>(values, codec),
				initial,
				setter);
	}

	private static OptionInstance<Integer> intOption(String name, int min, int max, int initial,
			IntFunction<Component> label, Consumer<Integer> setter) {
		return new OptionInstance<>(
				key(name),
				tooltip(name),
				(caption, value) -> Options.genericValueLabel(caption, label.apply(value)),
				new OptionInstance.IntRange(min, max),
				initial,
				setter);
	}

	private static Component seconds(int ticks) {
		return Component.translatable("replayed.config.unit.seconds", String.format(Locale.ROOT, "%.2f", ticks / 20.0F)
				.replaceAll("0+$", "").replaceAll("\\.$", ""));
	}
}
