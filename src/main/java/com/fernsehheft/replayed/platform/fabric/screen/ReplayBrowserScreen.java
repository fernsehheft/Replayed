package com.fernsehheft.replayed.platform.fabric.screen;

import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.storage.ReplayCodec;
import com.fernsehheft.replayed.core.storage.ReplayLibrary;
import com.fernsehheft.replayed.platform.fabric.ReplayedFabricClient;
import com.fernsehheft.replayed.platform.fabric.death.DeathTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;
import java.util.Locale;

/**
 * Lists saved replays with their death message, world and length, and lets the player play,
 * rename and delete them or open the replay folder.
 *
 * <p>In a world, saved replays are shown right there, at the recorded coordinates; in another world
 * or dimension the surroundings will not match, which the screen points out. From the main menu, a
 * replay opens in a temporary world with the recorded surroundings (see the replay theater).
 */
public class ReplayBrowserScreen extends Screen {
	private static final Logger LOGGER = LoggerFactory.getLogger("Replayed");
	private static final DateTimeFormatter DATE = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(Locale.getDefault());

	private static final int WHITE = 0xFFFFFFFF;
	private static final int GRAY = 0xFFA0A0A0;
	private static final int RED = 0xFFFF7070;
	private static final int YELLOW = 0xFFFFD060;

	private final Screen parent;
	private ReplayList list;
	private Button playButton;
	private Button renameButton;
	private Button deleteButton;
	private Component status = Component.empty();
	private int statusColor = GRAY;

	public ReplayBrowserScreen(Screen parent) {
		super(Component.translatable("replayed.browser.title"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		ReplayLibrary.Entry previouslySelected = list != null && list.getSelected() != null ? list.getSelected().entry : null;
		list = addRenderableWidget(new ReplayList(minecraft, width, height - 32 - 70, 32, 36));
		reload(previouslySelected);

		int row1 = height - 58;
		int row2 = height - 32;
		playButton = addRenderableWidget(Button.builder(Component.translatable("replayed.browser.play"), button -> playSelected())
				.bounds(width / 2 - 154, row1, 100, 20).build());
		renameButton = addRenderableWidget(Button.builder(Component.translatable("replayed.browser.rename"), button -> renameSelected())
				.bounds(width / 2 - 50, row1, 100, 20).build());
		deleteButton = addRenderableWidget(Button.builder(Component.translatable("replayed.browser.delete"), button -> deleteSelected())
				.bounds(width / 2 + 54, row1, 100, 20).build());
		addRenderableWidget(Button.builder(Component.translatable("replayed.browser.open_folder"), button -> openFolder())
				.bounds(width / 2 - 154, row2, 150, 20).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> onClose())
				.bounds(width / 2 + 4, row2, 150, 20).build());
		updateButtons();
	}

	/** Selects the replay at {@code index} (newest first). Also used by the in-game tests. */
	public void select(int index) {
		if (index >= 0 && index < list.children().size()) {
			list.setSelected(list.children().get(index));
		}
	}

	/** Number of listed replays. */
	public int replayCount() {
		return list.children().size();
	}

	private ReplayLibrary library() {
		return ReplayedFabricClient.get().storage().library();
	}

	private void reload(ReplayLibrary.Entry select) {
		List<ReplayLibrary.Entry> entries;
		try {
			entries = library().list();
		} catch (IOException e) {
			LOGGER.warn("Could not list replays", e);
			entries = List.of();
			setStatus(Component.translatable("replayed.browser.error", e.getMessage()), RED);
		}
		list.setEntries(entries, select);
	}

	private void updateButtons() {
		ReplayEntry selected = list.getSelected();
		boolean readable = selected != null && selected.entry.isReadable();
		// In a world the replay plays right there (if that place is loaded); from the main menu it
		// opens the theater.
		boolean inWorld = minecraft.level != null && minecraft.player != null;
		playButton.active = readable && (inWorld ? isLoadedHere(selected.entry.header()) : minecraft.level == null);
		renameButton.active = selected != null;
		deleteButton.active = selected != null;
		if (selected == null) {
			setStatus(list.children().isEmpty() ? Component.translatable("replayed.browser.empty") : Component.empty(), GRAY);
		} else if (!readable) {
			setStatus(Component.translatable("replayed.browser.unreadable", selected.entry.error()), RED);
		} else if (minecraft.level == null) {
			setStatus(selected.entry.header().hasWorld()
					? Component.translatable("replayed.browser.theater")
					: Component.translatable("replayed.browser.theater_no_world"), selected.entry.header().hasWorld() ? GRAY : YELLOW);
		} else {
			setStatus(surroundingsWarning(selected.entry.header()), YELLOW);
		}
	}

	/** Explains when the current world will not match the recorded surroundings. */
	private Component surroundingsWarning(ReplayCodec.Header header) {
		Minecraft client = minecraft;
		if (!isLoadedHere(header)) {
			return Component.translatable("replayed.browser.far_away",
					(int) header.death().x(), (int) header.death().y(), (int) header.death().z());
		}
		if (!header.metadata().worldName().equals(DeathTracker.worldName(client))) {
			return Component.translatable("replayed.browser.other_world", header.metadata().worldName());
		}
		if (!client.level.dimension().identifier().toString().equals(header.death().dimension())) {
			return Component.translatable("replayed.browser.other_dimension", header.death().dimension());
		}
		return Component.empty();
	}

	/** Whether the place of the death is loaded in the current world, so the replay has surroundings. */
	private boolean isLoadedHere(ReplayCodec.Header header) {
		return minecraft.level != null && minecraft.level.hasChunkAt(
				BlockPos.containing(header.death().x(), header.death().y(), header.death().z()));
	}

	private void setStatus(Component message, int color) {
		status = message;
		statusColor = color;
	}

	private void playSelected() {
		ReplayEntry selected = list.getSelected();
		if (selected == null || !playButton.active) {
			return;
		}
		try {
			Replay replay = library().load(selected.entry.file());
			if (minecraft.level == null) {
				ReplayedFabricClient.get().theater().open(minecraft, replay, this);
			} else {
				ReplayedFabricClient.get().controller().play(replay, this, true, true);
			}
		} catch (IOException | RuntimeException e) {
			LOGGER.warn("Could not load replay {}", selected.entry.file(), e);
			setStatus(Component.translatable("replayed.browser.unreadable", e.getMessage()), RED);
		}
	}

	private void renameSelected() {
		ReplayEntry selected = list.getSelected();
		if (selected == null) {
			return;
		}
		ReplayLibrary.Entry entry = selected.entry;
		minecraft.setScreen(new RenameReplayScreen(this, entry.name(), newName -> {
			try {
				library().rename(entry.file(), newName);
				reload(null);
			} catch (IOException e) {
				setStatus(Component.translatable("replayed.browser.error", e.getMessage()), RED);
			}
		}));
	}

	private void deleteSelected() {
		ReplayEntry selected = list.getSelected();
		if (selected == null) {
			return;
		}
		ReplayLibrary.Entry entry = selected.entry;
		minecraft.setScreen(new ConfirmScreen(confirmed -> {
			if (confirmed) {
				try {
					library().delete(entry.file());
				} catch (IOException e) {
					setStatus(Component.translatable("replayed.browser.error", e.getMessage()), RED);
				}
			}
			minecraft.setScreen(this);
		}, Component.translatable("replayed.browser.delete.title"),
				Component.translatable("replayed.browser.delete.message", entry.name())));
	}

	private void openFolder() {
		try {
			Files.createDirectories(library().directory());
			Util.getPlatform().openPath(library().directory());
		} catch (IOException e) {
			setStatus(Component.translatable("replayed.browser.error", e.getMessage()), RED);
		}
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
		super.render(graphics, mouseX, mouseY, delta);
		graphics.drawCenteredString(font, title, width / 2, 12, WHITE);
		if (!status.getString().isEmpty()) {
			graphics.drawCenteredString(font, status, width / 2, height - 72, statusColor);
		}
	}

	@Override
	public void onClose() {
		minecraft.setScreen(parent);
	}

	// List -----------------------------------------------------------------------------------------

	private final class ReplayList extends ObjectSelectionList<ReplayEntry> {
		ReplayList(Minecraft minecraft, int width, int height, int y, int itemHeight) {
			super(minecraft, width, height, y, itemHeight);
		}

		void setEntries(List<ReplayLibrary.Entry> entries, ReplayLibrary.Entry select) {
			clearEntries();
			ReplayEntry toSelect = null;
			for (ReplayLibrary.Entry entry : entries) {
				ReplayEntry row = new ReplayEntry(entry);
				addEntry(row);
				if (select != null && entry.file().equals(select.file())) {
					toSelect = row;
				}
			}
			setSelected(toSelect);
		}

		@Override
		public void setSelected(ReplayEntry entry) {
			super.setSelected(entry);
			if (playButton != null) {
				updateButtons();
			}
		}

		@Override
		public int getRowWidth() {
			return Math.min(340, width - 40);
		}
	}

	private final class ReplayEntry extends ObjectSelectionList.Entry<ReplayEntry> {
		private final ReplayLibrary.Entry entry;

		ReplayEntry(ReplayLibrary.Entry entry) {
			this.entry = entry;
		}

		@Override
		public void renderContent(GuiGraphics graphics, int mouseX, int mouseY, boolean hovered, float partialTick) {
			int x = getContentX() + 3;
			int y = getContentY() + 1;
			int right = getContentX() + getContentWidth() - 3;
			graphics.drawString(font, entry.name(), x, y, WHITE, false);
			ReplayCodec.Header header = entry.header();
			if (header == null) {
				graphics.drawString(font, Component.translatable("replayed.browser.unreadable_short"), x, y + 11, RED, false);
				return;
			}
			String date = DATE.format(Instant.ofEpochMilli(header.death().timestamp()).atZone(ZoneId.systemDefault()));
			graphics.drawString(font, date, right - font.width(date), y, GRAY, false);
			graphics.drawString(font, font.plainSubstrByWidth(header.death().message(), right - x), x, y + 11, RED, false);
			String details = header.metadata().worldName() + "  ·  " + dimensionName(header.death().dimension())
					+ "  ·  " + String.format(Locale.ROOT, "%.0f s", header.durationSeconds())
					+ "  ·  " + header.metadata().minecraftVersion();
			graphics.drawString(font, font.plainSubstrByWidth(details, right - x), x, y + 22, GRAY, false);
		}

		@Override
		public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
			list.setSelected(this);
			if (doubleClick) {
				playSelected();
			}
			return true;
		}

		@Override
		public Component getNarration() {
			return Component.literal(entry.name());
		}
	}

	private static String dimensionName(String dimensionId) {
		int colon = dimensionId.indexOf(':');
		String path = colon >= 0 ? dimensionId.substring(colon + 1) : dimensionId;
		return switch (path) {
			case "overworld" -> "Overworld";
			case "the_nether" -> "Nether";
			case "the_end" -> "End";
			default -> path;
		};
	}
}
