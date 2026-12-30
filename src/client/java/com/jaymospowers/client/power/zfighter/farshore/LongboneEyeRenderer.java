package com.jaymospowers.client.power.zfighter.farshore;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.builtin.AutoGlowingGeoLayer;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.wakes.LongboneEye;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;

/**
 * Longbone's eye (its model and skin: {@code tools/gen_longbone_eye.py}): the lids, where the ball is turned and the rise and fall of its
 * breath are all set here from what {@link LongboneEye} says, so there's no animation to be out of step with the sound or the server.
 */
public final class LongboneEyeRenderer extends GeoEntityRenderer<LongboneEye, LivingEntityRenderState> {
	private static final DataTicket<Float> LIDS = DataTicket.create("jaymospowers_longbone_lids", Float.class), ASIDE = DataTicket.create("jaymospowers_longbone_aside", Float.class),
		DOWN = DataTicket.create("jaymospowers_longbone_down", Float.class), BREATH = DataTicket.create("jaymospowers_longbone_breath", Float.class);
	private static final float SCALE = 3.0F;
	/** How far the lids go when they're all the way up (degrees), and how far it rises with a breath (pixels of its model). */
	private static final float UPPER = 56.0F, LOWER = 27.0F, RISES = 1.5F;

	private LongboneEyeRenderer(EntityRendererProvider.Context context) {
		super(context, new DefaultedEntityGeoModel<LongboneEye>(JaymosPowers.id("longbone_eye")));
		this.withRenderLayer(AutoGlowingGeoLayer::new);
		this.withScale(SCALE);
		this.shadowRadius = 0.0F;
	}

	public static void init() {
		EntityRendererRegistry.register(LongboneEye.TYPE, LongboneEyeRenderer::new);
		LongboneRipple.init();
	}

	@Override
	public void addRenderData(LongboneEye eye, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(eye, related, state, partialTick);
		state.addGeckolibData(LIDS, eye.lids(partialTick));
		state.addGeckolibData(ASIDE, eye.aside(partialTick));
		state.addGeckolibData(DOWN, eye.down(partialTick));
		state.addGeckolibData(BREATH, eye.breath(partialTick));
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		super.adjustModelBonesForRender(info, snapshots);
		float lids = info.getOrDefaultGeckolibData(LIDS, 0.0F), aside = info.getOrDefaultGeckolibData(ASIDE, 0.0F), down = info.getOrDefaultGeckolibData(DOWN, 0.0F),
			breath = info.getOrDefaultGeckolibData(BREATH, 0.0F);
		snapshots.ifPresent("root", bone -> bone.setTranslateY(breath * RISES));
		snapshots.ifPresent("upper", bone -> bone.setRotX((float) Math.toRadians(UPPER * lids)));
		snapshots.ifPresent("lower", bone -> bone.setRotX((float) -Math.toRadians(LOWER * lids)));
		snapshots.ifPresent("ball", bone -> {
			bone.setRotX((float) -Math.toRadians(down));
			bone.setRotY((float) -Math.toRadians(aside));
		});
	}
}
