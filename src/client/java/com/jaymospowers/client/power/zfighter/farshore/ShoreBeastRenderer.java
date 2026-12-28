package com.jaymospowers.client.power.zfighter.farshore;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.life.ShoreBeast;
import com.jaymospowers.power.zfighter.farshore.life.ShoreKind;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/** The Far Shore's beasts, each by its own model, movements and skin (all three written by {@code tools/gen_shore_beasts.py}). */
public final class ShoreBeastRenderer extends GeoEntityRenderer<ShoreBeast, LivingEntityRenderState> {
	/** Two of them are drawn bigger than their models are made (as the script has it). */
	private static final float RAFTBACK = 2.0F, GAPWING = 1.7F;

	private ShoreBeastRenderer(EntityRendererProvider.Context context, ShoreKind kind) {
		super(context, new DefaultedEntityGeoModel<ShoreBeast>(JaymosPowers.id(kind.key)));
		if (glows(kind)) {
			this.withRenderLayer(AutoGlowingGeoLayer::new);
		}
		if (kind == ShoreKind.RAFTBACK) {
			this.withScale(RAFTBACK);
		} else if (kind == ShoreKind.GAPWING) {
			this.withScale(GAPWING);
		}
		this.shadowRadius = kind == ShoreKind.RAFTBACK || kind == ShoreKind.GAPWING || kind == ShoreKind.GLASSWING ? 0.0F : Math.min(1.2F, kind.type().getWidth() * 0.6F);
	}

	/** Whether any of it shines in the dark. */
	private static boolean glows(ShoreKind kind) {
		return switch (kind) {
			case PALEHOUND, SKIMMER, TWINHORN, UNDERLING, HIDEWALKER, GORGETICK, WHITECELL -> false;
			default -> true;
		};
	}

	@SuppressWarnings("unchecked")
	public static void init() {
		for (ShoreKind kind : ShoreKind.values()) {
			EntityRendererRegistry.register((net.minecraft.world.entity.EntityType<ShoreBeast>) kind.type(), context -> new ShoreBeastRenderer(context, kind));
		}
	}
}
