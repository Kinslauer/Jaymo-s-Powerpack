package com.jaymospowers.power.nanite.form;

import net.minecraft.world.entity.player.Player;

/**
 * Flowing over rough ground: a nanite body pours up steps instead of stopping at them. Walking, it flows up anything
 * a block and a bit high (no jumping at every rise in a forest or on a hill); sprinting, or walking into a ledge and
 * pushing on for a moment, ledges up to about as tall as you are. Crouching keeps the game's own small step (so
 * crouching at an edge still holds you there), and so does anything that isn't walking on the ground (flying, riding,
 * swimming).
 *
 * Jumping at a ledge you could flow up on foot, the body pours up over its edge as you reach it (once a jump), so
 * jumping never gets you stuck where walking wouldn't.
 *
 * It's how far {@code maxUpStep} lets you go (see LivingEntityMixin); your own game works out the pushing.
 */
public final class FlowRules {
	private FlowRules() {
	}

	/** How high the body flows up walking, and sprinting (blocks, at normal size). */
	public static final float WALK_STEP = 1.25F;
	public static final float SPRINT_STEP = 2.1F;
	/** A ball rolls up anything a block and a bit high too. */
	public static final float BALL_STEP = 1.25F;
	/** Walking into a ledge and pushing on this long (ticks) pours you up it like sprinting does. */
	public static final int LEDGE_AFTER = 6;

	/** Jumping at a ledge: how far above your feet its top can be for the body to pour up over it (blocks, at normal size). */
	public static final float MANTLE_REACH = 1.1F;
	/** How hard it lifts you over (the speed of a jump). */
	private static final double MANTLE_LIFT = 0.42;

	/** How long your own player has been pushing into a ledge (your own game keeps this). */
	private static int ledgeTicks;
	/** Poured up over a ledge already since leaving the ground (once a jump, so walls can't be climbed this way). */
	private static boolean mantled;

	/** Once a tick, before your own player moves: still pushing into a ledge? Jumped at one you can pour up? */
	public static void clientTick(final Player player, final net.minecraft.world.phys.Vec3 travelInput) {
		final boolean keys = travelInput.x * travelInput.x + travelInput.z * travelInput.z > 0.0025;
		final boolean pushing = player.onGround() && player.horizontalCollision && !player.isShiftKeyDown() && keys
			&& player.getDeltaMovement().horizontalDistanceSqr() < 0.05 * 0.05;
		ledgeTicks = pushing ? ledgeTicks + 1 : 0;
		if (player.onGround()) {
			mantled = false;
			return;
		}
		// in the air (a jump at a ledge too tall to jump up): the body pours up over the edge, the way it flows up
		// that ledge on foot, so jumping at it never gets you stuck where walking wouldn't
		if (!mantled && keys && player.horizontalCollision && !player.isShiftKeyDown() && player.getDeltaMovement().y < 0.15 && canFlow(player)) {
			final float yaw = player.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD;
			final double sin = net.minecraft.util.Mth.sin(yaw);
			final double cos = net.minecraft.util.Mth.cos(yaw);
			double wx = travelInput.x * cos - travelInput.z * sin;
			double wz = travelInput.z * cos + travelInput.x * sin;
			final double length = Math.sqrt(wx * wx + wz * wz);
			wx /= length;
			wz /= length;
			final net.minecraft.world.phys.AABB box = player.getBoundingBox();
			final net.minecraft.world.phys.AABB ahead = box.move(wx * 0.25, 0.0, wz * 0.25);
			double top = Double.NEGATIVE_INFINITY;
			for (net.minecraft.world.phys.shapes.VoxelShape shape : player.level().getBlockCollisions(player, ahead)) {
				top = Math.max(top, shape.max(net.minecraft.core.Direction.Axis.Y));
			}
			final double above = top - box.minY;
			if (above > 0.05 && above <= MANTLE_REACH * player.getScale()
				&& player.level().noCollision(player, box.move(wx * 0.3, above + 0.02, wz * 0.3))) {
				mantled = true;
				final net.minecraft.world.phys.Vec3 motion = player.getDeltaMovement();
				player.setDeltaMovement(motion.x, Math.max(motion.y, MANTLE_LIFT), motion.z);
			}
		}
	}

	/** Can this player's body flow (the power on, walking about in their own shape: not flying, riding or swimming)? */
	private static boolean canFlow(final Player player) {
		if (player.level().isClientSide() && !FormRules.clientHasPowers.getAsBoolean()) {
			return false;
		}
		final NanoState state = NanoAttachments.get(player);
		return state.feature(NanoFeatures.FLOW) && state.form() == NanoForm.HUMAN && !player.isPassenger() && !player.getAbilities().flying
			&& !player.isSwimming() && !player.isInWater() && !player.isFallFlying() && !player.isSpectator() && !player.onClimbable();
	}

	/** The step height to use: the game's own ({@code original}), or the flow's when that's higher. */
	/** A flowed step's stamina (half-feathers), like sprinting's (Andy's nanite pick E8). */
	static final int FLOW_COST = 1;
	/** Rising this far in a tick on the ground, without a jump, is a flowed step (blocks): past the game's own step. */
	static final double FLOWED = 0.65;
	/** Each player's height last tick, and whether they were on the ground. */
	private static final java.util.Map<java.util.UUID, double[]> LAST = new java.util.HashMap<>();

	/** The world's side: a step flowed up costs stamina (the move itself is the mover's own game's, see {@link #step}). */
	public static void init() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
				final double[] last = LAST.computeIfAbsent(player.getUUID(), id -> new double[] {player.getY(), 0.0});
				final boolean ground = player.onGround();
				if (ground && last[1] > 0.0 && player.getY() - last[0] > FLOWED && NanoAttachments.get(player).feature(NanoFeatures.FLOW)) {
					com.jaymospowers.stamina.Feathers.spend(player, FLOW_COST);
				}
				last[0] = player.getY();
				last[1] = ground ? 1.0 : 0.0;
			}
			if (server.getTickCount() % 1200 == 0) {
				LAST.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
			}
		});
	}

	public static float step(final Player player, final float original) {
		if (player.level().isClientSide() && !FormRules.clientHasPowers.getAsBoolean()) {
			return original;
		}
		final NanoState state = NanoAttachments.get(player);
		if (!state.feature(NanoFeatures.FLOW) || player.isShiftKeyDown() || player.isPassenger() || player.getAbilities().flying
			|| player.isSwimming() || player.isSleeping() || player.isFallFlying() || player.isSpectator()) {
			return original;
		}
		if (!com.jaymospowers.stamina.Feathers.canSpend(player, FLOW_COST)) {
			// (Andy's nanite pick E8) out of stamina: ordinary steps, as running stops
			return original;
		}
		final float flow = switch (state.form()) {
			// (walking your own bridge too: up a ramp of it, every block is a step)
			case HUMAN, BRIDGE -> player.isSprinting() || player.isLocalPlayer() && ledgeTicks >= LEDGE_AFTER ? SPRINT_STEP : WALK_STEP;
			case BALL -> BALL_STEP;
			default -> 0.0F;
		};
		return Math.max(original, flow * player.getScale());
	}
}
