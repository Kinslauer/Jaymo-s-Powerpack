package com.jaymoskingdoms.client;

import com.jaymoskingdoms.ArtSpirit;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.monster.vex.VexModel;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.state.ArmedEntityRenderState;
import net.minecraft.client.renderer.entity.state.VexRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Draws a Sorcerer's summoned spirit ({@link ArtSpirit}; RPG classes patch 8: the fire spirit, the frost wraith, the storm hawk,
 * the dawn wisp, the grave shade, the blood fiend and the wild sprite): the vex's small winged body, lit from within and tinted
 * its element's colour (the wild sprite's shifting through the hues). A placeholder until the models pass gives each a body of
 * its own.
 */
public final class ArtSpiritRenderer extends MobRenderer<ArtSpirit, ArtSpiritRenderer.State, VexModel> {
	/** The vex's own skin, under the tint. */
	static final Identifier TEXTURE = Identifier.withDefaultNamespace("textures/entity/illager/vex.png");
	/** How fast the wild sprite's colour turns (a full turn every this many ticks), and the shadow. */
	static final float WILD_TURN = 80.0F, SHADOW = 0.3F;

	/** The vex's state, with the spirit's tint. */
	public static final class State extends VexRenderState {
		int tint = 0xFFFFFFFF;
	}

	public ArtSpiritRenderer(EntityRendererProvider.Context context) {
		super(context, new VexModel(context.bakeLayer(ModelLayers.VEX)), SHADOW);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	public void extractRenderState(ArtSpirit spirit, State state, float partialTick) {
		super.extractRenderState(spirit, state, partialTick);
		ArmedEntityRenderState.extractArmedEntityRenderState(spirit, state, this.itemModelResolver, partialTick);
		state.isCharging = true;
		int rgb = "wild".equals(spirit.element())
			? Mth.hsvToRgb(((spirit.tickCount + partialTick) % WILD_TURN) / WILD_TURN, 0.6F, 1.0F)
			: spirit.colour();
		state.tint = 0xFF000000 | rgb;
	}

	@Override
	public Identifier getTextureLocation(State state) {
		return TEXTURE;
	}

	@Override
	protected int getModelTint(State state) {
		return state.tint;
	}

	@Override
	protected int getBlockLightLevel(ArtSpirit spirit, BlockPos pos) {
		return 15;
	}
}
