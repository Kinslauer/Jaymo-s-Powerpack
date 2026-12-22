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
 * copper grates, and the holes in doors and trapdoors, and push through leaves and mangrove roots.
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
 */
public final class SlipRules {
	private SlipRules() {
	}

	/** Everything the body can stream through (the soft things included). */
	public static final TagKey<Block> THROUGH = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "slip_through"));
	/** The soft things you walk straight through, no pushing needed. */
	public static final TagKey<Block> SOFT = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "soft_through"));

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

	/** A nanite body streaming through (leaves and roots too); Rubber-folk only squeeze through the hard kind. */
	public static boolean naniteSlip(final Player player) {
		if (player.level().isClientSide() && !FormRules.clientHasPowers.getAsBoolean()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.feature(NanoFeatures.SLIP) && slipForm(state.form());
	}

	/** Chilled part way through something: only the cold is stopping this player (they still get back out of it). */
	private static boolean chilledIn(final Player player) {
		if (player.isSpectator() || player.isPassenger() || player.level().isClientSide() && !FormRules.clientHasPowers.getAsBoolean()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.chilled() && state.switchedOn(NanoFeatures.SLIP) && slipForm(state.form());
	}

	// ---------------------------------------------------------------- your own game's side (the player it moves)

	/** Past the push (or already inside one): bars, fences and the holes in doors let you through. */
	private static boolean through;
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
			through = through && chilledIn(player) && touching(player.level(), player.getBoundingBox().deflate(1.0E-3), true) != null;
			wasInsideHard = through;
			if (through) {
				final Vec3 motion = player.getDeltaMovement();
				player.setDeltaMovement(motion.x * SQUEEZE_KEEP, motion.y, motion.z * SQUEEZE_KEEP);
				clientInsideAt = player.level().getGameTime();
			}
			return;
		}
		final Level level = player.level();
		final AABB box = player.getBoundingBox();
		final BlockState insideHard = touching(level, box.deflate(1.0E-3), true);
		// (Rubber-folk squeeze through the hard kind only: leaves are leaves to them)
		final boolean soft = naniteSlip(player);
		final BlockState insideSoft = insideHard != null || !soft ? null : touching(level, box.deflate(1.0E-3), false);

		// where the keys point, in the world
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		final double sin = Mth.sin(yaw);
		final double cos = Mth.cos(yaw);
		double wishX = travelInput.x * cos - travelInput.z * sin;
		double wishZ = travelInput.z * cos + travelInput.x * sin;
		final double wish = Math.sqrt(wishX * wishX + wishZ * wishZ);
		boolean pushing = false;
		if (wish > 0.05) {
			wishX /= wish;
			wishZ /= wish;
			// stopped by it, pushing straight in (not sliding along it): the keys point at one just in front of you
			if (player.horizontalCollision && player.getDeltaMovement().horizontalDistanceSqr() < 0.05 * 0.05) {
				pushing = touching(level, box.deflate(0.0, 0.02, 0.0).move(wishX * 0.2, 0.02, wishZ * 0.2), true) != null;
			}
		}
		final boolean jump = ClimbRules.input(player).jump();
		if (!pushing && jump && player.verticalCollision && !player.onGround()) {
			// rising (thrusters, a swarm) into one overhead
			pushing = touching(level, box.move(0.0, 0.2, 0.0), true) != null;
		}
		pushTicks = pushing ? pushTicks + 1 : 0;
		final boolean wasThrough = through;
		through = insideHard != null || pushTicks >= PUSH_AFTER;

		// sinking: crouched and still, on top of one (or already part way in)
		final boolean onTop = touching(level, new AABB(box.minX, box.minY - 0.05, box.minZ, box.maxX, box.minY - 1.0E-4, box.maxZ), !soft) != null;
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
			return chilledIn(player) && (!player.level().isClientSide() || player.isLocalPlayer() && through)
				&& !context.isAbove(original, pos, false) && inside(original, pos, player) ? Shapes.empty() : original;
		}
		// a cell's bars and doors, and a locked door, hold a body; the scout swarm gets through (HeldRules)
		if (NanoAttachments.get(player).form() != NanoForm.SWARM && HeldRules.holdsBody(player, state, player.level(), pos)) {
			return original;
		}
		if (state.is(SOFT) && !naniteSlip(player)) {
			return original;
		}
		final boolean top = context.isAbove(original, pos, false);
		if (!player.level().isClientSide()) {
			// the world goes along with whatever your game decides (so it never pulls you back), and only holds you up on top
			return top && !context.isDescending() ? original : Shapes.empty();
		}
		if (!player.isLocalPlayer()) {
			return original;
		}
		if (top) {
			return sinking ? Shapes.empty() : original;
		}
		return through || state.is(SOFT) ? Shapes.empty() : original;
	}

	/** Is this player part way into this shape, standing here? */
	private static boolean inside(final VoxelShape shape, final BlockPos pos, final Player player) {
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
					if (!state.is(THROUGH) || hardOnly && state.is(SOFT)) {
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
