package dev.sharedbody.mixin;

import dev.sharedbody.body.BodyPlayer;
import dev.sharedbody.body.SessionManager;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(AbstractVillager.class)
public abstract class AbstractVillagerMixin {
	/**
	 * A trade screen is only valid for the player who is trading. The body has no screen, so the
	 * person who owns Crafting / Inventory becomes the trader.
	 */
	@ModifyVariable(method = "setTradingPlayer", at = @At("HEAD"), argsOnly = true)
	private Player sharedbody$traderIsTheOwner(Player player) {
		return player instanceof BodyPlayer body ? SessionManager.inventoryOwnerOf(body) : player;
	}
}
