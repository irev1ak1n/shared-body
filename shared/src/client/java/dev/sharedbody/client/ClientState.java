package dev.sharedbody.client;

import dev.sharedbody.core.Category;
import dev.sharedbody.net.Payloads;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.item.ItemStack;

/** What the client currently knows about its session. Written by packets, read by input and HUD. */
public final class ClientState {
	private static final int NOTICE_TICKS = 100;

	private static boolean active;
	private static boolean running;
	private static int epoch;
	private static String name = "";
	private static int shuffleSeconds = -1;
	private static List<Payloads.Member> members = List.of();
	private static int[] owners = new int[Category.COUNT];
	private static Payloads.BodyStatus status;
	private static String notice = "";
	private static int noticeTicks;
	private static String lastOwnSummary = "";

	private ClientState() {
	}

	public static boolean active() { return active; }
	public static boolean running() { return running; }
	public static int epoch() { return epoch; }
	public static String sessionName() { return name; }
	public static int shuffleSeconds() { return shuffleSeconds; }
	public static List<Payloads.Member> members() { return members; }
	public static Payloads.BodyStatus status() { return status; }
	public static String notice() { return noticeTicks > 0 ? notice : ""; }

	public static void apply(Payloads.SessionSync s, UUID self) {
		boolean wasActive = active;
		int oldEpoch = epoch;
		active = s.active();
		running = s.running();
		epoch = s.epoch();
		name = s.name();
		shuffleSeconds = s.shuffleSecondsLeft();
		members = List.copyOf(s.members());
		owners = new int[Category.COUNT];
		for (int i = 0; i < Category.COUNT && i < s.owners().size(); i++) {
			owners[i] = s.owners().get(i);
		}
		if (!active) {
			status = null;
			lastOwnSummary = "";
			return;
		}
		String own = summaryFor(self);
		if (wasActive && epoch != oldEpoch && !own.equals(lastOwnSummary)) {
			notice = own.isEmpty() ? "Your controls changed" : "You now control: " + own;
			noticeTicks = NOTICE_TICKS;
		}
		lastOwnSummary = own;
	}

	public static void applyTimer(int syncEpoch, int seconds) {
		if (syncEpoch == epoch) {
			shuffleSeconds = seconds;
		}
	}

	public static void applyStatus(Payloads.BodyStatus s) {
		status = s;
	}

	public static void reset() {
		active = false;
		status = null;
		noticeTicks = 0;
	}

	public static void tick() {
		if (noticeTicks > 0) {
			noticeTicks--;
		}
	}

	public static boolean owns(Category c, UUID self) {
		int idx = owners[c.ordinal()];
		return active && idx >= 0 && idx < members.size() && members.get(idx).id().equals(self);
	}

	public static List<Category> categoriesOf(int memberIndex) {
		List<Category> list = new ArrayList<>();
		for (Category c : Category.values()) {
			if (owners[c.ordinal()] == memberIndex) {
				list.add(c);
			}
		}
		return list;
	}

	public static String label(Category c) {
		return dev.sharedbody.body.BodySession.label(c);
	}

	public static String summaryFor(UUID id) {
		for (int i = 0; i < members.size(); i++) {
			if (members.get(i).id().equals(id)) {
				return String.join(", ", categoriesOf(i).stream().map(ClientState::label).toList());
			}
		}
		return "";
	}

	public static ItemStack emptyStack() {
		return ItemStack.EMPTY;
	}
}
