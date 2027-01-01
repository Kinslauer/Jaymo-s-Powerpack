package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.stealth.StealthTiers;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundStopSoundPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A camp sounds the alarm. Andy, after watching a barbarian camp being cut down while the rest of it went about its day:
 * "if anyone in the area is attacked they should run back and alert the camp with a horn. then everyone is on alert and
 * patrols and defends until safe."
 * <ul>
 * <li><b>The runner.</b> When one of a camp's people (a barbarian, goblin or orc camp's: raiders, chief, casters and
 * builders, folk or MCA villagers) is struck within {@link #area} of its fire by someone not of the camp, the one struck
 * (or, if it fell, the nearest of its own who saw) drops the fight and runs for the fire, crying out as it goes.</li>
 * <li><b>The horn.</b> At the fire (within {@link #HORN_AT}), or after {@link #RUN_TICKS} wherever it got to, it raises
 * a goat horn and blows the call, long and in layers ({@link CampCalls}), stood where it is. One or two others in the camp
 * answer from where they stand. Cut down the blower and the call breaks off, but the camp is roused. If the one struck was
 * at the fire already, the horn goes at once. If the runner is cut down on the way, the next one of the camp struck runs instead.</li>
 * <li><b>The alert.</b> From the horn the whole camp is on alert. Its fighters (and its brave: {@link Temperaments#fearless})
 * go for the nearest foe in the camp's ground: whoever struck any of the camp, and any monster that walks in. With no foe
 * in sight they patrol, each walking to a fresh spot round the fire's ring every {@link #PATROL_EVERY} ticks. The rest
 * (builders, the timid) stop work and keep to the fire ({@link Frights#shelter}).</li>
 * <li><b>Fire.</b> A camp alight fights the flames too: everyone with no foe within {@link #FIRE_CLEAR} leaves the patrol or
 * the shelter and puts out the nearest fire on the camp's ground ({@link Firefighting#fight}), and goes back to the alert
 * once it's out.</li>
 * <li><b>Standing down.</b> Once no foe has been on the camp's ground for {@link #CALM_TICKS} (and the alert has run
 * {@link #MIN_ALERT}), someone says so, the patrols end and the camp goes back to its day. (Andy's stealth pick h2: three
 * minutes quiet, five at the least; meanwhile the fighters carry lights at night and two hold the palisade on the side the
 * last foe was.) A member who spots someone where they shouldn't be, or finds one of its own dead, blows the horn at once
 * ({@link #raise}).</li>
 * </ul>
 * Fights inside a camp (its own people, an orc camp's brawls: {@link Brutality}) never sound it. Illager camps and pirate
 * coves keep their own ways ({@link Illagers}, {@link Pirates}). Nothing here is saved: a restart ends an alert.
 */
public final class CampAlarm {
	/** The camp's ground: this far past its palisade (or a grown greenskin camp's outer wall), blocks. */
	static final int AREA_MARGIN = 24;
	/** The runner blows the horn within this of the fire (blocks); gives up running and blows it where it is after this (ticks). */
	static final double HORN_AT = 7.0;
	static final long RUN_TICKS = 20L * 20;
	/** If the one struck is down, the nearest of its own within this (blocks) runs instead. */
	static final double WITNESS = 24.0;
	/** Paces: the runner, a defender going for a foe, a patrol (villager walk speeds; folk navigation speeds are the second of each). */
	static final float RUN_SPEED = 1.0F, DEFEND_SPEED = 0.9F, PATROL_SPEED = 0.55F;
	static final double FOLK_RUN = 1.3, FOLK_DEFEND = 1.2, FOLK_PATROL = 0.8;
	/** The alert: it stands down once no foe has been on the ground this long, and never before it has lasted this long (ticks). */
	static final long CALM_TICKS = 20L * 180, MIN_ALERT = 20L * 300;
	/** (Andy's stealth pick h2) This many fighters hold the palisade on the side the last foe was, with no foe in sight. */
	static final int HOLDERS = 2;
	/** (Andy's stealth pick h2) At night on alert, fighters take up lights this often (ticks). */
	static final long LIGHTS_EVERY = 40L;
	/** A patroller picks a fresh spot this often (ticks); patrol spots lie this far from the fire (fractions of the palisade). */
	static final long PATROL_EVERY = 20L * 8;
	static final double PATROL_NEAR = 0.6, PATROL_FAR = 1.3;
	/** With a foe this near (blocks), or nearer than the fire is, one of the camp sees to the foe and not the fire. */
	static final double FIRE_CLEAR = 12.0;
	/** How often the camps on alert are kept (ticks). */
	static final int STEP_EVERY = 5;
	/** Lines each (lang {@code talk.jaymoskingdoms.camp_alarm.<key>.<n>}). */
	static final int RUN_LINES = 6, HORN_LINES = 6, CALM_LINES = 5;

	/** When others in the camp take the call up (share of its length), if they aren't this near a foe (blocks). */
	static final double[] ANSWER_AT = {0.3, 0.55};
	static final double ANSWER_CLEAR = 10.0;
	/** The least room between those sounding (blocks), so the answers come from elsewhere in the camp. */
	static final double ANSWER_APART = 8.0;
	/** With no player this near, a horn goes back down (its holder may be about to unload, and mustn't be saved without what it held). */
	static final double HORN_SEEN = 96.0;

	/** A camp's alarm: who's running with it (null once the horn's blown), who's struck the camp, when it went up. */
	private static final class Alarm {
		final int camp;
		@Nullable UUID runner;
		long runFrom;
		/** When the horn was blown (-1: not yet). */
		long sounded = -1L;
		long lastFoe;
		/** (Andy's stealth pick h2) Where a foe was last on the camp's ground. */
		@Nullable Vec3 lastAt;
		final Set<UUID> foes = new HashSet<>();
		/** When others in the camp take the call up (soonest first), at the horn's own pitch so they agree. */
		final List<Long> answers = new ArrayList<>();
		float pitch = 1.0F;

		Alarm(int camp) {
			this.camp = camp;
		}
	}

	private static final Map<Integer, Alarm> ALARMS = new HashMap<>();
	/** Patrollers: when each next picks a spot. */
	private static final Map<Mob, Long> PATROL_NEXT = new WeakHashMap<>();
	/** Who's holding a horn up: what their hand held before, until when, whose camp, and the alarm they blow (null: only an answer). */
	private static final Map<Mob, Held> HORNS = new WeakHashMap<>();

	private record Held(ItemStack before, long until, int camp, @Nullable CampCalls alarm) {
	}

	private CampAlarm() {
	}

	static void register() {
		CampCalls.register();
		ServerLivingEntityEvents.AFTER_DAMAGE.register(CampAlarm::struck);
		ServerTickEvents.END_SERVER_TICK.register(CampAlarm::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Mob m : new ArrayList<>(HORNS.keySet())) {
				lowerHorn(m);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ALARMS.clear();
			PATROL_NEXT.clear();
			HORNS.clear();
		});
	}

	/** {@code camp} is on alert just now (the horn has gone). */
	public static boolean alert(int camp) {
		Alarm a = ALARMS.get(camp);
		return a != null && a.sounded >= 0L;
	}

	// ---- who belongs ----------------------------------------------------------------------------------------------------

	/** The camp {@code e} belongs to, if it's one whose people sound the horn (a barbarian, goblin or orc camp), else null. */
	private static @Nullable Faction campOf(MinecraftServer server, LivingEntity e) {
		if (!(e instanceof Worker w) || w.factionId() < 0) {
			return null;
		}
		boolean ours = e instanceof Folk folk ? Barbarians.isBarbarian(folk) || Greenskins.isRole(folk.role()) : Barbarians.isCampVillager(e);
		if (!ours) {
			return null;
		}
		Faction f = Factions.get(server, w.factionId());
		if (f == null || f.fallen() || f.type() != FactionType.BARBARIAN) {
			return null;
		}
		String kind = Camps.kind(server, f.id());
		return Camps.BARBARIAN.equals(kind) || GoblinVillages.KIND.equals(kind) || OrcCamps.KIND.equals(kind) ? f : null;
	}

	private static boolean member(LivingEntity e, int camp) {
		return e instanceof Worker w && w.factionId() == camp && e.isAlive() && !e.isBaby() && !Downed.isDowned(e)
			&& e.level().getServer() != null && campOf(e.level().getServer(), e) != null;
	}

	/** It fights for the camp: a raider, the chief, a greenskin fighter, a caster, or one of the brave. */
	private static boolean fighter(LivingEntity e) {
		if (e instanceof Folk folk) {
			return folk.combatant() || Temperaments.fearless(e);
		}
		return e instanceof Worker w && Barbarians.villagerRole(w.role()) || Casters.campCaster(e) || Temperaments.fearless(e);
	}

	/** The camp's fire. */
	private static BlockPos fire(MinecraftServer server, Faction camp) {
		Camps.CampData data = Camps.data(server, camp.id());
		return data != null ? data.center() : camp.seat();
	}

	/** Its palisade's (or grown outer wall's) radius. */
	private static int wall(MinecraftServer server, Faction camp) {
		// (a camp on the open builds' layout: its square's walls, CampLayouts)
		return Hordes.greenskin(server, camp.id()) ? Math.max(CampBuildings.PALISADE_RADIUS, Hordes.radius(server, camp.id())) : CampLayouts.ring(server, camp.id());
	}

	/** How far the camp's ground reaches from its fire (blocks). */
	static int area(MinecraftServer server, Faction camp) {
		return wall(server, camp) + AREA_MARGIN;
	}

	private static double flat(Vec3 a, BlockPos b) {
		double dx = a.x - (b.getX() + 0.5), dz = a.z - (b.getZ() + 0.5);
		return Math.sqrt(dx * dx + dz * dz);
	}

	/** {@code m} has a horn to its lips just now: nothing else is to put anything in its hands. */
	public static boolean blowing(Mob m) {
		return HORNS.containsKey(m);
	}

	/** {@code e} lives with camp {@code camp} without being one of its people: its ogres and Bogre, a sellsword or creature it keeps. */
	private static boolean lodger(LivingEntity e, int camp) {
		return CampBeasts.hiredCamp(e) == camp || OgreHolds.livesIn(e, camp);
	}

	// ---- struck -----------------------------------------------------------------------------------------------------------

	private static void struck(LivingEntity victim, DamageSource source, float baseDamage, float damage, boolean blocked) {
		if (!(victim.level() instanceof ServerLevel level) || !(source.getEntity() instanceof LivingEntity attacker) || attacker == victim) {
			return;
		}
		MinecraftServer server = level.getServer();
		Faction camp = campOf(server, victim);
		if (camp == null || level != Factions.level(server) || attacker instanceof Worker w && w.factionId() == camp.id()
			|| lodger(attacker, camp.id())) {
			// (not a camp that sounds the horn; or one of its own, its ogres and creatures among them: a brawl, a stray blow)
			return;
		}
		if (CaptiveConduct.heldBy(attacker, camp.id())) {
			// (its own captive lashing out: the one captor who saw deals with it, not the whole camp, CaptiveConduct)
			return;
		}
		BlockPos fire = fire(server, camp);
		if (flat(victim.position(), fire) > area(server, camp)) {
			return;
		}
		long now = level.getGameTime();
		Alarm a = ALARMS.computeIfAbsent(camp.id(), Alarm::new);
		a.foes.add(attacker.getUUID());
		a.lastFoe = now;
		a.lastAt = attacker.position();
		if (a.sounded >= 0L || a.runner != null && level.getEntity(a.runner) instanceof LivingEntity r && member(r, camp.id())) {
			// (the horn's gone already, or someone's running with it)
			return;
		}
		LivingEntity runner = member(victim, camp.id()) ? victim : witness(level, victim, camp.id());
		if (runner == null) {
			if (a.runner == null) {
				ALARMS.remove(camp.id());
			}
			return;
		}
		a.runner = runner.getUUID();
		a.runFrom = now;
		if (flat(runner.position(), fire) <= HORN_AT) {
			sound(level, camp, a, (Mob)runner, now);
			return;
		}
		Speech.say(level, runner, Component.translatable("talk.jaymoskingdoms.camp_alarm.run." + level.getRandom().nextInt(RUN_LINES)), Speech.RED, 32.0);
	}

	/**
	 * (Andy's stealth picks h1, b2) {@code member} of a camp that sounds the horn has spotted {@code foe} where they shouldn't
	 * be (or found one of its own dead, {@code foe} null): it blows the horn at once, not only on a strike. Nothing if it isn't
	 * one of such a camp's, or the horn has gone already.
	 */
	public static void raise(ServerLevel level, Mob member, @Nullable LivingEntity foe) {
		MinecraftServer server = level.getServer();
		Faction camp = campOf(server, member);
		if (camp == null || level != Factions.level(server) || !member(member, camp.id()) || foe != null && CaptiveConduct.heldBy(foe, camp.id())) {
			// (its own captive, seen in the camp they're chained in, is no one to blow the horn for)
			return;
		}
		long now = level.getGameTime();
		Alarm a = ALARMS.computeIfAbsent(camp.id(), Alarm::new);
		a.lastFoe = now;
		if (foe != null) {
			a.foes.add(foe.getUUID());
			a.lastAt = foe.position();
		}
		if (a.sounded < 0L) {
			sound(level, camp, a, member, now);
		}
	}

	/**
	 * (Andy, 2026-12-18) {@code who} was taken captive by {@code camp}: whatever they did to it before, they're no foe of its
	 * alert now (its own captive's misdeeds are {@link CaptiveConduct}'s).
	 */
	static void pardon(int camp, UUID who) {
		Alarm a = ALARMS.get(camp);
		if (a != null) {
			a.foes.remove(who);
		}
	}

	/** The camp {@code e} belongs to, if it's one that sounds the horn; else null. */
	public static @Nullable Faction camp(LivingEntity e) {
		return e.level().getServer() == null ? null : campOf(e.level().getServer(), e);
	}

	/** Whether {@code e} is on {@code camp}'s ground (within {@link #area} of its fire). */
	public static boolean onGround(MinecraftServer server, Faction camp, LivingEntity e) {
		return flat(e.position(), fire(server, camp)) <= area(server, camp);
	}

	/** The nearest of the camp's own to {@code victim}, standing and in sight of it. */
	private static @Nullable LivingEntity witness(ServerLevel level, LivingEntity victim, int camp) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, victim.getBoundingBox().inflate(WITNESS), m -> m != victim && member(m, camp) && m.hasLineOfSight(victim))) {
			double d = m.distanceToSqr(victim);
			if (d < bestD) {
				bestD = d;
				best = m;
			}
		}
		return best;
	}

	// ---- the horn ---------------------------------------------------------------------------------------------------------

	private static void sound(ServerLevel level, Faction camp, Alarm a, Mob blower, long now) {
		a.runner = null;
		a.sounded = now;
		a.lastFoe = now;
		a.pitch = 0.96F + level.getRandom().nextFloat() * 0.08F;
		CampCalls call = calls(level.getServer(), camp);
		// (one or two others take it up from where they stand: {@link #answer})
		int answers = 1 + level.getRandom().nextInt(ANSWER_AT.length);
		for (int i = 0; i < answers; i++) {
			a.answers.add(now + (long)(call.alarmTicks * ANSWER_AT[i]));
		}
		raiseHorn(blower, now + call.alarmTicks, a.camp, call);
		level.playSound(null, blower.getX(), blower.getY(), blower.getZ(), call.alarm, SoundSource.NEUTRAL, call.volume(), a.pitch);
		Speech.say(level, blower, Component.translatable("talk.jaymoskingdoms.camp_alarm.horn." + level.getRandom().nextInt(HORN_LINES)), Speech.RED, 48.0);
	}

	/** The calls {@code camp}'s people sound. */
	private static CampCalls calls(MinecraftServer server, Faction camp) {
		CampCalls call = CampCalls.of(Camps.kind(server, camp.id()));
		return call == null ? CampCalls.BARBARIAN : call;
	}

	/** An answer that's due: one of the camp's own, clear of the foes and well apart from whoever is sounding, takes the call up. */
	private static void answer(ServerLevel level, Faction camp, Alarm a, List<Mob> people, List<LivingEntity> foes, long now) {
		if (a.answers.isEmpty() || a.answers.getFirst() > now) {
			return;
		}
		a.answers.removeFirst();
		Mob best = null;
		double bestD = ANSWER_APART * ANSWER_APART;
		for (Mob m : people) {
			if (HORNS.containsKey(m)) {
				continue;
			}
			LivingEntity foe = nearest(m, foes);
			if (foe != null && foe.distanceToSqr(m) < ANSWER_CLEAR * ANSWER_CLEAR) {
				continue;
			}
			// (the farthest from everyone with a horn up)
			double d = Double.MAX_VALUE;
			for (Map.Entry<Mob, Held> horn : HORNS.entrySet()) {
				if (horn.getValue().camp() == a.camp) {
					d = Math.min(d, horn.getKey().distanceToSqr(m));
				}
			}
			if (d > bestD) {
				bestD = d;
				best = m;
			}
		}
		if (best == null) {
			return;
		}
		CampCalls call = calls(level.getServer(), camp);
		raiseHorn(best, now + call.answerTicks, a.camp, null);
		level.playSound(null, best.getX(), best.getY(), best.getZ(), call.answer, SoundSource.NEUTRAL, call.volume(), a.pitch);
	}

	/**
	 * {@code m} raises a goat horn to its lips, until {@code until} (whatever its hand held goes back then), stood where it is.
	 * {@code alarm}: the call it blows, if it's the alarm itself.
	 */
	private static void raiseHorn(Mob m, long until, int camp, @Nullable CampCalls alarm) {
		if (!HORNS.containsKey(m)) {
			HORNS.put(m, new Held(m.getMainHandItem().copy(), until, camp, alarm));
			m.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.GOAT_HORN));
			m.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		}
		m.startUsingItem(InteractionHand.MAIN_HAND);
	}

	/** Whoever has a horn up keeps blowing it where they stand; cut down, their call stops with them (the camp is roused all the same). */
	private static void horns(ServerLevel level, long now) {
		List<Mob> done = new ArrayList<>();
		HORNS.forEach((m, held) -> {
			if (held.until() <= now) {
				done.add(m);
			} else if (!m.isAlive() || Downed.isDowned(m)) {
				done.add(m);
				if (held.alarm() != null) {
					cut(level, m, held.alarm());
					Alarm a = ALARMS.get(held.camp());
					if (a != null) {
						// (those already answering carry on; no one else takes it up)
						a.answers.clear();
					}
				}
			} else if (!level.hasNearbyAlivePlayer(m.getX(), m.getY(), m.getZ(), HORN_SEEN)) {
				done.add(m);
			} else {
				Comrades.stand(m);
				m.getNavigation().stop();
				if (!m.isUsingItem()) {
					// (a goat horn's own breath is shorter than an orc's)
					m.startUsingItem(InteractionHand.MAIN_HAND);
				}
			}
		});
		done.forEach(CampAlarm::lowerHorn);
	}

	/** {@code blower}'s alarm breaks off for everyone who could hear it. */
	private static void cut(ServerLevel level, Mob blower, CampCalls call) {
		ClientboundStopSoundPacket packet = new ClientboundStopSoundPacket(call.alarmId, SoundSource.NEUTRAL);
		// (a little past its reach: they may have walked since it began)
		double far = call.reach + 32.0;
		for (ServerPlayer p : level.players()) {
			if (p.distanceToSqr(blower) <= far * far) {
				p.connection.send(packet);
			}
		}
	}

	private static void lowerHorn(Mob m) {
		Held held = HORNS.remove(m);
		if (held == null) {
			return;
		}
		m.stopUsingItem();
		if (m.getMainHandItem().is(Items.GOAT_HORN)) {
			m.setItemSlot(EquipmentSlot.MAINHAND, held.before());
		}
	}

	// ---- the alert --------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % STEP_EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		horns(level, now);
		if (ALARMS.isEmpty()) {
			return;
		}
		for (Alarm a : new ArrayList<>(ALARMS.values())) {
			Faction camp = Factions.get(server, a.camp);
			if (camp == null || camp.fallen()) {
				ALARMS.remove(a.camp);
				continue;
			}
			if (a.sounded < 0L) {
				run(level, camp, a, now);
			} else {
				keep(level, camp, a, now);
			}
		}
	}

	/** The runner makes for the fire, and blows the horn when it's there (or has run long enough). */
	private static void run(ServerLevel level, Faction camp, Alarm a, long now) {
		Mob runner = a.runner != null && level.getEntity(a.runner) instanceof Mob m && member(m, camp.id()) ? m : null;
		if (runner == null) {
			// (cut down on the way: the next one struck runs instead)
			ALARMS.remove(a.camp);
			return;
		}
		BlockPos fire = fire(level.getServer(), camp);
		if (flat(runner.position(), fire) <= HORN_AT || now - a.runFrom >= RUN_TICKS) {
			sound(level, camp, a, runner, now);
			return;
		}
		// (no stopping to fight, nor to panic: it runs for the fire)
		Comrades.stand(runner);
		if (runner instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.HURT_BY);
			v.getBrain().eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
			BehaviorUtils.setWalkAndLookTargetMemories(v, fire, RUN_SPEED, 2);
		} else {
			runner.getNavigation().moveTo(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, FOLK_RUN);
		}
	}

	/** The camp on alert: fighters go for the foes on its ground or patrol, the rest keep to the fire; it stands down once it's safe. */
	private static void keep(ServerLevel level, Faction camp, Alarm a, long now) {
		MinecraftServer server = level.getServer();
		BlockPos fire = fire(server, camp);
		int area = area(server, camp);
		AABB ground = new AABB(fire).inflate(area, 16.0, area);
		List<LivingEntity> foes = level.getEntitiesOfClass(LivingEntity.class, ground, e -> e.isAlive() && !Downed.isDowned(e)
			&& flat(e.position(), fire) <= area && foe(e, a, camp.id()));
		if (!foes.isEmpty()) {
			a.lastFoe = now;
			a.lastAt = foes.get(0).position();
		}
		List<Mob> people = level.getEntitiesOfClass(Mob.class, ground.inflate(16.0, 0.0, 16.0), m -> member(m, camp.id()));
		answer(level, camp, a, people, foes, now);
		String kind = Camps.kind(server, camp.id());
		if (GoblinVillages.KIND.equals(kind) && (!foes.isEmpty() || now - a.lastFoe <= CampRacket.LINGER)) {
			// (a goblin village keeps its racket up for as long as there's a fight, and a little after)
			CampRacket.keep(level, camp.id(), people, foes, now);
		}
		// (Andy's stealth picks d1, d2) the world tier of the players about keeps it on alert longer
		double sharp = StealthTiers.sharpest(level, Vec3.atCenterOf(fire));
		if (foes.isEmpty() && now - a.lastFoe >= CALM_TICKS * sharp && now - a.sounded >= MIN_ALERT * sharp) {
			standDown(level, a, people);
			return;
		}
		int wall = wall(server, camp);
		// (Andy's stealth pick h2) more lights at night, and the palisade held on the side the foe was last
		boolean lights = level.isDarkOutside() && now % LIGHTS_EVERY < STEP_EVERY;
		List<Mob> holders = foes.isEmpty() ? holders(people, fire, wall, a) : List.of();
		List<Mob> drummers = new ArrayList<>();
		List<BlockPos> burning = Firefighting.burning(fire, area);
		for (Mob m : people) {
			if (HORNS.containsKey(m)) {
				continue;
			}
			if (Drummers.is(m)) {
				// (an orc camp's drummers pound its war drums for as long as it's on alert, and fight only who comes at them)
				drummers.add(m);
				continue;
			}
			if (lights && fighter(m) && m instanceof PathfinderMob pm) {
				NightLights.lightUp(level, pm);
			}
			BlockPos blaze = blaze(m, burning, foes);
			if (blaze != null) {
				PATROL_NEXT.remove(m);
				// (one still running for shelter isn't sent there again: they turn to the fire in a moment)
				if (!Frights.afraid(m.getUUID()) && (now + m.getId()) % Firefighting.EVERY < STEP_EVERY) {
					Firefighting.fight(level, m, blaze, now);
				}
				continue;
			}
			if (holders.contains(m)) {
				hold(m, fire, wall, a);
				continue;
			}
			if (!fighter(m)) {
				// (to the fire, and keep there)
				if (m instanceof Villager v) {
					Frights.shelter(level, v, fire, now + STEP_EVERY * 4L);
				} else if (m.distanceToSqr(Vec3.atCenterOf(fire)) > HORN_AT * HORN_AT) {
					m.getNavigation().moveTo(fire.getX() + 0.5, fire.getY(), fire.getZ() + 0.5, FOLK_RUN);
				}
				continue;
			}
			LivingEntity foe = nearest(m, foes);
			if (foe != null) {
				PATROL_NEXT.remove(m);
				Comrades.aim(m, foe);
				if (m instanceof Villager v) {
					BehaviorUtils.setWalkAndLookTargetMemories(v, foe, DEFEND_SPEED, 1);
				} else if (m.getNavigation().isDone()) {
					m.getNavigation().moveTo(foe, FOLK_DEFEND);
				}
				continue;
			}
			patrol(level, m, fire, wall, now);
		}
		if (!drummers.isEmpty()) {
			Drummers.camp(level, camp, fire, drummers, foes, calls(server, camp).reach, now);
		}
	}

	/** A foe on the camp's ground (never its captive): whoever struck it, or a monster that isn't the camp's own (its folk, its ogres, a sellsword or creature it keeps) or its captive. */
	private static boolean foe(LivingEntity e, Alarm a, int camp) {
		if (CaptiveConduct.heldBy(e, camp)) {
			// (Andy, 2026-12-18: "I am no threat and they still all have a royal rumble") its own captive, in its chains, is never
			// the alert's foe, whatever they did before they were taken; only the one captor out to kill them goes for them
			return false;
		}
		if (a.foes.contains(e.getUUID())) {
			return true;
		}
		if (!(e instanceof Enemy) || e instanceof Worker w && w.factionId() == camp || Captives.bound(e) || lodger(e, camp)) {
			return false;
		}
		return !(e instanceof Folk folk && Barbarians.isBarbarian(folk));
	}

	/** The fire {@code m} should be putting out: the nearest of {@code burning}, unless it's in a fight or a foe is close or nearer. */
	private static @Nullable BlockPos blaze(Mob m, List<BlockPos> burning, List<LivingEntity> foes) {
		if (burning.isEmpty()) {
			return null;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos f : burning) {
			double d = m.distanceToSqr(Vec3.atCenterOf(f));
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		LivingEntity foe = nearest(m, foes);
		if (foe != null && foe.distanceToSqr(m) < Math.max(FIRE_CLEAR * FIRE_CLEAR, bestD)) {
			return null;
		}
		return best;
	}

	private static @Nullable LivingEntity nearest(Mob m, List<LivingEntity> foes) {
		LivingEntity best = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity f : foes) {
			double d = f.distanceToSqr(m);
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		return best;
	}

	/** The palisade point toward where the last foe was: the fire's ring, {@code wall} out. */
	private static @Nullable Vec3 holdAt(BlockPos fire, int wall, Alarm a) {
		if (a.lastAt == null) {
			return null;
		}
		Vec3 centre = Vec3.atBottomCenterOf(fire);
		Vec3 way = a.lastAt.subtract(centre).multiply(1.0, 0.0, 1.0);
		if (way.lengthSqr() < 1.0E-4) {
			return null;
		}
		return centre.add(way.normalize().scale(wall));
	}

	/** The {@link #HOLDERS} fighters nearest the palisade point toward the last foe. */
	private static List<Mob> holders(List<Mob> people, BlockPos fire, int wall, Alarm a) {
		Vec3 at = holdAt(fire, wall, a);
		if (at == null) {
			return List.of();
		}
		List<Mob> fighters = new ArrayList<>();
		for (Mob m : people) {
			if (fighter(m) && !HORNS.containsKey(m) && !Drummers.is(m)) {
				fighters.add(m);
			}
		}
		fighters.sort(java.util.Comparator.comparingDouble(m -> m.distanceToSqr(at)));
		return fighters.subList(0, Math.min(HOLDERS, fighters.size()));
	}

	/** {@code m} holds the palisade toward the last foe: there, stood facing out. */
	private static void hold(Mob m, BlockPos fire, int wall, Alarm a) {
		Vec3 at = holdAt(fire, wall, a);
		if (at == null || !(m.level() instanceof ServerLevel level)) {
			return;
		}
		PATROL_NEXT.remove(m);
		BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(at));
		if (m.blockPosition().distSqr(spot) > 4) {
			if (m instanceof Villager v) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, spot, DEFEND_SPEED, 1);
			} else if (m.getNavigation().isDone()) {
				m.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, FOLK_DEFEND);
			}
			return;
		}
		m.getNavigation().stop();
		Vec3 out = at.add(at.subtract(Vec3.atBottomCenterOf(fire)).normalize().scale(8.0));
		m.getLookControl().setLookAt(out.x, m.getEyeY(), out.z);
	}

	/** {@code m} walks the camp's ring: a fresh spot round the fire every {@link #PATROL_EVERY}. */
	private static void patrol(ServerLevel level, Mob m, BlockPos fire, int wall, long now) {
		Long next = PATROL_NEXT.get(m);
		if (next != null && next > now) {
			return;
		}
		PATROL_NEXT.put(m, now + PATROL_EVERY + level.getRandom().nextInt(40));
		double angle = level.getRandom().nextDouble() * Math.PI * 2.0;
		double r = wall * Mth.lerp(level.getRandom().nextDouble(), PATROL_NEAR, PATROL_FAR);
		int x = fire.getX() + Mth.floor(Math.cos(angle) * r), z = fire.getZ() + Mth.floor(Math.sin(angle) * r);
		BlockPos spot = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, fire.getY(), z));
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, spot, PATROL_SPEED, 2);
		} else if (m instanceof PathfinderMob pm) {
			pm.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, FOLK_PATROL);
		}
	}

	/** It's safe: someone says so, the patrols end, and the camp goes back to its day. */
	private static void standDown(ServerLevel level, Alarm a, List<Mob> people) {
		ALARMS.remove(a.camp);
		Mob speaker = null;
		for (Mob m : people) {
			if (PATROL_NEXT.remove(m) != null && m instanceof Villager v) {
				v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			}
			if (speaker == null && fighter(m)) {
				speaker = m;
			}
		}
		if (speaker != null) {
			Speech.say(level, speaker, Component.translatable("talk.jaymoskingdoms.camp_alarm.calm." + level.getRandom().nextInt(CALM_LINES)), Speech.GOLD, 32.0);
		}
	}
}
