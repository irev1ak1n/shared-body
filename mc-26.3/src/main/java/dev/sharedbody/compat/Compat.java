package dev.sharedbody.compat;

import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** Everything that differs between Minecraft versions lives in a class like this one. */
public final class Compat {
	private Compat() {
	}

	public static Identifier id(String namespace, String path) {
		return Identifier.fromNamespaceAndPath(namespace, path);
	}

	public static void snapTo(ServerPlayer player, double x, double y, double z, float yaw, float pitch) {
		player.snapTo(x, y, z, yaw, pitch);
	}

	public static void teleport(ServerPlayer player, net.minecraft.server.level.ServerLevel level, double x, double y, double z, float yaw, float pitch) {
		player.teleportTo(level, x, y, z, java.util.Set.of(), yaw, pitch, true);
	}

	public static net.minecraft.core.BlockPos spawnPos(net.minecraft.server.level.ServerLevel level) {
		return level.getRespawnData().pos();
	}

	public static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void registerC2S(
		net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<T> type,
		net.minecraft.network.codec.StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, T> codec) {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(type, codec);
	}

	public static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void registerS2C(
		net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<T> type,
		net.minecraft.network.codec.StreamCodec<? super net.minecraft.network.RegistryFriendlyByteBuf, T> codec) {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(type, codec);
	}

	/** Server operators (moderator level) may control any session. */
	public static boolean isModerator(net.minecraft.commands.CommandSourceStack source) {
		return source.permissions().hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_MODERATOR);
	}

	public static void swing(LivingEntity entity, InteractionHand hand) {
		entity.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
	}

	public static InteractionResult interactOn(net.minecraft.world.entity.player.Player player, Entity target, InteractionHand hand, Vec3 at) {
		return player.interactOn(target, hand, at);
	}

	public static void overlayMessage(ServerPlayer player, Component text) {
		player.sendOverlayMessage(text);
	}

	public static void dropItem(ServerPlayer player, ItemStack stack) {
		player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
	}

	/** Shift-clicks a menu slot, as a player would. Used by tests. */
	public static void quickMove(net.minecraft.world.inventory.AbstractContainerMenu menu, int slot, net.minecraft.world.entity.player.Player player) {
		menu.clicked(slot, 0, net.minecraft.world.inventory.ContainerInput.QUICK_MOVE, player);
	}

	public static boolean hasTag(net.minecraft.world.entity.Entity entity, String tag) {
		return entity.entityTags().contains(tag);
	}
}
