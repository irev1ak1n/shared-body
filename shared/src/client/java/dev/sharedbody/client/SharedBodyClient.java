package dev.sharedbody.client;

import dev.sharedbody.core.Category;
import dev.sharedbody.net.Payloads;
import java.util.List;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

public final class SharedBodyClient implements ClientModInitializer {
	/** Dev switch for automated tests: acts as if the forward key were held. */
	private static final boolean AUTOWALK = Boolean.getBoolean("sharedbody.autowalk");
	private static boolean active;
	private static int epoch;
	private static List<UUID> owners = List.of();
	private static int seq;
	private static byte lastMoveFlags;
	private static float pendingYaw, pendingPitch;

	@Override
	public void onInitializeClient() {
		ClientPlayNetworking.registerGlobalReceiver(Payloads.OwnershipSync.TYPE, (payload, ctx) -> {
			active = payload.active();
			epoch = payload.epoch();
			owners = payload.owners();
			dev.sharedbody.SharedBodyMod.LOGGER.info("[client] ownership sync active={} epoch={} movementOwnedByMe={} lookingOwnedByMe={}", active, epoch, owns(Category.MOVEMENT), owns(Category.LOOKING));
			lastMoveFlags = 0;
			pendingYaw = pendingPitch = 0;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> active = false);
		ClientTickEvents.END_CLIENT_TICK.register(SharedBodyClient::tick);
		DevAutoConnect.install();
	}

	public static boolean active() {
		return active;
	}

	public static boolean owns(Category c) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer p = mc.player;
		return active && p != null && c.ordinal() < owners.size() && owners.get(c.ordinal()).equals(p.getUUID());
	}

	/** Called from the mouse mixin: collects turning to send as one packet per tick. */
	public static void addLook(double yaw, double pitch) {
		if (owns(Category.LOOKING)) {
			pendingYaw += (float) yaw;
			pendingPitch += (float) pitch;
		}
	}

	private static void tick(Minecraft mc) {
		if (!active || mc.player == null) {
			return;
		}
		if (owns(Category.MOVEMENT)) {
			byte flags = 0;
			if (mc.options.keyUp.isDown()) flags |= Payloads.MoveInput.FORWARD;
			if (mc.options.keyDown.isDown()) flags |= Payloads.MoveInput.BACK;
			if (mc.options.keyLeft.isDown()) flags |= Payloads.MoveInput.LEFT;
			if (mc.options.keyRight.isDown()) flags |= Payloads.MoveInput.RIGHT;
			if (mc.options.keySprint.isDown()) flags |= Payloads.MoveInput.SPRINT;
			if (AUTOWALK) flags |= Payloads.MoveInput.FORWARD;
			if (flags != lastMoveFlags) {
				lastMoveFlags = flags;
				ClientPlayNetworking.send(new Payloads.MoveInput(epoch, ++seq, flags));
			}
		}
		if (pendingYaw != 0 || pendingPitch != 0) {
			ClientPlayNetworking.send(new Payloads.LookInput(epoch, ++seq, pendingYaw, pendingPitch));
			pendingYaw = pendingPitch = 0;
		}
	}
}
