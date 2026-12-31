package com.jaymoskingdoms.monsters;

import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Raids;
import com.jaymoskingdoms.Stacked;
import com.jaymoskingdoms.VillageStyles;
import com.jaymoskingdoms.monsters.burrow.BurrowImp;
import com.jaymoskingdoms.monsters.burrow.BurrowImps;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.loot.LootTable;
import org.jspecify.annotations.Nullable;

/**
 * Burrow-imp warrens (Hunter's Road 5, row C3): a mound of turned earth with holes in it, where a pack of burrow-imps and their
 * warrior live. One is raised near a player now and then, out in the dry open ground, the way {@link TrollHolds} raises a hold
 * ({@link Loaded}, away from every realm's land, apart from the others), and remembered in {@link #WARRENS}. Why one is where
 * it is: <b>imps dig where the ground is soft and dry and the grass thin</b>, in the hills, the badlands and the open plains and
 * savannas, a good way from anyone's fields. In it the warrior and two to four imps come up out of their holes
 * ({@code emerge}), stay near it, and keep a buried barrel of what they have dragged down.
 */
public final class ImpWarrens {
	// ---- tuning ----
	/** How often (ticks) a warren is thought of near a player, and how often it comes of it. */
	static final int RISE_TICKS = 2400;
	static final float RISE_CHANCE = 0.3F;
	/** How far (blocks) from the player one is put, nearest and farthest, and how many places are tried. */
	static final int FIND_MIN = 40, FIND_MAX = 90, TRIES = 10;
	/** The warrens are this far (blocks) from one another and from a realm's seat, and nobody is within this of the spot. */
	static final int APART = 128, SEAT_CLEAR = 96, HIDE_RANGE = 36;
	/** The mound's radius (blocks), and how many holes round it. */
	static final int MOUND = 3, HOLES = 3;
	/** The pack: imps in it, and how far (blocks) they range from the mouth. */
	static final int IMPS_LEAST = 2, IMPS_MOST = 4, HOME = 10;
	static final ResourceKey<LootTable> BARREL_LOOT = ResourceKey.create(Registries.LOOT_TABLE, JaymosKingdoms.id("chests/burrow_warren"));

	/** Where each warren stands (packed block positions). */
	public static final AttachmentType<List<Long>> WARRENS = AttachmentRegistry.create(JaymosKingdoms.id("imp_warrens"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	/** The reason, for the log. */
	static final String REASON = "imps dig where the ground is soft and dry and the grass is thin, a good way from anyone's fields";

	private ImpWarrens() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ImpWarrens::tick);
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		if (level.getGameTime() % RISE_TICKS == 0 && level.getDifficulty() != Difficulty.PEACEFUL && level.getRandom().nextFloat() < RISE_CHANCE) {
			rise(level);
		}
	}

	/** Whether a warren stands within {@code reach} of {@code at}. */
	public static boolean near(ServerLevel level, BlockPos at, double reach) {
		for (long held : level.getAttachedOrElse(WARRENS, List.<Long>of())) {
			if (Raids.horizontal(BlockPos.of(held), at) <= reach * reach) {
				return true;
			}
		}
		return false;
	}

	private static void rise(ServerLevel level) {
		List<ServerPlayer> players = level.players().stream().filter(p -> !p.isSpectator() && Stacked.at(level, p.blockPosition(), Level.OVERWORLD)).toList();
		if (players.isEmpty()) {
			return;
		}
		RandomSource random = level.getRandom();
		ServerPlayer player = players.get(random.nextInt(players.size()));
		for (int i = 0; i < TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int r = FIND_MIN + random.nextInt(FIND_MAX - FIND_MIN + 1);
			BlockPos column = player.blockPosition().offset((int) Math.round(Math.cos(angle) * r), 0, (int) Math.round(Math.sin(angle) * r));
			if (!Loaded.made(level, column.offset(-MOUND, 0, -MOUND), column.offset(MOUND, 0, MOUND))) {
				continue;
			}
			BlockPos at = new BlockPos(column.getX(), VillageStyles.groundY(level, column.getX(), column.getZ()), column.getZ());
			if (fit(level, at) && free(level, at) && build(level, at, random)) {
				return;
			}
		}
	}

	/** The ground at {@code at} is soft, dry, level enough, and in imp country. */
	private static boolean fit(ServerLevel level, BlockPos at) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, at);
		BlockState ground = level.getBlockState(top.below());
		if (!level.getBiome(top).is(HAS_IMPS) || !level.getFluidState(top).isEmpty() || !level.getFluidState(top.below()).isEmpty()) {
			return false;
		}
		if (!(ground.is(net.minecraft.tags.BlockTags.DIRT) || ground.is(net.minecraft.tags.BlockTags.SAND) || ground.is(Blocks.TERRACOTTA) || ground.is(Blocks.GRAVEL))) {
			return false;
		}
		for (int dx = -MOUND; dx <= MOUND; dx += MOUND) {
			for (int dz = -MOUND; dz <= MOUND; dz += MOUND) {
				BlockPos p = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, top.offset(dx, 0, dz));
				if (Math.abs(p.getY() - top.getY()) > 2 || !level.getFluidState(p).isEmpty()) {
					return false;
				}
			}
		}
		return true;
	}

	private static final net.minecraft.tags.TagKey<net.minecraft.world.level.biome.Biome> HAS_IMPS = net.minecraft.tags.TagKey.create(Registries.BIOME,
		JaymosKingdoms.id("has_burrow_imp"));

	/** {@code at} is open: unwatched, entity-ticking, outside every realm's land, apart from other warrens. */
	private static boolean free(ServerLevel level, BlockPos at) {
		MinecraftServer server = level.getServer();
		if (!level.isPositionEntityTicking(at) || Raids.playerNear(level, at, HIDE_RANGE)) {
			return false;
		}
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && Raids.horizontal(f.seat(), at) < SEAT_CLEAR * SEAT_CLEAR) {
				return false;
			}
		}
		return Factions.at(server, level, at) == null && !near(level, at, APART);
	}

	/** Turns the earth into a mound with holes, buries a barrel under it, and brings the warrior and the imps up. */
	private static boolean build(ServerLevel level, BlockPos at, RandomSource random) {
		BlockPos top = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, at);
		BlockState earth = Blocks.COARSE_DIRT.defaultBlockState(), turned = Blocks.PODZOL.defaultBlockState();
		// the mound: a low heap of coarse dirt, higher at the middle, with turned earth round the edge
		for (int dx = -MOUND; dx <= MOUND; dx++) {
			for (int dz = -MOUND; dz <= MOUND; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d > MOUND + 0.3) {
					continue;
				}
				BlockPos column = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, top.offset(dx, 0, dz));
				if (!level.getBlockState(column).canBeReplaced()) {
					continue;
				}
				int height = d <= 1.2 ? 2 : d <= 2.2 ? 1 : 0;
				for (int y = 0; y < height; y++) {
					level.setBlock(column.above(y), earth, Block.UPDATE_ALL);
				}
				if (height == 0) {
					level.setBlock(column.below(), turned, Block.UPDATE_ALL);
				}
			}
		}
		// the barrel under the middle, and the holes round it
		BlockPos centre = top.below(2);
		level.setBlock(centre, Blocks.BARREL.defaultBlockState(), Block.UPDATE_ALL);
		if (level.getBlockEntity(centre) instanceof BarrelBlockEntity barrel) {
			barrel.setLootTable(BARREL_LOOT, random.nextLong());
		}
		List<BlockPos> mouths = new ArrayList<>();
		for (int i = 0; i < HOLES; i++) {
			double angle = (i + random.nextDouble() * 0.5) * Math.PI * 2.0 / HOLES;
			BlockPos column = level.getHeightmapPos(Heightmap.Types.WORLD_SURFACE_WG, top.offset((int) Math.round(Math.cos(angle) * 2.0), 0, (int) Math.round(Math.sin(angle) * 2.0)));
			BlockPos hole = column.below();
			if (hole.equals(centre) || level.getBlockEntity(hole) != null || !level.getFluidState(hole).isEmpty()) {
				continue;
			}
			level.setBlock(hole, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			level.setBlock(hole.below(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
			mouths.add(column);
		}
		if (mouths.isEmpty()) {
			return false;
		}
		level.playSound(null, top, SoundEvents.ROOTED_DIRT_BREAK, SoundSource.HOSTILE, 1.0F, 0.8F);
		// the pack: the warrior at a mouth and the imps at the rest
		Mob warrior = BurrowImps.spawn(level, BurrowImps.BURROW_IMP_WARRIOR, mouths.get(0), random, true);
		settle(warrior, top);
		int imps = IMPS_LEAST + random.nextInt(IMPS_MOST - IMPS_LEAST + 1);
		for (int i = 0; i < imps; i++) {
			settle(BurrowImps.spawn(level, BurrowImps.BURROW_IMP, mouths.get(i % mouths.size()), random, true), top);
		}
		List<Long> held = new ArrayList<>(level.getAttachedOrElse(WARRENS, List.<Long>of()));
		held.add(top.asLong());
		level.setAttached(WARRENS, List.copyOf(held));
		JaymosKingdoms.LOGGER.info("Imp warren at {}: {}", top, REASON);
		return true;
	}

	/** A warren's imp stays: it is not despawned, and keeps near the mound. */
	private static void settle(@Nullable Mob imp, BlockPos home) {
		if (imp instanceof BurrowImp) {
			imp.setPersistenceRequired();
			imp.setHomeTo(home, HOME);
		}
	}
}
