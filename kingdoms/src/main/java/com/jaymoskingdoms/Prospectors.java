package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The farmstead prospector's own work (Andy's picks p1 and p2, 2026-12-10). Homesteads gives the trade ("prospector") and
 * its Prospector's Bench; the work is ours.
 * <ul>
 * <li><b>Gravel</b> (p1): of a morning they dig gravel from a riverbed or shore near camp (gravel by water) and carry it
 * home; at the bench they sift it ({@link #sift}: the sieve's sound, dust), finding flint most often and now and then a
 * nugget or raw ore, into the chests.</li>
 * <li><b>Showings</b> (p2): every {@link #SURVEY_DAYS} days they walk out to a cliff face, a cave mouth or a cut bank
 * where ore shows in the rock, tap at it, and (only where mobs may break ground: mob griefing on, no realm's land, no
 * homestead) dig a small test hole there and bring the sample home. Each showing is remembered ({@link #SEEN}); hailed,
 * they tell you roughly where they saw ore showing (what, how far, which way).</li>
 * </ul>
 */
final class Prospectors {
	static final int GRAVEL_RANGE = 40, GRAVEL_MOST = 6, SURVEY_RANGE = 64, SURVEY_DAYS = 2;
	static final long GRAVEL_FROM = 1000L, GRAVEL_TO = 4000L, SURVEY_FROM = 4000L, SURVEY_TO = 8000L;
	static final double REACH = 4.0;
	/** Gravel sifted at the bench at a go. */
	static final int SIFT = 2;
	static final int KEEP = 4;
	static final int EVERY = 40;
	static final int LINES = 3;

	/**
	 * One showing of ore a prospector saw: where, what kind ({@link #kind}), on what day, how much of it showed round there
	 * ({@link #SEAM_LOOK}), the farmstead they came from, and whether word of it has been sold to a town ({@link Seams}).
	 */
	record Sighting(BlockPos pos, String kind, long day, int size, int steading, boolean sold) {
		static final Codec<Sighting> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("pos").forGetter(Sighting::pos),
			Codec.STRING.fieldOf("kind").forGetter(Sighting::kind),
			Codec.LONG.fieldOf("day").forGetter(Sighting::day),
			Codec.INT.optionalFieldOf("size", 1).forGetter(Sighting::size),
			Codec.INT.optionalFieldOf("steading", 0).forGetter(Sighting::steading),
			Codec.BOOL.optionalFieldOf("sold", false).forGetter(Sighting::sold)).apply(i, Sighting::new));

		Sighting asSold() {
			return new Sighting(pos, kind, day, size, steading, true);
		}
	}

	/** How far round a showing they look to judge the seam (blocks). */
	static final int SEAM_LOOK = 3;

	/** On the Overworld: each prospector's last few showings, by their id. Saved. */
	static final AttachmentType<Map<String, List<Sighting>>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("ore_sightings"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Sighting.CODEC.listOf())));

	/** Day of the last gravel round and the last survey, by prospector. */
	private static final Map<UUID, long[]> DONE = new HashMap<>();

	private Prospectors() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Prospectors::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DONE.clear());
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % EVERY != 0) {
			return;
		}
		long t = Royals.timeOfDay(level);
		long day = Festivals.day(level);
		for (Steadings.Steading s : Steadings.all()) {
			for (Villager v : Steadings.folk(level, s.faction(), 0.0)) {
				if (HomesteadTrades.of(v) != HomesteadTrades.PROSPECTOR || !SteadingRounds.free(v)) {
					continue;
				}
				long[] done = DONE.computeIfAbsent(v.getUUID(), id -> new long[] {-1L, -SURVEY_DAYS});
				if (t >= GRAVEL_FROM && t < GRAVEL_TO && done[0] != day) {
					done[0] = day;
					gravelRound(level, s, v);
				} else if (t >= SURVEY_FROM && t < SURVEY_TO && day - done[1] >= SURVEY_DAYS) {
					done[1] = day;
					survey(level, s, v, day);
				}
			}
		}
	}

	/** Where they may break ground: mob griefing on, no realm's land, no homestead. */
	static boolean mayDig(ServerLevel level, BlockPos at) {
		return level.getGameRules().get(GameRules.MOB_GRIEFING) && SteadingRounds.wild(level, at);
	}

	// ---- gravel (p1) ------------------------------------------------------------------------------------------------------

	private static void gravelRound(ServerLevel level, Steadings.Steading s, Villager v) {
		BlockPos home = SteadingRounds.home(level, s, v);
		List<BlockPos> spots = new ArrayList<>();
		RandomSource random = level.getRandom();
		for (int tries = 0; tries < 120 && spots.size() < GRAVEL_MOST; tries++) {
			BlockPos column = home.offset(random.nextInt(GRAVEL_RANGE * 2 + 1) - GRAVEL_RANGE, 0, random.nextInt(GRAVEL_RANGE * 2 + 1) - GRAVEL_RANGE);
			if (!Loaded.made(level, column)) {
				continue;
			}
			// (the bed under shallow water, or the shore beside it)
			BlockPos top = level.getHeightmapPos(Heightmap.Types.OCEAN_FLOOR, column).below();
			if (level.getBlockState(top).is(Blocks.GRAVEL) && byWater(level, top) && shallow(level, top) && mayDig(level, top)
				&& spots.stream().noneMatch(p -> p.closerThan(top, 3))) {
				spots.add(top.immutable());
			}
		}
		SteadingRounds.start(level, v, s, "gravel", Beekeepers.route(home, spots), home, REACH, Items.IRON_SHOVEL, (lvl, who, r, at) -> {
			if (lvl.getBlockState(at).is(Blocks.GRAVEL) && mayDig(lvl, at)) {
				lvl.destroyBlock(at, false, who);
				r.bag.add(new ItemStack(Items.GRAVEL));
			}
		});
	}

	private static boolean byWater(ServerLevel level, BlockPos p) {
		for (BlockPos q : BlockPos.betweenClosed(p.offset(-2, 0, -2), p.offset(2, 1, 2))) {
			if (level.getFluidState(q).isSource() && level.getFluidState(q).is(net.minecraft.tags.FluidTags.WATER)) {
				return true;
			}
		}
		return false;
	}

	/** No more than a block of water over it (they wade, they don't dive). */
	private static boolean shallow(ServerLevel level, BlockPos p) {
		return level.getBlockState(p.above(2)).isAir() || level.getBlockState(p.above()).isAir();
	}

	/**
	 * (TownWork, p1) At the Prospector's Bench: {@link #SIFT} gravel from the chests through the sieve, with its sound and
	 * dust. Flint most often, now and then a nugget, rarely raw ore. False with no gravel.
	 */
	static boolean sift(ServerLevel level, @Nullable Faction f, BlockPos site) {
		if (f == null || !Storage.loaded(level, f)) {
			return false;
		}
		ItemStack gravel = Storage.take(level, f, Items.GRAVEL, SIFT);
		if (gravel.isEmpty()) {
			return false;
		}
		RandomSource random = level.getRandom();
		for (int i = 0; i < gravel.getCount(); i++) {
			float roll = random.nextFloat();
			Item found = roll < 0.55F ? Items.FLINT : roll < 0.75F ? Items.IRON_NUGGET : roll < 0.83F ? Items.GOLD_NUGGET
				: roll < 0.87F ? Items.RAW_IRON : roll < 0.90F ? Items.RAW_COPPER : roll < 0.91F ? Items.RAW_GOLD : null;
			if (found != null) {
				ItemStack left = Storage.put(level, f, new ItemStack(found));
				if (!left.isEmpty()) {
					Block.popResource(level, site.above(), left);
				}
			}
		}
		level.playSound(null, site, SoundEvents.BRUSH_GRAVEL, SoundSource.BLOCKS, 1.0F, 0.9F + random.nextFloat() * 0.2F);
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.GRAVEL.defaultBlockState()), site.getX() + 0.5, site.getY() + 1.1,
			site.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0.05);
		return true;
	}

	// ---- showings (p2) ----------------------------------------------------------------------------------------------------

	/** What kind of ore {@code state} is ("iron", "copper", ...), or null if it isn't one. */
	static @Nullable String kind(BlockState state) {
		if (state.is(BlockItemTags.COAL_ORES.block())) {
			return "coal";
		}
		if (state.is(BlockTags.IRON_ORES)) {
			return "iron";
		}
		if (state.is(BlockTags.COPPER_ORES)) {
			return "copper";
		}
		if (state.is(BlockTags.GOLD_ORES)) {
			return "gold";
		}
		if (state.is(BlockItemTags.REDSTONE_ORES.block())) {
			return "redstone";
		}
		if (state.is(BlockItemTags.LAPIS_ORES.block())) {
			return "lapis";
		}
		if (state.is(BlockItemTags.EMERALD_ORES.block())) {
			return "emerald";
		}
		if (state.is(BlockItemTags.DIAMOND_ORES.block())) {
			return "diamond";
		}
		return null;
	}

	private static void survey(ServerLevel level, Steadings.Steading s, Villager v, long day) {
		BlockPos home = SteadingRounds.home(level, s, v);
		BlockPos showing = showing(level, home);
		if (showing == null) {
			return;
		}
		SteadingRounds.start(level, v, s, "survey", List.of(showing), home, REACH, Items.IRON_PICKAXE, (lvl, who, r, at) -> {
			BlockState state = lvl.getBlockState(at);
			String kind = kind(state);
			if (kind == null) {
				return;
			}
			// (a few taps at the rock, then a test hole where it shows, if the ground may be broken)
			lvl.playSound(null, at, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1.0F, 0.8F);
			lvl.playSound(null, at, SoundEvents.STONE_HIT, SoundSource.BLOCKS, 1.0F, 1.1F);
			saw(lvl, who, new Sighting(at.immutable(), kind, day, seam(lvl, at, state.getBlock()), r.steading, false));
			if (mayDig(lvl, at)) {
				r.bag.addAll(Block.getDrops(state, lvl, at, null, who, new ItemStack(Items.IRON_PICKAXE)));
				lvl.destroyBlock(at, false, who);
				for (Direction d : Direction.values()) {
					BlockPos beside = at.relative(d);
					if (lvl.getBlockState(beside).is(BlockTags.BASE_STONE_OVERWORLD) && mayDig(lvl, beside)) {
						lvl.destroyBlock(beside, false, who);
						break;
					}
				}
			}
		});
	}

	/** Ore showing at a cliff face, a cave mouth or a cut bank near {@code home}: open to the air near the surface. */
	private static @Nullable BlockPos showing(ServerLevel level, BlockPos home) {
		RandomSource random = level.getRandom();
		BlockPos best = null;
		for (int tries = 0; tries < 80; tries++) {
			BlockPos column = home.offset(random.nextInt(SURVEY_RANGE * 2 + 1) - SURVEY_RANGE, 0, random.nextInt(SURVEY_RANGE * 2 + 1) - SURVEY_RANGE);
			if (!Loaded.made(level, column.offset(-1, 0, -1), column.offset(1, 0, 1))) {
				continue;
			}
			int surface = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column.getX(), column.getZ());
			for (int y = surface; y > surface - 16 && y > level.getMinY(); y--) {
				BlockPos p = new BlockPos(column.getX(), y, column.getZ());
				if (kind(level.getBlockState(p)) == null || !SteadingRounds.wild(level, p) || !open(level, p)) {
					continue;
				}
				if (best == null || p.distSqr(home) < best.distSqr(home)) {
					best = p;
				}
				break;
			}
		}
		return best;
	}

	/** Some side of it is open to air that sees the sky, or it's within a few blocks of the surface (a cliff, a cave mouth). */
	private static boolean open(ServerLevel level, BlockPos p) {
		for (Direction d : Direction.values()) {
			BlockPos q = p.relative(d);
			if (level.getBlockState(q).isAir() && (level.canSeeSky(q) || level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, q.getX(), q.getZ()) - q.getY() <= 6)) {
				return true;
			}
		}
		return false;
	}

	/** How many blocks of {@code ore} show within {@link #SEAM_LOOK} of {@code at}. */
	private static int seam(ServerLevel level, BlockPos at, Block ore) {
		int n = 0;
		for (BlockPos p : BlockPos.betweenClosed(at.offset(-SEAM_LOOK, -SEAM_LOOK, -SEAM_LOOK), at.offset(SEAM_LOOK, SEAM_LOOK, SEAM_LOOK))) {
			if (level.getBlockState(p).is(ore)) {
				n++;
			}
		}
		return n;
	}

	/** (Seams) Word of {@code s} sold: kept as sold among {@code v}'s showings. */
	static void sold(MinecraftServer server, UUID v, Sighting s) {
		Map<String, List<Sighting>> all = new HashMap<>(seen(server));
		List<Sighting> mine = new ArrayList<>(all.getOrDefault(v.toString(), List.of()));
		mine.replaceAll(o -> o.equals(s) ? o.asSold() : o);
		all.put(v.toString(), List.copyOf(mine));
		Factions.level(server).setAttached(SEEN, Map.copyOf(all));
	}

	private static Map<String, List<Sighting>> seen(MinecraftServer server) {
		return Factions.level(server).getAttachedOrElse(SEEN, Map.of());
	}

	private static void saw(ServerLevel level, Villager v, Sighting s) {
		Map<String, List<Sighting>> all = new HashMap<>(seen(level.getServer()));
		List<Sighting> mine = new ArrayList<>(all.getOrDefault(v.getUUID().toString(), List.of()));
		mine.removeIf(o -> o.pos().closerThan(s.pos(), 8));
		mine.add(s);
		while (mine.size() > KEEP) {
			mine.removeFirst();
		}
		all.put(v.getUUID().toString(), List.copyOf(mine));
		Factions.level(level.getServer()).setAttached(SEEN, Map.copyOf(all));
	}

	/** {@code v}'s showings, latest last. */
	static List<Sighting> sightings(MinecraftServer server, UUID v) {
		return seen(server).getOrDefault(v.toString(), List.of());
	}

	/** (Hails, p2) Hailed: roughly where they last saw ore showing (what, how far, which way), or null if they've seen none. */
	static @Nullable Component told(ServerLevel level, Villager v) {
		if (HomesteadTrades.of(v) != HomesteadTrades.PROSPECTOR) {
			return null;
		}
		List<Sighting> mine = sightings(level.getServer(), v.getUUID());
		if (mine.isEmpty()) {
			return null;
		}
		Sighting s = mine.get(level.getRandom().nextInt(mine.size()));
		Vec3 at = Vec3.atCenterOf(s.pos());
		return Component.translatable("hail.jaymoskingdoms.ore.seen." + level.getRandom().nextInt(LINES),
			Component.translatable("ore.jaymoskingdoms.kind." + s.kind()), Directions.distance(Math.sqrt(v.blockPosition().distSqr(s.pos()))),
			Directions.heading(v.position(), at));
	}
}
