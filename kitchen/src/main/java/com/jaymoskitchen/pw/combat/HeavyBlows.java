package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.KMth;

import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-12): "Heavy attack knockback is still too far the ragdoll should only happen if you interrupt an enemy heavy
 * attack or hit them during their get up animation. otherwise it should be a stronger stagger if landed, that pushes them
 * back up to 3 blocks scaling on might." What a player's heavy (held) blow does to what it lands on ({@link CombatMode}):
 * <ul>
 * <li><b>Floored</b> ({@link #floors}): a mob winding up a red blow of its own ({@link AttackTells#windingUpHeavy}, or a
 * Kingdoms fighter's red swing), or anyone getting up off the ground (Kitchen's {@code GetUp}). It's thrown back as its
 * ragdoll, as every heavy used to throw.</li>
 * <li><b>Otherwise staggered</b>: the stronger stagger ({@link Stagger#heavy}) and a push back on its feet,
 * {@link #PUSH_LEAST} blocks at no Might up to {@link #PUSH_MOST} at full Might ({@link #pushSpeed}).</li>
 * </ul>
 * Kitchen's big-hit floor (its {@code HeavyHits}) leaves a heavy blow to this ({@code MobRagdolls.heavyBlow}). Powers'
 * copy is {@code com.jaymospowers.combat.HeavyBlows}: keep the two the same.
 */
public final class HeavyBlows {
	/** How far (blocks) a heavy that doesn't floor its foe pushes it back: at no Might, and at full Might. */
	public static final double PUSH_LEAST = 1.0, PUSH_MOST = 3.0;
	/**
	 * A body sliding on the ground keeps this share of its speed each tick (a plain block's friction, 0.6, times 0.91), so
	 * a push of speed v slides v / (1 - GROUND_KEEP) blocks all told.
	 */
	static final double GROUND_KEEP = 0.546;
	/** Without Kingdoms, each point of brawn (Strength's level, size) stands for this much Might (as Grip has Strength II for its 50). */
	static final int MIGHT_PER_BRAWN = 25;
	/** Kingdoms' Might runs to this. */
	static final int MIGHT_MOST = 100;

	private static final boolean KINGDOMS = FabricLoader.getInstance().isModLoaded("jaymoskingdoms");
	private static @Nullable Method redSwing, statValue;
	private static @Nullable Object mightStat;
	private static boolean looked;

	private HeavyBlows() {
	}

	/**
	 * Whether a player's heavy blow landing now on {@code target} floors it as a ragdoll: it interrupts a heavy blow of its
	 * own being wound up, or catches it getting up. Asked before the blow lands, which spoils the wind-up.
	 */
	public static boolean floors(LivingEntity target) {
		if (com.jaymoskitchen.ragdoll.GetUp.rising(target)) {
			return true;
		}
		return target instanceof Mob mob && (AttackTells.windingUpHeavy(mob) || kingdomsRed(mob));
	}

	/** The speed (blocks a tick along the ground) a heavy of {@code player}'s pushes its foe back at: {@link #PUSH_LEAST} to {@link #PUSH_MOST} blocks by Might. */
	public static double pushSpeed(Player player) {
		double share = KMth.clamp(might(player) / (double) MIGHT_MOST, 0.0, 1.0);
		return Mth.lerp(share, PUSH_LEAST, PUSH_MOST) * (1.0 - GROUND_KEEP);
	}

	/** {@code player}'s Might (0 to 100): Kingdoms' own, or without Kingdoms their brawn's ({@link #MIGHT_PER_BRAWN}). */
	public static int might(Player player) {
		look();
		if (statValue != null && mightStat != null) {
			try {
				if (statValue.invoke(null, player, mightStat) instanceof Integer value) {
					return value;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				statValue = null;
			}
		}
		return Math.min(MIGHT_MOST, com.jaymoskitchen.corpse.Hauling.brawn(player) * MIGHT_PER_BRAWN);
	}

	/** Whether {@code mob} is a Kingdoms fighter winding up a red swing ({@code MobCombat.redWindingUp}). */
	private static boolean kingdomsRed(Mob mob) {
		look();
		if (redSwing == null) {
			return false;
		}
		try {
			return Boolean.TRUE.equals(redSwing.invoke(null, mob));
		} catch (ReflectiveOperationException | RuntimeException e) {
			redSwing = null;
			return false;
		}
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!KINGDOMS) {
			return;
		}
		try {
			redSwing = Class.forName("com.jaymoskingdoms.MobCombat").getMethod("redWindingUp", Mob.class);
		} catch (ReflectiveOperationException | LinkageError e) {
			redSwing = null;
		}
		try {
			Class<?> stat = Class.forName("com.jaymoskingdoms.Stats$Stat");
			for (Object each : stat.getEnumConstants()) {
				if (((Enum<?>) each).name().equals("MIGHT")) {
					mightStat = each;
				}
			}
			statValue = Class.forName("com.jaymoskingdoms.Stats").getMethod("value", Player.class, stat);
		} catch (ReflectiveOperationException | LinkageError e) {
			statValue = null;
		}
	}
}
