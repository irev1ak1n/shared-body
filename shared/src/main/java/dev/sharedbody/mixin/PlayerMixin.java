package dev.sharedbody.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.sharedbody.body.ViewerLink;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Player.class)
public abstract class PlayerMixin {
	/** The body ticks its own inventory; a linked participant must not tick it a second time. */
	@WrapOperation(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;tick()V"))
	private void sharedbody$skipSharedInventoryTick(Inventory inventory, Operation<Void> original) {
		if (ViewerLink.of((Player) (Object) this) == null) {
			original.call(inventory);
		}
	}

	/** Saving a linked participant writes their own items, never the shared body's. */
	@WrapOperation(method = "addAdditionalSaveData", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Inventory;save(Lnet/minecraft/world/level/storage/ValueOutput$TypedOutputList;)V"))
	private void sharedbody$saveOwnInventory(Inventory inventory, ValueOutput.TypedOutputList<net.minecraft.world.ItemStackWithSlot> list, Operation<Void> original) {
		ViewerLink link = ViewerLink.of((Player) (Object) this);
		original.call(link != null ? link.original() : inventory, list);
	}
}
