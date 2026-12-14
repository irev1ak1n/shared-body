package dev.sharedbody.mixin;

import dev.sharedbody.body.BodyPlayer;
import dev.sharedbody.body.SessionManager;
import dev.sharedbody.body.ViewerLink;
import net.minecraft.world.entity.Entity;
import java.util.OptionalInt;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.trading.MerchantOffers;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Screens the body would open have no client, so they are shown to whoever owns
 * Crafting / Inventory instead. Nobody owns it for a moment? Then nothing opens.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMixin {
	@Inject(method = "openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;", at = @At("HEAD"), cancellable = true)
	private void sharedbody$redirectOpenMenu(MenuProvider provider, CallbackInfoReturnable<OptionalInt> cir) {
		if ((Object) this instanceof BodyPlayer body) {
			ServerPlayer owner = SessionManager.inventoryOwnerOf(body);
			cir.setReturnValue(owner == null ? OptionalInt.empty() : owner.openMenu(provider));
		}
	}

	@Inject(method = "sendMerchantOffers", at = @At("HEAD"), cancellable = true)
	private void sharedbody$redirectOffers(int containerId, MerchantOffers offers, int level, int xp, boolean showProgress, boolean canRestock, CallbackInfo ci) {
		if ((Object) this instanceof BodyPlayer body) {
			ServerPlayer owner = SessionManager.inventoryOwnerOf(body);
			if (owner != null) {
				owner.sendMerchantOffers(containerId, offers, level, xp, showProgress, canRestock);
			}
			ci.cancel();
		}
	}

	@Inject(method = "openHorseInventory", at = @At("HEAD"), cancellable = true)
	private void sharedbody$redirectHorse(AbstractHorse horse, Container container, CallbackInfo ci) {
		if ((Object) this instanceof BodyPlayer body) {
			ServerPlayer owner = SessionManager.inventoryOwnerOf(body);
			if (owner != null) {
				owner.openHorseInventory(horse, container);
			}
			ci.cancel();
		}
	}

	@Inject(method = "openItemGui", at = @At("HEAD"), cancellable = true)
	private void sharedbody$redirectBook(ItemStack stack, InteractionHand hand, CallbackInfo ci) {
		if ((Object) this instanceof BodyPlayer body) {
			ServerPlayer owner = SessionManager.inventoryOwnerOf(body);
			if (owner != null) {
				owner.openItemGui(stack, hand);
			}
			ci.cancel();
		}
	}

	/** A participant pressing sneak must not drop out of the body's view. */
	@Inject(method = "setCamera", at = @At("HEAD"), cancellable = true)
	private void sharedbody$keepCamera(Entity entity, CallbackInfo ci) {
		if (entity == (Object) this && ViewerLink.of((ServerPlayer) (Object) this) != null) {
			ci.cancel();
		}
	}
}
