package com.jaymoskingdoms.player.gear;

import com.jaymoskingdoms.BetterCombatBridge;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The scythe mows (Andy's scythe picks, 2026-12-09; docs/Scythe-Plan.md): the more foes one swing catches, the harder it
 * cuts each of them, and one foe alone takes less. Jaymo's Powers does it for players' Better Combat swings
 * ({@code combat/Mowing}); this is the same rule for what Kingdoms deals itself: a fighter's scythe swing
 * ({@link MobCombat}; Andy: "Yes, same bonus, same push"), and the scythe's own Weapon Forms ({@code forms/ScytheForms}).
 * The numbers are Powers' own, kept the same here so Kingdoms runs without it.
 */
public final class ScytheMowing {
	/** Better Combat's category for a scythe. */
	public static final String CATEGORY = "scythe";
	/** Added for every foe past the first one swing catches, counted up to {@link #MOST}; one foe alone takes {@link #ALONE}. */
	public static final float PER_FOE = 0.2F, ALONE = 0.85F;
	public static final int MOST = 4;
	/** The draw cut's slide sideways and the little away from the swinger; the whirl's throw straight out. */
	public static final double DRAW = 0.23, DRAW_AWAY = 0.09, THROW = 0.4;
	/** A swing's arc at or past this (degrees) is the whirl. */
	public static final double WHIRL_ARC = 300.0;
	/** The blade's way across a flat cut, as the swinger sees it. */
	public static final int NO_SIDE = 0, TO_LEFT = 1, TO_RIGHT = -1;

	private ScytheMowing() {
	}

	/** Whether {@code weapon} is a scythe (Better Combat's category); false without Better Combat. */
	public static boolean mows(ItemStack weapon) {
		return CATEGORY.equals(BetterCombatBridge.category(weapon));
	}

	/** The damage times this for a swing that caught {@code caught} foes. */
	public static float factor(int caught) {
		return caught <= 1 ? ALONE : 1.0F + PER_FOE * (Math.min(caught, MOST) - 1);
	}

	/** The way a flat cut drawn with {@code animation} moves the blade (Better Combat's "slash_horizontal_right" cuts right to left). */
	public static int side(@Nullable String animation) {
		if (animation == null) {
			return NO_SIDE;
		}
		String n = animation.toLowerCase(java.util.Locale.ROOT);
		return n.contains("right") ? TO_LEFT : n.contains("left") ? TO_RIGHT : NO_SIDE;
	}

	/**
	 * {@code swinger}'s scythe has struck {@code foe}: the draw cut slides it {@code side} ({@link #TO_LEFT}, {@link #TO_RIGHT})
	 * across {@code facing} and a little away, or, a {@code whirl}, throws it straight out. Knockback resistance takes off its share.
	 */
	public static void draw(Entity swinger, LivingEntity foe, Vec3 facing, int side, boolean whirl) {
		if (!foe.isAlive()) {
			return;
		}
		Vec3 look = facing.multiply(1.0, 0.0, 1.0);
		look = look.lengthSqr() < 1.0E-4 ? Vec3.ZERO : look.normalize();
		Vec3 away = foe.position().subtract(swinger.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-4 ? look : away.normalize();
		Vec3 push;
		if (whirl) {
			push = away.scale(THROW);
		} else if (side != NO_SIDE && look != Vec3.ZERO) {
			// the swinger's left, facing along look (facing south, +z, the left is east, +x)
			push = new Vec3(look.z, 0.0, -look.x).scale(DRAW * side).add(away.scale(DRAW_AWAY));
		} else {
			return;
		}
		double resist = 1.0 - Math.min(1.0, foe.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
		if (resist <= 0.0) {
			return;
		}
		foe.push(push.x * resist, 0.0, push.z * resist);
		foe.needsSync = true;
	}
}
