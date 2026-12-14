package dev.sharedbody.client.mixin;

import dev.sharedbody.client.BodySkins;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerSkin;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayer.class)
public abstract class AbstractClientPlayerMixin {
	/** The shared body wears the composed skin instead of its placeholder profile's. */
	@Inject(method = "getSkin", at = @At("RETURN"), cancellable = true)
	private void sharedbody$bodySkin(CallbackInfoReturnable<PlayerSkin> cir) {
		PlayerSkin skin = BodySkins.forEntity(((AbstractClientPlayer) (Object) this).getId());
		if (skin != null) {
			cir.setReturnValue(skin);
		}
	}
}
