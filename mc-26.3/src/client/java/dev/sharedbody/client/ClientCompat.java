package dev.sharedbody.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** Client-side differences between Minecraft versions. */
public final class ClientCompat {
	private ClientCompat() {
	}

	public static Screen screen(Minecraft mc) {
		return mc.gui.screen();
	}
}
