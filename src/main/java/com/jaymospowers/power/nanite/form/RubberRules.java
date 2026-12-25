package com.jaymospowers.power.nanite.form;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Rubber-folk get two of the nanite body's tricks (Andy's pick X6 from Nanotech Body; they're the Mad Tinkerer's work too):
 * they squeeze through bars, fences, chains, grates and the holes in doors as a nanite body streams through them
 * ({@link SlipRules}: the hard kind only, not leaves), and, holding jump as they land, they bounce back up, higher each
 * time, as the ball does when pumped ({@code EntityMixin}); a landing they bounce off doesn't hurt. A cell, a collar or a
 * locked door still holds them ({@link HeldRules}). Who is Rubber-folk is Kingdoms' heritage, synced to everyone.
 */
public final class RubberRules {
	private RubberRules() {
	}

	/** How much more each pumped landing sends them up than they came down (blocks per tick), and the most (about 13 blocks high). */
	public static final double PUMP = 0.3, PUMP_TOP = 1.6;
	/** The slowest landing that bounces at all (blocks per tick; a plain jump lands at about 0.4). */
	public static final double BOUNCE_MIN = 0.3;

	private static @Nullable MethodHandle heritageOf;
	private static boolean looked;

	/** Is this player Rubber-folk (Kingdoms' heritage; never without Kingdoms)? Either side. */
	public static boolean rubber(final Player player) {
		if (!looked) {
			looked = true;
			try {
				final Class<?> heritage = Class.forName("com.jaymoskingdoms.Heritage");
				final Class<?> kind = Class.forName("com.jaymoskingdoms.Heritage$Kind");
				heritageOf = MethodHandles.publicLookup().findStatic(heritage, "of", MethodType.methodType(kind, Player.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				heritageOf = null;
			}
		}
		if (heritageOf == null) {
			return false;
		}
		try {
			final Object kind = heritageOf.invoke(player);
			return kind instanceof Enum<?> e && e.name().equals("RUBBERFOLK");
		} catch (Throwable t) {
			return false;
		}
	}

	/** Under a canopy now (the client's parachute, {@code RubberShapesClient}): Rubber-folk in the air, holding Sneak and Jump. */
	public static boolean chuting(final Player player) {
		return !player.onGround() && !player.isSpectator() && !player.isPassenger() && !player.getAbilities().flying
			&& ClimbRules.input(player).jump() && ClimbRules.input(player).shift() && rubber(player);
	}

	/** Bouncing a landing now: Rubber-folk, holding jump, not crouched. */
	public static boolean bouncing(final Player player) {
		return !player.isSuppressingBounce() && !player.isSpectator() && !player.isPassenger() && !player.getAbilities().flying
			&& ClimbRules.input(player).jump() && rubber(player);
	}
}
