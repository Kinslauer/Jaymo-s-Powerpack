package com.jaymospowers.client.power.nanite.mixin;

import com.jaymospowers.client.power.nanite.look.ClimbView;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Climbing in first person: the view slides back a little off the wall (see {@link ClimbView}). */
@Mixin(Camera.class)
public abstract class ClimbCameraMixin {
	@Shadow
	private boolean detached;

	@Shadow
	private @Nullable Entity entity;

	@Shadow
	private Vec3 position;

	@Shadow
	protected abstract void setPosition(Vec3 position);

	@Inject(method = "alignWithEntity", at = @At("TAIL"))
	private void nanotech$climbView(final float partialTicks, final CallbackInfo ci) {
		final Vec3 offset = ClimbView.offset(this.entity, this.detached, this.position);
		if (offset != null) {
			this.setPosition(this.position.add(offset));
		}
		// a superhero landing, in first person: the view dips as you drop onto one knee (not with View Bobbing off: that's
		// the game's own setting for anyone who'd rather the view didn't move by itself)
		if (!this.detached && net.minecraft.client.Minecraft.getInstance().options.bobView().get()) {
			final float dip = com.jaymospowers.client.power.nanite.look.LandingLook.viewDip(com.jaymospowers.client.power.nanite.look.LandingLook.own(this.entity));
			if (dip > 0.0F) {
				this.setPosition(this.position.add(0.0, -dip, 0.0));
			}
		}
		// pouring up a step: the view rises onto it over a moment instead of popping up
		final float flow = com.jaymospowers.client.power.nanite.look.FlowLook.offset(this.entity, partialTicks);
		if (flow != 0.0F) {
			this.setPosition(this.position.add(0.0, flow, 0.0));
		}
		// swinging on the grapple arm in third person: it follows the way you came instead of snapping in and out (see SwingCamera)
		if (this.detached && this.entity != null) {
			final Vec3 swing = com.jaymospowers.client.power.nanite.look.SwingCamera.view(this.entity, this.position,
				Vec3.directionFromRotation(this.entity.getViewXRot(partialTicks), this.entity.getViewYRot(partialTicks)));
			if (swing != null) {
				this.setPosition(swing);
			}
		}
		// a scout swarm in first person: the view drops back behind the cloud (see SwarmView)
		final boolean firstPerson = !this.detached;
		if (firstPerson && this.entity != null) {
			final Vec3 swarm = com.jaymospowers.client.power.nanite.look.SwarmView.offset(this.entity, false, this.position,
				this.entity.getViewYRot(partialTicks), this.entity.getViewXRot(partialTicks));
			if (swarm != null) {
				this.setPosition(this.position.add(swarm));
			}
		} else {
			com.jaymospowers.client.power.nanite.look.SwarmView.offset(this.entity, true, this.position, 0.0F, 0.0F);
		}
		// your own shield wall and bridge are things you need to see, even in first person
		// (this only draws your cubes; the view stays exactly where your eyes are), and so is your swarm once the view is back
		if (firstPerson && (ClimbView.showOwnShape(this.entity) || com.jaymospowers.client.power.nanite.look.SwarmView.showOwnSwarm(this.entity))) {
			this.detached = true;
		}
	}
}
