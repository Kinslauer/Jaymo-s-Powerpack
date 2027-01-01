package com.jaymoskingdoms.player.faith;

import com.jaymoskingdoms.Construction;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Economy;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Festivals;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.GreatWars;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Production;
import com.jaymoskingdoms.Routines;
import com.jaymoskingdoms.Royals;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.night.vampires.Accusations;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiRecord;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-12): "there should be services held in various locations guarded by the kingdom's guard especially in devout
 * kingdoms." And "commandments should be taught": a service reads them out.
 *
 * <p>On a realm's service morning, before the working day ({@link #FROM} to {@link #TILL}), its faith holds a service at one
 * of its places, a different one from day to day: the square, a meeting bell, a cleric's stand, the great temple, or out of
 * town by a nearby stream or in a field ({@link #outdoors}; Andy: "they should also gather out at nearby streams or fields for
 * service, kept safe by the guard. more of which when they leave town"). The
 * Truth's realms have a cleric lead it; a realm of the seven, one of that patron's devout. A bell rings, the faithful nearby
 * who are free come and stand round, and the leader opens, reads four of the patron's commandments (a different four each
 * time, so all ten are taught over a few services), the gathered answer, and it closes. The realm's guards take posts in a
 * ring round it and face outward.
 *
 * <p>A devout realm (a Faith creed: {@link #devout}) holds one every morning and posts {@link #GUARDS_DEVOUT} guards, and more
 * of its folk come; any other realm holds one every {@link #OTHER_EVERY} days with {@link #GUARDS_OTHER} guards. Out of town
 * more guards go with them ({@link #GUARDS_DEVOUT_OUT}, {@link #GUARDS_OTHER_OUT}): a devout realm wants its people kept safe.
 * A service that has begun is let finish, up to {@link #ENDS}. None on a
 * festival day, at war or under attack, or in a barbarian camp. Only run where a player is near enough to see it.
 */
public final class Services {
	// ---- tuning ----
	static final int EVERY = 40;
	/** The service's hours (time of day): it begins from soon after sunrise until work begins ({@link Routines#WORK_FROM}), and one begun is let run until {@link #ENDS}. */
	static final long FROM = 200L, TILL = Routines.WORK_FROM, ENDS = 4000L;
	/** A realm that isn't devout holds one every this many days. */
	static final int OTHER_EVERY = 3;
	/** Guards posted round it, in a devout realm and in another; their ring's radius (blocks); guards drawn from this far. */
	static final int GUARDS_DEVOUT = 4, GUARDS_OTHER = 2;
	/** Out of town, by a stream or in a field: more guards, and a wider ring. */
	static final int GUARDS_DEVOUT_OUT = 8, GUARDS_OTHER_OUT = 4;
	static final double GUARD_RING_OUT = 9.0;
	/** Streams and fields are looked for this near and this far from the seat (blocks), on this many bearings. */
	static final int OUT_NEAR = 32, OUT_FAR = 96, OUT_STEP = 16, OUT_BEARINGS = 16;
	static final double GUARD_RING = 7.0, GUARD_DRAW = 64.0, GUARD_SPEED = 0.7, POSTED = 2.0;
	/** Its places are looked for this far from the realm's seat; a player this near the place keeps it running. */
	static final int SITE_DRAW = 64;
	static final double WATCHED = 48.0;
	/** The faithful are drawn from this far; the share of each who come (devout, others in a devout realm, others elsewhere). */
	static final double FLOCK_DRAW = 40.0;
	static final float COME_DEVOUT = 0.9F, COME_DEVOUT_REALM = 0.6F, COME_OTHER = 0.35F;
	/** The gathered stand between these radii (blocks) round the leader; they're at their spot within this. */
	static final int RING_IN = 2, RING_OUT = 5;
	static final double ARRIVE = 1.8, LEADER_AT = 3.0;
	static final float WALK = 0.5F;
	/** A line every this many ticks; heard this far; the gathered answer a line with this chance. */
	static final long LINE_GAP = 140L;
	static final double HEARD = 24.0;
	static final float ANSWER_CHANCE = 0.5F;
	/** Commandments read at one service; lines of each kind (lang {@code speech.jaymoskingdoms.service.<kind>.N}). */
	static final int LAWS_READ = 4, OPEN_LINES = 3, LAW_LINES = 3, ANSWER_LINES = 4, CLOSE_LINES = 3;

	/** Today's service of one realm: where, who leads it, how far it has got, who has come and which guards stand. */
	private static final class Service {
		final long day;
		final BlockPos site;
		/** Out of town (a stream or a field). */
		final boolean out;
		@Nullable UUID leader;
		boolean belled;
		/** Lines said so far: 0 the opening, 1..LAWS_READ the commandments, then the closing. */
		int said;
		long next;
		boolean done;
		final Map<UUID, BlockPos> flock = new HashMap<>();
		final Set<UUID> asked = new HashSet<>();
		final List<UUID> guards = new ArrayList<>();

		Service(long day, BlockPos site, boolean out) {
			this.day = day;
			this.site = site;
			this.out = out;
		}
	}

	private static final Map<Integer, Service> TODAY = new HashMap<>();
	/** Who is at a service just now (so routines leave them be). */
	private static final Set<UUID> ATTENDING = new HashSet<>();

	private Services() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Services::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			TODAY.clear();
			ATTENDING.clear();
		});
	}

	/** {@code v} is at a service just now. */
	public static boolean attending(Villager v) {
		return ATTENDING.contains(v.getUUID());
	}

	/** A devout realm: one of a Faith creed. */
	static boolean devout(MinecraftServer server, Faction f) {
		return GreatWars.creed(server, f) == GreatWars.Creed.FAITH;
	}

	/** {@code f} holds a service on {@code day}. */
	static boolean serviceDay(MinecraftServer server, ServerLevel level, Faction f, long day) {
		if (f.fallen() || !f.type().isRealm() || RealmFaiths.patron(server, f) == null || Festivals.festivalDay(level, f, day)
			|| Economy.atWar(server, f) || Economy.underAttack(server, f)) {
			return false;
		}
		return devout(server, f) || Math.floorMod(day + f.id(), (long)OTHER_EVERY) == 0;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long time = Royals.timeOfDay(level);
		if (time < FROM || time >= ENDS || level.players().isEmpty()) {
			if (!TODAY.isEmpty()) {
				TODAY.clear();
				ATTENDING.clear();
			}
			return;
		}
		long day = Math.floorDiv(level.getOverworldClockTime(), Production.DAY_TICKS);
		long now = level.getGameTime();
		Set<UUID> attending = new HashSet<>();
		for (Faction f : Factions.all(server)) {
			if (!level.isPositionEntityTicking(f.seat()) || !serviceDay(server, level, f, day)) {
				TODAY.remove(f.id());
				continue;
			}
			Service s = TODAY.get(f.id());
			if (s == null || s.day != day) {
				if (time >= TILL) {
					// (too late to begin one today)
					continue;
				}
				s = site(server, level, f, day);
				TODAY.put(f.id(), s);
			}
			if (s.done || time >= TILL && s.said == 0) {
				continue;
			}
			BlockPos at = s.site, seat = f.seat();
			if (level.players().stream().noneMatch(p -> !p.isSpectator() && (p.blockPosition().closerThan(at, WATCHED) || p.blockPosition().closerThan(seat, WATCHED)))) {
				continue;
			}
			Patron p = RealmFaiths.patron(server, f);
			if (p == null) {
				continue;
			}
			hold(server, level, f, p, s, now);
			attending.addAll(s.flock.keySet());
		}
		ATTENDING.clear();
		ATTENDING.addAll(attending);
	}

	// ---- where ---------------------------------------------------------------------------------------------------------------

	/**
	 * Today's service for {@code f}, at one of the square, its bells, its clerics' stands, its great temple, a stream near town
	 * and a field out of town, by the day.
	 */
	private static Service site(MinecraftServer server, ServerLevel level, Faction f, long day) {
		List<BlockPos> places = new ArrayList<>();
		places.add(f.seat());
		PoiManager pois = level.getPoiManager();
		pois.getInSquare(h -> h.is(PoiTypes.MEETING) || h.is(PoiTypes.CLERIC), f.seat(), SITE_DRAW, PoiManager.Occupancy.ANY)
			.map(PoiRecord::getPos)
			.filter(pos -> !pos.closerThan(f.seat(), 6.0) && ours(level, f, pos))
			.sorted(Comparator.comparingLong((BlockPos pos) -> pos.asLong()))
			.forEach(places::add);
		for (Temples.Temple t : Temples.all(server)) {
			if (t.kind() == Temples.GREAT && t.faction() == f.id()) {
				places.add(t.center());
			}
		}
		int inTown = places.size();
		places.addAll(outdoors(level, f, day));
		int pick = (int)Math.floorMod(day * 31L + f.id(), (long)places.size());
		BlockPos site = places.get(pick);
		boolean out = pick >= inTown;
		return new Service(day, out ? site : Construction.standable(level, site.above(), 3), out);
	}

	/**
	 * Places out of town for a service: the bank of a stream or pond near town, and a field (farmland, or open grass beyond the
	 * realm's law). At most one of each, looked for on bearings from the seat that turn with the day; none if the land isn't loaded.
	 */
	static List<BlockPos> outdoors(ServerLevel level, Faction f, long day) {
		BlockPos stream = null, field = null;
		BlockPos seat = f.seat();
		int turn = (int)Math.floorMod(day * 7L + f.id(), (long)OUT_BEARINGS);
		for (int r = OUT_NEAR; r <= OUT_FAR && (stream == null || field == null); r += OUT_STEP) {
			for (int b = 0; b < OUT_BEARINGS && (stream == null || field == null); b++) {
				double angle = Math.PI * 2.0 * ((b + turn) % OUT_BEARINGS) / OUT_BEARINGS;
				int x = seat.getX() + Mth.floor(Math.cos(angle) * r), z = seat.getZ() + Mth.floor(Math.sin(angle) * r);
				BlockPos column = new BlockPos(x, seat.getY(), z);
				if (!Loaded.made(level, column)) {
					continue;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
				BlockPos ground = top.below();
				if (stream == null && level.getFluidState(ground).is(FluidTags.WATER)) {
					BlockPos bank = bank(level, ground);
					if (bank != null) {
						stream = bank;
					}
				} else if (field == null && open(level, top) && (level.getBlockState(ground).is(Blocks.FARMLAND)
					|| level.getBlockState(ground).is(Blocks.GRASS_BLOCK) && !ours(level, f, ground))) {
					field = top;
				}
			}
		}
		List<BlockPos> out = new ArrayList<>();
		if (stream != null) {
			out.add(stream);
		}
		if (field != null) {
			out.add(field);
		}
		return out;
	}

	/** Dry ground to stand on beside the water at {@code water}, or null. */
	private static @Nullable BlockPos bank(ServerLevel level, BlockPos water) {
		for (int r = 1; r <= 4; r++) {
			for (int dx = -r; dx <= r; dx++) {
				for (int dz = -r; dz <= r; dz++) {
					if (Math.abs(dx) != r && Math.abs(dz) != r) {
						continue;
					}
					BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, water.offset(dx, 0, dz));
					if (level.getFluidState(top.below()).isEmpty() && level.getBlockState(top.below()).isSolid() && open(level, top)) {
						return top;
					}
				}
			}
		}
		return null;
	}

	/** Room for a crowd to stand at {@code top}: no fluid there, and two blocks of air. */
	private static boolean open(ServerLevel level, BlockPos top) {
		return level.getFluidState(top).isEmpty() && level.getBlockState(top).canBeReplaced() && level.getBlockState(top.above()).isAir();
	}

	/** Where the faithful (and a leader) are drawn from: round the place, and, for one out of town, round the town too. */
	private static AABB reach(Service s, BlockPos home) {
		AABB near = new AABB(s.site).inflate(FLOCK_DRAW);
		return s.out ? near.minmax(new AABB(home).inflate(FLOCK_DRAW)) : near;
	}

	private static boolean ours(ServerLevel level, Faction f, BlockPos pos) {
		Faction law = Theft.lawAt(level, pos);
		return law != null && law.id() == f.id();
	}

	// ---- the service ------------------------------------------------------------------------------------------------------------

	private static void hold(MinecraftServer server, ServerLevel level, Faction f, Patron p, Service s, long now) {
		LivingEntity leader = leader(level, f.seat(), p, s);
		if (leader == null) {
			return;
		}
		boolean devout = devout(server, f);
		post(level, f, s, s.out ? devout ? GUARDS_DEVOUT_OUT : GUARDS_OTHER_OUT : devout ? GUARDS_DEVOUT : GUARDS_OTHER);
		if (!s.belled) {
			s.belled = true;
			level.playSound(null, s.site, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2.0F, 0.8F);
		}
		gather(level, f, p, s, leader, devout);
		if (!leader.blockPosition().closerThan(s.site, LEADER_AT)) {
			walk(leader, s.site);
			return;
		}
		if (now < s.next) {
			return;
		}
		s.next = now + LINE_GAP;
		RandomSource random = level.getRandom();
		String base = "speech.jaymoskingdoms.service.";
		if (s.said == 0) {
			Speech.say(level, leader, Component.translatable(base + "open." + random.nextInt(OPEN_LINES), Patrons.coloured(p)), Speech.GOLD, HEARD);
		} else if (s.said <= LAWS_READ) {
			int n = Math.floorMod((int)(s.day * LAWS_READ) + s.said - 1, Commandments.COUNT);
			Speech.say(level, leader, Component.translatable(base + "law." + random.nextInt(LAW_LINES), Commandments.numeral(n), Commandments.text(p, n)),
				Speech.GOLD, HEARD);
			answer(level, s, random);
		} else {
			Speech.say(level, leader, Component.translatable(base + "close." + random.nextInt(CLOSE_LINES), Patrons.coloured(p)), Speech.GOLD, HEARD);
			s.done = true;
			s.flock.clear();
			return;
		}
		s.said++;
	}

	/** Who leads it: a cleric for The Truth, one of the patron's devout for the seven; kept for the day once found. */
	private static @Nullable LivingEntity leader(ServerLevel level, BlockPos home, Patron p, Service s) {
		if (s.leader != null && level.getEntity(s.leader) instanceof LivingEntity kept && leads(kept, p)) {
			return kept;
		}
		LivingEntity best = level.getEntitiesOfClass(LivingEntity.class, reach(s, home), e -> leads(e, p)).stream()
			.min(Comparator.comparingDouble(e -> e.distanceToSqr(s.site.getX() + 0.5, s.site.getY(), s.site.getZ() + 0.5))).orElse(null);
		s.leader = best == null ? null : best.getUUID();
		return best;
	}

	private static boolean leads(LivingEntity e, Patron p) {
		if (!(e instanceof Villager v) || !v.isAlive() || v.isBaby() || v.isSleeping() || Downed.isDowned(v) || v.getTarget() != null) {
			return false;
		}
		return p == Patron.TRUTH ? Accusations.priest(v) : !Accusations.priest(v) && CastOut.devout(v) && Faiths.of(v) == p;
	}

	/** The faithful about who are free come and stand round. Each is asked once a service; the devout and a devout realm's folk come more. */
	private static void gather(ServerLevel level, Faction f, Patron p, Service s, LivingEntity leader, boolean devoutRealm) {
		RandomSource random = level.getRandom();
		long t = Royals.timeOfDay(level);
		for (Villager v : level.getEntitiesOfClass(Villager.class, reach(s, f.seat()), x -> x.isAlive() && x != leader)) {
			BlockPos spot = s.flock.get(v.getUUID());
			if (spot == null) {
				if (!s.asked.add(v.getUUID()) || v.isSleeping() || Faiths.of(v) != p || !Routines.free(v, t) || Routines.busy(v)) {
					continue;
				}
				float come = CastOut.devout(v) ? COME_DEVOUT : devoutRealm ? COME_DEVOUT_REALM : COME_OTHER;
				if (random.nextFloat() >= come) {
					continue;
				}
				double angle = random.nextDouble() * Math.PI * 2.0;
				int r = RING_IN + random.nextInt(RING_OUT - RING_IN + 1);
				spot = Construction.standable(level, s.site.offset(Mth.floor(Math.cos(angle) * r), 0, Mth.floor(Math.sin(angle) * r)), 2);
				s.flock.put(v.getUUID(), spot);
			}
			if (!v.isAlive() || v.isSleeping() || v.getTarget() != null) {
				s.flock.remove(v.getUUID());
				continue;
			}
			if (!v.blockPosition().closerThan(spot, ARRIVE)) {
				if (v.getNavigation().isDone()) {
					walk(v, spot);
				}
			} else {
				v.getNavigation().stop();
				v.getLookControl().setLookAt(leader);
			}
		}
	}

	/** After a commandment is read, one of the gathered answers it. */
	private static void answer(ServerLevel level, Service s, RandomSource random) {
		if (s.flock.isEmpty() || random.nextFloat() >= ANSWER_CHANCE) {
			return;
		}
		List<UUID> ids = new ArrayList<>(s.flock.keySet());
		if (level.getEntity(ids.get(random.nextInt(ids.size()))) instanceof Villager v && v.isAlive()) {
			Speech.say(level, v, Component.translatable("speech.jaymoskingdoms.service.answer." + random.nextInt(ANSWER_LINES)), Speech.WHITE, HEARD);
		}
	}

	/** The realm's free guards nearest the place take posts in a ring round it, facing out. */
	private static void post(ServerLevel level, Faction f, Service s, int want) {
		List<Folk> guards = new ArrayList<>();
		for (UUID id : s.guards) {
			if (level.getEntity(id) instanceof Folk g && standsGuard(g, f)) {
				guards.add(g);
			}
		}
		if (guards.size() < want) {
			level.getEntitiesOfClass(Folk.class, new AABB(s.site).inflate(GUARD_DRAW).minmax(new AABB(f.seat()).inflate(GUARD_DRAW)), g -> standsGuard(g, f) && !guards.contains(g)).stream()
				.sorted(Comparator.comparingDouble(g -> g.distanceToSqr(s.site.getX() + 0.5, s.site.getY(), s.site.getZ() + 0.5)))
				.limit(want - guards.size())
				.forEach(guards::add);
		}
		s.guards.clear();
		for (int i = 0; i < guards.size(); i++) {
			Folk g = guards.get(i);
			s.guards.add(g.getUUID());
			double angle = Math.PI * 2.0 * i / guards.size();
			double ring = s.out ? GUARD_RING_OUT : GUARD_RING;
			BlockPos post = Construction.standable(level, s.site.offset(Mth.floor(Math.cos(angle) * ring), 0, Mth.floor(Math.sin(angle) * ring)), 2);
			if (!g.blockPosition().closerThan(post, POSTED)) {
				if (g.getNavigation().isDone()) {
					g.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, GUARD_SPEED);
				}
			} else {
				g.getNavigation().stop();
				// (facing out, away from the service)
				g.getLookControl().setLookAt(post.getX() * 2.0 - s.site.getX() + 0.5, post.getY() + 1.5, post.getZ() * 2.0 - s.site.getZ() + 0.5);
			}
		}
	}

	/** {@code g} is one of {@code f}'s guards or archers and free to stand: alive, grown, not fighting or down. */
	private static boolean standsGuard(Folk g, Faction f) {
		return g.isAlive() && !g.isBaby() && g.factionId() == f.id() && (g.role() == Folk.GUARD || g.role() == Folk.ARCHER) && g.getTarget() == null
			&& !Downed.isDowned(g);
	}

	private static void walk(LivingEntity e, BlockPos to) {
		if (e instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, WALK, 1);
		} else if (e instanceof net.minecraft.world.entity.Mob m) {
			m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, WALK);
		}
	}
}
