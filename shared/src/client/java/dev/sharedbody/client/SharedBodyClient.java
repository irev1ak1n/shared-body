package dev.sharedbody.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.core.Category;
import dev.sharedbody.net.Payloads;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/**
 * Reads the keys the player is allowed to use and sends them as intent. The server decides
 * what actually happens, so a client that sends anything else gets ignored.
 */
public final class SharedBodyClient implements ClientModInitializer {
	/** Dev switch for automated tests: acts as if the forward key were held. */
	private static final boolean AUTOWALK = Boolean.getBoolean("sharedbody.autowalk");

	private static KeyMapping toggleHud;
	private static KeyMapping toggleOthers;

	private static int seq;
	private static byte lastMove, lastJumpCrouch;
	private static boolean lastAttack, lastUse, lastSwap, lastDrop;
	private static final boolean[] lastHotbar = new boolean[9];
	/** After a shuffle a key that is still held must be released and pressed again. */
	private static final boolean[] armed = new boolean[Category.COUNT];
	private static float pendingYaw, pendingPitch;
	private static int pendingScroll;
	private static int syncedEpoch = -1;

	@Override
	public void onInitializeClient() {
		ClientConfig.load();
		toggleHud = ClientCompat.registerKey(new KeyMapping("key.sharedbody.toggle_hud", InputConstants.KEY_F7, KeyMapping.Category.MISC));
		toggleOthers = ClientCompat.registerKey(new KeyMapping("key.sharedbody.toggle_others", InputConstants.KEY_F8, KeyMapping.Category.MISC));

		ClientPlayNetworking.registerGlobalReceiver(Payloads.SessionSync.TYPE, (payload, ctx) -> {
			UUID self = ctx.client().player == null ? null : ctx.client().player.getUUID();
			ClientState.apply(payload, self);
			if (payload.epoch() != syncedEpoch) {
				syncedEpoch = payload.epoch();
				resetHeldState();
			}
			dev.sharedbody.SharedBodyMod.LOGGER.info("[client] session sync active={} epoch={} mine='{}'", payload.active(), payload.epoch(),
				self == null ? "" : ClientState.summaryFor(self));
		});
		ClientPlayNetworking.registerGlobalReceiver(Payloads.TimerSync.TYPE, (payload, ctx) -> ClientState.applyTimer(payload.epoch(), payload.shuffleSecondsLeft()));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.BodyStatus.TYPE, (payload, ctx) -> ClientState.applyStatus(payload));
		ClientPlayNetworking.registerGlobalReceiver(Payloads.SkinSync.TYPE, (payload, ctx) -> BodySkins.accept(payload.entityId(), payload.png()));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BodySkins.clear();
			ClientState.reset();
			syncedEpoch = -1;
		});
		ClientTickEvents.END_CLIENT_TICK.register(SharedBodyClient::tick);
		HudRenderer.register();
		loadDevTools();
	}

	private static void resetHeldState() {
		lastMove = lastJumpCrouch = 0;
		lastAttack = lastUse = lastSwap = lastDrop = false;
		java.util.Arrays.fill(lastHotbar, false);
		java.util.Arrays.fill(armed, false);
		pendingYaw = pendingPitch = 0;
		pendingScroll = 0;
	}

	public static boolean active() {
		return ClientState.active();
	}

	public static boolean owns(Category c) {
		LocalPlayer p = Minecraft.getInstance().player;
		return p != null && ClientState.owns(c, p.getUUID());
	}

	/** Called from the mouse mixin: collects turning to send as one packet per tick. */
	public static void addLook(double yaw, double pitch) {
		if (owns(Category.LOOKING)) {
			pendingYaw += (float) yaw;
			pendingPitch += (float) pitch;
		}
	}

	/** Called from the scroll mixin; returns true if the scroll was used. */
	public static boolean addScroll(double amount) {
		if (!ClientState.active()) {
			return false;
		}
		if (owns(Category.HOTBAR) && amount != 0) {
			pendingScroll += amount > 0 ? 1 : -1;
		}
		return true;
	}

	/** Armed once the owner has let go of everything in the category. */
	private static boolean ready(Category c, boolean anyDown) {
		if (!armed[c.ordinal()] && !anyDown) {
			armed[c.ordinal()] = true;
		}
		return armed[c.ordinal()];
	}

	private static void tick(Minecraft mc) {
		LocalPlayer player = mc.player;
		if (player == null) {
			return;
		}
		while (toggleHud.consumeClick()) {
			ClientConfig.get().hudVisible = !ClientConfig.get().hudVisible;
			ClientConfig.save();
		}
		while (toggleOthers.consumeClick()) {
			ClientConfig.get().showOthers = !ClientConfig.get().showOthers;
			ClientConfig.save();
		}
		if (!ClientState.active()) {
			return;
		}
		ClientState.tick();
		boolean inScreen = ClientCompat.screen(mc) != null;
		if (inScreen && !owns(Category.CRAFTING_INVENTORY) && ClientCompat.isContainerScreen(mc)) {
			ClientCompat.closeScreen(mc);
		}
		var o = mc.options;

		boolean fwd = !inScreen && o.keyUp.isDown(), back = !inScreen && o.keyDown.isDown();
		boolean left = !inScreen && o.keyLeft.isDown(), right = !inScreen && o.keyRight.isDown(), sprint = !inScreen && o.keySprint.isDown();
		if (owns(Category.MOVEMENT)) {
			byte flags = 0;
			if (fwd) flags |= Payloads.MoveInput.FORWARD;
			if (back) flags |= Payloads.MoveInput.BACK;
			if (left) flags |= Payloads.MoveInput.LEFT;
			if (right) flags |= Payloads.MoveInput.RIGHT;
			if (sprint) flags |= Payloads.MoveInput.SPRINT;
			if (ready(Category.MOVEMENT, flags != 0)) {
				if (AUTOWALK) flags |= Payloads.MoveInput.FORWARD;
				if (flags != lastMove) {
					lastMove = flags;
					ClientPlayNetworking.send(new Payloads.MoveInput(ClientState.epoch(), ++seq, flags));
				}
			}
		}
		if (owns(Category.JUMP_CROUCH)) {
			byte flags = 0;
			if (!inScreen && o.keyJump.isDown()) flags |= Payloads.JumpCrouchInput.JUMP;
			if (!inScreen && o.keyShift.isDown()) flags |= Payloads.JumpCrouchInput.SNEAK;
			if (ready(Category.JUMP_CROUCH, flags != 0) && flags != lastJumpCrouch) {
				lastJumpCrouch = flags;
				ClientPlayNetworking.send(new Payloads.JumpCrouchInput(ClientState.epoch(), ++seq, flags));
			}
		}
		if (owns(Category.ATTACK_BREAK)) {
			boolean down = !inScreen && o.keyAttack.isDown();
			if (ready(Category.ATTACK_BREAK, down) && down != lastAttack) {
				lastAttack = down;
				ClientPlayNetworking.send(new Payloads.AttackInput(ClientState.epoch(), ++seq, down));
			}
		}
		if (owns(Category.PLACE_INTERACT)) {
			boolean down = !inScreen && o.keyUse.isDown();
			if (ready(Category.PLACE_INTERACT, down) && down != lastUse) {
				lastUse = down;
				ClientPlayNetworking.send(new Payloads.UseInput(ClientState.epoch(), ++seq, down));
			}
		}
		if (owns(Category.HOTBAR)) {
			tickHotbar(mc, inScreen);
		}
		if (owns(Category.LOOKING) && (pendingYaw != 0 || pendingPitch != 0)) {
			ClientPlayNetworking.send(new Payloads.LookInput(ClientState.epoch(), ++seq, pendingYaw, pendingPitch));
		}
		pendingYaw = pendingPitch = 0;
	}

	private static void tickHotbar(Minecraft mc, boolean inScreen) {
		var o = mc.options;
		for (int i = 0; i < 9; i++) {
			boolean down = !inScreen && o.keyHotbarSlots[i].isDown();
			if (down && !lastHotbar[i]) {
				ClientPlayNetworking.send(new Payloads.HotbarInput(ClientState.epoch(), ++seq, Payloads.HotbarInput.SELECT, i));
			}
			lastHotbar[i] = down;
		}
		boolean swap = !inScreen && o.keySwapOffhand.isDown();
		if (swap && !lastSwap) {
			ClientPlayNetworking.send(new Payloads.HotbarInput(ClientState.epoch(), ++seq, Payloads.HotbarInput.SWAP_HANDS, 0));
		}
		lastSwap = swap;
		boolean drop = !inScreen && o.keyDrop.isDown();
		if (drop && !lastDrop) {
			boolean all = ClientCompat.controlDown(mc);
			ClientPlayNetworking.send(new Payloads.HotbarInput(ClientState.epoch(), ++seq, all ? Payloads.HotbarInput.DROP_ALL : Payloads.HotbarInput.DROP, 0));
		}
		lastDrop = drop;
		while (pendingScroll != 0) {
			int dir = pendingScroll > 0 ? 1 : -1;
			pendingScroll -= dir;
			ClientPlayNetworking.send(new Payloads.HotbarInput(ClientState.epoch(), ++seq, Payloads.HotbarInput.SCROLL, dir));
		}
	}

	/** The auto-connect helper is left out of the release jar, so it is looked up by name. */
	private static void loadDevTools() {
		if (System.getProperty("sharedbody.autoconnect") == null) {
			return;
		}
		try {
			Class<?> type = Class.forName("dev.sharedbody.client.DevAutoConnect");
			var install = type.getDeclaredMethod("install");
			install.setAccessible(true);
			install.invoke(null);
		} catch (ReflectiveOperationException e) {
			SharedBodyMod.LOGGER.error("Could not start the auto-connect helper", e);
		}
	}
}
