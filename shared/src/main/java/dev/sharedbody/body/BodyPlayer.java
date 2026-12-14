package dev.sharedbody.body;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * The one authoritative body. A real ServerPlayer with no client: the server
 * computes its movement from the input state below instead of trusting packets.
 */
public final class BodyPlayer extends ServerPlayer {
	public volatile boolean forward, back, left, right, sprint;

	public BodyPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
		super(server, level, profile, ClientInformation.createDefault());
	}

	public void clearInputs() {
		forward = back = left = right = sprint = false;
		xxa = 0;
		zza = 0;
		setSprinting(false);
	}

	@Override
	public void tick() {
		super.tick();
		doTick();
	}

	@Override
	protected void applyInput() {
		float strafe = (left ? 1f : 0f) - (right ? 1f : 0f);
		float walk = (forward ? 1f : 0f) - (back ? 1f : 0f);
		if (strafe != 0 && walk != 0) {
			float norm = (float) (1.0 / Math.sqrt(2.0));
			strafe *= norm;
			walk *= norm;
		}
		xxa = strafe;
		zza = walk;
		if (sprint && forward && !isUsingItem() && !isCrouching()) {
			setSprinting(true);
		} else if (!forward) {
			setSprinting(false);
		}
	}
}
