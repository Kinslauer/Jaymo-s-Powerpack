package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Valor;
import com.jaymoskingdoms.ValorWings;
import com.jaymoskingdoms.client.dragons.GrownWings;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * (0.7.410) A Skyward Valor's wings ({@link ValorWings}), drawn on whoever has them out: grown ones in the Valor's own look
 * (iron, stone, scales, ash, a heat haze, black lacquer; {@code tools/gen_creature_wings.py}), see-through and fading as the
 * pool runs down, the King's coating's soul colour beating along their bones. In flight they beat, and sweep back at speed. At
 * rest (coated, on the ground) they lie wound round the arms like a coating ({@link SleevesModel},
 * {@code tools/gen_valor_wing_sleeves.py}); when they're used (taking off, catching a blow) they draw up off the arms and
 * open out from the back ({@link BackWings}), and wind back down when it's over.
 * <p>
 * (0.7.480) They used to wrap round the body like Xenoform Wyrm's cloak, swung forward round the sides and closed across
 * the chest, which looked like wings growing out through the chest (Andy); now they're only ever open from the back.
 * <p>
 * Each Valor's wings are after one of the pack's dragons' ({@link ValorWings#DESIGNS}, {@code wings/valor_<design>.json}): the
 * ender dragon's, Notus and Boreas's broad ones, Zephyrus's short ragged ones, or Eurus and Aeolus's, torn and mended in gold.
 */
public final class ValorWingsLook {
	/** The wings' least show as the pool empties (alpha share). */
	static final float FADE_FLOOR = 0.25F;
	/** One beat of each design's (seconds); how hard they beat in flight, at speed, and held open; how fast is fast (blocks a tick). */
	static final double[] BEAT = {1.2, 1.2, 1.1, 1.0};
	static final double FLY_POWER = 1.0, FAST_POWER = 0.35, OPEN_POWER = 0.16;
	static final float FAST_FROM = 0.3F, FAST_FULL = 0.6F;
	/** How far they turn up off the back, held open and in flight (degrees), and how their arms are held: open, and swept back at speed. */
	static final double OPEN_PITCH = -34.0, FLY_PITCH = -52.0;
	private static final double[] ARM = {16.0, 20.0, 6.0, -16.0}, FAST_ARM = {14.0, 44.0, 8.0, 10.0};
	/** A flap to catch a blow: its speed (radians a tick) and how hard. */
	static final double COUNTER_RATE = 1.3, COUNTER_POWER = 1.1;
	/** Unfurling: how much of the way a tick (opening, winding back onto the arms); a sleeve's growth over the arm, bare or armoured. */
	static final float UNFURL_RATE = 0.2F, WIND_RATE = 0.1F, SLEEVE_BARE = 0.6F, SLEEVE_ARMOURED = 1.3F;

	public static final RenderStateDataKey<Wings> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:valor_wings");
	private static final RenderStateDataKey<HeldWings.Pair> PAIR = RenderStateDataKey.create(() -> "jaymoskingdoms:valor_wings_held");

	/**
	 * Wings out: whose, the design and look, flying, a flap just now, how full the pool is, King's coating and its soul colour, how fast, and
	 * how far unfurled (0 wound round the arms, 1 open on the back).
	 */
	public record Wings(int owner, int design, int look, boolean flying, boolean flap, float fade, boolean kings, int soul, float speed, float unfurl) {
	}

	/** Each one's unfurling, and when it was last seen (its age in ticks), by entity: eased frame to frame. */
	private static final Map<LivingEntity, float[]> UNFURL = new WeakHashMap<>();
	private static final Identifier[] SLEEVES = new Identifier[Valor.Look.values().length];
	private static final Identifier SLEEVE_VEINS = JaymosKingdoms.id("textures/entity/valor/wings_sleeve_veins.png");

	private static final Identifier[][] TEXTURES = new Identifier[ValorWings.DESIGNS.length][Valor.Look.values().length];
	private static final Identifier[] VEINS = new Identifier[ValorWings.DESIGNS.length];

	private ValorWingsLook() {
	}

	static Identifier texture(int design, int look) {
		int i = Mth.clamp(look, 0, Valor.Look.values().length - 1);
		if (TEXTURES[design][i] == null) {
			TEXTURES[design][i] = JaymosKingdoms.id("textures/entity/wings/valor_" + ValorWings.DESIGNS[design] + "_" + Valor.Look.values()[i].artKey() + ".png");
		}
		return TEXTURES[design][i];
	}

	static Identifier veins(int design) {
		if (VEINS[design] == null) {
			VEINS[design] = JaymosKingdoms.id("textures/entity/wings/valor_" + ValorWings.DESIGNS[design] + "_veins.png");
		}
		return VEINS[design];
	}

	static Identifier sleeve(int look) {
		int i = Mth.clamp(look, 0, Valor.Look.values().length - 1);
		if (SLEEVES[i] == null) {
			SLEEVES[i] = JaymosKingdoms.id("textures/entity/valor/wings_sleeve_" + Valor.Look.values()[i].artKey() + ".png");
		}
		return SLEEVES[i];
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> || renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(RenderLayerParent<?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: the wings, while they're out. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		Valor.Data data = ValorWings.out(entity) && !entity.isInvisible() ? Valor.of(entity) : null;
		if (data == null) {
			UNFURL.remove(entity);
			state.setData(KEY, null);
			return;
		}
		int bits = Valor.state(entity);
		boolean flying = (bits & Valor.FLYING) != 0, flap = (bits & Valor.FLAP) != 0;
		state.setData(KEY, new Wings(entity.getId(), data.wingDesign(), data.look(), flying, flap, Valor.poolShare(entity), (bits & Valor.KINGS) != 0,
			data.soulColor(), (float) entity.getDeltaMovement().horizontalDistance(), unfurl(entity, state.ageInTicks, flying || flap)));
	}

	/** Eases {@code entity}'s wings toward open (in use) or wound round the arms: quick to open, slower to wind back. */
	private static float unfurl(LivingEntity entity, float age, boolean open) {
		float[] u = UNFURL.get(entity);
		if (u == null) {
			// just out: taking off they open from the arms; coated, they're wound round them already
			u = new float[] {0.0F, age};
			UNFURL.put(entity, u);
		}
		float dt = Mth.clamp(age - u[1], 0.0F, 5.0F);
		u[1] = age;
		u[0] = open ? Math.min(1.0F, u[0] + UNFURL_RATE * dt) : Math.max(0.0F, u[0] - WIND_RATE * dt);
		return u[0];
	}

	/** On every humanoid (players, MCA's villagers, our own folk): the wings over the body. */
	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		/** By design, made when first drawn. */
		private final HeldWings[] shapes = new HeldWings[ValorWings.DESIGNS.length];
		private final BackWings model = new BackWings(this::getParentModel, PAIR, false), veins = new BackWings(this::getParentModel, PAIR, true);
		private final WingMoves.Ease flying = new WingMoves.Ease(), flapping = new WingMoves.Ease(), fast = new WingMoves.Ease();
		private final WingMoves.Beat beat = new WingMoves.Beat();
		/** The sleeves, [armoured][slim]. */
		private final SleevesModel[][] sleeves = new SleevesModel[2][2];

		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			Wings wings = state.getData(KEY);
			if (wings == null || state.isInvisible) {
				return;
			}
			int design = Mth.clamp(wings.design(), 0, this.shapes.length - 1);
			float fade = FADE_FLOOR + (1.0F - FADE_FLOOR) * Mth.clamp(wings.fade(), 0.0F, 1.0F);
			float unfurl = Mth.clamp(wings.unfurl(), 0.0F, 1.0F);
			int glow = wings.kings() ? ValorLook.glow(wings.soul(), state.ageInTicks) : 0;
			// wound round the arms, fading as they draw up off them
			if (unfurl < 1.0F) {
				boolean armoured = !state.chestEquipment.isEmpty();
				// (the arms as they're drawn: MCA's look is wide whatever the skin)
				boolean slim = state instanceof AvatarRenderState avatar && BodyFit.slim(avatar);
				int a = armoured ? 1 : 0, s = slim ? 1 : 0;
				if (this.sleeves[a][s] == null) {
					this.sleeves[a][s] = new SleevesModel(this::getParentModel, armoured, slim);
				}
				SleevesModel sleeves = this.sleeves[a][s];
				float show = fade * (1.0F - smooth(unfurl));
				collector.order(1).submitModel(sleeves, state, poseStack, RenderTypes.entityTranslucent(sleeve(wings.look())), lightCoords,
					OverlayTexture.NO_OVERLAY, ARGB.white(show), null, state.outlineColor);
				if (wings.kings()) {
					collector.order(2).submitModel(sleeves, state, poseStack, RenderTypes.eyes(SLEEVE_VEINS), lightCoords, OverlayTexture.NO_OVERLAY,
						ARGB.scaleRGB(glow, show), null, state.outlineColor);
				}
			}
			// open on the back
			if (unfurl > 0.0F) {
				if (this.shapes[design] == null) {
					this.shapes[design] = HeldWings.skin("valor_" + ValorWings.DESIGNS[design]);
				}
				state.setData(PAIR, this.shapes[design].pair(hold(design, wings, state, unfurl), false, state.distanceToCameraSq));
				float show = fade * Math.min(1.0F, unfurl * 2.0F);
				collector.order(1).submitModel(this.model, state, poseStack, RenderTypes.entityTranslucent(texture(design, wings.look())), lightCoords,
					OverlayTexture.NO_OVERLAY, ARGB.white(show), null, state.outlineColor);
				if (wings.kings()) {
					collector.order(2).submitModel(this.veins, state, poseStack, RenderTypes.eyes(veins(design)), lightCoords, OverlayTexture.NO_OVERLAY,
						ARGB.scaleRGB(glow, show), null, state.outlineColor);
				}
			}
		}

		/** Open on the back: a slow stir held open, the deep strokes of flight dying away as they sweep back at speed, or a flap's sharp beats. */
		private GrownWings.Hold hold(int design, Wings wings, S state, float unfurl) {
			int id = wings.owner();
			float age = state.ageInTicks;
			float fly = WingMoves.smooth(this.flying.to(id, age, wings.flying() ? 1.0F : 0.0F, 7.0F, 7.0F));
			float flap = this.flapping.to(id, age, wings.flap() ? 1.0F : 0.0F, 2.0F, 5.0F);
			float fast = this.fast.to(id, age, fly * WingMoves.smooth((wings.speed() - FAST_FROM) / (FAST_FULL - FAST_FROM)), 15.0F, 15.0F);
			double power = Mth.lerp(flap, Mth.lerp(fly, OPEN_POWER, Mth.lerp(fast, FLY_POWER, FAST_POWER)), COUNTER_POWER);
			double rate = Mth.lerp(flap, Mth.TWO_PI / 20.0 / BEAT[design] * Mth.lerp(fly, 0.5, 1.0), COUNTER_RATE);
			return new GrownWings.Hold(smooth(unfurl), power, this.beat.at(id, age, rate), 0.0, Mth.lerp(fly, OPEN_PITCH, FLY_PITCH) * unfurl,
				fast > 0.0F ? WingMoves.arm(ARM, FAST_ARM, fast) : null, WingMoves.LIFT);
		}
	}

	/**
	 * (0.7.480) The wings at rest: wound round each arm like a coating, over the Valor's own coat, riding the arm through
	 * every pose. Unfurling, they draw up off the arm from the hand to the shoulder.
	 */
	static final class SleevesModel extends WornModel {
		SleevesModel(Supplier<HumanoidModel<?>> wearer, boolean armoured, boolean slim) {
			super(root(armoured, slim), wearer);
		}

		private static ModelPart root(boolean armoured, boolean slim) {
			CubeDeformation grow = new CubeDeformation(armoured ? SLEEVE_ARMOURED : SLEEVE_BARE);
			MeshDefinition mesh = new MeshDefinition();
			PartDefinition root = mesh.getRoot();
			root.addOrReplaceChild("head", CubeListBuilder.create(), PartPose.ZERO).addOrReplaceChild("hat", CubeListBuilder.create(), PartPose.ZERO);
			root.addOrReplaceChild("body", CubeListBuilder.create(), PartPose.ZERO);
			int w = slim ? 3 : 4, u = slim ? 32 : 0;
			root.addOrReplaceChild("right_arm", CubeListBuilder.create().texOffs(u, 0).addBox(-3.0F, -2.0F, -2.0F, w, 12, 4, grow),
				PartPose.offset(-5.0F, slim ? 2.5F : 2.0F, 0.0F));
			root.addOrReplaceChild("left_arm", CubeListBuilder.create().texOffs(u, 0).mirror().addBox(-1.0F, -2.0F, -2.0F, w, 12, 4, grow),
				PartPose.offset(5.0F, slim ? 2.5F : 2.0F, 0.0F));
			root.addOrReplaceChild("right_leg", CubeListBuilder.create(), PartPose.offset(-1.9F, 12.0F, 0.0F));
			root.addOrReplaceChild("left_leg", CubeListBuilder.create(), PartPose.offset(1.9F, 12.0F, 0.0F));
			return LayerDefinition.create(mesh, 64, 32).bakeRoot();
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			Wings wings = state.getData(KEY);
			// drawn up toward the shoulder as they unfurl
			float left = 1.0F - 0.85F * smooth(wings == null ? 0.0F : Mth.clamp(wings.unfurl(), 0.0F, 1.0F));
			this.rightArm.yScale *= left;
			this.leftArm.yScale *= left;
		}
	}

	private static float smooth(float x) {
		return x * x * (3.0F - 2.0F * x);
	}
}
