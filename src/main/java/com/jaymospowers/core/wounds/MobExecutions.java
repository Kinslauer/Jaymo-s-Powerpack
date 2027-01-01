package com.jaymospowers.core.wounds;

import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Carry;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.UltimateFilm;
import com.jaymospowers.core.finisher.Finishers;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Ghast;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.Phantom;
import net.minecraft.world.entity.monster.Ravager;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.breeze.Breeze;
import net.minecraft.world.entity.monster.cubemob.Slime;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.spider.Spider;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.EvokerFangs;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.19.20) Andy (2026-11-01): "enemy mobs and illagers should be able to execute you, with a letterboxed scene". A downed
 * player lying where hostiles can see them gets finished off: after {@link #GRACE_TICKS} (time for a friend to come), the
 * nearest hostile ({@link Enemy}: zombies, skeletons, spiders, illagers, piglins, the warden...; not creepers, fliers,
 * slimes or bosses, {@link #able}), or anyone else fighting them (a bandit, a barbarian, a guard, a golem) that sees them leaves its fight, walks over and kills them with a move of its own
 * ({@link Move}: an axe takes the head, a blade runs them through, a bow or crossbow fires point blank, an evoker's fangs
 * close on them, a zombie or spider feeds, a witch breaks a potion on them, a ravager or the warden crushes them).
 * <p>
 * The victim sees it as a film ({@link UltimateFilm}): the bars come in and the camera goes low and tilted on the
 * executioner as it stands over them and raises its weapon; after the blow it cuts round the killer over the body before
 * the death screen. Players near see the bars. Nothing is taken from anyone's controls.
 * <p>
 * <b>Stopping it:</b> hit the executioner. Any blow on it (yours, a friend's, a golem's) before the last breaks it off; it
 * turns on whoever hit it and won't try again for {@link #SHAKEN_TICKS}. It also stops if the victim is brought round,
 * rises or is carried off, or the executioner is downed or dies. Crawling off works only while it walks over: Andy
 * (2026-11-26), "the finisher cutscenes should really finish too", after crawling out from under the blow many times.
 * Once it stands over them the scene is theirs to the end ({@link #HELD_ID}: it has them pinned, they can't crawl). While it walks over and stands
 * there, its own AI is set aside ({@code DownedMobMixin} calls {@link #step}), so it does nothing else.
 * <p>
 * (0.20.51) Andy (2026-11-05), on a guard standing over a downed zombie swinging and never finishing it: downed mobs are
 * executed too, by whoever {@link #FINISHES} says (Kingdoms: its guards, of downed monsters), after {@link #MOB_GRACE_TICKS}.
 * The same walk over, wind-up and blow, without the film or the shakes (those are a player's).
 * <p>
 * Andy (2026-12-02): "Executions should lock in the same way grabs do, if they manage to move you hit the ground and they
 * are spared". Once it stands over them, both are held in ({@link com.jaymospowers.core.finisher.ExecutionLock}): a
 * player victim mashes Sneak to heave it off, and if it's moved off its spot before the blow (knocked, shoved) or heaved
 * off, it hits the ground (floored and stunned) and they're spared. A blow on it during the scene floors it too.
 */
public final class MobExecutions {
	/** How long a player lies downed before hostiles come to finish them (ticks). */
	public static final int GRACE_TICKS = 200;
	/** How far an executioner may be when it decides to come over (blocks); it must see them. */
	public static final double SEEK_RANGE = 16.0;
	/** How close it stands to do it (blocks, centre to centre, flat), and how far the victim may crawl before it steps after them. */
	public static final double REACH = 1.6, SLIP = 2.8;
	/** Its pace walking over (a share of its speed), and how long it may take to get there before it gives up (ticks). */
	public static final double APPROACH_SPEED = 1.1;
	public static final int APPROACH_MAX = 200;
	/** The scene once it's there: the weapon raised at {@link #WINDUP}, the killing blow at {@link #STRIKE} (ticks). */
	public static final int WINDUP = 18, STRIKE = 40, SCENE_TICKS = 56;
	/** The film after the blow, round the killer over the body, before the death screen (ticks). */
	public static final int AFTER_TICKS = 50;
	/** Pinned under the executioner from the scene's start to its blow: no crawling out from under it. */
	static final net.minecraft.resources.Identifier HELD_ID = com.jaymospowers.JaymosPowers.id("executed_held");
	/** Players this near the executioner see the bars too (blocks). */
	public static final double WITNESSES = 24.0;
	/** An executioner hit or thwarted won't try again this long (ticks). */
	public static final int SHAKEN_TICKS = 300;
	/** How often downed players are looked over for someone coming (ticks). */
	static final int SCAN_EVERY = 10;
	/** Screen shake for the victim at the wind-up and the blow. */
	static final float WINDUP_SHAKE = 0.6F, KILL_SHAKE = 2.2F;
	/** (0.19.20) Struck by the victim this recently (ticks), a mob counts as fighting them. */
	public static final int GRUDGE_TICKS = 400;
	/** Smaller than this (width and height) is too small to do it (silverfish, endermites). */
	static final float MIN_SIZE = 0.5F;
	/** (0.20.51) How long a downed mob lies before someone {@link #FINISHES} says comes to finish it (ticks), and how often they're looked for. */
	public static final int MOB_GRACE_TICKS = 30;
	static final int MOB_SCAN_EVERY = 20;

	/**
	 * (0.20.51) Who executes a downed mob ({@code victim}, never a player): Kingdoms' guards, a downed monster. Asked only
	 * of mobs fit to ({@link #fit}). Plain JDK and vanilla types, so another mod can add to it by reflection.
	 */
	public static final List<java.util.function.BiPredicate<Mob, LivingEntity>> FINISHES = new ArrayList<>();

	/**
	 * More mobs that may execute a downed player (Kingdoms' raiders, a mod's monsters), asked of mobs that aren't
	 * {@link Enemy} already. They still have to be {@link #able}.
	 */
	public static final List<Predicate<Mob>> EXECUTIONERS = new ArrayList<>();
	/**
	 * (0.19.20) Mobs that won't execute this victim even fighting them. Andy: guards "prioritize arresting you because
	 * unless they are of a certain temperament they try to be righteous and just": Kingdoms adds its guards here, all but
	 * the hotheaded and spiteful. Plain JDK and vanilla types, so another mod can add to it by reflection.
	 */
	public static final List<java.util.function.BiPredicate<Mob, LivingEntity>> SPARE = new ArrayList<>();
	/**
	 * Mobs that, this time, tear the head off the person they execute, spine and all ({@link Move#TEAR_HEAD}), in place of
	 * their usual move (Kingdoms: Mutant Monsters' mutant zombie, now and then; an orc, now and then). Asked once as each
	 * execution is set on, only of a mob with arms and a victim built like a person with its head on, so a chance rolled in
	 * the test is rolled once. Plain JDK and vanilla types, so another mod can add to it by reflection.
	 */
	public static final List<java.util.function.BiPredicate<Mob, LivingEntity>> TEARS = new ArrayList<>();

	/** How it kills, picked by what it holds and what it is ({@link #moveOf}). */
	public enum Move {
		/** An axe (a vindicator's): one chop, the head taken. */
		CHOP,
		/** A blade or spear: driven down through them. */
		STAB,
		/** A bow or crossbow: one shot point blank. */
		SHOT,
		/** A club, a rock, anything else held: brought down hard. */
		BLUDGEON,
		/** An evoker: fangs close on them from the ground. */
		FANGS,
		/** A witch: a potion broken on them. */
		POTION,
		/** A zombie or spider, empty-handed: it falls on them and feeds. */
		FEED,
		/** Something big (a ravager, the warden): it crushes them. */
		CRUSH,
		/** Empty hands: a stamp on the neck. */
		STAMP,
		/**
		 * A sword (Andy, 2026-12-17: "they stomp the head too", as a player's sword now does): two stamps on the head and a
		 * last one through it, the skull caved in.
		 */
		HEAD_STOMP,
		/**
		 * Andy, on Limb by Limb's spine: "mutant zombies should get an animation tearing a humanoid head off spine attached"
		 * ({@link #TEARS}): it takes them up in its fists and lifts them off the ground, wrenches at the head twice as they
		 * fight it, and tears it off with the whole spine coming out after it ({@link Dismember#tearHeadWithSpine}).
		 */
		TEAR_HEAD
	}

	/** The tear's lift: how long it takes to get them up (ticks from the wind-up), and the strains before the tear (ticks before the blow). */
	public static final int HOIST_TICKS = 8, FIRST_STRAIN = 12, SECOND_STRAIN = 5;
	/** Held up: at this share of the executioner's height, this far out in front of its face (blocks, past both bodies' half widths). */
	public static final double HOIST_HEIGHT = 0.55, HOIST_AHEAD = 0.15;
	/**
	 * The tear's beats as the one held up feels them (ticks from the lift, {@link Dismember#HOISTED}), for the clients that
	 * draw their struggle: the two strains and the tear.
	 */
	public static final int[] HOIST_BEATS = {STRIKE - WINDUP - FIRST_STRAIN, STRIKE - WINDUP - SECOND_STRAIN, STRIKE - WINDUP};

	/**
	 * One execution under way. {@code at}: when the scene began (0 while it's still walking over). {@code body}: (0.20.51)
	 * a downed mob's own body (a player is looked up by {@code victim} each tick instead).
	 */
	private static final class Execution {
		final UUID victim;
		final @Nullable LivingEntity body;
		final Mob mob;
		final Move move;
		final long claimed;
		long at;
		/** Taken on its feet by the blow that would have killed it ({@link #tearFrom}): held up, not lying there. */
		boolean seized;
		/** One of a web slinger's or a symbiote's own moves ({@link MobScenes}), and its tick last played; null: its usual one. */
		MobScenes.@Nullable Choice scene;
		int played = -1;

		Execution(UUID victim, @Nullable LivingEntity body, Mob mob, Move move, long claimed) {
			this.victim = victim;
			this.body = body;
			this.mob = mob;
			this.move = move;
			this.claimed = claimed;
		}
	}

	/** Victim → their execution. */
	private static final Map<UUID, Execution> BY_VICTIM = new HashMap<>();
	/** Executioner → its execution. */
	private static final Map<Mob, Execution> BY_MOB = new java.util.WeakHashMap<>();
	/** Mob → the game time it may try again (hit or thwarted). */
	private static final Map<Mob, Long> SHAKEN = new java.util.WeakHashMap<>();

	private MobExecutions() {
	}

	static void register() {
		if (!com.jaymospowers.fight.FightModules.MOB_EXECUTIONS) {
			return;
		}
		com.jaymospowers.fight.Opening.BROKE.add((victim, by) -> {
			if (by instanceof Mob && victim.level() instanceof ServerLevel level) {
				takeBroken(level, victim);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(MobExecutions::tick);
		// a blow on the executioner breaks it off, and it turns on whoever struck
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (entity instanceof Mob mob && BY_MOB.containsKey(mob) && taken > 0.0F && Downed.attack(source)) {
				Execution e = BY_MOB.get(mob);
				if (unstruck(e)) {
					boolean scene = e.at != 0L;
					LivingEntity victim = e.body != null ? e.body
						: mob.level().getServer() == null ? null : mob.level().getServer().getPlayerList().getPlayer(e.victim);
					stop(e, true);
					if (scene && victim != null && mob.level() instanceof ServerLevel level) {
						// (Andy, 2026-12-02) knocked off them mid-scene: it hits the ground, and they're spared
						com.jaymospowers.core.finisher.ExecutionLock.throwOff(level, mob, victim);
					}
					if (source.getEntity() instanceof LivingEntity by && by != mob && by.isAlive()) {
						mob.setTarget(by);
					}
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			BY_VICTIM.clear();
			BY_MOB.clear();
			SHAKEN.clear();
		});
	}

	/**
	 * A taunt heard by {@code mob} ({@code combat.Taunt}; Andy, 2026-12-02: "a good way for anyone to stop a distant
	 * execution. If the executor can hear you they usually swap targets"): if it's walking over to execute someone, or
	 * standing over them before its blow, it breaks off as from a blow (knocked off them mid-scene: it hits the ground and
	 * they're spared) and turns on {@code by}. True if it did.
	 */
	public static boolean taunted(Mob mob, LivingEntity by) {
		Execution e = BY_MOB.get(mob);
		if (e == null || !unstruck(e)) {
			return false;
		}
		boolean scene = e.at != 0L;
		LivingEntity victim = e.body != null ? e.body
			: mob.level().getServer() == null ? null : mob.level().getServer().getPlayerList().getPlayer(e.victim);
		stop(e, true);
		if (scene && victim != null && mob.level() instanceof ServerLevel level) {
			com.jaymospowers.core.finisher.ExecutionLock.throwOff(level, mob, victim);
		}
		mob.setTarget(by);
		return true;
	}

	/**
	 * Downed {@code player}'s kick caught {@code mob} ({@code DownKick}): one coming to execute them gives it up, and one
	 * already standing over them is thrown off, and they're spared. True if it was executing them.
	 */
	static boolean kicked(ServerLevel level, Mob mob, ServerPlayer player) {
		Execution e = BY_MOB.get(mob);
		if (e == null || !e.victim.equals(player.getUUID()) || !unstruck(e)) {
			return false;
		}
		boolean scene = e.at != 0L;
		stop(e, true);
		if (scene) {
			com.jaymospowers.core.finisher.ExecutionLock.throwOff(level, mob, player);
		}
		return true;
	}

	/** Whether {@code mob} is walking over to, or standing over, someone to execute them (its AI is set aside). */
	public static boolean busy(Mob mob) {
		return BY_MOB.containsKey(mob);
	}

	/** Whether {@code player} is about to be executed (someone's coming, or it's begun). */
	public static boolean doomed(ServerPlayer player) {
		return BY_VICTIM.containsKey(player.getUUID());
	}

	/**
	 * {@code mob} sets out to execute downed {@code player} now, by its own choice (Kingdoms: a spiteful or hotheaded
	 * awakened stranger who has beaten them): no grace and no {@link #SPARE}, but it must be {@link #fit}. Plain JDK and
	 * vanilla types, so Kingdoms can call it by reflection. True if it set out.
	 */
	public static boolean order(Mob mob, ServerPlayer player) {
		if (!com.jaymospowers.fight.FightModules.MOB_EXECUTIONS || !Downed.isDowned(player) || !player.isAlive() || player.isCreative() || player.isSpectator() || BY_VICTIM.containsKey(player.getUUID())
			|| BY_MOB.containsKey(mob) || !fit(mob) || mob.level() != player.level() || Finishers.busy(mob)) {
			return false;
		}
		claim(new Execution(player.getUUID(), null, mob, moveFor(mob, player), mob.level().getGameTime()));
		return true;
	}

	/**
	 * {@code mob}'s blow has just killed {@code victim}, never a player, on its feet (Kingdoms: a mutant zombie's, now and
	 * then, from its death; the caller keeps it alive): instead it takes them up in its fists there and then, and tears the
	 * head off ({@link Move#TEAR_HEAD}). Plain JDK and vanilla types, so Kingdoms can call it by reflection. True if it took
	 * them; false and nothing done if it can't (not fit, already at it, the victim not built like a person or headless).
	 */
	public static boolean tearFrom(Mob mob, LivingEntity victim) {
		if (!com.jaymospowers.fight.FightModules.MOB_EXECUTIONS || victim instanceof net.minecraft.world.entity.player.Player || !(mob.level() instanceof ServerLevel level) || victim.level() != level
			|| BY_VICTIM.containsKey(victim.getUUID()) || BY_MOB.containsKey(mob) || !fit(mob) || Finishers.busy(mob) || !tearable(mob, victim)
			|| Downed.isDowned(victim) || Carry.isCarried(victim) || victim.isPassenger() || Mortality.boss(victim)) {
			return false;
		}
		Execution e = new Execution(victim.getUUID(), victim, mob, Move.TEAR_HEAD, level.getGameTime());
		e.seized = true;
		claim(e);
		// (it has them already: the scene begins where they stand)
		begin(level, e, victim);
		return true;
	}

	/** The move {@code mob} kills {@code victim} with this time: a tear ({@link #TEARS}), or its usual ({@link #moveOf}). */
	static Move moveFor(Mob mob, LivingEntity victim) {
		if (!TEARS.isEmpty() && tearable(mob, victim)) {
			for (java.util.function.BiPredicate<Mob, LivingEntity> p : TEARS) {
				if (p.test(mob, victim)) {
					return Move.TEAR_HEAD;
				}
			}
		}
		return moveOf(mob);
	}

	/** Whether {@code mob} could tear {@code victim}'s head off: it has its arms, they're built like a person with the head still on. */
	static boolean tearable(Mob mob, LivingEntity victim) {
		return !Dismember.armless(mob) && BodyPlan.of(victim) == BodyPlan.HUMANOID && Dismember.canLoseParts(victim) && !Dismember.headless(victim)
			&& Dismember.playerHeadMayGo(victim);
	}

	/** (0.20.50) The mob coming to execute {@code player}, or standing over them; null if none. */
	public static @Nullable Mob executioner(ServerPlayer player) {
		Execution e = BY_VICTIM.get(player.getUUID());
		return e == null ? null : e.mob;
	}

	/**
	 * Whether {@code mob} may execute {@code victim}: on its feet, big enough, and walking (no creepers, fliers, slimes,
	 * water mobs or bosses), not ridden or riding; and (0.19.20, Andy: "everyone") either a hostile ({@link Enemy}, or one
	 * {@link #EXECUTIONERS} names) or anyone at all who is fighting them: a bandit, a barbarian, a guard, a golem, a wolf.
	 */
	public static boolean able(Mob mob, LivingEntity victim) {
		if (!fit(mob)) {
			return false;
		}
		for (java.util.function.BiPredicate<Mob, LivingEntity> spare : SPARE) {
			if (spare.test(mob, victim)) {
				return false;
			}
		}
		// (Andy, 2026-11-20: "predators should start eating you when you go down. and only finish you if they are full")
		if (com.jaymospowers.core.LimbEaters.eatsAlive(mob) && !com.jaymospowers.core.LimbEaters.full(mob)) {
			return false;
		}
		if (mob instanceof Enemy || fighting(mob, victim)) {
			return true;
		}
		for (Predicate<Mob> p : EXECUTIONERS) {
			if (p.test(mob)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * (0.20.51) Whether {@code mob} is fit to execute anyone: on its feet, big enough, and walking (no creepers, fliers,
	 * slimes, water mobs or bosses), not ridden or riding.
	 */
	public static boolean fit(Mob mob) {
		if (!mob.isAlive() || mob.isNoAi() || Downed.isDowned(mob) || !Dismember.canAttack(mob) || mob.isPassenger() || mob.isVehicle() && !(mob instanceof Spider)
			|| Carry.isCarried(mob) || mob.isSleeping() || mob.isBaby() && !(mob instanceof Enemy)) {
			return false;
		}
		if (mob instanceof Creeper || mob instanceof Slime || mob instanceof Ghast || mob instanceof Phantom || mob instanceof Vex
			|| mob instanceof Blaze || mob instanceof Breeze || mob instanceof Shulker || mob instanceof Guardian || mob instanceof WitherBoss
			|| mob instanceof EnderDragon) {
			return false;
		}
		return mob.getBbWidth() >= MIN_SIZE || mob.getBbHeight() >= MIN_SIZE;
	}

	/**
	 * Whether {@code mob} is fighting {@code victim}: it has them as its target (or its brain's attack target), or they
	 * struck it within {@link #GRUDGE_TICKS}, or it went to eat them alive or tore at them within as long (a bear or a
	 * wolf drops its target to feed on the downed, {@link com.jaymospowers.core.LimbEaters#toreAt}).
	 */
	public static boolean fighting(Mob mob, LivingEntity victim) {
		if (mob.getTarget() == victim) {
			return true;
		}
		// (as Kingdoms' Rulers.target: a brain without the memory throws on getMemory)
		if (mob.getBrain().hasMemoryValue(MemoryModuleType.ATTACK_TARGET)
			&& mob.getBrain().getMemory(MemoryModuleType.ATTACK_TARGET).orElse(null) == victim) {
			return true;
		}
		return mob.getLastHurtByMob() == victim && mob.tickCount - mob.getLastHurtByMobTimestamp() < GRUDGE_TICKS
			|| com.jaymospowers.core.LimbEaters.toreAt(mob, victim, GRUDGE_TICKS);
	}

	/** What {@code mob} does it with. */
	public static Move moveOf(Mob mob) {
		if (mob instanceof Evoker) {
			return Move.FANGS;
		}
		if (mob instanceof Witch && !Dismember.armless(mob)) {
			return Move.POTION;
		}
		if (mob instanceof Ravager || mob instanceof Warden) {
			return Move.CRUSH;
		}
		if (!mob.getMainHandItem().isEmpty() && !Dismember.armless(mob)) {
			return switch (Finishers.kind(mob.getMainHandItem())) {
				case AXE, GREATSWORD -> Move.CHOP;
				case SWORD -> Move.HEAD_STOMP;
				case DAGGER, RAPIER, SPEAR, POLEARM -> Move.STAB;
				case BOW, CROSSBOW, GUN -> Move.SHOT;
				case FIST -> bare(mob);
				default -> Move.BLUDGEON;
			};
		}
		return bare(mob);
	}

	private static Move bare(Mob mob) {
		if (mob instanceof net.minecraft.world.entity.animal.Animal && !(mob instanceof Enemy) && com.jaymospowers.core.LimbEaters.eats(mob)) {
			// a bear, a wolf, a big cat: it mauls them and feeds, however big it is (no ravager's crush)
			return Move.FEED;
		}
		if (mob instanceof Zombie && !Dismember.headless(mob) || mob instanceof Spider || BodyPlan.of(mob) != BodyPlan.HUMANOID) {
			return mob.getBbWidth() >= 1.3F ? Move.CRUSH : Move.FEED;
		}
		return Move.STAMP;
	}

	// ---- the tick --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		// the ones under way
		for (Iterator<Execution> it = new ArrayList<>(BY_VICTIM.values()).iterator(); it.hasNext();) {
			Execution e = it.next();
			if (e.scene != null && e.at != 0L && !unstruck(e)) {
				// (they're dead, or whoever they woke up as is: only it has anything left to do)
				if (!(e.mob.level() instanceof ServerLevel level) || !e.mob.isAlive() || Downed.isDowned(e.mob) || MobScenes.over(level, e.mob)) {
					stop(e, false);
				}
				continue;
			}
			LivingEntity victim = e.body != null ? e.body : server.getPlayerList().getPlayer(e.victim);
			if (victim == null || victim.isRemoved() || !(victim.level() instanceof ServerLevel level) || e.mob.level() != level || !e.mob.isAlive()
				|| Downed.isDowned(e.mob) || !(Downed.isDowned(victim) || e.body != null && (Tripped.tripped(victim) || e.seized) || e.scene != null) || !victim.isAlive()
				|| Carry.isCarried(victim) || victim.isPassenger()
				|| victim.hasAttached(Downed.RISING)) {
				stop(e, true);
				continue;
			}
			advance(level, e, victim);
		}
		if (server.getTickCount() % SCAN_EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && !player.isCreative() && !player.isSpectator() && !BY_VICTIM.containsKey(player.getUUID()) && MobScenes.nearlyDead(player)
				&& player.level() instanceof ServerLevel level) {
				nearlyDead(level, player);
				continue;
			}
			if (!Downed.isDowned(player) || BY_VICTIM.containsKey(player.getUUID()) || player.isCreative() || player.isSpectator()
				|| !player.isAlive() || Carry.isCarried(player) || player.isPassenger() || player.hasAttached(Downed.RISING)
				|| !(player.level() instanceof ServerLevel level) || level.getGameTime() - Downed.since(player) < GRACE_TICKS) {
				continue;
			}
			Mob mob = seek(level, player);
			if (mob != null) {
				claim(new Execution(player.getUUID(), null, mob, moveFor(mob, player), level.getGameTime()));
			}
		}
	}

	/**
	 * {@code player} is on their feet with a heart or less left: one fighting them who does these, and is on them already,
	 * ends it there and then ({@link MobScenes}).
	 */
	private static void nearlyDead(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(MobScenes.REACH), MobScenes::does)) {
			Long shaken = SHAKEN.get(mob);
			if (shaken != null && now < shaken || BY_MOB.containsKey(mob) || !fighting(mob, player) || !able(mob, player) || Finishers.busy(mob) || Finishers.targeted(mob)
				|| mob.distanceTo(player) > MobScenes.REACH || !mob.hasLineOfSight(player)) {
				continue;
			}
			MobScenes.Choice choice = MobScenes.pick(mob, player);
			if (choice == null) {
				continue;
			}
			Execution e = new Execution(player.getUUID(), null, mob, moveOf(mob), now);
			e.scene = choice;
			claim(e);
			begin(level, e, player);
			return;
		}
	}

	/** (2026-12-09) How near a villager must be to take a broken foe, and how long the sweep has it on the ground (ticks). */
	public static final double BROKEN_REACH = 4.0;
	public static final int BROKEN_DOWN_TICKS = Tripped.MAX_TICKS;

	/**
	 * (2026-12-09) {@code victim}'s posture just broke ({@code combat.Poise}), never a player's: the nearest villager or
	 * Kingdoms person fighting it, close by and free, sweeps it to the ground and executes it as it would a downed foe.
	 * Andy: "MCA will take advantage of this state, and youll see them do executions too". Players broken by NPCs only
	 * take crits (his pick n1), so this skips them.
	 */
	public static void takeBroken(ServerLevel level, LivingEntity victim) {
		if (victim instanceof net.minecraft.world.entity.player.Player || !victim.isAlive() || BY_VICTIM.containsKey(victim.getUUID())
			|| Carry.isCarried(victim) || victim.isPassenger() || Mortality.boss(victim) || !Tripped.sweepable(victim)) {
			return;
		}
		long now = level.getGameTime();
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(BROKEN_REACH), Mob::isAlive)) {
			Long shaken = SHAKEN.get(mob);
			if (mob == victim || shaken != null && now < shaken || BY_MOB.containsKey(mob) || Finishers.busy(mob) || !Carry.isVillager(mob)
				|| !fit(mob) || !fighting(mob, victim) || spares(mob, victim)) {
				continue;
			}
			double d = mob.distanceToSqr(victim);
			if (d < bestDistance && mob.hasLineOfSight(victim)) {
				best = mob;
				bestDistance = d;
			}
		}
		if (best == null || !Tripped.lay(victim, BROKEN_DOWN_TICKS)) {
			return;
		}
		best.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, victim.getX(), victim.getY() + 0.5, victim.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, 1.0F, 0.8F);
		claim(new Execution(victim.getUUID(), victim, best, moveFor(best, victim), now));
	}

	private static boolean spares(Mob mob, LivingEntity victim) {
		for (java.util.function.BiPredicate<Mob, LivingEntity> spare : SPARE) {
			if (spare.test(mob, victim)) {
				return true;
			}
		}
		return false;
	}

	private static void claim(Execution e) {
		BY_VICTIM.put(e.victim, e);
		BY_MOB.put(e.mob, e);
		e.mob.setTarget(null);
		e.mob.setAggressive(false);
	}

	/**
	 * A downed mob's tick ({@code DownedMobMixin}): once it has lain long enough it looks round, every {@link #MOB_SCAN_EVERY}
	 * ticks, for the nearest who {@link #FINISHES} it, and they come over.
	 */
	public static void lying(Mob body) {
		if (FINISHES.isEmpty() || (body.tickCount + body.getId()) % MOB_SCAN_EVERY != 0 || !com.jaymospowers.fight.FightModules.MOB_EXECUTIONS
			|| !(body.level() instanceof ServerLevel level) || !body.isAlive() || !Downed.isDowned(body)
			|| BY_VICTIM.containsKey(body.getUUID()) || Finishers.targeted(body) || Carry.isCarried(body) || body.isPassenger()
			|| level.getGameTime() - Downed.since(body) < MOB_GRACE_TICKS) {
			return;
		}
		long now = level.getGameTime();
		Mob best = null;
		double bestDistance = SEEK_RANGE * SEEK_RANGE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(SEEK_RANGE), Mob::isAlive)) {
			Long shaken = SHAKEN.get(mob);
			if (mob == body || shaken != null && now < shaken || BY_MOB.containsKey(mob) || Finishers.busy(mob) || !fit(mob)
				|| !finishes(mob, body)) {
				continue;
			}
			double d = mob.distanceToSqr(body);
			if (d < bestDistance && mob.hasLineOfSight(body)) {
				best = mob;
				bestDistance = d;
			}
		}
		if (best != null) {
			claim(new Execution(body.getUUID(), body, best, moveFor(best, body), now));
		}
	}

	private static boolean finishes(Mob mob, LivingEntity body) {
		for (java.util.function.BiPredicate<Mob, LivingEntity> p : FINISHES) {
			if (p.test(mob, body)) {
				return true;
			}
		}
		return false;
	}

	/** The nearest hostile that may do it, sees them and is free; null if none. */
	private static @Nullable Mob seek(ServerLevel level, ServerPlayer player) {
		long now = level.getGameTime();
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SEEK_RANGE), Mob::isAlive)) {
			Long shaken = SHAKEN.get(mob);
			if (shaken != null && now < shaken || BY_MOB.containsKey(mob) || !able(mob, player) || Finishers.busy(mob)) {
				continue;
			}
			double d = mob.distanceToSqr(player);
			if (d < bestDistance && d <= SEEK_RANGE * SEEK_RANGE && mob.hasLineOfSight(player)) {
				best = mob;
				bestDistance = d;
			}
		}
		return best;
	}

	/** One tick of an execution: walking over, then the scene. */
	private static void advance(ServerLevel level, Execution e, LivingEntity victim) {
		Mob mob = e.mob;
		long now = level.getGameTime();
		double flat = Math.sqrt(Mth.square(mob.getX() - victim.getX()) + Mth.square(mob.getZ() - victim.getZ()));
		// (a bear, a ravager: its bulk keeps its middle further off than a man's)
		double bulk = Math.max(0.0, (mob.getBbWidth() + victim.getBbWidth()) / 2.0 + 0.7 - REACH);
		if (e.at == 0L) {
			if (now - e.claimed > APPROACH_MAX) {
				stop(e, true);
				return;
			}
			if (flat > REACH + bulk || Math.abs(mob.getY() - victim.getY()) > 1.5) {
				if (now % 5 == 0 || mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(victim, APPROACH_SPEED);
				}
				return;
			}
			begin(level, e, victim);
			return;
		}
		if (e.scene != null) {
			scene(level, e, victim);
			return;
		}
		int t = (int)(now - e.at);
		if (t < STRIKE && com.jaymospowers.core.finisher.ExecutionLock.broken(level, victim)) {
			// (Andy, 2026-12-02) moved off its spot, or heaved off by them: it hits the ground, and they're spared
			stop(e, true);
			com.jaymospowers.core.finisher.ExecutionLock.throwOff(level, mob, victim);
			return;
		}
		if (t < STRIKE && flat > SLIP + bulk) {
			// (pinned, they can't crawl off) dragged clear of it: after them, and it begins again when it's there
			e.at = 0L;
			hold(victim, false);
			com.jaymospowers.core.finisher.ExecutionLock.release(victim);
			return;
		}
		if (t == STRIKE) {
			// (the blow's landing: the lock's done its work)
			com.jaymospowers.core.finisher.ExecutionLock.release(victim);
		}
		hold(victim, t <= STRIKE);
		mob.getNavigation().stop();
		face(mob, victim);
		if (e.move == Move.TEAR_HEAD && t >= WINDUP && t <= STRIKE) {
			// taken up in its fists and held off the ground before it
			hoist(level, e, victim, t);
		} else if (e.seized && victim instanceof Mob held) {
			// (taken on its feet: it does nothing more of its own)
			held.getNavigation().stop();
			held.setTarget(null);
		}
		if (t == WINDUP) {
			windup(level, e, victim);
		} else if (e.move == Move.TEAR_HEAD && (t == STRIKE - FIRST_STRAIN || t == STRIKE - SECOND_STRAIN)) {
			// (wrenched at twice before it gives)
			strain(level, e, victim);
		} else if (e.move == Move.FEED && (t == STRIKE - 12 || t == STRIKE - 6)) {
			// tearing at them before the end
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			bite(level, victim, 0.8F);
		} else if (e.move == Move.HEAD_STOMP && (t == STRIKE - 14 || t == STRIKE - 7)) {
			// (two stamps on the head before the one through it)
			stamp(level, victim, 0.8F);
		} else if (t == STRIKE) {
			strike(level, e, victim);
		} else if (t >= SCENE_TICKS) {
			stop(e, false);
		}
	}

	/** A tick of one of {@link MobScenes}' moves: as the others, but both of them are drawn all over the place, so only a struggle throws it off. */
	private static void scene(ServerLevel level, Execution e, LivingEntity victim) {
		Mob mob = e.mob;
		int kill = e.scene.kind().kill(), now = MobScenes.at(level, mob);
		if (now < 0 || e.played < kill && (com.jaymospowers.core.finisher.ExecutionLock.broken(level, victim, true) || mob.distanceTo(victim) > MobScenes.REACH * 3.0)) {
			stop(e, true);
			com.jaymospowers.core.finisher.ExecutionLock.throwOff(level, mob, victim);
			return;
		}
		mob.getNavigation().stop();
		while (e.played < now) {
			MobScenes.tick(level, mob, victim, ++e.played);
			if (e.played == kill) {
				com.jaymospowers.core.finisher.ExecutionLock.release(victim);
				hold(victim, false);
				MobScenes.kills(level, mob, victim);
			}
		}
	}

	/** Whether {@code mob}'s blow hasn't landed yet: until then one on it breaks it off. */
	private static boolean unstruck(Execution e) {
		return e.at == 0L || (e.scene != null ? e.played < e.scene.kind().kill() : e.mob.level().getGameTime() - e.at < STRIKE);
	}

	/** It's there: the scene begins, and the victim's film. */
	private static void begin(ServerLevel level, Execution e, LivingEntity victim) {
		Mob mob = e.mob;
		e.at = level.getGameTime();
		mob.getNavigation().stop();
		face(mob, victim);
		mob.playAmbientSound();
		hold(victim, true);
		// locked in, both of them, as a grapple: no heave from a downed body, only a player's struggle
		com.jaymospowers.core.finisher.ExecutionLock.lock(mob, victim, 0.0F);
		if (e.scene == null && mob.level() == level) {
			e.scene = MobScenes.pick(mob, victim);
		}
		if (e.scene != null) {
			// (filmed by the execution camera, as a player's would be)
			MobScenes.begin(level, mob, victim, e.scene);
			return;
		}
		if (victim instanceof ServerPlayer player) {
			UltimateFilm.play(player, UltimateFilm.DUTCH, SCENE_TICKS, mob.getEyePosition(), mob, 0.0);
			UltimateFilm.witnessed(mob, UltimateFilm.DUTCH, SCENE_TICKS, mob.getEyePosition(), mob, WITNESSES);
		}
	}

	/** The weapon raised: a sound of what's coming. */
	private static void windup(ServerLevel level, Execution e, LivingEntity victim) {
		Mob mob = e.mob;
		SoundEvent sound = switch (e.move) {
			case CHOP -> mob instanceof Raider raider ? raider.getCelebrateSound() : SoundEvents.PLAYER_ATTACK_SWEEP;
			case STAB, BLUDGEON, STAMP, HEAD_STOMP -> SoundEvents.PLAYER_ATTACK_SWEEP;
			case SHOT -> SoundEvents.CROSSBOW_LOADING_END.value();
			case FANGS -> SoundEvents.EVOKER_PREPARE_ATTACK;
			case POTION -> SoundEvents.WITCH_CELEBRATE;
			case FEED -> mob instanceof Spider ? SoundEvents.SPIDER_AMBIENT : mob instanceof Zombie ? SoundEvents.ZOMBIE_AMBIENT : null;
			case CRUSH -> mob instanceof Warden ? SoundEvents.WARDEN_ROAR : SoundEvents.RAVAGER_ROAR;
			// (its own roar as it takes them up: a mutant's, an orc's)
			case TEAR_HEAD -> null;
		};
		if (sound != null) {
			level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), sound, SoundSource.HOSTILE, 1.1F, 0.8F + mob.getRandom().nextFloat() * 0.2F);
		} else {
			// (an animal's own growl)
			mob.playAmbientSound();
		}
		if (e.move == Move.FANGS) {
			level.sendParticles(ParticleTypes.ENCHANT, mob.getX(), mob.getY() + mob.getBbHeight() + 0.3, mob.getZ(), 30, 0.4, 0.4, 0.4, 0.5);
		}
		if (victim instanceof ServerPlayer player) {
			Shakes.send(player, WINDUP_SHAKE, mob.position());
		}
	}

	/** The killing blow: the sound, blood, the body jolting, the film after, and their death credited to it. */
	private static void strike(ServerLevel level, Execution e, LivingEntity victim) {
		Mob mob = e.mob;
		double x = victim.getX(), y = victim.getY() + 0.3, z = victim.getZ();
		float pitch = 0.85F + mob.getRandom().nextFloat() * 0.3F;
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		switch (e.move) {
			case CHOP -> {
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.2F, pitch * 0.7F);
				BladeBlood.splash(victim, 12.0F);
			}
			case STAB -> {
				level.playSound(null, x, y, z, SoundEvents.TRIDENT_HIT, SoundSource.HOSTILE, 1.1F, pitch * 0.8F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 0.9F, pitch * 0.7F);
				BladeBlood.splash(victim, 10.0F);
			}
			case SHOT -> {
				level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.HOSTILE, 1.2F, pitch);
				level.playSound(null, x, y, z, SoundEvents.ARROW_HIT_PLAYER, SoundSource.HOSTILE, 1.0F, pitch * 0.7F);
				level.sendParticles(ParticleTypes.CRIT, x, y, z, 14, 0.2, 0.2, 0.2, 0.3);
				BladeBlood.splash(victim, 8.0F);
			}
			case FANGS -> {
				float yaw = (float)Math.toDegrees(Math.atan2(z - mob.getZ(), x - mob.getX()));
				level.addFreshEntity(new EvokerFangs(level, x, victim.getY(), z, yaw * Mth.DEG_TO_RAD, 0, mob));
				level.playSound(null, x, y, z, SoundEvents.EVOKER_FANGS_ATTACK, SoundSource.HOSTILE, 1.2F, pitch);
				BladeBlood.splash(victim, 10.0F);
			}
			case POTION -> {
				level.playSound(null, x, y, z, SoundEvents.WITCH_THROW, SoundSource.HOSTILE, 1.0F, pitch);
				level.playSound(null, x, y, z, SoundEvents.SPLASH_POTION_BREAK, SoundSource.HOSTILE, 1.0F, pitch);
				level.sendParticles(ParticleTypes.WITCH, x, y + 0.3, z, 30, 0.5, 0.3, 0.5, 0.1);
				level.sendParticles(ParticleTypes.SMOKE, x, y + 0.3, z, 15, 0.4, 0.2, 0.4, 0.02);
			}
			case FEED -> bite(level, victim, 1.3F);
			case CRUSH -> {
				SoundEvent sound = mob instanceof Warden ? SoundEvents.WARDEN_ATTACK_IMPACT : SoundEvents.RAVAGER_ATTACK;
				level.playSound(null, x, y, z, sound, SoundSource.HOSTILE, 1.4F, pitch * 0.8F);
				level.playSound(null, x, y, z, SoundEvents.HOSTILE_BIG_FALL, SoundSource.HOSTILE, 1.0F, 0.7F);
				BladeBlood.blunt(victim, 16.0F);
				Shakes.around(level, victim.position(), 10.0, 1.2F);
			}
			case HEAD_STOMP -> {
				stamp(level, victim, 1.2F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.0F, pitch * 0.6F);
			}
			case BLUDGEON, STAMP -> {
				level.playSound(null, x, y, z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.HOSTILE, 0.8F, pitch * 0.7F);
				level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.HOSTILE, 1.0F, pitch * 0.6F);
				BladeBlood.blunt(victim, 10.0F);
			}
			case TEAR_HEAD -> {
				level.playSound(null, x, y + 0.6, z, SoundEvents.HONEY_BLOCK_BREAK, SoundSource.HOSTILE, 1.0F, 0.5F);
				level.playSound(null, x, y + 0.6, z, SoundEvents.SLIME_SQUISH, SoundSource.HOSTILE, 1.2F, 0.4F);
				level.playSound(null, x, y + 0.6, z, SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, 1.0F, 0.6F);
				BladeBlood.splash(victim, 14.0F);
				Shakes.around(level, victim.position(), 10.0, 0.9F);
			}
		}
		level.broadcastDamageEvent(victim, level.damageSources().mobAttack(mob));
		if (victim instanceof ServerPlayer player) {
			Shakes.send(player, KILL_SHAKE, mob.position());
			// the film after: round the killer over the body, before the death screen (a Kingdoms captain's own scene, from the
			// death, takes its place)
			UltimateFilm.afterDeath(player, UltimateFilm.CUTS, AFTER_TICKS, mob.getBoundingBox().getCenter(), mob);
		}
		if (e.move == Move.CHOP && Dismember.canLoseParts(victim)) {
			Dismember.sever(victim, Dismember.HEAD, mob);
		}
		if (e.move == Move.TEAR_HEAD) {
			// torn off in its fists, the whole spine coming out after it (always, for this one: no chance to it)
			victim.removeAttached(Dismember.HOISTED);
			Dismember.tearHeadWithSpine(victim, mob);
		}
		if (e.move == Move.HEAD_STOMP && Dismember.canLoseParts(victim)) {
			// the last stamp caves the skull in (a downed player's head too: no reviving that)
			Dismember.crushSkull(victim, mob);
		}
		if (e.move == Move.CRUSH) {
			// (a ravager or the warden brings its whole weight down: that death may burst them; no other execution does)
			com.jaymospowers.core.BlastGore.crushes(victim);
		}
		Downed.execute(level, victim, mob);
		if (e.move == Move.CRUSH) {
			com.jaymospowers.core.Crushing.mark(victim);
		}
	}

	/**
	 * The tear's lift, each tick from the wind-up to the blow: {@code victim} brought up off the ground, over
	 * {@link #HOIST_TICKS}, to {@link #HOIST_HEIGHT} of the executioner's height just in front of it, facing it, and held
	 * there. Marked for the clients ({@link Dismember#HOISTED}) as it begins.
	 */
	private static void hoist(ServerLevel level, Execution e, LivingEntity victim, int t) {
		Mob mob = e.mob;
		if (t == WINDUP) {
			victim.setAttached(Dismember.HOISTED, level.getGameTime());
		}
		double up = Mth.clamp((t - WINDUP) / (double) HOIST_TICKS, 0.0, 1.0);
		up = up * up * (3.0 - 2.0 * up);
		Vec3 forward = Vec3.directionFromRotation(0.0F, mob.getYRot());
		Vec3 ground = mob.position().add(forward.scale(mob.getBbWidth() * 0.5 + victim.getBbWidth() * 0.5 + HOIST_AHEAD));
		// (from where they were, up and in)
		Vec3 from = new Vec3(victim.getX(), Math.min(victim.getY(), ground.y), victim.getZ());
		Vec3 at = from.lerp(ground.add(0.0, mob.getBbHeight() * HOIST_HEIGHT, 0.0), up);
		float yaw = mob.getYRot() + 180.0F;
		if (victim instanceof ServerPlayer player) {
			player.teleportTo(level, at.x, at.y, at.z, java.util.Set.of(), yaw, player.getXRot(), false);
		} else {
			victim.setPos(at.x, at.y, at.z);
			victim.setYRot(yaw);
			victim.setYBodyRot(yaw);
			victim.setYHeadRot(yaw);
			victim.needsSync = true;
			victim.syncVelocity = true;
		}
		victim.setDeltaMovement(Vec3.ZERO);
		victim.resetFallDistance();
		if (victim instanceof Mob held) {
			held.getNavigation().stop();
			held.setTarget(null);
		}
	}

	/** One of the tear's wrenches at the head before it gives: flesh stretching, bone creaking, a jolt for one held. */
	private static void strain(ServerLevel level, Execution e, LivingEntity victim) {
		double x = victim.getX(), y = victim.getEyeY(), z = victim.getZ();
		level.playSound(null, x, y, z, SoundEvents.HONEY_BLOCK_SLIDE, SoundSource.HOSTILE, 1.0F, 0.5F + level.getRandom().nextFloat() * 0.1F);
		level.playSound(null, x, y, z, SoundEvents.SKELETON_HURT, SoundSource.HOSTILE, 0.6F, 0.5F + level.getRandom().nextFloat() * 0.1F);
		BladeBlood.blunt(victim, 4.0F);
		level.broadcastDamageEvent(victim, level.damageSources().mobAttack(e.mob));
		if (victim instanceof ServerPlayer player) {
			Shakes.send(player, WINDUP_SHAKE, e.mob.position());
		}
	}

	/** A stamp on the head: a heavy thud, the ground's own sound, and blood. */
	private static void stamp(ServerLevel level, LivingEntity victim, float loud) {
		double x = victim.getX(), y = victim.getY() + 0.2, z = victim.getZ();
		level.playSound(null, x, y, z, SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.HOSTILE, loud * 0.6F, 0.55F + level.getRandom().nextFloat() * 0.1F);
		level.playSound(null, x, y, z, SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.HOSTILE, loud, 0.7F);
		BladeBlood.blunt(victim, 5.0F * loud);
		if (victim instanceof ServerPlayer player) {
			Shakes.send(player, WINDUP_SHAKE, victim.position());
		}
	}

	/** A zombie's or spider's bite: wet, and bloody. */
	private static void bite(ServerLevel level, LivingEntity victim, float loud) {
		double x = victim.getX(), y = victim.getY() + 0.3, z = victim.getZ();
		level.playSound(null, x, y, z, SoundEvents.GENERIC_EAT.value(), SoundSource.HOSTILE, loud, 0.6F + level.getRandom().nextFloat() * 0.2F);
		level.playSound(null, x, y, z, SoundEvents.ZOMBIE_INFECT, SoundSource.HOSTILE, loud * 0.7F, 0.8F);
		BladeBlood.splash(victim, 6.0F * loud);
		if (victim instanceof ServerPlayer player) {
			Shakes.send(player, WINDUP_SHAKE, victim.position());
		}
	}

	/**
	 * {@code victim} pinned where they lie ({@code held}), or let go: their speed taken to nothing, so a player's crawl
	 * and a downed mob's both stop. Speed is synced, so a player's own client holds them too.
	 */
	private static void hold(LivingEntity victim, boolean held) {
		net.minecraft.world.entity.ai.attributes.AttributeInstance speed =
			victim.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		if (!held) {
			speed.removeModifier(HELD_ID);
		} else if (speed.getModifier(HELD_ID) == null) {
			speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(HELD_ID, -1.0,
				net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		}
	}

	/** Whether {@code victim} lies pinned under an executioner's coming blow ({@link #hold}). */
	public static boolean pinned(LivingEntity victim) {
		net.minecraft.world.entity.ai.attributes.AttributeInstance speed =
			victim.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
		return speed != null && speed.getModifier(HELD_ID) != null;
	}

	/** Turned to look down at them. */
	private static void face(Mob mob, LivingEntity victim) {
		double dx = victim.getX() - mob.getX(), dz = victim.getZ() - mob.getZ();
		if (dx * dx + dz * dz > 1.0E-4) {
			float yaw = (float)(Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
			mob.setYRot(yaw);
			mob.setYHeadRot(yaw);
			mob.yBodyRot = yaw;
		}
		mob.getLookControl().setLookAt(victim.getX(), victim.getY() + 0.2, victim.getZ());
	}

	/** It's over, done or broken off ({@code thwarted}: it won't try again a while). */
	private static void stop(Execution e, boolean thwarted) {
		BY_VICTIM.remove(e.victim, e);
		BY_MOB.remove(e.mob, e);
		LivingEntity victim = e.body != null ? e.body
			: e.mob.level().getServer() == null ? null : e.mob.level().getServer().getPlayerList().getPlayer(e.victim);
		if (victim != null) {
			hold(victim, false);
			com.jaymospowers.core.finisher.ExecutionLock.release(victim);
			// (let down, if it had them up)
			victim.removeAttached(Dismember.HOISTED);
		}
		MobScenes.end(e.mob, victim);
		e.mob.getNavigation().stop();
		if (thwarted) {
			SHAKEN.put(e.mob, e.mob.level().getGameTime() + SHAKEN_TICKS);
		}
	}

	/**
	 * {@code DownedMobMixin}: the executioner's AI step, in place of its own while it's at this: only its legs, eyes and
	 * jumps run (where it walks and looks is set by {@link #advance}). False if it isn't one.
	 */
	public static boolean step(Mob mob) {
		if (!BY_MOB.containsKey(mob)) {
			return false;
		}
		mob.getNavigation().tick();
		mob.getMoveControl().tick();
		mob.getLookControl().tick();
		mob.getJumpControl().tick();
		return true;
	}
}
