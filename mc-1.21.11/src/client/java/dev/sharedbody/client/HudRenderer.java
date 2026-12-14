package dev.sharedbody.client;

import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.compat.Compat;
import dev.sharedbody.net.Payloads;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/** Draws the Shared Body HUD: controls, shuffle timer, and the body's hotbar and health. */
public final class HudRenderer {
	private HudRenderer() {
	}

	public static void register() {
		HudElementRegistry.addLast(Compat.id(SharedBodyMod.MOD_ID, "hud"), (graphics, tracker) -> draw(graphics));
	}

	private static void draw(GuiGraphics g) {
		Minecraft mc = Minecraft.getInstance();
		ClientConfig cfg = ClientConfig.get();
		if (!ClientState.active() || mc.player == null || !cfg.hudVisible) {
			return;
		}
		List<HudModel.Line> lines = HudModel.lines(mc.player.getUUID());
		int x = cfg.hudX, y = cfg.hudY;
		int width = 0;
		for (HudModel.Line l : lines) {
			width = Math.max(width, mc.font.width(l.text()));
		}
		g.fill(x - 2, y - 2, x + width + 2, y + lines.size() * 10 + 1, 0x80000000);
		for (HudModel.Line l : lines) {
			g.drawString(mc.font, l.text(), x, y, l.color(), true);
			y += 10;
		}
		if (cfg.showBodyStatus) {
			drawBody(g, mc);
		}
	}

	private static void drawBody(GuiGraphics g, Minecraft mc) {
		Payloads.BodyStatus s = ClientState.status();
		if (s == null) {
			return;
		}
		int sw = mc.getWindow().getGuiScaledWidth();
		int sh = mc.getWindow().getGuiScaledHeight();
		int left = sw / 2 - 91;
		int top = sh - 22;
		g.fill(left - 1, top - 1, left + 182, top + 21, 0x90000000);
		for (int i = 0; i < 9; i++) {
			int ix = left + i * 20 + 2;
			if (i == s.selected()) {
				g.fill(ix - 2, top - 1, ix + 18, top + 21, 0xC0FFFFFF);
				g.fill(ix - 1, top, ix + 17, top + 20, 0xFF202020);
			}
			ItemStack stack = s.hotbar().get(i);
			g.renderItem(stack, ix, top + 2);
			g.renderItemDecorations(mc.font, stack, ix, top + 2);
		}
		g.renderItem(s.offhand(), left - 24, top + 2);
		String vitals = String.format("HP %.0f%s   Food %d   XP %d", s.health(),
			s.absorption() > 0 ? String.format(" (+%.0f)", s.absorption()) : "", s.food(), s.xpLevel());
		g.drawString(mc.font, vitals, sw / 2 - mc.font.width(vitals) / 2, top - 12, 0xFFFFFFFF, true);
	}
}
