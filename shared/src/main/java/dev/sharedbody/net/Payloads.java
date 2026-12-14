package dev.sharedbody.net;

import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.body.SessionManager;
import dev.sharedbody.compat.Compat;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/** All custom packets. Client-to-server packets carry intent only; the server decides. */
public final class Payloads {
	private Payloads() {
	}

	/** Movement keys, sent only when they change. */
	public record MoveInput(int epoch, int seq, byte flags) implements CustomPacketPayload {
		public static final byte FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, SPRINT = 16;
		public static final Type<MoveInput> TYPE = new Type<>(Compat.id(SharedBodyMod.MOD_ID, "move_input"));
		public static final StreamCodec<FriendlyByteBuf, MoveInput> CODEC = CustomPacketPayload.codec(MoveInput::write, MoveInput::new);

		MoveInput(FriendlyByteBuf buf) {
			this(buf.readVarInt(), buf.readVarInt(), buf.readByte());
		}

		void write(FriendlyByteBuf buf) {
			buf.writeVarInt(epoch).writeVarInt(seq).writeByte(flags);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Raw mouse turn, in the same units as vanilla Entity.turn. */
	public record LookInput(int epoch, int seq, float yawDelta, float pitchDelta) implements CustomPacketPayload {
		public static final Type<LookInput> TYPE = new Type<>(Compat.id(SharedBodyMod.MOD_ID, "look_input"));
		public static final StreamCodec<FriendlyByteBuf, LookInput> CODEC = CustomPacketPayload.codec(LookInput::write, LookInput::new);

		LookInput(FriendlyByteBuf buf) {
			this(buf.readVarInt(), buf.readVarInt(), buf.readFloat(), buf.readFloat());
		}

		void write(FriendlyByteBuf buf) {
			buf.writeVarInt(epoch).writeVarInt(seq).writeFloat(yawDelta).writeFloat(pitchDelta);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	/** Server to client: who owns what, valid for the given epoch. Empty owners means no session. */
	public record OwnershipSync(boolean active, int epoch, java.util.List<java.util.UUID> owners) implements CustomPacketPayload {
		public static final Type<OwnershipSync> TYPE = new Type<>(Compat.id(SharedBodyMod.MOD_ID, "ownership"));
		public static final StreamCodec<FriendlyByteBuf, OwnershipSync> CODEC = CustomPacketPayload.codec(OwnershipSync::write, OwnershipSync::new);

		OwnershipSync(FriendlyByteBuf buf) {
			this(buf.readBoolean(), buf.readVarInt(), readOwners(buf));
		}

		private static java.util.List<java.util.UUID> readOwners(FriendlyByteBuf buf) {
			int n = buf.readVarInt();
			java.util.List<java.util.UUID> list = new java.util.ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(buf.readUUID());
			}
			return list;
		}

		void write(FriendlyByteBuf buf) {
			buf.writeBoolean(active).writeVarInt(epoch).writeVarInt(owners.size());
			owners.forEach(buf::writeUUID);
		}

		@Override
		public Type<? extends CustomPacketPayload> type() {
			return TYPE;
		}
	}

	public static void register() {
		Compat.registerC2S(MoveInput.TYPE, MoveInput.CODEC);
		Compat.registerC2S(LookInput.TYPE, LookInput.CODEC);
		Compat.registerS2C(OwnershipSync.TYPE, OwnershipSync.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(MoveInput.TYPE, (payload, ctx) ->
			SessionManager.onMove(ctx.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(LookInput.TYPE, (payload, ctx) ->
			SessionManager.onLook(ctx.player(), payload));
	}
}
