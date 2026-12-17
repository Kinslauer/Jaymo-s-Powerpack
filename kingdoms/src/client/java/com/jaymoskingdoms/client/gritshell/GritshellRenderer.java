package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.CreatureRenderer;
import com.jaymoskingdoms.client.glowwood.GlowLayer;
import com.jaymoskingdoms.gritshell.Gritshell;
import com.jaymoskingdoms.gritshell.ShellCrack;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;

/**
 * The gritshell in the Gritshell mod's skin: its shell shows how cracked it is, its eyes glow, and it is caked in mud
 * while it lies hidden in its pit (the mud washes off slowly once it is up). Buried, only its digging down and up is
 * drawn, and it throws no shadow while under or hidden.
 */
public class GritshellRenderer extends CreatureRenderer<Gritshell, GritshellModel> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(JaymosKingdoms.id("gritshell"), "main");
	private static final Identifier SKIN = JaymosKingdoms.id("textures/entity/gritshell/gritshell.png");
	private static final Identifier EYES = JaymosKingdoms.id("textures/entity/gritshell/gritshell_eyes.png");
	private static final Identifier MUD = JaymosKingdoms.id("textures/entity/gritshell/gritshell_mud.png");
	private static final float SHADOW = 1.5F;
	/** How fast the mud coat comes and goes, per frame (the mod's). */
	private static final float MUD_EASE = 0.01F;

	public GritshellRenderer(EntityRendererProvider.Context context) {
		super(context, new GritshellModel(context.bakeLayer(LAYER)), SHADOW);
		this.addLayer(new CrackLayer(this));
		this.addLayer(new GlowLayer<>(this, EYES));
		this.addLayer(new MudLayer(this));
	}

	@Override
	protected Identifier texture(Gritshell entity) {
		return SKIN;
	}

	@Override
	public boolean shouldRender(Gritshell entity, Frustum culler, double camX, double camY, double camZ, float partialTicks) {
		if (entity.buried() && !"dig_down".equals(entity.action()) && !"dig_up".equals(entity.action())) {
			return false;
		}
		return super.shouldRender(entity, culler, camX, camY, camZ, partialTicks);
	}

	@Override
	protected float getShadowRadius(CreatureRenderState<Gritshell> state) {
		Gritshell entity = state.entity;
		if (entity != null && (entity.hidden() || entity.buried())) {
			return 0.0F;
		}
		return super.getShadowRadius(state);
	}

	private static Identifier crack(ShellCrack crack) {
		return JaymosKingdoms.id("textures/entity/gritshell/gritshell_crack_" + crack.key + ".png");
	}

	/** The cracks over its shell, by how much of the shell is left. */
	private static final class CrackLayer extends RenderLayer<CreatureRenderState<Gritshell>, GritshellModel> {
		CrackLayer(RenderLayerParent<CreatureRenderState<Gritshell>, GritshellModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, CreatureRenderState<Gritshell> state,
			float yRot, float xRot) {
			Gritshell entity = state.entity;
			if (entity == null || state.isInvisible || !entity.shelled()) {
				return;
			}
			ShellCrack crack = ShellCrack.of(entity.shellHealth(), Gritshell.SHELL_POINTS);
			if (crack == ShellCrack.NONE) {
				return;
			}
			collector.order(1).submitModel(getParentModel(), state, poseStack, RenderTypes.entityTranslucent(crack(crack)), light,
				OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		}
	}

	/** The mud coat it wears hidden in its pit. */
	private static final class MudLayer extends RenderLayer<CreatureRenderState<Gritshell>, GritshellModel> {
		MudLayer(RenderLayerParent<CreatureRenderState<Gritshell>, GritshellModel> parent) {
			super(parent);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int light, CreatureRenderState<Gritshell> state,
			float yRot, float xRot) {
			Gritshell entity = state.entity;
			if (entity == null) {
				return;
			}
			float goal = entity.hidden() ? 1.0F : 0.0F;
			entity.mudAlpha = entity.mudAlpha < 0.0F ? goal : entity.mudAlpha + (goal - entity.mudAlpha) * MUD_EASE;
			if (state.isInvisible || entity.mudAlpha < 0.01F) {
				return;
			}
			collector.order(2).submitModel(getParentModel(), state, poseStack, RenderTypes.entityTranslucent(MUD), light,
				OverlayTexture.NO_OVERLAY, ARGB.color(Math.round(entity.mudAlpha * 255.0F), 255, 255, 255), null, state.outlineColor);
		}
	}
}
