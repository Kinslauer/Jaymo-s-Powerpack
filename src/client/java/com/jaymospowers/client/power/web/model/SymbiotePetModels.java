package com.jaymospowers.client.power.web.model;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.web.WebInhabit;
import com.jaymospowers.power.web.WebSymbiotePets;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.feline.Cat;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;

/**
 * Renders the ported Blockbench symbiote pet models ({@code symbiote_doggo}, {@code symbiote_cat},
 * {@code symbiote_parrot}) over symbiote-bonded or inhabited Wolves, Cats, and Parrots.
 */
public final class SymbiotePetModels {
	public enum Kind {
		DOG("symbiote_models/pets/symbiote_doggo.bbmodel", "textures/entity/symbiote_models/pets/symbiote_doggo.png", 0.68F, 4.5F),
		CAT("symbiote_models/pets/symbiote_cat.bbmodel", "textures/entity/symbiote_models/pets/symbiote_cat.png", 1.0F, 0.0F),
		PARROT("symbiote_models/pets/symbiote_parrot.bbmodel", "textures/entity/symbiote_models/pets/symbiote_parrot.png", 1.0F, 0.0F);

		final Identifier model;
		final Identifier texture;
		final float scale;
		final float footOffsetPx;

		Kind(String model, String texture, float scale, float footOffsetPx) {
			this.model = Identifier.fromNamespaceAndPath(JaymosPowers.MOD_ID, model);
			this.texture = Identifier.fromNamespaceAndPath(JaymosPowers.MOD_ID, texture);
			this.scale = scale;
			this.footOffsetPx = footOffsetPx;
		}
	}

	public static final RenderStateDataKey<Kind> KEY = RenderStateDataKey.create(() -> "jaymospowers:web_symbiote_pet_kind");

	private SymbiotePetModels() {
	}

	/** Extracts symbiote pet model kind from any Wolf, Cat, or Parrot that is bonded or symbiote-inhabited. */
	public static void extract(Entity entity, EntityRenderState state) {
		Kind kind = entity instanceof Wolf ? Kind.DOG
			: entity instanceof Cat ? Kind.CAT
			: entity instanceof Parrot ? Kind.PARROT
			: null;
		if (kind != null && (entity.hasAttached(WebSymbiotePets.PET) || WebInhabit.isHost(entity))) {
			state.setData(KEY, kind);
		} else {
			state.setData(KEY, null);
		}
	}

	/** Submits the ported symbiote pet Blockbench model onto the pet's render pose, returning {@code true} if drawn. */
	public static boolean submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, LivingEntityRenderState state) {
		Kind kind = state.getData(KEY);
		if (kind == null || state.isInvisible) {
			return false;
		}
		SymbioteBbModel model = SymbioteBbModel.load(kind.model);
		if (model == null) {
			return false;
		}
		SymbioteBbModel.Animation anim;
		if (state.walkAnimationSpeed > 0.65F) {
			anim = model.findAnimation("Run", "Walk", "Idle", "animation");
		} else if (state.walkAnimationSpeed > 0.08F) {
			anim = model.findAnimation("Walk", "Idle", "animation");
		} else {
			anim = model.findAnimation("Idle", "How it should look normally", "animation");
		}
		poseStack.pushPose();
		if (kind.footOffsetPx != 0.0F) {
			poseStack.translate(0.0D, kind.footOffsetPx * kind.scale / 16.0D, 0.0D);
		}
		model.submitAnimated(poseStack, collector, RenderTypes.entityCutout(kind.texture), lightCoords,
			anim, state.ageInTicks / 20.0D, state.yRot, state.xRot, kind.scale, false);
		poseStack.popPose();
		return true;
	}
}
