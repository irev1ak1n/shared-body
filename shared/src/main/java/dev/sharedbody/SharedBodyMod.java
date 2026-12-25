package dev.sharedbody;

import dev.sharedbody.body.SessionManager;
import dev.sharedbody.command.SharedBodyCommand;
import dev.sharedbody.net.Payloads;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class SharedBodyMod implements ModInitializer {
	public static final String MOD_ID = "sharedbody";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ServerConfig.load();
		Payloads.register();
		loadDevTools();

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
			SharedBodyCommand.register(dispatcher));

		ServerTickEvents.END_SERVER_TICK.register(SessionManager::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
			SessionManager.onDisconnect(server, handler.getPlayer()));
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
			SessionManager.onJoin(server, handler.getPlayer()));
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents.SERVER_STOPPING.register(SessionManager::shutdown);
	}

	/** Test harness lives in the repo but not in the release jar, so it is looked up by name. */
	private static void loadDevTools() {
		if (!Boolean.getBoolean("sharedbody.selftest") && !Boolean.getBoolean("sharedbody.realtest")) {
			return;
		}
		try {
			Class.forName("dev.sharedbody.dev.SelfTest").getMethod("install").invoke(null);
		} catch (ReflectiveOperationException e) {
			LOGGER.error("Could not start the test harness", e);
		}
	}
}
