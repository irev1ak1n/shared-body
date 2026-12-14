package dev.sharedbody.client;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/** Client-side differences between Minecraft versions. */
public final class ClientCompat {
	private ClientCompat() {
	}

	public static Screen screen(Minecraft mc) {
		return mc.gui.screen();
	}

	public static boolean isContainerScreen(Minecraft mc) {
		return screen(mc) instanceof AbstractContainerScreen<?>;
	}

	public static void closeScreen(Minecraft mc) {
		mc.setScreenAndShow(null);
	}

	public static boolean controlDown(Minecraft mc) {
		return com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_LCONTROL)
			|| com.mojang.blaze3d.platform.InputConstants.isKeyDown(com.mojang.blaze3d.platform.InputConstants.KEY_RCONTROL);
	}

	public static net.minecraft.client.KeyMapping registerKey(net.minecraft.client.KeyMapping k) {
		return KeyMappingHelper.registerKeyMapping(k);
	}
}
