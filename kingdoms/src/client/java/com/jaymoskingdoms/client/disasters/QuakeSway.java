package com.jaymoskingdoms.client.disasters;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

/**
 * Lanterns swinging in a quake (Andy's Disasterpiece picks, q-jolt and q-world; our own code, no shader). While the
 * ground shakes at the camera ({@link CalamitiesClient#quake}, the jolt included), each lantern near it is drawn swinging:
 * a hanging one from its hook, a standing one rocking on its foot, each to its own beat. On this client only, its block is
 * swapped for an unseen light of the same brightness while it swings, and put back once the shaking has stopped; the
 * server never knows (any change it sends wins). They knock as they swing.
 */
public final class QuakeSway {
	/** How far round the camera lanterns swing (blocks), how often more are looked for (ticks), and the most at once. */
	static final int REACH = 10, LOOK_EVERY = 10, MOST = 48;
	/** The shaking (degrees of rattle) at which they swing fully, and below which they start and stop. */
	static final float FULL = 1.2F, START = 0.25F, STOP = 0.05F;
	/** How far a hanging lantern swings and a standing one rocks at full shaking (degrees), and how fast. */
	static final float SWING = 16.0F, ROCK = 5.0F, SPEED = 0.35F;
	/** How long (ticks) the shaking must have stopped before they're put back. */
	static final int SETTLE = 30;

	private static final Map<BlockPos, BlockState> SWINGING = new HashMap<>();
	private static float sway;
	private static int calm, clock;

	private QuakeSway() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(QuakeSway::tick);
		LevelRenderEvents.COLLECT_SUBMITS.register(QuakeSway::render);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			SWINGING.clear();
			sway = 0.0F;
		});
	}

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null || minecraft.isPaused()) {
			return;
		}
		clock++;
		float target = Mth.clamp(CalamitiesClient.quake / FULL, 0.0F, 1.0F);
		// quick to start, slow to die down, like a pendulum
		sway = target > sway ? target : Math.max(target, sway - 0.01F);
		// any the server changed (broken, picked up) are no longer ours
		for (Iterator<Map.Entry<BlockPos, BlockState>> it = SWINGING.entrySet().iterator(); it.hasNext();) {
			if (!level.getBlockState(it.next().getKey()).is(Blocks.LIGHT)) {
				it.remove();
			}
		}
		if (sway < STOP) {
			if (!SWINGING.isEmpty() && ++calm >= SETTLE) {
				for (Map.Entry<BlockPos, BlockState> e : SWINGING.entrySet()) {
					level.setBlock(e.getKey(), e.getValue(), Block.UPDATE_CLIENTS);
				}
				SWINGING.clear();
			}
			return;
		}
		calm = 0;
		if (sway >= START && clock % LOOK_EVERY == 0 && SWINGING.size() < MOST) {
			look(level, BlockPos.containing(minecraft.gameRenderer.mainCamera().position()));
		}
		// they knock as they swing
		if (!SWINGING.isEmpty() && level.getRandom().nextFloat() < 0.15F * sway) {
			BlockPos at = SWINGING.keySet().iterator().next();
			level.playLocalSound(at, SoundEvents.CHAIN_HIT, SoundSource.BLOCKS, 0.3F * sway, 1.2F + level.getRandom().nextFloat() * 0.3F, false);
		}
	}

	/** The lanterns round {@code at} begin to swing. */
	private static void look(ClientLevel level, BlockPos at) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int dy = -REACH; dy <= REACH; dy++) {
			for (int dx = -REACH; dx <= REACH; dx++) {
				for (int dz = -REACH; dz <= REACH; dz++) {
					p.set(at.getX() + dx, at.getY() + dy, at.getZ() + dz);
					BlockState state = level.getBlockState(p);
					if (!(state.getBlock() instanceof LanternBlock) || SWINGING.containsKey(p)) {
						continue;
					}
					BlockState light = Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, Mth.clamp(state.getLightEmission(), 0, LightBlock.MAX_LEVEL))
						.setValue(LightBlock.WATERLOGGED, state.hasProperty(BlockStateProperties.WATERLOGGED) && state.getValue(BlockStateProperties.WATERLOGGED));
					BlockPos pos = p.immutable();
					SWINGING.put(pos, state);
					level.setBlock(pos, light, Block.UPDATE_CLIENTS);
					if (SWINGING.size() >= MOST) {
						return;
					}
				}
			}
		}
	}

	private static void render(LevelRenderContext context) {
		if (SWINGING.isEmpty()) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null) {
			return;
		}
		Vec3 camera = context.levelState().cameraRenderState.pos;
		float time = (clock + minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false)) * SPEED;
		PoseStack pose = context.poseStack();
		for (Map.Entry<BlockPos, BlockState> e : SWINGING.entrySet()) {
			BlockPos pos = e.getKey();
			BlockState state = e.getValue();
			boolean hanging = state.hasProperty(LanternBlock.HANGING) && state.getValue(LanternBlock.HANGING);
			// each to its own beat
			float phase = (pos.getX() * 7 + pos.getZ() * 13 + pos.getY() * 3) * 0.37F;
			float reach = (hanging ? SWING : ROCK) * sway;
			float pitch = reach * Mth.sin(time + phase), roll = reach * 0.6F * Mth.sin(time * 1.31F + phase * 1.7F);
			pose.pushPose();
			// pivot on the hook (a hanging one) or the foot (a standing one)
			pose.translate(pos.getX() - camera.x + 0.5, pos.getY() - camera.y + (hanging ? 1.0 : 0.0), pos.getZ() - camera.z + 0.5);
			pose.rotateDegrees(Axis.XP, pitch);
			pose.rotateDegrees(Axis.ZP, roll);
			pose.translate(-0.5, hanging ? -1.0 : 0.0, -0.5);
			MovingBlockRenderState moving = new MovingBlockRenderState();
			moving.blockState = state;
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
