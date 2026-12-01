package com.jaymospowers.client.armory;

import com.jaymospowers.armory.BoltProjectile;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.resources.Identifier;

/** A crossbow bolt in flight ({@code armory/Bolts}): an arrow's shape in the bolt's own texture, plain or oiled. */
public class BoltRenderer extends ArrowRenderer<BoltProjectile, BoltRenderer.State> {
	public static class State extends ArrowRenderState {
		Identifier texture;
	}

	public BoltRenderer(EntityRendererProvider.Context context) {
		super(context);
	}

	@Override
	protected Identifier getTextureLocation(State state) {
		return state.texture;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(BoltProjectile bolt, State state, float partialTick) {
		super.extractRenderState(bolt, state, partialTick);
		state.texture = bolt.look();
	}
}
