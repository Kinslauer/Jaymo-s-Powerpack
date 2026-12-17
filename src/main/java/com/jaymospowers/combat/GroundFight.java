package com.jaymospowers.combat;

import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.wounds.BodyPlan;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.DownedCrawl;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Ground fighting for humanoid enemies: while knocked down (ragdolled, getting up, or tripped), a humanoid can still
 * strike at anyone crowding over it. How depends on what it is:
 * <ul>
 * <li>A trained fighter ({@link GuardStances#veteran}: armed, and armoured or hardy) slashes from the ground, and catches
 * onto players who keep kicking or camping it there by countering faster with a telegraphed leg-sweep.</li>
 * <li>A zombie ({@link Dismember#zombie}) learns nothing and sweeps nothing: it drags itself at whoever is near
 * (while tripped; a limp body lies where it fell), claws at them in reach and bites them up close, as the armless do
 * ({@link Dismember#biter}).</li>
 * <li>Anyone else only slashes from the ground, at its ordinary pace.</li>
 * </ul>
 * Andy (2026-12-17): "enemies attacking from the ground need some kind of animation for it, right now it's invisible".
 * His picks: every ground attack is drawn ({@link #STRIKE}, {@code client/wounds/GroundStrikePose}): a slash up on an
 * elbow swept low at the shins or sat up in an overhand chop at the legs (one at random), the sweep rolled onto a hip
 * with one leg arced at the ankles or both legs scissored (at random), a zombie's claw raked back or both arms grabbing
 * at the legs before a bite, and the bite lunging up at the legs. Nothing strikes while limp in the ragdoll, nor while
 * getting up (Kitchen's get-up draws that rise, so a strike there couldn't be seen): only tripped, or a downed zombie.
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
	/** A zombie on the ground: bite reach and damage share, how often it lunges when in reach, its crawl (blocks a tick). */
	static final double BITE_REACH = 1.6;
	static final float BITE_SHARE = 0.9F, ZOMBIE_CHANCE = 0.5F;
	static final double CRAWL_SPEED = 0.035;
	/** How often (ticks) grounded zombies near players are looked for, and how near (blocks) they notice someone. */
	static final int ZOMBIE_SCAN_EVERY = 10;
	static final double ZOMBIE_NOTICE = 8.0;

	/** The attacks drawn ({@link #STRIKE}): the two slashes, the two sweeps, a zombie's claw, grab and bite. */
	public static final int SLASH_LOW = 1, SLASH_CHOP = 2, SWEEP_HIP = 3, SWEEP_SCISSOR = 4, CLAW = 5, GRAB = 6, BITE = 7;
	/** A grab's bite follows it this soon (ticks). */
	static final int GRAB_BITE_WINDUP = 6;

	/**
	 * The attack a grounded mob is making, synced to everyone (who draw it): the game time its wind-up began shifted up 8
	 * bits, the wind-up's ticks shifted up 3, and which ({@link #SLASH_LOW}...). Not saved.
	 */
	public static final net.fabricmc.fabric.api.attachment.v1.AttachmentType<Long> STRIKE = net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry.create(
		com.jaymospowers.JaymosPowers.id("ground_strike"),
		builder -> builder.syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_LONG.cast(), net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.all()));

	/** {@code mob} begins {@code act} now, landing in {@code windup} ticks: shown to everyone. */
	static void show(Mob mob, int act, int windup) {
		mob.setAttached(STRIKE, (mob.level().getGameTime() << 8) | ((long) (windup & 31) << 3) | (act & 7));
	}

	/** What kind of fighter a humanoid is on the ground. */
	enum Kind {
		TRAINED, ZOMBIE, PLAIN
	}

	private static final class State {
		LivingEntity foe;
		/** Game time when the current telegraphed ground strike lands (-1 if not winding up). */
		long strikeAt = -1L;
		boolean counterSweep;
		/** A zombie's coming strike is a bite (else a claw). */
		boolean bite;
		/** The attack drawn for the coming strike ({@link #SLASH_LOW}...). */
		int act;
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

	/**
	 * Whether {@code entity} is on the ground: ragdolled, getting up, or tripped. Downed counts only for a zombie that is
	 * awake and not being finished (it crawls at you, {@link DownedCrawl}, and still claws and bites); anyone else downed
	 * is past fighting.
	 */
	static boolean grounded(LivingEntity entity) {
		if (Downed.isDowned(entity)) {
			return DownedCrawl.brainless(entity) && !Downed.passedOut(entity) && !entity.entityTags().contains(Downed.FINISHING_TAG);
		}
		return KitchenCompat.isLimp(entity) || KitchenCompat.isRising(entity) || Tripped.tripped(entity);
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

	static Kind kind(Mob mob) {
		if (DownedCrawl.brainless(mob)) {
			return Kind.ZOMBIE;
		}
		return GuardStances.veteran(mob) ? Kind.TRAINED : Kind.PLAIN;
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
			// a trained fighter catching onto repeated kicks: ready to counter sooner on the next opening
			if (kind(mob) == Kind.TRAINED && s.strikeAt < 0L) {
				s.nextAt = Math.min(s.nextAt, now + 6);
			}
		} else {
			s.groundHits++;
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % ZOMBIE_SCAN_EVERY == 0) {
			noticeZombies(server);
		}
		if (STATES.isEmpty()) {
			return;
		}
		// (walked over a copy: a strike or lunge hurts someone, and a hurt noted here adds to the map mid-walk)
		for (var entry : new java.util.ArrayList<>(STATES.entrySet())) {
			Mob mob = entry.getKey();
			State s = entry.getValue();
			if (mob == null || STATES.get(mob) != s) {
				// (gone from the map since the copy was taken)
				continue;
			}
			if (mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
				STATES.remove(mob);
				continue;
			}
			long now = level.getGameTime();
			if (now - s.lastRemembered > MEMORY_TICKS && s.strikeAt < 0L) {
				STATES.remove(mob);
				continue;
			}
			if (!grounded(mob) || !eligible(mob) || KitchenCompat.isLimp(mob) || KitchenCompat.isRising(mob)) {
				// (Andy's pick: never limp in the ragdoll, nor getting up, where the strike couldn't be drawn)
				s.strikeAt = -1L;
				continue;
			}
			LivingEntity target = targetOf(mob, s);
			if (target == null) {
				s.strikeAt = -1L;
				continue;
			}
			Kind kind = kind(mob);
			if (kind == Kind.ZOMBIE) {
				crawl(mob, target, s);
				s.lastRemembered = now;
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
			if (kind == Kind.ZOMBIE) {
				lunge(level, mob, target, s, now);
				continue;
			}
			// only a trained fighter catches onto kicks and camping and answers with the leg-sweep
			boolean adapted = kind == Kind.TRAINED && (s.kicks >= 1 || s.groundHits >= 2);
			float chance = adapted ? Math.min(0.85F, 0.45F + 0.15F * (s.kicks + s.groundHits / 2)) : 0.25F;
			if (mob.getRandom().nextFloat() >= chance) {
				continue;
			}
			int windup = adapted ? ADAPTED_WINDUP : BASE_WINDUP;
			s.strikeAt = now + windup;
			s.counterSweep = adapted;
			s.bite = false;
			boolean either = mob.getRandom().nextBoolean();
			s.act = adapted ? (either ? SWEEP_HIP : SWEEP_SCISSOR) : (either ? SLASH_LOW : SLASH_CHOP);
			show(mob, s.act, windup);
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
		if (kind(mob) == Kind.ZOMBIE) {
			zombieStrike(level, mob, target, s);
			return;
		}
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

	// ---- zombies --------------------------------------------------------------------------------------------------------

	/** Grounded zombies near a player join in even if nobody has hit them on the ground yet. */
	private static void noticeZombies(MinecraftServer server) {
		for (ServerLevel level : server.getAllLevels()) {
			for (Player player : level.players()) {
				if (player.isSpectator() || !player.isAlive()) {
					continue;
				}
				for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(ZOMBIE_NOTICE),
					m -> kind(m) == Kind.ZOMBIE && grounded(m) && eligible(m) && !m.isAlliedTo(player))) {
					State s = STATES.computeIfAbsent(mob, k -> new State());
					if (s.foe == null || !s.foe.isAlive() || mob.distanceToSqr(s.foe) > mob.distanceToSqr(player)) {
						s.foe = player;
					}
					s.lastRemembered = level.getGameTime();
				}
			}
		}
	}

	/**
	 * A tripped zombie drags itself toward {@code target}; a limp one lies where its body is, one getting up stands, and a
	 * downed one crawls by {@link DownedCrawl}.
	 */
	private static void crawl(Mob mob, LivingEntity target, State s) {
		if (!Tripped.tripped(mob) || KitchenCompat.isLimp(mob) || KitchenCompat.isRising(mob) || s.strikeAt >= 0L
			|| mob.distanceToSqr(target) <= BITE_REACH * BITE_REACH || !mob.onGround()) {
			return;
		}
		Vec3 to = target.position().subtract(mob.position()).multiply(1.0, 0.0, 1.0);
		if (to.lengthSqr() < 1.0E-4) {
			return;
		}
		to = to.normalize().scale(CRAWL_SPEED);
		face(mob, target);
		mob.setDeltaMovement(to.x, mob.getDeltaMovement().y, to.z);
		mob.needsSync = true;
	}

	/** In reach, a zombie lunges often: a bite if it's close and has a head to bite with, else a claw if it has an arm. */
	private static void lunge(ServerLevel level, Mob mob, LivingEntity target, State s, long now) {
		if (mob.getRandom().nextFloat() >= ZOMBIE_CHANCE) {
			return;
		}
		boolean close = mob.distanceToSqr(target) <= BITE_REACH * BITE_REACH;
		boolean bite = Dismember.biter(mob) && (close || Dismember.armless(mob));
		if (!bite && Dismember.armless(mob)) {
			return;
		}
		s.bite = bite;
		s.counterSweep = false;
		s.strikeAt = now + BASE_WINDUP;
		s.act = bite ? BITE : mob.getRandom().nextBoolean() ? CLAW : GRAB;
		show(mob, s.act, BASE_WINDUP);
		face(mob, target);
		AttackTells.tell(level, mob, false, BASE_WINDUP);
		level.playSound(null, mob.getX(), mob.getY() + 0.3, mob.getZ(), SoundEvents.ZOMBIE_AMBIENT, SoundSource.HOSTILE, 0.8F,
			0.8F + mob.getRandom().nextFloat() * 0.2F);
	}

	/** The zombie's claw or bite lands (if its foe is still in reach of it). */
	private static void zombieStrike(ServerLevel level, Mob mob, LivingEntity target, State s) {
		double reach = s.bite ? BITE_REACH + 0.4 : REACH + 0.4;
		if (mob.distanceToSqr(target) > reach * reach) {
			return;
		}
		double base = mob.getAttribute(Attributes.ATTACK_DAMAGE) != null ? mob.getAttributeValue(Attributes.ATTACK_DAMAGE) : 3.0;
		float damage = Math.max(2.0F, (float)base * (s.bite ? BITE_SHARE : UNARMED_SHARE));
		if (!s.bite) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		if (!target.hurtServer(level, mob.damageSources().mobAttack(mob), damage)) {
			return;
		}
		boolean bit = s.bite;
		if (s.act == GRAB && Dismember.biter(mob) && mob.distanceToSqr(target) <= (BITE_REACH + 0.6) * (BITE_REACH + 0.6)) {
			// (Andy's pick) both arms grabbing at the legs, then the bite
			long now = level.getGameTime();
			s.bite = true;
			s.act = BITE;
			s.strikeAt = now + GRAB_BITE_WINDUP;
			show(mob, BITE, GRAB_BITE_WINDUP);
		}
		if (bit) {
			level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.HOSTILE,
				0.8F, 0.7F + level.getRandom().nextFloat() * 0.2F);
		} else {
			level.playSound(null, target.getX(), target.getY(0.5), target.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.HOSTILE,
				0.8F, 0.8F);
		}
	}
}
