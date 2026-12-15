package com.fernsehheft.replayed.platform.fabric.config;

import com.fernsehheft.replayed.core.config.ReplayedConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/** Reads and writes {@code config/replayed.json}. */
public final class ConfigStore {
	private static final Logger LOGGER = LoggerFactory.getLogger("Replayed");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private final Path file;

	public ConfigStore() {
		this(FabricLoader.getInstance().getConfigDir().resolve("replayed.json"));
	}

	public ConfigStore(Path file) {
		this.file = file;
	}

	/** Loads the config, falling back to defaults (and writing them) if the file is missing or broken. */
	public ReplayedConfig load() {
		if (Files.isRegularFile(file)) {
			try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
				ReplayedConfig config = GSON.fromJson(reader, ReplayedConfig.class);
				if (config != null) {
					return config.sanitize();
				}
			} catch (IOException | JsonParseException e) {
				LOGGER.warn("Could not read {}, using defaults", file, e);
			}
		}
		ReplayedConfig defaults = new ReplayedConfig();
		save(defaults);
		return defaults;
	}

	public void save(ReplayedConfig config) {
		try {
			Files.createDirectories(file.getParent());
			try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
				GSON.toJson(config, writer);
			}
		} catch (IOException e) {
			LOGGER.warn("Could not write {}", file, e);
		}
	}
}
