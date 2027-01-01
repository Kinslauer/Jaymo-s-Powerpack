package com.jaymoskingdoms.client.equestrian;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.jaymoskingdoms.client.wings.FeatherWings;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.jaymoskingdoms.equestrian.WonderHorses;
import com.mojang.blaze3d.vertex.PoseStack;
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
 * The wings and horn of a winged or horned horse ({@link WonderHorses}), drawn over whatever horse it is. The wings are a
 * bird's ({@link FeatherWings}, {@code wings/wonder_horse.json}), white on any coat: on the ground they lie folded along its
 * sides with a stretch now and then, and in the air they beat as it climbs and hold out flat as it glides. The horn is a short
 * spiral of three boxes on the brow, tilting with the head ({@code textures/entity/wonder_horse.png},
 * {@code tools/gen_moc_beasts.py}).
 */
public final class WonderLayer extends RenderLayer<EquineRenderState, EntityModel<EquineRenderState>> {
	/** What the horse has (WonderHorses.KIND), and how its wings are held (null without any). */
	private record Look(int kind, @Nullable Hold wings) {
	}

	static final RenderStateDataKey<Look> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:wonder_horse");
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/wonder_horse.png"),
		FEATHERS = JaymosKingdoms.id("textures/entity/wings/wonder_horse.png");
	private static final float DEG = Mth.DEG_TO_RAD;
	/** The head's pitch at rest (as MoC's horse model holds it). */
	private static final float HEAD_TILT = 30.0F * DEG;
	/** A beat as it climbs and the slow rise and fall of a glide (radians a tick); how hard each is, and how far its feathers bend up gliding. */
	private static final double BEAT = Mth.TWO_PI / (1.05 * 20.0), GLIDE_BEAT = Mth.TWO_PI / (2.0 * 20.0), GLIDE = 0.07, GLIDE_LIFT = 0.2;
	/** Ticks to open its wings off the ground and to fold them again on it; and to go from a glide to beating and back. */
	private static final float OPEN = 7.0F, FOLD = 14.0F, TO_BEAT = 6.0F, TO_GLIDE = 16.0F;
	/** Walking faster than this (the legs' swing) it keeps them shut. */
	private static final float STILL = 0.05F;
	/** Where a horse's body turns as it rears (vanilla's pivot, which the wings are measured from). */
	private static final float BODY_Y = 11.0F, BODY_Z = 5.0F;
	/** How much further out they lie over barding, and further in on a moonlit horse's narrow back (pixels). */
	private static final float BARDED = 0.9F, NARROW = -0.9F;

	private static final WingMoves.Ease OPENED = new WingMoves.Ease(), BEATING = new WingMoves.Ease();
	private static final WingMoves.Beat BEATS = new WingMoves.Beat();
	private static @Nullable HeldWings wings;

	private final Horn horn = new Horn(build().bakeRoot());

	private WonderLayer(RenderLayerParent<EquineRenderState, EntityModel<EquineRenderState>> parent) {
		super(parent);
	}

	/** On the render state: what a wonder horse has, for the layer. Called from the horse renderer mixin. */
	public static void extract(AbstractHorse horse, EquineRenderState state) {
		int kind = WonderHorses.kind(horse);
		if (kind != WonderHorses.NONE) {
			state.setData(LOOK, new Look(kind, kind == WonderHorses.WINGED ? hold(horse, state) : null));
		}
	}

	private static Hold hold(AbstractHorse horse, EquineRenderState state) {
		int id = horse.getId();
		float age = state.ageInTicks;
		boolean air = !horse.onGround() && !horse.isInWater();
		float open = WingMoves.smooth(OPENED.to(id, age, air ? 1.0F : 0.0F, OPEN, FOLD));
		float beating = WingMoves.smooth(BEATING.to(id, age, air && horse.getDeltaMovement().y > 0.0 ? 1.0F : 0.0F, TO_BEAT, TO_GLIDE));
		double phase = BEATS.at(id, age, Mth.lerp(beating, GLIDE_BEAT, BEAT));
		if (open <= 0.0F && !horse.isVehicle() && state.walkAnimationSpeed < STILL && state.standAnimation <= 0.0F) {
			open = WingMoves.stretch(id, age);
		}
		return open <= 0.0F ? WingMoves.shut(HeldWings.breath(age, id)) : new Hold(open, Mth.lerp(beating, GLIDE, 1.0), phase,
			HeldWings.breath(age, id), 0.0, null, Mth.lerp(beating, GLIDE_LIFT, WingMoves.LIFT));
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
		if (look.kind() == WonderHorses.HORNED) {
			collector.order(2).submitModel(this.horn, state, poseStack, RenderTypes.entityCutout(TEXTURE), lightCoords, OverlayTexture.NO_OVERLAY, -1, null,
				state.outlineColor);
		} else if (look.wings() != null) {
			this.wings(poseStack, collector, lightCoords, state, look.wings());
		}
	}

	/** The wings, on the body as it's posed (a rearing horse lifts them with it). */
	private void wings(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, EquineRenderState state, Hold hold) {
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
		if (wings == null) {
			wings = new HeldWings(FeatherWings.load("wonder_horse")).from(HeldWings.NEAR_BIG);
		}
		// (from its own saddle, looking down, they fade with the rest of it)
		wings.pair(hold, false, state.distanceToCameraSq).draw(poseStack, collector.order(2),
			fade < 1.0F ? RenderTypes.entityTranslucent(FEATHERS) : RenderTypes.entityCutout(FEATHERS), lightCoords,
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
