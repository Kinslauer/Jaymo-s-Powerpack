package com.jaymospowers.client.power.nanite;

import com.jaymospowers.client.power.nanite.look.BackLegsLook;
import com.jaymospowers.power.nanite.form.BackLegs;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Your side of the four back legs ({@link BackLegs}, Andy's nanite suit picks 2026-12-16):
 * <ul>
 * <li>hanging (r2): with the four out, Sneak while you're against a wall or under a ceiling off the ground and they hold you
 * there, hands free, until you let go of Sneak (or Jump, which pushes you off);</li>
 * <li>the tug (x7): hold attack with a foe in the legs' reach under your crosshair and they take hold of it and pull (the long
 * punch stands aside for it, {@link PunchClient#claims});</li>
 * <li>what the world says the legs did ({@link NanoPayloads.LegFx}), handed to {@link BackLegsLook}.</li>
 * </ul>
 */
public final class BackLegsClient {
	/** Attack held this long (ticks) on a foe in reach is a tug, not a tap; and the tug is asked again this often. */
	static final int TUG_HOLD = 4;

	private static boolean hanging;
	private static int tugHeld;
	private static boolean tugging;

	private BackLegsClient() {
	}

	public static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(BackLegsClient::tick);
		ClientPlayNetworking.registerGlobalReceiver(NanoPayloads.LegFx.TYPE, (payload, context) -> BackLegsLook.fx(payload));
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> {
			hanging = false;
			tugHeld = 0;
			tugging = false;
			BackLegsLook.clear();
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

	// ---------------------------------------------------------------- hanging (r2)

	private static void hang(final LocalPlayer player) {
		final boolean can = BackLegs.four(player) && NanoInput.worldHasMod() && player.isAlive() && !player.isPassenger() && !player.isSpectator()
			&& !player.getAbilities().flying && !player.isInWater() && !player.isInLava();
		final boolean sneak = player.input.keyPresses.shift();
		final boolean jump = player.input.keyPresses.jump();
		boolean hold = false;
		if (can && sneak && !jump && (hanging || !player.onGround())) {
			hold = against(player);
		}
		if (hold) {
			// held still on the face, hands free
			player.setDeltaMovement(Vec3.ZERO);
			player.resetFallDistance();
		} else if (hanging && jump && can) {
			// Jump off the wall: a little push away from it, and up
			final Vec3 away = player.getLookAngle().horizontal().scale(-0.25);
			player.setDeltaMovement(away.x, 0.42, away.z);
		}
		if (hold != hanging) {
			hanging = hold;
			send(hold ? NanoPayloads.Action.HANG : NanoPayloads.Action.UNHANG);
		}
	}

	/** Whether {@code player} is against a wall or right under a ceiling. */
	private static boolean against(final Player player) {
		final AABB box = player.getBoundingBox();
		final boolean wall = !player.level().noCollision(player, box.inflate(0.12, -0.1, 0.12));
		final boolean ceiling = !player.level().noCollision(player, box.move(0.0, 0.15, 0.0).deflate(0.05, 0.0, 0.05));
		return wall || ceiling;
	}

	/** Whether the legs have hold of a foe and are pulling. */
	public static boolean tugging() {
		return tugging;
	}

	/** Whether you're hanging on the legs right now (your own client's say, before the world hears it). */
	public static boolean hanging() {
		return hanging;
	}

	// ---------------------------------------------------------------- the tug (x7)

	private static void tug(final Minecraft minecraft, final LocalPlayer player) {
		final boolean down = minecraft.options.keyAttack.isDown() && minecraft.gui.screen() == null && BackLegs.out(player) && NanoInput.worldHasMod()
			&& aimed(minecraft, player) != null;
		if (!down) {
			if (tugging) {
				send(NanoPayloads.Action.UNTUG);
			}
			tugHeld = 0;
			tugging = false;
			return;
		}
		tugHeld++;
		if (tugHeld >= TUG_HOLD && (tugHeld - TUG_HOLD) % BackLegs.TUG_EVERY == 0) {
			tugging = true;
			send(NanoPayloads.Action.TUG);
		}
	}

	/**
	 * The creature under your crosshair within the legs' reach that they could take hold of (not a villager, nor your own
	 * pet: the world has the last word on who's a foe), or null.
	 */
	public static LivingEntity aimed(final Minecraft minecraft, final Player player) {
		if (!BackLegs.out(player)) {
			return null;
		}
		final Vec3 eye = player.getEyePosition();
		final Vec3 look = player.getViewVector(1.0F);
		final Vec3 end = eye.add(look.scale(BackLegs.REACH));
		final AABB box = player.getBoundingBox().expandTowards(look.scale(BackLegs.REACH)).inflate(1.0);
		final EntityHitResult hit = net.minecraft.world.entity.projectile.ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity && e.isAlive() && !e.isSpectator(), BackLegs.REACH * BackLegs.REACH);
		if (hit == null || !(hit.getEntity() instanceof LivingEntity living)) {
			return null;
		}
		final Entity target = hit.getEntity();
		if (target instanceof AbstractVillager || target instanceof TamableAnimal pet && pet.isOwnedBy(player) || player.isAlliedTo(target)) {
			return null;
		}
		// (a wall between you and it: they can't reach through)
		final net.minecraft.world.phys.BlockHitResult wall = player.level().clip(new net.minecraft.world.level.ClipContext(eye, hit.getLocation(),
			net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, player));
		if (wall.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && wall.getLocation().distanceToSqr(eye) < hit.getLocation().distanceToSqr(eye)) {
			return null;
		}
		return living;
	}

	private static void send(final int action) {
		if (ClientPlayNetworking.canSend(NanoPayloads.Action.TYPE)) {
			ClientPlayNetworking.send(new NanoPayloads.Action(action));
		}
	}
}
