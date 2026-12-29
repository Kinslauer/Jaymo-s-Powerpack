package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.ScoutDrone;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/** Draws a realm's scout drone ({@link ScoutDrone}): rotors turning while it flies, tumbling with them still once it's brought down. */
final class ScoutDroneRenderer extends MobRenderer<ScoutDrone, ScoutDroneRenderer.State, ScoutDroneModel> {
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/scout_drone.png");

	static final class State extends LivingEntityRenderState {
		boolean down;
		/** How fast it is going along the ground (blocks a tick). */
		float speed;
	}

	ScoutDroneRenderer(EntityRendererProvider.Context context) {
		super(context, new ScoutDroneModel(ScoutDroneModel.createBodyLayer().bakeRoot()), 0.25F);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ScoutDrone drone, State state, float partialTicks) {
		super.extractRenderState(drone, state, partialTicks);
		state.down = drone.down();
		state.speed = (float) drone.getDeltaMovement().horizontalDistance();
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}
}
