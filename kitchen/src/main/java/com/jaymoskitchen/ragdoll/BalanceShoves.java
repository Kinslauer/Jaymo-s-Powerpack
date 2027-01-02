package com.jaymoskitchen.ragdoll;

import com.jaymoskitchen.corpse.GoreRules;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;

/**
 * Tells everyone near that a body built like a person was shoved and has to catch its balance. Only the look of it: who
 * falls and where the body goes stay with the code that shoved it (but a mob shoved off a height goes limp: {@link
 * ShovedOff}), and nothing is ever read back. Each client works the
 * steps, the lean and the arms out for itself (client.ragdoll.BalanceClient), so a shove costs one small packet and the
 * server no tick work.
 * <p>
 * Jaymo's Powers calls {@link #shove} by reflection (its KitchenCompat): keep its name and arguments.
 */
public final class BalanceShoves {
	/** How near (blocks) a player has to be to be told. */
	private static final double HEARD = 48.0;
	/** The longest reel asked for (ticks), and the fastest shove (blocks a tick): what a wild number is cut to. */
	private static final int MOST_REEL = 200;
	private static final double MOST_SPEED = 4.0;

	private BalanceShoves() {
	}

	public static void register() {
		ShovedOff.register();
	}

	/**
	 * {@code victim} was just shoved at this speed (blocks a tick, as {@code push} took it), {@code height} up its trunk (0 the
	 * hips, 1 the head), and goes on reeling {@code ticks} (0: only what the shove itself does) at {@code strength} (0 to 1; 1 a
	 * broken posture). Call it once the shove and whatever it does to them is settled. False if nobody was told: the game rule
	 * {@code jaymoskitchen:balance} is off, or it isn't a person on its feet, or a beast on its four.
	 */
	public static boolean shove(LivingEntity victim, double vx, double vy, double vz, double height, float strength, int ticks) {
		if (!(victim.level() instanceof ServerLevel level) || !level.getGameRules().get(GoreRules.BALANCE) || !onFeet(victim) && !onFours(victim)
			|| !Double.isFinite(vx + vy + vz + height + strength)) {
			return false;
		}
		RagdollNet.Shoved told = new RagdollNet.Shoved(victim.getId(), (float) cut(vx), (float) cut(vy), (float) cut(vz),
			(float) Math.clamp(height, 0.0, 1.0), Math.clamp(strength, 0.0F, 1.0F), Math.clamp(ticks, 0, MOST_REEL),
			victim.getRandom().nextInt());
		for (ServerPlayer watcher : PlayerLookup.around(level, victim.position(), HEARD)) {
			ServerPlayNetworking.send(watcher, told);
		}
		if (victim instanceof net.minecraft.world.entity.Mob mob) {
			ShovedOff.watch(mob, told.ticks());
		}
		return true;
	}

	/** Whether {@code body} is built like a person and standing free: nothing else has hold of how it lies or sits. Both sides. */
	public static boolean onFeet(LivingEntity body) {
		return body.isAlive() && !body.isSpectator() && (!body.isBaby() || SmallPeople.walks(body)) && !body.isPassenger() && !body.isSleeping() && !body.isFallFlying()
			&& !body.isSwimming() && !body.isInWater() && !body.isInLava() && !LivingRagdolls.isLimp(body) && !MobRagdolls.isLimp(body)
			&& !GetUp.rising(body) && MobRagdolls.humanoid(body);
	}

	/**
	 * Whether {@code body} goes on four legs and is standing free on them, with nobody riding it. Whether anyone has measured
	 * those legs is for each client to say: one that hasn't draws it as the game does.
	 */
	public static boolean onFours(LivingEntity body) {
		EntityDimensions size = body.getDimensions(Pose.STANDING);
		return body.isAlive() && !body.isBaby() && !body.isPassenger() && !body.isVehicle() && !body.isSleeping() && !body.isInWater()
			&& !body.isInLava() && !LivingRagdolls.isLimp(body) && !MobRagdolls.isLimp(body) && !GetUp.rising(body)
			&& RagdollShapes.of(body.getType(), size.width(), size.height()) == RagdollRig.Shape.QUADRUPED;
	}

	private static double cut(double speed) {
		return Math.clamp(speed, -MOST_SPEED, MOST_SPEED);
	}
}
