package com.jaymospowers.client.mixin;

import com.jaymospowers.client.combat.FightingClient;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Combat mode's hold on the body ({@code FightingClient}), as it always had: stunned, no movement key answers; with bare
 * fists up you walk at {@link #BLOCKING} and can't jump; held to a blow or a dash you walk at {@link #LOCKED} and don't sprint
 * (an S blow, steered by the back key, you walk on through at full pace). After a sprint attack the sprint key starts no
 * sprint till it's pressed afresh ({@code combat.SprintAttacks}). Locked on, you can't walk in closer than the lunge's
 * spacing ({@code combat.BlowLunge#standOff}; Andy's KingdomCome pick a3): the part of your step toward them is dropped,
 * so you can still circle and back off.
 */
@Mixin(KeyboardInput.class)
abstract class FightInputMixin extends ClientInput {
	/**
	 * Walking speed with bare fists up (Andy's KingdomCome pick d7: a held guard walks at 75%, as a raised weapon does,
	 * {@code GuardWalkMixin}), and held to a blow or dash (shares of the full).
	 */
	private static final float BLOCKING = 0.75F, LOCKED = 0.3F;

	@Inject(method = "tick", at = @At("TAIL"))
	private void jaymospowers$fightHold(CallbackInfo ci) {
		if (FightingClient.sprintHeldOff()) {
			Input in = this.keyPresses;
			this.keyPresses = new Input(in.forward(), in.backward(), in.left(), in.right(), in.jump(), in.shift(), false);
		}
		if (!FightingClient.active()) {
			return;
		}
		if (FightingClient.stunned()) {
			this.keyPresses = Input.EMPTY;
			this.moveVector = Vec2.ZERO;
			return;
		}
		jaymospowers$keepSpacing();
		boolean blocking = FightingClient.blocking();
		if (blocking || FightingClient.locked()) {
			// (an S blow is walked on through at full pace: only the sprint is held)
			if (blocking || !FightingClient.walksOn()) {
				this.moveVector = this.moveVector.scale(blocking ? BLOCKING : LOCKED);
			}
			Input in = this.keyPresses;
			this.keyPresses = new Input(in.forward(), in.backward(), in.left(), in.right(), !blocking && in.jump(), in.shift(), false);
		}
	}

	/** (Andy's KingdomCome pick a3) Locked on and as near as the spacing allows: the step toward them is taken out. */
	private void jaymospowers$keepSpacing() {
		net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		net.minecraft.world.entity.LivingEntity target = com.jaymospowers.client.LockOnClient.locked();
		if (player == null || target == null || this.moveVector.lengthSquared() < 1.0E-6F) {
			return;
		}
		net.minecraft.world.phys.Vec3 way = com.jaymospowers.combat.BlowLunge.across(player, target);
		double apart = way.length();
		if (apart < 1.0E-3 || apart > com.jaymospowers.combat.BlowLunge.standOff(player, target)) {
			return;
		}
		// the step in the world (as vanilla turns the input by the yaw), less its part toward them, turned back
		float yaw = player.getYRot() * net.minecraft.util.Mth.DEG_TO_RAD;
		float sin = net.minecraft.util.Mth.sin(yaw), cos = net.minecraft.util.Mth.cos(yaw);
		double strafe = this.moveVector.x, ahead = this.moveVector.y;
		double wx = strafe * cos - ahead * sin, wz = ahead * cos + strafe * sin;
		double tx = way.x / apart, tz = way.z / apart;
		double in = wx * tx + wz * tz;
		if (in <= 0.0) {
			return;
		}
		wx -= in * tx;
		wz -= in * tz;
		this.moveVector = new Vec2((float)(wx * cos + wz * sin), (float)(-wx * sin + wz * cos));
	}
}
