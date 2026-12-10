package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (Andy 2026-12-10, nanite long punch pick p5: "verdant and rubber should also get the ledge grab") A stretching arm that
 * reaches a ledge takes hold of its edge and pulls you up onto it: the nanite long punch, a Verdant's stretch punch and a
 * Rubber-folk's stretch. The arm found the edge on the server ({@link #find}); the pull itself is the mover's own
 * ({@code PlayerLedgePullMixin}, on both sides like any movement): first up the face to just over the lip ({@link Pull#edge}),
 * then in onto the top ({@link Pull#to}), quick and easing off at the end. Nothing pulls you down while it does, so no fall
 * builds up. It lets go when you get there, after {@link #TIMEOUT} ticks, or once you're in water or riding.
 */
public final class LedgePull {
	/** The most a ledge can stand above the spot the arm struck its face (blocks): it walks up the wall this far to find the top. */
	static final int CLIMB_FACE = 3;
	/** Top speed (blocks a tick), how much of the gap to the wanted speed is made up each tick, and the give-up time (ticks). */
	static final double SPEED = 0.85, FOLLOW = 0.35;
	public static final int TIMEOUT = 30;
	/** Close enough to the top (blocks), and how far over the lip the first leg aims (blocks over the top). */
	static final double ARRIVE = 0.6, OVER_LIP = 0.45;

	/** A pull under way: over the lip at {@code edge}, then in to {@code to} (feet); {@code hand} is where the arm holds; since {@code start}. */
	public record Pull(Vec3 edge, Vec3 to, Vec3 hand, long start) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Pull> CODEC = StreamCodec.composite(
			Vec3.STREAM_CODEC, Pull::edge, Vec3.STREAM_CODEC, Pull::to, Vec3.STREAM_CODEC, Pull::hand, ByteBufCodecs.VAR_LONG, Pull::start, Pull::new);
	}

	public static final AttachmentType<Pull> PULL = AttachmentRegistry.create(JaymosPowers.id("ledge_pull"),
		builder -> builder.syncWith(Pull.CODEC, AttachmentSyncPredicate.all()));

	private LedgePull() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Pull pull = player.getAttached(PULL);
				if (pull == null) {
					continue;
				}
				player.resetFallDistance();
				if (done(player, pull)) {
					player.removeAttached(PULL);
				}
			}
		});
	}

	/**
	 * The ledge an arm reaching from {@code eye} along {@code look} (unit length) up to {@code range} blocks takes hold of: it
	 * strikes the side of a block, the wall above it is climbed to its top (at most {@link #CLIMB_FACE} blocks), and the top has
	 * room to stand (two open blocks) and is above {@code player}'s feet. Null when there's none (a bare wall, a floor, nothing).
	 */
	public static @Nullable Pull find(Player player, Vec3 eye, Vec3 look, double range) {
		Level level = player.level();
		BlockHitResult hit = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (hit.getType() != HitResult.Type.BLOCK || !hit.getDirection().getAxis().isHorizontal()) {
			return null;
		}
		Direction face = hit.getDirection();
		BlockPos top = hit.getBlockPos();
		for (int up = 0; up < CLIMB_FACE && !open(level, top.above()); up++) {
			top = top.above();
		}
		if (!open(level, top.above()) || !open(level, top.above(2)) || open(level, top)
			|| level.getBlockState(top).is(Ledge.NO_GRAB) || top.getY() + 1.0 < player.getY() + 0.6) {
			return null;
		}
		double nx = face.getStepX(), nz = face.getStepZ();
		Vec3 point = hit.getLocation();
		// the feet just out from the face and over the lip, then a little way in onto the top
		Vec3 edge = new Vec3(point.x + nx * 0.35, top.getY() + 1.0 + OVER_LIP, point.z + nz * 0.35);
		Vec3 to = new Vec3(point.x - nx * 0.55, top.getY() + 1.02, point.z - nz * 0.55);
		Vec3 hand = new Vec3(point.x, top.getY() + 1.0, point.z);
		return new Pull(edge, to, hand, level.getGameTime());
	}

	/** Starts {@code pull} on {@code player} (the server's word; the mover's game carries it out). */
	public static void start(ServerPlayer player, Pull pull) {
		if (player.isPassenger() || player.isInWater() || player.getAbilities().flying || player.isSpectator()) {
			return;
		}
		if (player.isFallFlying()) {
			player.stopFallFlying();
		}
		player.setAttached(PULL, pull);
		player.resetFallDistance();
	}

	/** Whether {@code player} is being pulled up a ledge now. */
	public static boolean pulling(Player player) {
		return player.getAttached(PULL) != null;
	}

	/** Where the arm holds while {@code player} is pulled up (null when not). */
	public static @Nullable Vec3 hand(Player player) {
		Pull pull = player.getAttached(PULL);
		return pull == null ? null : pull.hand();
	}

	/**
	 * This tick's movement while pulled (for {@code PlayerLedgePullMixin}), or null to move the normal way: up the face till
	 * the feet clear the lip, then in onto the top.
	 */
	public static @Nullable Vec3 travel(Player player) {
		Pull pull = player.getAttached(PULL);
		if (pull == null || done(player, pull)) {
			return null;
		}
		boolean over = player.getY() >= pull.to().y - 0.05;
		Vec3 aim = over ? pull.to() : new Vec3(player.getX() + (pull.edge().x - player.getX()) * 0.5, pull.edge().y, player.getZ() + (pull.edge().z - player.getZ()) * 0.5);
		Vec3 toward = aim.subtract(player.position());
		double distance = toward.length();
		Vec3 now = player.getDeltaMovement();
		if (distance < 1.0E-4) {
			return now.scale(1.0 - FOLLOW);
		}
		double speed = Math.min(SPEED, 0.2 + distance * 0.35);
		Vec3 want = toward.scale(speed / distance);
		return now.add(want.subtract(now).scale(FOLLOW));
	}

	/** Got there (on the top), gave up, or can't go on (riding, swimming, flying). */
	private static boolean done(Player player, Pull pull) {
		long since = player.level().getGameTime() - pull.start();
		if (since > TIMEOUT || since < 0 || player.isPassenger() || player.isInWater() || player.getAbilities().flying || player.isSpectator() || !player.isAlive()) {
			return true;
		}
		double flat = Math.hypot(pull.to().x - player.getX(), pull.to().z - player.getZ());
		return player.getY() >= pull.to().y - 0.3 && (flat < ARRIVE || player.onGround() && flat < 1.0);
	}

	private static boolean open(Level level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
	}
}
