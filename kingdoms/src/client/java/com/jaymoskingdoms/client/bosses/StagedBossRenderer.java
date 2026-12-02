package com.jaymoskingdoms.client.bosses;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.bosses.StagedBoss;
import com.jaymoskingdoms.client.inhabitants.InhabitantRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.AABB;

/**
 * Draws a {@link StagedBoss} with GeckoLib ({@code geckolib/models/entity/<name>.geo.json}) in the skin of its stage:
 * {@code textures/entity/<name>.png}, then {@code <name>_stage2.png} and {@code <name>_stage3.png}, each darker with veins
 * of its colour, and over it the stage's glowing parts ({@code <name>[_stageN]_glowmask.png}, drawn as eyes are, so they
 * glow in the dark). Bones named {@code stage2_*} show from the second stage and {@code stage3_*} in the third, growing out
 * over a second when the stage begins; the whole boss grows a little each stage, and falls by its own death animation.
 * Ported from Celestial Ascent's {@code BossRenderer} and {@code StageBones} by lonitys (GNU GPL v3; see
 * {@code licenses/celestialascent/NOTICE}).
 */
public class StagedBossRenderer<T extends StagedBoss> extends InhabitantRenderer<T> {
	static final DataTicket<Integer> STAGE = DataTicket.create("jaymoskingdoms_boss_stage", Integer.class);
	static final DataTicket<Float> GROW2 = DataTicket.create("jaymoskingdoms_boss_grow2", Float.class);
	static final DataTicket<Float> GROW3 = DataTicket.create("jaymoskingdoms_boss_grow3", Float.class);
	static final DataTicket<Float> SCALE = DataTicket.create("jaymoskingdoms_boss_scale", Float.class);

	public StagedBossRenderer(EntityRendererProvider.Context context, String name, float scale, float shadow) {
		super(context, new Model<T>(name), scale, shadow, "head");
		this.withRenderLayer(new Glow<>(this, name));
	}

	static Identifier[] stageTextures(String name, String suffix) {
		return new Identifier[] {JaymosKingdoms.id("textures/entity/" + name + suffix + ".png"),
			JaymosKingdoms.id("textures/entity/" + name + "_stage2" + suffix + ".png"),
			JaymosKingdoms.id("textures/entity/" + name + "_stage3" + suffix + ".png")};
	}

	@Override
	public void addRenderData(T boss, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(boss, related, state, partialTick);
		float t = boss.stageGrowth(partialTick);
		state.addGeckolibData(STAGE, boss.stage());
		state.addGeckolibData(GROW2, boss.stageBefore() < 1 ? t : 1.0F);
		state.addGeckolibData(GROW3, boss.stageBefore() < 2 ? t : 1.0F);
		state.addGeckolibData(SCALE, boss.stageScale(partialTick));
	}

	@Override
	public void scaleModelForRender(RenderPassInfo<LivingEntityRenderState> info, float widthScale, float heightScale) {
		float s = info.getOrDefaultGeckolibData(SCALE, 1.0F);
		super.scaleModelForRender(info, widthScale * s, heightScale * s);
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		super.adjustModelBonesForRender(info, snapshots);
		int stage = info.getOrDefaultGeckolibData(STAGE, 0);
		float grow2 = info.getOrDefaultGeckolibData(GROW2, 1.0F), grow3 = info.getOrDefaultGeckolibData(GROW3, 1.0F);
		for (String bone : info.model().boneLookup().get().keySet()) {
			if (bone.startsWith("stage2_")) {
				show(snapshots, bone, stage >= 1, grow2);
			} else if (bone.startsWith("stage3_")) {
				show(snapshots, bone, stage >= 2, grow3);
			}
		}
	}

	private static void show(BoneSnapshots snapshots, String bone, boolean visible, float grow) {
		snapshots.ifPresent(bone, b -> {
			b.skipRender(!visible);
			b.skipChildrenRender(!visible);
			if (visible && grow < 1.0F) {
				float s = Math.max(0.001F, grow);
				b.setScale(b.getScaleX() * s, b.getScaleY() * s, b.getScaleZ() * s);
			}
		});
	}

	/** Its model reaches well past its box (stage parts, halos), so it is culled by a bigger one. */
	@Override
	protected AABB getBoundingBoxForCulling(T boss, float partialTicks) {
		float w = boss.getBbWidth();
		return boss.getBoundingBox().inflate(w * 0.8 + 1.5, boss.getBbHeight() * 0.35 + 1, w * 0.8 + 1.5);
	}

	@Override
	protected float getDeathMaxRotation(GeoRenderState state) {
		return 0.0F;
	}

	/** Its model and animations, in its stage's skin. */
	private static final class Model<T extends StagedBoss> extends DefaultedEntityGeoModel<T> {
		private final Identifier[] skins;

		Model(String name) {
			super(JaymosKingdoms.id(name));
			this.skins = stageTextures(name, "");
		}

		@Override
		public Identifier getTextureResource(GeoRenderState state) {
			return this.skins[Math.clamp(state.getOrDefaultGeckolibData(STAGE, 0), 0, 2)];
		}
	}

	/** Its stage's glowing parts. */
	private static final class Glow<T extends StagedBoss> extends TextureLayerGeoLayer<T, Void, LivingEntityRenderState> {
		private final Identifier[] masks;

		Glow(StagedBossRenderer<T> renderer, String name) {
			super(renderer, stageTextures(name, "_glowmask")[0], RenderTypes::eyes);
			this.masks = stageTextures(name, "_glowmask");
		}

		@Override
		protected Identifier getTextureResource(LivingEntityRenderState state) {
			return this.masks[Math.clamp(state.getOrDefaultGeckolibData(STAGE, 0), 0, 2)];
		}
	}
}
