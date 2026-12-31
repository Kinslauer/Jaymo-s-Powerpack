package com.jaymospowers.client.power.zfighter.farshore.land;

import com.jaymospowers.client.LowEndMode;
import com.jaymospowers.power.zfighter.farshore.land.LandHand;
import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Draws Longbone's hand ({@link LandHand}) out of the hide's own blocks, two by two along each finger and bigger than life, with a knuckle at
 * each joint and a nail of bone, and the rocks in the air round it. Some 330 blocks at the most, and 3 for each rock: fewer rocks are drawn in
 * low-end mode, but none that would come down near anybody is ever left out ({@link LandHand} shows where).
 */
public final class LandHandRenderer extends EntityRenderer<LandHand, LandHandRenderer.State> {
	private static final BlockState KNUCKLE = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace("brown_terracotta")).defaultBlockState(), NAIL = Blocks.BONE_BLOCK.defaultBlockState();
	private static final BlockState[] HIDE = {Blocks.PACKED_MUD.defaultBlockState(), Blocks.COARSE_DIRT.defaultBlockState(), Blocks.PACKED_MUD.defaultBlockState(), KNUCKLE};
	private static final BlockState[] ROCK = {Blocks.NETHERRACK.defaultBlockState(), Blocks.PACKED_MUD.defaultBlockState(), Blocks.NETHER_WART_BLOCK.defaultBlockState()};

	static final class State extends EntityRenderState {
		final Vec3[][] joints = new Vec3[LandHand.COUNT][];
		final List<Flying> rocks = new ArrayList<>();
		MovingBlockRenderState[] hide, rock;
		MovingBlockRenderState nail, knuckle;
	}

	private record Flying(Vec3 at, float turn, float size) {
	}

	private LandHandRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static void init() {
		EntityRendererRegistry.register(LandHand.TYPE, LandHandRenderer::new);
		ClientPlayConnectionEvents.DISCONNECT.register((listener, minecraft) -> minecraft.execute(LandHand::clientGone));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(LandHand hand, float partial) {
		// (the rocks go up a long way, and come down all about)
		return hand.getBoundingBox().inflate(40.0, 48.0, 40.0);
	}

	@Override
	public void extractRenderState(LandHand hand, State state, float partial) {
		super.extractRenderState(hand, state, partial);
		double time = LandPiece.drawnAt(partial);
		for (int i = 0; i < LandHand.COUNT; i++) {
			state.joints[i] = hand.joints(i, time);
		}
		// (lit as the open air over it is)
		BlockPos lit = BlockPos.containing(hand.position()).above(13);
		state.hide = blocks(hand, lit, HIDE);
		state.rock = blocks(hand, lit, ROCK);
		state.nail = blocks(hand, lit, NAIL)[0];
		state.knuckle = blocks(hand, lit, KNUCKLE)[0];
		state.rocks.clear();
		for (LandHand.Rock rock : hand.flying(time)) {
			if (rock.onHand() && rock.number() % 2 == 0 && LowEndMode.on()) {
				continue;
			}
			double since = hand.age(time) - rock.thrown();
			state.rocks.add(new Flying(hand.flies(rock, since).subtract(hand.position()), (float) (since * (4.0 + rock.number() % 5)), (float) rock.size()));
		}
	}

	private static MovingBlockRenderState[] blocks(LandHand hand, BlockPos lit, BlockState... states) {
		MovingBlockRenderState[] out = new MovingBlockRenderState[states.length];
		for (int i = 0; i < states.length; i++) {
			out[i] = new MovingBlockRenderState();
			out[i].blockState = states[i];
			out[i].blockPos = lit;
			out[i].randomSeedPos = lit;
			if (hand.level() instanceof ClientLevel level) {
				out[i].biome = level.getBiome(lit);
				out[i].cardinalLighting = level.cardinalLighting();
				out[i].lightEngine = level.getLightEngine();
			}
		}
		return out;
	}

	@Override
	public void submit(State state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		for (int digit = 0; digit < state.joints.length; digit++) {
			Vec3[] joints = state.joints[digit];
			float round = (float) -Math.toDegrees(Math.atan2(joints[0].z, joints[0].x));
			for (int i = 0; i + 1 < joints.length; i++) {
				Vec3 from = joints[i], along = joints[i + 1].subtract(from);
				float thick = (float) LandHand.thick(digit, i), length = (float) along.length();
				// (how far it leans in, in the upright plane it curls in)
				double in = -(along.x * joints[0].x + along.z * joints[0].z) / LandHand.RING;
				float lean = (float) Math.toDegrees(Math.atan2(in, along.y));
				stack.pushPose();
				stack.translate(from.x, from.y, from.z);
				stack.rotateDegrees(Axis.YP, round);
				stack.rotateDegrees(Axis.ZP, lean);
				int rows = Math.max(1, Math.round(length / (thick * 0.5F)));
				for (int row = 0; row < rows; row++) {
					if (from.y + along.y * (row + 1) / rows < -3.0) {
						// (deep under the hide)
						continue;
					}
					for (int k = 0; k < 4; k++) {
						cube(stack, collector, state, state.hide[Math.floorMod(row * 7 + k * 5 + digit * 3 + i, state.hide.length)], ((k & 1) - 1) * thick * 0.5F, length * row / rows,
							((k >> 1) - 1) * thick * 0.5F, thick * 0.5F, length / rows, thick * 0.5F);
					}
				}
				if (i > 0) {
					float w = thick * 1.22F;
					cube(stack, collector, state, state.knuckle, -w * 0.5F, -w * 0.45F, -w * 0.5F, w, w * 0.9F, w);
				}
				if (i == joints.length - 2) {
					// the nail, on its back
					cube(stack, collector, state, state.nail, thick * 0.38F, length - thick * 0.75F, -thick * 0.36F, thick * 0.2F, thick * 0.95F, thick * 0.72F);
				}
				stack.popPose();
			}
		}
		for (Flying rock : state.rocks) {
			stack.pushPose();
			stack.translate(rock.at.x, rock.at.y, rock.at.z);
			stack.rotateDegrees(Axis.YP, rock.turn);
			stack.rotateDegrees(Axis.XP, rock.turn * 0.7F);
			float s = rock.size;
			cube(stack, collector, state, state.rock[0], -s * 0.5F, -s * 0.5F, -s * 0.5F, s, s, s);
			cube(stack, collector, state, state.rock[1], -s * 0.1F, -s * 0.2F, -s * 0.7F, s * 0.7F, s * 0.6F, s * 0.7F);
			cube(stack, collector, state, state.rock[2], -s * 0.65F, -s * 0.6F, s * 0.05F, s * 0.6F, s * 0.6F, s * 0.6F);
			stack.popPose();
		}
		super.submit(state, stack, collector, camera);
	}

	/** One block, from its lowest corner, made as big as it's to be. */
	private static void cube(PoseStack stack, SubmitNodeCollector collector, State state, MovingBlockRenderState block, float x, float y, float z, float sx, float sy, float sz) {
		stack.pushPose();
		stack.translate(x, y, z);
		stack.scale(sx, sy, sz);
		collector.submitMovingBlock(stack, block, state.outlineColor);
		stack.popPose();
	}
}
