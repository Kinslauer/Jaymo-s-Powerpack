package com.jaymospowers.fight;

import com.jaymospowers.core.Dismember;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.wounds.BodyPlan;
import net.minecraft.world.entity.ai.attributes.Attributes;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.Map;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

final class Stagger {
	// The same per-fighter clock as Swing and Guard, including when a test advances a bout by hand.
	private static final Map<LivingEntity, Integer> REEL = new com.google.common.collect.MapMaker().weakKeys().makeMap();

	static boolean reeling(LivingEntity body) {
		// Dodge checks eligibility on both sides. Only the server owns the combat timers.
		if (body.level().isClientSide()) {
			return DarktideStatus.stunned(body);
		}
		return Posture.broken(body) || body.tickCount < REEL.getOrDefault(body, 0);
	}

	/** {@code body} is off balance for {@code ticks}. */
	static void off(LivingEntity body, int ticks) {
		REEL.merge(body, body.tickCount + ticks, Math::max);
		DarktideStatus.stun(body, ticks);
	}

	static void hit(Swing swing, LivingEntity body, int part) {
		if (!body.isAlive() || Drill.passive(body)) {
			return;
		}
		if (HeldBlow.armoured(body)) {
			return; // (the Killing Cleave swings on through a blow)
		}
		boolean thrown = (swing.finisher() || swing.charge >= 1.0F) && FightModules.RAGDOLLS && might(swing.owner) - might(body) >= 40 && limp(body, swing.owner);
		if (thrown) {
			// Their own stroke and guard end here. The reel below still follows, as a held body may refuse the throw.
			Tripped.clear(body);
			Guard.drop(body);
			Swing.cut(body);
		}
		if (Posture.broken(body)) {
			if (!thrown && Unparryable.heavy(swing) && limp(body, swing.owner)) {
				Tripped.clear(body);
			}
			if (FightModules.STAGGER) {
				jolt(swing, body, part, 0);
			}
			return;
		}
		if (!FightModules.STAGGER) {
			return;
		}
		if (swing.style == Style.FIST && swing.beat > 0 && !swing.finisher() && swing.charge < 1.0F) {
			jolt(swing, body, part, 0);
			return; // (a flurry that reeled its foe with every punch would never let them go: the last one does)
		}
		float weight = BladeSweep.power(swing);
		int ticks = Math.clamp(Math.round(weight * 0.6F), 2, 10);
		switch (part) {
			case Dismember.HEAD -> ticks += ticks / 2;
			case Dismember.LEFT_ARM, Dismember.RIGHT_ARM -> {
				Guard.drop(body);
				Swing.cut(body);
				ticks = Math.max(1, ticks / 2);
			}
			case Dismember.LEFT_LEG, Dismember.RIGHT_LEG -> {
				body.setSprinting(false);
				body.setDeltaMovement(body.getDeltaMovement().multiply(0.35, 1, 0.35));
				body.syncVelocity = true;
			}
			default -> { }
		}
		REEL.merge(body, body.tickCount + ticks, Math::max);
		DarktideStatus.stun(body, ticks);
		jolt(swing, body, part, ticks);
	}

	/** How fast a blow is seen to rock a body (blocks a tick): at the least, and more for each tick it reels for. */
	private static final double JOLT = 0.04, JOLT_TICK = 0.03;
	/** How hard the longest of these reels lurches (1 is a broken posture's), and how long that is (ticks). */
	private static final float JOLT_HARD = 0.6F, JOLT_LONG = 15.0F;

	/**
	 * {@code body} is seen to take the blow where it landed and the way it came, as hard as it reels for: {@code ticks}, or 0
	 * for one that only rocks it. It isn't moved by this; the blow's own push is what its feet step after.
	 */
	private static void jolt(Swing swing, LivingEntity body, int part, int ticks) {
		float yaw = (swing.owner.yBodyRot + swing.move.knockbackAngle()) * net.minecraft.util.Mth.DEG_TO_RAD;
		double speed = JOLT + JOLT_TICK * ticks, height = switch (part) {
			case Dismember.HEAD -> 1.0;
			case Dismember.LEFT_ARM, Dismember.RIGHT_ARM -> 0.75;
			case Dismember.LEFT_LEG, Dismember.RIGHT_LEG -> 0.1;
			default -> 0.6;
		};
		KitchenCompat.offBalance(body, -net.minecraft.util.Mth.sin(yaw) * speed, 0.0, net.minecraft.util.Mth.cos(yaw) * speed, height,
			Math.min(JOLT_HARD, JOLT_HARD * ticks / JOLT_LONG), ticks);
	}

	static void fall(LivingEntity body, LivingEntity attacker, boolean heavy) {
		Swing.cut(body);
		if (body instanceof ServerPlayer player && !Footing.falls(player)) {
			// (one roll for the whole fall: they reel where they stand)
			if (FightModules.STAGGER) {
				DarktideStatus.stun(body, Posture.BREAK_TICKS);
				reel(body, attacker);
			}
			return;
		}
		if (!heavy && body instanceof Mob mob && BodyPlan.of(mob) == BodyPlan.HUMANOID) {
			// (a broken posture staggers a person; a heavy blow is what puts them down)
			if (FightModules.STAGGER) {
				DarktideStatus.stun(body, Posture.BREAK_TICKS);
				reel(body, attacker);
			}
			return;
		}
		if (heavy && fling(body, attacker)) {
			DarktideStatus.stun(body, Posture.BREAK_TICKS);
		} else if (FightModules.STAGGER && !Tripped.lay(body, Posture.BREAK_TICKS)) {
			DarktideStatus.stun(body, Posture.BREAK_TICKS);
		}
	}

	/** How hard a broken guard throws {@code body} back onto its heels (blocks a tick): only seen, it isn't moved. */
	private static final double REEL_SHOVE = 0.3;

	/** {@code body} is seen to stagger away from {@code attacker}, fighting for its feet till its guard is back. */
	private static void reel(LivingEntity body, LivingEntity attacker) {
		Vec3 back = body.position().subtract(attacker.position()).multiply(1, 0, 1).normalize().scale(REEL_SHOVE);
		KitchenCompat.offBalance(body, back.x, 0.0, back.z, 0.6, 1.0F, Posture.BREAK_TICKS);
	}

	// Keep the former heavy blow scale for a decisive Might advantage.
	static int might(LivingEntity body) {
		if (body instanceof ServerPlayer player) {
			int might = KingdomsCompat.might(player);
			return might >= 0 ? might : Math.min(100, KitchenCompat.brawn(player) * 25);
		}
		if (!(body instanceof Mob mob)) {
			return 25;
		}
		if (BodyPlan.of(mob) == BodyPlan.HUMANOID) {
			return KingdomsCompat.call("fight.tactics.NpcMight", "might", new Class<?>[] {Mob.class}, null, mob) instanceof Integer value ? value : 25;
		}
		return mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)
			? Math.clamp(Math.round((float) mob.getAttributeValue(Attributes.ATTACK_DAMAGE) * 6), 0, 100) : 0;
	}

	/** {@link #fling}, if {@code body} doesn't keep its feet. */
	private static boolean limp(LivingEntity body, LivingEntity attacker) {
		return !(body instanceof ServerPlayer player && !Footing.falls(player)) && fling(body, attacker);
	}

	private static boolean fling(LivingEntity body, LivingEntity attacker) {
		if (!FightModules.RAGDOLLS) {
			return false;
		}
		Vec3 push = body.position().subtract(attacker.position()).multiply(1, 0, 1).normalize().scale(0.55);
		if (body instanceof ServerPlayer player) {
			return KitchenCompat.knockedLimp(player, push.x, 0.22, push.z);
		}
		return body instanceof Mob mob && KitchenCompat.knockBackLimp(mob, push.x, 0.22, push.z);
	}
}
