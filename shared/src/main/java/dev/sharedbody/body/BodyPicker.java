package dev.sharedbody.body;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Works out what the body is looking at, using the server's own view of it. */
public final class BodyPicker {
	private BodyPicker() {
	}

	public static HitResult pick(BodyPlayer body) {
		Vec3 eye = body.getEyePosition();
		Vec3 look = body.getViewVector(1.0f);
		double blockRange = body.blockInteractionRange();
		double entityRange = body.entityInteractionRange();
		double reach = Math.max(blockRange, entityRange);

		BlockHitResult block = body.level().clip(new ClipContext(eye, eye.add(look.scale(blockRange)),
			ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, body));
		double blockDistSq = block.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : block.getLocation().distanceToSqr(eye);

		Vec3 end = eye.add(look.scale(reach));
		AABB box = body.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0);
		double limit = Math.min(entityRange * entityRange, blockDistSq);
		EntityHitResult entity = ProjectileUtil.getEntityHitResult(body, eye, end, box,
			(Entity e) -> !e.isSpectator() && e.isPickable(), limit);

		if (entity != null && entity.getLocation().distanceToSqr(eye) <= entityRange * entityRange) {
			return entity;
		}
		return block;
	}
}
