package com.jaymospowers.client.power.zfighter.outer;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.outer.OuterBeast;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** The ten creatures of deep space and the uncharted worlds, each by its own model, movements and skin (all written by {@code tools/gen_outer_beasts.py}). */
public final class OuterBeastRenderer extends GeoEntityRenderer<OuterBeast, LivingEntityRenderState> {
	private OuterBeastRenderer(EntityRendererProvider.Context context, OuterBeast.Kind kind) {
		super(context, new DefaultedEntityGeoModel<OuterBeast>(JaymosPowers.id(kind.key)));
		if (kind != OuterBeast.Kind.DUSTMAW && kind != OuterBeast.Kind.MIREHORN) {
			this.withRenderLayer(AutoGlowingGeoLayer::new);
		}
		float scale = scale(kind);
		if (scale != 1.0F) {
			this.withScale(scale);
		}
		this.shadowRadius = kind.flies ? 0.0F : Math.min(1.2F, kind.wide * 0.6F);
	}

	/** How much bigger than its model each is drawn (as the script has it). */
	private static float scale(OuterBeast.Kind kind) {
		return switch (kind) {
			case VOID_RAY -> 1.7F;
			case NEBULA_STRIDER, CLOUDBACK -> 2.0F;
			case LANTERN_MOTH -> 1.5F;
			case MIREHORN -> 1.25F;
			default -> 1.0F;
		};
	}

	public static void init() {
		for (OuterBeast.Kind kind : OuterBeast.Kind.values()) {
			EntityRendererRegistry.register(kind.type(), context -> new OuterBeastRenderer(context, kind));
		}
	}
}
