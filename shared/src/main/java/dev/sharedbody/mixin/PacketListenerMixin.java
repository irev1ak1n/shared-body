package dev.sharedbody.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sharedbody.body.SessionManager;
import dev.sharedbody.body.ViewerLink;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Participants are spectators watching the body, so vanilla would ignore their clicks.
 * Container packets are let through only for the owner of Crafting / Inventory; every
 * other action a participant could send for themselves is dropped.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class PacketListenerMixin {
	@Shadow
	public ServerPlayer player;

	@WrapOperation(method = {"handleContainerClick", "handleContainerButtonClick", "handlePlaceRecipe", "handleContainerSlotStateChanged"},
		at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;isSpectator()Z"), require = 0)
	private boolean sharedbody$notSpectatorForContainers(ServerPlayer p, Operation<Boolean> original) {
		return ViewerLink.of(p) != null ? false : original.call(p);
	}

	@Inject(method = {"handleContainerClick", "handleContainerButtonClick", "handlePlaceRecipe", "handleContainerSlotStateChanged",
		"handleRenameItem", "handleSelectTrade", "handleSetBeaconPacket"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void sharedbody$gateContainerPackets(Packet<?> packet, CallbackInfo ci) {
		if (ViewerLink.of(player) != null && !SessionManager.mayUseInventory(player)) {
			player.containerMenu.sendAllDataToRemote();
			ci.cancel();
		}
	}

	@Inject(method = {"handleInteract", "handleUseItemOn", "handleUseItem", "handlePlayerAction", "handleSetCarriedItem",
		"handlePickItemFromBlock", "handlePickItemFromEntity"}, at = @At("HEAD"), cancellable = true, require = 0)
	private void sharedbody$dropOwnActions(Packet<?> packet, CallbackInfo ci) {
		if (ViewerLink.of(player) != null) {
			ci.cancel();
		}
	}
}
