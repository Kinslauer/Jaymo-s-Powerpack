package com.jaymoskingdoms.client.powder;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.powder.Explosives;
import com.jaymoskingdoms.powder.PocketMortar;
import com.jaymoskingdoms.powder.PowderTrap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;

/**
 * The powder explosives drawn ({@link Explosives}): the trap and the pocket mortar on Mercenaries &amp; Artificers' own
 * GeckoLib models and animations (CC0), the trap at half size as M&amp;A draws it and unseen past
 * {@link Explosives#TRAP_HIDDEN} blocks but by its setter; the mine and the bomb as their sprites.
 */
public final class ExplosivesClient {
	/** The trap and mortar as M&amp;A sizes them. */
	static final float TRAP_SCALE = 0.5F, ITEM_SCALE = 0.75F;

	private ExplosivesClient() {
	}

	public static void register() {
		EntityRenderers.register(Explosives.TRAP_TYPE, TrapRenderer::new);
		EntityRenderers.register(Explosives.MORTAR_TYPE,
			context -> new GeoEntityRenderer<PocketMortar, EntityRenderState>(context, new DefaultedEntityGeoModel<PocketMortar>(JaymosKingdoms.id("pocket_mortar"))));
		EntityRenderers.register(Explosives.MINE_TYPE, context -> new ThrownItemRenderer<>(context, ITEM_SCALE, false));
		EntityRenderers.register(Explosives.BOMB_TYPE, context -> new ThrownItemRenderer<>(context, ITEM_SCALE, false));
	}

	/** The trap: hidden from anyone but its setter past its distance. */
	static final class TrapRenderer extends GeoEntityRenderer<PowderTrap, EntityRenderState> {
		TrapRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<PowderTrap>(JaymosKingdoms.id("powder_trap")));
			this.withScale(TRAP_SCALE);
		}

		@Override
		public boolean shouldRender(PowderTrap trap, Frustum frustum, double x, double y, double z, float partialTick) {
			var viewer = Minecraft.getInstance().player;
			return (viewer == null || trap.seenBy(viewer)) && super.shouldRender(trap, frustum, x, y, z, partialTick);
		}
	}
}
