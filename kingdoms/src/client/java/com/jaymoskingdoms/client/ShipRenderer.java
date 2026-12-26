package com.jaymoskingdoms.client;

import com.jaymoskingdoms.sailing.Hull;
import com.jaymoskingdoms.sailing.OarBlock;
import com.jaymoskingdoms.sailing.SailBlock;
import com.jaymoskingdoms.sailing.Ship;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Unit;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.MovingBlockRenderState;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * (0.7.7) A ship under sail, block for block, turned to its heading, heeling in its turns and rocking on the swell
 * (harder in a storm). What the game draws with a block entity's own renderer (a chest, a sign's words, a banner) is drawn
 * from a copy of it made here ({@link Aboard}), from what the server sends of it ({@link Ship#SHOWN}).
 */
public final class ShipRenderer extends EntityRenderer<Ship, ShipRenderer.State> {
	/** The swell: its roll and pitch (degrees) in fair weather and in a storm, and how fast it rolls. */
	static final float ROLL_FAIR = 1.2F, ROLL_STORM = 4.5F, PITCH_FAIR = 0.6F, PITCH_STORM = 2.5F, SWELL_SPEED = 0.06F;
	/** Below this much sail set (0 to 1), the sails are drawn furled on their yards. */
	static final float FURLED_BELOW = 0.1F;
	/**
	 * (0.7.18) Oars run out: how far each stroke sweeps fore and aft and how steeply it dips (degrees), how much deeper the
	 * blade bites on the pull, and how much longer the oar is drawn than its model (stretched along its length).
	 */
	static final float OAR_SWEEP = 28.0F, OAR_DIP = 36.0F, OAR_BITE = 12.0F, OAR_LENGTH = 2.5F;
	/** Where an oar turns in its lock, in its (north-facing) model's pixels. */
	static final float PIVOT_X = 8.0F, PIVOT_Y = 5.5F, PIVOT_Z = 1.0F;
	/**
	 * (gb-sails) The sails' belly, as a share of the model's: hanging slack in a calm, full in a good wind (a strong one fills
	 * them a little past it). It eases toward what the wind gives by this share a tick.
	 */
	static final float SLACK = 0.7F, FULL_MOST = 1.15F, FILL_EASE = 0.12F;
	/** Gusts swell and ease the belly by this share (at a full wind), slowly; a ripple runs up the cloth by this share. */
	static final float GUST = 0.18F, GUST_SPEED = 0.11F, RIPPLE = 0.06F, RIPPLE_SPEED = 0.35F;
	/** Flapping: how much of the belly the cloth flogs away (it snaps between that and full), and how fast. */
	static final float FLAP = 0.4F, FLAP_SPEED = 1.6F;
	/** Turning this many degrees a tick across the wind sets them flapping hard; in irons they flog with the wind's strength. */
	static final float FLAP_TURN = 2.5F, IRONS_FROM = 125.0F;
	/**
	 * The belly is never drawn shallower than this. The sail's block model holds its yard and the ropes to the mast too, which
	 * the scale takes with it: this keeps the yard round and the ropes all but reaching the mast.
	 */
	static final float THINNEST = 0.7F;
	/** The yard's middle, in front of the sail block's face (pixels): the cloth stands out from it and the yard stays put. */
	static final float YARD = 0.5F;

	public static final class State extends EntityRenderState {
		final List<MovingBlockRenderState> blocks = new ArrayList<>();
		final List<Ship.Piece> pieces = new ArrayList<>();
		float yaw, heel, pitch;
		Model.Simple dryMask;
		/** (0.7.18) Oars run out, drawn on their own: each one's piece, its facing's turn, its sweep and dip, and its look. */
		final List<Ship.Piece> oars = new ArrayList<>();
		final List<float[]> oarAngles = new ArrayList<>();
		final List<MovingBlockRenderState> oarBlocks = new ArrayList<>();
		/** Her block entities with renderers of their own: each one's piece and its render state. */
		final List<Ship.Piece> shownPieces = new ArrayList<>();
		final List<BlockEntityRenderState> shown = new ArrayList<>();
		/** (gb-sails) Each block's belly (sails only, else NaN): how far its cloth stands out from where it hangs. */
		final List<Float> belly = new ArrayList<>();
		/** How her star engine burns ({@link Ship#star()}), its bells' places and the way each one's fire goes, and the time. */
		int star;
		float time;
		final List<Ship.Piece> bells = new ArrayList<>();
	}

	/** (gb-sails) Each ship's sails as the wind has them: {the tick last eased, how full}. */
	private static final Map<Ship, float[]> FILL = new WeakHashMap<>();

	/**
	 * The client's copies of a ship's block entities, made from her pieces and what the server sent of them, made again
	 * whenever either changes (a gun loaded, a furnace lit up).
	 */
	static final class Aboard {
		final List<Ship.Piece> of;
		final @org.jspecify.annotations.Nullable List<Ship.Shown> sent;
		final Map<Integer, BlockEntity> entities = new HashMap<>();

		Aboard(List<Ship.Piece> of, @org.jspecify.annotations.Nullable List<Ship.Shown> sent) {
			this.of = of;
			this.sent = sent;
		}
	}

	private static final Map<Ship, Aboard> ABOARD = new WeakHashMap<>();
	/** A block entity of some mod's that couldn't be copied or drawn aboard is only logged the once. */
	private static boolean warned;

	/** Each hull's dry hold, as a mask that keeps the sea it floats in from showing inside it (as a boat's does). */
	private static final Map<Hull, Model.Simple> MASKS = new WeakHashMap<>();
	/** (salvage) The same with water still in her hold: its cells under that water left out (so the sea shows in them). */
	private static final Map<Hull, Object[]> FLOODED_MASKS = new WeakHashMap<>();

	public ShipRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.0F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(Ship entity, float partialTicks) {
		return entity.getBoundingBox();
	}

	@Override
	public void extractRenderState(Ship ship, State state, float partialTicks) {
		super.extractRenderState(ship, state, partialTicks);
		state.blocks.clear();
		state.pieces.clear();
		state.belly.clear();
		state.bells.clear();
		state.oars.clear();
		state.oarAngles.clear();
		state.oarBlocks.clear();
		state.shownPieces.clear();
		state.shown.clear();
		Hull h = ship.hull();
		if (h == null || !(ship.level() instanceof ClientLevel level)) {
			return;
		}
		// sails all but furled are drawn rolled up on their yards
		boolean furled = ship.sailSet() < FURLED_BELOW;
		// (gb-sails) set, they billow with the gusts, flap turning across the wind, and hang slack in a calm
		float time = ship.tickCount + partialTicks;
		float[] sea = furled ? null : sailing(ship, level, time);
		int rowing = ship.rowing();
		// the stroke: the blade sweeps aft through the water on the pull and comes forward lifted on the return
		float phase = (ship.tickCount + partialTicks) % Ship.STROKE / Ship.STROKE * Mth.TWO_PI;
		float sweep = Mth.cos(phase) * OAR_SWEEP * rowing, dip = OAR_DIP + OAR_BITE * Mth.sin(phase);
		for (Ship.Piece piece : h.pieces) {
			BlockState shown = piece.blockState();
			if (rowing != 0 && shown.getBlock() instanceof OarBlock) {
				Direction facing = shown.getValue(OarBlock.FACING);
				shown = shown.setValue(OarBlock.OAR, OarBlock.Oar.LOCK);
				MovingBlockRenderState loom = new MovingBlockRenderState();
				loom.blockState = shown.setValue(OarBlock.OAR, OarBlock.Oar.LOOM).setValue(OarBlock.FACING, Direction.NORTH);
				Vec3 at = ship.toWorld(piece.x(), piece.y() + 0.5, piece.z());
				loom.blockPos = BlockPos.containing(at);
				loom.randomSeedPos = new BlockPos(piece.x(), piece.y(), piece.z());
				loom.biome = level.getBiome(loom.blockPos);
				loom.cardinalLighting = level.cardinalLighting();
				loom.lightEngine = level.getLightEngine();
				state.oars.add(piece);
				// the oars on her left sweep the other way round to those on her right, so all pull her ahead
				float side = facing == Direction.WEST || facing == Direction.SOUTH ? -1.0F : 1.0F;
				state.oarAngles.add(new float[] {facing.toYRot() + 180.0F, sweep * side, dip});
				state.oarBlocks.add(loom);
			}
			if (furled && shown.getBlock() instanceof SailBlock) {
				shown = shown.setValue(SailBlock.FURLED, true);
			}
			if (shown.getRenderShape() != RenderShape.MODEL) {
				continue;
			}
			Vec3 at = ship.toWorld(piece.x(), piece.y() + 0.5, piece.z());
			MovingBlockRenderState block = new MovingBlockRenderState();
			block.blockState = shown;
			block.blockPos = BlockPos.containing(at);
			block.randomSeedPos = new BlockPos(piece.x(), piece.y(), piece.z());
			block.biome = level.getBiome(block.blockPos);
			block.cardinalLighting = level.cardinalLighting();
			block.lightEngine = level.getLightEngine();
			state.blocks.add(block);
			state.pieces.add(piece);
			state.belly.add(sea != null && shown.getBlock() instanceof SailBlock ? belly(sea, piece, time) : Float.NaN);
		}
		this.extractShown(ship, h, level, state, partialTicks);
		int water = ship.flooded();
		if (h.masked.length == 0 || ship.foundering()) {
			state.dryMask = null;
		} else if (water <= 0) {
			state.dryMask = MASKS.computeIfAbsent(h, hull -> mask(hull, null));
		} else {
			Object[] cached = FLOODED_MASKS.get(h);
			if (cached == null || (int)cached[0] != water) {
				cached = new Object[] {water, mask(h, ship)};
				FLOODED_MASKS.put(h, cached);
			}
			state.dryMask = (Model.Simple)cached[1];
		}
		state.yaw = Mth.rotLerp(partialTicks, ship.yRotO, ship.getYRot());
		state.star = ship.star();
		state.time = ship.tickCount + partialTicks;
		if (state.star > 0) {
			for (int bell : h.bells) {
				state.bells.add(h.pieces.get(bell));
			}
			// (on her star engine she keeps level)
			state.heel = state.pitch = 0.0F;
			return;
		}
		float storm = level.getThunderLevel(partialTicks), t = (ship.tickCount + partialTicks) * SWELL_SPEED;
		// a bigger ship rocks less
		float size = 10.0F / Math.max(10.0F, h.waterline);
		state.heel = Mth.lerp(partialTicks, ship.heelO, ship.heel) + Mth.sin(t) * Mth.lerp(storm, ROLL_FAIR, ROLL_STORM) * size;
		state.pitch = Mth.sin(t * 0.73F + 1.3F) * Mth.lerp(storm, PITCH_FAIR, PITCH_STORM) * size;
	}

	private static final net.minecraft.resources.Identifier WHITE = net.minecraft.resources.Identifier.withDefaultNamespace("textures/block/white_concrete.png");
	/** A bell's fire: how long it is hanging still, under way and under boost (blocks), and the colours of its glow and its heart. */
	private static final float[] FIRE = {0.0F, 0.5F, 2.2F, 4.6F};
	private static final int FIRE_GLOW = 0x5AFF9A40, FIRE_HEART = 0xD0D8F4FF;

	/** The fire out of the star bell at {@code p}: a long glow round a short bright heart, flickering. */
	private static void fire(Ship.Piece p, State state, PoseStack poseStack, SubmitNodeCollector collector) {
		Direction way = p.blockState().getValue(com.jaymoskingdoms.sailing.StarBellBlock.FACING);
		float flicker = 0.88F + 0.12F * Mth.sin(state.time * 1.9F + p.x() * 2.0F + p.y()), length = FIRE[Mth.clamp(state.star, 0, 3)] * flicker;
		poseStack.pushPose();
		poseStack.translate(p.x(), p.y() + 0.5F, p.z());
		collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucentEmissive(WHITE), (pose, buffer) -> {
			cone(buffer, pose, way, 0.36F, length, FIRE_GLOW);
			cone(buffer, pose, way, 0.2F, length * 0.55F, FIRE_HEART);
		});
		poseStack.popPose();
	}

	/** A four-sided spike {@code wide} across its foot, half a block out along {@code way}, {@code length} long; seen from both sides. */
	private static void cone(com.mojang.blaze3d.vertex.VertexConsumer buffer, PoseStack.Pose pose, Direction way, float wide, float length, int colour) {
		float fx = way.getStepX(), fy = way.getStepY(), fz = way.getStepZ();
		// two ways across it
		float ax = way.getAxis() == Direction.Axis.X ? 0.0F : 1.0F, ay = way.getAxis() == Direction.Axis.X ? 1.0F : 0.0F;
		float by = way.getAxis() == Direction.Axis.Z ? 1.0F : 0.0F, bz = way.getAxis() == Direction.Axis.Z ? 0.0F : 1.0F;
		float[][] foot = new float[4][];
		for (int i = 0; i < 4; i++) {
			float a = (i == 0 || i == 3 ? -wide : wide), b = (i < 2 ? -wide : wide);
			foot[i] = new float[] {fx * 0.42F + ax * a, fy * 0.42F + ay * a + by * b, fz * 0.42F + bz * b};
		}
		float tx = fx * (0.42F + length), ty = fy * (0.42F + length), tz = fz * (0.42F + length);
		for (int i = 0; i < 4; i++) {
			float[] p = foot[i], q = foot[(i + 1) % 4];
			for (int side = 0; side < 2; side++) {
				float[] one = side == 0 ? p : q, two = side == 0 ? q : p;
				point(buffer, pose, one[0], one[1], one[2], colour, 0.0F, 1.0F);
				point(buffer, pose, two[0], two[1], two[2], colour, 1.0F, 1.0F);
				point(buffer, pose, tx, ty, tz, colour & 0xFFFFFF, 1.0F, 0.0F);
				point(buffer, pose, tx, ty, tz, colour & 0xFFFFFF, 0.0F, 0.0F);
			}
		}
	}

	private static void point(com.mojang.blaze3d.vertex.VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, int colour, float u, float v) {
		buffer.addVertex(pose, x, y, z).setColor(colour).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0.0F, 1.0F, 0.0F);
	}

	/** (gb-sails) Her sails this frame: {how full (eased), the gust's share, how hard they flap}. */
	private static float[] sailing(Ship ship, ClientLevel level, float time) {
		float yaw = ship.getYRot();
		float wind = com.jaymoskingdoms.sailing.Winds.clientStrength(level, ship.getX(), ship.getZ()) * com.jaymoskingdoms.sailing.WindPush.exposure(ship);
		float off = com.jaymoskingdoms.sailing.Winds.clientOffWind(yaw);
		float target = Mth.clamp(ship.sailSet() * com.jaymoskingdoms.sailing.Winds.clientCatches(yaw) * wind, 0.0F, FULL_MOST);
		float[] fill = FILL.computeIfAbsent(ship, s -> new float[] {s.tickCount, target});
		while (fill[0] < ship.tickCount) {
			fill[0]++;
			fill[1] += (target - fill[1]) * FILL_EASE;
		}
		// turning across the wind (her bow through it, or her stern) they spill it and flog; head to it, they flog anyway
		float turn = Math.abs(Mth.wrapDegrees(ship.getYRot() - ship.yRotO));
		float across = 1.0F - Math.abs(off - 90.0F) / 90.0F;
		float flap = Math.max(Mth.clamp(turn / FLAP_TURN, 0.0F, 1.0F) * (0.4F + 0.6F * across),
			off > IRONS_FROM ? Mth.clamp((off - IRONS_FROM) / (180.0F - IRONS_FROM) * 2.0F, 0.0F, 1.0F) * Mth.clamp(wind, 0.0F, 1.0F) : 0.0F);
		float gust = GUST * Mth.clamp(wind, 0.0F, 1.2F) * (0.6F * Mth.sin(time * GUST_SPEED) + 0.4F * Mth.sin(time * GUST_SPEED * 2.7F + 1.3F));
		return new float[] {fill[1], gust, flap};
	}

	/** (gb-sails) The belly of the sail at {@code piece}: the wind's fill, its gust and a ripple up the sheet, and any flogging. */
	private static float belly(float[] sea, Ship.Piece piece, float time) {
		float fill = sea[0];
		float b = SLACK + (1.0F - SLACK) * Math.min(1.0F, fill) + Math.max(0.0F, fill - 1.0F);
		b *= 1.0F + sea[1] * fill + RIPPLE * fill * Mth.sin(time * RIPPLE_SPEED - piece.y() * 0.9F + piece.x() * 0.4F);
		// slack in a calm, the cloth sags and stirs a little
		b += (1.0F - Math.min(1.0F, fill)) * 0.06F * Mth.sin(time * 0.05F + piece.z() * 0.7F);
		if (sea[2] > 0.0F) {
			// it snaps between spilled and full, never inside out
			float flog = 0.5F + 0.5F * Mth.sin(time * FLAP_SPEED + piece.y() * 1.3F + piece.x() * 0.7F + piece.z() * 0.5F);
			b = Mth.lerp(sea[2], b, b * (1.0F - FLAP * flog));
		}
		return Mth.clamp(b, THINNEST, FULL_MOST + GUST);
	}

	/** Her chests, signs, banners and the like, drawn by their own renderers from the client's copies of them. */
	@SuppressWarnings({"unchecked", "rawtypes"})
	private void extractShown(Ship ship, Hull h, ClientLevel level, State state, float partialTicks) {
		List<Ship.Shown> sent = ship.getAttached(Ship.SHOWN);
		Aboard aboard = ABOARD.get(ship);
		if (aboard == null || aboard.of != h.pieces || aboard.sent != sent) {
			aboard = copy(h, sent, level);
			ABOARD.put(ship, aboard);
		}
		if (aboard.entities.isEmpty()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		BlockEntityRenderDispatcher dispatcher = mc.getBlockEntityRenderDispatcher();
		Vec3 camera = mc.gameRenderer.mainCamera().position();
		for (Map.Entry<Integer, BlockEntity> e : aboard.entities.entrySet()) {
			Ship.Piece piece = h.pieces.get(e.getKey());
			BlockEntity be = e.getValue();
			BlockEntityRenderer renderer = dispatcher.getRenderer(be);
			if (renderer == null) {
				continue;
			}
			Vec3 at = ship.toWorld(piece.x(), piece.y() + 0.5, piece.z());
			if (at.distanceToSqr(camera) > renderer.getViewDistance() * (double)renderer.getViewDistance()) {
				continue;
			}
			try {
				BlockEntityRenderState rs = (BlockEntityRenderState)renderer.createRenderState();
				renderer.extractRenderState(be, rs, partialTicks, camera, null);
				rs.lightCoords = LightCoordsUtil.getLightCoords(level, BlockPos.containing(at));
				state.shownPieces.add(piece);
				state.shown.add(rs);
			} catch (RuntimeException ex) {
				if (!warned) {
					warned = true;
					com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("A ship's {} couldn't be drawn under way", piece.blockState().getBlock(), ex);
				}
			}
		}
	}

	/** The client's copies of her block entities that have a renderer of their own. */
	private static Aboard copy(Hull h, @org.jspecify.annotations.Nullable List<Ship.Shown> sent, ClientLevel level) {
		Aboard aboard = new Aboard(h.pieces, sent);
		Map<Integer, CompoundTag> tags = new HashMap<>();
		if (sent != null) {
			for (Ship.Shown s : sent) {
				tags.put(s.piece(), s.tag());
			}
		}
		BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
		for (int i = 0; i < h.pieces.size(); i++) {
			BlockState bs = h.pieces.get(i).blockState();
			if (!(bs.getBlock() instanceof EntityBlock block)) {
				continue;
			}
			try {
				BlockEntity be = block.newBlockEntity(BlockPos.ZERO, bs);
				if (be == null || dispatcher.getRenderer(be) == null) {
					continue;
				}
				be.setLevel(level);
				CompoundTag tag = tags.get(i);
				if (tag != null) {
					be.loadWithComponents(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), tag));
				}
				aboard.entities.put(i, be);
			} catch (RuntimeException ex) {
				if (!warned) {
					warned = true;
					com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("A ship's {} couldn't be copied to draw", bs.getBlock(), ex);
				}
			}
		}
		return aboard;
	}

	/** A box over each column of the hold, from its lowest dry cell to the top of its highest. */
	private static Model.@org.jspecify.annotations.Nullable Simple mask(Hull h, @org.jspecify.annotations.Nullable Ship flooded) {
		Map<Long, int[]> columns = new HashMap<>();
		// (0.7.259) and the part-blocks inside her walls (Hull.masked)
		for (long cell : h.masked) {
			BlockPos p = BlockPos.of(cell);
			if (flooded != null && h.dry(p.getX(), p.getY(), p.getZ()) && flooded.wetInHold(h, p.getX(), p.getY(), p.getZ())) {
				continue;
			}
			int[] span = columns.computeIfAbsent(BlockPos.asLong(p.getX(), 0, p.getZ()), k -> new int[] {Integer.MAX_VALUE, Integer.MIN_VALUE});
			span[0] = Math.min(span[0], p.getY());
			span[1] = Math.max(span[1], p.getY());
		}
		if (columns.isEmpty()) {
			return null;
		}
		MeshDefinition mesh = new MeshDefinition();
		CubeListBuilder boxes = CubeListBuilder.create();
		for (Map.Entry<Long, int[]> e : columns.entrySet()) {
			BlockPos c = BlockPos.of(e.getKey());
			int[] span = e.getValue();
			boxes.addBox((c.getX() - 0.5F) * 16.0F, span[0] * 16.0F, (c.getZ() - 0.5F) * 16.0F, 16.0F, (span[1] - span[0] + 1) * 16.0F, 16.0F);
		}
		mesh.getRoot().addOrReplaceChild("hold", boxes, PartPose.ZERO);
		return new Model.Simple(LayerDefinition.create(mesh, 16, 16).bakeRoot(), texture -> RenderTypes.waterMask());
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, -state.yaw);
		poseStack.rotateDegrees(Axis.ZP, state.heel);
		poseStack.rotateDegrees(Axis.XP, state.pitch);
		for (int i = 0; i < state.blocks.size(); i++) {
			Ship.Piece p = state.pieces.get(i);
			poseStack.pushPose();
			// a piece's place is its column's middle; a block is drawn from its corner
			poseStack.translate(p.x() - 0.5F, p.y(), p.z() - 0.5F);
			float belly = state.belly.get(i);
			if (!Float.isNaN(belly)) {
				// (gb-sails) the cloth stands out from where it hangs (its block's face the way it faces) as far as the wind fills it
				Direction facing = state.blocks.get(i).blockState.getValue(SailBlock.FACING);
				// about the yard's line, so the yard stays where it hangs
				float yard = YARD / 16.0F;
				float hx = facing == Direction.EAST ? 1.0F + yard : facing == Direction.WEST ? -yard : 0.0F;
				float hz = facing == Direction.SOUTH ? 1.0F + yard : facing == Direction.NORTH ? -yard : 0.0F;
				poseStack.translate(hx, 0.0F, hz);
				poseStack.scale(facing.getAxis() == Direction.Axis.X ? belly : 1.0F, 1.0F, facing.getAxis() == Direction.Axis.Z ? belly : 1.0F);
				poseStack.translate(-hx, 0.0F, -hz);
			}
			collector.submitMovingBlock(poseStack, state.blocks.get(i), state.outlineColor);
			poseStack.popPose();
		}
		BlockEntityRenderDispatcher dispatcher = Minecraft.getInstance().getBlockEntityRenderDispatcher();
		for (int i = 0; i < state.shown.size(); i++) {
			Ship.Piece p = state.shownPieces.get(i);
			poseStack.pushPose();
			poseStack.translate(p.x() - 0.5F, p.y(), p.z() - 0.5F);
			dispatcher.submit(state.shown.get(i), poseStack, collector, camera);
			poseStack.popPose();
		}
		for (int i = 0; i < state.oars.size(); i++) {
			Ship.Piece p = state.oars.get(i);
			float[] a = state.oarAngles.get(i);
			poseStack.pushPose();
			poseStack.translate(p.x(), p.y(), p.z());
			// turned to face outboard as its block does, then swung in its lock
			poseStack.rotateDegrees(Axis.YP, -a[0]);
			poseStack.translate(-0.5F, 0.0F, -0.5F);
			poseStack.translate(PIVOT_X / 16.0F, PIVOT_Y / 16.0F, PIVOT_Z / 16.0F);
			poseStack.rotateDegrees(Axis.YP, a[1]);
			poseStack.rotateDegrees(Axis.XP, -a[2]);
			poseStack.scale(1.0F, 1.0F, OAR_LENGTH);
			poseStack.translate(-PIVOT_X / 16.0F, -PIVOT_Y / 16.0F, -PIVOT_Z / 16.0F);
			collector.submitMovingBlock(poseStack, state.oarBlocks.get(i), state.outlineColor);
			poseStack.popPose();
		}
		for (Ship.Piece p : state.bells) {
			fire(p, state, poseStack, collector);
		}
		if (state.dryMask != null && state.star == 0) {
			collector.submitModel(state.dryMask, Unit.INSTANCE, poseStack, RenderTypes.waterMask(), state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
		}
		poseStack.popPose();
		super.submit(state, poseStack, collector, camera);
	}
}
