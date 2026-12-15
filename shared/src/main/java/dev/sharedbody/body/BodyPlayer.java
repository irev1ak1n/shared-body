package dev.sharedbody.body;

import com.mojang.authlib.GameProfile;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;

/**
 * The one authoritative body. A real ServerPlayer with no client: the server computes its
 * movement and actions from the input state below instead of trusting position packets.
 */
public final class BodyPlayer extends ServerPlayer {
	private static final float SNEAK_FACTOR = 0.3f;
	private static final float USING_ITEM_FACTOR = 0.2f;

	public boolean forward, back, left, right, sprint;
	public boolean jump, sneak;
	private boolean lastJump;
	final ActionPack actions = new ActionPack(this);

	public BodyPlayer(MinecraftServer server, ServerLevel level, GameProfile profile) {
		super(server, level, profile, ClientInformation.createDefault());
	}

	public void setMovement(boolean forward, boolean back, boolean left, boolean right, boolean sprint) {
		this.forward = forward;
		this.back = back;
		this.left = left;
		this.right = right;
		this.sprint = sprint;
	}

	public void setJumpCrouch(boolean jump, boolean sneak) {
		this.jump = jump;
		this.sneak = sneak;
	}

	/** True while attack or use is held or a block is being mined. For tests. */
	public boolean actionsHeld() {
		return actions.attackHeld || actions.useHeld;
	}

	public void setAttackHeld(boolean held) {
		actions.setAttack(held);
	}

	public void setUseHeld(boolean held) {
		actions.setUse(held);
	}

	/** Releases every held input so nothing stays stuck after ownership changes. */
	public void clearInputs() {
		forward = back = left = right = sprint = false;
		jump = sneak = false;
		lastJump = false;
		actions.reset();
		xxa = 0;
		zza = 0;
		jumping = false;
		setSprinting(false);
		setShiftKeyDown(false);
		setLastClientInput(Input.EMPTY);
	}

	public void selectSlot(int slot) {
		if (slot >= 0 && slot < 9 && getInventory().getSelectedSlot() != slot) {
			if (isUsingItem()) {
				stopUsingItem();
			}
			getInventory().setSelectedSlot(slot);
		}
	}

	public void scrollSlot(int delta) {
		int slot = Math.floorMod(getInventory().getSelectedSlot() + (delta > 0 ? -1 : 1), 9);
		selectSlot(slot);
	}

	public void swapHands() {
		ItemStack off = getItemInHand(InteractionHand.OFF_HAND);
		setItemInHand(InteractionHand.OFF_HAND, getItemInHand(InteractionHand.MAIN_HAND));
		setItemInHand(InteractionHand.MAIN_HAND, off);
		stopUsingItem();
	}

	public void dropSelected(boolean all) {
		if (!isSpectator()) {
			drop(all);
		}
	}

	@Override
	public void tick() {
		if (!isDeadOrDying()) {
			actions.tick();
			startGlidingIfNeeded();
			if (sneak && isPassenger() && !lastSneakHandled) {
				lastSneakHandled = true;
				stopRiding();
			}
			if (!sneak) {
				lastSneakHandled = false;
			}
			setLastClientInput(new Input(forward, back, left, right, jump, sneak, sprint));
		}
		super.tick();
		doTick();
		// No client sends position packets, so keep the chunk map aware of where the body is.
		((ServerLevel) level()).getChunkSource().move(this);
	}

	private boolean lastSneakHandled;

	private void startGlidingIfNeeded() {
		if (jump && !lastJump && !onGround() && !isFallFlying() && !isInWater() && !isPassenger()) {
			tryToStartFallFlying();
		}
		lastJump = jump;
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
		setShiftKeyDown(sneak);
		float factor = 1f;
		if (isCrouching()) {
			factor *= SNEAK_FACTOR;
		}
		if (isUsingItem() && !isPassenger()) {
			factor *= USING_ITEM_FACTOR;
		}
		xxa = strafe * factor;
		zza = walk * factor;
		jumping = jump;

		boolean canSprint = forward && !isUsingItem() && !isCrouching() && getFoodData().getFoodLevel() > 6;
		if (sprint && canSprint) {
			setSprinting(true);
		} else if (!forward || !canSprint) {
			setSprinting(false);
		}
	}
}
