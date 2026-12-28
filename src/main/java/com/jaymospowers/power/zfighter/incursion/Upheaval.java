package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BlockCluster;
import com.jaymospowers.core.BlockCluster.Piece;
import com.jaymospowers.core.Debris;
import com.jaymospowers.core.Loaded;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.incursion.Upfall.Pull;
import com.jaymospowers.power.zfighter.incursion.Upfall.Stage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import net.minecraft.world.entity.ai.village.poi.PoiTypes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The ground coming loose under a falling world ({@link Upfall}; Andy's picks, "land turf" and "back stay"). Near players, out
 * in the wild: flowers, grass, leaves and snow from the second day, sand and gravel from the third, and on the last pieces of
 * earth and stone, leaving holes that stay. Each goes up as a {@link Clump}, and they gather.
 * <p>
 * Left alone: settlements and the land round them, crops, anything near a bed, trees' trunks, and any spot with something
 * built or running water by it. With mob griefing off nothing is torn up at all.
 */
public final class Upheaval {
	// ---- tuning ----
	/** How often something may come loose near each player (ticks), and the chance it does then as each stage begins. */
	private static final int EVERY = 10;
	private static final float[] CHANCES = {0.0F, 0.2F, 0.25F, 0.2F, 0.5F};
	/** How far from a player, least and most (blocks), and how many spots are tried each time. */
	private static final double NEAREST = 8.0, FURTHEST = 44.0;
	private static final int TRIES = 4;
	/** For each player: the most clumps up round them, and the most blocks in those; and how far round counts. */
	private static final int MOST_UP = 24, MOST_BLOCKS = 480;
	private static final double ROUND = 80.0;
	/** This far from a town's land, and from a bed, nothing is touched (blocks). */
	private static final double TOWN = 12.0;
	private static final int BED = 24;
	/** A piece of ground: its blocks as the last day begins and as its end begins, and how ragged it comes out. */
	private static final int CHUNK = 5, CHUNK_BIG = 26;
	private static final double RAGGED = 1.1;
	/** Off our own world, ground no harder than this comes up (stone is 1.5). */
	private static final float HARDEST = 3.0F;

	public static EntityType<Clump> CLUMP;
	/** Every clump about just now. */
	static final Set<Clump> UP = new HashSet<>();

	private Upheaval() {
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("upfall_clump"));
		CLUMP = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Clump>of(Clump::new, MobCategory.MISC)
			.sized(0.9F, 0.9F).fireImmune().noLootTable().clientTrackingRange(10).updateInterval(10).build(key));
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Clump clump) {
				UP.add(clump);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Clump clump) {
				UP.remove(clump);
			}
		});
	}

	static void forget() {
		UP.clear();
	}

	/** (For {@link WorldPower}) about {@code many} blocks of the ground by {@code near} torn out at once; null where none may be. */
	static @Nullable Clump tear(ServerLevel level, BlockPos near, int many) {
		BlockPos top = top(level, near);
		List<BlockPos> taken = top == null || !allowed(level) || ZFighterKingdoms.protectedLand(level, top, 0.0) ? List.of() : ground(level, top.above(), many);
		return taken.isEmpty() ? null : take(level, taken, top);
	}

	/** The top block of the ground's own at or a little under {@code from}; null where something else is on it. */
	static @Nullable BlockPos top(ServerLevel level, BlockPos from) {
		for (BlockPos at = from; at.getY() > from.getY() - 14; at = at.below()) {
			BlockState state = level.getBlockState(at);
			if (!state.canBeReplaced()) {
				return earth(level, at, state) ? at : null;
			}
		}
		return null;
	}

	/** Whether {@code level}'s land may be changed. */
	static boolean allowed(ServerLevel level) {
		return level.getGameRules().get(GameRules.MOB_GRIEFING);
	}

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			ServerLevel level = player.level();
			Pull pull = Upfall.on(level);
			if (pull == null || pull.left() < 1.0F || player.isSpectator() || level.getRandom().nextFloat() >= CHANCES[pull.stage().ordinal()]
				|| !allowed(level) || !Adrift.open(level, player) || full(player)) {
				continue;
			}
			for (int i = 0; i < TRIES; i++) {
				if (loosen(level, player.position(), pull)) {
					break;
				}
			}
		}
	}

	/** Whether there's as much up round {@code player} as there may be. */
	private static boolean full(ServerPlayer player) {
		int up = 0, blocks = 0;
		for (Clump clump : UP) {
			if (clump.level() == player.level() && clump.distanceToSqr(player) < ROUND * ROUND) {
				up++;
				blocks += clump.pieces().size();
			}
		}
		return up >= MOST_UP || blocks >= MOST_BLOCKS;
	}

	/** Something comes loose at a spot somewhere round {@code from}. False if nothing there may. */
	private static boolean loosen(ServerLevel level, Vec3 from, Pull pull) {
		RandomSource random = level.getRandom();
		double a = random.nextDouble() * Math.PI * 2.0, far = Mth.lerp(Math.sqrt(random.nextDouble()), NEAREST, FURTHEST);
		int x = Mth.floor(from.x + Math.cos(a) * far), z = Mth.floor(from.z + Math.sin(a) * far);
		if (!Loaded.made(level, x - 4, z - 4, x + 4, z + 4)) {
			return false;
		}
		BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
		if (Math.abs(top.getY() - from.y) > FURTHEST || !Upfall.reaches(level, top.getY()) || Upfall.held(level, Vec3.atCenterOf(top))) {
			return false;
		}
		boolean whole = pull.has(Stage.FOLK) && random.nextInt(3) != 0;
		List<BlockPos> taken = whole ? ground(level, top, (int) Mth.lerp(random.nextFloat() * (pull.has(Stage.SURGES) ? 1.0F : pull.into(Stage.FOLK)), CHUNK, CHUNK_BIG))
			: loose(level, top, pull);
		if (taken.isEmpty() || settled(level, top)) {
			return false;
		}
		take(level, taken, top);
		return true;
	}

	/** Whether people live by {@code at}: a town's land, or a bed. */
	private static boolean settled(ServerLevel level, BlockPos at) {
		return ZFighterKingdoms.protectedLand(level, at, TOWN)
			|| level.getPoiManager().getInRange(type -> type.is(PoiTypes.HOME), at, BED, PoiManager.Occupancy.ANY).findAny().isPresent();
	}

	// ---------------------------------------------------------------- what comes loose

	/** The loose thing on top at {@code top} (the first clear block over the ground), if it's light enough by now. */
	private static List<BlockPos> loose(ServerLevel level, BlockPos top, Pull pull) {
		for (BlockPos pos : new BlockPos[] {top, top.below()}) {
			BlockState state = level.getBlockState(pos);
			boolean leaves = state.is(BlockTags.LEAVES) && !(state.hasProperty(LeavesBlock.PERSISTENT) && state.getValue(LeavesBlock.PERSISTENT));
			if (plant(state) || leaves || state.is(BlockTags.SNOW) || pull.has(Stage.GATHERING) && grains(state) && free(level, pos)) {
				BlockPos other = BlockCluster.partner(level, pos);
				return other == null ? List.of(pos) : List.of(pos, other);
			}
			if (!state.isAir()) {
				break;
			}
		}
		return List.of();
	}

	/** Grass, a fern, a flower: something small that grows by itself. */
	private static boolean plant(BlockState state) {
		return !state.isAir() && state.getFluidState().isEmpty() && !state.hasBlockEntity() && !state.is(BlockTags.FIRE) && (state.canBeReplaced() || state.is(BlockTags.FLOWERS));
	}

	private static boolean grains(BlockState state) {
		return state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL);
	}

	/** Bare ground: earth, sand or stone as the world made it. */
	private static boolean earth(ServerLevel level, BlockPos pos, BlockState state) {
		if (state.is(BlockTags.DIRT) || state.is(BlockTags.SUBSTRATE_OVERWORLD) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.TERRACOTTA)
			|| state.is(BlockTags.SNOW) || state.is(BlockTags.ICE) || state.is(BlockTags.ORES) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || grains(state)) {
			return true;
		}
		// (other worlds have ground of their own)
		float hard = state.getDestroySpeed(level, pos);
		return level.dimension() != Level.OVERWORLD && hard >= 0.0F && hard <= HARDEST && !state.is(BlockTags.LOGS) && !state.is(BlockTags.PLANKS) && !state.is(BlockTags.WOOL)
			&& state.isCollisionShapeFullBlock(level, pos);
	}

	/** Whether there's nothing but the wild round {@code pos}: no water, crops, trunks, or anything somebody made. */
	private static boolean free(ServerLevel level, BlockPos pos) {
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-4, -4, -4), pos.offset(4, 3, 4))) {
			BlockState state = level.getBlockState(at);
			if (state.isAir()) {
				continue;
			}
			if (!state.getFluidState().isEmpty() || state.hasBlockEntity() || state.getBlock() instanceof FarmlandBlock || state.getBlock() instanceof CropBlock
				|| !plant(state) && !state.is(BlockTags.LEAVES) && !earth(level, at, state)) {
				return false;
			}
		}
		return true;
	}

	/** A piece of ground of about {@code many} blocks under {@code top}, with whatever grows on it; empty where none may be taken. */
	private static List<BlockPos> ground(ServerLevel level, BlockPos top, int many) {
		BlockPos middle = top.below();
		if (!earth(level, middle, level.getBlockState(middle)) || !free(level, middle)) {
			return List.of();
		}
		Map<BlockPos, Double> rank = new HashMap<>();
		for (BlockPos at : BlockPos.betweenClosed(middle.offset(-3, -3, -3), middle.offset(3, 1, 3))) {
			if (earth(level, at, level.getBlockState(at))) {
				double dx = at.getX() - middle.getX(), dy = (at.getY() - middle.getY()) * 1.3, dz = at.getZ() - middle.getZ();
				rank.put(at.immutable(), Math.sqrt(dx * dx + dy * dy + dz * dz) + level.getRandom().nextDouble() * RAGGED);
			}
		}
		List<BlockPos> out = new ArrayList<>(rank.keySet());
		out.sort(Comparator.comparingDouble(rank::get));
		out = new ArrayList<>(out.subList(0, Math.min(many, out.size())));
		for (BlockPos at : List.copyOf(out)) {
			BlockPos on = at.above();
			if (!out.contains(on) && plant(level.getBlockState(on))) {
				out.add(on);
				BlockPos other = BlockCluster.partner(level, on);
				if (other != null) {
					out.add(other);
				}
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- tearing it out

	/** {@code taken} is torn out of the ground round {@code middle} and goes up as one. */
	static @Nullable Clump take(ServerLevel level, List<BlockPos> taken, BlockPos middle) {
		List<Piece> pieces = new ArrayList<>();
		List<BlockState> states = new ArrayList<>();
		BlockPos heart = taken.contains(middle) ? middle : taken.get(0);
		for (BlockPos pos : taken) {
			BlockState state = level.getBlockState(pos);
			states.add(state);
			pieces.add(new Piece(Block.getId(state), pos.getX() - heart.getX(), pos.getY() - heart.getY(), pos.getZ() - heart.getZ()));
			level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		}
		// (what's round the hole hears of it once it's all out, so nothing in it drops as well)
		for (int i = 0; i < taken.size(); i++) {
			BlockPos pos = taken.get(i);
			level.updateNeighborsAt(pos, states.get(i).getBlock());
			Blocks.AIR.defaultBlockState().updateNeighbourShapes(level, pos, Block.UPDATE_ALL & -34, Block.UPDATE_LIMIT - 1);
			if (i < 5) {
				Debris.puff(level, pos, states.get(i), taken.size() > 2 ? 1.2F : 0.4F);
			}
		}
		Vec3 at = Vec3.atCenterOf(heart);
		Clump clump = Clump.of(level, pieces, at);
		clump.setDeltaMovement(0.0, 0.05, 0.0);
		level.playSound(null, at.x, at.y, at.z, states.get(0).getSoundType().getBreakSound(), SoundSource.BLOCKS, taken.size() > 2 ? 1.5F : 0.6F, 0.6F);
		if (taken.size() > 12) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 0.8F, 0.4F);
		}
		return clump;
	}
}
