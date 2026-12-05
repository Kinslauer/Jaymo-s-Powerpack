package com.jaymospowers.combat;

import com.jaymospowers.core.Carry;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import com.jaymospowers.power.darktide.DarktideStatus;
import com.jaymospowers.power.web.KitchenCompat;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ground fighting for humanoid enemies: while knocked down (ragdolled, getting up, or tripped), a humanoid fighter can
 * still slash or sweep at anyone crowding over them, and catches onto players who repeatedly kick or camp them on the
 * ground by countering faster with a telegraphed leg-sweep.
 */
public final class GroundFight {
	/** Reach (blocks) of a strike from the ground. */
	static final double REACH = 2.8;
	/** Wind-up ticks before the strike lands: base, and sharper once the enemy has caught onto your tactics. */
	static final int BASE_WINDUP = 10, ADAPTED_WINDUP = 7;
	/** Cooldown (ticks) between ground attacks: base and adapted. */
	static final int BASE_COOLDOWN = 45, ADAPTED_COOLDOWN = 30;
	/** Ticks between opportunity rolls while grounded, and how long tactical memory lasts (ticks). */
	static final int SCAN_EVERY = 8, MEMORY_TICKS = 600;
	/** Share of attack damage dealt from the ground (unarmed vs armed with a melee weapon). */
	static final float UNARMED_SHARE = 0.65F, ARMED_SHARE = 0.85F;
	/** Shove applied on a counter leg-sweep (blocks/tick) and brief check stun (ticks). */
	static final double SWEEP_SHOVE = 0.55, SWEEP_LIFT = 0.14;
	static final int SWEEP_STUN = 10;

	private static final class State {
		LivingEntity foe;
		/** Game time when the current telegraphed ground strike lands (-1 if not winding up). */
		long strikeAt = -1L;
		boolean counterSweep;
		long nextAt;
		long lastScan;
		/** Tactical memory: kicks and ground hits taken recently. */
		int kicks, groundHits;
		long lastRemembered;
	}

	private static final Map<Mob, State> STATES = new WeakHashMap<>();

	private GroundFight() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(GroundFight::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (!blocked && taken > 0.0F && entity instanceof Mob mob && grounded(mob) && eligible(mob)
				&& source.getEntity() instanceof LivingEntity attacker && attacker != mob) {
				remember(mob, attacker, false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> STATES.clear());
	}

	/** Whether {@code entity} is on the ground (ragdolled, getting up, or tripped — not downed/unconscious). */
	static boolean grounded(LivingEntity entity) {
		return !Downed.isDowned(entity) && (KitchenCompat.isLimp(entity) || KitchenCompat.isRising(entity) || Tripped.tripped(entity));
	}

	/** Whether {@code mob} is a humanoid fighter capable of attacking from the ground. */
	private static boolean eligible(Mob mob) {
		if (!mob.isAlive() || mob.isNoAi() || mob.isRemoved() || mob.isPassenger() || Seize.held(mob) || Carry.isCarried(mob)) {
			return false;
		}
		if (mob.getType().builtInRegistryHolder().is(BodyPlan.BOSSES)) {
			return false;
		}
		return BodyPlan.of(mob) == BodyPlan.HUMANOID;
	}

	/** Called by {@link Bash#kick} when a grounded enemy is kicked back down: they remember the tactic. */
	public static void onKicked(LivingEntity kicker, LivingEntity target) {
		if (target instanceof Mob mob && eligible(mob) && kicker != mob) {
			remember(mob, kicker, true);
		}
	}

	private static void remember(Mob mob, LivingEntity foe, boolean kicked) {
		long now = mob.level().getGameTime();
		State s = STATES.computeIfAbsent(mob, k -> new State());
		if (now - s.lastRemembered > MEMORY_TICKS) {
			s.kicks = 0;
			s.groundHits = 0;
		}
		s.lastRemembered = now;
		s.foe = foe;
		if (kicked) {
			s.kicks++;
			// catching onto repeated kicks: ready to counter sooner on the next opening
			if (s.kicks >= 1 && s.strikeAt < 0L) {
				s.nextAt = Math.min(s.nextAt, now + 6);
			}
		} else {
			s.groundHits++;
		}
	}

	private static void tick(MinecraftServer server) {
		if (STATES.isEmpty()) {
			return;
		}
		var it = STATES.entrySet().iterator();
		while (it.hasNext()) {
			var entry = it.next();
			Mob mob = entry.getKey();
			State s = entry.getValue();
			if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
				it.remove();
				continue;
			}
			long now = level.getGameTime();
			if (now - s.lastRemembered > MEMORY_TICKS && s.strikeAt < 0L) {
				it.remove();
				continue;
			}
			if (!grounded(mob) || !eligible(mob)) {
				s.strikeAt = -1L;
				continue;
			}
			LivingEntity target = targetOf(mob, s);
			if (target == null) {
				s.strikeAt = -1L;
				continue;
			}
			if (s.strikeAt >= 0L) {
				if (now >= s.strikeAt) {
					s.strikeAt = -1L;
					strike(level, mob, target, s, now);
				}
				continue;
			}
			if (now < s.nextAt || now - s.lastScan < SCAN_EVERY) {
				continue;
			}
			s.lastScan = now;
			if (mob.distanceToSqr(target) > REACH * REACH || !mob.hasLineOfSight(target)) {
				continue;
			}
			boolean adapted = s.kicks >= 1 || s.groundHits >= 2;
			float chance = adapted ? Math.min(0.85F, 0.45F + 0.15F * (s.kicks + s.groundHits / 2)) : 0.25F;
			if (mob.getRandom().nextFloat() >= chance) {
				continue;
			}
			int windup = adapted ? ADAPTED_WINDUP : BASE_WINDUP;
			s.strikeAt = now + windup;
			s.counterSweep = adapted;
			face(mob, target);
			if (adapted) {
				AttackTells.tellYellow(level, mob, windup);
			} else {
				AttackTells.tell(level, mob, false, windup);
			}
			level.playSound(null, mob.getX(), mob.getY() + 0.3, mob.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP,
				SoundSource.HOSTILE, 0.7F, adapted ? 1.2F : 0.9F);
		}
	}

	private static @Nullable LivingEntity targetOf(Mob mob, State s) {
		LivingEntity foe = mob.getTarget();
		if (foe == null || !foe.isAlive() || foe.isSpectator()) {
			foe = s.foe;
		}
		if (foe == null || !foe.isAlive() || foe.isSpectator() || foe.level() != mob.level() || mob.isAlliedTo(foe)) {
			return null;
		}
		return foe;
	}

	private static void face(Mob mob, LivingEntity target) {
		Vec3 to = target.position().subtract(mob.position());
		if (to.horizontalDistanceSqr() > 1.0E-4) {
			float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
			mob.setYRot(yaw);
			mob.setYBodyRot(yaw);
			mob.setYHeadRot(yaw);
		}
	}

	private static void strike(ServerLevel level, Mob mob, LivingEntity target, State s, long now) {
		s.nextAt = now + (s.counterSweep ? ADAPTED_COOLDOWN : BASE_COOLDOWN);
		if (mob.distanceToSqr(target) > (REACH + 0.4) * (REACH + 0.4) || !mob.hasLineOfSight(target)) {
			return;
		}
		face(mob, target);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		boolean armed = Armed.kind(mob.getMainHandItem()) != null;
		double base = mob.getAttribute(Attributes.ATTACK_DAMAGE) != null ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 3.0;
		float damage = Math.max(2.5F, (float)base * (armed ? ARMED_SHARE : UNARMED_SHARE));
		boolean hit;
		if (s.counterSweep) {
			hit = Guard.unblockable(mob, () -> target.hurtServer(level, mob.damageSources().mobAttack(mob), damage));
		} else {
			hit = target.hurtServer(level, mob.damageSources().mobAttack(mob), damage);
		}
		if (!hit || !target.isAlive()) {
			return;
		}
		if (s.counterSweep) {
			Vec3 away = target.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
			if (away.lengthSqr() > 1.0E-4) {
				away = away.normalize();
				target.push(away.x * SWEEP_SHOVE, SWEEP_LIFT, away.z * SWEEP_SHOVE);
				target.needsSync = true;
			}
			if (!Tripped.knockDown(target, Bash.KNOCKDOWN / 2)) {
				DarktideStatus.stun(target, SWEEP_STUN);
			}
		}
		level.playSound(null, target.getX(), target.getY() + 0.5, target.getZ(),
			s.counterSweep ? SoundEvents.PLAYER_ATTACK_KNOCKBACK : SoundEvents.PLAYER_ATTACK_STRONG,
			SoundSource.HOSTILE, 0.9F, s.counterSweep ? 0.85F : 1.0F);
	}
}
