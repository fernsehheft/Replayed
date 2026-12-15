package com.fernsehheft.replayed.platform.fabric.theater;

import com.fernsehheft.replayed.core.data.WorldSnapshot;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.GenericMessageScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.WorldOpenFlows;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorPresets;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.LevelStorageSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Watches a saved replay from the main menu.
 *
 * <p>A replay needs a world to be shown in, so the theater creates a temporary singleplayer world
 * (an empty void world in its own folder, never listed among the player's worlds), rebuilds the
 * recorded surroundings from the replay's {@link WorldSnapshot}, and plays the replay there. When
 * the replay ends, the world is left and deleted, and the replay browser opens again.
 *
 * <pre>
 *   IDLE -> CREATING -> PREPARING (server places blocks) -> WAITING (chunks reach the client)
 *        -> PLAYING -> LEAVING -> CLOSING -> IDLE
 * </pre>
 */
public final class ReplayTheater {
	private static final String LEVEL_ID = "theater";
	/** Block updates are skipped entirely: water and lava do not flow, nothing pops off, nothing spreads. */
	private static final int PLACE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE
			| Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_ON_PLACE;
	/** Ticks to wait after the chunks arrived, so they are meshed before the replay starts. */
	private static final int SETTLE_TICKS = 20;
	/** Give up if the world never becomes ready. */
	private static final int TIMEOUT_TICKS = 20 * 30;

	private enum State {
		IDLE,
		CREATING,
		PREPARING,
		WAITING,
		PLAYING,
		/** Exit requested; performed at the end of the next tick. */
		LEAVING,
		/** Disconnecting; the game keeps ticking while the world saves, so nothing may react. */
		CLOSING
	}

	private final Path savesDirectory;
	private State state = State.IDLE;

	private void setState(State next) {
		if (state != next) {
			ReplayedFabricClient.LOGGER.info("Replay theater: {} -> {}", state, next);
			state = next;
		}
	}
	private Replay replay;
	private Screen returnScreen;
	private volatile boolean prepared;
	private int waitTicks;

	public ReplayTheater() {
		this.savesDirectory = FabricLoader.getInstance().getGameDir().resolve("replayed").resolve("theater");
	}

	/** Whether a theater world is being opened, played in or closed. */
	public boolean isActive() {
		return state != State.IDLE;
	}

	/**
	 * Opens a temporary world and plays the replay in it. Only possible from outside a world.
	 *
	 * @param returnScreen screen shown after the theater closed again (usually the replay browser)
	 */
	public void open(Minecraft client, Replay replay, Screen returnScreen) {
		if (state != State.IDLE || client.level != null) {
			return;
		}
		deleteWorld();
		this.replay = replay;
		this.returnScreen = returnScreen;
		this.prepared = false;
		this.waitTicks = 0;
		setState(State.CREATING);

		GameRules rules = new GameRules(FeatureFlags.DEFAULT_FLAGS);
		rules.set(GameRules.ADVANCE_TIME, false, null);
		rules.set(GameRules.ADVANCE_WEATHER, false, null);
		rules.set(GameRules.SPAWN_MOBS, false, null);
		rules.set(GameRules.RANDOM_TICK_SPEED, 0, null);
		rules.set(GameRules.FIRE_SPREAD_RADIUS_AROUND_PLAYER, 0, null);
		LevelSettings settings = new LevelSettings(Component.translatable("replayed.theater.world_name").getString(),
				GameType.SPECTATOR, false, Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT);

		new WorldOpenFlows(client, LevelStorageSource.createDefault(savesDirectory))
				.createFreshLevel(LEVEL_ID, settings, new WorldOptions(0L, false, false), ReplayTheater::voidWorld, returnScreen);
	}

	/** An empty world: the void preset of the superflat generator. */
	private static WorldDimensions voidWorld(HolderLookup.Provider registries) {
		FlatLevelGeneratorSettings voidSettings = registries.lookupOrThrow(Registries.FLAT_LEVEL_GENERATOR_PRESET)
				.getOrThrow(FlatLevelGeneratorPresets.THE_VOID).value().settings();
		return WorldPresets.createFlatWorldDimensions(registries).replaceOverworldGenerator(registries, new FlatLevelSource(voidSettings));
	}

	/** Called when the client joined a world. */
	public void onJoin(Minecraft client) {
		if (state != State.CREATING) {
			return;
		}
		MinecraftServer server = client.getSingleplayerServer();
		if (server == null) {
			return;
		}
		setState(State.PREPARING);
		client.setScreen(new TheaterLoadingScreen());
		server.execute(() -> {
			try {
				prepare(server);
			} catch (RuntimeException e) {
				ReplayedFabricClient.reportError("replay theater", e);
			} finally {
				prepared = true;
			}
		});
	}

	/** Server thread: rebuild the surroundings, set the time of day, move the player to the scene. */
	private void prepare(MinecraftServer server) {
		ServerLevel level = server.overworld();
		WorldSnapshot world = replay.world();
		if (world != null) {
			HolderLookup<Block> blocks = level.registryAccess().lookupOrThrow(Registries.BLOCK);
			BlockState[] palette = new BlockState[world.palette().size()];
			for (int i = 0; i < palette.length; i++) {
				palette[i] = parse(blocks, world.palette().get(i));
			}
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int y = 0; y < world.sizeY(); y++) {
				for (int z = 0; z < world.sizeZ(); z++) {
					for (int x = 0; x < world.sizeX(); x++) {
						BlockState state = palette[world.blocks()[world.index(x, y, z)]];
						if (!state.isAir()) {
							level.setBlock(pos.set(world.minX() + x, world.minY() + y, world.minZ() + z), state, PLACE_FLAGS);
						}
					}
				}
			}
			// Anything that still got scheduled (fire, fluids) is dropped, so the scene stays frozen.
			BoundingBox box = new BoundingBox(world.minX(), world.minY(), world.minZ(),
					world.minX() + world.sizeX() - 1, world.minY() + world.sizeY() - 1, world.minZ() + world.sizeZ() - 1);
			level.getBlockTicks().clearArea(box);
			level.getFluidTicks().clearArea(box);
			level.setDayTime(world.dayTime());
		} else {
			level.setDayTime(6000L);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			player.setGameMode(GameType.SPECTATOR);
			player.teleportTo(level, replay.death().x(), replay.death().y() + 2.0, replay.death().z(), Set.of(), 0.0F, 30.0F, true);
		}
	}

	private static BlockState parse(HolderLookup<Block> blocks, String state) {
		try {
			return BlockStateParser.parseForBlock(blocks, state, false).blockState();
		} catch (CommandSyntaxException | RuntimeException e) {
			// A block from a mod or version that is not present: leave the spot empty.
			return Blocks.AIR.defaultBlockState();
		}
	}

	/** Called at the end of every client tick. */
	public void tick(Minecraft client) {
		switch (state) {
			case CREATING, PREPARING -> {
				if (state == State.CREATING && client.level == null && client.screen == returnScreen && waitTicks > 5) {
					// Creating the world failed; the game already went back to the return screen.
					setState(State.IDLE);
					replay = null;
				} else if (++waitTicks > TIMEOUT_TICKS) {
					leave(client);
				} else if (state == State.PREPARING && prepared) {
					setState(State.WAITING);
					waitTicks = 0;
				}
			}
			case WAITING -> {
				waitTicks++;
				if (waitTicks % 100 == 0 && client.player != null) {
					ReplayedFabricClient.LOGGER.info("Replay theater waiting: chunk loaded={}, player at {}",
							client.level != null && client.level.hasChunkAt(BlockPos.containing(replay.death().x(), replay.death().y(), replay.death().z())),
							client.player.position());
				}
				boolean ready = client.level != null && client.player != null
						&& client.level.hasChunkAt(BlockPos.containing(replay.death().x(), replay.death().y(), replay.death().z()))
						&& client.player.distanceToSqr(replay.death().x(), replay.death().y(), replay.death().z()) < 64.0;
				if (ready && waitTicks >= SETTLE_TICKS) {
					setState(State.PLAYING);
					ReplayedFabricClient.get().controller().play(replay, new TheaterExitScreen(this), true, false);
				} else if (waitTicks > TIMEOUT_TICKS) {
					leave(client);
				}
			}
			default -> {
			}
		}
	}

	/** Called by the screen shown after the replay: leave and delete the temporary world. */
	void requestExit() {
		if (state == State.PLAYING || state == State.WAITING) {
			setState(State.LEAVING);
		}
	}

	/** Performs a requested exit; called from the end of the client tick, outside any screen code. */
	public void processExit(Minecraft client) {
		if (state == State.LEAVING) {
			leave(client);
		}
	}

	private void leave(Minecraft client) {
		setState(State.CLOSING);
		if (client.level != null) {
			client.level.disconnect(Component.empty());
		}
		client.disconnectWithSavingScreen();
		deleteWorld();
		setState(State.IDLE);
		replay = null;
		client.setScreen(returnScreen);
	}

	/** The player left the world some other way (quit, crash of the integrated server, ...). */
	public void onDisconnect() {
		// Loading a world starts with a disconnect to clean up the previous one; that one is expected.
		if (state != State.IDLE && state != State.CREATING && state != State.LEAVING && state != State.CLOSING) {
			setState(State.IDLE);
			replay = null;
		}
	}

	private void deleteWorld() {
		Path world = savesDirectory.resolve(LEVEL_ID);
		if (!Files.exists(world)) {
			return;
		}
		try (Stream<Path> files = Files.walk(world)) {
			for (Path file : files.sorted(Comparator.reverseOrder()).toList()) {
				Files.deleteIfExists(file);
			}
		} catch (IOException e) {
			ReplayedFabricClient.LOGGER.warn("Could not delete the temporary replay world {}", world, e);
		}
	}

	/** Shown while the temporary world is being prepared. Does not pause the game. */
	private static final class TheaterLoadingScreen extends GenericMessageScreen {
		TheaterLoadingScreen() {
			super(Component.translatable("replayed.theater.preparing"));
		}

		@Override
		public boolean isPauseScreen() {
			return false;
		}

		@Override
		public boolean shouldCloseOnEsc() {
			return false;
		}
	}
}
