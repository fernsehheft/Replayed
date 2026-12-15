package com.fernsehheft.replayed.platform.fabric.command;

import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.record.FrameRingBuffer;
import com.fernsehheft.replayed.core.record.ReplayRecorder;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayBrowserScreen;
import com.fernsehheft.replayed.platform.fabric.screen.ReplayedConfigScreen;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;

import java.util.Locale;

import static net.fabricmc.fabric.api.client.command.v2.ClientCommandManager.literal;

/**
 * Client-side {@code /replayed} command.
 *
 * <ul>
 *     <li>{@code /replayed buffer}: debug information about the recording buffer</li>
 *     <li>{@code /replayed play}: plays the replay of the most recent death again</li>
 *     <li>{@code /replayed stop}: stops the replay that is playing</li>
 *     <li>{@code /replayed config}: opens the settings</li>
 *     <li>{@code /replayed browser}: lists saved replays</li>
 * </ul>
 */
public final class ReplayedCommands {
	private ReplayedCommands() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext context) {
		dispatcher.register(literal("replayed")
				.then(literal("buffer").executes(ReplayedCommands::buffer))
				.then(literal("play").executes(ReplayedCommands::play))
				.then(literal("stop").executes(ReplayedCommands::stop))
				.then(literal("config").executes(ReplayedCommands::config))
				.then(literal("browser").executes(ReplayedCommands::browser)));
	}

	private static int buffer(CommandContext<FabricClientCommandSource> context) {
		ReplayRecorder recorder = ReplayedFabricClient.get().recorder();
		FrameRingBuffer buffer = recorder.buffer();
		TickFrame newest = buffer.newest();
		int entitiesNow = newest == null ? 0 : newest.count;
		double seconds = buffer.size() / 20.0;
		context.getSource().sendFeedback(Component.literal(String.format(Locale.ROOT,
				"[Replayed] state=%s, frames=%d/%d (%.1fs), entities in last frame=%d, tracked entities=%d, strings=%d, ~%.1f KiB",
				recorder.state(), buffer.size(), buffer.capacity(), seconds, entitiesNow,
				recorder.trackedEntityCount(), recorder.strings().size(), buffer.estimateBytes() / 1024.0)));
		Replay last = recorder.lastReplay();
		if (last != null) {
			context.getSource().sendFeedback(Component.literal(String.format(Locale.ROOT,
					"[Replayed] last death: \"%s\" (%s, damage=%s, killer=%s), %d frames, %d entities",
					last.death().message(), last.death().cause().shortName(), last.death().damageTypeId(),
					last.death().killerName(), last.frameCount(), last.entities().size())));
		}
		return buffer.size();
	}

	private static int play(CommandContext<FabricClientCommandSource> context) {
		Replay last = ReplayedFabricClient.get().recorder().lastReplay();
		if (last == null) {
			context.getSource().sendError(Component.translatable("replayed.message.no_replay"));
			return 0;
		}
		ReplayedFabricClient.get().controller().play(last, null);
		return 1;
	}

	private static int config(CommandContext<FabricClientCommandSource> context) {
		// Opened on the next tick: the chat screen closes itself after running a command.
		Minecraft client = context.getSource().getClient();
		client.schedule(() -> client.setScreen(new ReplayedConfigScreen(null)));
		return 1;
	}

	private static int browser(CommandContext<FabricClientCommandSource> context) {
		Minecraft client = context.getSource().getClient();
		client.schedule(() -> client.setScreen(new ReplayBrowserScreen(null)));
		return 1;
	}

	private static int stop(CommandContext<FabricClientCommandSource> context) {
		ReplayedFabricClient.get().controller().stop();
		return 1;
	}
}
