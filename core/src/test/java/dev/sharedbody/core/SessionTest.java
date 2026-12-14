package dev.sharedbody.core;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class SessionTest {
	private final Random rng = new Random(42);

	private SessionRegistry registry() {
		return new SessionRegistry(rng);
	}

	private SessionModel runningSession(SessionRegistry r, int players, List<UUID> out) {
		UUID host = UUID.randomUUID();
		out.add(host);
		SessionModel s = r.create(host, "test", new SessionConfig());
		for (int i = 1; i < players; i++) {
			UUID p = UUID.randomUUID();
			out.add(p);
			s.invite(p);
			assertNull(r.join(p, s));
		}
		assertNull(s.start());
		return s;
	}

	@Test
	void lifecycleCreateInviteJoinStart() {
		SessionRegistry r = registry();
		UUID a = UUID.randomUUID(), b = UUID.randomUUID();
		SessionModel s = r.create(a, "x", new SessionConfig());
		assertNotNull(r.join(b, s), "uninvited join must fail");
		assertNotNull(s.start(), "one player cannot start");
		s.invite(b);
		assertNull(r.join(b, s));
		assertNull(s.start());
		assertTrue(s.isRunning());
		assertEquals(1, s.epoch());
		assertEquals(2, s.assignment().players().size());
		assertNotNull(s.start());
	}

	@Test
	void everySupportedSizeStartsAndShufflesRepeatedly() {
		for (int n = 2; n <= 7; n++) {
			SessionRegistry r = registry();
			List<UUID> ps = new ArrayList<>();
			SessionModel s = runningSession(r, n, ps);
			for (int i = 0; i < 100; i++) {
				Assignment before = s.assignment();
				assertTrue(s.shuffle());
				assertEquals(0, s.assignment().repeatsFrom(before), "repeat ownership n=" + n);
				for (UUID p : ps) {
					assertFalse(s.assignment().categoriesOf(p).isEmpty());
				}
			}
			assertEquals(101, s.epoch());
		}
	}

	@Test
	void sessionIsLimitedToSevenPlayers() {
		SessionRegistry r = registry();
		List<UUID> ps = new ArrayList<>();
		SessionModel s = runningSession(r, 7, ps);
		UUID extra = UUID.randomUUID();
		s.invite(extra);
		assertNotNull(r.join(extra, s));
	}

	@Test
	void lateJoinReshufflesForNewCount() {
		SessionRegistry r = registry();
		List<UUID> ps = new ArrayList<>();
		SessionModel s = runningSession(r, 3, ps);
		int epoch = s.epoch();
		UUID late = UUID.randomUUID();
		s.invite(late);
		assertNull(r.join(late, s));
		assertEquals(4, s.assignment().players().size());
		assertTrue(s.epoch() > epoch);
	}

	@Test
	void leaverCategoriesGoToRemainingPlayers() {
		SessionRegistry r = registry();
		List<UUID> ps = new ArrayList<>();
		SessionModel s = runningSession(r, 4, ps);
		UUID leaver = ps.get(2);
		int epoch = s.epoch();
		assertEquals(SessionModel.Change.REASSIGNED, r.leave(leaver));
		assertFalse(s.assignment().players().contains(leaver));
		assertEquals(3, s.assignment().players().size());
		assertTrue(s.epoch() > epoch);
		assertNull(r.ofPlayer(leaver));
	}

	@Test
	void sessionEndsWhenBelowTwoPlayers() {
		SessionRegistry r = registry();
		List<UUID> ps = new ArrayList<>();
		SessionModel s = runningSession(r, 2, ps);
		assertEquals(SessionModel.Change.ENDED, r.leave(ps.get(1)));
		assertEquals(SessionModel.State.ENDED, s.state());
		assertTrue(r.all().isEmpty());
		assertNull(r.ofPlayer(ps.get(0)));
	}

	@Test
	void hostPassesToNextPlayer() {
		SessionRegistry r = registry();
		List<UUID> ps = new ArrayList<>();
		SessionModel s = runningSession(r, 3, ps);
		r.leave(ps.get(0));
		assertEquals(ps.get(1), s.host());
	}

	@Test
	void disconnectedPlayerCanReturnInGracePeriodOnly() {
		SessionRegistry r = registry();
		List<UUID> ps = new ArrayList<>();
		SessionModel s = runningSession(r, 3, ps);
		UUID gone = ps.get(1);
		r.disconnect(gone);
		assertEquals(2, s.size());
		assertSame(s, r.reconnect(gone));
		assertEquals(3, s.assignment().players().size());

		r.disconnect(gone);
		for (int i = 0; i < 20 * 121; i++) {
			r.tick();
		}
		assertNull(r.reconnect(gone));
	}

	@Test
	void timerShufflesAndCanBeDisabledOrChanged() {
		SessionRegistry r = registry();
		List<UUID> ps = new ArrayList<>();
		SessionModel s = runningSession(r, 3, ps);
		s.setShuffleMinutes(0);
		for (int i = 0; i < 20 * 60 * 30; i++) {
			assertTrue(r.tick().isEmpty());
		}
		int epoch = s.epoch();
		s.setShuffleMinutes(1);
		int fired = 0;
		for (int i = 0; i < 20 * 60 * 3 + 5; i++) {
			fired += r.tick().size();
		}
		assertEquals(3, fired);
		assertEquals(epoch + 3, s.epoch());
	}

	@Test
	void defaultTimerIsTenMinutes() {
		assertEquals(10, new SessionConfig().shuffleMinutes);
		assertEquals(12000L, ShuffleTimer.DEFAULT_INTERVAL_TICKS);
	}

	@Test
	void concurrentSessionsAreIndependent() {
		SessionRegistry r = registry();
		List<UUID> p1 = new ArrayList<>(), p2 = new ArrayList<>();
		SessionModel s1 = runningSession(r, 2, p1);
		UUID host2 = UUID.randomUUID();
		SessionModel s2 = r.create(host2, "test", new SessionConfig());
		assertNotEquals(s1.name(), s2.name());
		assertNull(r.ofPlayer(UUID.randomUUID()));
		assertSame(s1, r.ofPlayer(p1.get(0)));
		assertSame(s2, r.ofPlayer(host2));
		r.stop(s1);
		assertNull(r.ofPlayer(p1.get(0)));
		assertSame(s2, r.ofPlayer(host2));
		assertThrows(IllegalStateException.class, () -> r.create(host2, "again", new SessionConfig()));
	}

	@Test
	void fullReshuffleOnLeaveChangesGrouping() {
		SessionRegistry r = registry();
		SessionConfig cfg = new SessionConfig();
		cfg.leavePolicy = SessionConfig.LeavePolicy.FULL_RESHUFFLE;
		UUID host = UUID.randomUUID();
		SessionModel s = r.create(host, "f", cfg);
		List<UUID> others = new ArrayList<>();
		for (int i = 0; i < 4; i++) {
			UUID p = UUID.randomUUID();
			others.add(p);
			s.invite(p);
			r.join(p, s);
		}
		s.start();
		r.leave(others.get(0));
		assertEquals(4, s.assignment().players().size());
		for (UUID p : s.participants()) {
			assertFalse(s.assignment().categoriesOf(p).isEmpty());
		}
	}
}
