package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.BetterCombatBridge;
import com.jaymoskingdoms.CaptainWays;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.bosses.BossBars;
import com.jaymoskingdoms.bosses.BossPosture;
import com.jaymoskingdoms.bosses.BossTurns;
import com.jaymoskingdoms.bosses.Duellists;
import com.jaymoskingdoms.fight.pathing.TopSpeeds;
import com.jaymoskingdoms.forms.FriendlyBouts;
import com.jaymoskingdoms.player.training.WithinOpponents;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The closing lunge: a fighter whose foe stands off stops, draws back ({@link #WINDUP}), leaps along the line to where the
 * foe stands as it leaves the ground, and strikes once at the end of it. Its own small move, asking nothing of the old
 * fight system or of Powers' switches, so it is the same with them on or off.
 * <ul>
 * <li><b>Who</b>: every armed person, illager and skeleton now and then ({@link #consider}), and the fortress knight, from much
 * further ({@link #beginLong}). Not the dead that walk (Powers' zombies leap their own way), nor those with a leap of their own
 * ({@link BandStyles}), nor anyone in a practice bout.</li>
 * <li><b>Answering it</b>: step off the line once it has left the ground, or guard. A heavy weapon's shows the red star
 * as it draws back, and another where it will come down as it leaves the ground, that goes as the blow lands: a red blow, parried
 * only by a guard raised just then. A light one is heard, and seen drawn back. Hard enough a blow while it draws back spoils it
 * ({@link Duellists#flinches}), and any blow strikes it out of the air, but not a boss.</li>
 * <li><b>Never faster</b> than {@link TopSpeeds} lets a person move: theirs is a short leap, and the weapon's reach does the
 * rest.</li>
 * <li><b>Never</b> over a drop, into a wall, or by lava or water ({@link #wayClear}).</li>
 * </ul>
 * While it lasts the mob's own mind waits ({@code ClosingLungeMixin}). Kept in memory only.
 */
public final class ClosingLunge {
	/** How far off (blocks, between bodies) a foe must be for an ordinary fighter's. */
	static final double NEAR = 3.5;
	/** Its chance each tick in range, the wait before another (ticks, and up to as many more), and before a fight's first. */
	static final float CHANCE = 0.04F;
	static final int COOLDOWN = 160, COOLDOWN_SPREAD = 80, FIRST = 40;
	/** A fighter not at the same foe for this long (ticks) is in a new fight. */
	static final int NEW_FIGHT = 100;
	/** After one fighter's lunge at someone, how long till another's (ticks): a band doesn't leap one after the other. */
	static final int SHARED_WAIT = 60;
	/** Ticks it stands drawn back before the leap, and stands spent after it. */
	static final int WINDUP = 14, RECOVER = 10;
	/** How much higher or lower its foe may stand (blocks), and how far off the line of the leap the blow still finds them. */
	static final double RISE = 1.0, BLOW_RISE = 2.0, ASIDE = 0.35;
	/** It comes down this far short of its foe's body (blocks); what it goes on with after the blow (blocks a tick). */
	static final double SHORT = 0.9, SPENT = 0.1;
	/** What an ordinary leap leaves of its most, for a foe giving ground; how far past its landing the floor is looked at. */
	static final double SPARE = 0.3, PAST = 1.0;
	/** A foe this much further than the knight's farthest as he leaves the ground has got away (blocks). */
	static final double LONG_MOST = 12.0;
	/** Kitchen's mark (Powers' is {@link MobCombat#WAITING_TAG}) on a mob waiting its turn in a crowd. */
	private static final String CROWD_WAITING = "jaymoskitchen.waiting_turn";
	/** The drawn-back swings, and the share of each at which its blow falls. */
	private static final String SLAM = "jaymoskingdoms:fiery_blade_one_handed_slam", GREAT_SLAM = "jaymoskingdoms:fiery_greatblade_two_handed_slam_heavy";
	private static final float SLAM_FALLS = 0.58F, GREAT_SLAM_FALLS = 0.53F;

	/** A leap: its lift (blocks a tick), how high that takes it, the tick of it the blow falls at, and its most speed. */
	enum Leap {
		/** Ten ticks off the ground. */
		ORDINARY(0.36, 0.97, 8, 0.5),
		/** Low, for the halls he leaps in: eight ticks off the ground. */
		LONG(0.28, 0.62, 7, 1.5);

		final double lift, peak, most;
		final int blow;

		Leap(double lift, double peak, int blow, double most) {
			this.lift = lift;
			this.peak = peak;
			this.blow = blow;
			this.most = most;
		}
	}

	enum Phase {
		WINDUP, FLIGHT, SPENT
	}

	private static final class Lunge {
		final LivingEntity foe;
		final Leap leap;
		final boolean red, wasAggressive;
		/** What it had as it drew back, then as it left the ground. */
		float health;
		Phase phase = Phase.WINDUP;
		int ticks;
		long stepped;
		Vec3 way = Vec3.ZERO;
		double speed;

		Lunge(Mob mob, LivingEntity foe, Leap leap, boolean red, long now) {
			this.foe = foe;
			this.leap = leap;
			this.red = red;
			this.wasAggressive = mob.isAggressive();
			this.health = mob.getHealth();
			this.stepped = now;
		}
	}

	/** When a fighter may next lunge, and the foe it was last at. */
	private static final class Wait {
		WeakReference<LivingEntity> foe = new WeakReference<>(null);
		long seen, ready;
		/** A test's: the next comes without the wait or the chance. */
		boolean sure;
	}

	private static final Map<Mob, Lunge> LUNGES = new WeakHashMap<>();
	private static final Map<Mob, Wait> WAITS = new WeakHashMap<>();
	private static final Map<LivingEntity, Long> LUNGED_AT = new WeakHashMap<>();

	private ClosingLunge() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ClosingLunge::sweep);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LUNGES.clear();
			WAITS.clear();
			LUNGED_AT.clear();
		});
	}

	/** Whether {@code mob} is drawn back for a lunge, in one, or spent from it. */
	public static boolean busy(Mob mob) {
		return LUNGES.containsKey(mob);
	}

	/** Whether {@code mob} is off the ground in one. */
	public static boolean leaping(Mob mob) {
		Lunge lunge = LUNGES.get(mob);
		return lunge != null && lunge.phase == Phase.FLIGHT;
	}

	/** For a test: {@code mob}'s next lunge comes as soon as it can. */
	static void sure(Mob mob) {
		WAITS.computeIfAbsent(mob, m -> new Wait()).sure = true;
	}

	/**
	 * An ordinary fighter on {@code foe} this tick (the game's melee goal, and a villager whose own mind is in charge): now and
	 * then, from out of its weapon's reach, or at once at someone who has given it an opening, it lunges. True if it began to.
	 */
	public static boolean consider(Mob mob, @Nullable LivingEntity foe) {
		if (foe == null || !(mob.level() instanceof ServerLevel level) || !FightRules.on(mob, FightRules.LUNGING) || !lunger(mob) || busy(mob)) {
			return false;
		}
		long now = level.getGameTime();
		Wait wait = WAITS.computeIfAbsent(mob, m -> new Wait());
		if (wait.foe.get() != foe || now - wait.seen > NEW_FIGHT) {
			// nobody opens a fight with a leap the moment it starts
			wait.foe = new WeakReference<>(foe);
			wait.ready = Math.max(wait.ready, now + FIRST);
		}
		wait.seen = now;
		double off = between(mob, foe);
		if (off < NEAR || off > farthest(mob)) {
			return false;
		}
		if (!wait.sure && (now < wait.ready || now < LUNGED_AT.getOrDefault(foe, Long.MIN_VALUE)
			|| !(foe instanceof Player player && FightRules.on(mob, FightRules.PUNISHING) && Duellists.opening(mob, player)) && mob.getRandom().nextFloat() >= CHANCE)) {
			return false;
		}
		for (Lunge other : LUNGES.values()) {
			if (other.foe == foe && other.leap == Leap.ORDINARY) {
				return false;
			}
		}
		if (waiting(mob) || FriendlyBouts.between(mob, foe)
			|| FriendlyBouts.in(mob.getUUID()) || Duellists.leaderWithBand(level, mob)) {
			return false;
		}
		return begin(level, mob, foe, Leap.ORDINARY, Blows.heavy(mob.getMainHandItem()));
	}

	/** The fortress knight's: from as far as he asks, always red. True if it began. */
	public static boolean beginLong(ServerLevel level, Mob mob, LivingEntity foe) {
		return begin(level, mob, foe, Leap.LONG, true);
	}

	/** Whether {@code mob} waits its turn in a crowd (Powers' and Kitchen's marks). */
	public static boolean waiting(Mob mob) {
		return mob.entityTags().contains(MobCombat.WAITING_TAG) || mob.entityTags().contains(CROWD_WAITING);
	}

	/** Who lunges now and then: a {@link #fighter} with no leap of its own. */
	static boolean lunger(Mob mob) {
		return fighter(mob) && !BandStyles.heavyHitter(mob);
	}

	/** An armed person, illager or skeleton fighting hand to hand, and not in a move of its own. */
	public static boolean fighter(Mob mob) {
		return MobCombat.humanoid(mob) && !(mob instanceof Zombie) && !(mob instanceof AbstractPiglin) && !mob.isBaby() && !WithinOpponents.figure(mob)
			&& Blows.weapon(mob.getMainHandItem()) && !Comrades.ranged(mob) && !CaptainWays.moving(mob) && !NpcArts.busy(mob)
			&& (!BossBars.boss(mob) || Duellists.leader(mob));
	}

	/** The furthest an ordinary fighter lunges from (blocks between bodies): what its leap covers and its weapon reaches. */
	static double farthest(Mob mob) {
		return Blows.reach(mob) + speed(mob, Leap.ORDINARY) * Leap.ORDINARY.blow - SPARE;
	}

	/** The most its leap carries it (blocks a tick): a person's own top speed, and for the dead and the like a person's highest. */
	private static double speed(Mob mob, Leap leap) {
		return leap == Leap.LONG ? leap.most : Math.min(leap.most, FightStances.person(mob) ? TopSpeeds.top(mob) : TopSpeeds.HIGHEST);
	}

	/** From {@code mob}'s middle to the near side of {@code foe}'s body, along the ground (blocks). */
	private static double between(Mob mob, LivingEntity foe) {
		return foe.position().subtract(mob.position()).horizontalDistance() - foe.getBbWidth() * 0.5;
	}

	static boolean begin(ServerLevel level, Mob mob, LivingEntity foe, Leap leap, boolean red) {
		if (busy(mob) || mob.isNoAi() || !mob.onGround() || mob.isPassenger() || mob.isInWater() || mob.isInLava() || mob.isUsingItem()
			|| mob.getPose() != Pose.STANDING || PowersCompat.striking(mob) || Comrades.busy(mob) || !able(mob, foe) || !open(level, mob, foe, leap)) {
			return false;
		}
		Lunge lunge = new Lunge(mob, foe, leap, red, level.getGameTime());
		LUNGES.put(mob, lunge);
		// (a guard Powers had it raise comes down: its goal, which would lower it, waits)
		BetterCombatBridge.standDown(mob);
		mob.getNavigation().stop();
		mob.setAggressive(true);
		mob.setPose(Pose.CROUCHING);
		face(mob, foe);
		int blow = WINDUP + leap.blow;
		MobCombat.tell(level, mob, red, WINDUP);
		// (the knight's own sword is a great one, whatever its name)
		boolean great = Blows.twoHanded(mob.getMainHandItem()) || leap == Leap.LONG && !mob.getMainHandItem().is(Items.NETHERITE_SWORD);
		float falls = great ? GREAT_SLAM_FALLS : SLAM_FALLS;
		show(mob, new MobCombat.MobSwing(mob.getId(), great ? GREAT_SLAM : SLAM, blow + RECOVER, falls, false, blow, red));
		return true;
	}

	/** Whether {@code mob} can still go through with it: its foe is still its foe, and nothing has taken hold of it. */
	private static boolean able(Mob mob, LivingEntity foe) {
		return mob.isAlive() && foe.isAlive() && foe.level() == mob.level() && Comrades.target(mob) == foe && !PowersCompat.stunned(mob)
			&& !PowersCompat.poiseBroken(mob) && !BossPosture.kneeling(mob) && !BossTurns.busy(mob);
	}

	/** Whether {@code foe} may be struck at all, stands level with {@code mob} and in its sight, with the way to them clear. */
	private static boolean open(ServerLevel level, Mob mob, LivingEntity foe, Leap leap) {
		Vec3 way = Duellists.flat(foe.position().subtract(mob.position()));
		return way != null && Math.abs(foe.getY() - mob.getY()) <= RISE && BetterCombatBridge.ordinary(mob, foe) && mob.hasLineOfSight(foe)
			&& wayClear(level, mob, way, carry(mob, foe, leap) * leap.blow, leap.peak);
	}

	/** The leap's speed (blocks a tick) for its blow to fall {@link #SHORT} of {@code foe}, as far as it may go. */
	private static double carry(Mob mob, LivingEntity foe, Leap leap) {
		return Math.clamp((between(mob, foe) - mob.getBbWidth() * 0.5 - SHORT) / leap.blow, 0.05, speed(mob, leap));
	}

	/**
	 * Room for its body, at the height of the leap, for {@code travel} blocks along {@code way}; and under that and a little past
	 * it, floor no more than a block down, dry and not burning. A wall past where it lands is no matter.
	 */
	static boolean wayClear(ServerLevel level, Mob mob, Vec3 way, double travel, double peak) {
		AABB body = mob.getBoundingBox();
		for (double d = 0.0; d <= travel + PAST; d += 0.5) {
			if (d <= travel && !level.noCollision(mob, body.move(way.x * d, peak, way.z * d))) {
				return false;
			}
			double x = mob.getX() + way.x * d, z = mob.getZ() + way.z * d;
			AABB under = new AABB(x - 0.2, mob.getY() - 1.1, z - 0.2, x + 0.2, mob.getY() + 0.1, z + 0.2);
			// (only down to the floor itself: a pier's planks are dry, whatever is under them)
			if (level.noCollision(mob, under) || level.containsAnyLiquid(under.setMinY(mob.getY() - 0.9)) || BreakOff.harmful(level, BlockPos.containing(x, mob.getY() + 0.2, z))) {
				return false;
			}
		}
		return true;
	}

	/** ({@code ClosingLungeMixin}) {@code mob}'s tick of its lunge: true while it has one, and its own mind waits. */
	public static boolean step(Mob mob) {
		if (LUNGES.isEmpty() || !(mob.level() instanceof ServerLevel level)) {
			return false;
		}
		Lunge lunge = LUNGES.get(mob);
		if (lunge == null) {
			return false;
		}
		lunge.stepped = level.getGameTime();
		lunge.ticks++;
		mob.getNavigation().stop();
		switch (lunge.phase) {
			case WINDUP -> {
				if (!able(mob, lunge.foe) || FightRules.on(mob, FightRules.FLINCHING) && Duellists.flinches(mob, lunge.health - mob.getHealth())) {
					end(level, mob, lunge, true);
					return false;
				}
				face(mob, lunge.foe);
				if (lunge.ticks >= WINDUP && !leave(level, mob, lunge)) {
					end(level, mob, lunge, true);
					return false;
				}
			}
			case FLIGHT -> {
				if (!able(mob, lunge.foe)) {
					spend(lunge);
				} else if (lunge.leap == Leap.ORDINARY && mob.getHealth() < lunge.health) {
					// (struck out of the air: it goes where the blow sends it, and its own never falls)
					show(mob, new MobCombat.MobSwing(mob.getId(), MobCombat.STOP_ANIMATION, 1, 0.0F));
					spend(lunge);
				} else if (lunge.ticks >= lunge.leap.blow) {
					strike(level, mob, lunge);
				} else {
					// (come up against its foe sooner, it stops there: the blow still falls when it was shown to)
					double on = mob.getBoundingBox().inflate(0.1).intersects(lunge.foe.getBoundingBox()) ? 0.0 : lunge.speed;
					mob.setDeltaMovement(lunge.way.x * on, mob.getDeltaMovement().y, lunge.way.z * on);
				}
			}
			case SPENT -> {
				if (lunge.ticks >= RECOVER && (mob.onGround() || lunge.ticks >= RECOVER * 4)) {
					end(level, mob, lunge, false);
					return false;
				}
			}
		}
		return true;
	}

	/** Off the ground, at where its foe stands now. False if they have got too far, or the way is shut. */
	private static boolean leave(ServerLevel level, Mob mob, Lunge lunge) {
		double most = lunge.leap == Leap.LONG ? LONG_MOST : farthest(mob) + SPARE;
		Vec3 way = Duellists.flat(lunge.foe.position().subtract(mob.position()));
		if (way == null || !mob.onGround() || between(mob, lunge.foe) > most || !open(level, mob, lunge.foe, lunge.leap)) {
			return false;
		}
		lunge.way = way;
		lunge.speed = carry(mob, lunge.foe, lunge.leap);
		lunge.phase = Phase.FLIGHT;
		lunge.ticks = 0;
		lunge.health = mob.getHealth();
		mob.setPose(Pose.STANDING);
		mob.setDeltaMovement(way.x * lunge.speed, lunge.leap.lift, way.z * lunge.speed);
		mob.syncVelocity = true;
		if (lunge.red) {
			// (the star doesn't move: this one stands where the blow will fall, and goes as it does)
			Vec3 at = mob.getEyePosition().add(way.scale(lunge.speed * lunge.leap.blow + mob.getBbWidth() * 0.5)).add(0.0, -0.2, 0.0);
			PowersCompat.tellGlint(level, at, true, lunge.leap.blow, mob);
		}
		mob.playAmbientSound();
		return true;
	}

	/** The one blow, on its foe if they are still in front of it and in reach. */
	private static void strike(ServerLevel level, Mob mob, Lunge lunge) {
		mob.setDeltaMovement(lunge.way.x * SPENT, mob.getDeltaMovement().y, lunge.way.z * SPENT);
		mob.syncVelocity = true;
		spend(lunge);
		mob.swingForAttack(InteractionHand.MAIN_HAND);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.HOSTILE, 0.9F, lunge.red ? 0.7F : 1.0F);
		Blows.blown(mob);
		if (!finds(mob, lunge) || !BetterCombatBridge.ordinary(mob, lunge.foe) || !mob.hasLineOfSight(lunge.foe)) {
			return;
		}
		boolean marked = lunge.red && mob.addTag(MobCombat.UNPARRYABLE_TAG);
		try {
			mob.doHurtTarget(level, lunge.foe);
		} finally {
			if (marked) {
				mob.removeTag(MobCombat.UNPARRYABLE_TAG);
			}
		}
	}

	private static boolean finds(Mob mob, Lunge lunge) {
		LivingEntity foe = lunge.foe;
		Vec3 to = foe.position().subtract(mob.position());
		double along = to.x * lunge.way.x + to.z * lunge.way.z, aside = Math.abs(to.x * lunge.way.z - to.z * lunge.way.x);
		double half = foe.getBbWidth() * 0.5;
		return along >= -half && along - half <= Blows.reach(mob) && aside <= half + mob.getBbWidth() * 0.5 + ASIDE && Math.abs(to.y) <= BLOW_RISE;
	}

	private static void spend(Lunge lunge) {
		lunge.phase = Phase.SPENT;
		lunge.ticks = 0;
	}

	private static void face(Mob mob, LivingEntity foe) {
		Vec3 to = foe.position().subtract(mob.position());
		float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setYHeadRot(yaw);
	}

	/** It is over, or ({@code off}) called off before the blow: its swing is drawn back. */
	private static void end(ServerLevel level, Mob mob, Lunge lunge, boolean off) {
		LUNGES.remove(mob);
		long now = level.getGameTime();
		Wait wait = WAITS.computeIfAbsent(mob, m -> new Wait());
		wait.sure = false;
		wait.ready = now + COOLDOWN + mob.getRandom().nextInt(COOLDOWN_SPREAD);
		if (lunge.leap == Leap.ORDINARY) {
			LUNGED_AT.put(lunge.foe, now + SHARED_WAIT);
		}
		if (mob.getPose() == Pose.CROUCHING) {
			mob.setPose(Pose.STANDING);
		}
		// (a melee goal minds its own; a villager has none to put the weapon down after)
		if (McaCompat.isMca(mob) || Comrades.target(mob) == null) {
			mob.setAggressive(lunge.wasAggressive && Comrades.target(mob) != null);
		}
		if (off) {
			show(mob, new MobCombat.MobSwing(mob.getId(), MobCombat.STOP_ANIMATION, 1, 0.0F));
		}
	}

	/** Ends any whose mob is gone, or whose mind hasn't run for a moment (stunned, downed, on a scene's stage, far from anyone). */
	private static void sweep(MinecraftServer server) {
		if (LUNGES.isEmpty()) {
			return;
		}
		for (Map.Entry<Mob, Lunge> entry : new ArrayList<>(LUNGES.entrySet())) {
			Mob mob = entry.getKey();
			if (mob == null) {
				continue;
			}
			if (mob.isRemoved() || !mob.isAlive()) {
				LUNGES.remove(mob);
			} else if (mob.level() instanceof ServerLevel level && level.getGameTime() - entry.getValue().stepped > 2) {
				end(level, mob, entry.getValue(), true);
			}
		}
	}

	private static void show(Mob mob, MobCombat.MobSwing swing) {
		for (ServerPlayer player : PlayerLookup.tracking(mob)) {
			if (ServerPlayNetworking.canSend(player, MobCombat.MobSwing.TYPE)) {
				ServerPlayNetworking.send(player, swing);
			}
		}
	}
}
