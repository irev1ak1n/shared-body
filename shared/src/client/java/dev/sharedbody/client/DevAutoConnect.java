package dev.sharedbody.client;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/** Test helper: joins the server named by -Dsharedbody.autoconnect=host:port from the title screen. */
final class DevAutoConnect {
	private static boolean done;
	private static int titleTicks;

	private DevAutoConnect() {
	}

	static void install() {
		String target = System.getProperty("sharedbody.autoconnect");
		if (target == null) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			if (done || !(ClientCompat.screen(mc) instanceof TitleScreen) || mc.level != null) {
				return;
			}
			if (++titleTicks < 60) {
				return;
			}
			done = true;
			ServerData data = new ServerData("sharedbody-test", target, ServerData.Type.OTHER);
			ConnectScreen.startConnecting(ClientCompat.screen(mc), Minecraft.getInstance(), ServerAddress.parseString(target), data, false, null);
		});
	}
}
