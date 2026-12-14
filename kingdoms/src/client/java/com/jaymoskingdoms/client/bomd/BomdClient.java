package com.jaymoskingdoms.client.bomd;

import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.bomd.Comet;
import com.jaymoskingdoms.bomd.EndArena;
import com.jaymoskingdoms.bomd.Lich;
import com.jaymoskingdoms.bomd.NetherArena;
import com.jaymoskingdoms.bomd.NetherGauntlet;
import com.jaymoskingdoms.bomd.NightLich;
import com.jaymoskingdoms.bomd.Obsidilith;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * Bosses of Mass Destruction's bosses and what they throw (LGPL-3.0, miyo6032), drawn from their own GeckoLib models.
 */
public final class BomdClient {
	private BomdClient() {
	}

	public static void register() {
		EntityRenderers.register(Lich.NIGHT_LICH, LichRenderer::new);
		// (its frost missiles are a trail of blue motes, made on the server)
		EntityRenderers.register(Lich.MISSILE, NoopRenderer::new);
		EntityRenderers.register(Lich.COMET, CometRenderer::new);
		EntityRenderers.register(Lich.SOUL_STAR_EYE, ctx -> new ThrownItemRenderer<>(ctx, 1.0F, true));
		EntityRenderers.register(EndArena.OBSIDILITH, ctx -> new InhabitantRenderer<Obsidilith>(ctx, "obsidilith", 1.0F, 1.2F, null));
		EntityRenderers.register(NetherArena.NETHER_GAUNTLET, GauntletRenderer::new);
	}

	/** The Night Lich, leaning forward thirty degrees as it flies (the old mod's pose). */
	static final class LichRenderer extends InhabitantRenderer<NightLich> {
		static final float LEAN = (float) Math.toRadians(30.0);

		LichRenderer(EntityRendererProvider.Context context) {
			super(context, "night_lich", 1.0F, 1.0F, "headBase");
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			snapshots.ifPresent("code_root", bone -> bone.setRotX(bone.getRotX() - LEAN));
		}
	}

	/** The Nether Gauntlet, its hand pitched up and down to look at its foe (the old mod's code animation), falling by its own death animation. */
	static final class GauntletRenderer extends InhabitantRenderer<NetherGauntlet> {
		GauntletRenderer(EntityRendererProvider.Context context) {
			super(context, "nether_gauntlet", 1.0F, 1.5F, null);
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			float pitch = (float) Math.toRadians(info.renderState().xRot);
			snapshots.ifPresent("codeRoot", bone -> bone.setRotX(bone.getRotX() - pitch));
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	static final class CometRenderer extends GeoEntityRenderer<Comet, EntityRenderState> {
		CometRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<Comet>(JaymosKingdoms.id("comet")));
		}
	}
}
