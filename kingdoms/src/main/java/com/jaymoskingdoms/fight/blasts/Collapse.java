package com.jaymoskingdoms.fight.blasts;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Sieges;
import com.jaymoskingdoms.world.woodland.Trees;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Deque;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.tag.convention.v2.ConventionalBlockTags;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Clearable;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Blasts bring buildings down (Andy's TNT Logic Enhanced pick; our own code, nothing of that mod's). A blast that
 * breaks blocks (TNT, a creeper, Balkon's dynamite, a cannon's shell or ball: {@code Bombardment}) undercuts what stood
 * on them: once the blocks are gone, what a building has left above the hole that nothing holds up any more comes down
 * as falling blocks, onto whoever is under it.
 * <p>
 * What holds: a block stands on what's under it, and reaches out sideways from a held one a few blocks at most
 * ({@link #SPAN_STONE} for stone and brick, {@link #SPAN_OTHER} for timber and the rest), the way a floor spans from a
 * wall. A support beam (Powers' {@code support_beam}) carries {@link #SPAN_BEAM}: posts and cross beams hold up what
 * they prop. The land itself (stone, earth, sand, ore, ice, living trees) always holds and never falls here, and only
 * what the blast took the hold from comes down: a sky bridge or cloud town that held before it still does.
 * <p>
 * Chests, barrels and anything else that keeps things ride down whole with what's in them, and land in the rubble; one
 * that can't land (onto a spike, out of the world) spills its things where it came down. Doors and beds break. A siege
 * camp's guns can bring a tower down this way, and what falls counts as breached for the realm's masons
 * ({@link Sieges#broken}).
 * <p>
 * Fire does it too (Andy, 2026-11-26, a clip of a burning house "literally crumbling"): each built block a fire burns
 * away ({@link #burnt}, from {@code FireBlockBurnMixin}) is looked round the same way, and what it held up comes down
 * still alight. Natural wood is left to {@link LooseWood}.
 * <p>
 * Quakes do it too ({@link #shaken}, from {@code Earthquakes}): while the ground shakes, every span holds a block or two
 * less than it does at rest, so long floors and overhangs that only just held come down, and a lone column more than
 * {@link #LONE_MOST} blocks tall (a chimney, a post) topples. Support beams keep their full span: a braced build stands.
 * Storm-proof blocks ({@code jaymoskingdoms:storm_proof}) hold like the land in a quake.
 */
public final class Collapse {
	/** How far round a blast (blocks, by its radius, plus this, at most this) and above and below it is looked at. */
	static final double REACH_PER_RADIUS = 1.5;
	static final int REACH_MORE = 3, REACH_MOST = 14, UP = 32, DOWN = 3;
	/** How far (blocks) a held block holds up the one beside it: stone and the like, anything else, a support beam. */
	static final int SPAN_STONE = 4, SPAN_OTHER = 3, SPAN_BEAM = 8;
	/** Blast resistance from which a block counts as stone (planks are 3, stone and brick 6). */
	static final float STONE_RESISTANCE = 4.0F;
	/** At least as tough as this, a block never falls (obsidian, and worse). */
	static final float TOUGHEST = 1000.0F;
	/** The most blocks one blast brings down. */
	static final int MOST = 384;
	/** A falling block hurts what it lands on this much a block it fell, at most this much. */
	static final float HURT = 2.0F;
	static final int HURT_MOST = 20;
	/** The most blasts looked at a tick (the rest wait), and the most waiting (a chain of TNT past that isn't looked at). */
	static final int CHECKS_PER_TICK = 4, WAITING_MOST = 24;
	/** Burnt blocks wait in the same line, but never take more of it than this (blasts keep the rest). */
	static final int FIRE_WAITING_MOST = 12;
	/** How far round a burnt block is looked at (as a blast of this radius), and how long what falls burns (seconds). */
	static final double FIRE_RADIUS = 1.0;
	static final float FALLING_BURNS = 6.0F;
	static final Identifier SUPPORT_BEAM = Identifier.fromNamespaceAndPath("jaymospowers", "support_beam");
	/** In a quake: a lone column (nothing built beside it) holds this many blocks tall; above that it topples. */
	static final int LONE_MOST = 2;

	private static final int AIR = 0, LAND = 1, BUILT = 2, BEAM = 3;
	/** Land holds without end. */
	private static final int HELD_FOREVER = 1000;

	/** A box of the world round a blast, looked at before it and again after. */
	public static final class Look {
		final ServerLevel level;
		final BlockPos min;
		final int sx, sy, sz;
		/** What held before the blast. */
		@Nullable BitSet before;
		/** A fire's, not a blast's: what falls comes down burning. */
		boolean fire;
		/** A quake's: spans hold {@link #cut} less (beams excepted), lone columns topple, and what falls is thrown this way. */
		boolean quake;
		int cut;
		double shoveX, shoveZ;

		Look(ServerLevel level, BlockPos min, int sx, int sy, int sz) {
			this.level = level;
			this.min = min;
			this.sx = sx;
			this.sy = sy;
			this.sz = sz;
		}

		int index(int x, int y, int z) {
			return x + sx * (z + sz * y);
		}
	}

	/** A falling chest or barrel and what was in it, in case it can't land. */
	private record Carried(FallingBlockEntity entity, ServerLevel level, List<ItemStack> things) {
	}

	private static final Deque<Look> AFTER = new ArrayDeque<>();
	private static final List<Carried> CARRIED = new ArrayList<>();
	private static @Nullable Block beam;
	private static boolean lookedBeam;

	private Collapse() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Collapse::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			AFTER.clear();
			CARRIED.clear();
		});
	}

	/**
	 * A blast of {@code radius} at {@code center} is about to break blocks: what holds round it now, for
	 * {@link #after}. Null if there's nothing to look at (the land isn't loaded).
	 */
	public static @Nullable Look before(ServerLevel level, Vec3 center, double radius) {
		Look look = box(level, center, radius);
		if (look != null) {
			look.before = held(look, 0);
		}
		return look;
	}

	/**
	 * A quake shakes the buildings round {@code center} ({@code radius} as a blast's): what holds at rest now, for
	 * {@link #after}, which brings down what doesn't hold while it shakes (every span {@code cut} blocks shorter, beams
	 * excepted, lone columns toppling), thrown a little along (shoveX, shoveZ). Call {@link #after} straight away, or once
	 * the ground has been changed under it. Null if there's nothing to look at.
	 */
	public static @Nullable Look shaken(ServerLevel level, Vec3 center, double radius, int cut, double shoveX, double shoveZ) {
		Look look = box(level, center, radius);
		if (look != null) {
			look.quake = true;
			look.cut = cut;
			look.shoveX = shoveX;
			look.shoveZ = shoveZ;
			look.before = held(look, 0);
		}
		return look;
	}

	/** The box looked at round {@code center}, nothing yet worked out in it; null if its land isn't loaded or too many wait. */
	private static @Nullable Look box(ServerLevel level, Vec3 center, double radius) {
		if (AFTER.size() >= WAITING_MOST) {
			return null;
		}
		int reach = Math.min(REACH_MOST, Mth.ceil(radius * REACH_PER_RADIUS) + REACH_MORE);
		BlockPos c = BlockPos.containing(center);
		BlockPos min = new BlockPos(c.getX() - reach, Math.max(level.getMinY(), c.getY() - DOWN), c.getZ() - reach);
		int top = Math.min(level.getMaxY(), c.getY() + UP);
		if (top <= min.getY() || !Loaded.made(level, min) || !Loaded.made(level, min.offset(2 * reach, 0, 2 * reach))
			|| !Loaded.made(level, min.offset(2 * reach, 0, 0)) || !Loaded.made(level, min.offset(0, 0, 2 * reach))) {
			return null;
		}
		return new Look(level, min, 2 * reach + 1, top - min.getY() + 1, 2 * reach + 1);
	}

	/**
	 * Fire is about to burn away {@code state} at {@code pos}: what holds round it now, for {@link #after}. Null for
	 * anything that isn't part of a building (the land, a living tree), or while many burnt blocks already wait.
	 */
	public static @Nullable Look burnt(ServerLevel level, BlockPos pos, BlockState state) {
		if (fireWaiting() >= FIRE_WAITING_MOST || kind(level, pos, state, false) != BUILT) {
			return null;
		}
		Look look = before(level, Vec3.atCenterOf(pos), FIRE_RADIUS);
		if (look != null) {
			look.fire = true;
		}
		return look;
	}

	private static int fireWaiting() {
		int n = 0;
		for (Look look : AFTER) {
			if (look.fire) {
				n++;
			}
		}
		return n;
	}

	/** The blast {@code look} was taken for has broken its blocks: what lost its hold comes down (at the end of the tick). */
	public static void after(@Nullable Look look) {
		if (look != null && look.before != null) {
			AFTER.add(look);
		}
	}

	private static void tick(MinecraftServer server) {
		for (int i = 0; i < CHECKS_PER_TICK && !AFTER.isEmpty(); i++) {
			collapse(AFTER.poll());
		}
		for (Iterator<Carried> it = CARRIED.iterator(); it.hasNext();) {
			Carried c = it.next();
			FallingBlockEntity e = c.entity();
			if (!e.isRemoved()) {
				continue;
			}
			it.remove();
			if (e.getRemovalReason() != Entity.RemovalReason.DISCARDED && e.getRemovalReason() != Entity.RemovalReason.KILLED) {
				// (gone with its land: it's saved with its things and lands when that land loads again)
				continue;
			}
			BlockPos at = e.blockPosition();
			if (c.level().getBlockState(at).is(e.getBlockState().getBlock()) && c.level().getBlockEntity(at) != null) {
				continue;
			}
			// it couldn't land: what was in it spills where it came down
			for (ItemStack thing : c.things()) {
				Block.popResource(c.level(), at, thing);
			}
		}
	}

	/** What lost its hold in {@code look} comes down, lowest first. */
	private static void collapse(Look look) {
		ServerLevel level = look.level;
		if (!Loaded.made(level, look.min) || !Loaded.made(level, look.min.offset(look.sx - 1, 0, look.sz - 1))) {
			return;
		}
		BitSet now = held(look, look.quake ? look.cut : 0);
		BitSet before = look.before;
		int fell = 0;
		// (what most of it is made of, for the sound of it giving way)
		java.util.Map<FallSounds.Kind, Integer> made = new java.util.EnumMap<>(FallSounds.Kind.class);
		java.util.Map<FallSounds.Kind, BlockState> sample = new java.util.EnumMap<>(FallSounds.Kind.class);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int y = 0; y < look.sy && fell < MOST; y++) {
			for (int z = 0; z < look.sz && fell < MOST; z++) {
				for (int x = 0; x < look.sx && fell < MOST; x++) {
					int i = look.index(x, y, z);
					if (!before.get(i) || now.get(i)) {
						continue;
					}
					p.set(look.min.getX() + x, look.min.getY() + y, look.min.getZ() + z);
					BlockState state = level.getBlockState(p);
					int kind = kind(level, p, state, look.quake);
					if (kind != BUILT && kind != BEAM) {
						continue;
					}
					FallSounds.Kind made1 = FallSounds.kind(state);
					if (made1 != null) {
						made.merge(made1, 1, Integer::sum);
						sample.putIfAbsent(made1, state);
					}
					drop(level, p.immutable(), state, look);
					fell++;
				}
			}
		}
		if (fell > 0 && !made.isEmpty()) {
			// it gives way in the voice of what most of it is made of; each block strikes again as it lands (FallSounds)
			FallSounds.Kind most = java.util.Collections.max(made.entrySet(), java.util.Map.Entry.comparingByValue()).getKey();
			Vec3 mid = Vec3.atCenterOf(look.min.offset(look.sx / 2, 0, look.sz / 2));
			FallSounds.givingWay(level, mid.add(0.0, 2.0, 0.0), sample.get(most), fell, look.fire);
		}
	}

	/** The block at {@code pos} comes down: as a falling block, a chest with what's in it; a door or bed just breaks. */
	private static void drop(ServerLevel level, BlockPos pos, BlockState state, Look look) {
		boolean burning = look.fire;
		Sieges.broken(level, pos, state);
		if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || state.hasProperty(BlockStateProperties.BED_PART)) {
			level.destroyBlock(pos, true);
			return;
		}
		BlockEntity be = level.getBlockEntity(pos);
		CompoundTag data = null;
		List<ItemStack> things = new ArrayList<>();
		if (be != null) {
			data = be.saveWithoutMetadata(level.registryAccess());
			if (be instanceof Container container) {
				for (int i = 0; i < container.getContainerSize(); i++) {
					ItemStack s = container.getItem(i);
					if (!s.isEmpty()) {
						things.add(s.copy());
					}
				}
			}
			// (emptied first, or it would spill as the block leaves; it's all in what rides down with it)
			if (be instanceof Clearable clearable) {
				clearable.clearContent();
			}
		}
		// (a double chest's halves come down apart, each a chest of its own with its half of the things)
		BlockState falls = state.hasProperty(BlockStateProperties.CHEST_TYPE)
			? state.setValue(BlockStateProperties.CHEST_TYPE, net.minecraft.world.level.block.state.properties.ChestType.SINGLE) : state;
		FallingBlockEntity falling = FallingBlockEntity.fall(level, pos, falls);
		falling.setHurtsEntities(HURT, HURT_MOST);
		falling.blockData = data;
		if (burning) {
			falling.igniteForSeconds(FALLING_BURNS);
		}
		if (look.quake) {
			// shaken off, not dropped straight: thrown a little the way the ground last lurched
			falling.setDeltaMovement(look.shoveX, 0.0, look.shoveZ);
		}
		if (!things.isEmpty()) {
			CARRIED.add(new Carried(falling, level, things));
		}
	}

	/**
	 * What holds in {@code look}, from the bottom up: a block on a held one is held as far as its span reaches, and
	 * passes its hold on sideways one block less each block out; land always holds; the box's sides and floor are taken
	 * as held (what's past them isn't looked at). In a quake's look, every span but a beam's is {@code cut} shorter (one at
	 * least), and a lone column (nothing beside it) holds only {@link #LONE_MOST} blocks tall.
	 */
	private static BitSet held(Look look, int cut) {
		ServerLevel level = look.level;
		int layer = look.sx * look.sz;
		int[] kinds = new int[layer], below = new int[layer], here = new int[layer], spans = new int[layer];
		int[] lone = new int[layer], loneBelow = new int[layer];
		BitSet out = new BitSet(layer * look.sy);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int y = 0; y < look.sy; y++) {
			for (int z = 0; z < look.sz; z++) {
				for (int x = 0; x < look.sx; x++) {
					int j = x + look.sx * z;
					p.set(look.min.getX() + x, look.min.getY() + y, look.min.getZ() + z);
					BlockState state = level.getBlockState(p);
					int kind = kind(level, p, state, look.quake);
					kinds[j] = kind;
					if (kind == AIR) {
						here[j] = 0;
						continue;
					}
					if (kind == LAND) {
						here[j] = HELD_FOREVER;
						continue;
					}
					int span = kind == BEAM ? SPAN_BEAM
						: Math.max(1, (state.getBlock().getExplosionResistance() >= STONE_RESISTANCE ? SPAN_STONE : SPAN_OTHER) - cut);
					spans[j] = span;
					boolean edge = y == 0 || x == 0 || z == 0 || x == look.sx - 1 || z == look.sz - 1;
					here[j] = edge || below[j] > 0 ? span : 0;
				}
			}
			if (look.quake && cut > 0) {
				// a lone column: built, with nothing (built or land) beside it; past its height it topples in a quake
				for (int z = 0; z < look.sz; z++) {
					for (int x = 0; x < look.sx; x++) {
						int j = x + look.sx * z;
						boolean alone = kinds[j] == BUILT && x > 0 && z > 0 && x < look.sx - 1 && z < look.sz - 1
							&& kinds[j - 1] == AIR && kinds[j + 1] == AIR && kinds[j - look.sx] == AIR && kinds[j + look.sx] == AIR;
						lone[j] = alone ? loneBelow[j] + 1 : 0;
						if (lone[j] > LONE_MOST) {
							here[j] = 0;
							spans[j] = 0;
						}
					}
				}
				System.arraycopy(lone, 0, loneBelow, 0, layer);
			}
			// sideways: each pass carries a hold one block further out
			for (int pass = 0; pass < SPAN_BEAM; pass++) {
				boolean changed = false;
				for (int z = 0; z < look.sz; z++) {
					for (int x = 0; x < look.sx; x++) {
						int j = x + look.sx * z;
						if ((kinds[j] != BUILT && kinds[j] != BEAM) || here[j] >= spans[j]) {
							continue;
						}
						int best = 0;
						if (x > 0) {
							best = Math.max(best, here[j - 1]);
						}
						if (x < look.sx - 1) {
							best = Math.max(best, here[j + 1]);
						}
						if (z > 0) {
							best = Math.max(best, here[j - look.sx]);
						}
						if (z < look.sz - 1) {
							best = Math.max(best, here[j + look.sx]);
						}
						int got = Math.min(spans[j], best - 1);
						if (got > here[j]) {
							here[j] = got;
							changed = true;
						}
					}
				}
				if (!changed) {
					break;
				}
			}
			for (int j = 0; j < layer; j++) {
				if (here[j] > 0 && kinds[j] != AIR) {
					out.set(j + layer * y);
				}
				below[j] = kinds[j] == AIR ? 0 : here[j];
			}
		}
		return out;
	}

	/**
	 * What the block at {@code pos} is to a building: nothing, the land, part of the building, or a support beam. In a
	 * {@code quake}, storm-proof blocks hold like the land.
	 */
	private static int kind(ServerLevel level, BlockPos pos, BlockState state, boolean quake) {
		if (state.isAir() || state.getCollisionShape(level, pos).isEmpty()) {
			return AIR;
		}
		Block block = state.getBlock();
		if (block == beam()) {
			return BEAM;
		}
		if (state.getDestroySpeed(level, pos) < 0.0F || block.getExplosionResistance() >= TOUGHEST
			|| state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.BASE_STONE_NETHER) || state.is(BlockTags.DIRT)
			|| state.is(BlockTags.SAND) || state.is(BlockTags.MINEABLE_WITH_SHOVEL) || state.is(BlockTags.TERRACOTTA)
			|| state.is(BlockTags.ICE) || state.is(ConventionalBlockTags.ORES) || state.is(Blocks.END_STONE)
			|| block instanceof LeavesBlock && !state.getValue(LeavesBlock.PERSISTENT)
			|| state.is(BlockTags.LOGS) && Trees.natural(level, pos)
			|| quake && state.is(com.jaymoskingdoms.disasters.Disasters.STORM_PROOF)) {
			return LAND;
		}
		return BUILT;
	}

	/** Whether the block at {@code pos} is part of a building (or a support beam), not the land or the air. */
	public static boolean built(ServerLevel level, BlockPos pos, BlockState state) {
		int kind = kind(level, pos, state, false);
		return kind == BUILT || kind == BEAM;
	}

	private static @Nullable Block beam() {
		if (!lookedBeam) {
			lookedBeam = true;
			beam = BuiltInRegistries.BLOCK.getOptional(SUPPORT_BEAM).orElse(null);
		}
		return beam;
	}
}
