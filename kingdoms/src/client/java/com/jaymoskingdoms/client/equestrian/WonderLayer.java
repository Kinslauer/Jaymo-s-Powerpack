package com.jaymoskingdoms.client.equestrian;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.jaymoskingdoms.client.wings.FeatherWings;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.jaymoskingdoms.equestrian.Breed;
import com.jaymoskingdoms.equestrian.MythicMounts;
import com.jaymoskingdoms.equestrian.WonderHorses;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.AbstractHorseRenderer;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.EquineRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import org.jspecify.annotations.Nullable;

/**
 * The wings and horn of a winged or horned horse ({@link WonderHorses}), drawn over whatever horse it is, and the bat horse's
 * wings. A winged horse's are a bird's ({@link FeatherWings}, {@code wings/wonder_horse.json}), white on any coat; a bat horse's
 * are a bat's, skin over long fingers ({@code wings/bat_horse.json}), in its own coat's browns. On the ground they lie folded
 * along its sides with a stretch now and then, and in the air they beat as it climbs and hold out as it glides; a bat horse
 * beats quicker, never glides quite still, and throws them open as it rears. The horn is a short
 * spiral of three boxes on the brow, tilting with the head ({@code textures/entity/wonder_horse.png},
 * {@code tools/gen_moc_beasts.py}).
 */
public final class WonderLayer extends RenderLayer<EquineRenderState, EntityModel<EquineRenderState>> {
	/** Whether it has a horn, its wings (null without any), and how they're held. */
	private record Look(boolean horned, @Nullable Pair pair, @Nullable Hold hold) {
	}

	/**
	 * A kind of wings and how they move: a beat as it climbs and the slow rise and fall of a glide (radians a tick), how hard it
	 * still beats gliding, and how far its feathers bend up then. They're made the first time they're drawn.
	 */
	private static final class Pair {
		private final Identifier skin;
		private final Supplier<HeldWings> make;
		private final double beat, glideBeat, glide, glideLift;
		private @Nullable HeldWings wings;

		Pair(String name, Supplier<HeldWings> make, double beat, double glideBeat, double glide, double glideLift) {
			this.skin = JaymosKingdoms.id("textures/entity/wings/" + name + ".png");
			this.make = make;
			this.beat = Mth.TWO_PI / (beat * 20.0);
			this.glideBeat = Mth.TWO_PI / (glideBeat * 20.0);
			this.glide = glide;
			this.glideLift = glideLift;
		}

		HeldWings wings() {
			if (this.wings == null) {
				this.wings = this.make.get().from(HeldWings.NEAR_BIG);
			}
			return this.wings;
		}
	}

	static final RenderStateDataKey<Look> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:wonder_horse");
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/wonder_horse.png");
	private static final Pair FEATHERS = new Pair("wonder_horse", () -> new HeldWings(FeatherWings.load("wonder_horse")), 1.05, 2.0, 0.07, 0.2),
		LEATHER = new Pair("bat_horse", () -> HeldWings.skin("bat_horse"), 0.85, 1.5, 0.2, WingMoves.LIFT);
	private static final float DEG = Mth.DEG_TO_RAD;
	/** The head's pitch at rest (as MoC's horse model holds it). */
	private static final float HEAD_TILT = 30.0F * DEG;
	/** Ticks to open its wings off the ground and to fold them again on it; and to go from a glide to beating and back. */
	private static final float OPEN = 7.0F, FOLD = 14.0F, TO_BEAT = 6.0F, TO_GLIDE = 16.0F;
	/** How far open a bat horse throws its wings as it rears with nobody on it, and how hard they shake. */
	private static final float REARED = 0.9F, SHAKE = 0.22F;
	/** Walking faster than this (the legs' swing) it keeps them shut. */
	private static final float STILL = 0.05F;
	/** Where a horse's body turns as it rears (vanilla's pivot, which the wings are measured from). */
	private static final float BODY_Y = 11.0F, BODY_Z = 5.0F;
	/** How much further out they lie over barding, and further in on a moonlit horse's narrow back (pixels). */
	private static final float BARDED = 0.9F, NARROW = -0.9F;

	private static final WingMoves.Ease OPENED = new WingMoves.Ease(), BEATING = new WingMoves.Ease();
	private static final WingMoves.Beat BEATS = new WingMoves.Beat();

	private final Horn horn = new Horn(build().bakeRoot());

	private WonderLayer(RenderLayerParent<EquineRenderState, EntityModel<EquineRenderState>> parent) {
		super(parent);
	}

	/** On the render state: what a wonder horse has, for the layer. Called from the horse renderer mixin. */
	public static void extract(AbstractHorse horse, EquineRenderState state) {
		int kind = WonderHorses.kind(horse);
		// (a bat horse's own wings, whatever it's been given)
		Pair pair = MythicMounts.is(horse, Breed.BAT_HORSE) ? LEATHER : kind == WonderHorses.WINGED ? FEATHERS : null;
		if (pair != null || kind == WonderHorses.HORNED) {
			state.setData(LOOK, new Look(kind == WonderHorses.HORNED, pair, pair == null ? null : hold(horse, state, pair)));
		}
	}

	private static Hold hold(AbstractHorse horse, EquineRenderState state, Pair pair) {
		int id = horse.getId();
		float age = state.ageInTicks;
		boolean air = !horse.onGround() && !horse.isInWater();
		float open = WingMoves.smooth(OPENED.to(id, age, air ? 1.0F : 0.0F, OPEN, FOLD));
		float beating = WingMoves.smooth(BEATING.to(id, age, air && horse.getDeltaMovement().y > 0.0 ? 1.0F : 0.0F, TO_BEAT, TO_GLIDE));
		double phase = BEATS.at(id, age, Mth.lerp(beating, pair.glideBeat, pair.beat));
		float reared = pair == LEATHER && !horse.isVehicle() ? WingMoves.smooth(state.standAnimation) * REARED : 0.0F;
		if (reared > open) {
			return new Hold(reared, SHAKE, phase, HeldWings.breath(age, id), 0.0, null, WingMoves.LIFT);
		}
		if (open <= 0.0F && !horse.isVehicle() && state.walkAnimationSpeed < STILL && state.standAnimation <= 0.0F) {
			open = WingMoves.stretch(id, age);
		}
		return open <= 0.0F ? WingMoves.shut(HeldWings.breath(age, id)) : new Hold(open, Mth.lerp(beating, pair.glide, 1.0), phase,
			HeldWings.breath(age, id), 0.0, null, Mth.lerp(beating, pair.glideLift, WingMoves.LIFT));
	}

	@SuppressWarnings("unchecked")
	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof AbstractHorseRenderer<?, ?, ?>) {
				helper.register(new WonderLayer((RenderLayerParent<EquineRenderState, EntityModel<EquineRenderState>>)renderer));
			}
		});
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, EquineRenderState state, float yRot, float xRot) {
		Look look = state.getData(LOOK);
		if (look == null || state.isInvisible) {
			return;
		}
		if (look.horned()) {
			collector.order(2).submitModel(this.horn, state, poseStack, RenderTypes.entityCutout(TEXTURE), lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
				state.outlineColor);
		}
		if (look.pair() != null && look.hold() != null) {
			this.wings(poseStack, collector, lightCoords, state, look.pair(), look.hold());
		}
	}

	/** The wings, on the body as it's posed (a rearing horse lifts them with it). */
	private void wings(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, EquineRenderState state, Pair pair, Hold hold) {
		EntityModel<EquineRenderState> model = this.getParentModel();
		ModelPart body;
		float fade = 1.0F, out = state.bodyArmorItem.isEmpty() ? 0.0F : BARDED;
		poseStack.pushPose();
		model.root().translateAndRotate(poseStack);
		if ((Object) model instanceof BreedHorseModel breeds && (Object) state instanceof BreedHorseRenderer.State breed) {
			ModelPart[] trunk = breeds.trunk(breed);
			if (trunk == null) {
				poseStack.popPose();
				return;
			}
			trunk[0].translateAndRotate(poseStack);
			body = trunk[1];
			fade = breed.fade;
			out += breed.build.equals(HorseLooks.MOONLIT_BUILD) ? NARROW : 0.0F;
		} else if (model.root().hasChild("body")) {
			body = model.root().getChild("body");
		} else {
			poseStack.popPose();
			return;
		}
		body.translateAndRotate(poseStack);
		PartPose rest = body.getInitialPose();
		poseStack.translate(-rest.x() / 16.0F, (BODY_Y - rest.y()) / 16.0F, (BODY_Z - rest.z()) / 16.0F);
		// (from its own saddle, looking down, they fade with the rest of it)
		pair.wings().pair(hold, false, state.distanceToCameraSq).draw(poseStack, collector.order(2),
			fade < 1.0F ? RenderTypes.entityTranslucent(pair.skin) : RenderTypes.entityCutout(pair.skin), lightCoords,
			LivingEntityRenderer.getOverlayCoords(state, 0.0F), ARGB.white(fade), out);
		poseStack.popPose();
	}

	/** The horn's three boxes, texture offsets as in the original (128 by 128, drawn at 256). */
	private static LayerDefinition build() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition horn = mesh.getRoot().addOrReplaceChild("horn", CubeListBuilder.create(), PartPose.offset(0F, 4F, -10F));
		horn.addOrReplaceChild("horn_a", CubeListBuilder.create().texOffs(0, 0).addBox(-1.5F, -12.5F, -0.2F, 3F, 3F, 3F), PartPose.ZERO);
		horn.addOrReplaceChild("horn_b", CubeListBuilder.create().texOffs(0, 8).addBox(-1F, -14.5F, 0.3F, 2F, 2F, 2F), PartPose.rotation(-0.15F, 0F, 0F));
		horn.addOrReplaceChild("horn_c", CubeListBuilder.create().texOffs(0, 16).addBox(-0.5F, -16.5F, 0.8F, 1F, 2F, 1F), PartPose.rotation(-0.3F, 0F, 0F));
		return LayerDefinition.create(mesh, 128, 128);
	}

	private static final class Horn extends EntityModel<EquineRenderState> {
		private final ModelPart horn;

		Horn(ModelPart root) {
			super(root);
			this.horn = root.getChild("horn");
		}

		@Override
		public void setupAnim(EquineRenderState state) {
			super.setupAnim(state);
			// the horn follows the head's pitch
			this.horn.xRot = HEAD_TILT + state.xRot * DEG;
		}
	}
}
