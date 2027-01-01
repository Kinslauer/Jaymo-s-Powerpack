package com.jaymospowers.core.finisher.scene;

import com.jaymospowers.JaymosPowers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The spots a takedown comes out of ({@link AmbushScenes}), each measured and its {@link Stage} laid, or null if this isn't
 * one: a perch over someone, the wall they're to be stuck to, a ceiling, an edge in front of them, a hatch under their feet,
 * something low between you. Only looks at blocks, so the client can ask too. Who may do it to whom is
 * {@code core/finisher/Ambushes}'s.
 */
public final class Spots {
	/** What someone standing on can be pulled down through besides a trapdoor: a grate, shoved aside and back. */
	public static final TagKey<Block> PULLED_THROUGH = TagKey.create(Registries.BLOCK, JaymosPowers.id("pulled_through"));
	// ---- measures (blocks)
	/** The zip kick's reach, flat, and how far over them you must be. */
	public static final double ZIP_NEAR = 2.2, ZIP_FAR = 10.0, ZIP_LOW = 2.0, ZIP_HIGH = 10.0;
	/** Hauled up to the wall: how far out from it they may be, how far to a side, and how far over them you must be. */
	public static final double STICK_FAR = 4.5, STICK_SIDE = 1.5, STICK_LOW = AmbushScenes.UNDER + 0.45, STICK_HIGH = 12.0;
	/** How far off the wall's face the middle of someone stuck to it is. */
	static final double FLAT = 0.16;
	/** From a ceiling: how far off over the floor they may be, and how far under you. */
	public static final double CEILING_FAR = 5.0, CEILING_SIDE = 2.5, CEILING_LOW = 2.2, CEILING_HIGH = 12.0;
	/** Off an edge: how near it they must be, and the least and most of a fall. */
	public static final double EDGE_NEAR = 1.8, EDGE_LOW = 3.0, EDGE_HIGH = 14.0;
	/** A hatch over your head: how far over your feet the feet on it may be. */
	public static final double HATCH_LOW = 1.9, HATCH_HIGH = 3.7;
	/** The least shaft under you to let them go down past you. */
	static final double SHAFT_LOW = 1.0;
	/** Cover: how far off they may be, and how low it is (over your feet). */
	public static final double COVER_NEAR = 0.9, COVER_FAR = 2.8;
	static final double COVER_LOW = 0.4, COVER_CLEAR = 1.5;
	/** The weapon snatched on a line: from how far. */
	public static final double LINE_NEAR = 3.2, LINE_FAR = 12.0;

	private Spots() {
	}

	private static Vec3 flat(LivingEntity me, LivingEntity foe) {
		return new Vec3(foe.getX() - me.getX(), 0.0, foe.getZ() - me.getZ());
	}

	private static float yaw(Vec3 way) {
		return Mth.wrapDegrees((float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F);
	}

	private static boolean sees(Level level, LivingEntity me, LivingEntity foe) {
		return level.clip(new ClipContext(me.getEyePosition(), foe.getBoundingBox().getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me))
			.getType() == HitResult.Type.MISS;
	}

	private static boolean solid(Level level, double x, double y, double z) {
		BlockPos pos = BlockPos.containing(x, y, z);
		return level.getBlockState(pos).getCollisionShape(level, pos).toAabbs().stream().anyMatch(b -> b.move(pos).contains(x, y, z));
	}

	/** On them from a perch, feet first. */
	public static @Nullable Stage zip(LivingEntity me, LivingEntity foe, boolean spare) {
		Level level = me.level();
		Vec3 flat = flat(me, foe);
		double off = flat.length(), floor = Stage.floor(level, foe, foe.position(), 1.0), air = me.getY() - floor;
		if (Double.isNaN(floor) || off < ZIP_NEAR || off > ZIP_FAR || air < ZIP_LOW || air > ZIP_HIGH || !sees(level, me, foe)) {
			return null;
		}
		Vec3 way = flat.scale(1.0 / off), mark = foe.position().subtract(way.scale(Stage.GAP));
		Stage stage = new Stage(mark.x, floor, mark.z, yaw(way), (float) air, (float) (off - Stage.GAP), 0.0F, false, 0.0F, 0.0F, spare);
		return stage.room(level, me, foe, AmbushScenes.of("A_ZIP_KICK"), 8.0F, 4.0F) ? stage : null;
	}

	/** Hauled up and stuck flat to the wall under the edge {@code me} stands on. */
	public static @Nullable Stage stick(LivingEntity me, LivingEntity foe, boolean spare) {
		Level level = me.level();
		Vec3 flat = flat(me, foe);
		Direction out = Direction.getApproximateNearest(flat.x, 0.0, flat.z);
		if (flat.lengthSqr() < 0.04 || !out.getAxis().isHorizontal()) {
			return null;
		}
		// (where the edge is: the last of the block underfoot, out that way)
		double edge = Double.NaN;
		for (double at = -0.35; at <= 1.3; at += 0.05) {
			if (!solid(level, me.getX() + out.getStepX() * at, me.getY() - 0.3, me.getZ() + out.getStepZ() * at)) {
				if (at > -0.3) {
					edge = at;
				}
				break;
			}
		}
		return Double.isNaN(edge) ? null : stuck(me, foe, out, edge, AmbushScenes.of("A_STICK"), spare);
	}

	/** The same from the wall itself, {@code side} of {@code me}, clung to. */
	public static @Nullable Stage stickWall(LivingEntity me, LivingEntity foe, Direction side, boolean spare) {
		Vec3 a = me.position().add(0.0, 0.3, 0.0), b = a.add(side.getStepX() * 1.2, 0.0, side.getStepZ() * 1.2);
		BlockHitResult hit = me.level().clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
		return hit.getType() == HitResult.Type.MISS ? null
			: stuck(me, foe, side.getOpposite(), -hit.getLocation().distanceTo(a), AmbushScenes.of("A_STICK_WALL"), spare);
	}

	/** {@code edge}: how far {@code out} of {@code me} the wall's face is. */
	private static @Nullable Stage stuck(LivingEntity me, LivingEntity foe, Direction out, double edge, Scene scene, boolean spare) {
		Level level = me.level();
		Vec3 flat = flat(me, foe), way = new Vec3(out.getStepX(), 0.0, out.getStepZ());
		double off = flat.dot(way), side = flat.subtract(way.scale(off)).length(), floor = Stage.floor(level, foe, foe.position(), 1.0), air = me.getY() - floor;
		if (Double.isNaN(floor) || off < edge + 0.3 || off > STICK_FAR || side > STICK_SIDE || air < STICK_LOW || air > STICK_HIGH) {
			return null;
		}
		// (flat all the way down the length of them)
		for (double down : new double[] {0.5, 1.2, 1.9}) {
			Vec3 a = me.position().add(way.scale(edge + 0.9)).add(0.0, -down, 0.0);
			BlockHitResult hit = level.clip(new ClipContext(a, a.subtract(way.scale(1.1)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
			if (hit.getType() == HitResult.Type.MISS || Math.abs(hit.getLocation().distanceTo(a) - 0.9) > 0.12) {
				return null;
			}
		}
		Stage stage = new Stage(me.getX(), floor, me.getZ(), yaw(way), (float) air, (float) (edge + FLAT), (float) (off - Stage.GAP), true, 0.0F, 0.0F, spare);
		// (the last of the way up is along the wall, nearer than the room asked for: looked at above)
		float[] key = new float[Scene.CHANNELS];
		for (float t = 4.0F; t <= 14.0F; t += 2.0F) {
			if (!stage.clearAt(level, foe, scene.foe.sample(t, key))) {
				return null;
			}
		}
		return sees(level, me, foe) ? stage : null;
	}

	/** Off the ceiling {@code me} clings to, behind them, and back up with them. */
	public static @Nullable Stage ceiling(LivingEntity me, LivingEntity foe, boolean spare) {
		Level level = me.level();
		double floor = Stage.floor(level, foe, foe.position(), 1.0), air = me.getY() - floor;
		if (Double.isNaN(floor) || air < CEILING_LOW || air > CEILING_HIGH) {
			return null;
		}
		Vec3 way = Vec3.directionFromRotation(0.0F, foe.yBodyRot), mark = new Vec3(foe.getX() - way.x * Stage.GAP, floor, foe.getZ() - way.z * Stage.GAP);
		Vec3 to = new Vec3(mark.x - me.getX(), 0.0, mark.z - me.getZ());
		double back = to.dot(way), side = to.subtract(way.scale(back)).length();
		if (Math.abs(back) > CEILING_FAR || side > CEILING_SIDE) {
			return null;
		}
		double over = ceiling(level, me, new Vec3(mark.x, me.getY() + 1.0, mark.z)), theirs = ceiling(level, me, new Vec3(foe.getX(), me.getY() + 1.0, foe.getZ()));
		if (Double.isNaN(over) || Double.isNaN(theirs) || Math.abs(over - theirs) > 0.3) {
			return null;
		}
		Stage stage = new Stage(mark.x, floor, mark.z, yaw(way), (float) air, (float) back, 0.0F, false, (float) (over - floor), 0.0F, spare);
		return stage.room(level, me, foe, AmbushScenes.of("A_CEILING"), 10.0F, 4.0F) ? stage : null;
	}

	private static double ceiling(Level level, LivingEntity me, Vec3 from) {
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(0.0, 2.0, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, me));
		return hit.getType() == HitResult.Type.MISS ? Double.NaN : hit.getLocation().y;
	}

	/** Booted off the edge in front of them. */
	public static @Nullable Stage edge(LivingEntity me, LivingEntity foe, boolean spare) {
		Level level = me.level();
		Vec3 flat = flat(me, foe);
		double floor = Stage.floor(level, foe, foe.position(), 1.0);
		if (Double.isNaN(floor) || flat.lengthSqr() < 0.04 || Math.abs(me.getY() - floor) > Stage.STEP) {
			return null;
		}
		Vec3 way = flat.normalize();
		for (double out = 0.4; out <= EDGE_NEAR; out += 0.2) {
			Vec3 at = foe.position().add(way.scale(out));
			if (!Double.isNaN(Stage.floor(level, foe, new Vec3(at.x, floor, at.z), 1.4))) {
				continue;
			}
			// (gone from under them there; where they'd come down is half a body further on)
			double far = out + 0.55;
			at = foe.position().add(way.scale(far));
			double low = Stage.floor(level, foe, new Vec3(at.x, floor, at.z), EDGE_HIGH);
			if (Double.isNaN(low) || floor - low < EDGE_LOW) {
				return null;
			}
			Vec3 mark = foe.position().subtract(way.scale(Stage.GAP));
			Stage stage = new Stage(mark.x, floor, mark.z, yaw(way), 0.0F, 0.0F, (float) far, false, 0.0F, (float) (floor - low), spare);
			return stage.room(level, me, foe, AmbushScenes.of("A_EDGE"), 99.0F, 10.0F) ? stage : null;
		}
		return null;
	}

	/** The hatch over {@code me}'s head somebody could be pulled down through, shut, or null. */
	public static @Nullable BlockPos hatch(LivingEntity me) {
		Level level = me.level();
		for (double up = 1.5; up <= HATCH_HIGH; up += 0.5) {
			BlockPos pos = BlockPos.containing(me.getX(), me.getY() + up, me.getZ());
			BlockState state = level.getBlockState(pos);
			if (!state.is(BlockTags.CLIMBABLE) && !state.getCollisionShape(level, pos).isEmpty()) {
				return state.getBlock() instanceof TrapDoorBlock ? !state.getValue(TrapDoorBlock.OPEN) && !state.is(Blocks.IRON_TRAPDOOR) ? pos : null
					: state.is(PULLED_THROUGH) ? pos : null;
			}
		}
		return null;
	}

	/** Whether {@code foe} stands on {@code hatch}. */
	public static boolean on(LivingEntity foe, BlockPos hatch) {
		double top = hatch.getY() + foe.level().getBlockState(hatch).getCollisionShape(foe.level(), hatch).max(Direction.Axis.Y);
		return Math.abs(foe.getY() - top) < 0.2 && Math.abs(foe.getX() - hatch.getX() - 0.5) < 0.8 && Math.abs(foe.getZ() - hatch.getZ() - 0.5) < 0.8;
	}

	/** Down through {@code hatch} onto the floor in front of {@code me}. */
	public static @Nullable Stage hatch(LivingEntity me, LivingEntity foe, BlockPos hatch, boolean spare) {
		double air = foe.getY() - me.getY();
		if (!me.onGround() || air < HATCH_LOW || air > HATCH_HIGH || !on(foe, hatch)) {
			return null;
		}
		for (int turn = 0; turn < 8; turn++) {
			Stage stage = new Stage(hatch.getX() + 0.5, me.getY(), hatch.getZ() + 0.5, Mth.wrapDegrees(me.getYRot() + turn * 45.0F), (float) air, 0.0F, 0.0F,
				false, 0.0F, 0.0F, spare);
			if (stage.room(me.level(), me, foe, AmbushScenes.of("A_HATCH"), 10.0F, 13.0F)) {
				return stage;
			}
		}
		return null;
	}

	/** Down through {@code hatch} and past {@code me} on the ladder, to the bottom of it. */
	public static @Nullable Stage shaft(LivingEntity me, LivingEntity foe, BlockPos hatch, boolean spare) {
		double air = foe.getY() - me.getY();
		if (!me.onClimbable() || air < HATCH_LOW - 0.6 || air > HATCH_HIGH || !on(foe, hatch)) {
			return null;
		}
		double x = hatch.getX() + 0.5, z = hatch.getZ() + 0.5, floor = Stage.floor(me.level(), me, new Vec3(x, me.getY(), z), 16.0);
		if (Double.isNaN(floor) || me.getY() - floor < SHAFT_LOW) {
			return null;
		}
		return new Stage(x, me.getY(), z, me.getYRot(), (float) air, 0.0F, 0.0F, false, 0.0F, (float) (me.getY() - floor), spare);
	}

	/** Over the top of something low between you, and down on your side of it. */
	public static @Nullable Stage cover(LivingEntity me, LivingEntity foe, boolean spare) {
		Level level = me.level();
		Vec3 flat = flat(me, foe);
		double off = flat.length(), floor = Stage.floor(level, me, me.position(), 1.0);
		if (Double.isNaN(floor) || off < COVER_NEAR || off > COVER_FAR || Math.abs(foe.getY() - me.getY()) > 0.6) {
			return null;
		}
		Vec3 way = flat.scale(1.0 / off);
		boolean low = false;
		for (double at = 0.3; at < off - 0.2; at += 0.1) {
			double x = me.getX() + way.x * at, z = me.getZ() + way.z * at;
			if (solid(level, x, floor + COVER_CLEAR, z) || solid(level, x, floor + 1.2, z)) {
				return null;
			}
			low |= solid(level, x, floor + COVER_LOW, z);
		}
		if (!low) {
			return null;
		}
		Stage stage = new Stage(me.getX(), floor, me.getZ(), yaw(way), 0.0F, 0.0F, (float) (off - Stage.GAP), false, 0.0F, 0.0F, spare);
		return stage.room(level, me, foe, AmbushScenes.of("A_COVER"), 16.0F, 10.0F) ? stage : null;
	}

	/** The weapon snatched out of their hand from where {@code me} stands, and them hauled in after it. */
	public static @Nullable Stage line(LivingEntity me, LivingEntity foe, boolean spare) {
		Level level = me.level();
		Vec3 flat = flat(me, foe);
		double off = flat.length(), floor = Stage.floor(level, me, me.position(), 1.0);
		if (Double.isNaN(floor) || off < LINE_NEAR || off > LINE_FAR || Math.abs(foe.getY() - floor) > 1.0 || !sees(level, me, foe)) {
			return null;
		}
		Stage stage = new Stage(me.getX(), floor, me.getZ(), yaw(flat), 0.0F, 0.0F, (float) (off - Stage.GAP), false, 0.0F, 0.0F, spare);
		return stage.room(level, me, foe, AmbushScenes.of("A_WRENCH_LINE"), 4.0F, 14.0F) ? stage : null;
	}
}
