package com.fernsehheft.replayed.platform.fabric.storage;

import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.storage.ReplayLibrary;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.SystemToast;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Saves replays to {@code .minecraft/replayed/} on a background thread, so writing a file never
 * causes a hitch, and remembers which replays were already saved so they are not stored twice.
 */
public final class ReplayStorage {
	private static final Logger LOGGER = LoggerFactory.getLogger("Replayed");
	private static final SystemToast.SystemToastId TOAST = new SystemToast.SystemToastId();

	private final ReplayLibrary library;
	private final ExecutorService executor = Executors.newSingleThreadExecutor(runnable -> {
		Thread thread = new Thread(runnable, "Replayed save");
		thread.setDaemon(true);
		return thread;
	});
	/** Replays already written (or being written). Weak, so old replays can be garbage collected. */
	private final Map<Replay, Path> saved = Collections.synchronizedMap(new WeakHashMap<>());
	private final Set<Replay> saving = Collections.synchronizedSet(Collections.newSetFromMap(new WeakHashMap<>()));

	public ReplayStorage() {
		this(new ReplayLibrary(FabricLoader.getInstance().getGameDir().resolve("replayed")));
	}

	public ReplayStorage(ReplayLibrary library) {
		this.library = library;
	}

	public ReplayLibrary library() {
		return library;
	}

	/** Whether the replay has been saved or is being saved right now. */
	public boolean isSaved(Replay replay) {
		return saved.containsKey(replay) || saving.contains(replay);
	}

	/**
	 * Writes the replay in the background. Does nothing if it was already saved.
	 *
	 * @param notify show a toast once the file is written
	 */
	public void saveAsync(Replay replay, boolean notify) {
		if (replay == null || !saving.add(replay) || saved.containsKey(replay)) {
			return;
		}
		executor.execute(() -> {
			try {
				Path file = library.save(replay);
				saved.put(replay, file);
				LOGGER.info("Saved replay to {}", file);
				if (notify) {
					toast(Component.translatable("replayed.toast.saved"), Component.literal(ReplayLibrary.displayName(file)));
				}
			} catch (Exception e) {
				LOGGER.error("Could not save replay", e);
				toast(Component.translatable("replayed.toast.save_failed"), Component.literal(String.valueOf(e.getMessage())));
			} finally {
				saving.remove(replay);
			}
		});
	}

	private static void toast(Component title, Component message) {
		Minecraft client = Minecraft.getInstance();
		client.execute(() -> SystemToast.addOrUpdate(client.getToastManager(), TOAST, title, message));
	}
}
