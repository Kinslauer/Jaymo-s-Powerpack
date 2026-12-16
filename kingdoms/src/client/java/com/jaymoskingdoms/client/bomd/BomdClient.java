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
import com.jaymoskingdoms.bomd.SporeBall;
import com.jaymoskingdoms.bomd.VoidBlossom;
import com.jaymoskingdoms.bomd.VoidCavern;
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
		EntityRenderers.register(VoidCavern.VOID_BLOSSOM, VoidBlossomRenderer::new);
		EntityRenderers.register(VoidCavern.SPORE_BALL, SporeBallRenderer::new);
		EntityRenderers.register(VoidCavern.PETAL_BLADE, ctx -> new ThrownItemRenderer<>(ctx, 1.0F, true));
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

	/**
	 * The Void Blossom: its thorns stay put while its flower turns to its foe (the old mod's code animation turned its
	 * {@code Thorns} bone back by its body's turn), falling by its own death animation.
	 */
	static final class VoidBlossomRenderer extends InhabitantRenderer<VoidBlossom> {
		VoidBlossomRenderer(EntityRendererProvider.Context context) {
			super(context, "void_blossom", 1.0F, 2.0F, null);
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			float body = (float) Math.toRadians(info.renderState().bodyRot);
			for (String bone : new String[] {"Leaves", "Thorns", "Roots"}) {
				snapshots.ifPresent(bone, b -> b.setRotY(body));
			}
		}

		@Override
		protected float getDeathMaxRotation(GeoRenderState state) {
			return 0.0F;
		}
	}

	/** The Void Blossom's spore: the comet's tumbling ball in the spore's green. */
	static final class SporeBallRenderer extends GeoEntityRenderer<SporeBall, EntityRenderState> {
		SporeBallRenderer(EntityRendererProvider.Context context) {
			super(context, new DefaultedEntityGeoModel<SporeBall>(JaymosKingdoms.id("spore_ball")));
		}
	}
}
