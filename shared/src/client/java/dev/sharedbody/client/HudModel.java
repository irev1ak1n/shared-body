package dev.sharedbody.client;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import dev.sharedbody.net.Payloads;

/** Turns the client state into the lines the HUD shows. Drawing itself is version specific. */
public final class HudModel {
	public record Line(String text, int color) {
	}

	private static final int WHITE = 0xFFFFFFFF;
	private static final int GOLD = 0xFFFFAA00;
	private static final int GRAY = 0xFFAAAAAA;
	private static final int GREEN = 0xFF55FF55;

	private HudModel() {
	}

	public static List<Line> lines(UUID self) {
		List<Line> lines = new ArrayList<>();
		ClientConfig cfg = ClientConfig.get();
		String header = "Shared Body: " + ClientState.sessionName() + " (" + ClientState.members().size() + " players"
			+ (ClientState.running() ? "" : ", waiting") + ")";
		lines.add(new Line(header, WHITE));
		if (ClientState.shuffleSeconds() >= 0) {
			int s = ClientState.shuffleSeconds();
			lines.add(new Line(String.format("Next shuffle: %d:%02d", s / 60, s % 60), GRAY));
		} else {
			lines.add(new Line("Auto shuffle: off", GRAY));
		}
		List<Payloads.Member> members = ClientState.members();
		for (int i = 0; i < members.size(); i++) {
			boolean me = members.get(i).id().equals(self);
			if (!me && !cfg.showOthers) {
				continue;
			}
			String cats = String.join(", ", ClientState.categoriesOf(i).stream().map(ClientState::label).toList());
			lines.add(new Line((me ? "You" : members.get(i).name()) + ": " + cats, me ? GOLD : WHITE));
		}
		String notice = ClientState.notice();
		if (!notice.isEmpty()) {
			lines.add(new Line(notice, GREEN));
		}
		return lines;
	}
}
