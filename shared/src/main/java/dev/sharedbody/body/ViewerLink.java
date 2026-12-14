package dev.sharedbody.body;

import dev.sharedbody.mixin.PlayerAccessor;
import dev.sharedbody.mixin.ServerPlayerInvoker;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/**
 * One participant's connection to the shared body. While linked, the participant's own
 * inventory object is swapped for the body's, so every vanilla inventory and container
 * screen edits the body's items and is validated by vanilla code. Their real inventory is
 * kept untouched and is what gets saved to disk and handed back afterwards.
 */
public final class ViewerLink {
	/** Saved with the player, so a crash while linked can be cleaned up on the next login. */
	public static final String TAG = "sharedbody_viewer";

	private static final Map<UUID, ViewerLink> LINKS = new ConcurrentHashMap<>();

	public final ServerPlayer viewer;
	final Inventory originalInventory;
	final InventoryMenu originalMenu;
	final GameType originalGameType;
	final ResourceKey<Level> originalDimension;
	final double x, y, z;
	final float yaw, pitch;

	private ViewerLink(ServerPlayer viewer) {
		this.viewer = viewer;
		this.originalInventory = viewer.getInventory();
		this.originalMenu = viewer.inventoryMenu;
		this.originalGameType = viewer.gameMode();
		this.originalDimension = viewer.level().dimension();
		this.x = viewer.getX();
		this.y = viewer.getY();
		this.z = viewer.getZ();
		this.yaw = viewer.getYRot();
		this.pitch = viewer.getXRot();
	}

	/** The link for this player, or null if they are not driving a body. */
	public static ViewerLink of(net.minecraft.world.entity.Entity player) {
		return player instanceof ServerPlayer sp ? LINKS.get(sp.getUUID()) : null;
	}

	static ViewerLink attach(ServerPlayer viewer, BodyPlayer body) {
		ViewerLink link = new ViewerLink(viewer);
		LINKS.put(viewer.getUUID(), link);
		viewer.addTag(TAG);
		viewer.closeContainer();
		link.bindInventory(body);
		viewer.setGameMode(GameType.SPECTATOR);
		viewer.setCamera(body);
		return link;
	}

	/** Points the participant's inventory at the (possibly new) body. */
	void bindInventory(BodyPlayer body) {
		viewer.closeContainer();
		setInventory(body.getInventory(), new InventoryMenu(body.getInventory(), true, viewer));
	}

	/** Gives the participant their own inventory back. */
	void detach() {
		viewer.closeContainer();
		LINKS.remove(viewer.getUUID());
		viewer.removeTag(TAG);
		setInventory(originalInventory, originalMenu);
		viewer.setCamera(viewer);
		viewer.setGameMode(originalGameType);
	}

	private void setInventory(Inventory inventory, InventoryMenu menu) {
		PlayerAccessor accessor = (PlayerAccessor) (Object) viewer;
		accessor.sharedbody$setInventory(inventory);
		accessor.sharedbody$setInventoryMenu(menu);
		viewer.containerMenu = menu;
		((ServerPlayerInvoker) viewer).sharedbody$initMenu(menu);
		menu.sendAllDataToRemote();
		syncHeldSlot();
	}

	void syncHeldSlot() {
		if (viewer.connection != null) {
			viewer.connection.send(new ClientboundSetHeldSlotPacket(viewer.getInventory().getSelectedSlot()));
		}
	}

	/** Used by tests and shutdown paths that must clear all links. */
	static void forget(UUID id) {
		LINKS.remove(id);
	}

	/** The original inventory, for saving the participant's real items. */
	public Inventory original() {
		return originalInventory;
	}
}
