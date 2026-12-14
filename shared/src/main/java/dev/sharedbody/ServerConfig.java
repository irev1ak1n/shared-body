package dev.sharedbody;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.sharedbody.core.SessionConfig;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

/** Server settings in config/sharedbody.json. Every new session starts from these values. */
public final class ServerConfig {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("sharedbody.json");
	private static ServerConfig instance = new ServerConfig();

	/** Minutes between automatic shuffles. 0 turns it off. */
	public int shuffleMinutes = 10;
	/** REDISTRIBUTE_LEAVER or FULL_RESHUFFLE. */
	public String leavePolicy = "REDISTRIBUTE_LEAVER";
	/** DISTRIBUTE or DROP. */
	public String endInventoryPolicy = "DISTRIBUTE";
	public int reconnectGraceSeconds = 120;

	public static ServerConfig get() {
		return instance;
	}

	public static void load() {
		try {
			if (Files.exists(FILE)) {
				ServerConfig loaded = GSON.fromJson(Files.readString(FILE), ServerConfig.class);
				if (loaded != null) {
					instance = loaded;
				}
			}
			Files.writeString(FILE, GSON.toJson(instance));
		} catch (IOException | RuntimeException e) {
			SharedBodyMod.LOGGER.warn("Could not read {}: {}", FILE, e.getMessage());
		}
	}

	/** A fresh session config from the file, with bad values replaced by defaults. */
	public SessionConfig newSession() {
		SessionConfig c = new SessionConfig();
		c.shuffleMinutes = Math.max(0, Math.min(1440, shuffleMinutes));
		c.reconnectGraceSeconds = Math.max(0, reconnectGraceSeconds);
		try {
			c.leavePolicy = SessionConfig.LeavePolicy.valueOf(leavePolicy);
		} catch (IllegalArgumentException ignored) {
		}
		try {
			c.endInventoryPolicy = SessionConfig.EndInventoryPolicy.valueOf(endInventoryPolicy);
		} catch (IllegalArgumentException ignored) {
		}
		return c;
	}
}
