package com.jaymospowers.client.power.zfighter.incursion;

import com.jaymospowers.core.BlockCluster.Piece;
import com.jaymospowers.power.zfighter.incursion.Clump;
import com.jaymospowers.power.zfighter.incursion.Upheaval;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;

/**
 * Draws ground torn loose under a falling world ({@link Clump}): its blocks, turning slowly, the bigger the slower. Blocks shut
 * in on all sides aren't drawn, and what's drawn is only worked out again when its blocks change.
 */
public final class ClumpRenderer extends EntityRenderer<Clump, ClumpRenderer.State> {
	/** How fast a single block turns (degrees a tick); a mass goes slower by its size. */
	private static final float TURNS = 1.6F;
	/** How often the light on it is looked up again (ticks). */
	private static final int LIT_EVERY = 10;

	static final class State extends EntityRenderState {
		List<Drawn> blocks = List.of();
		float turn, tip;
	}

	private record Drawn(MovingBlockRenderState block, int x, int y, int z) {
	}

	/** What's kept of one between frames ({@link Clump#look}). */
	private static final class Look {
		List<Piece> of;
		List<Drawn> blocks;
		int lit = Integer.MIN_VALUE;
	}

	ClumpRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static void init() {
		EntityRendererRegistry.register(Upheaval.CLUMP, ClumpRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(Clump entity, float partialTicks) {
		// (its odd blocks stick out past its box, and it turns)
		return entity.getBoundingBox().inflate(1.0 + entity.half() * 0.6);
	}

	@Override
	public void extractRenderState(Clump entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		Look look = entity.look instanceof Look kept ? kept : new Look();
		entity.look = look;
		List<Piece> pieces = entity.pieces();
		if (look.of != pieces) {
			look.of = pieces;
			look.blocks = shell(pieces);
			look.lit = Integer.MIN_VALUE;
		}
		if (entity.tickCount - look.lit >= LIT_EVERY || entity.tickCount < look.lit) {
			look.lit = entity.tickCount;
			BlockPos at = BlockPos.containing(entity.position());
			if (entity.level() instanceof ClientLevel level) {
				for (Drawn drawn : look.blocks) {
					MovingBlockRenderState block = drawn.block();
					block.blockPos = at;
					block.randomSeedPos = at.offset(drawn.x(), drawn.y(), drawn.z());
					block.biome = level.getBiome(at);
					block.cardinalLighting = level.cardinalLighting();
					block.lightEngine = level.getLightEngine();
				}
			}
		}
		state.blocks = look.blocks;
		float slow = TURNS / (float) Math.pow(Math.max(1, pieces.size()), 0.45);
		float age = entity.getId() * 53 % 3600 + entity.tickCount + partialTicks;
		state.turn = age * slow;
		// (a mass only rocks; a block or two goes over and over)
		state.tip = pieces.size() > 3 ? 7.0F * (float) Math.sin(age * 0.02) : age * slow * 0.7F;
	}

	/** Those of {@code pieces} with a side showing. */
	private static List<Drawn> shell(List<Piece> pieces) {
		Set<BlockPos> solid = new HashSet<>();
		for (Piece p : pieces) {
			if (p.blockState().isSolidRender()) {
				solid.add(new BlockPos(p.x(), p.y(), p.z()));
			}
		}
		List<Drawn> out = new ArrayList<>();
		for (Piece p : pieces) {
			BlockPos at = new BlockPos(p.x(), p.y(), p.z());
			boolean shut = true;
			for (Direction side : Direction.values()) {
				if (!solid.contains(at.relative(side))) {
					shut = false;
					break;
				}
			}
			if (!shut && p.blockState().getRenderShape() == RenderShape.MODEL) {
				MovingBlockRenderState block = new MovingBlockRenderState();
				block.blockState = p.blockState();
				out.add(new Drawn(block, p.x(), p.y(), p.z()));
			}
		}
		return out;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, state.turn);
		poseStack.rotateDegrees(Axis.XP, state.tip);
		for (Drawn drawn : state.blocks) {
			poseStack.pushPose();
			poseStack.translate(drawn.x() - 0.5F, drawn.y() - 0.5F, drawn.z() - 0.5F);
			collector.submitMovingBlock(poseStack, drawn.block(), state.outlineColor);
			poseStack.popPose();
		}
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}
