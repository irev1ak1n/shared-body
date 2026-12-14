package dev.sharedbody.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.authlib.GameProfile;
import dev.sharedbody.body.BodyPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerList.class)
public abstract class PlayerListMixin {
	/** After the body dies, vanilla builds a plain ServerPlayer; keep it a BodyPlayer. */
	@WrapOperation(method = "respawn", at = @At(value = "NEW", target = "(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/server/level/ServerLevel;Lcom/mojang/authlib/GameProfile;Lnet/minecraft/server/level/ClientInformation;)Lnet/minecraft/server/level/ServerPlayer;"))
	private ServerPlayer sharedbody$respawnAsBody(MinecraftServer server, ServerLevel level, GameProfile profile, ClientInformation info,
	                                              Operation<ServerPlayer> original, @Local(argsOnly = true) ServerPlayer old) {
		return old instanceof BodyPlayer ? new BodyPlayer(server, level, profile) : original.call(server, level, profile, info);
	}

	/** No "joined the game" chat line for the body. */
	@WrapOperation(method = "placeNewPlayer", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;broadcastSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
	private void sharedbody$quietBodyJoin(PlayerList list, Component message, boolean overlay, Operation<Void> original,
	                                      @Local(argsOnly = true) ServerPlayer player) {
		if (!(player instanceof BodyPlayer)) {
			original.call(list, message, overlay);
		}
	}

	/** The body is temporary and never gets a playerdata file. */
	@Inject(method = "save", at = @At("HEAD"), cancellable = true)
	private void sharedbody$neverSaveBody(ServerPlayer player, CallbackInfo ci) {
		if (player instanceof BodyPlayer) {
			ci.cancel();
		}
	}
}
