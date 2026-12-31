package com.jaymoskingdoms;

import com.jaymoskingdoms.inhabitants.fts.Fts;
import com.jaymoskingdoms.inhabitants.fts.PlagueOutfit;
import com.jaymoskingdoms.night.undead.BlightSpread;
import com.jaymoskingdoms.night.undead.HollowBlight;
import com.jaymoskingdoms.nightfall.Nightfall;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A plague doctor comes to a sick town (after Andy's Legacy of Iberia pick s2): "When a sickness takes hold in a town (two
 * or more sick villagers, or an infected body left unburned), a plague doctor in the beaked outfit arrives and stays until
 * it's gone: visits the sick, treats you for coin, burns the infected dead, then leaves."
 * <ul>
 * <li><b>The outbreak</b>: each settlement with a player within {@link #CHECK_NEAR} of its seat is looked at every
 * {@link #CHECK_EVERY} ticks (the towns spread over that time): its sick (the Hollow's blight, {@link BlightSpread#sickIn},
 * and the Nightfall's plague, {@link Nightfall#ATROPHY}) and the blighted dead lying unburned on its land
 * ({@link BlightSpread#deadIn}). {@link #SICK_LEAST} sick, or one body, and a doctor is sent for.</li>
 * <li><b>The doctor</b>: a villager (MCA's, with MCA) of no trade in the beaked mask ({@link Fts#PLAGUE_DOCTOR_MASK}) and
 * the plague doctor's coat, leggings and boots ({@link PlagueOutfit#LEATHER}), walking in from the town's edge. One per
 * town. He is never one of the town's people ({@link Visitors#is} counts him as a visitor), never catches the blight
 * ({@link BlightSpread#canCatch}), and the mask keeps the plague out ({@code Nightfall.catches}).</li>
 * <li><b>His rounds</b>: to the nearest sick, beside them for {@link #CURE_TICKS} (they hold still for it), and they're
 * cured by the sickness's own cure ({@link HollowBlight#cure}, the Nightfall's {@link Nightfall#IMMUNITY}); to the
 * nearest infected body, which he sets alight where it lies (Jaymo's Kitchen's corpses, as the bearers burn them:
 * {@link Bearers}); a player's own body is left for them. Sneak and use him, as the town healer, and he offers the
 * healer's services, the full treatment ({@link Healing#treat}) for its price among them ({@link Restoration#offer}).</li>
 * <li><b>Leaving</b>: once nobody has been sick for {@link #CLEAR_TICKS} (a day), or after {@link #STAY_MOST} at most, he
 * walks back out the way he came and is gone once he's there or nobody is near. Gone, killed or lost, another is sent
 * after {@link #RETRY_TICKS} if the town is still (or again) sick.</li>
 * </ul>
 * One saved state per town ({@link #STATE}, on the overworld), dropped when the town falls or is gone. He speaks in
 * bubbles only.
 */
public final class PlagueDoctors {
	// ---- tuning ----
	/** Every town is looked at once in this many ticks (spread over it in {@link #SLOTS} slots), when a player is this near its seat. */
	static final int CHECK_EVERY = 600, SLOT_TICKS = 20, SLOTS = CHECK_EVERY / SLOT_TICKS;
	static final double CHECK_NEAR = 128.0;
	/** This many sick (or one infected body) is an outbreak. */
	static final int SICK_LEAST = 2;
	/** How far round the seat the plague's sick are counted, and how far from it he goes to work (blocks). */
	static final double TOWN_RANGE = 64.0, WORK_RANGE = 96.0;
	/** He comes in from this far out (and this much more), and goes back there. */
	static final int FROM_MIN = 40, FROM_MORE = 16;
	/** He stays until nobody has been sick for this long (a day), and never longer than this (three days). */
	static final long CLEAR_TICKS = 24000L, STAY_MOST = 24000L * 3;
	/** Unseen this long while a player is near the town, he's taken for lost; another comes this long after one is lost or killed. */
	static final long LOST_TICKS = 20L * 120, RETRY_TICKS = 24000L;
	/** His think, for each doctor loaded (ticks). */
	static final int STEP_EVERY = 20;
	/** Beside the sick: this near (blocks), for this long (ticks) to cure them; they're held still within {@link #HOLD_NEAR}. */
	static final double CURE_NEAR = 2.5, HOLD_NEAR = 4.0, BURN_NEAR = 2.5;
	static final int CURE_TICKS = 100;
	/** How long the Nightfall's cure he gives lasts (ticks). */
	static final int IMMUNITY_TICKS = 20 * 60 * 5;
	/** A body he sets alight burns this long (seconds: the bearers' {@code BURN_SECONDS}). */
	static final float BURN_SECONDS = 8.0F;
	/** One errand is given up after this long (ticks), and that one left alone for this long. */
	static final long JOB_TICKS = 20L * 60, SKIP_TICKS = 20L * 60;
	/** With nobody to see to: a look for someone this often (ticks), and a stroll round the seat this far (blocks), lingering this long. */
	static final long LOOK_TICKS = 100L, LINGER_TICKS = 20L * 20;
	static final int STROLL = 12;
	/** Walking pace (a villager's), a little quicker to the sick and the dead. */
	static final float WALK = 0.5F, HURRY = 0.6F;
	/** Leaving: gone at the edge he came from, or once no player is this near; after this long on the way, once none is {@link #NEAR}. */
	static final double UNSEEN = 40.0, NEAR = 16.0;
	static final long LEAVING_TICKS = 2400L;
	/** Lines for each thing he says ({@code speech.jaymoskingdoms.plague_doctor.<kind>.<n>}), heard this far; an idle line this often. */
	static final int LINES = 3;
	static final double SPEECH_RANGE = 12.0;
	static final float IDLE_SAY = 0.05F;
	static final int COLOUR = Speech.WHITE;

	/** On a plague doctor: the id of the town he was sent to. Saved. */
	public static final AttachmentType<Integer> DOCTOR = AttachmentRegistry.create(JaymosKingdoms.id("plague_doctor"),
		builder -> builder.persistent(Codec.INT));

	/**
	 * A town's outbreak: its doctor's uuid ("" while none is on his way), where he came in from, when he was sent, when the
	 * town was last seen sick, when he was last seen loaded, whether he's leaving, and when another may be sent.
	 */
	record Outbreak(String doctor, BlockPos from, long since, long lastSick, long seen, boolean leaving, long next) {
		static final Codec<Outbreak> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("doctor").forGetter(Outbreak::doctor),
			BlockPos.CODEC.fieldOf("from").forGetter(Outbreak::from),
			Codec.LONG.fieldOf("since").forGetter(Outbreak::since),
			Codec.LONG.fieldOf("lastSick").forGetter(Outbreak::lastSick),
			Codec.LONG.optionalFieldOf("seen", 0L).forGetter(Outbreak::seen),
			Codec.BOOL.optionalFieldOf("leaving", false).forGetter(Outbreak::leaving),
			Codec.LONG.optionalFieldOf("next", 0L).forGetter(Outbreak::next)).apply(i, Outbreak::new));

		Outbreak withSeen(long now) {
			return new Outbreak(this.doctor, this.from, this.since, this.lastSick, now, this.leaving, this.next);
		}

		Outbreak withSick(long now) {
			return new Outbreak(this.doctor, this.from, this.since, now, this.seen, this.leaving, this.next);
		}

		Outbreak leave() {
			return new Outbreak(this.doctor, this.from, this.since, this.lastSick, this.seen, true, this.next);
		}

		/** The doctor lost or killed: none on his way, another after {@code next}. */
		Outbreak lost(long next) {
			return new Outbreak("", this.from, this.since, this.lastSick, this.seen, false, next);
		}
	}

	/** Each town's outbreak, by town id. Saved on the overworld. */
	static final AttachmentType<Map<String, Outbreak>> STATE = AttachmentRegistry.create(JaymosKingdoms.id("plague_doctor_towns"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Outbreak.CODEC)));

	/** What a doctor is about: whom (a sick villager or a body), since when, and how long he has been beside them. Not kept. */
	private static final class Job {
		final UUID target;
		final boolean body;
		final long started;
		int beside;

		Job(UUID target, boolean body, long started) {
			this.target = target;
			this.body = body;
			this.started = started;
		}
	}

	/** The doctors loaded. Not kept: found again as they load. */
	private static final Map<UUID, Villager> LOADED = new HashMap<>();
	private static final Map<UUID, Job> JOBS = new HashMap<>();
	/** When each doctor may next look for someone, or move on from a stroll. */
	private static final Map<UUID, Long> NEXT_LOOK = new HashMap<>();
	/** Sick and bodies a doctor gave up on, until when. */
	private static final Map<UUID, Long> SKIP = new HashMap<>();
	/** Doctors who have said they've come, and who have said they're going (this session). */
	private static final Set<UUID> GREETED = new HashSet<>(), FAREWELL = new HashSet<>();
	/** Since when each leaving doctor has been on his way out (game time). */
	private static final Map<UUID, Long> LEAVING = new HashMap<>();

	private PlagueDoctors() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(PlagueDoctors::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(DOCTOR)) {
				LOADED.put(v.getUUID(), v);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(DOCTOR)) {
				LOADED.remove(v.getUUID());
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Villager v && v.hasAttached(DOCTOR) && v.level() instanceof ServerLevel level) {
				killed(level, v);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			JOBS.clear();
			NEXT_LOOK.clear();
			SKIP.clear();
			GREETED.clear();
			FAREWELL.clear();
			LEAVING.clear();
		});
	}

	/** {@code e} is a plague doctor sent to a sick town. */
	public static boolean is(@Nullable Entity e) {
		return e instanceof Villager && e.hasAttached(DOCTOR);
	}

	// ---- the saved state -------------------------------------------------------------------------------------------

	private static Map<String, Outbreak> towns(ServerLevel world) {
		return world.getAttachedOrElse(STATE, Map.of());
	}

	private static @Nullable Outbreak outbreak(ServerLevel world, int town) {
		return towns(world).get(Integer.toString(town));
	}

	private static void put(ServerLevel world, int town, @Nullable Outbreak o) {
		Map<String, Outbreak> map = new HashMap<>(towns(world));
		if (o == null) {
			map.remove(Integer.toString(town));
		} else {
			map.put(Integer.toString(town), o);
		}
		world.setAttached(STATE, Map.copyOf(map));
	}

	// ---- the tick --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % STEP_EVERY == 3 && !LOADED.isEmpty()) {
			ServerLevel world = Factions.level(server);
			for (Villager v : new ArrayList<>(LOADED.values())) {
				if (v.isRemoved() || !v.isAlive()) {
					LOADED.remove(v.getUUID());
					continue;
				}
				if (v.level() == world) {
					step(world, v);
				}
			}
		}
		if (tick % SLOT_TICKS == 7) {
			int slot = (tick / SLOT_TICKS) % SLOTS;
			ServerLevel world = Factions.level(server);
			for (Faction f : Factions.all(server)) {
				if (Math.floorMod(f.id(), SLOTS) == slot) {
					look(world, f);
				}
			}
			if (slot == 0) {
				sweep(world);
			}
		}
	}

	/** Towns gone or fallen lose their outbreak, and their doctor (wherever loaded) walks off with nobody near, else at once. */
	private static void sweep(ServerLevel world) {
		MinecraftServer server = world.getServer();
		for (String key : new ArrayList<>(towns(world).keySet())) {
			int id;
			try {
				id = Integer.parseInt(key);
			} catch (NumberFormatException e) {
				id = Integer.MIN_VALUE;
			}
			Faction f = id == Integer.MIN_VALUE ? null : Factions.get(server, id);
			if (f == null || f.fallen()) {
				Map<String, Outbreak> map = new HashMap<>(towns(world));
				map.remove(key);
				world.setAttached(STATE, Map.copyOf(map));
			}
		}
	}

	/** One town's look: is it sick, has its doctor come, is he lost, may he go. */
	private static void look(ServerLevel world, Faction f) {
		if (f.fallen() || f.type() == FactionType.BARBARIAN) {
			return;
		}
		BlockPos seat = f.seat();
		if (!world.isPositionEntityTicking(seat) || world.getNearestPlayer(seat.getX(), seat.getY(), seat.getZ(), CHECK_NEAR, false) == null) {
			return;
		}
		long now = world.getGameTime();
		int sick = sick(world, f).size();
		int bodies = bodies(world, f).size();
		boolean ill = sick > 0 || bodies > 0;
		boolean outbreak = sick >= SICK_LEAST || bodies > 0;
		Outbreak o = outbreak(world, f.id());
		if (o == null) {
			if (outbreak) {
				send(world, f, now);
			}
			return;
		}
		if (o.doctor().isEmpty()) {
			// (none on his way: one lost or killed)
			if (outbreak && now >= o.next()) {
				send(world, f, now);
			} else if (!ill && now - o.lastSick() >= CLEAR_TICKS) {
				put(world, f.id(), null);
			} else if (ill) {
				put(world, f.id(), o.withSick(now));
			}
			return;
		}
		if (ill) {
			o = o.withSick(now);
		}
		UUID id = uuid(o.doctor());
		if (id != null && LOADED.containsKey(id)) {
			o = o.withSeen(now);
		} else if (now - o.seen() > LOST_TICKS) {
			// (nowhere to be found with a player near: taken for lost)
			JaymosKingdoms.LOGGER.debug("{}'s plague doctor is lost", f.name());
			o = o.lost(now + RETRY_TICKS);
		}
		if (!o.leaving() && !o.doctor().isEmpty() && (now - o.lastSick() >= CLEAR_TICKS || now - o.since() >= STAY_MOST)) {
			o = o.leave();
		}
		put(world, f.id(), o);
	}

	private static @Nullable UUID uuid(String s) {
		try {
			return s.isEmpty() ? null : UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	// ---- the sick and the dead ---------------------------------------------------------------------------------------

	/** Whether {@code v} is one of the sick the doctor sees to: the blight, or the Nightfall's plague (never the old smith's tale). */
	private static boolean sickOne(Villager v) {
		return v.isAlive() && !is(v) && !v.entityTags().contains(KeepingCells.SMITH_TAG)
			&& (HollowBlight.blighted(v) || v.hasEffect(Nightfall.ATROPHY));
	}

	/** {@code f}'s sick: the blighted on its land, and those with the plague round its seat. */
	private static List<Villager> sick(ServerLevel world, Faction f) {
		Set<Villager> out = new HashSet<>();
		for (Villager v : BlightSpread.sickIn(world, f)) {
			if (sickOne(v)) {
				out.add(v);
			}
		}
		out.addAll(world.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(TOWN_RANGE), v -> sickOne(v) && v.hasEffect(Nightfall.ATROPHY)));
		return new ArrayList<>(out);
	}

	/** The blighted bodies lying unburned on {@code f}'s land that may be burned where they lie (never a player's own). */
	private static List<Entity> bodies(ServerLevel world, Faction f) {
		List<Entity> out = new ArrayList<>();
		for (Entity body : BlightSpread.deadIn(world, f)) {
			if (KitchenCompat.isBurnableCorpse(body)) {
				out.add(body);
			}
		}
		return out;
	}

	// ---- sending for him ---------------------------------------------------------------------------------------------

	/** A plague doctor sets out for {@code f} from a spot at its edge; false if there was nowhere for him to come from. */
	static boolean send(ServerLevel world, Faction f, long now) {
		RandomSource random = world.getRandom();
		BlockPos from = null;
		for (int tries = 0; tries < 10 && from == null; tries++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = FROM_MIN + random.nextInt(FROM_MORE);
			BlockPos column = f.seat().offset((int)(Math.cos(angle) * r), 0, (int)(Math.sin(angle) * r));
			if (!world.isPositionEntityTicking(column)) {
				continue;
			}
			BlockPos top = world.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (world.getFluidState(top).isEmpty() && world.getFluidState(top.below()).isEmpty()) {
				from = Construction.standable(world, top, 2);
			}
		}
		if (from == null) {
			return false;
		}
		VillagerProfession none = BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(VillagerProfession.NITWIT).value();
		Villager v = McaCompat.visitor(world, Vec3.atBottomCenterOf(from), none, false);
		if (v == null) {
			return false;
		}
		v.setAttached(DOCTOR, f.id());
		dress(v);
		v.setPersistenceRequired();
		LOADED.put(v.getUUID(), v);
		put(world, f.id(), new Outbreak(v.getStringUUID(), from, now, now, now, false, 0L));
		walk(v, Construction.standable(world, f.seat().offset(random.nextInt(9) - 4, 0, random.nextInt(9) - 4), 3), WALK);
		JaymosKingdoms.LOGGER.info("A plague doctor sets out for {}: its people are sick", f.name());
		return true;
	}

	/** The beaked mask, and the plague doctor's coat, leggings and boots; none of it drops. */
	private static void dress(Villager v) {
		if (Fts.PLAGUE_DOCTOR_MASK != null) {
			v.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Fts.PLAGUE_DOCTOR_MASK));
		}
		EquipmentSlot[] slots = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (int i = 0; i < slots.length; i++) {
			if (PlagueOutfit.LEATHER[i + 1] != null) {
				v.setItemSlot(slots[i], new ItemStack(PlagueOutfit.LEATHER[i + 1]));
			}
		}
		v.setDropChance(EquipmentSlot.HEAD, 0.0F);
		v.setDropChance(EquipmentSlot.CHEST, 0.0F);
		v.setDropChance(EquipmentSlot.LEGS, 0.0F);
		v.setDropChance(EquipmentSlot.FEET, 0.0F);
	}

	/** {@code v} was killed: none on his way to his town now, another after {@link #RETRY_TICKS}. */
	private static void killed(ServerLevel level, Villager v) {
		ServerLevel world = Factions.level(level.getServer());
		Integer town = v.getAttached(DOCTOR);
		forget(v.getUUID());
		if (town == null) {
			return;
		}
		Outbreak o = outbreak(world, town);
		if (o != null && o.doctor().equals(v.getStringUUID())) {
			put(world, town, o.lost(world.getGameTime() + RETRY_TICKS));
		}
	}

	private static void forget(UUID id) {
		LOADED.remove(id);
		JOBS.remove(id);
		NEXT_LOOK.remove(id);
		GREETED.remove(id);
		FAREWELL.remove(id);
		LEAVING.remove(id);
	}

	// ---- his rounds --------------------------------------------------------------------------------------------------

	/** A doctor's think: on his rounds, or on his way out. */
	private static void step(ServerLevel world, Villager v) {
		long now = world.getGameTime();
		Integer town = v.getAttached(DOCTOR);
		Outbreak o = town == null ? null : outbreak(world, town);
		Faction f = town == null ? null : Factions.get(world.getServer(), town);
		if (o == null || f == null || f.fallen() || !o.doctor().equals(v.getStringUUID())) {
			// (his town is gone, or another was sent in his place): off he goes, once nobody's near
			if (world.getNearestPlayer(v, UNSEEN) == null) {
				gone(v);
			}
			return;
		}
		if (o.leaving()) {
			leaving(world, f, v, o, now);
			return;
		}
		if (v.isSleeping() || Meals.eating(v)) {
			return;
		}
		RandomSource random = v.getRandom();
		if (!GREETED.contains(v.getUUID()) && v.blockPosition().distSqr(f.seat()) < 24 * 24) {
			GREETED.add(v.getUUID());
			say(world, v, "arrive", random);
		}
		Job job = JOBS.get(v.getUUID());
		if (job != null && !work(world, f, v, job, now)) {
			JOBS.remove(v.getUUID());
			job = null;
		}
		if (job != null || now < NEXT_LOOK.getOrDefault(v.getUUID(), 0L)) {
			return;
		}
		job = pick(world, f, v, now);
		if (job != null) {
			JOBS.put(v.getUUID(), job);
			return;
		}
		// nobody to see to just now: a stroll round the seat, and now and then a word
		NEXT_LOOK.put(v.getUUID(), now + LINGER_TICKS);
		walk(v, Construction.standable(world, f.seat().offset(random.nextInt(STROLL * 2 + 1) - STROLL, 0, random.nextInt(STROLL * 2 + 1) - STROLL), 3),
			WALK);
		if (random.nextFloat() < IDLE_SAY) {
			say(world, v, "idle", random);
		}
	}

	/** The nearest sick one or body for {@code v} to see to, or null (and no new look for {@link #LOOK_TICKS}). */
	private static @Nullable Job pick(ServerLevel world, Faction f, Villager v, long now) {
		SKIP.values().removeIf(until -> until <= now);
		Entity best = null;
		double bestD = WORK_RANGE * WORK_RANGE;
		for (Villager s : sick(world, f)) {
			double d = s.distanceToSqr(v);
			if (d < bestD && !SKIP.containsKey(s.getUUID()) && s.blockPosition().distSqr(f.seat()) < WORK_RANGE * WORK_RANGE) {
				best = s;
				bestD = d;
			}
		}
		for (Entity body : bodies(world, f)) {
			double d = body.distanceToSqr(v);
			if (d < bestD && !SKIP.containsKey(body.getUUID()) && body.blockPosition().distSqr(f.seat()) < WORK_RANGE * WORK_RANGE) {
				best = body;
				bestD = d;
			}
		}
		if (best == null) {
			NEXT_LOOK.put(v.getUUID(), now + LOOK_TICKS);
			return null;
		}
		return new Job(best.getUUID(), !(best instanceof Villager), now);
	}

	/** One second of {@code job}: walking to them, beside them, done. False once it's over (done, gone or given up). */
	private static boolean work(ServerLevel world, Faction f, Villager v, Job job, long now) {
		Entity target = world.getEntity(job.target);
		if (target == null || target.isRemoved()) {
			return false;
		}
		if (now - job.started > JOB_TICKS) {
			SKIP.put(job.target, now + SKIP_TICKS);
			return false;
		}
		if (job.body) {
			if (!BlightSpread.unburned(target) || !KitchenCompat.isBurnableCorpse(target)) {
				return false;
			}
			if (v.distanceToSqr(target) > BURN_NEAR * BURN_NEAR) {
				walk(v, target.blockPosition(), HURRY);
				return true;
			}
			if (Pits.wet(world, target.blockPosition())) {
				// (the rain would only put it out: later)
				SKIP.put(job.target, now + SKIP_TICKS);
				return false;
			}
			burn(world, v, target);
			return false;
		}
		if (!(target instanceof Villager s) || !sickOne(s)) {
			return false;
		}
		double d = v.distanceToSqr(s);
		if (d <= HOLD_NEAR * HOLD_NEAR) {
			// (they hold still for him, and look to him)
			s.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
			s.getNavigation().stop();
			s.getLookControl().setLookAt(v, 30.0F, 30.0F);
		}
		if (d > CURE_NEAR * CURE_NEAR) {
			job.beside = 0;
			walk(v, s.blockPosition(), HURRY);
			return true;
		}
		v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		v.getNavigation().stop();
		v.getLookControl().setLookAt(s, 30.0F, 30.0F);
		if (job.beside == 0) {
			world.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BREWING_STAND_BREW, SoundSource.NEUTRAL, 0.5F, 1.2F);
		}
		world.sendParticles(ParticleTypes.HAPPY_VILLAGER, s.getX(), s.getY() + 1.0, s.getZ(), 2, 0.3, 0.4, 0.3, 0.0);
		job.beside += STEP_EVERY;
		if (job.beside < CURE_TICKS) {
			return true;
		}
		cure(world, v, s);
		return false;
	}

	/** {@code s} cured by the sickness's own cure: the blight burned out, the plague driven off. */
	private static void cure(ServerLevel world, Villager v, Villager s) {
		boolean done = false;
		if (HollowBlight.blighted(s)) {
			done = HollowBlight.cure(s);
		}
		if (s.hasEffect(Nightfall.ATROPHY)) {
			// (the Nightfall's cure: Immunity drives the plague out as it goes on)
			s.addEffect(new MobEffectInstance(Nightfall.IMMUNITY, IMMUNITY_TICKS));
			done = true;
		}
		if (done) {
			Fx.burst(world, s.getX(), s.getY() + 0.6, s.getZ(), 0xE8C860, 0.5F, 8, 0.3, 0.2, 0.3);
			say(world, v, "cure", v.getRandom());
			JaymosKingdoms.LOGGER.debug("A plague doctor cured {}", s.getName().getString());
		}
	}

	/** {@code body} set alight where it lies, as the bearers burn the dead. */
	private static void burn(ServerLevel world, Villager v, Entity body) {
		v.getNavigation().stop();
		v.getLookControl().setLookAt(body.getX(), body.getY(), body.getZ());
		body.igniteForSeconds(BURN_SECONDS);
		world.playSound(null, body.blockPosition(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.NEUTRAL, 1.0F, 0.9F + world.getRandom().nextFloat() * 0.2F);
		world.sendParticles(ParticleTypes.SMOKE, body.getX(), body.getY() + 0.4, body.getZ(), 10, 0.3, 0.2, 0.3, 0.01);
		say(world, v, "burn", v.getRandom());
	}

	/** On his way out: back to the edge he came from; gone once he's there or nobody is near. */
	private static void leaving(ServerLevel world, Faction f, Villager v, Outbreak o, long now) {
		JOBS.remove(v.getUUID());
		long since = LEAVING.computeIfAbsent(v.getUUID(), k -> now);
		if (FAREWELL.add(v.getUUID())) {
			say(world, v, "leave", v.getRandom());
		}
		Player near = world.getNearestPlayer(v, UNSEEN);
		boolean there = v.blockPosition().distSqr(o.from()) <= 9;
		if (near == null || (there || now - since > LEAVING_TICKS) && v.distanceToSqr(near) > NEAR * NEAR) {
			// (kept a while: still sick after his longest stay, the next comes only after RETRY_TICKS; clear, it's dropped at the next look)
			put(world, f.id(), o.lost(now + RETRY_TICKS));
			gone(v);
			return;
		}
		if (v.getNavigation().isDone()) {
			walk(v, o.from(), WALK);
		}
	}

	/** Out of the world, and out of MCA's books. */
	private static void gone(Villager v) {
		forget(v.getUUID());
		McaCompat.leaveVillage(v);
		McaCompat.vanish(v);
	}

	private static void walk(Villager v, BlockPos to, float pace) {
		BehaviorUtils.setWalkAndLookTargetMemories(v, to, pace, 1);
	}

	private static void say(ServerLevel world, Villager v, String kind, RandomSource random) {
		Speech.say(world, v, Component.translatable("speech.jaymoskingdoms.plague_doctor." + kind + "." + random.nextInt(LINES)), COLOUR, SPEECH_RANGE);
	}
}
