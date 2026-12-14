package dev.sharedbody.core.skin;

import dev.sharedbody.core.Category;

/**
 * The six parts of a player model. Each is filled from the skin of the player who owns the
 * matching control, so the body looks like what it is: a mix of its drivers.
 */
public enum BodyRegion {
	HEAD(Category.LOOKING),
	TORSO(Category.CRAFTING_INVENTORY),
	RIGHT_ARM(Category.ATTACK_BREAK),
	LEFT_ARM(Category.PLACE_INTERACT),
	RIGHT_LEG(Category.MOVEMENT),
	LEFT_LEG(Category.JUMP_CROUCH);

	private final Category category;

	BodyRegion(Category category) {
		this.category = category;
	}

	public Category category() {
		return category;
	}
}
