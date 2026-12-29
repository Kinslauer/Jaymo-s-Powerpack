package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.spared.SparedMachine;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/** Draws one of the walled city's machines ({@link SparedMachine}), with a rope round its arm once it's tied. */
final class SparedMachineRenderer extends MobRenderer<SparedMachine, SparedMachineRenderer.State, SparedMachineModel> {
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/spared_machine.png");

	static final class State extends LivingEntityRenderState {
		boolean tied;
	}

	SparedMachineRenderer(EntityRendererProvider.Context context) {
		super(context, new SparedMachineModel(SparedMachineModel.createBodyLayer().bakeRoot()), 0.6F);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(SparedMachine machine, State state, float partialTicks) {
		super.extractRenderState(machine, state, partialTicks);
		state.tied = machine.tied();
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}
}
