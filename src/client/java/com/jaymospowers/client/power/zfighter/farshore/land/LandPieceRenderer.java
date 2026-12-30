package com.jaymospowers.client.power.zfighter.farshore.land;

import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.power.zfighter.farshore.land.LandPiece;
import com.jaymospowers.power.zfighter.farshore.land.LandShape;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * Draws land that moves ({@link LandPiece}), each block where its column is this frame, and turns the view of whoever's riding one that turns.
 * Every block is put together again each frame, which a trial piece (some 900 blocks) can bear; a long one will want its blocks built once.
 */
public final class LandPieceRenderer extends EntityRenderer<LandPiece, LandPieceRenderer.State> {
	/** How often the light on it is looked up again (ticks). */
	private static final int LIT_EVERY = 10;

	/** How far round the ridden piece was in the last frame (degrees), or NaN. */
	private static float heading = Float.NaN;

	static final class State extends EntityRenderState {
		LandPiece.Pose pose;
		LandShape shape;
		List<MovingBlockRenderState> blocks = List.of();
	}

	/** The blocks of the piece last drawn, kept between frames. */
	private LandShape of;
	private int by, lit;
	private List<MovingBlockRenderState> blocks = List.of();

	private LandPieceRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	public static void init() {
		EntityRendererRegistry.register(LandPiece.TYPE, LandPieceRenderer::new);
		ClientTickEvents.START_CLIENT_TICK.register(minecraft -> {
			if (minecraft.level != null && !minecraft.isPaused()) {
				LandPiece.clientTick(minecraft.level.getGameTime(), minecraft.level.tickRateManager().runsNormally());
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((listener, minecraft) -> minecraft.execute(LandPiece::clientGone));
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(LandPiece piece, float partial) {
		return piece.getBoundingBox().inflate(Math.hypot(piece.shape().wide, piece.shape().across) * 0.5 + 4.0);
	}

	@Override
	public void extractRenderState(LandPiece piece, State state, float partial) {
		super.extractRenderState(piece, state, partial);
		state.shape = piece.shape();
		state.pose = piece.pose(piece.drawn(partial));
		if (this.of != state.shape || this.by != piece.getId() || Math.abs(piece.tickCount - this.lit) >= LIT_EVERY) {
			this.of = state.shape;
			this.by = piece.getId();
			this.lit = piece.tickCount;
			this.blocks = blocks(piece);
		}
		state.blocks = this.blocks;
		turnsView(partial);
	}

	private static List<MovingBlockRenderState> blocks(LandPiece piece) {
		List<MovingBlockRenderState> out = new ArrayList<>(piece.shape().cells.size());
		BlockPos at = BlockPos.containing(piece.position()).above(2);
		for (LandShape.Cell cell : piece.shape().cells) {
			MovingBlockRenderState block = new MovingBlockRenderState();
			block.blockState = cell.state();
			block.blockPos = at;
			block.randomSeedPos = at.offset(cell.x(), cell.y(), cell.z());
			if (piece.level() instanceof ClientLevel level) {
				block.biome = level.getBiome(at);
				block.cardinalLighting = level.cardinalLighting();
				block.lightEngine = level.getLightEngine();
			}
			out.add(block);
		}
		return out;
	}

	/** Every frame, not every tick, or the turning would be seen to go in steps. Not with Reduced motion on: then only the ground goes round. */
	private static void turnsView(float partial) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return;
		}
		float now = LandPiece.heading(minecraft.player, partial);
		if (!Float.isNaN(now) && !Float.isNaN(heading) && !MotionSettings.reduced()) {
			float by = Mth.wrapDegrees(now - heading);
			if (Math.abs(by) < 20.0F) {
				minecraft.player.setYRot(minecraft.player.getYRot() + by);
				minecraft.player.yRotO += by;
			}
		}
		heading = now;
	}

	@Override
	public void submit(State state, PoseStack stack, SubmitNodeCollector collector, CameraRenderState camera) {
		stack.pushPose();
		stack.translate(0.0, state.pose.up(), 0.0);
		stack.rotateDegrees(Axis.YP, (float) Math.toDegrees(state.pose.turn));
		stack.rotateDegrees(Axis.ZP, (float) Math.toDegrees(state.pose.lean));
		stack.translate(-state.shape.wide * 0.5, 0.0, -state.shape.across * 0.5);
		for (int i = 0; i < state.blocks.size(); i++) {
			LandShape.Cell cell = state.shape.cells.get(i);
			stack.pushPose();
			stack.translate(cell.x(), cell.y() + state.pose.lift(cell.x()), cell.z());
			collector.submitMovingBlock(stack, state.blocks.get(i), state.outlineColor);
			stack.popPose();
		}
		stack.popPose();
		super.submit(state, stack, collector, camera);
	}
}
