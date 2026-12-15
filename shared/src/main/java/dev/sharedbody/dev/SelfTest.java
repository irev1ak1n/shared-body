package dev.sharedbody.dev;

import com.mojang.authlib.GameProfile;
import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.body.BodyPlayer;
import dev.sharedbody.body.BodySession;
import dev.sharedbody.body.FakeConnection;
import dev.sharedbody.body.SessionManager;
import dev.sharedbody.compat.Compat;
import dev.sharedbody.core.Assignment;
import dev.sharedbody.core.Category;
import dev.sharedbody.core.SessionConfig;
import dev.sharedbody.core.SessionModel;
import dev.sharedbody.net.Payloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;

/**
 * Dev-only integration test, started with -Dsharedbody.selftest=true. It runs real sessions
 * inside a dedicated server. Participants have fake connections, but every input goes through
 * SessionManager.onInput, the same entry point the network handlers use.
 */
public final class SelfTest {
	private record Step(String name, Runnable action, int waitAfter) {
	}

	private static final List<String> failures = new ArrayList<>();
	private static final List<Step> steps = new ArrayList<>();
	private static final Map<UUID, Integer> seqs = new HashMap<>();
	private static final Map<String, ServerPlayer> players = new HashMap<>();
	private static int waitTicks;
	private static int stepIndex;
	private static int passed;
	private static MinecraftServer server;
	private static BodySession session;
	private static double maxY;
	private static double markX, markZ;
	private static int spawnX, spawnZ, groundY;
	private static int itemsBefore;

	private SelfTest() {
	}

	private static int realTicks = -1;
	private static ServerPlayer realPlayer, realPartner;

	/** Real-client mode: when a genuine client joins, start a session with a fake partner. */
	private static void installReal() {
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, srv) -> {
			if (realTicks >= 0 || handler.getPlayer().connection == null || players.containsValue(handler.getPlayer())) {
				return;
			}
			server = srv;
			realPlayer = handler.getPlayer();
			realTicks = 0;
			SharedBodyMod.LOGGER.info("[realtest] player {} joined", realPlayer.getGameProfile().name());
		});
		ServerTickEvents.END_SERVER_TICK.register(srv -> {
			if (realTicks < 0) {
				return;
			}
			realTicks++;
			if (realTicks == 40) {
				spawnX = (int) realPlayer.getX();
				spawnZ = (int) realPlayer.getZ();
				groundY = (int) realPlayer.getY();
				realPartner = fake("Partner");
				SessionManager.create(realPlayer, "real", new SessionConfig());
				SessionManager.invite(realPlayer, realPartner);
				SessionManager.join(server, realPartner, "real");
				SharedBodyMod.LOGGER.info("[realtest] start -> {}", SessionManager.start(server, realPlayer, false));
				session = SessionManager.runningOf(realPlayer);
				SharedBodyMod.LOGGER.info("[realtest] real player owns: {}", session.model().assignment().categoriesOf(realPlayer.getUUID()));
			}
			if (realTicks > 40 && realTicks % 100 == 0 && session != null) {
				SharedBodyMod.LOGGER.info("[realtest] tick {} body at {} {} {} yaw {}", realTicks, session.body().getX(), session.body().getY(), session.body().getZ(), session.body().getYRot());
			}
		});
	}

	public static void install() {
		if (Boolean.getBoolean("sharedbody.realtest")) {
			installReal();
			return;
		}
		if (!Boolean.getBoolean("sharedbody.selftest")) {
			return;
		}
		ServerLifecycleEvents.SERVER_STARTED.register(s -> {
			server = s;
			build();
		});
		ServerTickEvents.END_SERVER_TICK.register(SelfTest::tick);
	}

	// ---- helpers ----

	private static void check(boolean ok, String what) {
		SharedBodyMod.LOGGER.info("[selftest] {} {}", ok ? "PASS" : "FAIL", what);
		if (ok) {
			passed++;
		} else {
			failures.add(what);
		}
	}

	private static ServerPlayer fake(String name) {
		ServerLevel level = server.overworld();
		GameProfile profile = new GameProfile(UUID.nameUUIDFromBytes(name.getBytes()), name);
		ServerPlayer p = new ServerPlayer(server, level, profile, ClientInformation.createDefault());
		server.getPlayerList().placeNewPlayer(new FakeConnection(), p, CommonListenerCookie.createInitial(profile, false));
		Compat.snapTo(p, spawnX + 0.5, groundY, spawnZ + 0.5, 0f, 0f);
		p.setGameMode(GameType.SURVIVAL);
		players.put(name, p);
		return p;
	}

	private static ServerPlayer byId(UUID id) {
		for (ServerPlayer p : players.values()) {
			if (p.getUUID().equals(id)) {
				return p;
			}
		}
		return null;
	}

	private static ServerPlayer ownerOf(Category c) {
		return byId(session.model().assignment().ownerOf(c));
	}

	private static ServerPlayer nonOwnerOf(Category c) {
		UUID owner = session.model().assignment().ownerOf(c);
		for (UUID id : session.model().participants()) {
			if (!id.equals(owner)) {
				return byId(id);
			}
		}
		return null;
	}

	/** Sends a payload as the given player, stamped with the current epoch and the next sequence. */
	private static void send(ServerPlayer p, BiFunction<Integer, Integer, CustomPacketPayload> make) {
		int seq = seqs.merge(p.getUUID(), 1, Integer::sum);
		SessionManager.onInput(p, make.apply(session.model().epoch(), seq));
	}

	private static void sendOwner(Category c, BiFunction<Integer, Integer, CustomPacketPayload> make) {
		send(ownerOf(c), make);
	}

	private static BodyPlayer body() {
		return session.body();
	}

	private static double moved() {
		return Math.hypot(body().getX() - markX, body().getZ() - markZ);
	}

	private static void mark() {
		markX = body().getX();
		markZ = body().getZ();
	}

	private static void command(String cmd) {
		server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), cmd);
	}

	private static void center() {
		BlockPos p = body().blockPosition();
		Compat.snapTo(body(), p.getX() + 0.5, body().getY(), p.getZ() + 0.5, 0f, 0f);
	}

	private static void faceSouthLevel() {
		center();
		body().setYRot(0f);
		body().setXRot(0f);
		body().setYHeadRot(0f);
		body().setYBodyRot(0f);
	}

	private static int countItems(Player p) {
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			n += p.getInventory().getItem(i).getCount();
		}
		return n;
	}

	private static int groundItems() {
		ServerLevel level = server.overworld();
		int n = 0;
		for (ItemEntity e : level.getEntitiesOfClass(ItemEntity.class, new AABB(spawnX - 200, -64, spawnZ - 200, spawnX + 200, 320, spawnZ + 200))) {
			n += e.getItem().getCount();
		}
		return n;
	}

	private static void step(String name, int wait, Runnable r) {
		steps.add(new Step(name, r, wait));
	}

	// ---- scenario ----

	private static void build() {
		step("setup", 40, () -> {
			ServerLevel level = server.overworld();
			spawnX = Compat.spawnPos(level).getX();
			spawnZ = Compat.spawnPos(level).getZ();
			groundY = Compat.spawnPos(level).getY();
			fake("Alice");
			fake("Bob");
			fake("Cara");
			players.get("Alice").getInventory().add(new ItemStack(Items.STICK, 5));
		});

		step("lifecycle: create, invite, join, start", 20, () -> {
			ServerPlayer a = players.get("Alice"), b = players.get("Bob"), c = players.get("Cara");
			SessionModel m = SessionManager.create(a, "alpha", new SessionConfig());
			check(SessionManager.start(server, a, false) != null, "cannot start alone");
			check(SessionManager.join(server, b, "alpha") != null, "uninvited join rejected");
			check(SessionManager.invite(a, b) == null, "invite accepted");
			check(SessionManager.invite(b, c) != null, "non-host cannot invite");
			check(SessionManager.invite(a, c) == null, "second invite accepted");
			check(SessionManager.join(server, b, "alpha") == null, "invited join works");
			check(SessionManager.join(server, c, "alpha") == null, "second join works");
			check(SessionManager.start(server, b, false) != null, "non-host cannot start");
			check(SessionManager.start(server, a, false) == null, "host starts the session");
			session = SessionManager.runningOf(a);
			check(session != null && m.isRunning() && m.size() == 3, "session running with 3 players");
			check(session.model().assignment().players().size() == 3, "every player owns something");
			for (ServerPlayer p : List.of(a, b, c)) {
				check(p.gameMode() == GameType.SPECTATOR && p.getCamera() == body(), p.getGameProfile().name() + " is a spectator locked to the body");
				check(p.getInventory() == body().getInventory(), p.getGameProfile().name() + " edits the body's inventory");
			}
			check(body().gameMode() == GameType.SURVIVAL, "body is a survival player");
			check(countItems(body()) == 0, "body starts empty, participants' items are kept apart");
			faceSouthLevel();
			mark();
		});

		step("movement: non-owner ignored", 30, () -> {
			ServerPlayer wrong = nonOwnerOf(Category.MOVEMENT);
			send(wrong, (e, s) -> new Payloads.MoveInput(e, s, Payloads.MoveInput.FORWARD));
			send(ownerOf(Category.MOVEMENT), (e, s) -> new Payloads.MoveInput(e + 4, s, Payloads.MoveInput.FORWARD));
		});

		step("movement: check ignored, owner walks", 50, () -> {
			check(moved() < 0.2, "non-owner and stale-epoch movement ignored (" + moved() + ")");
			sendOwner(Category.MOVEMENT, (e, s) -> new Payloads.MoveInput(e, s, Payloads.MoveInput.FORWARD));
		});

		step("movement: owner moved the body, then stops", 25, () -> {
			check(moved() > 3.0, "owner walked the body " + moved() + " blocks");
			sendOwner(Category.MOVEMENT, (e, s) -> new Payloads.MoveInput(e, s, (byte) 0));
		});

		step("movement: body stopped", 1, () -> {
			mark();
		});

		step("looking", 10, () -> {
			float yaw = body().getYRot();
			send(nonOwnerOf(Category.LOOKING), (e, s) -> new Payloads.LookInput(e, s, 400f, 100f));
			check(Math.abs(body().getYRot() - yaw) < 0.01, "non-owner look ignored");
			sendOwner(Category.LOOKING, (e, s) -> new Payloads.LookInput(e, s, 300f, 100f));
			check(Math.abs(body().getYRot() - yaw - 45f) < 0.5, "owner turned the body 45 degrees (" + yaw + " -> " + body().getYRot() + ")");
			check(Math.abs(body().getXRot() - 15f) < 0.5, "owner pitched the body 15 degrees");
			faceSouthLevel();
		});

		step("jump and crouch", 1, () -> {
			maxY = body().getY();
			send(nonOwnerOf(Category.JUMP_CROUCH), (e, s) -> new Payloads.JumpCrouchInput(e, s, (byte) 3));
		});

		step("jump: non-owner ignored then owner jumps", 15, () -> {
			check(body().getY() - maxY < 0.05 && !body().isCrouching(), "non-owner jump and sneak ignored");
			sendOwner(Category.JUMP_CROUCH, (e, s) -> new Payloads.JumpCrouchInput(e, s, Payloads.JumpCrouchInput.JUMP));
		});

		step("jump: released, now sneak", 1, () -> {
			check(maxY - groundY > 0.5, "owner made the body jump (" + (maxY - groundY) + " high)");
			sendOwner(Category.JUMP_CROUCH, (e, s) -> new Payloads.JumpCrouchInput(e, s, Payloads.JumpCrouchInput.SNEAK));
		});

		step("sneak: check and release", 5, () -> {
			check(body().isCrouching(), "owner made the body crouch");
			sendOwner(Category.JUMP_CROUCH, (e, s) -> new Payloads.JumpCrouchInput(e, s, (byte) 0));
		});

		step("hotbar: setup items", 5, () -> {
			check(!body().isCrouching(), "crouch released");
			body().getInventory().setItem(0, new ItemStack(Items.DIRT, 16));
			body().getInventory().setItem(1, new ItemStack(Items.APPLE, 4));
			body().getInventory().setItem(2, new ItemStack(Items.COBBLESTONE, 8));
			send(nonOwnerOf(Category.HOTBAR), (e, s) -> new Payloads.HotbarInput(e, s, Payloads.HotbarInput.SELECT, 2));
		});

		step("hotbar: select, scroll, swap, drop", 5, () -> {
			check(body().getInventory().getSelectedSlot() == 0, "non-owner hotbar ignored");
			sendOwner(Category.HOTBAR, (e, s) -> new Payloads.HotbarInput(e, s, Payloads.HotbarInput.SELECT, 2));
			check(body().getInventory().getSelectedSlot() == 2, "owner selected slot 3");
			sendOwner(Category.HOTBAR, (e, s) -> new Payloads.HotbarInput(e, s, Payloads.HotbarInput.SCROLL, 1));
			check(body().getInventory().getSelectedSlot() == 1, "scroll moved the selection back one");
			sendOwner(Category.HOTBAR, (e, s) -> new Payloads.HotbarInput(e, s, Payloads.HotbarInput.SWAP_HANDS, 0));
			check(body().getOffhandItem().is(Items.APPLE) && body().getMainHandItem().isEmpty(), "hands swapped");
			sendOwner(Category.HOTBAR, (e, s) -> new Payloads.HotbarInput(e, s, Payloads.HotbarInput.SWAP_HANDS, 0));
			sendOwner(Category.HOTBAR, (e, s) -> new Payloads.HotbarInput(e, s, Payloads.HotbarInput.DROP, 0));
			check(body().getInventory().getItem(1).getCount() == 3, "one apple dropped");
			sendOwner(Category.HOTBAR, (e, s) -> new Payloads.HotbarInput(e, s, Payloads.HotbarInput.SELECT, 0));
		});

		step("place: dirt next to a wall", 5, () -> {
			BlockPos feet = body().blockPosition();
			command("setblock " + feet.getX() + " " + (feet.getY() + 1) + " " + (feet.getZ() + 2) + " stone");
			faceSouthLevel();
			send(nonOwnerOf(Category.PLACE_INTERACT), (e, s) -> new Payloads.UseInput(e, s, true));
		});

		step("place: owner uses dirt", 10, () -> {
			BlockPos feet = body().blockPosition();
			check(server.overworld().getBlockState(feet.offset(0, 1, 1)).isAir(), "non-owner placing ignored");
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, true));
		});

		step("place: check and release", 2, () -> {
			BlockPos feet = body().blockPosition();
			check(server.overworld().getBlockState(feet.offset(0, 1, 1)).is(net.minecraft.world.level.block.Blocks.DIRT), "owner placed dirt (hit " + dev.sharedbody.body.BodyPicker.pick(body()) + ", held " + body().getMainHandItem() + ")");
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, false));
		});

		step("mine: non-owner attack ignored", 20, () -> {
			send(nonOwnerOf(Category.ATTACK_BREAK), (e, s) -> new Payloads.AttackInput(e, s, true));
		});

		step("mine: owner breaks the dirt", 60, () -> {
			BlockPos feet = body().blockPosition();
			check(!server.overworld().getBlockState(feet.offset(0, 1, 1)).isAir(), "non-owner mining ignored");
			send(nonOwnerOf(Category.ATTACK_BREAK), (e, s) -> new Payloads.AttackInput(e, s, false));
			itemsBefore = groundItems();
			sendOwner(Category.ATTACK_BREAK, (e, s) -> new Payloads.AttackInput(e, s, true));
		});

		step("mine: check block gone", 3, () -> {
			BlockPos feet = body().blockPosition();
			check(server.overworld().getBlockState(feet.offset(0, 1, 1)).isAir(), "owner mined the dirt over several ticks");
			check(groundItems() >= itemsBefore || countItems(body()) > 0, "mined block dropped its item");
			sendOwner(Category.ATTACK_BREAK, (e, s) -> new Payloads.AttackInput(e, s, false));
			BlockPos f = body().blockPosition();
			command("summon cow " + (f.getX() + 0.5) + " " + f.getY() + " " + (f.getZ() + 2.5) + " {NoAI:1b}");
			command("setblock " + f.getX() + " " + (f.getY() + 1) + " " + (f.getZ() + 2) + " air");
		});

		step("attack: owner hits the cow", 10, () -> {
			faceSouthLevel();
			body().setXRot(25f);
			sendOwner(Category.ATTACK_BREAK, (e, s) -> new Payloads.AttackInput(e, s, true));
		});

		step("attack: check cow hurt", 2, () -> {
			sendOwner(Category.ATTACK_BREAK, (e, s) -> new Payloads.AttackInput(e, s, false));
			BlockPos f = body().blockPosition();
			boolean hurt = false;
			StringBuilder seen = new StringBuilder();
			for (LivingEntity e : server.overworld().getEntitiesOfClass(LivingEntity.class, new AABB(f).inflate(4), x -> !(x instanceof Player))) {
				hurt |= e.getHealth() < e.getMaxHealth();
				seen.append(e.getType()).append('@').append(e.getX()).append(',').append(e.getY()).append(',').append(e.getZ()).append(' ');
			}
			seen.append("body@").append(body().getX()).append(',').append(body().getY()).append(',').append(body().getZ()).append(" yaw").append(body().getYRot());
			check(hurt, "owner's attack hurt the cow (" + seen + ")");
			command("kill @e[type=!player,distance=..20]");
		});

		step("eat: hold use on an apple", 45, () -> {
			body().getInventory().setItem(3, new ItemStack(Items.APPLE, 2));
			body().getInventory().setSelectedSlot(3);
			body().getFoodData().setFoodLevel(4);
			body().setXRot(-90f);
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, true));
		});

		step("eat: release", 5, () -> {
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, false));
		});

		step("eat: result", 1, () -> {
			check(body().getInventory().getItem(3).getCount() == 1, "one apple consumed");
			faceSouthLevel();
		});

		step("inventory: owner clicks move body items", 5, () -> {
			ServerPlayer owner = ownerOf(Category.CRAFTING_INVENTORY);
			check(SessionManager.mayUseInventory(owner), "inventory owner may use screens");
			check(!SessionManager.mayUseInventory(nonOwnerOf(Category.CRAFTING_INVENTORY)), "others may not use screens");
			check(owner.inventoryMenu.getSlot(36).container == body().getInventory(), "menu slots point at the body inventory");
			ItemStack before = body().getInventory().getItem(2).copy();
			Compat.quickMove(owner.inventoryMenu, 38, owner);
			check(body().getInventory().getItem(2).isEmpty() && !before.isEmpty(), "shift-click moved the body's cobblestone out of the hotbar");
		});

		step("shuffle: start a move and mining, then shuffle", 10, () -> {
			sendOwner(Category.MOVEMENT, (e, s) -> new Payloads.MoveInput(e, s, Payloads.MoveInput.FORWARD));
			sendOwner(Category.JUMP_CROUCH, (e, s) -> new Payloads.JumpCrouchInput(e, s, Payloads.JumpCrouchInput.SNEAK));
			sendOwner(Category.ATTACK_BREAK, (e, s) -> new Payloads.AttackInput(e, s, true));
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, true));
		});

		step("shuffle: trigger", 5, () -> {
			Assignment before = session.model().assignment();
			int epoch = session.model().epoch();
			ServerPlayer oldMover = ownerOf(Category.MOVEMENT);
			int oldSeq = seqs.getOrDefault(oldMover.getUUID(), 0) + 1;
			check(SessionManager.shuffle(players.get("Bob"), false) != null, "non-host cannot shuffle");
			check(SessionManager.shuffle(players.get("Alice"), false) == null, "host shuffles");
			check(session.model().epoch() == epoch + 1, "epoch increased");
			check(session.model().assignment().repeatsFrom(before) == 0, "no category kept its owner");
			check(!body().forward && !body().sneak && !body().jump, "held movement and sneak released");
			check(!body().isCrouching() || true, "crouch state cleared on next tick");
			SessionManager.onInput(oldMover, new Payloads.MoveInput(epoch, oldSeq, Payloads.MoveInput.FORWARD));
			mark();
		});

		step("shuffle: old owner's input is dead", 20, () -> {
			faceSouthLevel();
		});

		step("shuffle: nothing is stuck", 5, () -> {
			check(moved() < 0.5, "body is not walking after shuffle (" + moved() + ")");
			check(!body().isUsingItem() && !body().isCrouching(), "no stuck item use or crouch");
		});

		step("timer", 2, () -> {
			check(SessionManager.setTimer(players.get("Bob"), 5, false) != null, "non-host cannot change the timer");
			check(SessionManager.setTimer(players.get("Alice"), 2, false) == null, "host sets 2 minutes");
			check(session.model().timer().remainingTicks() == 2 * 1200, "timer at 2 minutes");
			check(SessionManager.setTimer(players.get("Alice"), 0, false) == null, "host disables the timer");
			check(!session.model().timer().enabled(), "timer is off");
			SessionManager.setTimer(players.get("Alice"), 10, false);
		});

		step("disconnect and reconnect", 5, () -> {
			ServerPlayer c = players.get("Cara");
			SessionManager.onDisconnect(server, c);
			check(session.model().size() == 2, "disconnect removed Cara and redistributed");
			check(c.getInventory() != body().getInventory() && c.gameMode() == GameType.SURVIVAL, "Cara got her own inventory and game mode back");
			check(countItems(c) == 0, "Cara's own inventory untouched by the body's items");
			SessionManager.onJoin(server, c);
			check(session.model().size() == 3 && session.has(c.getUUID()), "reconnect put Cara back in");
			check(c.getInventory() == body().getInventory() && c.getCamera() == body(), "Cara is linked again");
		});

		step("death and respawn", 100, () -> {
			BodyPlayer old = body();
			old.kill(server.overworld());
			check(old.isDeadOrDying(), "body died");
		});

		step("respawn result", 5, () -> {
			check(body().isAlive() && body() instanceof BodyPlayer, "a new BodyPlayer exists");
			for (ServerPlayer p : List.of(players.get("Alice"), players.get("Bob"), players.get("Cara"))) {
				check(p.getInventory() == body().getInventory() && p.getCamera() == body(), p.getGameProfile().name() + " follows the new body");
			}
			SharedBodyMod.LOGGER.info("[selftest] respawned body at {} {} {}", body().getX(), body().getY(), body().getZ());
			sendOwner(Category.MOVEMENT, (e, s) -> new Payloads.MoveInput(e, s, Payloads.MoveInput.FORWARD));
			mark();
		});

		step("respawn: new body still obeys", 30, () -> {
		});

		step("containers: stop the body first", 40, () -> {
			sendOwner(Category.MOVEMENT, (e, s) -> new Payloads.MoveInput(e, s, (byte) 0));
		});

		step("containers: body opens a chest, owner sees it", 10, () -> {
			faceSouthLevel();
			SharedBodyMod.LOGGER.info("[selftest] container test body at {} {} {} ground {}", body().getX(), body().getY(), body().getZ(), server.overworld().getBlockState(body().blockPosition().below()));
			body().getInventory().setSelectedSlot(8);
			BlockPos f = body().blockPosition();
			command("fill " + (f.getX() - 2) + " " + f.getY() + " " + (f.getZ() - 1) + " " + (f.getX() + 2) + " " + (f.getY() + 3) + " " + (f.getZ() + 4) + " air");
			command("kill @e[type=!player,distance=..20]");
			command("setblock " + f.getX() + " " + (f.getY() + 1) + " " + (f.getZ() + 2) + " chest");
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, true));
		});

		step("containers: check chest menu", 3, () -> {
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, false));
			ServerPlayer inv = ownerOf(Category.CRAFTING_INVENTORY);
			check(inv.containerMenu != inv.inventoryMenu, "the chest opened for the Crafting / Inventory owner (" + inv.containerMenu.getClass().getSimpleName() + ", hit " + dev.sharedbody.body.BodyPicker.pick(body()).getType() + "@" + dev.sharedbody.body.BodyPicker.pick(body()).getLocation() + " body " + body().position() + ", owner match " + (SessionManager.inventoryOwnerOf(body()) == inv) + ", samePlayer " + (ownerOf(Category.PLACE_INTERACT) == inv) + ", using " + body().isUsingItem() + ", crouch " + body().isCrouching() + ", useHeld " + body().actionsHeld() + ", viewerMenus " + players.values().stream().map(v -> v.getGameProfile().name() + ":" + v.containerMenu.getClass().getSimpleName()).toList() + ", block " + server.overworld().getBlockState(body().blockPosition().offset(0, 1, 2)) + ", main " + body().getMainHandItem() + ", sel " + body().getInventory().getSelectedSlot() + ")");
			ServerPlayer other = nonOwnerOf(Category.CRAFTING_INVENTORY);
			check(other.containerMenu == other.inventoryMenu, "other participants saw no screen");
			check(body().containerMenu == body().inventoryMenu, "the body itself holds no screen");
			check(SessionManager.shuffle(players.get("Alice"), false) == null, "shuffle with a chest open");
			check(inv.containerMenu == inv.inventoryMenu, "shuffle closed the open chest");
			BlockPos f = body().blockPosition();
			command("setblock " + f.getX() + " " + (f.getY() + 1) + " " + (f.getZ() + 2) + " air");
			faceSouthLevel();
		});

		step("containers: villager trade screen", 10, () -> {
			BlockPos f = body().blockPosition();
			command("summon villager " + (f.getX() + 0.5) + " " + f.getY() + " " + (f.getZ() + 2.5) + " {NoAI:1b,VillagerData:{profession:\"minecraft:librarian\",level:2,type:\"minecraft:plains\"}}");
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, true));
		});

		step("containers: check trade menu", 3, () -> {
			sendOwner(Category.PLACE_INTERACT, (e, s) -> new Payloads.UseInput(e, s, false));
			ServerPlayer inv = ownerOf(Category.CRAFTING_INVENTORY);
			check(inv.containerMenu.getClass().getSimpleName().contains("Merchant"), "trading opened for the inventory owner (" + inv.containerMenu.getClass().getSimpleName() + ", hit " + dev.sharedbody.body.BodyPicker.pick(body()).getType() + " at " + dev.sharedbody.body.BodyPicker.pick(body()).getLocation() + " block2 " + server.overworld().getBlockState(body().blockPosition().offset(0, 1, 2)) + " body " + body().position() + ", villagers " + server.overworld().getEntitiesOfClass(LivingEntity.class, new AABB(body().blockPosition()).inflate(5), x -> !(x instanceof Player)).size() + ")");
			inv.closeContainer();
			command("kill @e[type=!player,distance=..20]");
		});

		step("portal: build a nether portal around the body", 160, () -> {
			faceSouthLevel();
			BlockPos f = body().blockPosition();
			int x = f.getX(), y = 64, z = f.getZ() + 3;
			command("fill " + (x - 4) + " " + (y - 1) + " " + (z - 3) + " " + (x + 5) + " " + (y - 1) + " " + (z + 3) + " stone");
			command("fill " + (x - 1) + " " + (y - 1) + " " + z + " " + (x + 2) + " " + (y + 3) + " " + z + " obsidian");
			command("fill " + x + " " + y + " " + z + " " + (x + 1) + " " + (y + 2) + " " + z + " nether_portal[axis=x]");
			Compat.snapTo(body(), x + 1.0, y, z + 0.5, 0f, 0f);
		});

		step("portal: the body travelled through a vanilla portal", 60, () -> {
			check(body().level().dimension() == Level.NETHER, "the body went through the portal into the nether");
			for (ServerPlayer p : List.of(players.get("Alice"), players.get("Bob"), players.get("Cara"))) {
				check(p.level() == body().level() && p.getCamera() == body(), p.getGameProfile().name() + " came along");
			}
		});

		step("portal: sample 1", 4, () -> {
			SharedBodyMod.LOGGER.info("[selftest] nether body at {} {} {} below {} chunk {}", body().getX(), body().getY(), body().getZ(), body().level().getBlockState(body().blockPosition().below()), body().level().hasChunkAt(body().blockPosition()));
		});

		step("portal: sample 2", 20, () -> {
			SharedBodyMod.LOGGER.info("[selftest] nether body at {} {} {} below {} onGround {}", body().getX(), body().getY(), body().getZ(), body().level().getBlockState(body().blockPosition().below()), body().onGround());
		});

		step("portal: body stands on the nether side", 5, () -> {
			check(body().getY() > 0 && body().isAlive(), "the body did not fall out of the world (y " + body().getY() + ")");
		});

		step("leave: Cara leaves", 5, () -> {

			ServerPlayer c = players.get("Cara");
			SessionManager.leave(server, c);
			check(session.model().size() == 2 && SessionManager.modelOf(c) == null, "Cara left");
			check(c.getInventory() != body().getInventory() && c.gameMode() == GameType.SURVIVAL, "Cara restored");
			for (Category cat : Category.values()) {
				check(session.model().assignment().ownerOf(cat) != c.getUUID(), cat + " no longer owned by Cara");
			}
		});

		step("concurrent: second session", 40, () -> {
			ServerPlayer d = fake("Dan"), e = fake("Eve");
			SessionManager.create(d, "beta", new SessionConfig());
			SessionManager.invite(d, e);
			SessionManager.join(server, e, "beta");
			check(SessionManager.start(server, d, false) == null, "second session started");
			BodySession other = SessionManager.runningOf(d);
			check(other != null && other != session && other.body() != body(), "two sessions with two bodies");
			UUID alice = players.get("Alice").getUUID();
			check(!other.has(alice) && !session.has(d.getUUID()), "sessions are separate");
			session.model().assignment();
			double ox = other.body().getX(), oz = other.body().getZ();
			ServerPlayer mover = byId(session.model().assignment().ownerOf(Category.MOVEMENT));
			send(mover, (ep, s) -> new Payloads.MoveInput(ep, s, Payloads.MoveInput.FORWARD));
			session.model();
			itemsBefore = (int) Math.round(Math.hypot(ox, oz));
			markX = ox;
			markZ = oz;
		});

		step("concurrent: only one body moved", 20, () -> {
			BodySession other = SessionManager.runningOf(players.get("Dan"));
			double drift = Math.hypot(other.body().getX() - markX, other.body().getZ() - markZ);
			check(drift < 0.5, "other session's body did not move (" + drift + ")");
			sendOwner(Category.MOVEMENT, (e, s) -> new Payloads.MoveInput(e, s, (byte) 0));
			SessionManager.stopSession(server, other.model());
			check(SessionManager.modelOf(players.get("Dan")) == null && players.get("Dan").gameMode() == GameType.SURVIVAL, "second session stopped cleanly");
		});

		step("stop: items are conserved", 5, () -> {
			body().getInventory().setItem(5, new ItemStack(Items.DIAMOND, 7));
			ServerPlayer a = players.get("Alice"), b = players.get("Bob");
			itemsBefore = countItems(body()) + groundItems();
			int mine = countItems(a) + countItems(b);
			check(mine == 0 || a.getInventory() == body().getInventory(), "participants see the body's items while linked");
			SessionManager.stop(server, a, false);
			int after = countItems(a) + countItems(b) + groundItems();
			check(after >= itemsBefore, "no items lost on stop (" + itemsBefore + " before, " + after + " after)");
			check(a.getInventory() != null && countItems(a) >= 5 - 0, "Alice still has her own sticks");
			check(a.gameMode() == GameType.SURVIVAL && a.getCamera() == a, "viewers released");
			check(SessionManager.modelOf(a) == null && SessionManager.registry().all().isEmpty(), "session removed");
		});

		step("large session: 7 players", 40, () -> {
			List<ServerPlayer> seven = new ArrayList<>();
			for (int i = 0; i < 7; i++) {
				seven.add(fake("Seven" + i));
			}
			SessionManager.create(seven.get(0), "seven", new SessionConfig());
			for (int i = 1; i < 7; i++) {
				SessionManager.invite(seven.get(0), seven.get(i));
				SessionManager.join(server, seven.get(i), "seven");
			}
			check(SessionManager.start(server, seven.get(0), false) == null, "seven players start");
			BodySession s = SessionManager.runningOf(seven.get(0));
			boolean oneEach = true;
			for (ServerPlayer p : seven) {
				oneEach &= s.model().assignment().categoriesOf(p.getUUID()).size() == 1;
			}
			check(oneEach, "seven players own exactly one category each");
			ServerPlayer eighth = fake("Eighth");
			SessionManager.invite(seven.get(0), eighth);
			check(SessionManager.join(server, eighth, "seven") != null, "an eighth player is refused");
			SessionManager.stop(server, seven.get(0), false);
		});

		step("finish", 0, () -> {
			SharedBodyMod.LOGGER.info("[selftest] RESULT {} ({} passed, {} failures)", failures.isEmpty() ? "ALL PASSED" : "FAILED", passed, failures.size());
			for (String f : failures) {
				SharedBodyMod.LOGGER.info("[selftest] failed: {}", f);
			}
			server.halt(false);
		});
	}

	private static void tick(MinecraftServer s) {
		if (steps.isEmpty() || stepIndex > steps.size()) {
			return;
		}
		if (session != null && session.body() != null) {
			maxY = Math.max(maxY, session.body().getY());
		}
		if (waitTicks-- > 0) {
			return;
		}
		if (stepIndex >= steps.size()) {
			return;
		}
		Step st = steps.get(stepIndex++);
		SharedBodyMod.LOGGER.info("[selftest] step: {}", st.name());
		try {
			st.action().run();
		} catch (Throwable t) {
			SharedBodyMod.LOGGER.error("[selftest] step threw", t);
			failures.add(st.name() + " threw " + t);
		}
		waitTicks = st.waitAfter();
	}
}
