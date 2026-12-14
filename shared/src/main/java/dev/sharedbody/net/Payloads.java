package dev.sharedbody.net;

import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.body.SessionManager;
import dev.sharedbody.compat.Compat;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Every custom packet. Client-to-server packets carry intent only and always include the
 * ownership epoch and a sequence number so the server can drop stale or reordered input.
 */
public final class Payloads {
	private Payloads() {
	}

	private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String path) {
		return new CustomPacketPayload.Type<>(Compat.id(SharedBodyMod.MOD_ID, path));
	}

	/** Movement keys, sent only when they change. */
	public record MoveInput(int epoch, int seq, byte flags) implements CustomPacketPayload {
		public static final byte FORWARD = 1, BACK = 2, LEFT = 4, RIGHT = 8, SPRINT = 16;
		public static final Type<MoveInput> TYPE = typeOf("move_input");
		public static final StreamCodec<FriendlyByteBuf, MoveInput> CODEC = CustomPacketPayload.codec(MoveInput::write, MoveInput::new);

		MoveInput(FriendlyByteBuf b) { this(b.readVarInt(), b.readVarInt(), b.readByte()); }
		void write(FriendlyByteBuf b) { b.writeVarInt(epoch).writeVarInt(seq).writeByte(flags); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** Jump and sneak state. */
	public record JumpCrouchInput(int epoch, int seq, byte flags) implements CustomPacketPayload {
		public static final byte JUMP = 1, SNEAK = 2;
		public static final Type<JumpCrouchInput> TYPE = typeOf("jump_crouch_input");
		public static final StreamCodec<FriendlyByteBuf, JumpCrouchInput> CODEC = CustomPacketPayload.codec(JumpCrouchInput::write, JumpCrouchInput::new);

		JumpCrouchInput(FriendlyByteBuf b) { this(b.readVarInt(), b.readVarInt(), b.readByte()); }
		void write(FriendlyByteBuf b) { b.writeVarInt(epoch).writeVarInt(seq).writeByte(flags); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** Raw mouse turn, in the same units as vanilla Entity.turn. */
	public record LookInput(int epoch, int seq, float yawDelta, float pitchDelta) implements CustomPacketPayload {
		public static final Type<LookInput> TYPE = typeOf("look_input");
		public static final StreamCodec<FriendlyByteBuf, LookInput> CODEC = CustomPacketPayload.codec(LookInput::write, LookInput::new);

		LookInput(FriendlyByteBuf b) { this(b.readVarInt(), b.readVarInt(), b.readFloat(), b.readFloat()); }
		void write(FriendlyByteBuf b) { b.writeVarInt(epoch).writeVarInt(seq).writeFloat(yawDelta).writeFloat(pitchDelta); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** Whether the attack/break key is held. */
	public record AttackInput(int epoch, int seq, boolean held) implements CustomPacketPayload {
		public static final Type<AttackInput> TYPE = typeOf("attack_input");
		public static final StreamCodec<FriendlyByteBuf, AttackInput> CODEC = CustomPacketPayload.codec(AttackInput::write, AttackInput::new);

		AttackInput(FriendlyByteBuf b) { this(b.readVarInt(), b.readVarInt(), b.readBoolean()); }
		void write(FriendlyByteBuf b) { b.writeVarInt(epoch).writeVarInt(seq).writeBoolean(held); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** Whether the place/interact/use key is held. */
	public record UseInput(int epoch, int seq, boolean held) implements CustomPacketPayload {
		public static final Type<UseInput> TYPE = typeOf("use_input");
		public static final StreamCodec<FriendlyByteBuf, UseInput> CODEC = CustomPacketPayload.codec(UseInput::write, UseInput::new);

		UseInput(FriendlyByteBuf b) { this(b.readVarInt(), b.readVarInt(), b.readBoolean()); }
		void write(FriendlyByteBuf b) { b.writeVarInt(epoch).writeVarInt(seq).writeBoolean(held); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** One-shot hotbar actions: select a slot, scroll, swap hands, drop. */
	public record HotbarInput(int epoch, int seq, byte action, int value) implements CustomPacketPayload {
		public static final byte SELECT = 0, SCROLL = 1, SWAP_HANDS = 2, DROP = 3, DROP_ALL = 4;
		public static final Type<HotbarInput> TYPE = typeOf("hotbar_input");
		public static final StreamCodec<FriendlyByteBuf, HotbarInput> CODEC = CustomPacketPayload.codec(HotbarInput::write, HotbarInput::new);

		HotbarInput(FriendlyByteBuf b) { this(b.readVarInt(), b.readVarInt(), b.readByte(), b.readVarInt()); }
		void write(FriendlyByteBuf b) { b.writeVarInt(epoch).writeVarInt(seq).writeByte(action).writeVarInt(value); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	public record Member(UUID id, String name, String skinUrl, boolean slim) {
	}

	/**
	 * Server to client: the full session picture. {@code owners} holds, per category ordinal,
	 * the index into {@code members}. An inactive sync means the player is no longer in a session.
	 */
	public record SessionSync(boolean active, boolean running, int epoch, int bodyEntityId, String name,
	                          int shuffleSecondsLeft, List<Member> members, List<Integer> owners) implements CustomPacketPayload {
		public static final Type<SessionSync> TYPE = typeOf("session_sync");
		public static final StreamCodec<FriendlyByteBuf, SessionSync> CODEC = CustomPacketPayload.codec(SessionSync::write, SessionSync::new);

		public static SessionSync inactive() {
			return new SessionSync(false, false, 0, -1, "", -1, List.of(), List.of());
		}

		SessionSync(FriendlyByteBuf b) {
			this(b.readBoolean(), b.readBoolean(), b.readVarInt(), b.readInt(), b.readUtf(64), b.readInt(), readMembers(b), readOwners(b));
		}

		private static List<Member> readMembers(FriendlyByteBuf b) {
			int n = b.readVarInt();
			List<Member> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(new Member(b.readUUID(), b.readUtf(32), b.readUtf(256), b.readBoolean()));
			}
			return list;
		}

		private static List<Integer> readOwners(FriendlyByteBuf b) {
			int n = b.readVarInt();
			List<Integer> list = new ArrayList<>(n);
			for (int i = 0; i < n; i++) {
				list.add(b.readVarInt());
			}
			return list;
		}

		void write(FriendlyByteBuf b) {
			b.writeBoolean(active).writeBoolean(running).writeVarInt(epoch).writeInt(bodyEntityId).writeUtf(name, 64).writeInt(shuffleSecondsLeft);
			b.writeVarInt(members.size());
			for (Member m : members) {
				b.writeUUID(m.id()).writeUtf(m.name(), 32).writeUtf(m.skinUrl(), 256).writeBoolean(m.slim());
			}
			b.writeVarInt(owners.size());
			owners.forEach(b::writeVarInt);
		}

		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** Cheap once-a-second countdown update. */
	public record TimerSync(int epoch, int shuffleSecondsLeft) implements CustomPacketPayload {
		public static final Type<TimerSync> TYPE = typeOf("timer_sync");
		public static final StreamCodec<FriendlyByteBuf, TimerSync> CODEC = CustomPacketPayload.codec(TimerSync::write, TimerSync::new);

		TimerSync(FriendlyByteBuf b) { this(b.readVarInt(), b.readInt()); }
		void write(FriendlyByteBuf b) { b.writeVarInt(epoch).writeInt(shuffleSecondsLeft); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** Server to client: what the body is holding and how it is doing, for the HUD. */
	public record BodyStatus(float health, float absorption, int food, int xpLevel, float xpProgress, int selected,
	                         List<ItemStack> hotbar, ItemStack offhand) implements CustomPacketPayload {
		public static final Type<BodyStatus> TYPE = typeOf("body_status");
		public static final StreamCodec<RegistryFriendlyByteBuf, BodyStatus> CODEC = CustomPacketPayload.codec(BodyStatus::write, BodyStatus::new);

		BodyStatus(RegistryFriendlyByteBuf b) {
			this(b.readFloat(), b.readFloat(), b.readVarInt(), b.readVarInt(), b.readFloat(), b.readVarInt(), readStacks(b), ItemStack.OPTIONAL_STREAM_CODEC.decode(b));
		}

		private static List<ItemStack> readStacks(RegistryFriendlyByteBuf b) {
			List<ItemStack> list = new ArrayList<>(9);
			for (int i = 0; i < 9; i++) {
				list.add(ItemStack.OPTIONAL_STREAM_CODEC.decode(b));
			}
			return list;
		}

		void write(RegistryFriendlyByteBuf b) {
			b.writeFloat(health).writeFloat(absorption).writeVarInt(food).writeVarInt(xpLevel).writeFloat(xpProgress).writeVarInt(selected);
			for (int i = 0; i < 9; i++) {
				ItemStack.OPTIONAL_STREAM_CODEC.encode(b, hotbar.get(i));
			}
			ItemStack.OPTIONAL_STREAM_CODEC.encode(b, offhand);
		}

		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	/** Server to client: the composed skin of the shared body, as a PNG. */
	public record SkinSync(int entityId, byte[] png) implements CustomPacketPayload {
		public static final Type<SkinSync> TYPE = typeOf("skin_sync");
		public static final StreamCodec<FriendlyByteBuf, SkinSync> CODEC = CustomPacketPayload.codec(SkinSync::write, SkinSync::new);

		SkinSync(FriendlyByteBuf b) { this(b.readVarInt(), b.readByteArray(65536)); }
		void write(FriendlyByteBuf b) { b.writeVarInt(entityId).writeByteArray(png); }
		@Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
	}

	public static void register() {
		Compat.registerC2S(MoveInput.TYPE, MoveInput.CODEC);
		Compat.registerC2S(JumpCrouchInput.TYPE, JumpCrouchInput.CODEC);
		Compat.registerC2S(LookInput.TYPE, LookInput.CODEC);
		Compat.registerC2S(AttackInput.TYPE, AttackInput.CODEC);
		Compat.registerC2S(UseInput.TYPE, UseInput.CODEC);
		Compat.registerC2S(HotbarInput.TYPE, HotbarInput.CODEC);
		Compat.registerS2C(SessionSync.TYPE, SessionSync.CODEC);
		Compat.registerS2C(TimerSync.TYPE, TimerSync.CODEC);
		Compat.registerS2C(BodyStatus.TYPE, BodyStatus.CODEC);
		Compat.registerS2C(SkinSync.TYPE, SkinSync.CODEC);

		ServerPlayNetworking.registerGlobalReceiver(MoveInput.TYPE, (p, ctx) -> SessionManager.onInput(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(JumpCrouchInput.TYPE, (p, ctx) -> SessionManager.onInput(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(LookInput.TYPE, (p, ctx) -> SessionManager.onInput(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(AttackInput.TYPE, (p, ctx) -> SessionManager.onInput(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(UseInput.TYPE, (p, ctx) -> SessionManager.onInput(ctx.player(), p));
		ServerPlayNetworking.registerGlobalReceiver(HotbarInput.TYPE, (p, ctx) -> SessionManager.onInput(ctx.player(), p));
	}
}
