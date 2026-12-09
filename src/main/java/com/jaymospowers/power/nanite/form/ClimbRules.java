package com.jaymospowers.power.nanite.form;

import java.util.function.Function;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The wall climber: strands of nanites hold you on a wall. Forward climbs up, back climbs down,
 * left and right move along the wall, jump leaps off it, crouch lets go. Reaching the top pulls
 * you up over the edge. Both sides (your game and the world) work this out the same way.
 */
public final class ClimbRules {
	private ClimbRules() {
	}

	/** How close (blocks) a wall has to be to hold on to it. */
	private static final double REACH = 0.12;
	/** Speeds, in blocks per tick (20 ticks a second). */
	private static final double UP = 0.2;
	private static final double DOWN = 0.24;
	private static final double SIDEWAYS = 0.16;
	/** A slight pull into the wall, so you stay touching it. */
	private static final double STICK = 0.04;

	/**
	 * A wall next to the player: which way it is ({@code dx}, {@code dz}: one of the four flat directions)
	 * and where its face is (the world x for an east or west wall, the world z for a north or south one).
	 */
	public record Wall(int dx, int dz, double surface) {
	}

	/** The keys a player is holding. Your game fills this in for you; the world uses what your game last sent. */
	public static Function<Player, Input> clientInput = player -> Input.EMPTY;

	public static Input input(final Player player) {
		if (player instanceof ServerPlayer serverPlayer) {
			return serverPlayer.getLastClientInput();
		}
		return clientInput.apply(player);
	}

	/** Is this player clinging to a wall right now (in the climber form, with a wall to hold)? */
	public static boolean climbing(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		return state.form() == NanoForm.CLIMB && state.feature(NanoFeatures.CLIMB) && canHold(player);
	}

	/** Things that rule out holding a wall at all. */
	public static boolean canHold(final Player player) {
		return !player.isSpectator() && !player.isPassenger() && !player.isFallFlying() && !player.isInWater()
			&& !player.getAbilities().flying;
	}

	/** The wall to hold on to: of the walls touching the player, the one they face most. Null if there's none. */
	public static @Nullable Wall wall(final Player player) {
		final AABB box = player.getBoundingBox();
		if (!player.level().noCollision(player, box.deflate(1.0E-3))) {
			return null; // stuck inside something
		}
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		final double lookX = -Mth.sin(yaw);
		final double lookZ = Mth.cos(yaw);
		Wall best = null;
		double bestFacing = -2.0;
		for (int i = 0; i < 4; i++) {
			final int dx = i == 0 ? 1 : i == 1 ? -1 : 0;
			final int dz = i == 2 ? 1 : i == 3 ? -1 : 0;
			final AABB reach = box.expandTowards(dx * REACH, 0.0, dz * REACH).deflate(0.0, 0.01, 0.0);
			if (player.level().noCollision(player, reach)) {
				continue;
			}
			final double facing = dx * lookX + dz * lookZ;
			if (facing > bestFacing) {
				bestFacing = facing;
				final double surface = dx > 0 ? Math.floor(box.maxX + REACH) : dx < 0 ? Math.ceil(box.minX - REACH)
					: dz > 0 ? Math.floor(box.maxZ + REACH) : Math.ceil(box.minZ - REACH);
				best = new Wall(dx, dz, surface);
			}
		}
		return best;
	}

	/** How much the player faces the wall (1 = straight at it). */
	public static double facing(final Player player, final Wall wall) {
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		return wall.dx() * -Mth.sin(yaw) + wall.dz() * Mth.cos(yaw);
	}

	/**
	 * Is this a wall worth climbing: does it go on above your head (at least 2 blocks tall where you are), so it
	 * isn't a step or a bump you could just jump up onto? (Running up hills and through caves shouldn't grab on.)
	 */
	public static boolean tallWall(final Player player, final Wall wall) {
		// a thin slice just in front of you (not above you: a cave ceiling over your head isn't a wall), which has to be
		// solid both at chest height and at head height
		final AABB box = player.getBoundingBox();
		final double minX = wall.dx() > 0 ? box.maxX : wall.dx() < 0 ? box.minX - REACH : box.minX;
		final double maxX = wall.dx() > 0 ? box.maxX + REACH : wall.dx() < 0 ? box.minX : box.maxX;
		final double minZ = wall.dz() > 0 ? box.maxZ : wall.dz() < 0 ? box.minZ - REACH : box.minZ;
		final double maxZ = wall.dz() > 0 ? box.maxZ + REACH : wall.dz() < 0 ? box.minZ : box.maxZ;
		final AABB chest = new AABB(minX, box.minY + 0.9, minZ, maxX, box.minY + 1.3, maxZ);
		final AABB head = new AABB(minX, box.minY + 1.5, minZ, maxX, box.minY + 2.0, maxZ);
		return !player.level().noCollision(player, chest) && !player.level().noCollision(player, head);
	}

	/**
	 * Is this wall taller than a ledge the body could just pour up (see FlowRules), measured from the ground under you?
	 * Jumping at a short ledge shouldn't grab it: you flow up those. (With flowing switched off, every wall counts.)
	 */
	public static boolean beyondFlow(final Player player, final Wall wall) {
		if (!NanoAttachments.get(player).feature(NanoFeatures.FLOW)) {
			return true;
		}
		final AABB box = player.getBoundingBox();
		double floor = box.minY - 3.0;
		for (net.minecraft.world.phys.shapes.VoxelShape shape : player.level().getBlockCollisions(player,
			new AABB(box.minX, box.minY - 3.0, box.minZ, box.maxX, box.minY + 1.0E-3, box.maxZ))) {
			final double top = shape.max(net.minecraft.core.Direction.Axis.Y);
			if (top <= box.minY + 1.0E-3) {
				floor = Math.max(floor, top);
			}
		}
		final double minX = wall.dx() > 0 ? box.maxX : wall.dx() < 0 ? box.minX - REACH : box.minX;
		final double maxX = wall.dx() > 0 ? box.maxX + REACH : wall.dx() < 0 ? box.minX : box.maxX;
		final double minZ = wall.dz() > 0 ? box.maxZ : wall.dz() < 0 ? box.minZ - REACH : box.minZ;
		final double maxZ = wall.dz() > 0 ? box.maxZ + REACH : wall.dz() < 0 ? box.minZ : box.maxZ;
		final double above = FlowRules.SPRINT_STEP * player.getScale() + 0.2;
		return !player.level().noCollision(player, new AABB(minX, floor + above, minZ, maxX, floor + above + 0.4, maxZ));
	}

	/** Is the wall still there at the player's upper body? (If not, they're at the top and can pull themselves over.) */
	public static boolean wallAtChest(final Player player, final Wall wall) {
		final AABB box = player.getBoundingBox();
		final AABB upper = new AABB(box.minX, box.minY + box.getYsize() * 0.45, box.minZ, box.maxX, box.maxY, box.maxZ)
			.expandTowards(wall.dx() * REACH, 0.0, wall.dz() * REACH);
		return !player.level().noCollision(player, upper);
	}

	/** One tick of movement while holding a wall. */
	public static Vec3 climbMotion(final Player player, final Wall wall, final Input input) {
		final int up = (input.forward() ? 1 : 0) - (input.backward() ? 1 : 0);
		final int side = (input.left() ? 1 : 0) - (input.right() ? 1 : 0);
		final float yaw = player.getYRot() * Mth.DEG_TO_RAD;
		// "left" on screen, turned into a direction along the wall
		final double leftX = Mth.cos(yaw);
		final double leftZ = Mth.sin(yaw);
		double alongX = -wall.dz();
		double alongZ = wall.dx();
		if (alongX * leftX + alongZ * leftZ < 0.0) {
			alongX = -alongX;
			alongZ = -alongZ;
		}
		double vy = up > 0 ? UP : up < 0 ? -DOWN : 0.0;
		double push = STICK;
		if (up > 0 && !wallAtChest(player, wall)) {
			// at the top: pull up and over the edge
			vy = 0.34;
			push = 0.12;
		}
		return new Vec3(alongX * side * SIDEWAYS + wall.dx() * push, vy, alongZ * side * SIDEWAYS + wall.dz() * push);
	}

	/** Jumping off: away from the wall and up. */
	public static Vec3 leap(final Wall wall) {
		return new Vec3(-wall.dx() * 0.42, 0.48, -wall.dz() * 0.42);
	}
}
