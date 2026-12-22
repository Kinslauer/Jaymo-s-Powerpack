package com.jaymospowers.power.nanite.form;

import com.jaymospowers.power.nanite.NaniteBody;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Streaming through things with holes in them: the body's cubes slide through iron bars, fences and gates, chains,
 * copper grates, and the holes in doors and trapdoors, and push through leaves and mangrove roots. And through any gap
 * at all a block's shape leaves (see {@link #gaps}): a slab or a stair turned so you can see past it, the sliver round
 * a chest, an anvil, a cauldron's legs... the way it's open: a stair you could see through from the side is a way
 * through from the side, not from the front.
 *
 * <ul>
 * <li>Leaves and roots ({@link #SOFT}): you just walk (or run, or fall, or fly) through them, like pushing through a
 * bush. You can still stand on top of them; crouch there a moment, still, and you sink down through.</li>
 * <li>The rest ({@link #THROUGH}): walk into one and keep pushing for a moment, and you stream through it (a little
 * slower while you're inside). Brushing along a fence or a railing doesn't count: only pushing straight into it.
 * Crouch a moment, still, on top of one (a trapdoor, say) to sink through.</li>
 * </ul>
 *
 * Your own game decides when you go through (it's the one that moves you); the world goes along with it, so it never
 * pulls you back. Both lists are block tags, so a pack can add its own blocks.
 *
 * Chilled (see ChillRules), none of this works, except getting back out of the one you're already part way through.
 */
public final class SlipRules {
	private SlipRules() {
	}

	/** Everything the body can stream through (the soft things included). */
	public static final TagKey<Block> THROUGH = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "slip_through"));
	/** The soft things you walk straight through, no pushing needed. */
	public static final TagKey<Block> SOFT = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "soft_through"));

	/** The ways right through a block (see {@link #gaps}). */
	public static final int GAP_X = 1;
	public static final int GAP_Y = 2;
	public static final int GAP_Z = 4;
	public static final int ANY = GAP_X | GAP_Y | GAP_Z;

	/**
	 * The ways right through this block there's an opening, however small (GAP_X, GAP_Y, GAP_Z): bars and the like (the
	 * tags) every way; anything else, wherever its shape leaves part of the square uncovered, seen from that side (a full
	 * block: nowhere).
	 */
	public static int gaps(final BlockState state) {
		return state.is(THROUGH) ? ANY : ((SlipGaps) state).nanotech$gaps();
	}

	/** Can the body stream through this block any way at all? */
	public static boolean slips(final BlockState state) {
		return gaps(state) != 0;
	}

	/** Works out a block's gaps from its shape (once per block state: see SlipGaps). */
	public static int shapeGaps(final BlockState state) {
		if (state.isAir() || state.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
			return 0;
		}
		final VoxelShape collision;
		final VoxelShape outline;
		try {
			collision = state.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
			outline = state.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
		} catch (final RuntimeException e) {
			return 0; // (a block that needs a real world to say what shape it is: no gaps)
		}
		if (collision.isEmpty()) {
			return 0; // nothing to stream through: you walk through it anyway
		}
		int gaps = 0;
		for (net.minecraft.core.Direction.Axis axis : net.minecraft.core.Direction.Axis.values()) {
			// open both ways it's made: where you bump into it, and how it looks (soul sand is a little short to walk on, but it's a full block)
			final int minHole = axis == net.minecraft.core.Direction.Axis.Y ? 2 : 1;
			if (open(collision, axis, minHole) && (outline.isEmpty() || open(outline, axis, minHole))) {
				gaps |= bit(axis);
			}
		}
		return gaps;
	}

	public static int bit(final net.minecraft.core.Direction.Axis axis) {
		return switch (axis) {
			case X -> GAP_X;
			case Y -> GAP_Y;
			case Z -> GAP_Z;
		};
	}

	/**
	 * Seen from this side, does this shape leave any of the square uncovered (a way right through it)? Looking down
	 * ({@code minHole} 2), it takes a hole at least two pixels across: crouching on a chest shouldn't drop you into it
	 * through the sliver round its lid. (Worked out on the block's 16 by 16 pixels.)
	 */
	private static boolean open(final VoxelShape shape, final net.minecraft.core.Direction.Axis axis, final int minHole) {
		final boolean[] covered = new boolean[16 * 16];
		for (AABB box : shape.toAabbs()) {
			// the box seen from this side: two of its three ranges (u, v), in pixels
			final double u0 = axis == net.minecraft.core.Direction.Axis.X ? box.minZ : box.minX;
			final double u1 = axis == net.minecraft.core.Direction.Axis.X ? box.maxZ : box.maxX;
			final double v0 = axis == net.minecraft.core.Direction.Axis.Y ? box.minZ : box.minY;
			final double v1 = axis == net.minecraft.core.Direction.Axis.Y ? box.maxZ : box.maxY;
			for (int v = 0; v < 16; v++) {
				final double cv = (v + 0.5) / 16.0;
				if (cv < v0 || cv > v1) {
					continue;
				}
				for (int u = 0; u < 16; u++) {
					final double cu = (u + 0.5) / 16.0;
					if (cu >= u0 && cu <= u1) {
						covered[v * 16 + u] = true;
					}
				}
			}
		}
		for (int v = 0; v + minHole <= 16; v++) {
			for (int u = 0; u + minHole <= 16; u++) {
				boolean hole = true;
				for (int dv = 0; dv < minHole && hole; dv++) {
					for (int du = 0; du < minHole && hole; du++) {
						hole = !covered[(v + dv) * 16 + u + du];
					}
				}
				if (hole) {
					return true;
				}
			}
		}
		return false;
	}

	/** How long (ticks) you push into bars or a fence before you stream through, and crouch still on one to sink through. */
	public static final int PUSH_AFTER = 5;
	public static final int SINK_AFTER = 8;
	/** Speed kept each tick inside: squeezing through bars and the like, and pushing through leaves (and falling through them). */
	public static final double SQUEEZE_KEEP = 0.5;
	public static final double SOFT_KEEP = 0.9;
	public static final double SOFT_FALL_KEEP = 0.85;

	/** The shapes the body streams through in: its own, and the loose ones (a swarm, a glider, thrusters, the grapple, the legs form). */
	public static boolean slipForm(final NanoForm form) {
		return switch (form) {
			case HUMAN, SQUEEZE, SWARM, THRUST, GLIDER, GRAPPLE, LEGS, RISEN -> true;
			default -> false;
		};
	}

	/** Can this player stream through things right now (a nanite body, or Rubber-folk squeezing: {@link RubberRules})? */
	public static boolean canSlip(final Player player) {
		if (player.isSpectator() || player.isPassenger()) {
			return false;
		}
		return naniteSlip(player) || RubberRules.rubber(player);
	}

	/** A nanite body streaming through (leaves and roots, and any gap at all, too); Rubber-folk only squeeze through bars and the like. */
	public static boolean naniteSlip(final Player player) {
		if (player.level().isClientSide() && !FormRules.clientHasPowers.getAsBoolean()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.feature(NanoFeatures.SLIP) && slipForm(state.form());
	}

	/** Chilled part way through something: only the cold is stopping this player (they still get back out of it). */
	public static boolean chilledIn(final Player player) {
		if (player.isSpectator() || player.isPassenger() || player.level().isClientSide() && !FormRules.clientHasPowers.getAsBoolean()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.chilled() && state.switchedOn(NanoFeatures.SLIP) && slipForm(state.form());
	}

	// ---------------------------------------------------------------- your own game's side (the player it moves)

	/** Past the push (or already inside one): bars, fences and the holes in doors let you through. */
	private static boolean through;
	/** The way you went in (GAP_X, GAP_Y or GAP_Z): a block with a gap only some ways lets you through only that way. */
	private static int throughWay = ANY;
	/** Crouched still on top of one a moment: sinking down through it. */
	private static boolean sinking;
	private static int pushTicks;
	private static int sinkTicks;
	/** Inside one last tick (the hard kind, and the soft kind), for the sounds as you go in. */
	private static boolean wasInsideHard;
	private static boolean wasInsideSoft;
	private static int softSoundRest;

	/** Is the local player streaming through right now (for the look)? */
	public static boolean clientThrough() {
		return through;
	}

	/** When the local player was last part way through one (game time; the camera looks past them for a moment after). */
	public static long clientInsideAt = Long.MIN_VALUE;

	/**
	 * Once a tick, before your own player moves: are you pushing into something you can stream through (or sinking
	 * down through one)? Inside one, you go a little slower.
	 */
	public static void clientTick(final Player player, final Vec3 travelInput) {
		if (!canSlip(player)) {
			sinking = false;
			pushTicks = 0;
			sinkTicks = 0;
			wasInsideSoft = false;
			// chilled part way through: still let out the way you were going (but into nothing new)
			final BlockState stuck = chilledIn(player) && through ? touching(player.level(), player.getBoundingBox().deflate(1.0E-3), true) : null;
			through = stuck != null;
			wasInsideHard = stuck != null;
			if (stuck != null) {
				final Vec3 motion = player.getDeltaMovement();
				player.setDeltaMovement(motion.x * SQUEEZE_KEEP, motion.y, motion.z * SQUEEZE_KEEP);
				clientInsideAt = player.level().getGameTime();
			}
			return;
		}
		final Level level = player.level();
		final AABB box = player.getBoundingBox();
		// (Rubber-folk squeeze through bars and the like only: leaves are leaves to them, and a chest is a chest)
		final boolean body = naniteSlip(player);
		final BlockState insideHard = touching(level, box.deflate(1.0E-3), true, ANY, body);
		final BlockState insideSoft = insideHard != null || !body ? null : touching(level, box.deflate(1.0E-3), false);

		// where the keys point, in the world
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		final double sin = Mth.sin(yaw);
		final double cos = Mth.cos(yaw);
		double wishX = travelInput.x * cos - travelInput.z * sin;
		double wishZ = travelInput.z * cos + travelInput.x * sin;
		final double wish = Math.sqrt(wishX * wishX + wishZ * wishZ);
		boolean pushing = false;
		int pushWay = ANY;
		if (wish > 0.05) {
			wishX /= wish;
			wishZ /= wish;
			// stopped by it, pushing straight in (not sliding along it): the keys point at one just in front of you (open
			// that way, for a block with a gap only some ways)
			if (player.horizontalCollision && player.getDeltaMovement().horizontalDistanceSqr() < 0.05 * 0.05) {
				pushWay = Math.abs(wishX) >= Math.abs(wishZ) ? GAP_X : GAP_Z;
				pushing = touching(level, box.deflate(0.0, 0.02, 0.0).move(wishX * 0.2, 0.02, wishZ * 0.2), true, pushWay, body) != null;
			}
		}
		final boolean jump = ClimbRules.input(player).jump();
		if (!pushing && jump && player.verticalCollision && !player.onGround()) {
			// rising (thrusters, a swarm) into one overhead
			pushWay = GAP_Y;
			pushing = touching(level, box.move(0.0, 0.2, 0.0), true, GAP_Y, body) != null;
		}
		pushTicks = pushing ? pushTicks + 1 : 0;
		final boolean wasThrough = through;
		through = insideHard != null || pushTicks >= PUSH_AFTER;
		if (pushTicks >= PUSH_AFTER && insideHard == null) {
			throughWay = pushWay; // (inside, you keep the way you went in)
		} else if (!through) {
			throughWay = ANY;
		}

		// sinking: crouched and still, on top of one (or already part way in) that's open downward
		final boolean onTop = touching(level, new AABB(box.minX, box.minY - 0.05, box.minZ, box.maxX, box.minY - 1.0E-4, box.maxZ), !body, GAP_Y, body) != null;
		final boolean holding = player.isShiftKeyDown() && wish < 0.05 && (onTop || insideHard != null || insideSoft != null);
		sinkTicks = holding ? sinkTicks + 1 : 0;
		sinking = sinkTicks >= SINK_AFTER;

		// squeezing through is a little slower; pushing through leaves only a touch (and they slow a fall)
		final Vec3 motion = player.getDeltaMovement();
		if (insideHard != null) {
			player.setDeltaMovement(motion.x * SQUEEZE_KEEP, motion.y, motion.z * SQUEEZE_KEEP);
		} else if (insideSoft != null) {
			player.setDeltaMovement(motion.x * SOFT_KEEP, motion.y < 0.0 ? motion.y * SOFT_FALL_KEEP : motion.y, motion.z * SOFT_KEEP);
		}

		// the sound of going in (only you hear this one; the world plays it for everyone else)
		if (softSoundRest > 0) {
			softSoundRest--;
		}
		if (insideHard != null && !wasInsideHard || through && !wasThrough && insideHard == null) {
			final BlockState sound = insideHard != null ? insideHard : touching(level, box.inflate(0.25, 0.0, 0.25), true);
			if (sound != null) {
				level.playLocalSound(player.getX(), player.getY() + 0.9, player.getZ(), sound.getSoundType().getHitSound(), SoundSource.PLAYERS,
					0.55F, 1.35F + player.getRandom().nextFloat() * 0.15F, false);
			}
		}
		if (insideSoft != null && !wasInsideSoft && softSoundRest == 0) {
			level.playLocalSound(player.getX(), player.getY() + 0.9, player.getZ(), insideSoft.getSoundType().getStepSound(), SoundSource.PLAYERS,
				0.35F, 0.9F + player.getRandom().nextFloat() * 0.2F, false);
			softSoundRest = 6;
		}
		wasInsideHard = insideHard != null;
		wasInsideSoft = insideSoft != null;
		if (insideHard != null || insideSoft != null) {
			clientInsideAt = level.getGameTime();
		}
	}

	/** The collision shape this player gets for one of these blocks ({@code original}: its normal one). */
	public static VoxelShape shape(final BlockState state, final BlockPos pos, final CollisionContext context, final Player player, final VoxelShape original) {
		if (!canSlip(player)) {
			// chilled part way through it: only the one you're in lets you out
			if (chilledIn(player) && (!player.level().isClientSide() || player.isLocalPlayer() && through)
				&& !context.isAbove(original, pos, false) && overlaps(original, pos, player)) {
				return Shapes.empty();
			}
			return original;
		}
		if (!naniteSlip(player) && (!state.is(THROUGH) || state.is(SOFT) || HeldRules.holdsBody(player, state, player.level(), pos))) {
			return original; // (Rubber-folk: bars and the like only, and a cell or a locked door still holds them)
		}
		final boolean top = context.isAbove(original, pos, false);
		if (!player.level().isClientSide()) {
			// the world goes along with whatever your game decides (so it never pulls you back), and only holds you up on top
			return top && !context.isDescending() ? original : Shapes.empty();
		}
		if (!player.isLocalPlayer()) {
			return original;
		}
		final int gaps = gaps(state);
		if (top) {
			return sinking && (gaps & GAP_Y) != 0 ? Shapes.empty() : original;
		}
		return through && (gaps & throughWay) != 0 || state.is(SOFT) ? Shapes.empty() : original;
	}

	/** Is this player part way into this block's shape here? */
	private static boolean overlaps(final VoxelShape shape, final BlockPos pos, final Player player) {
		final AABB box = player.getBoundingBox().deflate(1.0E-3);
		for (AABB part : shape.toAabbs()) {
			if (part.move(pos).intersects(box)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * One of these blocks whose normal shape overlaps this box (the hard kind only, or either kind), or null if none.
	 * (Leaves inside {@code hardOnly}'s search are skipped: they're the soft kind.)
	 */
	public static @Nullable BlockState touching(final BlockGetter level, final AABB box, final boolean hardOnly) {
		return touching(level, box, hardOnly, ANY);
	}

	/** The same, counting only blocks open one of these ways (GAP_X, GAP_Y, GAP_Z: bars and the like are open every way). */
	public static @Nullable BlockState touching(final BlockGetter level, final AABB box, final boolean hardOnly, final int ways) {
		return touching(level, box, hardOnly, ways, true);
	}

	/** {@code anyGap}: any block with a gap in it; false: only bars and the like. */
	private static @Nullable BlockState touching(final BlockGetter level, final AABB box, final boolean hardOnly, final int ways, final boolean anyGap) {
		final int x0 = Mth.floor(box.minX);
		final int y0 = Mth.floor(box.minY);
		final int z0 = Mth.floor(box.minZ);
		final int x1 = Mth.floor(box.maxX);
		final int y1 = Mth.floor(box.maxY);
		final int z1 = Mth.floor(box.maxZ);
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = x0; x <= x1; x++) {
			for (int y = y0; y <= y1; y++) {
				for (int z = z0; z <= z1; z++) {
					pos.set(x, y, z);
					final BlockState state = level.getBlockState(pos);
					if ((gaps(state) & ways) == 0 || !anyGap && !state.is(THROUGH) || hardOnly && state.is(SOFT)) {
						continue;
					}
					final VoxelShape shape = state.getCollisionShape(level, pos);
					if (!shape.isEmpty() && shape.bounds().move(pos).intersects(box)) {
						for (AABB part : shape.toAabbs()) {
							if (part.move(pos).intersects(box)) {
								return state;
							}
						}
					}
				}
			}
		}
		return null;
	}
}
