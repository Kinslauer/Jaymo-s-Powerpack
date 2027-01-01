package com.jaymoskingdoms.night.undead;

import com.jaymoskingdoms.Captives;
import com.jaymoskingdoms.Catacombs;
import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.player.faith.CordonFolk;
import com.jaymoskingdoms.player.faith.CordonMen;
import com.jaymoskingdoms.DeadBodies;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Graves;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.McaBridge;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.RoadWord;
import com.jaymoskingdoms.StoryHard;
import com.jaymoskingdoms.WorldTiers;
import com.jaymoskingdoms.night.changelings.Takers;
import com.mojang.math.Transformation;
import com.mojang.serialization.Codec;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The Unlit's night processions (Andy's pick d2, 2026-12-18: keep The Graveyard's horde and add these). On about half the
 * nights a player is near one of their standing crypts ({@link UnlitCrypts#standing}), a line of them comes up out of the
 * ground over it after dark, out of anyone's sight: a leader by the land's tier (a Deacon, a Bonereader, else an acolyte),
 * two acolytes bearing a bier between them under a black pall, a Gravewright with his spade once the land is harder, and
 * acolytes with candles. They walk to the nearest settlement (or one of The Graveyard's graveyards) within
 * {@link #DEST_MOST}, ringing a bell and chanting in the Illager tongue.
 * <ul>
 * <li><b>Who they take.</b> Out walking they go only for someone alone, or a player drunk (Kitchen's drink), that no guard
 * sees ({@link #prey}); not the rest of the village. Whoever they bring down they carry off to a cell of their crypt
 * ({@link Unlit}'s carry), and then they turn home.</li>
 * <li><b>The fresh dead.</b> At the town they dig up a grave laid in the last {@link #FRESH_DAYS} days ({@link Graves}),
 * leave it open, and lay the body on the bier under a shroud. A dead player's body is put back.</li>
 * <li><b>Home before dawn.</b> They turn for home late in the night; at the crypt, or once dawn comes and nobody is near
 * to see, they are gone. A body they bring home is counted to the crypt ({@link UnlitCrypts#brought}). Bring them all down
 * on the road and what was on the bier lies there.</li>
 * <li><b>Word</b> (d6): a villager who sees the candles on the road says so ({@code candles_seen}), a robbed grave is
 * talked of ({@code grave_robbed}), and those they take are missed ({@link UnlitCrypts#missed}); never where the crypt is.</li>
 * </ul>
 * Nothing of a procession is saved: its people carry {@link #MARCH}, and any of them (or a bier) found in the world with no
 * procession going are taken out of it.
 */
public final class UnlitProcessions {
	// ---- tuning ----
	/** How often (ticks) the crypts are looked at for a procession to set out, and the chance each look. */
	static final int LOOK_EVERY = 400;
	static final float START_CHANCE = 0.07F;
	/** The time of day (ticks into the day) a procession may set out between, turns home at, and is gone by once unseen. */
	static final int START_FROM = 13500, START_TO = 17500, TURN_AT = 21500, DAWN = 23200;
	/** A player must be this near a crypt for one to set out, and none this near the ground over it as it does. */
	static final double PLAYER_NEAR = 160.0, START_UNSEEN = 40.0;
	/** How far (blocks) the town or graveyard they walk to may be, at most and at least. */
	static final double DEST_MOST = 420.0, DEST_LEAST = 48.0;
	/** How far round the crypt (chunks) a graveyard is looked for. */
	static final int GRAVEYARD_CHUNKS = 8;
	/** The leader walks to a point this far ahead at a time (blocks); it is there within this; home within this. */
	static final double WAYPOINT = 18.0, ARRIVE = 12.0, HOME_ARRIVE = 5.0;
	/** The gap kept between one and the next in line (blocks), and past which one hurries. */
	static final double GAP = 1.8, HURRY = 7.0;
	/** Walking paces: the leader's, those following, one hurrying to catch up. */
	static final float LEAD_PACE = 0.5F, FOLLOW_PACE = 0.6F, HURRY_PACE = 0.85F;
	/** A grave laid this many days ago or since is fresh; how far round the town (blocks) one is looked for. */
	static final long FRESH_DAYS = 4L;
	static final double GRAVE_RANGE = 64.0;
	/** How long digging a grave takes (ticks), and how close the digger stands. */
	static final int DIG_TICKS = 80;
	static final double DIG_REACH = 2.6;
	/** How long they stand at the edge of the town (ticks) for someone alone, if there's no grave to dig. */
	static final int WAIT_TICKS = 2400;
	/** A leader that has moved less than a block in this long (ticks) is stuck; this many times and they give up. */
	static final int STUCK_TICKS = 300, STUCK_MOST = 4;
	/** No player this near any of them: they may go as dawn comes. */
	static final double VANISH_UNSEEN = 32.0;
	/** Who they go for: this near, with nobody else up this near them. */
	static final double PREY_RANGE = 20.0, ALONE_RANGE = 10.0;
	/** A villager this near the candles, seeing them, starts the word of them. */
	static final double SEEN_RANGE = 40.0;
	/** A bell or a chant from the leader, one look in this many. */
	static final int BELL_ONE_IN = 6;
	/** The tag on a bier's displays. */
	static final String BIER_TAG = "jaymoskingdoms.unlit_bier";

	/** On one of a procession: the crypt it walks from. Saved, so one left in the world after a restart is known and taken out. */
	static final AttachmentType<Long> MARCH = AttachmentRegistry.create(JaymosKingdoms.id("unlit_march"), b -> b.persistent(Codec.LONG));

	enum Phase { OUT, THERE, DIG, HOME }

	/** One procession. */
	private static final class Walk {
		final long key;
		final BlockPos home;
		final BlockPos goal;
		/** In line: the leader, the two bearers, the rest. */
		final List<UUID> line;
		final UUID bier, pall;
		final Set<Long> tried = new HashSet<>();
		/** Those of it who have died (gone from the world, but not unloaded). */
		final Set<UUID> dead = new HashSet<>();
		Phase phase = Phase.OUT;
		long phaseAt;
		@Nullable BlockPos grave;
		@Nullable CompoundTag body;
		@Nullable Vec3 bierAt;
		boolean seen, took;
		/** When the digging of {@link #grave} began (-1: not yet). */
		long digFrom = -1L;
		Vec3 lastAt = Vec3.ZERO;
		long lastMoved;
		int stuck;

		Walk(long key, BlockPos home, BlockPos goal, List<UUID> line, UUID bier, UUID pall, long now) {
			this.key = key;
			this.home = home;
			this.goal = goal;
			this.line = line;
			this.bier = bier;
			this.pall = pall;
			this.phaseAt = now;
			this.lastMoved = now;
		}
	}

	private static final Map<Long, Walk> WALKS = new HashMap<>();
	private static final Map<UUID, Walk> BY_MEMBER = new HashMap<>();
	private static final Set<UUID> BIERS = new HashSet<>();
	/** The day each crypt last sent one out. */
	private static final Map<Long, Long> LAST_NIGHT = new HashMap<>();
	/** Those found in the world with no procession going: taken out next tick. */
	private static final List<Entity> ORPHANS = new ArrayList<>();

	private UnlitProcessions() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.hasAttached(MARCH) && !BY_MEMBER.containsKey(entity.getUUID())
				|| entity instanceof Display.BlockDisplay && entity.entityTags().contains(BIER_TAG) && !BIERS.contains(entity.getUUID())) {
				ORPHANS.add(entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Walk w = BY_MEMBER.get(entity.getUUID());
			if (w != null) {
				w.dead.add(entity.getUUID());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(UnlitProcessions::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			// (what was on a bier is counted home: nothing of a procession is kept)
			ServerLevel level = Factions.level(server);
			for (Walk w : WALKS.values()) {
				if (w.body != null) {
					UnlitCrypts.brought(level, w.key, 1);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WALKS.clear();
			BY_MEMBER.clear();
			BIERS.clear();
			LAST_NIGHT.clear();
			ORPHANS.clear();
		});
	}

	// ---- who is who --------------------------------------------------------------------------------------------------------

	/** Whether {@code m} walks in a procession. */
	static boolean member(Entity m) {
		return BY_MEMBER.containsKey(m.getUUID());
	}

	/** (from {@link Unlit}'s carry) {@code m}'s procession has taken someone: it turns for home. */
	static void took(Entity m) {
		Walk w = BY_MEMBER.get(m.getUUID());
		if (w != null) {
			w.took = true;
		}
	}

	/**
	 * (from {@link Unlit}'s look) Who one of a procession goes for: someone alone, or a player drunk, that no guard sees; one of
	 * the Cordon always. Nobody when there's no cell left to put them in.
	 */
	static @Nullable LivingEntity prey(ServerLevel level, Mob m) {
		Walk w = BY_MEMBER.get(m.getUUID());
		boolean room = w != null && !w.took && UnlitCrypts.hasCell(level, w.key);
		LivingEntity best = null;
		double bestD = PREY_RANGE * PREY_RANGE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, m.getBoundingBox().inflate(PREY_RANGE),
			e -> e != m && e.isAlive() && !Downed.isDowned(e) && !Unlit.sect(e) && !e.isBaby() && !e.hasAttached(Captives.CAPTIVE))) {
			boolean rival = CordonMen.rank(e) != null || e instanceof CordonFolk;
			if (!rival) {
				if (!room) {
					continue;
				}
				if (e instanceof ServerPlayer p) {
					if (p.isCreative() || p.isSpectator() || StoryHard.shackled(p) || Unlit.passes(p)
						|| !(KitchenCompat.drunk(p, Takers.DRUNK_FROM) || alone(level, p, m))) {
						continue;
					}
				} else if (!(e instanceof Villager) || Downed.isGuard(e) || !alone(level, e, m)) {
					continue;
				}
				if (Takers.guarded(level, e, m)) {
					continue;
				}
			}
			double d = e.distanceToSqr(m);
			if (d < bestD && m.hasLineOfSight(e)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	/** Nobody else up near {@code e}: no other player, no grown villager, no guard (the procession aside). */
	private static boolean alone(ServerLevel level, LivingEntity e, Mob by) {
		return level.getEntitiesOfClass(LivingEntity.class, e.getBoundingBox().inflate(ALONE_RANGE),
			o -> o != e && o != by && o.isAlive() && !o.isBaby() && !Downed.isDowned(o) && !Unlit.sect(o) && !o.isSleeping()
				&& (o instanceof Villager || o instanceof ServerPlayer p && !p.isSpectator() || Downed.isGuard(o))).isEmpty();
	}

	// ---- each tick ---------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (!ORPHANS.isEmpty()) {
			for (Entity e : List.copyOf(ORPHANS)) {
				if (!e.isRemoved()) {
					McaCompat.vanish(e);
				}
			}
			ORPHANS.clear();
		}
		ServerLevel level = Factions.level(server);
		if (server.getTickCount() % LOOK_EVERY == 0 && level.getDifficulty() != Difficulty.PEACEFUL) {
			look(level);
		}
		if (WALKS.isEmpty()) {
			return;
		}
		boolean step = server.getTickCount() % 5 == 0;
		for (Walk w : List.copyOf(WALKS.values())) {
			carryBier(level, w);
			if (server.getTickCount() % 4 == 0) {
				candles(level, w);
			}
			if (step) {
				step(level, w);
			}
		}
	}

	private static long timeOfDay(Level level) {
		return Math.floorMod(level.getOverworldClockTime(), 24000L);
	}

	// ---- setting out ---------------------------------------------------------------------------------------------------

	private static void look(ServerLevel level) {
		long time = timeOfDay(level);
		if (time < START_FROM || time > START_TO) {
			return;
		}
		long day = level.getOverworldClockTime() / 24000L;
		RandomSource random = level.getRandom();
		for (UnlitCrypts.Held h : UnlitCrypts.standing(level)) {
			if (WALKS.containsKey(h.key()) || Long.valueOf(day).equals(LAST_NIGHT.get(h.key()))) {
				continue;
			}
			ServerPlayer near = null;
			for (ServerPlayer p : level.players()) {
				if (!p.isSpectator() && Math.hypot(p.getX() - h.rite().getX(), p.getZ() - h.rite().getZ()) <= PLAYER_NEAR) {
					near = p;
					break;
				}
			}
			if (near == null || random.nextFloat() >= START_CHANCE) {
				continue;
			}
			BlockPos home = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, h.rite());
			if (!Loaded.made(level, home) || !level.getFluidState(home).isEmpty() || !level.getFluidState(home.below()).isEmpty()
				|| level.getNearestPlayer(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, START_UNSEEN, false) != null) {
				continue;
			}
			BlockPos goal = goal(level, home);
			if (goal == null) {
				continue;
			}
			if (form(level, h.key(), home, goal, WorldTiers.of(near).ordinal())) {
				LAST_NIGHT.put(h.key(), day);
				return;
			}
		}
	}

	/** Where a procession from {@code home} walks: the nearest settlement in reach, else a graveyard of The Graveyard's near; null for none. */
	private static @Nullable BlockPos goal(ServerLevel level, BlockPos home) {
		Faction town = Captives.nearestSettlement(level.getServer(), home);
		if (town != null) {
			double d = Math.hypot(town.seat().getX() - home.getX(), town.seat().getZ() - home.getZ());
			if (d >= DEST_LEAST && d <= DEST_MOST) {
				return town.seat();
			}
		}
		var structures = level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.STRUCTURE);
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		int cx = home.getX() >> 4, cz = home.getZ() >> 4;
		for (int x = cx - GRAVEYARD_CHUNKS; x <= cx + GRAVEYARD_CHUNKS; x++) {
			for (int z = cz - GRAVEYARD_CHUNKS; z <= cz + GRAVEYARD_CHUNKS; z++) {
				for (StructureStart start : Loaded.startsForStructure(level, x, z, (Structure s) -> Catacombs.places(structures.getKey(s)))) {
					BlockPos at = start.getBoundingBox().getCenter();
					double d = Math.hypot(at.getX() - home.getX(), at.getZ() - home.getZ());
					if (d >= DEST_LEAST && d < bestD) {
						best = at;
						bestD = d;
					}
				}
			}
		}
		return best;
	}

	/** The procession comes up over the crypt: its people in line, the bier between the bearers. False if none could be made. */
	private static boolean form(ServerLevel level, long key, BlockPos home, BlockPos goal, int tier) {
		if (!McaCompat.LOADED) {
			return false;
		}
		RandomSource random = level.getRandom();
		List<Unlit.Rank> ranks = new ArrayList<>();
		ranks.add(tier >= Unlit.Rank.DEACON.tier ? Unlit.Rank.DEACON : tier >= Unlit.Rank.BONEREADER.tier ? Unlit.Rank.BONEREADER : Unlit.Rank.ACOLYTE);
		// (the two bearers)
		ranks.add(Unlit.Rank.ACOLYTE);
		ranks.add(Unlit.Rank.ACOLYTE);
		ranks.add(tier >= Unlit.Rank.GRAVEWRIGHT.tier ? Unlit.Rank.GRAVEWRIGHT : Unlit.Rank.ACOLYTE);
		if (tier >= 1 || random.nextBoolean()) {
			ranks.add(Unlit.Rank.ACOLYTE);
		}
		Vec3 toward = Vec3.atCenterOf(goal).subtract(Vec3.atCenterOf(home)).multiply(1.0, 0.0, 1.0).normalize();
		List<Villager> made = new ArrayList<>();
		for (int i = 0; i < ranks.size(); i++) {
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(home.getX() + 0.5 - toward.x * GAP * i, home.getY(), home.getZ() + 0.5 - toward.z * GAP * i));
			Villager v = Unlit.make(level, ranks.get(i), at, key);
			if (v == null) {
				made.forEach(McaCompat::vanish);
				return false;
			}
			v.removeAttached(Unlit.POST);
			v.setAttached(MARCH, key);
			if (i >= 3 && ranks.get(i) == Unlit.Rank.ACOLYTE) {
				// (a candle carried: lit by candles(), each look)
				McaBridge.arm(v, EquipmentSlot.OFFHAND, new ItemStack(Items.CANDLE));
				v.setDropChance(EquipmentSlot.OFFHAND, 0.0F);
			}
			v.setYRot((float)(Mth.atan2(toward.z, toward.x) * Mth.RAD_TO_DEG) - 90.0F);
			made.add(v);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, v.getX(), v.getY() + 0.5, v.getZ(), 6, 0.3, 0.4, 0.3, 0.01);
		}
		Display.BlockDisplay bier = display(level, Blocks.DARK_OAK_TRAPDOOR.defaultBlockState(), made.get(1).position());
		Display.BlockDisplay pall = display(level, Blocks.CARPET.pick(DyeColor.BLACK).defaultBlockState(), made.get(1).position());
		shape(bier, 0.9F, 1.0F, 2.0F, 0.0F);
		shape(pall, 0.8F, 1.0F, 1.8F, 0.19F);
		List<UUID> line = new ArrayList<>();
		made.forEach(v -> line.add(v.getUUID()));
		Walk w = new Walk(key, home, goal, List.copyOf(line), bier.getUUID(), pall.getUUID(), level.getGameTime());
		WALKS.put(key, w);
		line.forEach(id -> BY_MEMBER.put(id, w));
		BIERS.add(bier.getUUID());
		BIERS.add(pall.getUUID());
		level.addFreshEntity(bier);
		level.addFreshEntity(pall);
		JaymosKingdoms.LOGGER.debug("The Unlit set out from {} for {}: {} of them", home.toShortString(), goal.toShortString(), made.size());
		return true;
	}

	private static Display.BlockDisplay display(ServerLevel level, BlockState state, Vec3 at) {
		Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		d.setBlockState(state);
		d.setPosRotInterpolationDuration(2);
		d.setPos(at.x, at.y + 1.1, at.z);
		d.addTag(BIER_TAG);
		return d;
	}

	/** A display's block made {@code w} wide, {@code h} high, {@code l} long, centred on it and lifted {@code up}. */
	private static void shape(Display.BlockDisplay d, float w, float h, float l, float up) {
		d.setTransformation(new Transformation(new Vector3f(-w / 2.0F, up, -l / 2.0F), new Quaternionf(), new Vector3f(w, h, l), new Quaternionf()));
	}

	// ---- walking -------------------------------------------------------------------------------------------------------

	/** Those of {@code w} on their feet and in the world just now, in line order. */
	private static List<Mob> up(ServerLevel level, Walk w) {
		List<Mob> up = new ArrayList<>();
		for (UUID id : w.line) {
			if (level.getEntity(id) instanceof Mob m && m.isAlive() && !Downed.isDowned(m)) {
				up.add(m);
			}
		}
		return up;
	}

	/** Whether every one of {@code w} still living is out of the world (unloaded: nobody near). */
	private static boolean unloaded(ServerLevel level, Walk w) {
		boolean any = false;
		for (UUID id : w.line) {
			if (level.getEntity(id) != null) {
				return false;
			}
			any |= !w.dead.contains(id);
		}
		return any;
	}

	/** Whether any of {@code w} still living is out of the world. */
	private static boolean someUnloaded(ServerLevel level, Walk w) {
		for (UUID id : w.line) {
			if (level.getEntity(id) == null && !w.dead.contains(id)) {
				return true;
			}
		}
		return false;
	}

	private static void step(ServerLevel level, Walk w) {
		long now = level.getGameTime();
		long time = timeOfDay(level);
		boolean dawn = time >= DAWN || time < START_FROM - 1000;
		if (unloaded(level, w)) {
			// (nobody near them: they come to no harm and go home unseen; left in the world, they are taken out when found)
			if (dawn || w.phase == Phase.HOME) {
				end(level, w, w.body != null);
			}
			return;
		}
		List<Mob> up = up(level, w);
		if (up.isEmpty()) {
			if (!someUnloaded(level, w)) {
				broken(level, w);
			}
			return;
		}
		if (w.phase != Phase.HOME && (w.took || time >= TURN_AT || dawn)) {
			turn(w, now);
		}
		if (dawn && unseen(level, up)) {
			end(level, w, true);
			return;
		}
		Mob lead = up.get(0);
		if (!w.seen && w.phase != Phase.HOME) {
			candlesSeen(level, w, lead);
		}
		if (level.getRandom().nextInt(BELL_ONE_IN * 4) == 0) {
			if (level.getRandom().nextInt(3) == 0) {
				Unlit.rite(level, lead);
			} else {
				level.playSound(null, lead.getX(), lead.getY(), lead.getZ(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 0.5F, 0.55F);
			}
		}
		if (fighting(up)) {
			// (they stand and fight; their goals have them)
			return;
		}
		switch (w.phase) {
			case OUT -> {
				if (horizontal(lead.position(), Vec3.atCenterOf(w.goal)) <= ARRIVE) {
					arrive(level, w, now);
				} else {
					lead(level, w, lead, w.goal, now);
				}
			}
			case THERE -> {
				if (now - w.phaseAt > WAIT_TICKS) {
					turn(w, now);
				}
			}
			case DIG -> dig(level, w, up, now);
			case HOME -> {
				if (horizontal(lead.position(), Vec3.atCenterOf(w.home)) <= HOME_ARRIVE) {
					end(level, w, true);
					return;
				}
				lead(level, w, lead, w.home, now);
			}
		}
		// (the digger keeps to the grave)
		follow(up, w.phase == Phase.DIG ? digger(up) : null);
	}

	/** Who digs: a Gravewright if one walks with them, else the leader. */
	private static Mob digger(List<Mob> up) {
		for (Mob m : up) {
			if (Unlit.rank(m) == Unlit.Rank.GRAVEWRIGHT) {
				return m;
			}
		}
		return up.get(0);
	}

	private static void turn(Walk w, long now) {
		if (w.phase != Phase.HOME) {
			w.phase = Phase.HOME;
			w.phaseAt = now;
			w.stuck = 0;
		}
	}

	private static boolean fighting(List<Mob> up) {
		for (Mob m : up) {
			LivingEntity t = Comrades.target(m);
			if (t != null && t.isAlive() && !Downed.isDowned(t)) {
				return true;
			}
		}
		return false;
	}

	private static boolean unseen(ServerLevel level, List<Mob> up) {
		for (Mob m : up) {
			if (level.getNearestPlayer(m.getX(), m.getY(), m.getZ(), VANISH_UNSEEN, false) != null) {
				return false;
			}
		}
		return true;
	}

	private static double horizontal(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}

	/** The leader walks on toward {@code to}, a short way at a time; one stuck long enough gives the night up. */
	private static void lead(ServerLevel level, Walk w, Mob lead, BlockPos to, long now) {
		if (lead.position().distanceToSqr(w.lastAt) > 1.0) {
			w.lastAt = lead.position();
			w.lastMoved = now;
		} else if (now - w.lastMoved > STUCK_TICKS) {
			w.lastMoved = now;
			if (++w.stuck >= STUCK_MOST) {
				turn(w, now);
				if (w.phase == Phase.HOME && unseen(level, List.of(lead))) {
					end(level, w, true);
				}
				return;
			}
		}
		Vec3 from = lead.position();
		Vec3 dir = new Vec3(to.getX() + 0.5 - from.x, 0.0, to.getZ() + 0.5 - from.z);
		double d = dir.length();
		Vec3 point = d <= WAYPOINT ? Vec3.atCenterOf(to) : from.add(dir.scale(WAYPOINT / d));
		if (w.stuck > 0) {
			// (a way round: off to one side)
			Vec3 side = new Vec3(-dir.z, 0.0, dir.x).normalize().scale((w.stuck % 2 == 0 ? 1 : -1) * 8.0);
			point = point.add(side);
		}
		walk(lead, level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(point)), LEAD_PACE);
	}

	/** Each in line keeps a step behind the one before. */
	private static void follow(List<Mob> up, @Nullable Mob digger) {
		for (int i = 1; i < up.size(); i++) {
			Mob m = up.get(i), before = up.get(i - 1);
			if (m == digger) {
				continue;
			}
			double d = m.distanceTo(before);
			if (d > GAP + 0.6) {
				walk(m, before, d > HURRY ? HURRY_PACE : FOLLOW_PACE);
			} else if (d < GAP) {
				stop(m);
			}
		}
	}

	private static void walk(Mob m, BlockPos to, float pace) {
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, pace, 1);
		} else {
			m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, pace * 2.0);
		}
	}

	private static void walk(Mob m, Entity to, float pace) {
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, pace, 1);
		} else {
			m.getNavigation().moveTo(to, pace * 2.0);
		}
	}

	private static void stop(Mob m) {
		if (m instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		m.getNavigation().stop();
	}

	// ---- at the town ---------------------------------------------------------------------------------------------------

	/** At the town or graveyard: a fresh grave to dig, else they stand at its edge a while. */
	private static void arrive(ServerLevel level, Walk w, long now) {
		w.phaseAt = now;
		w.grave = nextGrave(level, w);
		w.phase = w.grave != null ? Phase.DIG : Phase.THERE;
	}

	private static @Nullable BlockPos nextGrave(ServerLevel level, Walk w) {
		// (graves are dated by the game's own days: Graves#lay)
		long today = level.getGameTime() / 24000L;
		w.digFrom = -1L;
		for (BlockPos g : Graves.fresh(level, Vec3.atCenterOf(w.goal), GRAVE_RANGE, today - FRESH_DAYS)) {
			if (!w.tried.contains(g.asLong()) && Loaded.made(level, g)) {
				return g;
			}
		}
		return null;
	}

	/** The digger (a Gravewright, else the leader) goes to the grave and digs it out; the body goes on the bier. */
	private static void dig(ServerLevel level, Walk w, List<Mob> up, long now) {
		BlockPos grave = w.grave;
		if (grave == null) {
			w.phase = Phase.THERE;
			return;
		}
		Mob digger = digger(up);
		if (!level.getBlockState(grave).is(Graves.GRAVE)) {
			// (dug or gone already)
			w.tried.add(grave.asLong());
			w.grave = nextGrave(level, w);
			w.phaseAt = now;
			if (w.grave == null) {
				w.phase = Phase.THERE;
			}
			return;
		}
		if (digger.distanceToSqr(Vec3.atBottomCenterOf(grave)) > DIG_REACH * DIG_REACH) {
			walk(digger, grave, FOLLOW_PACE);
			if (now - w.phaseAt > WAIT_TICKS) {
				w.tried.add(grave.asLong());
				w.grave = null;
			}
			return;
		}
		stop(digger);
		digger.getLookControl().setLookAt(Vec3.atCenterOf(grave));
		digger.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, grave, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 0.8F, 0.8F);
		level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, Blocks.DIRT.defaultBlockState()),
			grave.getX() + 0.5, grave.getY() + 0.3, grave.getZ() + 0.5, 8, 0.3, 0.1, 0.3, 0.05);
		if (w.digFrom < 0L) {
			w.digFrom = now;
		}
		if (now - w.digFrom < DIG_TICKS) {
			return;
		}
		w.digFrom = -1L;
		w.tried.add(grave.asLong());
		Entity body = Graves.exhume(level, grave);
		if (body == null) {
			w.grave = nextGrave(level, w);
			w.phaseAt = now;
			return;
		}
		if (DeadBodies.isPlayerBody(body)) {
			// (a dead player's body is theirs to come back to: it goes back in the ground)
			Graves.lay(level, body, grave);
			w.grave = nextGrave(level, w);
			w.phaseAt = now;
			return;
		}
		CompoundTag saved = DeadBodies.lower(body);
		if (saved == null) {
			w.grave = nextGrave(level, w);
			w.phaseAt = now;
			return;
		}
		w.body = saved;
		// (the grave left open: the mound gone, a hole where the body lay)
		if (level.getBlockState(grave.below()).is(BlockTags.DIRT) && level.getBlockEntity(grave.below()) == null) {
			level.setBlockAndUpdate(grave.below(), Blocks.AIR.defaultBlockState());
		}
		level.playSound(null, grave, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
		RoadWord.word(level, "grave_robbed", "", "", "", "", grave, 0);
		shroud(level, w);
		turn(w, now);
	}

	/** The pall over the bier becomes a shrouded shape: someone lies on it. */
	private static void shroud(ServerLevel level, Walk w) {
		if (level.getEntity(w.pall) instanceof Display.BlockDisplay pall) {
			pall.setBlockState(Blocks.WOOL.pick(DyeColor.GRAY).defaultBlockState());
			shape(pall, 0.5F, 0.3F, 1.6F, 0.19F);
		}
	}

	// ---- the bier and the candles ------------------------------------------------------------------------------------------

	/** The bier rides between the bearers at their shoulders; with one of them gone or fighting it's set on the ground. */
	private static void carryBier(ServerLevel level, Walk w) {
		Entity bier = level.getEntity(w.bier), pall = level.getEntity(w.pall);
		if (bier == null && pall == null) {
			return;
		}
		Entity a = level.getEntity(w.line.get(1)), b = level.getEntity(w.line.get(2));
		Vec3 at;
		float yaw;
		boolean borne = a instanceof Mob ma && b instanceof Mob mb && ma.isAlive() && mb.isAlive() && !Downed.isDowned(ma) && !Downed.isDowned(mb)
			&& Comrades.target(ma) == null && Comrades.target(mb) == null && ma.distanceTo(mb) < 4.0;
		if (borne) {
			at = a.position().add(b.position()).scale(0.5).add(0.0, 1.05, 0.0);
			yaw = (float)(Mth.atan2(b.getZ() - a.getZ(), b.getX() - a.getX()) * Mth.RAD_TO_DEG) - 90.0F;
		} else {
			Vec3 last = w.bierAt != null ? w.bierAt : bier != null ? bier.position() : pall.position();
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(last));
			at = new Vec3(last.x, ground.getY(), last.z);
			yaw = bier != null ? bier.getYRot() : pall.getYRot();
		}
		w.bierAt = at;
		for (Entity d : new Entity[] { bier, pall }) {
			if (d != null && (d.position().distanceToSqr(at) > 0.0004 || Math.abs(d.getYRot() - yaw) > 0.5F)) {
				d.setPos(at.x, at.y, at.z);
				d.setYRot(yaw);
			}
		}
	}

	/** A small flame over each carried candle. */
	private static void candles(ServerLevel level, Walk w) {
		for (int i = 3; i < w.line.size(); i++) {
			if (level.getEntity(w.line.get(i)) instanceof Mob m && m.isAlive() && !Downed.isDowned(m) && m.getOffhandItem().is(Items.CANDLE)) {
				float yaw = m.yBodyRot * Mth.DEG_TO_RAD;
				// (the left hand: a little ahead and to the side)
				double x = m.getX() + Mth.cos(yaw) * 0.35 - Mth.sin(yaw) * 0.3, z = m.getZ() + Mth.sin(yaw) * 0.35 + Mth.cos(yaw) * 0.3;
				level.sendParticles(ParticleTypes.SMALL_FLAME, x, m.getY() + 1.15, z, 1, 0.0, 0.0, 0.0, 0.0);
			}
		}
	}

	/** (d6) A villager awake near who can see the candles: the word goes round of a line of candles on the road. */
	private static void candlesSeen(ServerLevel level, Walk w, Mob lead) {
		for (Villager v : level.getEntitiesOfClass(Villager.class, lead.getBoundingBox().inflate(SEEN_RANGE),
			v -> v.isAlive() && !v.isBaby() && !v.isSleeping() && !Unlit.sect(v) && !Downed.isDowned(v) && !v.hasAttached(Captives.CAPTIVE))) {
			if (v.hasLineOfSight(lead)) {
				w.seen = true;
				RoadWord.word(level, "candles_seen", "", "", "", "", lead.blockPosition(), 0);
				return;
			}
		}
	}

	// ---- the end of it -------------------------------------------------------------------------------------------------

	/** Home, or gone with the dawn: what was on the bier is counted to the crypt; they and the bier are gone. */
	private static void end(ServerLevel level, Walk w, boolean home) {
		if (home && w.body != null) {
			UnlitCrypts.brought(level, w.key, 1);
		}
		for (UUID id : w.line) {
			Entity e = level.getEntity(id);
			if (e != null && e.isAlive() && !Downed.isDowned(e)) {
				level.sendParticles(ParticleTypes.LARGE_SMOKE, e.getX(), e.getY() + 0.8, e.getZ(), 5, 0.3, 0.5, 0.3, 0.01);
				McaCompat.vanish(e);
			} else if (e != null) {
				// (one of them down stays where they fell, one of the sect with no procession)
				e.removeAttached(MARCH);
			}
		}
		for (UUID id : new UUID[] { w.bier, w.pall }) {
			Entity d = level.getEntity(id);
			if (d != null) {
				d.discard();
			}
		}
		forget(w);
	}

	/** All of them down on the road: the bier set down, what was on it lying there, the pall and bier gone. */
	private static void broken(ServerLevel level, Walk w) {
		Vec3 at = w.bierAt;
		if (w.body != null && at != null) {
			DeadBodies.raise(level, w.body, at.x, at.y, at.z);
		}
		for (UUID id : w.line) {
			Entity e = level.getEntity(id);
			if (e != null) {
				e.removeAttached(MARCH);
			}
		}
		for (UUID id : new UUID[] { w.bier, w.pall }) {
			Entity d = level.getEntity(id);
			if (d != null) {
				d.discard();
			}
		}
		forget(w);
		JaymosKingdoms.LOGGER.debug("A procession of the Unlit was brought down");
	}

	private static void forget(Walk w) {
		WALKS.remove(w.key);
		w.line.forEach(BY_MEMBER::remove);
		BIERS.remove(w.bier);
		BIERS.remove(w.pall);
	}
}
