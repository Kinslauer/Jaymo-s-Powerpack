package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.BetterCombatWeapons;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * The scythe's own job (Andy, 2026-12-06: "every weapon needs a reason to use it and we should add a scythe"; his picks
 * on the Scythe Picks page, 2026-12-09; docs/Scythe-Plan.md). Every weapon Better Combat files as a {@code scythe} (the
 * six war scythes, the tinkered farm scythe, the Hornscythe, the Gravelight, and so the Reaper's Soul Scythe) <b>mows</b>:
 * <ul>
 * <li>The more foes one swing catches, the harder it cuts each of them: +{@link #PER_FOE} for every foe past the first,
 * counted up to {@link #MOST} foes (+60%). One foe alone takes {@link #ALONE}: the scythe is clumsy in a duel.</li>
 * <li><b>The draw cut</b>: a scythe cuts by drawing through. Its two flat cuts slide each foe they catch sideways the way
 * the blade travels ({@link #DRAW}, and a little away, {@link #DRAW_AWAY}), bunching a crowd for the next swing. The 360°
 * whirl throws everyone it catches straight out ({@link #THROW}).</li>
 * <li>The <b>Swathe</b> enchantment (I to III, {@link #SWATHE}) widens the flat cuts by {@link #SWATHE_DEGREES} a level
 * (the client finds the targets, so it is widened in {@code TwoHandedSweepMixin}).</li>
 * </ul>
 * The count is the foes the swing's own arc caught, read from Better Combat's attack request before any blow lands
 * ({@code compat/mixin/MowingSwingMixin}); the bonus goes on each of those foes' blow once ({@code mixin/MowingBlowMixin}),
 * so blows carried on to others (the Warlord's Cleave, the Soul Scythe's reaping) neither count nor take it. Only players
 * mow for now: mobs don't send Better Combat's request.
 */
public final class Mowing {
	/** Better Combat's category for a scythe. */
	public static final String CATEGORY = "scythe";
	/** Damage added to each foe for every foe past the first that one swing catches; foes counted at most. */
	public static final float PER_FOE = 0.2F;
	public static final int MOST = 4;
	/** The damage a swing that catches one foe alone deals (times). */
	public static final float ALONE = 0.85F;
	/** The flat cuts' sideways slide (a push; it carries a foe on the ground about half a block) and the bit away from you. */
	public static final double DRAW = 0.23, DRAW_AWAY = 0.09;
	/** The whirl's throw straight out from you (about 0.9 block on the ground). */
	public static final double THROW = 0.4;
	/** A swing's arc at or past this (degrees) is the whirl. */
	public static final double WHIRL_ARC = 300.0;
	/** Swathe, and the degrees each level adds to a scythe's flat cuts. */
	public static final ResourceKey<Enchantment> SWATHE = ResourceKey.create(Registries.ENCHANTMENT, JaymosPowers.id("swathe"));
	public static final double SWATHE_DEGREES = 20.0;

	/** The blade's way across a flat cut, as the player sees it. */
	public static final int NO_SIDE = 0, TO_LEFT = 1, TO_RIGHT = -1;

	/** One scythe swing being dealt: how many it caught, which of them are still to take the bonus, how the blade moves. */
	private record Swing(int caught, Set<Integer> due, boolean whirl, int side, Vec3 look) {
	}

	/** Server thread only: a swing lasts from Better Combat's request to the end of its blows. */
	private static final Map<UUID, Swing> SWINGS = new HashMap<>();

	private Mowing() {
	}

	/** Whether {@code stack} mows: a weapon Better Combat files as a scythe. */
	public static boolean mows(ItemStack stack) {
		return !stack.isEmpty() && CATEGORY.equalsIgnoreCase(BetterCombatWeapons.category(stack));
	}

	/**
	 * Better Combat is about to deal {@code player}'s swing to {@code caught} (the ids of the foes it may strike). The
	 * swing's arc is {@code arc} degrees and its animation {@code animation} (its name says which way a flat cut goes).
	 */
	public static void begin(ServerPlayer player, Set<Integer> caught, double arc, String animation) {
		if (caught.isEmpty()) {
			SWINGS.remove(player.getUUID());
			return;
		}
		String n = animation == null ? "" : animation.toLowerCase(java.util.Locale.ROOT);
		// (Better Combat's "slash_horizontal_right" is the cut from right to left, its description says)
		int side = n.contains("right") ? TO_LEFT : n.contains("left") ? TO_RIGHT : NO_SIDE;
		Vec3 look = player.getLookAngle().multiply(1.0, 0.0, 1.0);
		SWINGS.put(player.getUUID(), new Swing(caught.size(), new HashSet<>(caught), arc >= WHIRL_ARC, side, look));
	}

	/** {@code player}'s swing has been dealt. */
	public static void end(ServerPlayer player) {
		SWINGS.remove(player.getUUID());
	}

	/** The damage times this for a swing that caught {@code caught} foes. */
	public static float factor(int caught) {
		return caught <= 1 ? ALONE : 1.0F + PER_FOE * (Math.min(caught, MOST) - 1);
	}

	/** {@code player}'s blow on {@code target}, {@code damage} before: mowed, if it is a scythe swing's own blow on a foe it caught. */
	public static float blow(Entity player, Entity target, float damage) {
		if (!(player instanceof ServerPlayer p) || SWINGS.isEmpty()) {
			return damage;
		}
		Swing swing = SWINGS.get(p.getUUID());
		if (swing == null || !swing.due().contains(target.getId())) {
			return damage;
		}
		return damage * factor(swing.caught());
	}

	/** {@code player}'s blow on {@code target} has landed: the draw cut slides it, the whirl throws it out. Once per foe a swing. */
	public static void landed(Entity player, Entity target) {
		if (!(player instanceof ServerPlayer p) || SWINGS.isEmpty()) {
			return;
		}
		Swing swing = SWINGS.get(p.getUUID());
		if (swing == null || !swing.due().remove(target.getId()) || !(target instanceof LivingEntity living) || !living.isAlive()) {
			return;
		}
		Vec3 away = target.position().subtract(p.position()).multiply(1.0, 0.0, 1.0);
		Vec3 look = swing.look().lengthSqr() < 1.0E-4 ? Vec3.ZERO : swing.look().normalize();
		away = away.lengthSqr() < 1.0E-4 ? look : away.normalize();
		Vec3 push;
		if (swing.whirl()) {
			push = away.scale(THROW);
		} else if (swing.side() != NO_SIDE && look != Vec3.ZERO) {
			// the player's left, when facing along look (facing south, +z, the left is east, +x)
			Vec3 left = new Vec3(look.z, 0.0, -look.x);
			push = left.scale(DRAW * swing.side()).add(away.scale(DRAW_AWAY));
		} else {
			return;
		}
		double resist = 1.0 - Math.min(1.0, living.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE));
		if (resist <= 0.0) {
			return;
		}
		living.push(push.x * resist, 0.0, push.z * resist);
		living.needsSync = true;
	}

	/** The level of Swathe on {@code stack} (0 if none, or not a scythe). */
	public static int swathe(Level level, ItemStack stack) {
		if (!mows(stack)) {
			return 0;
		}
		return level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).get(SWATHE)
			.map(h -> EnchantmentHelper.getItemEnchantmentLevel((Holder<Enchantment>) h, stack)).orElse(0);
	}

	/** A scythe's flat cut of {@code arc} degrees (already widened as a two-hander's), widened by its Swathe; the whirl is left alone. */
	public static double swatheArc(Level level, ItemStack stack, double arc) {
		if (arc <= 0.0 || arc >= 360.0) {
			return arc;
		}
		int swathe = swathe(level, stack);
		return swathe <= 0 ? arc : Math.min(360.0, arc + SWATHE_DEGREES * swathe);
	}
}
