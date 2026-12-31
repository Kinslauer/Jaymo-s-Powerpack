package com.jaymoskingdoms.client;

import com.jaymoskingdoms.night.undead.BoneBodies;
import com.jaymoskingdoms.night.undead.BoneBodies.Body;
import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The skeletons' own bodies ({@link BoneBodies}: Cavegrown, Ragbones, Bronze Guard, Stagbone), as {@link RisenBodyLayer} is
 * for the risen dead: the skeleton's own bones (in a skin of the body's where it has one, {@link #skin}), and the rest hung
 * on them ({@link BoneBodyShapes}, drawn by kingdoms/tools/gen_bone_bodies.py). The pieces take the skeleton's pose as
 * armour does ({@link WornModel}), go with a lost limb, and give way to real armour worn in their place. A stray's, a
 * bogged's and a parched's are in its colours.
 */
public final class BoneBodyLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	/** What this one is drawn as: its body, its bones' skin (null: the game's own), its pieces' sheet, and the pieces it goes without. */
	record Look(Body body, @Nullable Identifier skin, Identifier gear, int without, int crustLost) {
	}

	static final int HELM = 1, CHEST = 2, LEGS = 4, SHIELD = 8;
	/** Looks of each body (gen_bone_bodies.py's VARIANTS), and the layers a Cavegrown's crust comes off in. */
	static final int VARIANTS = 3, CRUSTS = BoneBodies.CRUST_BLOWS;
	/** How much a hem gives with the legs, how far a cloak lifts at a walk and its slow sway (radians). */
	static final float HEM = 0.65F, CLOAK_LIFT = 0.45F, CLOAK_SWAY = 0.03F;

	private static final RenderStateDataKey<Look> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:bone_body");
	private static final Map<String, Identifier> TEXTURES = new ConcurrentHashMap<>();

	private final Map<Body, Pieces> models = new EnumMap<>(Body.class);

	private BoneBodyLayer(RenderLayerParent<S, HumanoidModel<S>> parent) {
		super(parent);
		this.models.put(Body.CAVEGROWN, new Pieces(BoneBodyShapes.cavegrown(), this::getParentModel));
		this.models.put(Body.RAGBONES, new Pieces(BoneBodyShapes.ragbones(), this::getParentModel));
		this.models.put(Body.BRONZE_GUARD, new Pieces(BoneBodyShapes.bronzeGuard(), this::getParentModel));
		this.models.put(Body.STAGBONE, new Pieces(BoneBodyShapes.stagbone(), this::getParentModel));
	}

	static void register() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (QuiverLayer.CARRIERS.contains(type) && renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static BoneBodyLayer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new BoneBodyLayer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (BoneBodies.wears(entity)) {
			Body body = BoneBodies.of(entity);
			state.setData(LOOK, body == Body.NONE ? null : look(entity, body));
		}
	}

	private static Look look(LivingEntity skeleton, Body body) {
		String name = body.id + "/" + (body == Body.RAGBONES ? "plain" : place(skeleton.getType())) + "_" + Math.floorMod(skeleton.getUUID().hashCode(), VARIANTS);
		// (a parched's bones are laid out on a sheet of their own: it keeps its skin)
		boolean skinned = body == Body.RAGBONES || body == Body.CAVEGROWN && skeleton.getType() != EntityTypes.PARCHED;
		int without = (worn(skeleton, EquipmentSlot.HEAD) ? HELM : 0) | (worn(skeleton, EquipmentSlot.CHEST) ? CHEST : 0)
			| (worn(skeleton, EquipmentSlot.LEGS) ? LEGS : 0) | (worn(skeleton, EquipmentSlot.OFFHAND) ? SHIELD : 0);
		return new Look(body, skinned ? texture(name) : null, texture(name + "_gear"), without, BoneBodies.crustLost(skeleton));
	}

	/** Whose colours a skeleton's body is in. */
	private static String place(EntityType<?> type) {
		return type == EntityTypes.STRAY ? "frosted" : type == EntityTypes.BOGGED ? "mossy" : type == EntityTypes.PARCHED ? "dried" : "plain";
	}

	private static boolean worn(LivingEntity skeleton, EquipmentSlot slot) {
		return !skeleton.getItemBySlot(slot).isEmpty();
	}

	private static Identifier texture(String name) {
		return TEXTURES.computeIfAbsent(name, n -> JaymosKingdoms.id("textures/entity/bone_bodies/" + n + ".png"));
	}

	/** (mixin.deadlooks.BoneSkinMixin) The skin of its body's bones, or null for the game's own. */
	public static @Nullable Identifier skin(LivingEntityRenderState state) {
		Look look = state.getData(LOOK);
		return look == null ? null : look.skin();
	}

	/** Whether it has a hide hung on its back, which its quiver goes over ({@link QuiverLayer}). */
	static boolean cloaked(LivingEntityRenderState state) {
		Look look = state.getData(LOOK);
		return look != null && look.body() == Body.STAGBONE && (look.without() & CHEST) == 0;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		Look look = state.getData(LOOK);
		if (look == null || state.isInvisible) {
			return;
		}
		collector.submitModel(this.models.get(look.body()), state, poseStack, RenderTypes.entityCutout(KitchenParts.dressed(state, look.gear())), lightCoords,
			LivingEntityRenderer.getOverlayCoords(state, 0.0F), -1, null, state.outlineColor);
	}

	/** One body's pieces, hung on the skeleton's own head, body, arms and legs. */
	private static final class Pieces extends WornModel {
		/** What goes under real armour: the helm's; the breastplate's, coat's, furs' and shoulders'; the greaves'. */
		private final @Nullable ModelPart[] helm, chest, legs;
		private final @Nullable ModelPart shield, cape;
		private final @Nullable ModelPart[] front, back;
		/** The crust, a layer to a row, on every part of the body. */
		private final @Nullable ModelPart[][] crust = new ModelPart[CRUSTS][];

		Pieces(ModelPart root, Supplier<HumanoidModel<?>> wearer) {
			super(root, wearer);
			ModelPart plate = child(this.body, "plate"), coat = child(this.body, "coat"), furs = child(this.body, "furs");
			this.helm = new ModelPart[] {child(this.head, "helm")};
			this.chest = new ModelPart[] {plate, coat, furs, child(this.rightArm, "right_pauldron"), child(this.leftArm, "left_pauldron"), child(this.leftArm, "sleeve")};
			this.legs = new ModelPart[] {child(this.rightLeg, "right_greave"), child(this.leftLeg, "left_greave"), child(this.rightLeg, "hose")};
			this.shield = child(this.leftArm, "shield");
			ModelPart cloak = child(plate, "cape");
			this.cape = cloak != null ? cloak : child(furs, "cape");
			this.front = new ModelPart[] {child(plate, "strips_front"), child(furs, "strips_front"), child(coat, "coat_front")};
			this.back = new ModelPart[] {child(plate, "strips_back"), child(furs, "strips_back"), child(coat, "coat_back")};
			for (int i = 0; i < CRUSTS; i++) {
				this.crust[i] = new ModelPart[] {child(this.head, "head_crust" + i), child(this.body, "body_crust" + i), child(this.rightArm, "right_arm_crust" + i),
					child(this.leftArm, "left_arm_crust" + i), child(this.rightLeg, "right_leg_crust" + i), child(this.leftLeg, "left_leg_crust" + i)};
			}
		}

		private static @Nullable ModelPart child(@Nullable ModelPart of, String name) {
			return of != null && of.hasChild(name) ? of.getChild(name) : null;
		}

		private static void show(boolean shown, @Nullable ModelPart... parts) {
			for (ModelPart part : parts) {
				if (part != null) {
					part.visible = shown;
				}
			}
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			Look look = state.getData(LOOK);
			int without = look == null ? 0 : look.without(), lost = look == null ? 0 : look.crustLost();
			show((without & HELM) == 0, this.helm);
			show((without & CHEST) == 0, this.chest);
			show((without & LEGS) == 0, this.legs);
			show((without & SHIELD) == 0, this.shield);
			for (int i = 0; i < CRUSTS; i++) {
				show(lost <= i, this.crust[i]);
			}
			// the hems give way to the leg that swings out, forward or back, and a cloak lifts behind
			float ahead = Math.min(0.0F, Math.min(this.rightLeg.xRot, this.leftLeg.xRot)) * HEM;
			float behind = Math.max(0.0F, Math.max(this.rightLeg.xRot, this.leftLeg.xRot)) * HEM;
			swing(ahead, this.front);
			swing(behind, this.back);
			swing(Math.min(1.0F, state.walkAnimationSpeed) * CLOAK_LIFT + (Mth.sin(state.ageInTicks * 0.07F) + 1.0F) * CLOAK_SWAY, this.cape);
		}

		private static void swing(float by, @Nullable ModelPart... hems) {
			for (ModelPart hem : hems) {
				if (hem != null) {
					hem.xRot += by;
				}
			}
		}
	}
}
