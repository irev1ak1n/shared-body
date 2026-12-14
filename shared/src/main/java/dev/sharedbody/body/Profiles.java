package dev.sharedbody.body;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;

/** Small helpers for game profiles and their skin data. */
public final class Profiles {
	private Profiles() {
	}

	public static GameProfile bodyProfile(UUID id) {
		return new GameProfile(id, "SharedBody");
	}

	private static JsonObject skinObject(GameProfile profile) {
		for (Property p : profile.properties().get("textures")) {
			try {
				String json = new String(Base64.getDecoder().decode(p.value()), StandardCharsets.UTF_8);
				JsonObject skin = JsonParser.parseString(json).getAsJsonObject()
					.getAsJsonObject("textures").getAsJsonObject("SKIN");
				if (skin != null) {
					return skin;
				}
			} catch (RuntimeException e) {
				return null;
			}
		}
		return null;
	}

	/** The player's skin URL, or an empty string if the profile has none. */
	public static String skinUrl(GameProfile profile) {
		JsonObject skin = skinObject(profile);
		return skin != null && skin.has("url") ? skin.get("url").getAsString() : "";
	}

	public static boolean isSlim(GameProfile profile) {
		JsonObject skin = skinObject(profile);
		if (skin == null || !skin.has("metadata")) {
			return false;
		}
		JsonObject meta = skin.getAsJsonObject("metadata");
		return meta.has("model") && "slim".equals(meta.get("model").getAsString());
	}
}
