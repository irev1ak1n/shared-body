package dev.sharedbody.dev;

import com.mojang.authlib.GameProfile;
import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.body.BodySession;
import dev.sharedbody.body.FakeConnection;
import dev.sharedbody.body.SessionManager;
import dev.sharedbody.compat.Compat;
import dev.sharedbody.net.Payloads;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;

/**
 * Integration test that runs inside a real dedicated server when started with
 * -Dsharedbody.selftest=true. Viewers use fake connections, but every input goes
 * through the same SessionManager entry points the network handlers call.
 */
public final class SelfTest {
	private static final List<String> failures = new ArrayList<>();
	private static final List<Step> steps = new ArrayList<>();
	private static int waitTicks;
	private static int stepIndex;
	private static ServerPlayer a, b;
	private static BodySession session;
	private static double startX, startZ;
	private static float startYaw;
	private static int seqA, seqB;

	private record Step(String name, Runnable action, int waitAfter) {
	}

	private SelfTest() {
	}

	/** Real-client mode: when a genuine player joins, drive a session with them as the mover. */
	private static int realTicks = -1;
	private static ServerPlayer realPlayer, fakeLooker;
	private static BodySession realSession;
	private static double realStartX, realStartZ;

	private static void installRealMode() {
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
			if (realTicks >= 0) {
				return;
			}
			realTicks = 0;
			realPlayer = handler.getPlayer();
			fakeLooker = fakeViewer(server, "FakeLooker", realPlayer.getX(), realPlayer.getZ());
			SharedBodyMod.LOGGER.info("[realtest] real player {} joined", realPlayer.getName().getString());
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (realTicks < 0) {
				return;
			}
			realTicks++;
			if (realTicks == 60) {
				realSession = SessionManager.startPoc(server, realPlayer, fakeLooker);
				realStartX = realSession.body().getX();
				realStartZ = realSession.body().getZ();
				SharedBodyMod.LOGGER.info("[realtest] session started");
			}
			if (realTicks == 160 && realSession != null) {
				SessionManager.onLook(fakeLooker, new Payloads.LookInput(realSession.epoch(), 1, 200f, 0f));
			}
			if (realTicks == 400 && realSession != null) {
				double moved = Math.hypot(realSession.body().getX() - realStartX, realSession.body().getZ() - realStartZ);
				double viewerDist = Math.hypot(realPlayer.getX() - realSession.body().getX(), realPlayer.getZ() - realSession.body().getZ());
				SharedBodyMod.LOGGER.info("[realtest] RESULT bodyMoved={} viewerToBody={} camera={} yaw={}", moved, viewerDist,
					realPlayer.getCamera() == realSession.body(), realSession.body().getYRot());
				server.halt(false);
			}
		});
	}

	public static void install() {
		if (Boolean.getBoolean("sharedbody.realtest")) {
			installRealMode();
			return;
		}
		if (!Boolean.getBoolean("sharedbody.selftest")) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(server -> buildSteps(server));
		ServerTickEvents.END_SERVER_TICK.register(SelfTest::tick);
	}

	private static void check(boolean ok, String what) {
		SharedBodyMod.LOGGER.info("[selftest] {} {}", ok ? "PASS" : "FAIL", what);
		if (!ok) {
			failures.add(what);
		}
	}

	private static ServerPlayer fakeViewer(MinecraftServer server, String name, double x, double z) {
		ServerLevel level = server.overworld();
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
		ServerPlayer p = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
		server.getPlayerList().placeNewPlayer(new FakeConnection(), p, CommonListenerCookie.createInitial(profile, false));
		Compat.snapTo(p, x, Compat.spawnPos(level).getY() + 1, z, 0f, 0f);
		p.setGameMode(GameType.SURVIVAL);
		return p;
	}

	private static void buildSteps(MinecraftServer server) {
		steps.add(new Step("setup", () -> {
			ServerLevel level = server.overworld();
			int sx = Compat.spawnPos(level).getX();
			int sz = Compat.spawnPos(level).getZ();
			a = fakeViewer(server, "AliceMover", sx + 0.5, sz + 0.5);
			b = fakeViewer(server, "BobLooker", sx + 0.5, sz + 0.5);
		}, 40));

		steps.add(new Step("start session", () -> {
			session = SessionManager.startPoc(server, a, b);
			check(session != null && session.size() == 2, "session created with 2 participants");
			check(a.gameMode() == GameType.SPECTATOR && b.gameMode() == GameType.SPECTATOR, "viewers are spectators");
			check(a.getCamera() == session.body() && b.getCamera() == session.body(), "viewer cameras locked to body");
			check(session.body().gameMode() == GameType.SURVIVAL, "body is a survival player");
			check(session.assignment().ownerOf(dev.sharedbody.core.Category.MOVEMENT).equals(a.getUUID()), "A owns movement");
			check(session.assignment().ownerOf(dev.sharedbody.core.Category.LOOKING).equals(b.getUUID()), "B owns looking");
			startX = session.body().getX();
			startZ = session.body().getZ();
			startYaw = session.body().getYRot();
		}, 40));

		steps.add(new Step("unauthorized input", () -> {
			int epoch = session.epoch();
			SessionManager.onMove(b, new Payloads.MoveInput(epoch, ++seqB, Payloads.MoveInput.FORWARD));
			SessionManager.onLook(a, new Payloads.LookInput(epoch, ++seqA, 500f, 0f));
		}, 40));

		steps.add(new Step("check unauthorized ignored", () -> {
			double moved = Math.hypot(session.body().getX() - startX, session.body().getZ() - startZ);
			check(moved < 0.2, "non-owner movement ignored (moved " + moved + ")");
			check(Math.abs(session.body().getYRot() - startYaw) < 0.01, "non-owner look ignored");
		}, 1));

		steps.add(new Step("stale epoch rejected", () -> {
			SessionManager.onMove(a, new Payloads.MoveInput(session.epoch() + 5, ++seqA, Payloads.MoveInput.FORWARD));
		}, 30));

		steps.add(new Step("check stale epoch", () -> {
			double moved = Math.hypot(session.body().getX() - startX, session.body().getZ() - startZ);
			check(moved < 0.2, "stale-epoch input ignored (moved " + moved + ")");
		}, 1));

		steps.add(new Step("owner moves and looks", () -> {
			int epoch = session.epoch();
			SessionManager.onLook(b, new Payloads.LookInput(epoch, ++seqB, 400f, 100f));
			SessionManager.onMove(a, new Payloads.MoveInput(epoch, ++seqA, Payloads.MoveInput.FORWARD));
		}, 60));

		steps.add(new Step("check owner effects", () -> {
			double moved = Math.hypot(session.body().getX() - startX, session.body().getZ() - startZ);
			check(moved > 3.0, "owner walked body (moved " + moved + " blocks)");
			float dyaw = Math.abs(session.body().getYRot() - startYaw);
			check(dyaw > 50f && dyaw < 70f, "owner turned body by 60 degrees (" + dyaw + ")");
			check(session.body().getXRot() > 10f, "owner pitched body (" + session.body().getXRot() + ")");
			check(Math.abs(a.getX() - session.body().getX()) < 1.0, "viewer A follows body position");
			check(session.body().isAlive(), "body alive");
		}, 1));

		steps.add(new Step("stale sequence rejected, stop moving", () -> {
			int epoch = session.epoch();
			SessionManager.onMove(a, new Payloads.MoveInput(epoch, 1, (byte) 0));
		}, 20));

		steps.add(new Step("check stale sequence", () -> {
			double x0 = session.body().getX();
			double z0 = session.body().getZ();
			startX = x0;
			startZ = z0;
		}, 20));

		steps.add(new Step("still moving despite stale stop", () -> {
			double moved = Math.hypot(session.body().getX() - startX, session.body().getZ() - startZ);
			check(moved > 1.0, "stale stop packet ignored, body kept walking (moved " + moved + ")");
			SessionManager.onMove(a, new Payloads.MoveInput(session.epoch(), ++seqA, (byte) 0));
		}, 30));

		steps.add(new Step("stopped after valid release", () -> {
			startX = session.body().getX();
			startZ = session.body().getZ();
		}, 20));

		steps.add(new Step("check stopped", () -> {
			double moved = Math.hypot(session.body().getX() - startX, session.body().getZ() - startZ);
			check(moved < 0.5, "body stopped after release (drift " + moved + ")");
		}, 1));

		steps.add(new Step("stop session", () -> {
			SessionManager.stop(server, session);
			check(a.gameMode() == GameType.SURVIVAL && b.gameMode() == GameType.SURVIVAL, "viewers restored to survival");
			check(a.getCamera() == a, "viewer camera released");
			check(SessionManager.of(a) == null, "session removed");
		}, 5));

		steps.add(new Step("finish", () -> {
			SharedBodyMod.LOGGER.info("[selftest] RESULT {} ({} failures)", failures.isEmpty() ? "ALL PASSED" : "FAILED", failures.size());
			server.halt(false);
		}, 0));
	}

	private static void tick(MinecraftServer server) {
		if (steps.isEmpty() || stepIndex >= steps.size()) {
			return;
		}
		if (waitTicks-- > 0) {
			return;
		}
		Step s = steps.get(stepIndex++);
		SharedBodyMod.LOGGER.info("[selftest] step: {}", s.name());
		try {
			s.action().run();
		} catch (Throwable t) {
			SharedBodyMod.LOGGER.error("[selftest] step threw", t);
			failures.add(s.name() + " threw " + t);
		}
		waitTicks = s.waitAfter();
	}
}
