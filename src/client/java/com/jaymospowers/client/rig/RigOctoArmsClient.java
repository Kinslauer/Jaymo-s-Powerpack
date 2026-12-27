package com.jaymospowers.client.rig;

import com.jaymospowers.rig.RigOcto;
import com.jaymospowers.rig.RigOctoArms;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The Octo Core's arms as legs on the wearer's own client ({@link RigOctoArms}, Andy's nanite suit pick f2): Sneak against a
 * wall or under a ceiling off the ground with the arms out (and not on the arm walk, which climbs on its own) and they hold
 * you there, hands free, until you let go of Sneak (Jump pushes off); hold attack on a foe in reach with nothing in the
 * claws and they take hold of it and pull.
 */
public final class RigOctoArmsClient {
	/** Attack held this long (ticks) on a foe in reach is a tug, not a blow. */
	static final int TUG_HOLD = 4;

	private static boolean hanging, tugging;
	private static int tugHeld;

	private RigOctoArmsClient() {
	}

	static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(RigOctoArmsClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			hanging = false;
			tugging = false;
			tugHeld = 0;
		});
	}

	private static void tick(final Minecraft minecraft) {
		final LocalPlayer player = minecraft.player;
		if (player == null || minecraft.isPaused()) {
			return;
		}
		hang(player);
		tug(minecraft, player);
	}

	private static void hang(final LocalPlayer player) {
		final boolean can = RigOctoArms.bracing(player) && !RigOcto.walking(player) && player.isAlive() && !player.isPassenger() && !player.isSpectator()
			&& !player.getAbilities().flying && !player.isInWater() && !player.isInLava() && !player.isFallFlying();
		final boolean sneak = player.input.keyPresses.shift();
		final boolean jump = player.input.keyPresses.jump();
		boolean hold = false;
		if (can && sneak && !jump && (hanging || !player.onGround())) {
			final AABB box = player.getBoundingBox();
			hold = !player.level().noCollision(player, box.inflate(0.12, -0.1, 0.12))
				|| !player.level().noCollision(player, box.move(0.0, 0.15, 0.0).deflate(0.05, 0.0, 0.05));
		}
		if (hold) {
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
		} else if (hanging && jump && can) {
			final Vec3 away = player.getLookAngle().horizontal().scale(-0.25);
			player.setDeltaMovement(away.x, 0.42, away.z);
		}
		if (hold != hanging) {
			hanging = hold;
			send(RigOctoArms.Hold.HANG, hold);
		}
	}

	/** Whether the arms have hold of a foe and are pulling. */
	public static boolean tugging() {
		return tugging;
	}

	/** Whether you hang on the arms right now (your own client's say). */
	public static boolean hanging() {
		return hanging;
	}

	private static void tug(final Minecraft minecraft, final LocalPlayer player) {
		final boolean down = minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && RigOcto.out(player) && RigOctoArms.upperWorks(player)
			&& RigOcto.heldId(player) < 0 && aimed(player) != null;
		if (!down) {
			if (tugging) {
				send(RigOctoArms.Hold.TUG, false);
			}
			tugging = false;
			tugHeld = 0;
			return;
		}
		tugHeld++;
		if (tugHeld >= TUG_HOLD && (tugHeld - TUG_HOLD) % RigOctoArms.TUG_EVERY == 0) {
			tugging = true;
			send(RigOctoArms.Hold.TUG, true);
		}
	}

	/** The creature under your crosshair within the arms' reach that they could take hold of, or null. */
	static LivingEntity aimed(final Player player) {
		final Vec3 eye = player.getEyePosition();
		final Vec3 look = player.getViewVector(1.0F);
		final Vec3 end = eye.add(look.scale(RigOctoArms.REACH));
		final AABB box = player.getBoundingBox().expandTowards(look.scale(RigOctoArms.REACH)).inflate(1.0);
		final EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(), RigOctoArms.REACH * RigOctoArms.REACH);
		if (hit == null || !(hit.getEntity() instanceof LivingEntity living) || living instanceof AbstractVillager
			|| living instanceof TamableAnimal pet && pet.isOwnedBy(player) || player.isAlliedTo(living)) {
			return null;
		}
		final net.minecraft.world.phys.BlockHitResult wall = player.level().clip(new net.minecraft.world.level.ClipContext(eye, hit.getLocation(),
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (wall.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && wall.getLocation().distanceToSqr(eye) < hit.getLocation().distanceToSqr(eye)) {
			return null;
		}
		return living;
	}

	private static void send(final int what, final boolean on) {
		if (ClientPlayNetworking.canSend(RigOctoArms.Hold.TYPE)) {
			ClientPlayNetworking.send(new RigOctoArms.Hold(what, on));
		}
	}
}
