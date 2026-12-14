package dev.sharedbody.body;

import dev.sharedbody.compat.Compat;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/**
 * Turns held attack and use keys into the same server calls a vanilla client would trigger:
 * attacking, mining a block over several ticks, placing, interacting and using items.
 */
final class ActionPack {
	private static final int USE_REPEAT_TICKS = 4;
	private static final int BREAK_DELAY_TICKS = 5;

	private final BodyPlayer body;

	boolean attackHeld;
	boolean useHeld;

	private boolean attackJustPressed;
	private boolean useJustPressed;
	private BlockPos miningPos;
	private float miningProgress;
	private int breakDelay;
	private int useCooldown;
	private int sequence;

	ActionPack(BodyPlayer body) {
		this.body = body;
	}

	void setAttack(boolean held) {
		if (held && !attackHeld) {
			attackJustPressed = true;
		}
		attackHeld = held;
	}

	void setUse(boolean held) {
		if (held && !useHeld) {
			useJustPressed = true;
		}
		useHeld = held;
	}

	/** Safely ends everything in progress. Used when ownership changes or the session ends. */
	void reset() {
		attackHeld = false;
		attackJustPressed = false;
		useHeld = false;
		useJustPressed = false;
		abortMining();
		if (body.isUsingItem()) {
			body.stopUsingItem();
		}
		useCooldown = 0;
		breakDelay = 0;
	}

	void tick() {
		if (body.isDeadOrDying()) {
			return;
		}
		tickAttack();
		tickUse();
	}

	private void tickAttack() {
		boolean pressed = attackJustPressed;
		attackJustPressed = false;
		if (breakDelay > 0) {
			breakDelay--;
		}
		if (!attackHeld) {
			abortMining();
			return;
		}
		if (body.isUsingItem()) {
			return;
		}
		HitResult hit = BodyPicker.pick(body);
		if (hit instanceof EntityHitResult entityHit) {
			abortMining();
			if (pressed) {
				attackEntity(entityHit.getEntity());
			}
			return;
		}
		if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
			mine(blockHit, pressed);
		} else {
			abortMining();
			if (pressed) {
				Compat.swing(body, InteractionHand.MAIN_HAND);
				body.resetAttackStrengthTicker();
			}
		}
	}

	private void attackEntity(Entity target) {
		body.attack(target);
		Compat.swing(body, InteractionHand.MAIN_HAND);
		body.resetAttackStrengthTicker();
	}

	private void mine(BlockHitResult hit, boolean pressed) {
		BlockPos pos = hit.getBlockPos();
		Direction face = hit.getDirection();
		if (breakDelay > 0 && miningPos == null) {
			return;
		}
		if (miningPos != null && !miningPos.equals(pos)) {
			abortMining();
		}
		if (miningPos == null) {
			if (body.level().getBlockState(pos).isAir()) {
				return;
			}
			miningPos = pos.immutable();
			miningProgress = 0f;
			body.gameMode.handleBlockBreakAction(pos, Action.START_DESTROY_BLOCK, face, body.level().getMaxY(), ++sequence);
			if (body.level().getBlockState(pos).isAir()) {
				miningPos = null;
				breakDelay = BREAK_DELAY_TICKS;
				Compat.swing(body, InteractionHand.MAIN_HAND);
				return;
			}
		}
		BlockState state = body.level().getBlockState(pos);
		if (state.isAir()) {
			miningPos = null;
			breakDelay = BREAK_DELAY_TICKS;
			return;
		}
		miningProgress += state.getDestroyProgress(body, body.level(), pos);
		Compat.swing(body, InteractionHand.MAIN_HAND);
		if (miningProgress >= 1f) {
			body.gameMode.handleBlockBreakAction(pos, Action.STOP_DESTROY_BLOCK, face, body.level().getMaxY(), ++sequence);
			miningPos = null;
			miningProgress = 0f;
			breakDelay = BREAK_DELAY_TICKS;
		}
	}

	private void abortMining() {
		if (miningPos != null) {
			body.gameMode.handleBlockBreakAction(miningPos, Action.ABORT_DESTROY_BLOCK, Direction.DOWN, body.level().getMaxY(), ++sequence);
			miningPos = null;
			miningProgress = 0f;
		}
	}

	private void tickUse() {
		boolean pressed = useJustPressed;
		useJustPressed = false;
		if (useCooldown > 0) {
			useCooldown--;
		}
		if (!useHeld) {
			if (body.isUsingItem()) {
				body.releaseUsingItem();
			}
			return;
		}
		if (body.isUsingItem()) {
			return;
		}
		if (pressed || useCooldown == 0) {
			useOnce();
			useCooldown = USE_REPEAT_TICKS;
		}
	}

	/** One right-click: entity interaction, then block use or placement, then plain item use. */
	private void useOnce() {
		HitResult hit = BodyPicker.pick(body);
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack stack = body.getItemInHand(hand);
			if (hit instanceof EntityHitResult entityHit) {
				InteractionResult r = Compat.interactOn(body, entityHit.getEntity(), hand, entityHit.getLocation());
				if (r.consumesAction()) {
					Compat.swing(body, hand);
					return;
				}
			} else if (hit instanceof BlockHitResult blockHit && hit.getType() == HitResult.Type.BLOCK) {
				InteractionResult r = body.gameMode.useItemOn(body, body.level(), stack, hand, blockHit);
				if (r.consumesAction()) {
					Compat.swing(body, hand);
					return;
				}
			}
			if (!stack.isEmpty()) {
				InteractionResult r = body.gameMode.useItem(body, body.level(), stack, hand);
				if (r.consumesAction()) {
					Compat.swing(body, hand);
					return;
				}
			}
		}
	}
}
