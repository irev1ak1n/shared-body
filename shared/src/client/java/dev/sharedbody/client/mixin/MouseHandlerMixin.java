package dev.sharedbody.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sharedbody.client.SharedBodyClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	/** In a session, turning goes to the server (if you own Looking) and never turns your own head. */
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void sharedbody$redirectLook(LocalPlayer player, double yaw, double pitch, Operation<Void> original) {
		if (SharedBodyClient.active()) {
			SharedBodyClient.addLook(yaw, pitch);
		} else {
			original.call(player, yaw, pitch);
		}
	}

	/** The wheel changes the body's hotbar slot instead of spectator fly speed. */
	@Inject(method = "onScroll", at = @At("HEAD"), cancellable = true)
	private void sharedbody$scroll(long window, double x, double y, CallbackInfo ci) {
		if (SharedBodyClient.active() && ((MouseHandler) (Object) this).isMouseGrabbed() && SharedBodyClient.addScroll(y)) {
			ci.cancel();
		}
	}
}
