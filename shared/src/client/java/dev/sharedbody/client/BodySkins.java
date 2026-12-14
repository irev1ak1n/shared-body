package dev.sharedbody.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.compat.Compat;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** Holds the composed skins sent by the server, keyed by the body's entity id. */
public final class BodySkins {
	private static final Map<Integer, PlayerSkin> SKINS = new HashMap<>();
	private static final Map<Integer, Identifier> TEXTURES = new HashMap<>();
	private static int counter;

	private BodySkins() {
	}

	public static PlayerSkin forEntity(int entityId) {
		return SKINS.get(entityId);
	}

	public static void accept(int entityId, byte[] png) {
		Minecraft mc = Minecraft.getInstance();
		try {
			NativeImage image = NativeImage.read(png);
			Identifier id = Compat.id(SharedBodyMod.MOD_ID, "body_skin/" + entityId + "_" + (counter++));
			mc.getTextureManager().register(id, new DynamicTexture(() -> "sharedbody body skin", image));
			Identifier old = TEXTURES.put(entityId, id);
			if (old != null) {
				mc.getTextureManager().release(old);
			}
			SKINS.put(entityId, new PlayerSkin(new ClientAsset.ResourceTexture(id, id), null, null, PlayerModelType.WIDE, true));
		} catch (IOException | RuntimeException e) {
			SharedBodyMod.LOGGER.warn("Could not use the body skin: {}", e.toString());
		}
	}

	public static void clear() {
		Minecraft mc = Minecraft.getInstance();
		for (Identifier id : TEXTURES.values()) {
			mc.getTextureManager().release(id);
		}
		TEXTURES.clear();
		SKINS.clear();
	}
}
