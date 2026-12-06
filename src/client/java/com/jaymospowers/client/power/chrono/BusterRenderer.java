package com.jaymospowers.client.power.chrono;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.chrono.future.BusterKind;
import com.jaymospowers.power.chrono.future.KaijuBuster;
import com.jaymospowers.power.chrono.future.KaijuBusters;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.EyesLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;

/**
 * Draws a Kaiju Buster (a Rim rig, ported and repainted: {@link BusterModel}) {@link KaijuBusters#HEIGHT} blocks tall, its
 * plate with its glow over it, full-bright. Coming down it glows hot from the fall; landed, it stands first as a pale blue
 * hologram, see-through and flickering, that fills in solid as it forms (Andy's picture: a blue wireframe giant over a grid).
 */
public final class BusterRenderer extends MobRenderer<KaijuBuster, BusterState, BusterModel> {
	/** The hologram's blue, its faintest, and how hard it flickers; the fall's heat. */
	static final int HOLO = 0x5AC8FF, HEAT = 0xFFB070;
	static final float HOLO_MIN = 0.25F, FLICKER = 0.25F;

	private final Identifier texture;
	private final float scale;

	BusterRenderer(EntityRendererProvider.Context context, BusterKind kind, BusterModel.Spec spec) {
		super(context, new BusterModel(BusterModel.layer(spec).bakeRoot(), spec), KaijuBusters.WIDTH * 0.5F);
		this.texture = JaymosPowers.id("textures/entity/buster/" + kind.id + ".png");
		this.scale = KaijuBusters.HEIGHT * 16.0F / spec.tall();
		Identifier glow = JaymosPowers.id("textures/entity/buster/" + kind.id + "_glow.png");
		this.addLayer(new EyesLayer<BusterState, BusterModel>(this) {
			@Override
			public RenderType renderType() {
				return RenderTypes.eyes(glow);
			}
		});
	}

	/** Called from {@code ChronoPowerClient.init}. */
	public static void register() {
		for (BusterKind kind : BusterKind.values()) {
			BusterModel.Spec spec = BusterModel.load(kind.id);
			EntityRendererRegistry.register(KaijuBusters.TYPES.get(kind), context -> new BusterRenderer(context, kind, spec));
		}
	}

	@Override
	public BusterState createRenderState() {
		return new BusterState();
	}

	@Override
	public void extractRenderState(KaijuBuster entity, BusterState state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		state.kind = entity.kind();
		state.phase = entity.phase();
		state.formed = entity.formed(partialTicks);
		state.moving = entity.moving(partialTicks);
	}

	@Override
	protected void scale(BusterState state, PoseStack poseStack) {
		poseStack.scale(this.scale, this.scale, this.scale);
	}

	@Override
	public Identifier getTextureLocation(BusterState state) {
		return this.texture;
	}

	private static boolean hologram(BusterState state) {
		return state.phase == KaijuBuster.FORMING;
	}

	@Override
	protected RenderType getRenderType(BusterState state, boolean bodyVisible, boolean translucent, boolean glowing) {
		return bodyVisible && hologram(state) ? RenderTypes.entityTranslucent(this.texture) : super.getRenderType(state, bodyVisible, translucent, glowing);
	}

	@Override
	protected int getModelTint(BusterState state) {
		if (state.phase == KaijuBuster.FALLING) {
			return ARGB.opaque(HEAT);
		}
		if (!hologram(state)) {
			return super.getModelTint(state);
		}
		// blue and faint at first, flickering; whiter and solid as it fills in
		float f = state.formed;
		float flicker = 1.0F - FLICKER * (1.0F - f) * (Mth.sin(state.ageInTicks * 1.7F) * 0.5F + 0.5F);
		int alpha = Mth.clamp(Math.round(255.0F * Mth.lerp(f, HOLO_MIN, 1.0F) * flicker), 0, 255);
		int r = Math.round(Mth.lerp(f, ARGB.red(HOLO), 255)), g = Math.round(Mth.lerp(f, ARGB.green(HOLO), 255)), b = Math.round(Mth.lerp(f, ARGB.blue(HOLO), 255));
		return ARGB.color(alpha, r, g, b);
	}

	@Override
	protected AABB getBoundingBoxForCulling(KaijuBuster entity, float partialTicks) {
		return super.getBoundingBoxForCulling(entity, partialTicks).inflate(KaijuBusters.WIDTH, 2.0, KaijuBusters.WIDTH);
	}
}
