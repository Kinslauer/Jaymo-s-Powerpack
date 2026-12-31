package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.383, Andy's SevTech picks: "The Ground Changes") Nobody needs fresh land for the next metal. When a player opens a
 * world tier, the chunks already loaded round them get that tier's veins, now and then a big vein of ore laid over deep stone: iron and
 * copper for Borderlands, gold and lapis for Wildlands. (Diamond and ancient debris are never laid: they lie only in chests.)
 * Each chunk remembers the highest tier it has been seeded for ({@link #SEEDED}, saved with the chunk) so a tier is
 * seeded once per chunk however many players pass through. It runs lazily: every {@link #SCAN_TICKS} ticks each player's
 * surroundings are walked a few chunks at a time ({@link #LOOKS_PER_WALK}), and at most {@link #SEEDS_PER_WALK} chunks are
 * seeded in a walk, so a tier opening never stalls a tick. A world tier floor raise ({@link WorldTiers#raiseFloor}) lifts
 * every player's tier, so it seeds the ground round everyone.
 * <p>
 * Andy's GT New Horizons picks, patch 7 (Powers' {@code ground/Ores}): a grown vein is mixed like a worldgen one, now and
 * then a short streak ({@link #STREAK_CHANCE}, {@link #STREAK_LENGTH}) of its partner ore through it ({@link #PARTNERS}:
 * iron with copper, copper with Powers' tin, gold with iron), and leaves a few of Powers' lone small ores
 * ({@link #HINT_TRIES}) in the near-surface stone over it, mostly its own and some ({@link #HINT_PARTNER_SHARE}) its
 * partner's. Both are looked up by id: without Powers there's no tin streak and no small ore.
 */
public final class GroundChanges {
	// ---- tuning ----
	/** How often players' surroundings are walked (ticks), how many chunks are looked at for each player, and the most seeded in a walk. */
	static final int SCAN_TICKS = 4, LOOKS_PER_WALK = 12, SEEDS_PER_WALK = 2;
	/** How far round a player (in chunks) the walk reaches. */
	static final int RADIUS = 8;
	/** (0.7.591) A grown vein's pebble: how deep under the ground its top may be, the chance of one, and how many are hidden nuggets (as Powers' OreTells). */
	static final int TELL_MIN = 2, TELL_MOST = 12;
	static final float TELL_CHANCE = 0.4F, TELL_NUGGET_SHARE = 0.5F;
	/** (GTNH picks, patch 7) The chance each step of a grown vein starts a streak of its partner, and how many steps a streak runs. */
	static final float STREAK_CHANCE = 0.02F;
	static final int STREAK_LENGTH = 4;
	/** (GTNH picks, patch 7) Small ores tried over a grown vein, how far under the top of the ground (blocks), and the share that are its partner's. */
	static final int HINT_TRIES = 6, HINT_SHALLOW_MIN = 3, HINT_SHALLOW_MOST = 20;
	static final float HINT_PARTNER_SHARE = 0.25F;
	/** (GTNH picks, patch 7) A vein's ore (stone) by id: its metal, its partner's stone and deepslate ore, and the partner's metal. */
	record Partner(String metal, String stone, String deep, String partnerMetal) {
	}

	static final Map<Block, Partner> PARTNERS = Map.of(
		Blocks.IRON_ORE, new Partner("iron", "minecraft:copper_ore", "minecraft:deepslate_copper_ore", "copper"),
		Blocks.COPPER_ORE, new Partner("copper", "jaymospowers:tin_ore", "jaymospowers:deepslate_tin_ore", "tin"),
		Blocks.GOLD_ORE, new Partner("gold", "minecraft:iron_ore", "minecraft:deepslate_iron_ore", "iron"));

	/**
	 * A kind of vein: the ore laid over stone and over deepslate (deepslate null: Nether stone), one chunk in how many gets
	 * one, how many blocks it is, the height range it sits in, and whether a block touching air is passed over (buried ore).
	 * Andy's Hardrock picks: few big veins, as Powers' BigVeins lays at worldgen, and never diamond or debris.
	 */
	record Vein(Block stone, @Nullable Block deep, int chance, int size, int minY, int maxY, boolean buried) {
	}

	/** The Overworld's veins by tier (index 0 is Hearth's: none). */
	static final List<List<Vein>> OVERWORLD = List.of(
		List.of(),
		List.of(new Vein(Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE, 24, 90, -32, 72, false),
			new Vein(Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE, 20, 110, -16, 96, false)),
		List.of(new Vein(Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, 48, 60, -64, 32, false),
			new Vein(Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE, 12, 20, -32, 32, false)),
		// (Dread lays no diamond: Andy, 2026-11-12, diamond and netherite are the old world's leftovers, found only in chests)
		List.of(),
		List.of());
	/** The Nether's veins by tier. */
	static final List<List<Vein>> NETHER = List.of(
		List.of(), List.of(), List.of(), List.of(), List.of());

	/** Powers' ice caves and their rock, by id (see {@link #iceCaveRock}); an ore pocket there is deepslate below this height. */
	static final ResourceKey<Biome> ICE_CAVES = ResourceKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath("jaymospowers", "ice_caves"));
	static final TagKey<Block> ICE_CAVE_ROCK = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("jaymospowers", "ice_cave_rock"));
	static final int ICE_POCKET_DEEPSLATE_BELOW = 0;

	/** The highest tier a chunk has been seeded for. Saved with the chunk. */
	static final AttachmentType<Integer> SEEDED = AttachmentRegistry.create(JaymosKingdoms.id("ground_seeded"), builder -> builder.persistent(Codec.INT));

	/** Where each player's walk has got to (an index over the square of chunks round them). Not saved. */
	private static final Map<UUID, Integer> CURSOR = new HashMap<>();

	private GroundChanges() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("ground changes attachment: {}", SEEDED);
		ServerTickEvents.END_SERVER_TICK.register(GroundChanges::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> CURSOR.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> CURSOR.clear());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % SCAN_TICKS != 0) {
			return;
		}
		int seeds = SEEDS_PER_WALK;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			int open = WorldTiers.progress(player).open();
			if (open <= 0 || player.isSpectator() || seeds <= 0) {
				continue;
			}
			ServerLevel level = player.level();
			List<List<Vein>> table = tableFor(level);
			if (table == null) {
				continue;
			}
			int side = 2 * RADIUS + 1, cells = side * side;
			int at = CURSOR.getOrDefault(player.getUUID(), 0);
			ChunkPos home = player.chunkPosition();
			for (int look = 0; look < LOOKS_PER_WALK && seeds > 0; look++) {
				at = (at + 1) % cells;
				LevelChunk chunk = level.getChunkSource().getChunkNow(home.x() + at % side - RADIUS, home.z() + at / side - RADIUS);
				if (chunk != null && seed(level, chunk, table, open)) {
					seeds--;
				}
			}
			CURSOR.put(player.getUUID(), at);
		}
	}

	private static @Nullable List<List<Vein>> tableFor(ServerLevel level) {
		return level.dimension() == Level.OVERWORLD ? OVERWORLD : level.dimension() == Level.NETHER ? NETHER : null;
	}

	/** Lays the veins of every tier up to {@code tier} that {@code chunk} hasn't had; whether it had any to lay. */
	static boolean seed(ServerLevel level, LevelChunk chunk, List<List<Vein>> table, int tier) {
		int done = chunk.getAttachedOrElse(SEEDED, 0);
		if (done >= tier) {
			return false;
		}
		ChunkPos pos = chunk.getPos();
		if (!settled(level, pos)) {
			return false;
		}
		boolean laid = false;
		// (0.7.528) a One Dimension world: the Overworld's chunks hold the stacked Nether's band too, which gets its own veins
		boolean nether = table == OVERWORLD && Stacked.joined(level.getServer(), Level.NETHER);
		int shift = nether ? Stacked.shift(level.getServer(), Level.NETHER) : 0;
		for (int t = done + 1; t <= tier && t < table.size(); t++) {
			RandomSource random = RandomSource.create(Mth.getSeed(pos.x(), t * 7919, pos.z()) ^ level.getSeed());
			for (Vein vein : table.get(t)) {
				if (random.nextInt(vein.chance()) == 0) {
					laid |= pocket(level, chunk, vein, random, 0);
				}
			}
			if (nether && t < NETHER.size()) {
				for (Vein vein : NETHER.get(t)) {
					if (random.nextInt(vein.chance()) == 0) {
						laid |= pocket(level, chunk, vein, random, shift);
					}
				}
			}
		}
		chunk.setAttached(SEEDED, tier);
		chunk.markUnsaved();
		return laid;
	}

	/**
	 * Every chunk round {@code pos} is made and loaded. A block laid at a chunk's edge asks the block over the border about
	 * its shape, and where that land is still being made the whole server waits for it; such a chunk waits for a later walk.
	 */
	static boolean settled(ServerLevel level, ChunkPos pos) {
		return Loaded.made(level, pos.getMinBlockX() - 1, pos.getMinBlockZ() - 1, pos.getMaxBlockX() + 1, pos.getMaxBlockZ() + 1);
	}

	/** One pocket ({@code shift}: added to the vein's heights, for a stacked band): a short random walk from a point in the chunk, turning each replaceable stone block it meets into ore. */
	private static boolean pocket(ServerLevel level, LevelChunk chunk, Vein vein, RandomSource random, int shift) {
		int minY = Math.max(vein.minY() + shift, level.getMinY() + 1), maxY = Math.min(vein.maxY() + shift, level.getMaxY() - 2);
		if (maxY < minY) {
			return false;
		}
		ChunkPos cp = chunk.getPos();
		int x0 = cp.getMinBlockX(), z0 = cp.getMinBlockZ();
		int x = x0 + random.nextInt(16), y = minY + random.nextInt(maxY - minY + 1), z = z0 + random.nextInt(16);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		boolean laid = false;
		int topX = 0, topY = Integer.MIN_VALUE, topZ = 0;
		Partner partner = PARTNERS.get(vein.stone());
		Block partnerStone = partner == null ? null : block(partner.stone()), partnerDeep = partner == null ? null : block(partner.deep());
		int streak = 0;
		for (int i = 0; i < vein.size(); i++) {
			pos.set(x, y, z);
			if (streak > 0) {
				streak--;
			} else if (partnerStone != null && random.nextFloat() < STREAK_CHANCE) {
				streak = STREAK_LENGTH;
			}
			Block stoneOre = streak > 0 ? partnerStone : vein.stone();
			Block deepOre = streak > 0 && partnerDeep != null ? partnerDeep : vein.deep();
			BlockState state = chunk.getBlockState(pos);
			Block ore = null;
			if (state.is(BlockTags.STONE_ORE_REPLACEABLES) || vein.deep() == null && state.is(BlockTags.BASE_STONE_NETHER)) {
				ore = stoneOre;
			} else if (state.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)) {
				ore = deepOre;
			}
			boolean inIce = ore == null && vein.deep() != null && iceCaveRock(level, pos, state);
			if (inIce) {
				ore = pos.getY() < ICE_POCKET_DEEPSLATE_BELOW ? deepOre : stoneOre;
			}
			if (ore != null && !(vein.buried() && exposed(chunk, pos))) {
				level.setBlock(pos, ore.defaultBlockState(), Block.UPDATE_CLIENTS);
				laid = true;
				icePocket(level, chunk, pos);
				if (y > topY) {
					topX = x;
					topY = y;
					topZ = z;
				}
			}
			switch (random.nextInt(6)) {
				case 0 -> x = Mth.clamp(x + 1, x0, x0 + 15);
				case 1 -> x = Mth.clamp(x - 1, x0, x0 + 15);
				case 2 -> y = Mth.clamp(y + 1, minY, maxY);
				case 3 -> y = Mth.clamp(y - 1, minY, maxY);
				case 4 -> z = Mth.clamp(z + 1, z0, z0 + 15);
				default -> z = Mth.clamp(z - 1, z0, z0 + 15);
			}
		}
		if (laid && shift == 0) {
			tell(level, vein.stone(), topX, topY, topZ, random);
			if (partner != null) {
				for (int i = 0; i < HINT_TRIES; i++) {
					small(level, random.nextFloat() < HINT_PARTNER_SHARE ? partner.partnerMetal() : partner.metal(), x0 + random.nextInt(16),
						z0 + random.nextInt(16), random);
				}
			}
		}
		return laid;
	}

	/** A block of another mod by id (Powers' tin ore, its small ores), or null without it. */
	private static @Nullable Block block(String id) {
		Identifier key = Identifier.tryParse(id);
		return key == null ? null : net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(key).orElse(null);
	}

	/**
	 * (GTNH picks, patch 7) One of Powers' lone small ores of {@code metal} in the column at {@code x, z}, a few blocks
	 * under the top of the ground, if the block there is stone or deepslate. Nothing without Powers. The chunk is loaded
	 * and may be lived in, so only natural ground: never in a village's or kingdom's land, only where the column's top is
	 * bare terrain and every block from it down is natural, and only buried, with natural rock or soil on all six sides
	 * (so never in a wall, floor or roof of a base, nor in sight).
	 */
	private static void small(ServerLevel level, String metal, int x, int z, RandomSource random) {
		Block stone = block("jaymospowers:small_" + metal + "_ore"), deep = block("jaymospowers:deepslate_small_" + metal + "_ore");
		if (stone == null || deep == null) {
			return;
		}
		int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		BlockPos at = new BlockPos(x, top - HINT_SHALLOW_MIN - random.nextInt(HINT_SHALLOW_MOST - HINT_SHALLOW_MIN + 1), z);
		if (at.getY() <= level.getMinY() || level.isOutsideBuildHeight(at) || Factions.at(level.getServer(), level, at) != null
			|| Factions.around(level.getServer(), level, at, Villages.VILLAGE_RADIUS) != null) {
			return;
		}
		BlockPos.MutableBlockPos column = new BlockPos.MutableBlockPos(x, top, z);
		for (; column.getY() > at.getY(); column.move(Direction.DOWN)) {
			if (!bare(level.getBlockState(column))) {
				return;
			}
		}
		for (Direction d : Direction.values()) {
			if (!bare(level.getBlockState(at.relative(d)))) {
				return;
			}
		}
		BlockState there = level.getBlockState(at);
		Block ore = there.is(BlockTags.STONE_ORE_REPLACEABLES) ? stone : there.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES) ? deep : null;
		if (ore != null) {
			level.setBlock(at, ore.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** Untouched ground: soil, sand, gravel, snow, terracotta, the world's own rock and its ores. Not air, water, wood or anything laid. */
	private static boolean bare(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(Blocks.GRAVEL)
			|| state.is(Blocks.SNOW_BLOCK) || state.is(BlockTags.TERRACOTTA) || state.is(Blocks.CLAY)
			|| state.is(net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags.ORES);
	}

	/**
	 * Jaymo's Powers' ice caves: their rock is packed ice and calcite ({@code #jaymospowers:ice_cave_rock}), and ore lies in
	 * them in pockets of stone (deepslate deep down), so a tier's veins run on through the ice as they do through stone.
	 * Without Powers there are no ice caves and this is never true.
	 */
	private static boolean iceCaveRock(ServerLevel level, BlockPos pos, BlockState state) {
		return state.is(ICE_CAVE_ROCK) && level.getBiome(pos).is(ICE_CAVES);
	}

	/**
	 * The ice cave rock round an ore laid in an ice cave turns to stone (or deepslate): the ore's pocket. Only inside the
	 * chunk. (An ore laid in stone an earlier ore's pocket left still gets its own pocket.)
	 */
	private static void icePocket(ServerLevel level, LevelChunk chunk, BlockPos ore) {
		ChunkPos cp = chunk.getPos();
		boolean ice = false;
		for (Direction d : Direction.values()) {
			BlockPos near = ore.relative(d);
			ice |= near.getX() >> 4 == cp.x() && near.getZ() >> 4 == cp.z() && !level.isOutsideBuildHeight(near) && chunk.getBlockState(near).is(ICE_CAVE_ROCK);
		}
		if (!ice || !level.getBiome(ore).is(ICE_CAVES)) {
			return;
		}
		for (Direction d : Direction.values()) {
			BlockPos near = ore.relative(d);
			if (near.getX() >> 4 != cp.x() || near.getZ() >> 4 != cp.z() || level.isOutsideBuildHeight(near) || !chunk.getBlockState(near).is(ICE_CAVE_ROCK)) {
				continue;
			}
			level.setBlock(near, (near.getY() < ICE_POCKET_DEEPSLATE_BELOW ? Blocks.DEEPSLATE : Blocks.STONE).defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/**
	 * (0.7.591) A vein the ground grew just under the surface shows the same faint tell as one that was always there (Jaymo's
	 * Powers' ore pebbles, {@code OreTells}): sometimes a lone pebble on the dirt over it, stained the ore's colour or a plain
	 * rock that is really a nugget. Only for the ores Powers has pebbles for; nothing without Powers.
	 */
	private static void tell(ServerLevel level, Block ore, int x, int y, int z, RandomSource random) {
		String kind = ore == Blocks.IRON_ORE ? "iron" : ore == Blocks.COPPER_ORE ? "copper" : ore == Blocks.GOLD_ORE ? "gold" : null;
		if (kind == null) {
			return;
		}
		int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
		if (top - y < TELL_MIN || top - y > TELL_MOST || random.nextFloat() >= TELL_CHANCE) {
			return;
		}
		BlockPos ground = new BlockPos(x, top, z), above = ground.above();
		BlockState state = level.getBlockState(ground);
		if (!(state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.COARSE_DIRT) || state.is(Blocks.PODZOL))
			|| !(level.getBlockState(above).isAir() || level.getBlockState(above).canBeReplaced() && level.getFluidState(above).isEmpty()) || !Block.canSupportCenter(level, ground, net.minecraft.core.Direction.UP)) {
			return;
		}
		String name = kind + (random.nextFloat() < TELL_NUGGET_SHARE ? "_nugget_pebble" : "_pebble");
		net.minecraft.core.registries.BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymospowers", name))
			.ifPresent(pebble -> level.setBlock(above, pebble.defaultBlockState(), Block.UPDATE_ALL));
	}

	/** Whether a block of {@code chunk} touches air or a liquid (only the neighbours inside the chunk are looked at). */
	private static boolean exposed(LevelChunk chunk, BlockPos pos) {
		ChunkPos cp = chunk.getPos();
		for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.values()) {
			BlockPos n = pos.relative(dir);
			if (n.getX() < cp.getMinBlockX() || n.getX() > cp.getMaxBlockX() || n.getZ() < cp.getMinBlockZ() || n.getZ() > cp.getMaxBlockZ()
				|| n.getY() < chunk.getMinY() || n.getY() > chunk.getMaxY()) {
				continue;
			}
			BlockState state = chunk.getBlockState(n);
			if (state.isAir() || !state.getFluidState().isEmpty()) {
				return true;
			}
		}
		return false;
	}
}
