package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.client.bb.BbModel;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Map;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;

/**
 * The Mad Tinkerer's clone outfits: every clone/echo wears one of 5 distinct looks (deterministic by entity UUID) so
 * each copy looks unique while keeping his signature Nano Eye Module scanner:
 * <ol>
 *   <li><b>0 — Sanguine Coat + Eye Module:</b> his dark wide-brim travelling coat ({@code tinkerer_sanguine}) + optical scanner.</li>
 *   <li><b>1 — Lab-Tech Coat + Eye Module:</b> lab-white, gunmetal &amp; cyan containment coat ({@code tinkerer_lab_coat.png}) + optical scanner.</li>
 *   <li><b>2 — Containment Nano Harness:</b> ported Nano Suit + Eye Module + Jetpack ({@code tinkerer_nano_suit}, {@code tinkerer_nano_jetpack}).</li>
 *   <li><b>3 — Medieval Disguise:</b> full medieval knight/templar gear ({@code frontier_templar}) trying to blend in + optical scanner.</li>
 *   <li><b>4 — Wizard Robes:</b> full wizard robes &amp; pointed hat ({@code frontier_hedge}) accommodating his long beard + optical scanner.</li>
 * </ol>
 */
public final class TinkererOutfit<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	/** On a villager's render state: set while it is the Tinkerer (also read by {@code McaBioFormLayerMixin}). */
	public static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymoskingdoms:tinkerer_outfit");
	/** Deterministic clone outfit index (0..4) so every copy of the Tinkerer looks distinct. */
	public static final RenderStateDataKey<Integer> VARIANT = RenderStateDataKey.create(() -> "jaymoskingdoms:tinkerer_variant");
	/**
	 * How far his nano pieces (the harness, its jetpack and the eye module) have poured on, 0-1 (Andy's nanite pick D8): a
	 * fresh copy's pour out of his body as it steps out, and they pour back off as he dies, instead of popping in.
	 */
	public static final RenderStateDataKey<Float> POUR = RenderStateDataKey.create(() -> "jaymoskingdoms:tinkerer_pour");
	/** A pour, on or off (ticks): the nanite body's half-second fuse. */
	private static final float POUR_TICKS = 10.0F;
	/** Past your own first ticks in the world, and this near, a copy that loads has just arrived. */
	private static final int FRESH_AFTER = 40;
	private static final double FRESH_NEAR = 32.0;
	/** The nanites' violet. */
	private static final int NANITE_LIGHT = 0xB23FFF;

	private static final String CLOTHES = "jaymoskingdoms:skins/clothing/zfighter/tinkerer_";
	private static final Map<String, String> HUMANOID_PIECES = Map.of(
		"armorHead", "head", "armorBody", "body", "bipedWaist", "body",
		"armorRightArm", "right_arm", "armorLeftArm", "left_arm",
		"armorRightLeg", "right_leg", "armorLeftLeg", "left_leg",
		"armorRightBoot", "right_leg", "armorLeftBoot", "left_leg");
	private static final Map<String, String> NANO_SUIT_PIECES = Map.of(
		"Head", "head", "Body", "body", "RightArm", "right_arm", "LeftArm", "left_arm",
		"RightLeg", "right_leg", "LeftLeg", "left_leg");
	private static final Map<String, String> NANO_EYE_PIECES = Map.of("Head", "head");
	private static final Map<String, String> NANO_JETPACK_PIECES = Map.of("bone", "body");

	private final WornModel sanguine;
	private final WornModel medieval;
	private final WornModel wizard;
	private final WornModel nanoSuit;
	private final WornModel nanoEye;
	private final WornModel nanoJetpack;

	private final Identifier texSanguine = JaymosKingdoms.id("textures/entity/bb/tinkerer_sanguine.png");
	private final Identifier texLabCoat = JaymosKingdoms.id("textures/entity/bb/tinkerer_lab_coat.png");
	private final Identifier texMedieval = JaymosKingdoms.id("textures/entity/bb/frontier_templar.png");
	private final Identifier texWizard = JaymosKingdoms.id("textures/entity/bb/frontier_hedge.png");
	private final Identifier texNanoSuit = JaymosKingdoms.id("textures/entity/bb/tinkerer_nano_suit.png");
	private final Identifier texNanoEye = JaymosKingdoms.id("textures/entity/bb/tinkerer_nano_eye.png");
	private final Identifier texNanoJetpack = JaymosKingdoms.id("textures/entity/bb/tinkerer_nano_jetpack.png");

	private TinkererOutfit(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
		this.sanguine = new WornModel(ReverentLayer.skeleton(BbModel.load(JaymosKingdoms.MOD_ID, "tinkerer_sanguine"), HUMANOID_PIECES), this::getParentModel);
		this.medieval = new WornModel(ReverentLayer.skeleton(BbModel.load(JaymosKingdoms.MOD_ID, "frontier_templar"), HUMANOID_PIECES), this::getParentModel);
		this.wizard = new WornModel(ReverentLayer.skeleton(BbModel.load(JaymosKingdoms.MOD_ID, "frontier_hedge"), HUMANOID_PIECES), this::getParentModel);
		this.nanoSuit = new Poured(ReverentLayer.skeleton(BbModel.load(JaymosKingdoms.MOD_ID, "tinkerer_nano_suit"), NANO_SUIT_PIECES), this::getParentModel);
		this.nanoEye = new Poured(ReverentLayer.skeleton(BbModel.load(JaymosKingdoms.MOD_ID, "tinkerer_nano_eye"), NANO_EYE_PIECES), this::getParentModel);
		this.nanoJetpack = new Poured(ReverentLayer.skeleton(BbModel.load(JaymosKingdoms.MOD_ID, "tinkerer_nano_jetpack"), NANO_JETPACK_PIECES), this::getParentModel);
	}

	/** Puts this layer on every humanoid renderer but the player's, with MCA. */
	public static void register() {
		if (!McaCompat.LOADED) {
			return;
		}
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (!(renderer instanceof AvatarRenderer<?>) && renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static TinkererOutfit<?> create(LivingEntityRenderer<?, ?, ?> renderer) {
		return new TinkererOutfit((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: whether {@code entity} is a Tinkerer clone, and which outfit it wears. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		if (McaCompat.LOADED && Mca.tinkerer(entity)) {
			state.setData(KEY, Boolean.TRUE);
			state.setData(VARIANT, Math.floorMod(entity.getUUID().hashCode(), 5));
			state.setData(POUR, pour(entity, net.minecraft.client.Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(false)));
		} else {
			state.setData(KEY, null);
			state.setData(VARIANT, null);
			state.setData(POUR, null);
		}
	}

	/**
	 * How far his nano pieces have poured: on over his first half second in the world (only for a copy new to it, one that
	 * was about before you saw it is whole), back off over his dying. Violet motes stream off him while they pour.
	 */
	private static @org.jspecify.annotations.Nullable Float pour(LivingEntity entity, float partialTicks) {
		float on = entity.deathTime > 0 ? 1.0F - (entity.deathTime + partialTicks) / POUR_TICKS
			: fresh(entity) ? (entity.tickCount + partialTicks) / POUR_TICKS : 1.0F;
		if (on >= 1.0F) {
			return null;
		}
		float p = Math.max(0.0F, on);
		if (p > 0.0F && entity.level().getRandom().nextInt(3) == 0) {
			var random = entity.level().getRandom();
			entity.level().addParticle(com.jaymoskingdoms.Fx.mote(NANITE_LIGHT, 0.35F),
				entity.getX() + (random.nextDouble() - 0.5) * entity.getBbWidth(), entity.getY() + entity.getBbHeight() * (0.3 + random.nextDouble() * 0.6),
				entity.getZ() + (random.nextDouble() - 0.5) * entity.getBbWidth(), 0.0, 0.01, 0.0);
		}
		float q = 1.0F - p;
		return 1.0F - q * q * q;
	}

	/**
	 * A copy just made, not merely come into view: the client counts an entity's ticks from when it loads it, which near
	 * you (past your own first moments in the world, when everything loads) only happens as it arrives.
	 */
	private static boolean fresh(LivingEntity entity) {
		var me = net.minecraft.client.Minecraft.getInstance().player;
		return entity.tickCount < POUR_TICKS && me != null && me.tickCount > FRESH_AFTER && me.distanceToSqr(entity) < FRESH_NEAR * FRESH_NEAR;
	}

	/** A nano piece: its pieces grow out of his limbs as they pour (see {@link #POUR}). */
	private static final class Poured extends WornModel {
		Poured(net.minecraft.client.model.geom.ModelPart root, java.util.function.Supplier<HumanoidModel<?>> wearer) {
			super(root, wearer);
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			Float pour = state.getData(POUR);
			if (pour == null) {
				return;
			}
			float s = pour;
			for (net.minecraft.client.model.geom.ModelPart bone : new net.minecraft.client.model.geom.ModelPart[] {
				this.head, this.body, this.rightArm, this.leftArm, this.rightLeg, this.leftLeg}) {
				bone.getAllParts().forEach(part -> {
					if (part != bone) {
						part.xScale = s;
						part.yScale = s;
						part.zScale = s;
						part.visible = part.visible && s > 0.02F;
					}
				});
			}
		}
	}

	/** The part that names an MCA class, only touched with MCA. */
	private static final class Mca {
		static boolean tinkerer(LivingEntity entity) {
			return entity instanceof VillagerEntityMCA villager && !villager.isBaby() && villager.getClothes().startsWith(CLOTHES);
		}
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		if (state.getData(KEY) == null || state.isInvisible) {
			return;
		}
		Integer v = state.getData(VARIANT);
		int variant = v != null ? v : 0;
		switch (variant) {
			case 1 -> {
				// Option A: Lab-Tech white/gunmetal/cyan coat + Nano Eye Module
				draw(collector, this.sanguine, state, poseStack, this.texLabCoat, lightCoords);
				draw(collector, this.nanoEye, state, poseStack, this.texNanoEye, lightCoords);
			}
			case 2 -> {
				// Option B: Full Containment Nano Harness (Nano Suit + Eye Module + Jetpack)
				draw(collector, this.nanoSuit, state, poseStack, this.texNanoSuit, lightCoords);
				draw(collector, this.nanoEye, state, poseStack, this.texNanoEye, lightCoords);
				draw(collector, this.nanoJetpack, state, poseStack, this.texNanoJetpack, lightCoords);
			}
			case 3 -> {
				// Medieval disguise (non-recolor: knight/templar gear) + Nano Eye Module
				draw(collector, this.medieval, state, poseStack, this.texMedieval, lightCoords);
				draw(collector, this.nanoEye, state, poseStack, this.texNanoEye, lightCoords);
			}
			case 4 -> {
				// Wizard robes (non-recolor: hedge mage robes & hat for his long beard) + Nano Eye Module
				draw(collector, this.wizard, state, poseStack, this.texWizard, lightCoords);
				draw(collector, this.nanoEye, state, poseStack, this.texNanoEye, lightCoords);
			}
			default -> {
				// Classic dark travelling sanguine coat + Nano Eye Module
				draw(collector, this.sanguine, state, poseStack, this.texSanguine, lightCoords);
				draw(collector, this.nanoEye, state, poseStack, this.texNanoEye, lightCoords);
			}
		}
	}

	private static <S extends HumanoidRenderState> void draw(SubmitNodeCollector collector, WornModel model, S state,
		PoseStack poseStack, Identifier texture, int lightCoords) {
		collector.submitModel(model, state, poseStack, RenderTypes.armorCutoutNoCull(texture), lightCoords,
			OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
	}
}
