package com.jaymoskingdoms.client.dragons;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animation.AnimationController;
import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.model.DefaultedEntityGeoModel;
import com.geckolib.renderer.GeoEntityRenderer;
import com.geckolib.renderer.base.BoneSnapshots;
import com.geckolib.renderer.base.GeoRenderState;
import com.geckolib.renderer.base.RenderPassInfo;
import com.geckolib.renderer.layer.builtin.TextureLayerGeoLayer;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.dragons.DragonLook;
import com.jaymoskingdoms.dragons.IgnivorusDragon;
import com.jaymoskingdoms.dragons.SaintsArt;
import com.jaymoskingdoms.dragons.SaintsSounds;
import com.jaymoskingdoms.dragons.WindDragon;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * A lesser dragon drawn with Saint's Dragons' own model, animations and textures, by Leon Saint (used with his permission,
 * credited in {@code textures/entity/saints/CREDITS.txt}; copied unchanged by {@code kingdoms/tools/import_saints_art.py}).
 * The animations are picked by the species' {@link SaintsArt.Species} from our dragon's state. On top of them, as Saint's
 * models do with their controller bones: the neck and head turn and tip where it looks, the jaw drops at a breath, and the
 * neck lowers for someone climbing on ({@link DragonBoarding}). Its hide is one of Saint's for the species, picked by its
 * {@link DragonLook}; the glowing parts (Saint's emissive sheets) are drawn over it in the dark, and the saddle sheet over
 * it once it's saddled. A move from the server is played sped up or slowed to fit how long that move takes here.
 */
final class SaintsDragonRenderer<T extends WindDragon & GeoEntity> extends GeoEntityRenderer<T, LivingEntityRenderState> {
	/** How far it looks (degrees): side to side, and up and down. */
	static final float LOOK_YAW = 50.0F, LOOK_PITCH = 30.0F;
	/** Of where it looks, the share the whole neck turns (spread over its bones) and the head on top; how much the head tips. */
	static final float NECK_TURN = 0.6F, HEAD_TURN = 0.3F, HEAD_TIP = 0.6F;
	/** How wide the jaw opens at a breath (radians). */
	static final float JAW_OPEN = 0.45F;

	/** Ticks its wings take to open for a wing sweep, and to shut after it. */
	static final float SWEEP_IN = 7.0F, SWEEP_OUT = 7.0F;

	static final DataTicket<DragonLook> LOOK = DataTicket.create("jaymoskingdoms_saints_look", DragonLook.class);
	static final DataTicket<Boolean> SADDLED = DataTicket.create("jaymoskingdoms_saints_saddled", Boolean.class);
	static final DataTicket<Float> BREATH = DataTicket.create("jaymoskingdoms_saints_breath", Float.class);
	static final DataTicket<Boolean> STILL = DataTicket.create("jaymoskingdoms_saints_still", Boolean.class);

	/** How far its wings are shut by us (0 leaves them to Saint's animation). */
	static final DataTicket<Float> SHUT = DataTicket.create("jaymoskingdoms_saints_shut", Float.class);

	private final SaintsArt.Species species;
	private final DragonFeet<T> feet = new DragonFeet<>(this);
	private final float scale, reach;
	/** How its wings shut on the ground, or null where Saint's animations already shut them. */
	private final @Nullable WingFan fan;

	SaintsDragonRenderer(EntityRendererProvider.Context context, SaintsArt.Species species, float shadow, float scale, float reach) {
		super(context, new Model<>(species));
		this.species = species;
		this.scale = scale;
		this.reach = reach;
		this.shadowRadius = shadow;
		this.fan = species == SaintsArt.IGNIVORUS ? WingFan.ignivorus() : null;
		if (species.saddleSheet()) {
			this.withRenderLayer(new Saddle<>(this, species));
		}
		this.withRenderLayer(new Glow<>(this, species));
	}

	@Override
	public void extractRenderState(T dragon, LivingEntityRenderState state, float partialTick) {
		super.extractRenderState(dragon, state, partialTick);
		PoseCarry.settle(state);
		TouchDown.skip(dragon, state);
	}

	@Override
	public void addRenderData(T dragon, Void related, LivingEntityRenderState state, float partialTick) {
		super.addRenderData(dragon, related, state, partialTick);
		TurnEase.extract(dragon, state, partialTick);
		PoseCarry.extract(dragon, state);
		DragonBoarding.extract(dragon, state, partialTick);
		state.addGeckolibData(LOOK, dragon.look());
		state.addGeckolibData(SADDLED, dragon.saddled());
		state.addGeckolibData(BREATH, Mth.lerp(partialTick, dragon.breathAnimO, dragon.breathAnim));
		if (this.species.young() != null && dragon.youngSeen != dragon.isBaby()) {
			// it has grown up (or just loaded): its animations are kept by name, and the hatchling's have the same names
			dragon.youngSeen = dragon.isBaby();
			dragon.getAnimatableInstanceCache().getManagerForId(dragon.getId()).getAnimationControllers().values().forEach(AnimationController::reset);
		}
		dragon.crouchSeen = DragonBoarding.lowersWing(state);
		state.addGeckolibData(STILL, dragon.deathTime > 0 || dragon.sitAnim > 0.5F || dragon.crashAnim > 0.5F);
		if (this.fan != null) {
			state.addGeckolibData(SHUT, shut(dragon, partialTick));
		}
		boolean young = young(this.species, state);
		// Varasuchus also goes about reared up, with an animation of its own for it
		boolean up = this.species == SaintsArt.VARASUCHUS && dragon.standAnim > 0.5F;
		this.feet.extract(dragon, state, partialTick, "saints/" + (young ? this.species.young().id() : this.species.id()), "animation." + this.species.id() + (up ? ".idle2" : ".idle"),
			this.scale * (state.isBaby && !young ? WindDragonRenderer.HATCHLING_SCALE : 1.0F), dragon.standAnim > 0.0F && dragon.standAnim < 1.0F);
		// a move whose animation has no sound of its own is heard as it starts
		if (dragon.actionSeen != dragon.actionHeard) {
			dragon.actionHeard = dragon.actionSeen;
			SaintsSounds.play(dragon, this.species.moveSound(dragon.actionSeen));
		}
		// a move from the server plays at the pace that fits it here (Saint's lengths differ from our moves')
		AnimationController<?> action = dragon.getAnimatableInstanceCache().getManagerForId(dragon.getId()).getAnimationControllers().get("action");
		if (action != null) {
			action.setAnimationSpeed(this.species.pace(dragon.actionSeen, dragon.actionTicks(dragon.actionSeen)));
		}
	}

	/** Shut whenever it's on its feet; Saint's own pose aloft, landing, roaring, sweeping with a wing, settled down or knocked down. */
	private static float shut(WindDragon dragon, float partialTick) {
		float out = Mth.lerp(partialTick, dragon.flyAnimO, dragon.flyAnim);
		out = Math.max(out, Mth.lerp(partialTick, dragon.wingsAnimO, dragon.wingsAnim));
		out = Math.max(out, Mth.lerp(partialTick, dragon.sitAnimO, dragon.sitAnim));
		out = Math.max(out, Mth.lerp(partialTick, dragon.crashAnimO, dragon.crashAnim));
		out = Math.max(out, Mth.lerp(partialTick, dragon.swimAnimO, dragon.swimAnim));
		if (dragon.actionSeen == IgnivorusDragon.SWEEP_MOVE) {
			float age = dragon.actionAge + partialTick;
			out = Math.max(out, Math.min(age / SWEEP_IN, (dragon.actionTicks(dragon.actionSeen) - age) / SWEEP_OUT));
		}
		if (dragon.deathTime > 0) {
			out = Math.max(out, (dragon.deathTime + partialTick) / SWEEP_OUT);
		}
		float x = 1.0F - Mth.clamp(out, 0.0F, 1.0F);
		return x * x * (3.0F - 2.0F * x);
	}

	@Override
	public int getRenderColor(T dragon, Void related, float partialTick) {
		return ARGB.multiply(super.getRenderColor(dragon, related, partialTick), this.species.tint(dragon.look().hide()));
	}

	@Override
	public void scaleModelForRender(RenderPassInfo<LivingEntityRenderState> info, float widthScale, float heightScale) {
		float s = this.scale * (info.renderState().isBaby && this.species.young() == null ? WindDragonRenderer.HATCHLING_SCALE : 1.0F);
		super.scaleModelForRender(info, widthScale * s, heightScale * s);
	}

	@Override
	public void adjustModelBonesForRender(RenderPassInfo<LivingEntityRenderState> info, BoneSnapshots snapshots) {
		super.adjustModelBonesForRender(info, snapshots);
		PoseCarry.apply(info, snapshots);
		SaintsArt.Species s = this.species;
		DragonBoarding.apply(info, snapshots, s.neck(), s.head());
		LivingEntityRenderState state = info.renderState();
		boolean still = info.getOrDefaultGeckolibData(STILL, false);
		float yaw = still ? 0.0F : Mth.clamp(state.yRot, -LOOK_YAW, LOOK_YAW) * Mth.DEG_TO_RAD;
		float tip = still ? 0.0F : Mth.clamp(state.xRot, -LOOK_PITCH, LOOK_PITCH) * Mth.DEG_TO_RAD;
		float each = NECK_TURN / s.neck().length;
		// GeckoLib turns x and y the other way round from a ModelPart
		for (String bone : s.neck()) {
			snapshots.ifPresent(bone, b -> b.setRotY(b.getRotY() - yaw * each));
		}
		snapshots.ifPresent(s.head(), b -> b.setRotY(b.getRotY() - yaw * HEAD_TURN).setRotX(b.getRotX() - tip * HEAD_TIP));
		if (this.fan != null && !young(this.species, state)) {
			this.fan.pose(info.model(), snapshots, info.getOrDefaultGeckolibData(SHUT, 0.0F), (float) state.getAnimatableAge());
		}
		float breath = info.getOrDefaultGeckolibData(BREATH, 0.0F);
		if (breath > 0.0F) {
			snapshots.ifPresent(s.jaw(), b -> b.setRotX(b.getRotX() - breath * JAW_OPEN));
		}
		boolean saddled = info.getOrDefaultGeckolibData(SADDLED, false);
		for (String bone : s.saddleBones()) {
			snapshots.ifPresent(bone, b -> b.skipRender(!saddled));
		}
		// we have no saddlebags
		for (String bone : s.chestBones()) {
			snapshots.ifPresent(bone, b -> b.skipRender(true));
		}
		DragonFeet.apply(info, snapshots);
	}

	/** Saint's dragons play a death of their own: they aren't flipped onto their side as well. */
	@Override
	protected float getDeathMaxRotation(GeoRenderState state) {
		return 0.0F;
	}

	@Override
	protected AABB getBoundingBoxForCulling(T dragon, float partialTicks) {
		double up = Math.max(WindDragonRenderer.REACH_UP, this.reach * 0.5);
		return dragon.getBoundingBox().inflate(this.reach * this.scale, up * this.scale, this.reach * this.scale);
	}

	/** Whether it's drawn as Saint's own hatchling. */
	private static boolean young(SaintsArt.Species species, GeoRenderState state) {
		return species.young() != null && state instanceof LivingEntityRenderState living && living.isBaby;
	}

	private static Identifier texture(SaintsArt.Species species, String name) {
		return JaymosKingdoms.id("textures/entity/saints/" + species.id() + "/" + name + ".png");
	}

	private static final class Model<T extends WindDragon & GeoEntity> extends DefaultedEntityGeoModel<T> {
		private final SaintsArt.Species species;
		private final Identifier[] hides, youngHides = new Identifier[DragonLook.HIDES];
		/** Saint's hatchling's model and animations, or null. */
		private final @Nullable Identifier youngModel, youngAnimations;

		Model(SaintsArt.Species species) {
			super(JaymosKingdoms.id("saints/" + species.id()));
			this.species = species;
			this.hides = new Identifier[DragonLook.HIDES];
			for (int i = 0; i < DragonLook.HIDES; i++) {
				this.hides[i] = texture(species, species.hide(i));
				this.youngHides[i] = species.young() == null ? null : texture(species, species.young().hide(i));
			}
			Identifier young = species.young() == null ? null : JaymosKingdoms.id("saints/" + species.young().id());
			this.youngModel = young == null ? null : buildFormattedModelPath(young);
			this.youngAnimations = young == null ? null : buildFormattedAnimationPath(young);
		}

		@Override
		public Identifier getModelResource(GeoRenderState state) {
			return young(this.species, state) ? this.youngModel : super.getModelResource(state);
		}

		@Override
		public Identifier getAnimationResource(T dragon) {
			return this.youngAnimations != null && dragon.isBaby() ? this.youngAnimations : super.getAnimationResource(dragon);
		}

		@Override
		public Identifier getTextureResource(GeoRenderState state) {
			return (young(this.species, state) ? this.youngHides : this.hides)[state.getOrDefaultGeckolibData(LOOK, DragonLook.decode(0)).hide()];
		}
	}

	/** Its glowing parts (eyes, markings), drawn bright so they show in the dark; nothing for a hide that has none. */
	private static final class Glow<T extends WindDragon & GeoEntity> extends TextureLayerGeoLayer<T, Void, LivingEntityRenderState> {
		private final SaintsArt.Species species;
		private final Identifier[] glows;

		Glow(SaintsDragonRenderer<T> renderer, SaintsArt.Species species) {
			super(renderer, texture(species, species.hide(0)), RenderTypes::eyes);
			this.species = species;
			this.glows = new Identifier[DragonLook.HIDES];
			for (int i = 0; i < DragonLook.HIDES; i++) {
				String glow = species.glow(i);
				this.glows[i] = glow == null ? null : texture(species, glow);
			}
		}

		@Override
		protected Identifier getTextureResource(LivingEntityRenderState state) {
			return this.glows[state.getOrDefaultGeckolibData(LOOK, DragonLook.decode(0)).hide()];
		}

		@Override
		public void submitRenderTask(RenderPassInfo<LivingEntityRenderState> info, SubmitNodeCollector collector) {
			if (!young(this.species, info.renderState()) && getTextureResource(info.renderState()) != null) {
				super.submitRenderTask(info, collector);
			}
		}
	}

	/** Saint's saddle sheet over the hide, once it's saddled. */
	private static final class Saddle<T extends WindDragon & GeoEntity> extends TextureLayerGeoLayer<T, Void, LivingEntityRenderState> {
		Saddle(SaintsDragonRenderer<T> renderer, SaintsArt.Species species) {
			super(renderer, texture(species, species.id() + "_saddle_layer"), RenderTypes::entityCutout);
		}

		@Override
		public void submitRenderTask(RenderPassInfo<LivingEntityRenderState> info, SubmitNodeCollector collector) {
			if (info.getOrDefaultGeckolibData(SADDLED, false) && !info.renderState().isBaby) {
				super.submitRenderTask(info, collector);
			}
		}
	}
}
