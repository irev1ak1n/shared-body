package dev.sharedbody.client.mixin;

import dev.sharedbody.client.SharedBodyClient;
import net.minecraft.client.gui.components.spectator.SpectatorGui;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Spectator menu and hotbar are not wanted while you share a body. */
@Mixin(SpectatorGui.class)
public abstract class SpectatorGuiMixin {
	@Inject(method = "onHotbarSelected", at = @At("HEAD"), cancellable = true)
	private void sharedbody$noMenuSelect(int slot, CallbackInfo ci) {
		if (SharedBodyClient.active()) {
			ci.cancel();
		}
	}

	@Inject(method = "onHotbarActionKeyPressed", at = @At("HEAD"), cancellable = true)
	private void sharedbody$noMenuKey(CallbackInfo ci) {
		if (SharedBodyClient.active()) {
			ci.cancel();
		}
	}
}
