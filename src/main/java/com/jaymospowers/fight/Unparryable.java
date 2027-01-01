package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;

/** Attack tags shared with Kingdoms. Only a precise melee parry can turn a red attack. */
public final class Unparryable {
	/** The tag on an attacker whose blow under way is red. */
	public static final String TAG = "jaymospowers.unparryable";

	/** A violet blow passes a held guard, but a fresh guard can parry it. */
	public static final String VIOLET = "jaymospowers.unblockable";

	/**
	 * Weapons whose every blow is violet, as though their wielder carried {@link #VIOLET}: Jaymo's Kingdoms' studded clubs,
	 * heavy enough to beat a held guard or shield down.
	 */
	public static final TagKey<Item> THROUGH_GUARD = TagKey.create(Registries.ITEM, JaymosPowers.id("through_guard"));

	/** Whether {@code attacker}'s blow now is violet: it carries the tag, or swings a weapon that goes through a guard. */
	public static boolean violet(Entity attacker) {
		return attacker.entityTags().contains(VIOLET) || attacker instanceof LivingEntity living && living.getMainHandItem().is(THROUGH_GUARD);
	}

	static boolean heavy(Swing swing) {
		return FightModules.HEAVIES && (School.drag(swing.style, swing.move) >= 0.9F || School.heavy(swing.move) || swing.charge >= 1.0F || Drill.red(swing.owner) || swing.owner.entityTags().contains(TAG));
	}

	private Unparryable() {
	}
}
