package com.jaymospowers.client.power.zfighter.farshore;

import com.jaymospowers.power.zfighter.farshore.wakes.LongboneBit;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Draws Wendle's bit ({@link LongboneBit}): a dark shaft with an iron thread wound down it to a point, and the cable while it's hauled on. Some 40 blocks, and 30 for the cable. */
public final class LongboneBitRenderer extends EntityRenderer<LongboneBit, LongboneBitRenderer.State> {
	/** How many lengths it's drawn in, how many of those are its point, how thick it is and how far its thread stands out (blocks), and how far round each is from the last (degrees). */
	private static final int LENGTHS = 14, POINT = 5;
	private static final float THICK = 0.95F, THREAD = 1.7F, ROUND = 32.0F, CABLE = 0.12F;

	static final class State extends EntityRenderState {
		MovingBlockRenderState shaft, thread, cable;
		float out, taut, sway;
		boolean hauled;
	}

	private LongboneBitRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static void init() {
		EntityRendererRegistry.register(LongboneBit.TYPE, LongboneBitRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(LongboneBit bit, float partial) {
		return bit.getBoundingBox().expandTowards(LongboneBit.HELD_TO).inflate(1.0);
	}

	@Override
	public void extractRenderState(LongboneBit bit, State state, float partial) {
		super.extractRenderState(bit, state, partial);
		BlockPos lit = bit.blockPosition().above(2).south(4);
		state.shaft = block(bit, lit, Blocks.DEEPSLATE_TILES);
		state.thread = block(bit, lit, Blocks.IRON_BLOCK);
		state.cable = block(bit, lit, Blocks.DEEPSLATE_TILES);
		state.out = bit.shown(partial);
		state.taut = bit.taut(partial);
		state.hauled = bit.cable();
		// (hung up, it turns a little in the wind)
		state.sway = state.out > 0.99F ? 5.0F * (float) Math.sin((bit.tickCount + partial) / 70.0) : 0.0F;
	}

	private static MovingBlockRenderState block(LongboneBit bit, BlockPos lit, Block of) {
		MovingBlockRenderState out = new MovingBlockRenderState();
		out.blockState = of.defaultBlockState();
		out.blockPos = lit;
		out.randomSeedPos = lit;
		if (bit.level() instanceof ClientLevel level) {
			out.biome = level.getBiome(lit);
			out.cardinalLighting = level.cardinalLighting();
			out.lightEngine = level.getLightEngine();
		}
		return out;
	}

	@Override
	public void submit(State state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		float top = 0.2F + state.out * LongboneBit.LIFT, length = LongboneBit.LONG / LENGTHS;
		for (int i = 0; i < LENGTHS; i++) {
			float narrow = i < LENGTHS - POINT ? 1.0F : 1.0F - (i - (LENGTHS - POINT) + 0.6F) / POINT * 0.85F;
			stack.pushPose();
			stack.translate(0.0, top - length * (i + 1), 0.0);
			// (it winds itself out as it comes)
			stack.rotateDegrees(Axis.YP, i * ROUND - state.out * 540.0F + state.sway);
			cube(stack, collector, state, state.shaft, -THICK * narrow * 0.5F, 0.0F, -THICK * narrow * 0.5F, THICK * narrow, length, THICK * narrow);
			cube(stack, collector, state, state.thread, -THREAD * narrow * 0.5F, length * 0.2F, -THICK * narrow * 0.3F, THREAD * narrow, length * 0.5F, THICK * narrow * 0.6F);
			stack.popPose();
		}
		Vec3 end = new Vec3(0.0, top, 0.0), pulley = LongboneBit.PULLEY;
		cable(stack, collector, state, end, new Vec3(0.0, Math.max(top + 0.05, pulley.y), 0.0), 0.0F, 1);
		if (state.hauled) {
			cable(stack, collector, state, new Vec3(0.0, pulley.y, 0.0), pulley, 0.0F, 1);
			// (slack, it hangs)
			float sag = 1.0F - state.taut;
			cable(stack, collector, state, pulley, LongboneBit.HELD_FROM, 1.6F * sag, 10);
			cable(stack, collector, state, LongboneBit.HELD_FROM, LongboneBit.HELD_TO, 0.35F * sag, 14);
		}
		super.submit(state, stack, collector, camera);
	}

	private static void cable(PoseStack stack, SubmitNodeCollector collector, State state, Vec3 from, Vec3 to, float sag, int many) {
		Vec3 last = from;
		for (int i = 1; i <= many; i++) {
			double t = i / (double) many;
			Vec3 next = from.lerp(to, t).subtract(0.0, sag * 4.0 * t * (1.0 - t), 0.0), along = next.subtract(last);
			if (along.lengthSqr() > 1.0E-6) {
				stack.pushPose();
				stack.translate(last.x, last.y, last.z);
				// (it all lies in the one plane, north to south)
				stack.rotateDegrees(Axis.XP, (float) Math.toDegrees(Math.atan2(along.z, along.y)));
				cube(stack, collector, state, state.cable, -CABLE * 0.5F, 0.0F, -CABLE * 0.5F, CABLE, (float) along.length(), CABLE);
				stack.popPose();
			}
			last = next;
		}
	}

	private static void cube(PoseStack stack, SubmitNodeCollector collector, State state, MovingBlockRenderState block, float x, float y, float z, float sx, float sy, float sz) {
		stack.pushPose();
		stack.translate(x, y, z);
		stack.scale(sx, sy, sz);
		collector.submitMovingBlock(stack, block, state.outlineColor);
		stack.popPose();
	}
}
