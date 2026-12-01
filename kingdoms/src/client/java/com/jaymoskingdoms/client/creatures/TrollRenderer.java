package com.jaymoskingdoms.client.creatures;

import com.geckolib.constant.DefaultAnimations;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.creatures.Creatures;
import com.jaymoskingdoms.creatures.Troll;
import com.jaymoskingdoms.creatures.Trolls;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.ThrownItemRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;

/**
 * Draws a troll ({@link Troll}) with GeckoLib: its kind's own model and skin ({@code troll_rock}, {@code troll_ice},
 * {@code troll_forest}, and the same with {@code _rabid} for a rabid one: bloodshot eyes, froth and a matted ridge) on the
 * shared {@code troll} animations. The rock bone in its hand shows only while it throws, and a fallen troll lies on its side.
 * Its head turns where it looks.
 */
public final class TrollRenderer extends GeoEntityRenderer<Troll, LivingEntityRenderState> {
	static final float SHADOW = 1.0F;
	/** The kind names, in the order of {@link Troll#ROCK}, {@link Troll#ICE} and {@link Troll#FOREST}. */
	static final String[] KINDS = {"rock", "ice", "forest"};
	static final DataTicket<Integer> KIND = DataTicket.create("jaymoskingdoms_troll_kind", Integer.class);
	static final DataTicket<Boolean> RABID = DataTicket.create("jaymoskingdoms_troll_rabid", Boolean.class);
	static final DataTicket<Boolean> THROWING = DataTicket.create("jaymoskingdoms_troll_throwing", Boolean.class);
	static final DataTicket<Boolean> FALLEN = DataTicket.create("jaymoskingdoms_troll_fallen", Boolean.class);

	public static void register() {
		EntityRenderers.register(Creatures.TROLL, TrollRenderer::new);
		EntityRenderers.register(Trolls.TROLL_ROCK, ThrownItemRenderer::new);
	}

	public TrollRenderer(EntityRendererProvider.Context context) {
		super(context, new Model());
		this.shadowRadius = SHADOW;
	}

	private static int kind(GeoRenderState state) {
		return Mth.clamp(state.getOrDefaultGeckolibData(KIND, 0), 0, KINDS.length - 1);
	}

	/** Each kind's own model (and a rabid one's) and skin, on the one set of animations. */
	static final class Model extends DefaultedEntityGeoModel<Troll> {
		private final Identifier[] models = new Identifier[KINDS.length * 2], textures = new Identifier[KINDS.length];
		private final Identifier animations;

		Model() {
			super(JaymosKingdoms.id("troll"));
			for (int i = 0; i < KINDS.length; i++) {
				Identifier id = JaymosKingdoms.id("troll_" + KINDS[i]);
				this.models[i] = this.buildFormattedModelPath(id);
				this.models[KINDS.length + i] = this.buildFormattedModelPath(JaymosKingdoms.id("troll_" + KINDS[i] + "_rabid"));
				this.textures[i] = this.buildFormattedTexturePath(id);
			}
			this.animations = this.buildFormattedAnimationPath(JaymosKingdoms.id("troll"));
		}

		@Override
		public Identifier getModelResource(GeoRenderState state) {
			return this.models[kind(state) + (state.getOrDefaultGeckolibData(RABID, false) ? KINDS.length : 0)];
		}

		@Override
		public Identifier getTextureResource(GeoRenderState state) {
			return this.textures[kind(state)];
		}

		@Override
		public Identifier getAnimationResource(Troll troll) {
			return this.animations;
		}
	}

	@Override
	public void addRenderData(Troll troll, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(troll, related, state, partialTick);
		state.addGeckolibData(KIND, troll.kind());
		state.addGeckolibData(RABID, troll.rabid());
		state.addGeckolibData(THROWING, troll.throwing());
		state.addGeckolibData(FALLEN, troll.fallen());
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		super.adjustModelBonesForRender(info, snapshots);
		boolean throwing = info.getOrDefaultGeckolibData(THROWING, false), fallen = info.getOrDefaultGeckolibData(FALLEN, false);
		snapshots.ifPresent("held_rock", bone -> bone.skipRender(!throwing));
		if (fallen) {
			// brought down, it lies on its side until it gets up
			snapshots.ifPresent("root", bone -> bone.setRotZ((float)(Math.PI / 2.0)).setTranslateY(-4.0F));
		} else {
			DefaultAnimations.hardcodedHeadRotation(info, snapshots, "head");
		}
	}

	/** A fallen troll lies as it is posed, rather than being tipped over as well. */
	@Override
	protected float getDeathMaxRotation(GeoRenderState state) {
		return 0.0F;
	}
}
