package dev.sharedbody.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.sharedbody.SharedBodyMod;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Client-only settings, stored in config/sharedbody-client.json. */
public final class ClientConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sharedbody-client.json");
	private static ClientConfig instance = new ClientConfig();

	public boolean hudVisible = true;
	public boolean showOthers = true;
	public boolean showBodyStatus = true;
	public int hudX = 4;
	public int hudY = 4;

	public static ClientConfig get() {
		return instance;
	}

	public static void load() {
		try {
			if (Files.exists(FILE)) {
				ClientConfig loaded = GSON.fromJson(Files.readString(FILE), ClientConfig.class);
				if (loaded != null) {
					instance = loaded;
				}
			} else {
				save();
			}
		} catch (IOException | RuntimeException e) {
			SharedBodyMod.LOGGER.warn("Could not read {}: {}", FILE, e.getMessage());
		}
	}

	public static void save() {
		try {
			Files.writeString(FILE, GSON.toJson(instance));
		} catch (IOException e) {
			SharedBodyMod.LOGGER.warn("Could not write {}: {}", FILE, e.getMessage());
		}
	}
}
