package dev.sharedbody.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sharedbody.client.SharedBodyClient;
import net.minecraft.client.MouseHandler;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(MouseHandler.class)
public abstract class MouseHandlerMixin {
	/** In a shared body the local player only watches: turning goes to the server instead. */
	@WrapOperation(method = "turnPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;turn(DD)V"))
	private void sharedbody$redirectTurn(LocalPlayer player, double yaw, double pitch, Operation<Void> original) {
		if (SharedBodyClient.active()) {
			SharedBodyClient.addLook(yaw, pitch);
		} else {
			original.call(player, yaw, pitch);
		}
	}
}
