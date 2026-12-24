package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Andy's walled-city pick s3 (2026-12-22): "Breaches stay open after the siege until the realm's builders mend them over
 * the next days, with scaffolding and stone from its stores. You can walk in through a breach meanwhile". And s5: a city
 * taken keeps its wall, and it can be mended. When a siege of a walled city ends, what it broke there (the breach and all
 * else its shots and kegs brought down about the seat, {@link Sieges#broken}), the earth the besiegers heaped in the ditch
 * ({@link CitySieges}) and a gate the ram broke ({@link CityGates#broken}) go into the realm's books here. By day, up to
 * {@link #CREW} of its builders ({@link Builders}) see to them: the earth dug out first, then the wall laid back course by
 * course from the bottom, from a scaffold they raise against its inner face as they climb, then the gate hung again. Each
 * block of masonry takes a wall stone from the realm's stores (a block of timber, a plank); an NPC realm's masons quarry
 * what its stores lack, but a player's realm's builders wait for the stone. When the work's done the scaffold comes down.
 * What no builder has come to in {@link #MEND_DAYS} days (none loaded, say) is put right as its land is next loaded, out
 * of any player's sight.
 */
final class CityMending {
	/** How often (ticks) the books are written and the work left over is looked at. */
	static final int EVERY = 100;
	/** A builder at the work lays (or digs out) a block this often (ticks); a broken gate takes this many of his turns. */
	static final int ACT_TICKS = 40, GATE_ACTS = 12;
	/** At most this many of a realm's builders on its mending at once. */
	static final int CREW = 3;
	/** After this many days, what's left is put right as its land loads, where no player is within {@link #UNSEEN}. */
	static final long MEND_DAYS = 3;
	static final double UNSEEN = 48.0;
	/** A builder works within this of his block (blocks, flat); walks this fast; looks again this often; after this long stuck is set there. */
	static final double WORK_REACH = 4.5, WALK_SPEED = 0.75;
	static final int REPATH_TICKS = 20, STUCK_TICKS = 300, LEG = 20;
	/** Of the spots next in order, he takes the nearest of this many. */
	static final int LOOK_AHEAD = 6;
	/** A builder lately hurt is left to flee (ticks). */
	static final int FLEE_TICKS = 100;

	/** A realm's mending in the books: masonry to lay, earth to dig out, gates to hang (their keys), scaffold up, and since when. */
	record Job(Map<String, BlockState> blocks, Map<String, BlockState> earth, List<Long> gates, Map<String, BlockState> scaffold,
		long scaffoldAt, long since) {
		static final Codec<Map<String, BlockState>> SPOTS = Codec.unboundedMap(Codec.STRING, BlockState.CODEC);
		static final Codec<Job> CODEC = RecordCodecBuilder.create(i -> i.group(
				SPOTS.optionalFieldOf("blocks", Map.of()).forGetter(Job::blocks),
				SPOTS.optionalFieldOf("earth", Map.of()).forGetter(Job::earth),
				Codec.LONG.listOf().optionalFieldOf("gates", List.of()).forGetter(Job::gates),
				SPOTS.optionalFieldOf("scaffold", Map.of()).forGetter(Job::scaffold),
				Codec.LONG.optionalFieldOf("scaffold_at", 0L).forGetter(Job::scaffoldAt),
				Codec.LONG.optionalFieldOf("since", 0L).forGetter(Job::since))
			.apply(i, Job::new));
	}

	/** On the Overworld (Factions' level), by realm id. */
	static final AttachmentType<Map<String, Job>> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("city_mending"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Job.CODEC)));

	/** A realm's mending in hand. */
	private static final class Work {
		final Map<Long, BlockState> blocks = new HashMap<>(), earth = new HashMap<>(), scaffold = new HashMap<>();
		final List<Long> gates = new ArrayList<>();
		/** The column the scaffold goes up (0: none), and since when the work's waited. */
		long scaffoldAt;
		long since;
		int gateActs;

		boolean done() {
			return this.blocks.isEmpty() && this.earth.isEmpty() && this.gates.isEmpty();
		}
	}

	/** A builder on the mending: what he's going to, and how he's getting on. */
	private static final class Walk {
		final int faction;
		long target;
		double best = Double.MAX_VALUE;
		long improvedAt, repathAt, actAt;

		Walk(int faction, long now) {
			this.faction = faction;
			this.improvedAt = now;
		}
	}

	private static final Map<Integer, Work> WORK = new HashMap<>();
	private static final Map<UUID, Walk> ON = new HashMap<>();
	private static boolean dirty;

	private CityMending() {
	}

	/** Wraps the builders' brain (after {@link SiegeBuilders#register}). */
	static void register() {
		Builders.Brain next = Builders.brain();
		Builders.setBrain((level, builder) -> {
			if (!tick(level, builder)) {
				next.tick(level, builder);
			}
		});
		ServerLifecycleEvents.SERVER_STARTED.register(CityMending::load);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % EVERY == 0) {
				overdue(level);
				flush(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(CityMending::flush);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WORK.clear();
			ON.clear();
			dirty = false;
		});
	}

	// ---- the books --------------------------------------------------------------------------------------------------

	private static void load(MinecraftServer server) {
		Map<String, Job> book = Factions.level(server).getAttachedOrElse(BOOK, Map.of());
		for (Map.Entry<String, Job> e : book.entrySet()) {
			int id;
			try {
				id = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				continue;
			}
			Job job = e.getValue();
			Work w = new Work();
			read(job.blocks(), w.blocks);
			read(job.earth(), w.earth);
			read(job.scaffold(), w.scaffold);
			w.gates.addAll(job.gates());
			w.scaffoldAt = job.scaffoldAt();
			w.since = job.since();
			WORK.put(id, w);
			// (a gate broken before the restart stands open still)
			for (long key : job.gates()) {
				CityGates.stillBroken(key);
			}
		}
	}

	private static void read(Map<String, BlockState> from, Map<Long, BlockState> into) {
		for (Map.Entry<String, BlockState> e : from.entrySet()) {
			try {
				into.put(Long.parseLong(e.getKey()), e.getValue());
			} catch (NumberFormatException ex) {
				// (a bad line in the books: skipped)
			}
		}
	}

	private static Map<String, BlockState> write(Map<Long, BlockState> from) {
		Map<String, BlockState> out = new HashMap<>();
		from.forEach((k, v) -> out.put(Long.toString(k), v));
		return out;
	}

	private static void flush(MinecraftServer server) {
		if (!dirty) {
			return;
		}
		dirty = false;
		Map<String, Job> book = new HashMap<>();
		WORK.forEach((id, w) -> book.put(Integer.toString(id), new Job(write(w.blocks), write(w.earth), List.copyOf(w.gates), write(w.scaffold),
			w.scaffoldAt, w.since)));
		Factions.level(server).setAttached(BOOK, book);
	}

	/**
	 * {@code party}'s siege of a walled city is over: what it broke there, the earth it heaped and the gate it broke are its
	 * realm's to mend.
	 */
	static void after(ServerLevel level, WarParties.Party party) {
		CitySieges.Front front = party.city;
		Faction f = party.target >= 0 ? Factions.get(level.getServer(), party.target) : null;
		if (front == null || f == null || f.fallen() || level != Factions.level(level.getServer())) {
			return;
		}
		Work w = WORK.computeIfAbsent(f.id(), id -> new Work());
		w.blocks.putAll(party.breaches);
		w.earth.putAll(front.fill);
		if (front.wall != null && front.gate >= 0 && (front.barsDown || front.doorsDown)) {
			long key = CityGates.gateKey(level, f, front.gate);
			if (key != 0L && !w.gates.contains(key)) {
				w.gates.add(key);
			}
		}
		if (front.wall != null && w.scaffoldAt == 0L) {
			double[] in = front.wall.plan.out(front.spoke, -1.5);
			w.scaffoldAt = BlockPos.asLong((int)Math.floor(in[0]), 0, (int)Math.floor(in[1]));
		}
		w.since = level.getGameTime();
		if (w.done()) {
			WORK.remove(f.id());
		}
		dirty = true;
	}

	/**
	 * (walled-city picks k1, k2) A band's siege camp before {@code f}'s wall is broken up ({@link SiegeCamps}), or a fallen
	 * city is resettled ({@link FallenCities}): what was broken of its wall, round {@code spoke} of {@code wall} first, and
	 * its broken {@code gates}, are the realm's to mend.
	 */
	static void after(ServerLevel level, Faction f, CityWallPlan wall, int spoke, Map<Long, BlockState> broken, List<Integer> gates) {
		if (f.fallen() || broken.isEmpty() && gates.isEmpty() || level != Factions.level(level.getServer())) {
			return;
		}
		Work w = WORK.computeIfAbsent(f.id(), id -> new Work());
		broken.forEach(w.blocks::putIfAbsent);
		for (int g : gates) {
			long key = CityGates.gateKey(level, f, g);
			if (key != 0L && !w.gates.contains(key)) {
				w.gates.add(key);
			}
		}
		if (w.scaffoldAt == 0L) {
			double[] in = wall.out(spoke, -1.5);
			w.scaffoldAt = BlockPos.asLong((int)Math.floor(in[0]), 0, (int)Math.floor(in[1]));
		}
		w.since = level.getGameTime();
		dirty = true;
	}

	/**
	 * ({@link SeatPlans}, Andy's destruction pick m2) A player's strike broke {@code f}'s seat: what it broke of the seat's own plan
	 * is the realm's to lay back, as a siege's breach is (no scaffold: what its builders can't reach is set there in time).
	 */
	static void seat(ServerLevel level, Faction f, Map<Long, BlockState> broken) {
		if (f.fallen() || broken.isEmpty() || level != Factions.level(level.getServer())) {
			return;
		}
		Work w = WORK.computeIfAbsent(f.id(), id -> new Work());
		broken.forEach(w.blocks::putIfAbsent);
		w.since = level.getGameTime();
		dirty = true;
	}

	/** How many blocks realm {@code f}'s builders still have to lay back. */
	static int left(int f) {
		Work w = WORK.get(f);
		return w == null ? 0 : w.blocks.size();
	}

	/** Whether realm {@code f} has mending still to do. */
	static boolean mending(int f) {
		Work w = WORK.get(f);
		return w != null && !w.done();
	}

	// ---- the builders at it -------------------------------------------------------------------------------------------

	/** One builder's tick: true if he's at the realm's mending, false to leave him to the rest of the brain. */
	static boolean tick(ServerLevel level, Worker b) {
		PathfinderMob mob = b.mob();
		int f = b.factionId();
		Work work = WORK.get(f);
		Walk walk = ON.get(mob.getUUID());
		if (work == null || work.done() || b.isCarrying() || Sieges.of(f) != null || level != Factions.level(level.getServer())
			|| !Royals.daytime(level) || mob.getLastHurtByMob() != null && b.ticksAlive() - mob.getLastHurtByMobTimestamp() < FLEE_TICKS) {
			if (walk != null) {
				ON.remove(mob.getUUID());
			}
			if (work != null && work.done()) {
				finish(level, f, work);
			}
			return false;
		}
		long now = level.getGameTime();
		if (walk == null) {
			int on = 0;
			for (Iterator<Map.Entry<UUID, Walk>> it = ON.entrySet().iterator(); it.hasNext();) {
				Map.Entry<UUID, Walk> e = it.next();
				if (!(level.getEntity(e.getKey()) instanceof PathfinderMob other) || !other.isAlive()) {
					it.remove();
				} else if (e.getValue().faction == f) {
					on++;
				}
			}
			if (on >= CREW) {
				return false;
			}
			walk = new Walk(f, now);
			ON.put(mob.getUUID(), walk);
		}
		BlockPos target = pick(level, work, walk, mob);
		if (target == null) {
			ON.remove(mob.getUUID());
			return false;
		}
		b.setSite(target);
		b.setTask("mending the city wall");
		BlockPos stand = standFor(level, work, target);
		if (!approach(level, mob, walk, stand, now) || now < walk.actAt) {
			return true;
		}
		walk.actAt = now + ACT_TICKS;
		mob.getLookControl().setLookAt(target.getX() + 0.5, target.getY() + 0.5, target.getZ() + 0.5);
		if (act(level, b, work, f, target)) {
			b.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			walk.target = 0L;
			dirty = true;
		}
		return true;
	}

	/**
	 * The spot {@code walk}'s builder sees to next: the one he's at, else the nearest of the next few in order (the earth
	 * from the top down, the masonry from the bottom up, the gates last) that no other builder has.
	 */
	private static @Nullable BlockPos pick(ServerLevel level, Work work, Walk walk, PathfinderMob mob) {
		if (walk.target != 0L && (work.earth.containsKey(walk.target) || work.blocks.containsKey(walk.target) || work.gates.contains(walk.target))) {
			return BlockPos.of(walk.target);
		}
		List<Long> order = new ArrayList<>();
		if (!work.earth.isEmpty()) {
			order.addAll(work.earth.keySet());
			order.sort((a, b) -> Integer.compare(BlockPos.getY(b), BlockPos.getY(a)));
		} else if (!work.blocks.isEmpty()) {
			order.addAll(work.blocks.keySet());
			order.sort((a, b) -> Integer.compare(BlockPos.getY(a), BlockPos.getY(b)));
		} else {
			order.addAll(work.gates);
		}
		long best = 0L;
		double bestD = Double.MAX_VALUE;
		int looked = 0;
		for (long key : order) {
			if (taken(key, mob.getUUID())) {
				continue;
			}
			BlockPos p = BlockPos.of(key);
			double d = mob.distanceToSqr(p.getX() + 0.5, p.getY(), p.getZ() + 0.5);
			if (d < bestD) {
				bestD = d;
				best = key;
			}
			if (++looked >= LOOK_AHEAD) {
				break;
			}
		}
		if (best == 0L && !order.isEmpty()) {
			best = order.getFirst();
		}
		walk.target = best;
		walk.best = Double.MAX_VALUE;
		walk.improvedAt = level.getGameTime();
		return best == 0L ? null : BlockPos.of(best);
	}

	private static boolean taken(long key, UUID by) {
		for (Map.Entry<UUID, Walk> e : ON.entrySet()) {
			if (!e.getKey().equals(by) && e.getValue().target == key) {
				return true;
			}
		}
		return false;
	}

	/** Where a builder stands to see to {@code target}: at the scaffold's foot while it's up, else by the spot. */
	private static BlockPos standFor(ServerLevel level, Work work, BlockPos target) {
		if (work.scaffoldAt != 0L && work.earth.isEmpty() && !work.blocks.isEmpty()) {
			BlockPos col = BlockPos.of(work.scaffoldAt);
			return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(col.getX(), 0, col.getZ()));
		}
		return target;
	}

	/** Walks toward {@code to}; true once within reach. Stuck too long: a puff of smoke, and he's there. */
	private static boolean approach(ServerLevel level, PathfinderMob mob, Walk walk, BlockPos to, long now) {
		double dx = to.getX() + 0.5 - mob.getX(), dz = to.getZ() + 0.5 - mob.getZ();
		double flat = Math.sqrt(dx * dx + dz * dz);
		if (flat <= WORK_REACH) {
			mob.getNavigation().stop();
			return true;
		}
		if (flat < walk.best - 0.5) {
			walk.best = flat;
			walk.improvedAt = now;
		}
		if (now - walk.improvedAt > STUCK_TICKS) {
			BlockPos at = Construction.standable(level, to, 4);
			level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 1.0, mob.getZ(), 12, 0.3, 0.5, 0.3, 0.02);
			mob.getNavigation().stop();
			mob.teleportTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
			level.sendParticles(ParticleTypes.POOF, at.getX() + 0.5, at.getY() + 1.0, at.getZ() + 0.5, 12, 0.3, 0.5, 0.3, 0.02);
			walk.best = Double.MAX_VALUE;
			walk.improvedAt = now;
			return false;
		}
		if (now >= walk.repathAt || mob.getNavigation().isDone()) {
			walk.repathAt = now + REPATH_TICKS;
			BlockPos leg = flat > LEG ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				BlockPos.containing(mob.getX() + dx / flat * LEG, mob.getY(), mob.getZ() + dz / flat * LEG)) : to;
			mob.getNavigation().moveTo(leg.getX() + 0.5, leg.getY(), leg.getZ() + 0.5, WALK_SPEED);
		}
		return false;
	}

	/** A turn's work at {@code target}: true if something was done (a block laid or dug, a turn on a gate). */
	private static boolean act(ServerLevel level, Worker b, Work work, int f, BlockPos target) {
		long key = target.asLong();
		if (!Loaded.made(level, target)) {
			return false;
		}
		BlockState earth = work.earth.get(key);
		if (earth != null) {
			work.earth.remove(key);
			if (level.getBlockState(target).is(Blocks.COARSE_DIRT)) {
				level.setBlock(target, dugOut(earth), Block.UPDATE_ALL);
				level.playSound(null, target, SoundEvents.GRAVEL_BREAK, SoundSource.BLOCKS, 1.0F, 0.8F);
				return true;
			}
			return false;
		}
		BlockState block = work.blocks.get(key);
		if (block != null) {
			BlockState here = level.getBlockState(target);
			if (!here.canBeReplaced() && !here.is(Blocks.SCAFFOLDING)) {
				// (someone has put something there since: let be)
				work.blocks.remove(key);
				return false;
			}
			if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(target), LivingEntity::isAlive).isEmpty()) {
				return false;
			}
			Faction realm = Factions.get(level.getServer(), f);
			if (realm == null || !stone(level, realm, block)) {
				b.setTask("waiting for stone to mend the city wall");
				return false;
			}
			scaffold(level, work, target.getY());
			work.blocks.remove(key);
			level.setBlock(target, block, Block.UPDATE_ALL);
			level.playSound(null, target, block.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1.0F, 0.8F);
			return true;
		}
		if (work.gates.contains(key)) {
			level.playSound(null, target, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.6F, 0.8F);
			if (++work.gateActs >= GATE_ACTS) {
				work.gateActs = 0;
				work.gates.remove(key);
				Faction realm = Factions.get(level.getServer(), f);
				if (realm != null) {
					unbreak(level, realm, key);
				}
			}
			return true;
		}
		return false;
	}

	/** Whatever was there before the earth went in: water if it was a spring of it, else air. */
	private static BlockState dugOut(BlockState was) {
		return was.getFluidState().isSource() ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState();
	}

	/** Gate {@code key} of {@code f}'s city hung again. */
	private static void unbreak(ServerLevel level, Faction f, long key) {
		CityWalls.Wall wall = CityGates.wall(level, f);
		if (wall == null) {
			return;
		}
		for (int g = 0; g < wall.plan.gateCount(); g++) {
			if (CityGates.gateKey(level, f, g) == key) {
				CityGates.mended(level, f, g);
			}
		}
	}

	/**
	 * The stone (or timber) for {@code block} out of realm {@code f}'s stores: true if there was some, or (an NPC realm's
	 * masons quarry their own) none was needed.
	 */
	private static boolean stone(ServerLevel level, Faction f, BlockState block) {
		boolean timber = block.is(BlockTags.PLANKS) || block.is(BlockTags.LOGS) || block.is(BlockTags.WOODEN_SLABS)
			|| block.is(BlockTags.WOODEN_STAIRS) || block.is(BlockTags.WOODEN_FENCES) || block.is(BlockTags.WOODEN_TRAPDOORS);
		ItemStack taken = Storage.take(level, f, timber ? s -> s.is(ItemTags.PLANKS) : WalledTowns::wallStone, 1);
		return !taken.isEmpty() || Crowns.sovereign(level.getServer(), f) == null;
	}

	/** The scaffold against the wall's inner face raised to stand under a block at {@code y}. */
	private static void scaffold(ServerLevel level, Work work, int y) {
		if (work.scaffoldAt == 0L) {
			return;
		}
		BlockPos col = BlockPos.of(work.scaffoldAt);
		BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(col.getX(), 0, col.getZ()));
		for (int h = ground.getY(); h < y - 1; h++) {
			BlockPos p = new BlockPos(col.getX(), h, col.getZ());
			BlockState here = level.getBlockState(p);
			if (here.isAir()) {
				work.scaffold.put(p.asLong(), here);
				level.setBlock(p, Blocks.SCAFFOLDING.defaultBlockState(), Block.UPDATE_ALL);
			} else if (!here.is(Blocks.SCAFFOLDING)) {
				break;
			}
		}
	}

	/** {@code f}'s mending done: the scaffold comes down, and it's out of the books. */
	private static void finish(ServerLevel level, int f, Work work) {
		for (Iterator<Map.Entry<Long, BlockState>> it = work.scaffold.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Long, BlockState> e = it.next();
			BlockPos p = BlockPos.of(e.getKey());
			if (!Loaded.made(level, p)) {
				continue;
			}
			it.remove();
			if (level.getBlockState(p).is(Blocks.SCAFFOLDING)) {
				level.setBlock(p, e.getValue(), Block.UPDATE_CLIENTS);
			}
		}
		if (work.scaffold.isEmpty()) {
			WORK.remove(f);
			ON.values().removeIf(w -> w.faction == f);
		}
		dirty = true;
	}

	// ---- left too long ----------------------------------------------------------------------------------------------

	/** Work no builder has come to in {@link #MEND_DAYS} days is put right as its land loads, out of sight; done work's scaffold comes down. */
	private static void overdue(ServerLevel level) {
		long now = level.getGameTime();
		for (Map.Entry<Integer, Work> e : List.copyOf(WORK.entrySet())) {
			Work w = e.getValue();
			int f = e.getKey();
			Faction realm = Factions.get(level.getServer(), f);
			if (realm == null || realm.fallen()) {
				// (the realm's gone: nobody mends it)
				WORK.remove(f);
				dirty = true;
				continue;
			}
			if (w.done()) {
				finish(level, f, w);
				continue;
			}
			if (now - w.since < MEND_DAYS * 24000L || Sieges.of(f) != null) {
				continue;
			}
			putRight(level, w.earth, true);
			putRight(level, w.blocks, false);
			for (Iterator<Long> it = w.gates.iterator(); it.hasNext();) {
				long key = it.next();
				BlockPos p = BlockPos.of(key);
				if (Loaded.made(level, p) && unseen(level, p)) {
					it.remove();
					unbreak(level, realm, key);
					dirty = true;
				}
			}
		}
	}

	private static void putRight(ServerLevel level, Map<Long, BlockState> spots, boolean earth) {
		for (Iterator<Map.Entry<Long, BlockState>> it = spots.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Long, BlockState> e = it.next();
			BlockPos p = BlockPos.of(e.getKey());
			if (!Loaded.made(level, p) || !unseen(level, p)) {
				continue;
			}
			it.remove();
			dirty = true;
			if (earth) {
				if (level.getBlockState(p).is(Blocks.COARSE_DIRT)) {
					level.setBlock(p, dugOut(e.getValue()), Block.UPDATE_CLIENTS);
				}
			} else {
				SiegeScars.mend(level, p, e.getValue());
			}
		}
	}

	private static boolean unseen(ServerLevel level, BlockPos p) {
		return level.getNearestPlayer(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, UNSEEN, false) == null;
	}
}
