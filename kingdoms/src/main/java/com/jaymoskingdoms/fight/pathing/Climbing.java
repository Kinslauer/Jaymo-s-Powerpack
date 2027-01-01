package com.jaymoskingdoms.fight.pathing;

import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Locks;
import com.jaymoskingdoms.Temperaments;
import com.jaymoskingdoms.mixin.NodeEvaluatorAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Patch 6 of the fighting AI (getting there; the ideas are Hostile Humans', none of its code): paths go up and down ladders
 * and vines, and fighters climb them. The game's pathfinder only walks, steps up a block and drops, so a ladder is just air
 * to it: a mob climbs one only if something pushes it against it. A humanoid in a fight ({@link Passages#fighter}) now
 * plans climbs ({@code mixin.WalkNodeEvaluatorMixin}, at the end of {@code WalkNodeEvaluator.getNeighbors}):
 * <ul>
 * <li>up from where it stands into a climbable block over it ({@link #climbable}: ladders, vines, scaffolding and the like),
 * or into a wooden trapdoor over the top of the one it's on (opened on the way, {@link Doorways});</li>
 * <li>down into a climbable block under it, or through a trapdoor over one;</li>
 * <li>sideways from a floor into a climbable block beside it, or down into the top of one in a hole beside it.</li>
 * </ul>
 * Every climb step needs room for its body ({@link #room}) and costs {@link #CLIMB_MALUS} more than a step, so stairs are
 * taken when there are some. On the ladder ({@link #tick}, from the end of {@code PathNavigation.tick}) it climbs while its
 * next step is above it (jumping on a ladder climbs it, as a player's does), and going down it keeps to the ladder until it
 * is level with the way off at the bottom. A climber on a ladder starts its paths where it hangs, not at the foot
 * ({@link #start}), and keeps following its path up there ({@link #follows}).
 */
public final class Climbing {
	/** A climb step costs this much more than a walking step. */
	static final float CLIMB_MALUS = 1.0F;
	/** Going down with the way off lower still, it is held to the ladder until it's within this of the way off (blocks). */
	static final double LET_GO = 0.6;

	private Climbing() {
	}

	/** Who plans climbs: a humanoid in a fight, or a villager running scared ({@link Passages#passes}). */
	public static boolean climber(@Nullable Mob mob) {
		return mob != null && Passages.passes(mob);
	}

	/** Something to climb: a ladder, vines, scaffolding, the like. */
	static boolean climbable(BlockState s) {
		return s.is(BlockTags.CLIMBABLE);
	}

	/** A wooden trapdoor. (Asked of nearly every block a search looks at: the class test first, the tag only for trapdoors.) */
	private static boolean hatch(BlockState s) {
		return s.getBlock() instanceof TrapDoorBlock && s.is(BlockTags.WOODEN_TRAPDOORS) && s.hasProperty(TrapDoorBlock.OPEN);
	}

	/**
	 * At the end of {@link WalkNodeEvaluator#getNeighbors}: the climbs from {@code pos} added after the {@code count} found.
	 * {@code climber}: {@link #climber} of the search's mob, asked once per search by the caller, not at every node.
	 */
	public static int neighbors(WalkNodeEvaluator evaluator, Node[] out, int count, Node pos, boolean climber) {
		if (!climber) {
			return count;
		}
		NodeEvaluatorAccessor acc = (NodeEvaluatorAccessor)evaluator;
		Mob mob = acc.jaymoskingdoms$mob();
		PathfindingContext ctx = acc.jaymoskingdoms$context();
		if (mob == null || ctx == null) {
			return count;
		}
		BlockPos here = new BlockPos(pos.x, pos.y, pos.z);
		BlockState at = ctx.getBlockState(here);
		// up: a ladder over its head (or a trapdoor over the top of the ladder it's on)
		BlockPos up = here.above();
		BlockState over = ctx.getBlockState(up);
		if ((climbable(over) || hatch(over) && climbable(at)) && room(ctx, mob, up)) {
			count = add(acc, out, count, up);
		}
		// down: a ladder under it (or a trapdoor over one)
		BlockPos down = here.below();
		if (rungOrHatch(ctx, down) && room(ctx, mob, down)) {
			count = add(acc, out, count, down);
		}
		// sideways onto a ladder beside it, or down into the top of one in a hole beside it
		for (Direction d : Direction.Plane.HORIZONTAL) {
			BlockPos side = here.relative(d);
			if (climbable(ctx.getBlockState(side))) {
				if (room(ctx, mob, side)) {
					count = add(acc, out, count, side);
				}
			} else if (rungOrHatch(ctx, side.below()) && room(ctx, mob, side) && room(ctx, mob, side.below())) {
				count = add(acc, out, count, side.below());
			}
		}
		// and never a step through the plate a trapdoor stands as once it's open
		return unplated(ctx, out, count, pos);
	}

	/**
	 * Andy (2026-12-11, Stamen on Selholm's watchtower: "he cant seem to navigate down the ladder toward it"). The tower's
	 * ladder comes up through a spruce trapdoor facing east, and an open trapdoor is a plate standing on the side of its block
	 * away from its facing: this one's west side. The path down went in from the west, so the hatch was opened and Stamen
	 * walked into its plate until he gave the creeper up as out of reach ({@code Senses}), saw it again, and so on: a cry, and
	 * "That's Creeper seen off", over and over. Paths planned both by ours ({@link #neighbors}) and by MCA's own climbing
	 * ({@code McaPathPlateMixin}) went that way.
	 * <p>
	 * Here {@code out}'s first {@code count} steps from {@code from} lose any sideways step that crosses such a plate: out of a
	 * trapdoor's block, or into one, through the side its plate stands on, where the trapdoor is open, or is to be opened on
	 * the way (at head height, over a ladder, or dropped through: {@link Doorways}). One only walked across shut is no plate.
	 */
	public static int unplated(@Nullable PathfindingContext ctx, Node[] out, int count, Node from) {
		if (ctx == null) {
			return count;
		}
		// (this runs at every node of every MCA villager's search: one position for the whole node, and its own column, the
		// same for every step out of it, read once; with no trapdoor in it only the next column is looked at)
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		boolean ownHatch = hatch(ctx.getBlockState(p.set(from.x, from.y, from.z))) || hatch(ctx.getBlockState(p.set(from.x, from.y + 1, from.z)));
		int kept = 0;
		for (int i = 0; i < count; i++) {
			Node n = out[i];
			if (n == null || !plated(ctx, from, n, ownHatch, p)) {
				out[kept++] = n;
			}
		}
		for (int i = kept; i < count; i++) {
			out[i] = null;
		}
		return kept;
	}

	/**
	 * The step {@code from} → {@code to} crosses an open (or to be opened) trapdoor's plate. {@code ownHatch}: there's a
	 * wooden trapdoor in {@code from}'s column, at its feet or its head; {@code p} is scratch.
	 */
	private static boolean plated(PathfindingContext ctx, Node from, Node to, boolean ownHatch, BlockPos.MutableBlockPos p) {
		int dx = to.x - from.x, dz = to.z - from.z;
		if (Math.abs(dx) + Math.abs(dz) != 1) {
			return false;
		}
		Direction d = dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
		int top = Math.max(from.y, to.y) + 1;
		// out of its own column, through the side it leaves by
		if (ownHatch) {
			for (int y = from.y; y <= from.y + 1; y++) {
				p.set(from.x, y, from.z);
				if (plate(ctx, p, y == from.y + 1, from.y, to.y) && platedSide(ctx, p, ctx.getBlockState(p), d)) {
					return true;
				}
			}
		}
		// into the next, through the side it comes in by
		for (int y = from.y; y <= top; y++) {
			p.set(to.x, y, to.z);
			if (plate(ctx, p, y >= top, from.y, to.y) && platedSide(ctx, p, ctx.getBlockState(p), d.getOpposite())) {
				return true;
			}
		}
		return false;
	}

	/**
	 * The trapdoor at {@code p} is a plate for this step: open already, or shut but to be opened on the way (at head height,
	 * over a ladder, or one the step drops through from {@code fromY} to {@code toY}).
	 */
	private static boolean plate(PathfindingContext ctx, BlockPos p, boolean head, int fromY, int toY) {
		BlockState s = ctx.getBlockState(p);
		if (!hatch(s)) {
			return false;
		}
		return s.getValue(TrapDoorBlock.OPEN) || head || climbable(ctx.getBlockState(p.below())) || toY < fromY && p.getY() == fromY;
	}

	/** A wooden trapdoor at {@code p} (shut or open) whose plate, open, stands hard against its {@code face} side (read from its own open shape). */
	static boolean platedSide(PathfindingContext ctx, BlockPos p, BlockState s, Direction face) {
		if (!hatch(s)) {
			return false;
		}
		net.minecraft.world.phys.shapes.VoxelShape open = s.setValue(TrapDoorBlock.OPEN, true).getCollisionShape(ctx.level(), p);
		if (open.isEmpty()) {
			return false;
		}
		AABB b = open.bounds();
		Direction.Axis axis = face.getAxis();
		double lo = axis.choose(b.minX, b.minY, b.minZ), hi = axis.choose(b.maxX, b.maxY, b.maxZ);
		return face.getAxisDirection() == Direction.AxisDirection.NEGATIVE ? lo < 0.25 && hi < 0.5 : hi > 0.75 && lo > 0.5;
	}

	/** A climbable block at {@code p}, or a wooden trapdoor over one. */
	private static boolean rungOrHatch(PathfindingContext ctx, BlockPos p) {
		BlockState s = ctx.getBlockState(p);
		return climbable(s) || hatch(s) && climbable(ctx.getBlockState(p.below()));
	}

	private static int add(NodeEvaluatorAccessor acc, Node[] out, int count, BlockPos p) {
		if (count >= out.length) {
			return count;
		}
		Node n = acc.jaymoskingdoms$node(p.getX(), p.getY(), p.getZ());
		if (n.closed) {
			return count;
		}
		for (int i = 0; i < count; i++) {
			if (out[i] == n) {
				return count;
			}
		}
		n.type = PathType.WALKABLE;
		n.costMalus = Math.max(n.costMalus, CLIMB_MALUS);
		out[count] = n;
		return count + 1;
	}

	/**
	 * Room for {@code mob}'s body standing in the middle of {@code p}: nothing it would collide with there or over it (a ladder
	 * is a thin plate at the block's side, so it fits), no lava, and a shut wooden trapdoor counts as open (it'll be opened)
	 * unless it's locked against it.
	 */
	static boolean room(PathfindingContext ctx, Mob mob, BlockPos p) {
		double half = mob.getBbWidth() / 2.0;
		AABB body = new AABB(p.getX() + 0.5 - half, p.getY() + 0.01, p.getZ() + 0.5 - half, p.getX() + 0.5 + half, p.getY() + mob.getBbHeight(), p.getZ() + 0.5 + half);
		int top = Mth.ceil(mob.getBbHeight());
		for (int dy = 0; dy < top; dy++) {
			BlockPos q = p.above(dy);
			BlockState s = ctx.getBlockState(q);
			if (s.getFluidState().is(FluidTags.LAVA)) {
				return false;
			}
			if (hatch(s) && !s.getValue(TrapDoorBlock.OPEN) && Loaded.made(mob.level(), q) && !Locks.barred(mob.level(), q, mob)) {
				continue;
			}
			for (AABB box : s.getCollisionShape(ctx.level(), q).toAabbs()) {
				if (box.move(q).intersects(body)) {
					return false;
				}
			}
		}
		return true;
	}

	/** At the start of {@code WalkNodeEvaluator.getStart}: a climber on a ladder starts where it hangs (null: the game's own start). */
	public static @Nullable BlockPos start(@Nullable Mob mob) {
		return mob != null && !mob.onGround() && mob.onClimbable() && climber(mob) ? mob.blockPosition() : null;
	}

	/** From {@code GroundPathNavigation.canUpdatePath}: a climber on a ladder keeps following its path, off the ground as it is. */
	public static boolean follows(Mob mob) {
		return mob.onClimbable() && climber(mob);
	}

	/** From the end of {@link PathNavigation#tick}: on a ladder, it climbs while its next step is above it, and holds on going down. */
	public static void tick(Mob mob, PathNavigation nav, double speed) {
		if (!(nav instanceof GroundPathNavigation) || nav.isDone() || mob.isPassenger() || !Temperaments.humanoid(mob) || !mob.onClimbable()) {
			return;
		}
		Path path = nav.getPath();
		if (path == null || path.isDone()) {
			return;
		}
		BlockPos next = path.getNextNodePos();
		boolean column = next.getX() == mob.getBlockX() && next.getZ() == mob.getBlockZ();
		if (next.getY() > mob.getY() + 0.05) {
			// up: jumping on a ladder climbs it
			mob.getJumpControl().jump();
		} else if (!column && next.getY() < mob.getY() - LET_GO && !mob.onGround() && climber(mob)) {
			// down, with the way off lower still: a fighter hanging on the ladder keeps to it till it's down there (one on its
			// feet in a ladder's or a vine's block just walks on)
			mob.getMoveControl().setWantedPosition(mob.getBlockX() + 0.5, mob.getY(), mob.getBlockZ() + 0.5, speed);
		}
	}
}
