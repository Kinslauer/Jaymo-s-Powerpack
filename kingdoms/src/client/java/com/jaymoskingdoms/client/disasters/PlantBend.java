package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.disasters.Calamities;
import com.jaymoskingdoms.disasters.Calamity;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.disasters.Tornado;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;

/**
 * Plants and trees bending to a disaster (Andy's Disasterpiece picks, x-bend, with q-world's tree sway; our own code, no
 * shader, and it costs frame rate). Grass, flowers, crops and the crowns of trees round the camera lean toward a tornado
 * from a couple of hundred blocks off ({@link #FUNNEL_RANGE}), the harder the nearer; a blast's ring ({@link ShockwavesClient})
 * flattens them away from it as it goes by and they whip back up; a quake sways them. As {@link QuakeSway} does with
 * lanterns, on this client only each one's block is swapped for an unseen stand-in (a plant for an unlit light, leaves for
 * a barrier, so you still can't walk through a crown) and drawn bent from its foot, or from its tree's foot; once all is
 * still again they're put back. The server never knows, and any change it sends wins.
 */
public final class PlantBend {
	/** How far round the camera plants and crowns bend (blocks, across and up and down), how often more are looked for
	 * (ticks), and the most of each at once. */
	static final int REACH = 12, REACH_UP = 7, LOOK_EVERY = 10, MOST_PLANTS = 320, MOST_LEAVES = 640;
	/** A tornado this far off (blocks) or nearer bends them toward it; how far a plant and a crown lean right by it (degrees). */
	static final double FUNNEL_RANGE = 220.0;
	static final float FUNNEL_PLANT = 42.0F, FUNNEL_TREE = 7.0F;
	/** A ring at full strength flattens a plant and a crown this far (degrees). */
	static final float BLAST_PLANT = 75.0F, BLAST_TREE = 11.0F;
	/** A quake's sway at full shaking (degrees, plant and crown), the shaking that counts as full, and how fast they sway. */
	static final float QUAKE_PLANT = 9.0F, QUAKE_TREE = 3.5F, QUAKE_FULL = 1.2F, QUAKE_SPEED = 0.45F;
	/** Below this shaking (degrees of rattle) a quake doesn't sway them. */
	static final float QUAKE_FROM = 0.2F;
	/** How much a lean flutters, and how fast. */
	static final float FLUTTER = 0.18F, FLUTTER_SPEED = 0.9F;
	/** How long (ticks) all must be still before they're put back. */
	static final int SETTLE = 40;
	/** Leaves belong to a trunk at most this far across (blocks) and this far above its foot. */
	static final int CROWN = 5, CROWN_HIGH = 24;

	/** One bent thing: what it really is, the point it bends from, whether it's a crown, and its own beat. */
	private record Bent(BlockState state, BlockPos pivot, boolean tree, float phase) {
	}

	private static final Map<BlockPos, Bent> BENT = new HashMap<>();
	private static int plants, leaves, calm, clock;
	private static final int[][] OFFSETS = offsets();
	private static final float[] LEAN = new float[2];

	private PlantBend() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(PlantBend::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(PlantBend::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			BENT.clear();
			plants = leaves = 0;
		});
	}

	/** Every spot within reach of the camera, nearest first. */
	private static int[][] offsets() {
		List<int[]> all = new ArrayList<>();
		for (int dy = -REACH_UP; dy <= REACH_UP; dy++) {
			for (int dx = -REACH; dx <= REACH; dx++) {
				for (int dz = -REACH; dz <= REACH; dz++) {
					if (dx * dx + dz * dz <= REACH * REACH) {
						all.add(new int[] {dx, dy, dz});
					}
				}
			}
		}
		all.sort((a, b) -> Integer.compare(a[0] * a[0] + a[1] * a[1] * 2 + a[2] * a[2], b[0] * b[0] + b[1] * b[1] * 2 + b[2] * b[2]));
		return all.toArray(new int[0][]);
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		clock++;
		// any the server changed (cut, broken, burnt) are no longer ours
		for (Iterator<Map.Entry<BlockPos, Bent>> it = BENT.entrySet().iterator(); it.hasNext();) {
			Map.Entry<BlockPos, Bent> e = it.next();
			if (!standIn(level.getBlockState(e.getKey()), e.getValue().tree())) {
				it.remove();
				if (e.getValue().tree()) {
					leaves--;
				} else {
					plants--;
				}
			}
		}
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		float time = level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		if (!stirring(eye, time)) {
			if (!BENT.isEmpty() && ++calm >= SETTLE) {
				for (Map.Entry<BlockPos, Bent> e : BENT.entrySet()) {
					level.setBlock(e.getKey(), e.getValue().state(), Block.UPDATE_CLIENTS);
				}
				BENT.clear();
				plants = leaves = 0;
			}
			return;
		}
		calm = 0;
		if (clock % LOOK_EVERY == 0 && (plants < MOST_PLANTS || leaves < MOST_LEAVES)) {
			look(level, BlockPos.containing(eye));
		}
	}

	/** Whether anything near the camera is bending them now: a funnel in range, a ring coming or just gone by, a quake. */
	private static boolean stirring(Vec3 eye, float time) {
		// (a real quake under the camera: a felled tree's thump alone doesn't set them all swaying)
		if (CalamitiesClient.quake >= QUAKE_FROM) {
			for (Calamity c : Calamities.CLIENT) {
				if (c.kind == Calamity.QUAKE && c.over(eye.x, eye.z) > 0.0F) {
					return true;
				}
			}
		}
		for (Tornado t : Storms.CLIENT_TORNADOES) {
			double dx = t.x - eye.x, dz = t.z - eye.z;
			if (dx * dx + dz * dz < (FUNNEL_RANGE + REACH) * (FUNNEL_RANGE + REACH)) {
				return true;
			}
		}
		return ShockwavesClient.near(eye.x, eye.z, time, REACH);
	}

	/** What stands in for a bent plant (an unlit light) or crown (a barrier). */
	private static boolean standIn(BlockState state, boolean tree) {
		return tree ? state.is(Blocks.BARRIER) : state.is(Blocks.LIGHT) && state.getValue(LightBlock.LEVEL) == 0;
	}

	/** A plant that bends: grass, flowers, ferns, crops, saplings, bushes; not in water, not a lily pad. */
	private static boolean plant(ClientLevel level, BlockPos at, BlockState state) {
		return state.getBlock() instanceof VegetationBlock && !state.is(Blocks.LILY_PAD) && state.getFluidState().isEmpty()
			&& state.getCollisionShape(level, at).isEmpty();
	}

	/** The plants and crowns round {@code at} begin to bend. */
	private static void look(ClientLevel level, BlockPos at) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		List<BlockPos> feet = null;
		for (int[] o : OFFSETS) {
			if (plants >= MOST_PLANTS && leaves >= MOST_LEAVES) {
				return;
			}
			p.set(at.getX() + o[0], at.getY() + o[1], at.getZ() + o[2]);
			if (BENT.containsKey(p)) {
				continue;
			}
			BlockState state = level.getBlockState(p);
			if (plants < MOST_PLANTS && plant(level, p, state)) {
				BlockPos pos = p.immutable();
				// a tall plant's top half bends from the foot of its bottom half
				boolean top = state.getBlock() instanceof DoublePlantBlock && state.getValue(DoublePlantBlock.HALF) == DoubleBlockHalf.UPPER;
				BlockPos pivot = top ? pos.below() : pos;
				BENT.put(pos, new Bent(state, pivot, false, phase(pivot)));
				level.setBlock(pos, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, 0), Block.UPDATE_CLIENTS);
				plants++;
			} else if (leaves < MOST_LEAVES && state.is(BlockTags.LEAVES) && state.hasProperty(LeavesBlock.PERSISTENT)
				&& !state.getValue(LeavesBlock.PERSISTENT) && state.getFluidState().isEmpty()) {
				if (feet == null) {
					feet = feet(level, at);
				}
				BlockPos foot = trunk(p, feet);
				if (foot == null) {
					continue;
				}
				BlockPos pos = p.immutable();
				BENT.put(pos, new Bent(state, foot, true, phase(foot)));
				level.setBlock(pos, Blocks.BARRIER.defaultBlockState(), Block.UPDATE_CLIENTS);
				leaves++;
			}
		}
	}

	/** The feet of the trees round {@code at}: a log standing on earth or sand. */
	private static List<BlockPos> feet(ClientLevel level, BlockPos at) {
		List<BlockPos> feet = new ArrayList<>();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(), under = new BlockPos.MutableBlockPos();
		int reach = REACH + CROWN;
		for (int dx = -reach; dx <= reach; dx++) {
			for (int dz = -reach; dz <= reach; dz++) {
				for (int dy = -REACH_UP - CROWN_HIGH; dy <= REACH_UP; dy++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					if (level.getBlockState(p).is(BlockTags.LOGS)) {
						BlockState below = level.getBlockState(under.setWithOffset(p, 0, -1, 0));
						if (below.is(BlockTags.DIRT) || below.is(BlockTags.SAND)) {
							feet.add(p.immutable());
						}
					}
				}
			}
		}
		return feet;
	}

	/** The foot of the trunk the leaves at {@code at} belong to: the nearest across, below them; none if too far. */
	private static BlockPos trunk(BlockPos at, List<BlockPos> feet) {
		BlockPos best = null;
		int bestD = CROWN * CROWN + 1;
		for (BlockPos f : feet) {
			int up = at.getY() - f.getY();
			if (up <= 0 || up > CROWN_HIGH) {
				continue;
			}
			int dx = at.getX() - f.getX(), dz = at.getZ() - f.getZ(), d = dx * dx + dz * dz;
			if (d < bestD) {
				bestD = d;
				best = f;
			}
		}
		return best;
	}

	private static float phase(BlockPos pos) {
		return (pos.getX() * 7 + pos.getZ() * 13 + pos.getY() * 3) * 0.37F;
	}

	/** How far (x then z, degrees) the thing bending from {@code pivot} leans now. */
	private static void lean(Bent b, double px, double pz, float time) {
		LEAN[0] = LEAN[1] = 0.0F;
		boolean tree = b.tree();
		// toward a funnel, harder the nearer it is and the more it has formed
		for (Tornado t : Storms.CLIENT_TORNADOES) {
			double dx = t.x - px, dz = t.z - pz, d = Math.sqrt(dx * dx + dz * dz);
			if (d >= FUNNEL_RANGE || d < 1.0E-3) {
				continue;
			}
			float near = (float)(1.0 - d / FUNNEL_RANGE);
			float k = (tree ? FUNNEL_TREE : FUNNEL_PLANT) * near * near * (0.3F + 0.7F * t.formed());
			LEAN[0] += (float)(dx / d) * k;
			LEAN[1] += (float)(dz / d) * k;
		}
		// it flutters in that wind, each to its own beat
		float flutter = 1.0F + FLUTTER * Mth.sin(time * FLUTTER_SPEED + b.phase()) + FLUTTER * 0.5F * Mth.sin(time * FLUTTER_SPEED * 2.3F + b.phase() * 1.9F);
		LEAN[0] *= flutter;
		LEAN[1] *= flutter;
		// flattened away from a blast's ring, whipping back up
		ShockwavesClient.push(px, pz, time, tree ? BLAST_TREE : BLAST_PLANT, LEAN);
		// swaying in a quake
		float shake = Mth.clamp(CalamitiesClient.quake / QUAKE_FULL, 0.0F, 1.0F);
		if (shake > 0.0F) {
			float reach = (tree ? QUAKE_TREE : QUAKE_PLANT) * shake;
			LEAN[0] += reach * Mth.sin(time * QUAKE_SPEED + b.phase());
			LEAN[1] += reach * 0.7F * Mth.sin(time * QUAKE_SPEED * 1.27F + b.phase() * 1.6F);
		}
	}

	private static void render(LevelRenderContext context) {
		if (BENT.isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float time = level.getGameTime() + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		PoseStack pose = context.poseStack();
		for (Map.Entry<BlockPos, Bent> e : BENT.entrySet()) {
			BlockPos pos = e.getKey();
			Bent b = e.getValue();
			BlockPos pivot = b.pivot();
			lean(b, pivot.getX() + 0.5, pivot.getZ() + 0.5, time);
			pose.pushPose();
			// bend from its foot (a crown from its trunk's): tipping toward +x is a turn back round z, toward +z one round x
			pose.translate(pivot.getX() + 0.5 - camera.x, pivot.getY() - camera.y, pivot.getZ() + 0.5 - camera.z);
			pose.rotateDegrees(Axis.XP, Mth.clamp(LEAN[1], -85.0F, 85.0F));
			pose.rotateDegrees(Axis.ZP, -Mth.clamp(LEAN[0], -85.0F, 85.0F));
			pose.translate(pos.getX() - pivot.getX() - 0.5, pos.getY() - pivot.getY(), pos.getZ() - pivot.getZ() - 0.5);
			MovingBlockRenderState moving = new MovingBlockRenderState();
			moving.blockState = b.state();
			moving.blockPos = pos;
			moving.randomSeedPos = pos;
			moving.biome = level.getBiome(pos);
			moving.cardinalLighting = level.cardinalLighting();
			moving.lightEngine = level.getLightEngine();
			context.submitNodeCollector().submitMovingBlock(pose, moving, 0);
			pose.popPose();
		}
	}
}
