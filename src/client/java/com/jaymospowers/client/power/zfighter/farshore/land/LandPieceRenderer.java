package com.jaymospowers.client.power.zfighter.farshore.land;

import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.power.zfighter.farshore.land.LandMotion;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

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
		/** (a swell through real ground) Its blocks as they are this frame, in place of all that. */
		@Nullable List<Risen> risen;
	}

	/** A block of the real ground, and where it has been lifted to, from the middle of the piece. */
	private record Risen(MovingBlockRenderState block, double x, double y, double z) {
	}

	/** The blocks of the piece last drawn, kept between frames. */
	private LandShape of;
	private int by, lit;
	private List<MovingBlockRenderState> blocks = List.of();
	/** For each swell, the blocks of the world it has lifted so far. */
	private final java.util.Map<LandPiece, it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<MovingBlockRenderState>> lifted = new java.util.WeakHashMap<>();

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
		state.risen = piece.motion() == LandMotion.ROLLS ? this.risen(piece, state.shape, state.pose) : null;
		if (state.risen != null) {
			return;
		}
		if (this.of != state.shape || this.by != piece.getId() || Math.abs(piece.tickCount - this.lit) >= LIT_EVERY) {
			this.of = state.shape;
			this.by = piece.getId();
			this.lit = piece.tickCount;
			this.blocks = blocks(piece);
		}
		state.blocks = this.blocks;
		turnsView(partial);
	}

	/** The ground a swell has under it now: each column's top block, and as many under it as its lower neighbours leave bare. */
	private List<Risen> risen(LandPiece piece, LandShape shape, LandPiece.Pose pose) {
		List<Risen> out = new ArrayList<>();
		if (!(piece.level() instanceof ClientLevel level)) {
			return out;
		}
		it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<MovingBlockRenderState> found = this.lifted.computeIfAbsent(piece, p -> new it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap<>());
		for (int x = 0; x < shape.wide; x++) {
			for (int z = 0; z < shape.across; z++) {
				double lift = pose.lift(x, z);
				if (lift < LandPiece.SHOWS) {
					continue;
				}
				double top = shape.top(x, z) + lift, low = shape.top(x, z);
				for (int side = 0; side < 4; side++) {
					int nx = x + (side == 0 ? 1 : side == 1 ? -1 : 0), nz = z + (side == 2 ? 1 : side == 3 ? -1 : 0);
					if (shape.has(nx, nz)) {
						low = Math.min(low, shape.top(nx, nz) + pose.lift(nx, nz));
					}
				}
				// (never deeper than it's lifted: under that the real ground is still there to be seen)
				int deep = Math.clamp((int) Math.ceil(Math.min(top - low, lift)), 1, 6);
				Vec3 at = pose.world(x + 0.5 - shape.wide * 0.5, 0.0, z + 0.5 - shape.across * 0.5);
				for (int k = 1; k <= deep; k++) {
					BlockPos pos = BlockPos.containing(at.x, piece.getY() + shape.top(x, z) - k + 0.5, at.z);
					MovingBlockRenderState block = found.get(pos.asLong());
					if (block == null) {
						block = new MovingBlockRenderState();
						block.blockState = level.getBlockState(pos);
						// (lit as the open air over it is: in the ground it would be black)
						block.blockPos = pos.above(k + 1);
						block.randomSeedPos = pos;
						block.biome = level.getBiome(pos);
						block.cardinalLighting = level.cardinalLighting();
						block.lightEngine = level.getLightEngine();
						found.put(pos.asLong(), block);
					}
					if (block.blockState.getRenderShape() == RenderShape.MODEL) {
						out.add(new Risen(block, pos.getX() - piece.getX(), top - k, pos.getZ() - piece.getZ()));
					}
				}
			}
		}
		return out;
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
		if (state.risen != null) {
			for (Risen r : state.risen) {
				stack.pushPose();
				stack.translate(r.x, r.y, r.z);
				collector.submitMovingBlock(stack, r.block, state.outlineColor);
				stack.popPose();
			}
			super.submit(state, stack, collector, camera);
			return;
		}
		stack.pushPose();
		stack.translate(0.0, state.pose.up(), 0.0);
		stack.rotateDegrees(Axis.YP, (float) Math.toDegrees(state.pose.turn));
		stack.rotateDegrees(Axis.ZP, (float) Math.toDegrees(state.pose.lean));
		stack.translate(-state.shape.wide * 0.5, 0.0, -state.shape.across * 0.5);
		for (int i = 0; i < state.blocks.size(); i++) {
			LandShape.Cell cell = state.shape.cells.get(i);
			stack.pushPose();
			stack.translate(cell.x(), cell.y() + state.pose.lift(cell.x(), cell.z()), cell.z());
			collector.submitMovingBlock(stack, state.blocks.get(i), state.outlineColor);
			stack.popPose();
		}
		stack.popPose();
		super.submit(state, stack, collector, camera);
	}
}
