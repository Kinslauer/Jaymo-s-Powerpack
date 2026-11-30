package com.jaymoskingdoms.client.monsters;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import com.jaymoskingdoms.monsters.mire.FogWight;
import com.jaymoskingdoms.monsters.mire.FogWisp;
import com.jaymoskingdoms.monsters.mire.GraveHag;
import com.jaymoskingdoms.monsters.mire.MireHag;
import com.jaymoskingdoms.monsters.mire.MireMonsters;
import com.jaymoskingdoms.monsters.mire.RiverWretch;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * The renderers of Hunter's Road 4's monsters ({@link MireMonsters}): each its GeckoLib model of the same name
 * (geckolib/models/entity/), with its cold eyes or ribs glowing in the dark (each texture's {@code _glowmask}); the mire hag's
 * clump of mud shown in her hand only while she holds one; the mud she throws drawn as a lump of mud.
 */
public final class MireMonstersClient {
	/** Shadows (blocks), each drawn at its model's size. */
	static final float WRETCH_SHADOW = 0.6F, HAG_SHADOW = 0.5F, WIGHT_SHADOW = 0.6F, WISP_SHADOW = 0.0F;

	static final DataTicket<Boolean> HAG_HOLDING = DataTicket.create("jaymoskingdoms_mire_hag_holding", Boolean.class);

	private MireMonstersClient() {
	}

	public static void register() {
		EntityRenderers.register(MireMonsters.RIVER_WRETCH, context -> new Glowing<RiverWretch>(context, "river_drowned", 1.0F, WRETCH_SHADOW, "head"));
		EntityRenderers.register(MireMonsters.MIRE_HAG, MireHagRenderer::new);
		EntityRenderers.register(MireMonsters.GRAVE_HAG, context -> new Glowing<GraveHag>(context, "grave_hag", 1.0F, HAG_SHADOW, "head"));
		EntityRenderers.register(MireMonsters.FOG_WIGHT, context -> new Glowing<FogWight>(context, "fog_wight", 1.0F, WIGHT_SHADOW, "head"));
		EntityRenderers.register(MireMonsters.FOG_WISP, context -> new Glowing<FogWisp>(context, "fog_wight_wisp", 1.0F, WISP_SHADOW, "head"));
		EntityRenderers.register(MireMonsters.MUD_CLUMP, ThrownItemRenderer::new);
	}

	/** A monster drawn by its own model, with its glowmask lit in the dark. */
	static final class Glowing<T extends net.minecraft.world.entity.LivingEntity & com.geckolib.animatable.GeoAnimatable> extends InhabitantRenderer<T> {
		Glowing(EntityRendererProvider.Context context, String name, float scale, float shadow, String headBone) {
			super(context, name, scale, shadow, headBone);
			this.withRenderLayer(new AutoGlowingGeoLayer<>(this));
		}
	}

	/** The mire hag, her clump of mud (the model's mud_clump bone) only in her hand while she holds one. */
	static final class MireHagRenderer extends InhabitantRenderer<MireHag> {
		MireHagRenderer(EntityRendererProvider.Context context) {
			super(context, "mire_hag", 1.0F, HAG_SHADOW, "head");
			this.withRenderLayer(new AutoGlowingGeoLayer<>(this));
		}

		@Override
		public void addRenderData(MireHag hag, Void related, LivingEntityRenderState state, float partialTick) {
			super.addRenderData(hag, related, state, partialTick);
			state.addGeckolibData(HAG_HOLDING, hag.holding());
		}

		@Override
		public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
			super.adjustModelBonesForRender(info, snapshots);
			boolean holding = info.getOrDefaultGeckolibData(HAG_HOLDING, false);
			snapshots.ifPresent("mud_clump", bone -> bone.skipRender(!holding));
		}
	}
}
