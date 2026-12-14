package dev.sharedbody.compat;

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
		net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, T> codec) {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.serverboundPlay().register(type, codec);
	}

	public static <T extends net.minecraft.network.protocol.common.custom.CustomPacketPayload> void registerS2C(
		net.minecraft.network.protocol.common.custom.CustomPacketPayload.Type<T> type,
		net.minecraft.network.codec.StreamCodec<net.minecraft.network.FriendlyByteBuf, T> codec) {
		net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry.clientboundPlay().register(type, codec);
	}
}
