package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The survivors of Los Perrito (docs/Butterfingers-Faction-Plan.md, patch 2; Andy, 2026-11-29: "another faction in the
 * future that fights the zombies and frostborn"): the city's people who never left, living in holdouts in its buildings
 * ({@link FutureHoldouts}). With MCA and Jaymo's Kingdoms each one is an MCA villager with a name and face of MCA's own
 * (Kingdoms' {@code ZFighterFolk.survivor}); without them a plain villager. The Omens' pilots count as survivors too.
 * <p>
 * Kingdoms stops the villager's own brain and this drives it ({@link #step}): it keeps near its holdout, and fights the
 * dead, the androids and their mechs, and the Frostborn troopers, with a gun if TaCZ is here ({@link FutureGuns}), else a
 * blade; those fight it back. It treats the bites of the dead as the troopers do: they don't take.
 * <p>
 * <b>Wary until you earn it</b> (Andy: "you have to kill zombies or androids near them, or help them if they are in a
 * fight"). One trust for all survivors, kept on the player ({@link #TRUST}):
 * <ul>
 * <li>a kill within {@link #WITNESS} blocks of a survivor earns it: one of the dead {@link #DEAD_KILL}, a trooper
 * {@link #TROOPER_KILL}, an android {@link #ANDROID_KILL}, a war or android mech {@link #MECH_KILL}; killing what a
 * survivor is fighting (or what is fighting one) is helping them, {@link #HELP_BONUS} more;</li>
 * <li>at {@link #TRUSTED} they trust you: they trade with you ({@link FutureSurvivorMachines#trade}) and let you into a
 * holdout; below it they don't attack you but keep you out and say little;</li>
 * <li>hurting one costs {@link #HURT} (and the survivors near turn on you), killing one {@link #KILLED}; below nothing you
 * are marked, and they shoot on sight until you earn your way back.</li>
 * </ul>
 */
public final class FutureSurvivors {
	/** On a survivor (Kingdoms' {@code ZFighterFolk.SURVIVOR_TAG}). */
	public static final String TAG = "jaymospowers_future_survivor";
	/** A player's standing with the survivors. Kept through death. */
	public static final AttachmentType<Integer> TRUST = AttachmentRegistry.create(JaymosPowers.id("survivor_trust"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** Trust at which they trust you; the least it can fall to. Under nothing you're marked. */
	static final int TRUSTED = 12, FLOOR = -30;
	/** What each kill near a survivor earns, the extra for helping one in a fight, and what hurting or killing one costs. */
	static final int DEAD_KILL = 1, TROOPER_KILL = 2, ANDROID_KILL = 3, MECH_KILL = 6, HELP_BONUS = 2, HURT = -6, KILLED = -20;
	/** A kill counts if a survivor is this near it (blocks). */
	static final double WITNESS = 32.0;

	/** How often a survivor steps (ticks); its pace at ease and in a fight. */
	static final int STEP_EVERY = 5;
	static final double WALK_SPEED = 0.6, FIGHT_SPEED = 1.0;
	/** It picks fights this far off (blocks), never strays farther than this from its holdout, and is at ease this near it. */
	static final double FIGHT_RANGE = 24.0, LEASH = 30.0, AT_HOME = 8.0;
	/** A blade's reach and the wait between its blows (ticks). */
	static final double REACH = 2.6;
	static final int BLOW_GAP = 16;
	/** Without a fight: one step in this many it wanders, this far. */
	static final int WANDER_CHANCE = 20;
	static final double WANDER_RANGE = 7.0;
	/** Their toughness, and how many of them carry a gun (if TaCZ is here). */
	static final double HEALTH = 30.0;
	static final float GUNNERS = 0.6F, WOMEN = 0.5F;
	/** At home, a gunner is kept in this many spare rounds (the holdout's stores). */
	static final int STORES = 60;
	/** A player who hurt one is fought for this long (ticks). */
	static final int GRUDGE = 600;
	/** How many wordings each line has (lang {@code talk.jaymospowers.survivor.<line>.<n>}). */
	static final int LINES = 3;

	private static final boolean MCA = FabricLoader.getInstance().isModLoaded("mca");
	private static @Nullable Method spawn;

	static {
		if (MCA && FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				spawn = Class.forName("com.jaymoskingdoms.ZFighterFolk").getMethod("survivor", ServerLevel.class, Vec3.class, float.class,
					boolean.class, BlockPos.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				spawn = null;
			}
		}
	}

	/** The survivors in the world. */
	private static final Set<Mob> MEN = Collections.newSetFromMap(new WeakHashMap<>());
	/** When each may strike next (game time), and who each holds a grudge against until when. */
	private static final Map<UUID, Long> NEXT_BLOW = new HashMap<>();
	private static final Map<UUID, Map<UUID, Long>> GRUDGES = new HashMap<>();

	private FutureSurvivors() {
	}

	static void init() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob m && tagged(m)) {
				MEN.add(m);
				ready(m);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob m && MEN.remove(m)) {
				NEXT_BLOW.remove(m.getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FutureSurvivors::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (victim.level() instanceof ServerLevel level && is(victim) && source.getEntity() instanceof LivingEntity by) {
				hurt(level, victim, by);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity.level() instanceof ServerLevel level && (level.dimension() == Future.FUTURE || MawHoldouts.in(level))) {
				died(level, entity, source);
			}
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			// a plain villager survivor (no MCA): its right-click is the talk, not a trade (MCA's own go through its menu)
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || !tagged(entity) || entity.getType() != EntityTypes.VILLAGER) {
				return InteractionResult.PASS;
			}
			talk(sp, (LivingEntity)entity);
			return InteractionResult.SUCCESS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MEN.clear();
			NEXT_BLOW.clear();
			GRUDGES.clear();
		});
	}

	// ---------------------------------------------------------------- who

	/** {@code e} is one of the survivors: a holdout's people, or an Omen's pilot. */
	public static boolean is(@Nullable Entity e) {
		return e instanceof LivingEntity && e.isAlive() && (tagged(e) || FutureOmenPilots.pilot(e));
	}

	/** {@code e} is a holdout's survivor (not a pilot). */
	static boolean tagged(@Nullable Entity e) {
		return e != null && e.entityTags().contains(TAG);
	}

	/** {@code player}'s trust with the survivors. */
	public static int trust(Player player) {
		int trust = player.getAttachedOrElse(trustOf(player.level()), 0);
		// (Y4) at the base their Maw crewmate went down to, the crew vouches for them
		return MawHoldouts.in(player.level()) && MawCrew.vouched(player) ? Math.max(trust, TRUSTED) : trust;
	}

	/** Whose trust counts on {@code level}: the Maw's holdouts keep their own ({@link MawHoldouts#TRUST}), Los Perrito's this. */
	static AttachmentType<Integer> trustOf(net.minecraft.world.level.Level level) {
		return MawHoldouts.in(level) ? MawHoldouts.TRUST : TRUST;
	}

	/** They trust {@code player}: they trade and let them in. */
	public static boolean trusted(Player player) {
		return trust(player) >= TRUSTED;
	}

	/** {@code player} is marked: they shoot on sight. */
	static boolean marked(Player player) {
		return trust(player) < 0;
	}

	/** {@code player} is marked by {@code man}'s crew (a holdout's, a pilot's: the old trust; under the Maw, the Maw's). */
	static boolean markedBy(Player player, LivingEntity man) {
		FutureCrews.Crew crew = FutureCrews.of(man);
		return crew == null || crew == FutureCrews.Crew.HOLDOUT || MawHoldouts.in(player.level()) ? marked(player) || crew == FutureCrews.Crew.HOLDOUT
			&& FutureCrews.marked(player, crew) : FutureCrews.marked(player, crew);
	}

	/** {@code man}'s crew trusts {@code player}. */
	static boolean trustedBy(Player player, LivingEntity man) {
		FutureCrews.Crew crew = FutureCrews.of(man);
		return crew == null || crew == FutureCrews.Crew.HOLDOUT || MawHoldouts.in(player.level()) ? trusted(player) : FutureCrews.trusted(player, crew);
	}

	/** {@code a} and {@code b}, both survivors (or pilots), are on the same side: their crews don't fight. */
	static boolean friends(Entity a, Entity b) {
		return !FutureCrews.hostile(FutureCrews.of(a), FutureCrews.of(b));
	}

	/** The holdout's survivors within {@code range} of {@code at}. */
	static List<Mob> near(ServerLevel level, BlockPos at, double range) {
		return level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at).inflate(range), FutureSurvivors::tagged);
	}

	// ---------------------------------------------------------------- making one

	/**
	 * A survivor at {@code at} facing {@code yaw}, living at {@code home}, armed, in the world: one of MCA's people if there
	 * is MCA and Kingdoms, else a plain villager. Null if neither could be made.
	 */
	static @Nullable Mob make(ServerLevel level, Vec3 at, float yaw, BlockPos home) {
		return make(level, at, yaw, home, FutureCrews.Crew.HOLDOUT);
	}

	/** The same, one of {@code crew}'s. */
	static @Nullable Mob make(ServerLevel level, Vec3 at, float yaw, BlockPos home, FutureCrews.Crew crew) {
		RandomSource random = level.getRandom();
		Mob man = null;
		if (spawn != null) {
			try {
				if (spawn.invoke(null, level, at, yaw, random.nextFloat() < WOMEN, home) instanceof Mob m) {
					man = m;
				}
			} catch (ReflectiveOperationException | RuntimeException e) {
				man = null;
			}
		}
		if (man == null) {
			Villager plain = EntityTypes.VILLAGER.create(level, EntitySpawnReason.EVENT);
			if (plain == null) {
				return null;
			}
			plain.snapTo(at.x, at.y, at.z, yaw, 0.0F);
			plain.addTag(TAG);
			plain.setPersistenceRequired();
			plain.setHomeTo(home, (int)LEASH);
			if (!level.addFreshEntity(plain)) {
				return null;
			}
			man = plain;
		}
		FutureCrews.enlist(man, crew);
		arm(man, random);
		dress(man);
		ready(man);
		MEN.add(man);
		return man;
	}

	/** A gun if TaCZ is here and luck has it (with its gear), else a blade. */
	static void arm(Mob man, RandomSource random) {
		if (random.nextFloat() < GUNNERS && FutureGuns.arm(man, random)) {
			return;
		}
		man.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(random.nextBoolean() ? Items.IRON_SWORD : Items.IRON_AXE));
		man.setDropChance(EquipmentSlot.MAINHAND, 0.05F);
	}

	/** {@code man}, made elsewhere as one of them (a salvager's crewmate come down to a base), armed and counted as theirs. */
	static Mob taken(Mob man) {
		arm(man, man.getRandom());
		dress(man);
		ready(man);
		MEN.add(man);
		return man;
	}

	/**
	 * Dressed for their crew (Andy, 2026-12-18: "them still being in medieval kit or naked makes no sense"): Kingdoms'
	 * {@code FutureWear} puts one of MCA's people in their crew's clothes, now that the crew is on them. Nothing without it.
	 */
	private static void dress(Mob man) {
		KingdomsCompat.call("FutureWear", "dress", new Class<?>[] {Entity.class}, null, man);
	}

	/** A fighter's toughness. */
	private static void ready(Mob man) {
		AttributeInstance health = man.getAttribute(Attributes.MAX_HEALTH);
		if (health != null && health.getBaseValue() != HEALTH) {
			health.setBaseValue(HEALTH);
			man.setHealth(man.getMaxHealth());
		}
		AttributeInstance follow = man.getAttribute(Attributes.FOLLOW_RANGE);
		if (follow != null) {
			follow.setBaseValue(FIGHT_RANGE + 8.0);
		}
	}

	// ---------------------------------------------------------------- driving them

	private static void tick(MinecraftServer server) {
		if (MEN.isEmpty()) {
			return;
		}
		int now = server.getTickCount();
		for (Mob man : new ArrayList<>(MEN)) {
			if (!man.isAlive() || man.isRemoved() || !(man.level() instanceof ServerLevel level)) {
				continue;
			}
			if (MCA) {
				// they cut out a bite before it takes (MCA's infection would turn them)
				Mca.clean(man);
			}
			// (a gunner's shots are fired with every other gunner near a player's, FutureFerals#shoot)
			if ((now + man.getId()) % STEP_EVERY == 0) {
				step(level, man);
			}
		}
	}

	/** MCA's side; only touched while MCA is here. */
	private static final class Mca {
		static void clean(Mob man) {
			if (man instanceof net.conczin.mca.entity.VillagerEntityMCA v && v.getInfectionProgress() > 0.0F) {
				v.setInfectionProgress(0.0F);
			}
		}
	}

	/** A step: keep or find a fight near home, close in (a gunner keeps its distance itself) and strike; at ease, keep home. */
	private static void step(ServerLevel level, Mob man) {
		if (MawCrew.led(man)) {
			// a salvager's crewmate on the wrecks: MawCrew walks them
			return;
		}
		// (the rooftops) the camp's lights after dark, a lookout at his post, one being seen across to another camp
		FutureFlashlights.npc(level, man);
		if (FutureCampLife.escort(level, man)) {
			return;
		}
		if (MawHoldouts.in(level)) {
			// under the Maw: a sealed helm outside the wall, off inside it
			MawHoldouts.dress(man);
		}
		LivingEntity target = man.getTarget();
		if (!fair(level, man, target)) {
			target = nearest(level, man);
			man.setTarget(target);
		}
		Vec3 home = man.hasHome() ? Vec3.atBottomCenterOf(man.getHomePosition()) : man.position();
		if (target == null && FutureCampLife.post(man)) {
			return;
		}
		if (target == null) {
			if (FutureGuns.held(man) != null && man.distanceToSqr(home) < AT_HOME * AT_HOME) {
				// the holdout's stores keep a gunner in rounds
				man.setAttached(FutureGuns.SPARE, Math.max(man.getAttachedOrElse(FutureGuns.SPARE, 0), STORES));
			}
			if (man.distanceToSqr(home) > AT_HOME * AT_HOME) {
				man.getNavigation().moveTo(home.x, home.y, home.z, WALK_SPEED);
			} else if (man.getNavigation().isDone() && man.getRandom().nextInt(WANDER_CHANCE) == 0) {
				double x = home.x + (man.getRandom().nextDouble() * 2.0 - 1.0) * WANDER_RANGE;
				double z = home.z + (man.getRandom().nextDouble() * 2.0 - 1.0) * WANDER_RANGE;
				man.getNavigation().moveTo(x, home.y, z, WALK_SPEED);
			}
			Player near = level.getNearestPlayer(man, 8.0);
			if (near != null) {
				man.getLookControl().setLookAt(near, 30.0F, 30.0F);
			}
			return;
		}
		if (FutureGuns.held(man) != null && !FutureGuns.dry(man)) {
			// FutureGuns keeps a gunner at its range and fires (FutureFerals#shoot ticks every gunner near a player)
			// (and turns it to its foe only once it has noticed them, FutureSenses)
			return;
		}
		man.getLookControl().setLookAt(target, 30.0F, 30.0F);
		double distance = man.distanceTo(target);
		man.getNavigation().moveTo(target, FIGHT_SPEED);
		long now = level.getGameTime();
		if (distance <= REACH && now >= NEXT_BLOW.getOrDefault(man.getUUID(), 0L)) {
			man.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			man.doHurtTarget(level, target);
			NEXT_BLOW.put(man.getUUID(), now + BLOW_GAP);
		}
	}

	/** {@code target} is still worth fighting: alive, here, near enough to it and to its home, and an enemy. */
	private static boolean fair(ServerLevel level, Mob man, @Nullable LivingEntity target) {
		if (target == null || !target.isAlive() || target.level() != man.level() || man.distanceTo(target) > FIGHT_RANGE * 1.5 || is(target) && friends(man, target)) {
			return false;
		}
		if (man.hasHome() && target.distanceToSqr(Vec3.atBottomCenterOf(man.getHomePosition())) > LEASH * LEASH) {
			return false;
		}
		return enemy(level, man, target);
	}

	/** Whom a survivor fights: the dead, the androids and their mechs, the troopers; a marked player, or one it holds a grudge against. */
	static boolean enemy(ServerLevel level, Mob man, LivingEntity e) {
		if (e instanceof Player p) {
			if (p.isCreative() || p.isSpectator()) {
				return false;
			}
			Map<UUID, Long> grudges = GRUDGES.get(man.getUUID());
			return markedBy(p, man) || grudges != null && grudges.getOrDefault(p.getUUID(), 0L) > level.getGameTime();
		}
		// (the crews of the rooftops: a crew they fight, FutureCrews#hostile)
		return e instanceof Zombie || FutureAndroids.is(e) || e instanceof FutureMech && !(e instanceof FutureRig) || FutureTroopers.is(e)
			|| is(e) && !friends(man, e);
	}

	/** The nearest enemy it can see, within reach of home. */
	private static @Nullable LivingEntity nearest(ServerLevel level, Mob man) {
		LivingEntity best = null;
		double bestD = FIGHT_RANGE * FIGHT_RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, man.getBoundingBox().inflate(FIGHT_RANGE), e -> e != man && fair(level, man, e))) {
			double d = man.distanceToSqr(e);
			if (d < bestD && man.hasLineOfSight(e)) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	// ---------------------------------------------------------------- trust

	/** Adds {@code change} to {@code player}'s trust, and says so through a survivor near when it crosses a line. */
	static void earn(ServerLevel level, ServerPlayer player, int change, @Nullable LivingEntity witness) {
		boolean maw = MawHoldouts.in(level);
		if (maw && change > 0 && MawHoldouts.warriorborn(player)) {
			// (the Maw's holdouts and a Warrior-born) earned at half the rate: their dead are its people
			change = change / 2 + (change % 2 == 1 && level.getRandom().nextBoolean() ? 1 : 0);
		}
		AttachmentType<Integer> type = maw ? MawHoldouts.TRUST : TRUST;
		int before = player.getAttachedOrElse(type, 0);
		int after = Mth.clamp(before + change, FLOOR, TRUSTED * 4);
		player.setAttached(type, after);
		if (before < TRUSTED && after >= TRUSTED) {
			// cousins: trusted fully by one lot of holdouts, the other starts you halfway (never over a mark)
			AttachmentType<Integer> other = maw ? TRUST : MawHoldouts.TRUST;
			int theirs = player.getAttachedOrElse(other, 0);
			if (theirs >= 0 && theirs < TRUSTED / 2) {
				player.setAttached(other, TRUSTED / 2);
			}
		}
		if (witness == null) {
			return;
		}
		if (before < TRUSTED && after >= TRUSTED) {
			say(level, player, witness, "trusted");
		} else if (before >= 0 && after < 0) {
			say(level, player, witness, "marked");
		} else if (maw && before < FutureSurvivorMachines.ARMS && after >= FutureSurvivorMachines.ARMS) {
			// trusted with their lives: their walker is yours to take out
			say(level, player, witness, "walker");
		}
	}

	/** Something died in the future: credit for the player who killed it near a survivor; a survivor's death is held against its killer. */
	private static void died(ServerLevel level, LivingEntity dead, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer player) || player.isCreative()) {
			return;
		}
		// (not is(dead): that wants it alive, and it's already dead here)
		if (tagged(dead) || FutureOmenPilots.pilot(dead)) {
			if (tagged(dead)) {
				MEN.remove(dead);
				NEXT_BLOW.remove(dead.getUUID());
			}
			FutureCrews.Crew lost = FutureCrews.of(dead);
			Mob witness = nearestOf(level, dead.position(), dead, lost);
			FutureCrews.earn(level, player, lost == null ? FutureCrews.Crew.HOLDOUT : lost, KILLED, witness);
			alert(level, dead, player);
			// (the crews: one of their enemies' people down, where they saw it, is help)
			for (FutureCrews.Crew rival : FutureCrews.Crew.values()) {
				if (rival.people() && FutureCrews.hostile(rival, lost)) {
					Mob seen = nearestOf(level, dead.position(), dead, rival);
					if (seen != null) {
						boolean helped = dead instanceof Mob dm && dm.getTarget() == seen || seen.getTarget() == dead;
						FutureCrews.earn(level, player, rival, FutureCrews.RIVAL_KILL + (helped ? HELP_BONUS : 0), seen);
					}
				}
			}
			return;
		}
		int worth = dead instanceof Zombie ? DEAD_KILL : FutureAndroids.is(dead) ? ANDROID_KILL
			: dead instanceof FutureMech && !(dead instanceof FutureRig) ? MECH_KILL : FutureTroopers.is(dead) ? TROOPER_KILL : 0;
		if (worth == 0) {
			return;
		}
		Mob witness = nearestSurvivor(level, dead.position(), null);
		if (witness == null) {
			return;
		}
		// helping them: it was fighting one of them, or one of them was fighting it
		boolean helped = dead instanceof Mob m && is(m.getTarget());
		if (!helped) {
			for (Mob s : level.getEntitiesOfClass(Mob.class, dead.getBoundingBox().inflate(WITNESS), FutureSurvivors::is)) {
				if (s.getTarget() == dead) {
					helped = true;
					break;
				}
			}
		}
		FutureCrews.Crew crew = FutureCrews.of(witness);
		FutureCrews.earn(level, player, crew == null ? FutureCrews.Crew.HOLDOUT : crew, worth + (helped ? HELP_BONUS : 0), witness);
	}

	/** The nearest of {@code crew}'s survivors within {@link #WITNESS} of {@code at}, other than {@code not}. */
	private static @Nullable Mob nearestOf(ServerLevel level, Vec3 at, @Nullable Entity not, FutureCrews.@Nullable Crew crew) {
		Mob best = null;
		double bestD = WITNESS * WITNESS;
		for (Mob s : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at, at).inflate(WITNESS),
			e -> e != not && is(e) && FutureCrews.of(e) == crew)) {
			double d = s.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	/** The nearest survivor (or pilot) within {@link #WITNESS} of {@code at}, other than {@code not}. */
	private static @Nullable Mob nearestSurvivor(ServerLevel level, Vec3 at, @Nullable Entity not) {
		Mob best = null;
		double bestD = WITNESS * WITNESS;
		for (Mob s : level.getEntitiesOfClass(Mob.class, new net.minecraft.world.phys.AABB(at, at).inflate(WITNESS), e -> e != not && is(e))) {
			double d = s.distanceToSqr(at);
			if (d < bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	/** A survivor was hurt by {@code by}: a player loses trust and is fought a while; the survivors near turn on whoever it was. */
	private static void hurt(ServerLevel level, LivingEntity victim, LivingEntity by) {
		if (is(by)) {
			return;
		}
		if (by instanceof ServerPlayer player) {
			if (player.isCreative() || player.isSpectator()) {
				return;
			}
			FutureCrews.Crew crew = FutureCrews.of(victim);
			FutureCrews.earn(level, player, crew == null ? FutureCrews.Crew.HOLDOUT : crew, HURT, victim);
		}
		alert(level, victim, by);
	}

	/** Every survivor near {@code victim} turns on {@code by} (a player: for {@link #GRUDGE} ticks). */
	private static void alert(ServerLevel level, LivingEntity victim, LivingEntity by) {
		FutureCrews.Crew crew = FutureCrews.of(victim);
		for (Mob m : level.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(FIGHT_RANGE), m -> tagged(m) && FutureCrews.of(m) == crew)) {
			if (by instanceof Player) {
				GRUDGES.computeIfAbsent(m.getUUID(), k -> new HashMap<>()).put(by.getUUID(), level.getGameTime() + GRUDGE);
			}
			m.setTarget(by);
		}
	}

	// ---------------------------------------------------------------- talk

	/**
	 * Called from MCA's "Talk about work" (through Kingdoms and {@link ZFighterNpcs#talk}), or a right-click on a plain
	 * one: a marked player is told to go; a stranger gets a wary word and what it would take; the trusted are asked what
	 * they want, the trade among it.
	 */
	public static boolean talk(ServerPlayer player, LivingEntity survivor) {
		if (!survivor.isAlive() || survivor.level() != player.level() || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		if (markedBy(player, survivor)) {
			say(level, player, survivor, "marked");
			return true;
		}
		// (the rooftop crews expect a stranger to know the city, till told they're from the past: FutureStrangers)
		FutureCrews.Crew crew = FutureStrangers.crew(level, survivor);
		if (!trustedBy(player, survivor) && !FutureCampLife.owes(player, survivor)) {
			Component wary = line(level, survivor, MawHoldouts.in(level) && MawHoldouts.warriorborn(player) ? "wary_warrior" : "wary");
			List<ZFighterNpcs.Option> guarded = new ArrayList<>();
			if (crew != null) {
				// (they'll answer a question, short and guarded, and hear you out; trade and work wait for trust)
				guarded.add(ZFighterNpcs.Option.of("talk.jaymospowers.survivor.option.place", true,
					() -> FutureStrangers.answer(level, player, survivor, crew, false, "place")));
				FutureStrangers.options(level, player, survivor, crew, false, guarded);
			}
			ZFighterNpcs.ask(player, survivor, wary, guarded);
			return true;
		}
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.survivor.option.trade", true, () -> FutureSurvivorMachines.trade(player, survivor)));
		options.add(ZFighterNpcs.Option.of("talk.jaymospowers.survivor.option.place", true, crew != null
			? () -> FutureStrangers.answer(level, player, survivor, crew, true, "place")
			: () -> ZFighterNpcs.ask(player, survivor, line(level, survivor, "place"), List.of())));
		// (the rooftops) a camp's leader has work; a crew that trusts you enough takes you in
		FutureCampLife.options(level, player, survivor, options);
		Component greet = line(level, survivor, "greet");
		if (crew != null) {
			FutureStrangers.options(level, player, survivor, crew, true, options);
			greet = FutureStrangers.greeting(level, player, survivor, crew, greet);
		}
		ZFighterNpcs.ask(player, survivor, greet, options);
		return true;
	}

	/** One of the wordings of a survivor's line. */
	static Component line(ServerLevel level, String key) {
		String who = MawHoldouts.in(level) ? "maw_holdout" : "survivor";
		return Component.translatable("talk.jaymospowers." + who + "." + key + "." + (1 + level.getRandom().nextInt(LINES)));
	}

	/** One of the wordings of {@code speaker}'s crew's line (the militia and raiders have their own; the holdouts the old). */
	static Component line(ServerLevel level, LivingEntity speaker, String key) {
		FutureCrews.Crew crew = FutureCrews.of(speaker);
		if (MawHoldouts.in(level) || crew == null || crew == FutureCrews.Crew.HOLDOUT || "wary_warrior".equals(key) || "walker".equals(key)) {
			return line(level, key);
		}
		return Component.translatable("talk.jaymospowers." + crew.id + "." + key + "." + (1 + level.getRandom().nextInt(LINES)));
	}

	/** {@code survivor} says one of its {@code key} lines to {@code player}. */
	static void say(ServerLevel level, ServerPlayer player, LivingEntity survivor, String key) {
		Component words = line(level, survivor, key);
		// (a bubble over them with Kingdoms, never chat)
		com.jaymospowers.core.InWorld.say(survivor, words, 0xFFFFFF, 8.0, Component.translatable("talk.jaymospowers.zfighter.says", survivor.getDisplayName(), words));
	}
}
