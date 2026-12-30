package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.PatrolUniforms;
import com.jaymoskingdoms.client.bb.BbModel;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.VillagerLike;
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
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The raised pieces of the Patrol's uniforms ({@link PatrolUniforms}), over anyone whose clothes are one: plate, belts and
 * pouches, forearm and shin guards, the tabard and the coat's skirts (which give way to the legs), a cape if a uniform has one, and the
 * light in the cracks of the dark plate. Each rank's is a model of its own (kingdoms/tools/gen_patrol_uniforms.py). Real armour
 * worn in a piece's place takes that piece off; wings on the back take only the cape.
 */
public final class PatrolUniformLayer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
	/** The uniform on this one: its rank, its colour, and whether they are a player (who may be drawn in a skin of their own instead). */
	private record Look(int rank, int colour, boolean player) {
	}

	private static final RenderStateDataKey<Look> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:patrol_uniform");
	/** How much the cloth gives with the legs, and the cape's rest, its lift at a run and its sway (radians). */
	private static final float HEM = 0.7F, REST = 0.06F, LIFT = 0.75F, SWAY = 0.05F;
	private static final int COMMANDER = 4;
	private static final Map<String, String> PIECES = Map.of("chest", "body", "waist", "body", "right_arm", "right_arm", "left_arm", "left_arm",
		"right_leg", "right_leg", "left_leg", "left_leg", "right_boot", "right_leg", "left_boot", "left_leg");

	private static @Nullable List<BbModel> models;

	private final List<Uniform> uniforms;

	private PatrolUniformLayer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
		super(renderer);
		if (models == null) {
			models = PatrolUniforms.RANKS.stream().map(rank -> BbModel.load(JaymosKingdoms.MOD_ID, "patrol_" + rank)).toList();
		}
		this.uniforms = models.stream().map(model -> new Uniform(ReverentLayer.skeleton(model, PIECES), this::getParentModel)).toList();
	}

	/** Puts this layer on every humanoid renderer, with MCA. */
	static void register() {
		if (!McaCompat.LOADED) {
			return;
		}
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(create(renderer));
			}
		});
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static PatrolUniformLayer<?> create(LivingEntityRenderer<?, ?, ?> renderer) {
		return new PatrolUniformLayer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: the uniform {@code entity} has on, if it is one. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		String clothes = McaCompat.LOADED && !entity.isBaby() ? Mca.clothes(entity) : null;
		int rank = clothes == null ? -1 : PatrolUniforms.rank(clothes);
		state.setData(LOOK, rank < 0 ? null : new Look(rank, PatrolUniforms.colour(clothes), entity instanceof Player));
	}

	/** The part that names MCA's classes, only touched with MCA. */
	private static final class Mca {
		/** What {@code entity} wears of MCA's: a villager's clothes, or a player's. */
		static @Nullable String clothes(LivingEntity entity) {
			if (entity instanceof VillagerEntityMCA villager) {
				return villager.getClothes();
			}
			return entity instanceof Player
				? net.conczin.mca.MCAClient.getPlayerData(entity.getUUID()).map(VillagerLike::getClothes).orElse(null) : null;
		}
	}

	private static Identifier texture(String name) {
		return JaymosKingdoms.id("textures/entity/bb/patrol_" + name + ".png");
	}

	private static final List<List<Identifier>> TEXTURES = PatrolUniforms.RANKS.stream()
		.map(rank -> rank.equals("rookie") ? List.of(texture("rookie_0"), texture("rookie_1"), texture("rookie_2"), texture("rookie_3")) : List.of(texture(rank))).toList();
	private static final Identifier LIT = texture("commander_lit");

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
		Look look = state.getData(LOOK);
		if (look == null || state.isInvisible || look.player() && !McaLookModels.villagerBody(state)) {
			return;
		}
		Uniform uniform = this.uniforms.get(look.rank());
		List<Identifier> colours = TEXTURES.get(look.rank());
		collector.submitModel(uniform, state, poseStack, RenderTypes.armorCutoutNoCull(colours.get(Math.min(look.colour(), colours.size() - 1))), lightCoords,
			OverlayTexture.NO_OVERLAY, -1, null, state.outlineColor);
		if (look.rank() == COMMANDER) {
			collector.order(1).submitModel(uniform, state, poseStack, RenderTypes.eyes(LIT), lightCoords, OverlayTexture.NO_OVERLAY, -1, null, 0);
		}
	}

	/** One rank's pieces, hung on the wearer's own body, arms and legs. */
	private static final class Uniform extends WornModel {
		private final @Nullable ModelPart chest, cape, waist, front, back, rightGuard, leftGuard, rightKnee, leftKnee, rightBoot, leftBoot;

		Uniform(ModelPart root, Supplier<HumanoidModel<?>> wearer) {
			super(root, wearer);
			this.chest = child(this.body, "chest");
			this.cape = child(this.chest, "cape");
			this.waist = child(this.body, "waist");
			this.front = child(this.waist, "front");
			this.back = child(this.waist, "back");
			this.rightGuard = child(this.rightArm, "right_arm");
			this.leftGuard = child(this.leftArm, "left_arm");
			this.rightKnee = child(this.rightLeg, "right_leg");
			this.leftKnee = child(this.leftLeg, "left_leg");
			this.rightBoot = child(this.rightLeg, "right_boot");
			this.leftBoot = child(this.leftLeg, "left_boot");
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

		private static void swing(@Nullable ModelPart cloth, float by) {
			if (cloth != null) {
				cloth.xRot += by;
			}
		}

		/** Whether {@code stack} covers what is under it: armour, not a pair of wings. */
		private static boolean covers(ItemStack stack) {
			return !stack.isEmpty() && !stack.has(DataComponents.GLIDER);
		}

		@Override
		public void setupAnim(HumanoidRenderState state) {
			super.setupAnim(state);
			boolean plated = covers(state.chestEquipment);
			show(!plated, this.chest, this.rightGuard, this.leftGuard);
			show(state.chestEquipment.isEmpty(), this.cape);
			show(!covers(state.legsEquipment), this.waist, this.rightKnee, this.leftKnee);
			show(!covers(state.feetEquipment), this.rightBoot, this.leftBoot);
			if (this.chest != null && !plated) {
				// (stood out over a woman's chest, as the harness is)
				int cut = McaHarnessFit.chestCut(state);
				if (cut > 0) {
					this.chest.zScale *= 1.0F + cut * 0.05F;
				}
			}
			// the cloth hangs straight down whatever the body does, and gives way to the leg that swings out, ahead or behind
			float lean = Mth.clamp(this.body.xRot, 0.0F, 0.6F);
			swing(this.front, Math.min(0.0F, Math.min(this.rightLeg.xRot, this.leftLeg.xRot)) * HEM - lean);
			swing(this.back, Math.max(0.0F, Math.max(this.rightLeg.xRot, this.leftLeg.xRot)) * HEM - lean);
			float going = Math.min(1.0F, state.walkAnimationSpeed);
			swing(this.cape, REST + going * LIFT + Mth.sin(state.ageInTicks * 0.09F) * SWAY - lean * 0.5F);
		}
	}
}
