package com.fernsehheft.replayed.platform.fabric.input;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.resources.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Replay keys. They appear in the vanilla Controls menu under "Replayed" and can be rebound there.
 *
 * <p>A replay runs inside a screen, where vanilla does not process key mappings, so the replay
 * screen checks them itself with {@link KeyMapping#matches}.
 */
public final class ReplayedKeys {
	private static final KeyMapping.Category CATEGORY = KeyMapping.Category.register(Identifier.fromNamespaceAndPath("replayed", "replay"));

	// Video player style defaults. Space is also the jump key; both can share it because replay keys
	// are only read while a replay is open, where the game ignores movement keys.
	public static final KeyMapping PAUSE = register("play_pause", GLFW.GLFW_KEY_SPACE);
	public static final KeyMapping SLOWER = register("speed_down", GLFW.GLFW_KEY_LEFT);
	public static final KeyMapping FASTER = register("speed_up", GLFW.GLFW_KEY_RIGHT);
	public static final KeyMapping SEEK_BACK = register("step_back", GLFW.GLFW_KEY_J);
	public static final KeyMapping SEEK_FORWARD = register("step_forward", GLFW.GLFW_KEY_L);
	public static final KeyMapping RESTART = register("restart", GLFW.GLFW_KEY_R);
	public static final KeyMapping NEXT_CAMERA = register("next_camera", GLFW.GLFW_KEY_C);
	public static final KeyMapping SAVE = register("save", GLFW.GLFW_KEY_K);
	/** Opens the saved replays from anywhere in game. Unbound by default. */
	public static final KeyMapping OPEN_BROWSER = register("open_browser", GLFW.GLFW_KEY_UNKNOWN);

	private ReplayedKeys() {
	}

	/** Forces class loading, which registers all keys. Call once during client initialization. */
	public static void init() {
	}

	private static KeyMapping register(String name, int key) {
		return KeyBindingHelper.registerKeyBinding(
				new KeyMapping("key.replayed." + name, InputConstants.Type.KEYSYM, key, CATEGORY));
	}
}
