package com.jaymoskingdoms.client;

import com.jaymoskingdoms.player.skills.ArcherKit;
import net.minecraft.client.renderer.entity.ArmorStandRenderer;
import net.minecraft.client.renderer.entity.ArrowRenderer;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.ArrowRenderState;
import net.minecraft.resources.Identifier;

/**
 * The Ranger's archer crossroads on this client (RPG classes patch 5, {@link com.jaymoskingdoms.player.skills.ArcherWays}): how its things are
 * drawn. The gas and crystal arrows in flight wear the vanilla arrow's look until the models pass draws their own; the venom flask
 * flies as its item; a decoy is an armour stand in a ranger's cloak.
 */
public final class ArcherWaysClient {
	/** The vanilla arrow's look, borrowed by the crafted arrows. */
	static final Identifier ARROW = Identifier.withDefaultNamespace("textures/entity/projectiles/arrow.png");
	/** The venom flask's size in flight. */
	static final float FLASK_SCALE = 0.9F;

	private ArcherWaysClient() {
	}

	static void register() {
		EntityRenderers.register(ArcherKit.GAS_ARROW_ENTITY, CraftedArrowRenderer::new);
		EntityRenderers.register(ArcherKit.CRYSTAL_ARROW_ENTITY, CraftedArrowRenderer::new);
		EntityRenderers.register(ArcherKit.VENOM_FLASK_ENTITY, context -> new ThrownItemRenderer<>(context, FLASK_SCALE, false));
		EntityRenderers.register(ArcherKit.DECOY, ArmorStandRenderer::new);
	}

	/** A gas or crystal arrow in flight or stuck: a vanilla arrow's shape and look. */
	static final class CraftedArrowRenderer extends ArrowRenderer<ArcherKit.CraftedArrow, ArrowRenderState> {
		CraftedArrowRenderer(EntityRendererProvider.Context context) {
			super(context);
		}

		@Override
		protected Identifier getTextureLocation(ArrowRenderState state) {
			return ARROW;
		}

		@Override
		public ArrowRenderState createRenderState() {
			return new ArrowRenderState();
		}
	}
}
