package com.jaymoskingdoms;

import com.jaymoskingdoms.disasters.Tornado;
import com.jaymoskingdoms.disasters.Tornadoes;
import com.jaymoskingdoms.fight.blasts.Collapse;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Storm cellars (Andy's Disasterpiece picks, n-cellar; our own twist). A settlement in tornado country
 * ({@link #TORNADO_COUNTRY}: plains, savanna, meadow) has its builders put up a storm cellar by the houses: a stone pad
 * with a lamp post at two corners and a wooden hatch in its middle, and, once they've laid that, a stone room dug under it,
 * {@link #DEPTH} down a ladder like the speakeasy's ({@link Speakeasy#LADDER_FACING}), benches along its walls, hay and a
 * cauldron of water at the back. Like the plains windmill ({@link TownNeeds}) it's staked as a project of its own, and
 * finished whole if no player is near it.
 * <p>When a funnel comes (the town's horn, {@code StormHorns}, or the funnel itself near, {@code Tornadoes#shelter}),
 * the hatch is thrown open and everyone round it runs for it ({@link #take}) instead of home: they step into the hole and
 * go down the ladder. The nearest guard holds the hatch, calling them in; once nobody else is coming, or the funnel is
 * nearly on it, he goes down after them and the hatch is shut on the storm (anyone still outside finds other cover).
 * When no funnel has been near for {@link #CALM} ticks, the hatch opens again and they climb out one by one, and go to
 * dig through the wreck: the blocks the tornado threw down round the town ({@link Tornadoes#WRECK}), each pulled out
 * and put in the town's storehouse, a few each, then home.
 */
public final class StormCellars {
	public static final String ID = "storm_cellar";
	/** Where tornadoes come often enough for a town to dig a cellar. */
	static final TagKey<Biome> TORNADO_COUNTRY = TagKey.create(Registries.BIOME, JaymosKingdoms.id("tornado_country"));
	/** How often (ticks) each loaded settlement is looked at for a cellar it lacks; one with no site for it waits this long. */
	static final int EVERY = 600;
	static final long NO_SITE_WAIT = 24_000L;
	/** A cellar is finished at once only while no player is this near (blocks). */
	static final double HIDE_RANGE = 48.0;
	/** Its floor is this far under the hatch, tried this much deeper (so many times) where the ground there is someone's. */
	static final int DEPTH = 8, DEEPER = 3, TRIES = 3;
	/** Its room inside: this far each side of the ladder (x), this long (z, from the ladder's row), this high. */
	static final int HALF_WIDTH = 2, LENGTH = 5, HEIGHT = 3;
	/** Folk this near a cellar (blocks) run for it. */
	static final double REACH = 80.0;
	/** A funnel this near keeps it in use (blocks); this near and the hatch is shut on it; gone this long (ticks), they come out. */
	static final double STORM_RANGE = 300.0, SHUT_NEAR = 56.0;
	static final int CALM = 300;
	/** Walking: how near the hatch (blocks) they're pulled over the hole, and how hard; how often their way is set again. */
	static final double PULL_NEAR = 2.2, PULL = 0.12;
	static final int WALK_EVERY = 20;
	/** How long they're kept under cover each time it's renewed (ticks), and how often it's renewed. */
	static final int KEEP = 1200, KEEP_EVERY = 200;
	/** The guard: looked for this far off (blocks); goes down once nobody's come for this long (ticks); has this long to get in before it's shut anyway. */
	static final double GUARD_FROM = 64.0;
	static final int GUARD_WAIT = 80, SHUT_LATEST = 200;
	/** Coming up: one starts climbing this often (ticks), so many on the ladder at once, how fast. */
	static final int CLIMB_EVERY = 25, CLIMBING_MOST = 2;
	static final double CLIMB = 0.2;
	/** Clearing the wreck: thrown blocks this near the hatch (blocks), so many each, one pulled out this often (ticks), from this near. */
	static final double WRECK_NEAR = 48.0, PULL_FROM = 2.6;
	static final int WRECK_EACH = 5, WRECK_EVERY = 30, WRECK_GIVE_UP = 600;
	/** Cellars with nobody in them are looked in this often (ticks), in case anyone's been left down there. */
	static final int SWEEP = 200;
	/** Lines: the guard's at the hatch, and theirs coming out (lang {@code talk.jaymoskingdoms.cellar_guard.<n>}, {@code .cellar_out.<n>}). */
	static final int GUARD_LINES = 3, OUT_LINES = 4, OUT_CALLERS = 2;
	static final double HEARD = 24.0;

	/** Each settlement's cellar hatch (by faction id). */
	static final AttachmentType<Map<String, BlockPos>> CELLARS = AttachmentRegistry.create(JaymosKingdoms.id("storm_cellars"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	/** A cellar in use: who's coming, who's in, who's climbing out, its guard, and how it stands. */
	private static final class Shelter {
		final int faction;
		final BlockPos hatch;
		final int floor;
		final Set<UUID> coming = new LinkedHashSet<>(), in = new LinkedHashSet<>(), climbing = new LinkedHashSet<>();
		@Nullable UUID guard;
		boolean guardSpoke, shut, opened;
		long stormy, lastComing, doneHolding = -1L, lastClimb, lastKeep;
		int calledOut, spot;

		Shelter(int faction, BlockPos hatch, int floor, long stormy) {
			this.faction = faction;
			this.hatch = hatch;
			this.floor = floor;
			this.stormy = stormy;
		}
	}

	/** Who's out clearing the wreck: their cellar's town, the block they're after, how many they've pulled, since when. */
	private static final class Clearer {
		final int faction;
		final BlockPos hatch;
		@Nullable BlockPos at;
		int pulled;
		long since, last;

		Clearer(int faction, BlockPos hatch, long now) {
			this.faction = faction;
			this.hatch = hatch;
			this.since = now;
		}
	}

	private static final Map<BlockPos, Shelter> ACTIVE = new HashMap<>();
	private static final Map<UUID, Clearer> CLEARING = new HashMap<>();
	private static final Map<Integer, Long> NO_SITE = new HashMap<>();
	/** A search for a cellar's site ran out of its share of a tick ({@link Planner#BUDGET_NANOS}): gone on with next tick. */
	private static boolean searching;

	private StormCellars() {
	}

	/** The cellar in every settlement's catalogue, built only where a town in tornado country lacks one ({@link #build}). */
	static void registerCatalogue() {
		for (FactionType type : new FactionType[] {FactionType.KINGDOM, FactionType.FIEFDOM, FactionType.VILLAGE}) {
			Blueprint.register(type, new Blueprint.Entry(ID, (level, faction, variant) -> design(Buildings.Kit.of(level, faction, variant, variant)), 1,
				Integer.MAX_VALUE));
		}
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StormCellars::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACTIVE.clear();
			CLEARING.clear();
			NO_SITE.clear();
			searching = false;
		});
	}

	// ---- the building ---------------------------------------------------------------------------------------------------

	/** What the builders lay (5 x 5, its door side north): a stone pad, its edge the town's road, lamp posts at two corners. */
	static Blueprint design(Buildings.Kit k) {
		Buildings.Sketch s = new Buildings.Sketch(ID, 5, 5, 3);
		BlockState stone = k.pick(k.p.wall(), k.p.mossy(), k.p.cracked());
		for (int x = 0; x < 5; x++) {
			for (int z = 0; z < 5; z++) {
				boolean edge = x == 0 || x == 4 || z == 0 || z == 4;
				s.set(x, 0, z, edge ? k.road : stone);
			}
		}
		// the hatch's place: planks until the cellar under it is dug ({@link #built})
		s.set(2, 0, 2, k.p.planks());
		for (int[] c : new int[][] {{1, 1}, {3, 1}, {1, 3}, {3, 3}}) {
			s.set(c[0], 1, c[1], k.p.fence());
		}
		s.set(1, 2, 1, Blocks.LANTERN.defaultBlockState());
		s.set(3, 2, 3, Blocks.LANTERN.defaultBlockState());
		return s.done();
	}

	/** The builders finished something ({@link Construction}): if it's the cellar's pad, the cellar is dug under it. */
	static void built(ServerLevel level, Faction f, String entry, BlockPos min, BlockPos max) {
		if (!entry.equals(ID)) {
			return;
		}
		BlockPos hatch = new BlockPos(Math.floorDiv(min.getX() + max.getX(), 2), min.getY(), Math.floorDiv(min.getZ() + max.getZ(), 2));
		for (int i = 0, depth = DEPTH; i < TRIES; i++, depth += DEEPER) {
			if (fits(level, hatch, depth)) {
				dig(level, hatch, depth);
				Map<String, BlockPos> all = new HashMap<>(level.getAttachedOrElse(CELLARS, Map.of()));
				all.put(Integer.toString(f.id()), hatch);
				level.setAttached(CELLARS, Map.copyOf(all));
				JaymosKingdoms.LOGGER.info("{} dug its storm cellar at {}", f.name(), hatch);
				return;
			}
		}
		JaymosKingdoms.LOGGER.info("{} laid a storm cellar's pad at {} but there was no room under it", f.name(), hatch);
	}

	/** Room under {@code hatch} for a cellar {@code depth} down: nothing anyone built or keeps there, and not at the world's floor. */
	private static boolean fits(ServerLevel level, BlockPos hatch, int depth) {
		int fy = hatch.getY() - depth;
		if (fy <= level.getMinY() + 2) {
			return false;
		}
		int hx = hatch.getX(), hz = hatch.getZ();
		for (BlockPos p : BlockPos.betweenClosed(hx - HALF_WIDTH - 1, fy, hz - 1, hx + HALF_WIDTH + 1, hatch.getY() - 1, hz + LENGTH)) {
			boolean shaft = Math.abs(p.getX() - hx) + Math.abs(p.getZ() - hz) <= 1;
			if (p.getY() > fy + HEIGHT + 1 && !shaft) {
				continue;
			}
			BlockState state = level.getBlockState(p);
			if (level.getBlockEntity(p) != null || !state.isAir() && Collapse.built(level, p, state)) {
				return false;
			}
		}
		return true;
	}

	/** Digs and fits out the cellar {@code depth} under {@code hatch}, and fits the hatch. */
	private static void dig(ServerLevel level, BlockPos hatch, int depth) {
		RandomSource random = level.getRandom();
		int hx = hatch.getX(), hz = hatch.getZ(), gy = hatch.getY(), fy = gy - depth, top = fy + HEIGHT + 1;
		// the shell: plank floor, stone walls and ceiling, the inside cleared
		for (int x = hx - HALF_WIDTH - 1; x <= hx + HALF_WIDTH + 1; x++) {
			for (int z = hz - 1; z <= hz + LENGTH; z++) {
				for (int y = fy; y <= top; y++) {
					boolean edge = x == hx - HALF_WIDTH - 1 || x == hx + HALF_WIDTH + 1 || z == hz - 1 || z == hz + LENGTH || y == fy || y == top;
					set(level, x, y, z, !edge ? Blocks.AIR.defaultBlockState() : y == fy ? Blocks.SPRUCE_PLANKS.defaultBlockState() : stone(random));
				}
			}
		}
		// the shaft: stone round it, a ladder down its north side, the hatch over it
		for (int y = top; y < gy; y++) {
			set(level, hx - 1, y, hz, stone(random));
			set(level, hx + 1, y, hz, stone(random));
			set(level, hx, y, hz - 1, stone(random));
			set(level, hx, y, hz + 1, stone(random));
		}
		for (int y = fy + 1; y < gy; y++) {
			set(level, hx, y, hz, Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Speakeasy.LADDER_FACING));
		}
		set(level, hx, gy, hz, Blocks.SPRUCE_TRAPDOOR.defaultBlockState().setValue(TrapDoorBlock.HALF, Half.TOP).setValue(TrapDoorBlock.OPEN, false)
			.setValue(TrapDoorBlock.FACING, Speakeasy.LADDER_FACING));
		int y1 = fy + 1;
		// benches down both sides, their backs to the walls
		for (int z = hz + 1; z <= hz + LENGTH - 2; z++) {
			set(level, hx - HALF_WIDTH, y1, z, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
			set(level, hx + HALF_WIDTH, y1, z, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.EAST));
		}
		// hay to lie on and water at the back, lamps hung from the ceiling
		int back = hz + LENGTH - 1;
		set(level, hx - HALF_WIDTH, y1, back, Blocks.HAY_BLOCK.defaultBlockState());
		set(level, hx - HALF_WIDTH + 1, y1, back, Blocks.HAY_BLOCK.defaultBlockState());
		set(level, hx + HALF_WIDTH, y1, back, Blocks.WATER_CAULDRON.defaultBlockState().setValue(LayeredCauldronBlock.LEVEL, LayeredCauldronBlock.MAX_FILL_LEVEL));
		BlockState hung = Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true);
		set(level, hx - 1, fy + HEIGHT, hz + 2, hung);
		set(level, hx + 1, fy + HEIGHT, back, hung);
		Speakeasy.clearWorkSites(level, room(hatch, fy));
	}

	private static AABB room(BlockPos hatch, int floor) {
		return new AABB(hatch.getX() - HALF_WIDTH, floor + 1, hatch.getZ(), hatch.getX() + HALF_WIDTH + 1, floor + 1 + HEIGHT, hatch.getZ() + LENGTH);
	}

	private static void set(ServerLevel level, int x, int y, int z, BlockState state) {
		level.setBlock(new BlockPos(x, y, z), state, Block.UPDATE_CLIENTS);
	}

	private static BlockState stone(RandomSource random) {
		float r = random.nextFloat();
		return r < 0.2F ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : r < 0.32F ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState()
			: Blocks.STONE_BRICKS.defaultBlockState();
	}

	/** Settlements in tornado country without a cellar get one: staked for their builders, finished whole if nobody's near. */
	private static void build(ServerLevel level, long now) {
		Map<String, BlockPos> cellars = level.getAttachedOrElse(CELLARS, Map.of());
		for (Faction f : Factions.all(level.getServer())) {
			if (f.fallen() || f.type() == FactionType.BARBARIAN || cellars.containsKey(Integer.toString(f.id())) || !level.isPositionEntityTicking(f.seat())
				|| !level.getBiome(f.seat()).is(TORNADO_COUNTRY) || now - NO_SITE.getOrDefault(f.id(), -NO_SITE_WAIT) < NO_SITE_WAIT) {
				continue;
			}
			Works.Site works = Works.of(level.getServer(), f.id());
			if (works.built().stream().anyMatch(b -> b.entry().equals(ID))) {
				// its pad stands but there was no room under it: not again
				continue;
			}
			Works.Project project = null;
			for (Works.Project p : works.projects()) {
				if (p.entry().equals(ID)) {
					project = p;
				}
			}
			if (project == null) {
				Planner.Result sited = Planner.plan(level, f, true, ID, System.nanoTime() + Planner.BUDGET_NANOS);
				if (sited.unfinished()) {
					searching = true;
					return;
				}
				project = sited.project();
				if (project == null) {
					NO_SITE.put(f.id(), now);
					continue;
				}
			}
			Planner.Layout l = Construction.layout(level, f, project);
			if (l != null && Loaded.made(level, l.min().getX() - 1, l.min().getZ() - 1, l.max().getX() + 1, l.max().getZ() + 1)
				&& !Raids.playerNear(level, l.min().offset(l.width() / 2, 0, l.depth() / 2), HIDE_RANGE)) {
				Construction.finishNow(level, f, project);
			}
			// one a check
			return;
		}
	}

	// ---- taking shelter ------------------------------------------------------------------------------------------------

	/**
	 * Where {@code mob} runs in a tornado: the hatch of the cellar near it (the spot beside it, or the hatch's post for the
	 * guard holding it), or its place inside if it's already down there. Null if there's no cellar near it, or its hatch
	 * is shut, or it's done with: then it runs home or away as before.
	 */
	public static @Nullable BlockPos take(ServerLevel level, PathfinderMob mob, long now) {
		Map<String, BlockPos> cellars = level.getAttachedOrElse(CELLARS, Map.of());
		if (cellars.isEmpty() || mob.isBaby() && !(mob instanceof Villager)) {
			return null;
		}
		BlockPos hatch = null;
		int faction = -1;
		double best = REACH * REACH;
		for (Map.Entry<String, BlockPos> e : cellars.entrySet()) {
			double d = e.getValue().distToCenterSqr(mob.position());
			if (d < best) {
				best = d;
				hatch = e.getValue();
				faction = Integer.parseInt(e.getKey());
			}
		}
		if (hatch == null || !Loaded.made(level, hatch)) {
			return null;
		}
		Shelter s = ACTIVE.get(hatch);
		if (s == null) {
			int floor = floor(level, hatch);
			if (floor == Integer.MIN_VALUE) {
				return null;
			}
			s = new Shelter(faction, hatch, floor, now);
			ACTIVE.put(hatch, s);
		}
		UUID id = mob.getUUID();
		if (s.in.contains(id)) {
			return inside(s, id);
		}
		if (s.shut || now - s.stormy >= CALM || s.climbing.contains(id)) {
			return null;
		}
		s.stormy = now;
		if (id.equals(s.guard) && s.doneHolding < 0L) {
			return post(s);
		}
		if (s.coming.add(id)) {
			s.lastComing = now;
		}
		return door(s);
	}

	/** The floor under {@code hatch}: the first block under its ladder that isn't ladder; MIN_VALUE if there's no ladder. */
	private static int floor(ServerLevel level, BlockPos hatch) {
		BlockPos.MutableBlockPos p = hatch.below().mutable();
		if (!level.getBlockState(p).is(Blocks.LADDER)) {
			return Integer.MIN_VALUE;
		}
		while (level.getBlockState(p).is(Blocks.LADDER) && p.getY() > level.getMinY()) {
			p.move(Direction.DOWN);
		}
		return p.getY();
	}

	/** Beside the hatch, on the pad (the side the ladder faces): where they make for before stepping in. */
	private static BlockPos door(Shelter s) {
		return s.hatch.relative(Speakeasy.LADDER_FACING).above();
	}

	/** Where the guard stands holding the hatch. */
	private static BlockPos post(Shelter s) {
		return s.hatch.relative(Speakeasy.LADDER_FACING.getClockWise()).above();
	}

	/** A place on the benches for {@code id}. */
	private static BlockPos inside(Shelter s, UUID id) {
		int i = Math.floorMod(id.hashCode(), (LENGTH - 2) * 2);
		int x = s.hatch.getX() + (i % 2 == 0 ? -1 : 1), z = s.hatch.getZ() + 1 + i / 2;
		return new BlockPos(x, s.floor + 1, z);
	}

	private static boolean down(Shelter s, Entity e) {
		return e.getY() < s.hatch.getY() - 1.5 && e.getY() >= s.floor && room(s.hatch, s.floor).inflate(0.5, 0.0, 0.5).contains(e.position().add(0.0, 0.1, 0.0));
	}

	private static Vec3 column(Shelter s) {
		return Vec3.atBottomCenterOf(s.hatch);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!ACTIVE.isEmpty()) {
			ACTIVE.values().removeIf(s -> !run(level, s, now));
		}
		if (!CLEARING.isEmpty()) {
			clear(level, now);
		}
		if (now % SWEEP == 0) {
			sweep(level, now);
		}
		if (searching || now % EVERY == 0) {
			searching = false;
			build(level, now);
		}
	}

	/** One tick of a cellar in use. False once it's done with. */
	private static boolean run(ServerLevel level, Shelter s, long now) {
		if (!level.isPositionEntityTicking(s.hatch)) {
			return true;
		}
		Tornado t = Tornadoes.funnelNear(s.hatch.getX() + 0.5, s.hatch.getZ() + 0.5, STORM_RANGE);
		if (t != null) {
			s.stormy = now;
		}
		if (now - s.stormy < CALM) {
			shelter(level, s, t, now);
			return true;
		}
		return out(level, s, now);
	}

	/** While the funnel is about: the hatch open, folk coming in, the guard holding it; then shut. */
	private static void shelter(ServerLevel level, Shelter s, @Nullable Tornado t, long now) {
		if (!s.shut && !s.opened) {
			s.opened = open(level, s.hatch);
		}
		Vec3 c = column(s);
		for (Iterator<UUID> it = s.coming.iterator(); it.hasNext();) {
			UUID id = it.next();
			PathfinderMob m = level.getEntity(id) instanceof PathfinderMob p && p.isAlive() && !Downed.isDowned(p) ? p : null;
			if (m == null) {
				it.remove();
				continue;
			}
			if (down(s, m)) {
				it.remove();
				s.in.add(id);
				keep(level, s, m, now);
				continue;
			}
			if (s.shut) {
				// shut out: it finds other cover
				it.remove();
				continue;
			}
			double dx = c.x - m.getX(), dz = c.z - m.getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (m.getY() <= s.hatch.getY() - 0.5 && d < 1.0) {
				// in the shaft: it lets the ladder take it down, and doesn't try to climb back out to where it was going
				m.getNavigation().stop();
				m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				m.setDeltaMovement(dx * 0.5, m.getDeltaMovement().y, dz * 0.5);
			} else if (d < PULL_NEAR && m.getY() > s.hatch.getY() - 0.5 && m.getY() < s.hatch.getY() + 2.5) {
				// over the edge and in: the ladder takes it down
				m.getNavigation().stop();
				m.setDeltaMovement(d > 0.05 ? dx / d * PULL : 0.0, m.getDeltaMovement().y, d > 0.05 ? dz / d * PULL : 0.0);
			} else if ((now + m.getId()) % WALK_EVERY == 0) {
				walk(m, door(s), 0.9F);
			}
		}
		if (now - s.lastKeep >= KEEP_EVERY) {
			s.lastKeep = now;
			for (UUID id : s.in) {
				if (level.getEntity(id) instanceof PathfinderMob m && m.isAlive()) {
					keep(level, s, m, now);
				}
			}
		}
		if (s.shut) {
			return;
		}
		PathfinderMob guard = guard(level, s);
		boolean near = t != null && Math.hypot(t.x - c.x, t.z - c.z) < SHUT_NEAR;
		if (s.doneHolding < 0L) {
			if (guard != null && (now + guard.getId()) % WALK_EVERY == 0) {
				walk(guard, post(s), 1.0F);
				if (!s.guardSpoke && guard.blockPosition().closerThan(post(s), 3.0)) {
					s.guardSpoke = true;
					Speech.say(level, guard, Component.translatable("talk.jaymoskingdoms.cellar_guard." + level.getRandom().nextInt(GUARD_LINES)), Speech.GOLD, HEARD);
				}
			}
			if (near || !s.in.isEmpty() && s.coming.isEmpty() && now - s.lastComing > GUARD_WAIT) {
				// nobody else is coming (or it's on them): the guard goes down after them
				s.doneHolding = now;
				if (guard != null) {
					s.coming.add(guard.getUUID());
				}
			}
			return;
		}
		if (s.guard == null || s.in.contains(s.guard) || now - s.doneHolding > SHUT_LATEST) {
			Speakeasy.shutHatch(level, s.hatch);
			s.shut = true;
		}
	}

	/** The guard holding the hatch: the one chosen, or the nearest of the town's guards (none if there's none near). */
	private static @Nullable PathfinderMob guard(ServerLevel level, Shelter s) {
		if (s.guard != null) {
			if (level.getEntity(s.guard) instanceof PathfinderMob m && m.isAlive() && !Downed.isDowned(m)) {
				return m;
			}
			if (!s.in.contains(s.guard)) {
				s.coming.remove(s.guard);
				s.guard = null;
			}
			return null;
		}
		if (s.doneHolding >= 0L) {
			return null;
		}
		PathfinderMob best = null;
		double bestSq = GUARD_FROM * GUARD_FROM;
		for (Worker w : Workers.near(level, new AABB(s.hatch).inflate(GUARD_FROM, 24.0, GUARD_FROM),
			w -> w.mob().isAlive() && !w.mob().isBaby() && w.factionId() == s.faction && Downed.isGuard(w.mob()) && !Downed.isDowned(w.mob()))) {
			double d = w.mob().distanceToSqr(Vec3.atCenterOf(s.hatch));
			if (d < bestSq && !s.in.contains(w.mob().getUUID())) {
				bestSq = d;
				best = w.mob();
			}
		}
		if (best != null) {
			s.guard = best.getUUID();
			s.coming.remove(s.guard);
		}
		return best;
	}

	/** It stays down there, on its bench. */
	private static void keep(ServerLevel level, Shelter s, PathfinderMob m, long now) {
		BlockPos spot = inside(s, m.getUUID());
		if (m instanceof Villager v) {
			Frights.takeCover(level, v, spot, now + KEEP);
		}
		walk(m, spot, 0.6F);
	}

	/** The storm's past: the hatch opened, and they climb out one at a time. False once they're all out (and it's shut). */
	private static boolean out(ServerLevel level, Shelter s, long now) {
		if (s.shut || !s.opened) {
			s.opened = open(level, s.hatch);
			s.shut = false;
		}
		s.coming.clear();
		Vec3 c = column(s);
		int gy = s.hatch.getY();
		for (Iterator<UUID> it = s.climbing.iterator(); it.hasNext();) {
			UUID id = it.next();
			if (!(level.getEntity(id) instanceof PathfinderMob m) || !m.isAlive()) {
				it.remove();
				continue;
			}
			double dx = c.x - m.getX(), dz = c.z - m.getZ(), d = Math.sqrt(dx * dx + dz * dz);
			if (m.getY() >= gy + 1.05) {
				// up and out, onto the pad
				Direction off = Speakeasy.LADDER_FACING;
				m.setDeltaMovement(off.getStepX() * 0.3, 0.1, off.getStepZ() * 0.3);
				m.fallDistance = 0.0;
				it.remove();
				cameUp(level, s, m, now);
			} else if (d > 0.4 && m.getY() < s.floor + 1.5) {
				// across the room to the ladder's foot
				if ((now + m.getId()) % 10 == 0) {
					m.getNavigation().moveTo(c.x, s.floor + 1, c.z, 0.7);
				}
				if (d < 1.6) {
					m.setDeltaMovement(dx / d * PULL, m.getDeltaMovement().y, dz / d * PULL);
				}
			} else {
				// up the ladder
				m.getNavigation().stop();
				m.setDeltaMovement(dx * 0.5, CLIMB, dz * 0.5);
				m.fallDistance = 0.0;
			}
		}
		if (s.climbing.size() < CLIMBING_MOST && now - s.lastClimb >= CLIMB_EVERY && !s.in.isEmpty()) {
			UUID next = s.in.iterator().next();
			s.in.remove(next);
			if (level.getEntity(next) instanceof PathfinderMob m && m.isAlive() && down(s, m)) {
				s.climbing.add(next);
				s.lastClimb = now;
				Frights.calm(next);
			}
		}
		if (s.in.isEmpty() && s.climbing.isEmpty()) {
			Speakeasy.shutHatch(level, s.hatch);
			return false;
		}
		return true;
	}

	/** Out of the cellar: a few call out, and they go to clear the wreck. */
	private static void cameUp(ServerLevel level, Shelter s, PathfinderMob m, long now) {
		if (s.calledOut < OUT_CALLERS && m instanceof Villager && !m.isBaby()) {
			s.calledOut++;
			Speech.say(level, m, Component.translatable("talk.jaymoskingdoms.cellar_out." + level.getRandom().nextInt(OUT_LINES)), Speech.GOLD, HEARD);
		}
		if (!m.isBaby()) {
			CLEARING.put(m.getUUID(), new Clearer(s.faction, s.hatch, now));
		}
	}

	/** Anyone left down a cellar nobody's using (the world was left mid-storm, someone fell in) is let out. */
	private static void sweep(ServerLevel level, long now) {
		for (Map.Entry<String, BlockPos> e : level.getAttachedOrElse(CELLARS, Map.of()).entrySet()) {
			BlockPos hatch = e.getValue();
			if (ACTIVE.containsKey(hatch) || !level.isPositionEntityTicking(hatch)
				|| Tornadoes.funnelNear(hatch.getX() + 0.5, hatch.getZ() + 0.5, STORM_RANGE) != null) {
				continue;
			}
			int floor = floor(level, hatch);
			if (floor == Integer.MIN_VALUE) {
				continue;
			}
			List<PathfinderMob> left = level.getEntitiesOfClass(PathfinderMob.class, room(hatch, floor).inflate(0.5), m -> m.isAlive() && m.getY() < hatch.getY() - 1.5
				&& !(m instanceof net.minecraft.world.entity.monster.Enemy));
			if (left.isEmpty()) {
				continue;
			}
			Shelter s = new Shelter(Integer.parseInt(e.getKey()), hatch, floor, now - CALM);
			left.forEach(m -> s.in.add(m.getUUID()));
			ACTIVE.put(hatch, s);
		}
	}

	// ---- clearing the wreck --------------------------------------------------------------------------------------------

	/** Those out clearing the wreck: each walks to the nearest thrown block lying round the town, pulls it out, and stores it. */
	private static void clear(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Clearer>> it = CLEARING.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Clearer> e = it.next();
			Clearer c = e.getValue();
			if (!(level.getEntity(e.getKey()) instanceof PathfinderMob m) || !m.isAlive() || Downed.isDowned(m) || c.pulled >= WRECK_EACH
				|| now - c.since > WRECK_GIVE_UP * (long)WRECK_EACH) {
				it.remove();
				if (level.getEntity(e.getKey()) instanceof Villager v && v.isAlive()) {
					goHome(v);
				}
				continue;
			}
			if (c.at != null && !wreck(level, c.at)) {
				c.at = null;
			}
			if (c.at == null) {
				c.at = nearestWreck(level, c, m);
				c.last = now;
				if (c.at == null) {
					c.pulled = WRECK_EACH;
					continue;
				}
			}
			if (m.blockPosition().closerThan(c.at, PULL_FROM)) {
				m.getNavigation().stop();
				m.getLookControl().setLookAt(Vec3.atCenterOf(c.at));
				if (now - c.last >= WRECK_EVERY) {
					pull(level, c, m);
					c.last = now;
				}
			} else if ((now + m.getId()) % WALK_EVERY == 0) {
				if (now - c.last > WRECK_GIVE_UP) {
					// it can't get there: the next one
					c.at = null;
					continue;
				}
				walk(m, c.at, 0.7F);
			}
		}
	}

	/** The block at {@code pos} is still wreck the tornado threw down. */
	private static boolean wreck(ServerLevel level, BlockPos pos) {
		if (!Loaded.made(level, pos)) {
			return false;
		}
		for (Tornadoes.Wreck w : Tornadoes.WRECK) {
			if (w.pos().equals(pos)) {
				return level.getBlockState(pos).is(w.block());
			}
		}
		return false;
	}

	private static @Nullable BlockPos nearestWreck(ServerLevel level, Clearer c, PathfinderMob m) {
		BlockPos best = null;
		double bestSq = Double.MAX_VALUE;
		for (Tornadoes.Wreck w : Tornadoes.WRECK) {
			BlockPos p = w.pos();
			if (!p.closerThan(c.hatch, WRECK_NEAR) || !Loaded.made(level, p) || !level.getBlockState(p).is(w.block()) || taken(p)) {
				continue;
			}
			double d = p.distSqr(m.blockPosition());
			if (d < bestSq) {
				bestSq = d;
				best = p;
			}
		}
		return best;
	}

	/** Someone else is already after it. */
	private static boolean taken(BlockPos p) {
		for (Clearer other : CLEARING.values()) {
			if (p.equals(other.at)) {
				return true;
			}
		}
		return false;
	}

	/** It pulls the block out of the wreck; it goes into the town's storehouse (or drops, if there's no room or no town). */
	private static void pull(ServerLevel level, Clearer c, PathfinderMob m) {
		BlockPos p = c.at;
		BlockState state = level.getBlockState(p);
		c.at = null;
		c.pulled++;
		Tornadoes.WRECK.removeIf(w -> w.pos().equals(p));
		if (state.isAir()) {
			return;
		}
		m.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		Item item = state.getBlock().asItem();
		Faction f = Factions.get(level.getServer(), c.faction);
		boolean stored = f != null && item != net.minecraft.world.item.Items.AIR && Storage.put(level, f, item, 1) == 0;
		level.destroyBlock(p, !stored, m);
	}

	private static void goHome(Villager v) {
		Optional<GlobalPos> home = v.getBrain().getMemoryInternal(MemoryModuleType.HOME);
		if (home != null && home.isPresent() && home.get().pos().closerThan(v.blockPosition(), REACH)) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, home.get().pos(), 0.6F, 2);
		}
	}

	// ---- small things ----------------------------------------------------------------------------------------------------

	/** The hatch thrown open (if it's a hatch still). True if it's open, or there's nothing there to shut. */
	private static boolean open(ServerLevel level, BlockPos hatch) {
		BlockState s = level.getBlockState(hatch);
		if (s.getBlock() instanceof TrapDoorBlock && !s.getValue(TrapDoorBlock.OPEN)) {
			level.setBlock(hatch, s.setValue(TrapDoorBlock.OPEN, true), Block.UPDATE_ALL);
			level.playSound(null, hatch, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F, 0.9F);
		}
		return true;
	}

	private static void walk(PathfinderMob m, BlockPos to, float speed) {
		if (m instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, to, speed, 0);
		} else {
			m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, speed + 0.3);
		}
	}
}
