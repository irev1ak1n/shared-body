package dev.sharedbody.core;

/** The seven independently assignable control categories. */
public enum Category {
	MOVEMENT("movement"),
	JUMP_CROUCH("jump_crouch"),
	LOOKING("looking"),
	CRAFTING_INVENTORY("crafting_inventory"),
	ATTACK_BREAK("attack_break"),
	HOTBAR("hotbar"),
	PLACE_INTERACT("place_interact");

	public static final int COUNT = values().length;

	private final String id;

	Category(String id) {
		this.id = id;
	}

	public String id() {
		return id;
	}

	public static Category byId(String id) {
		for (Category c : values()) {
			if (c.id.equals(id)) {
				return c;
			}
		}
		return null;
	}
}
