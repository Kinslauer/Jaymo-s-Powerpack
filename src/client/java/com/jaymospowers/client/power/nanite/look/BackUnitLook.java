package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.client.power.nanite.NanoLook;
import com.jaymospowers.core.HiddenArmor;
import com.jaymospowers.power.nanite.form.BackLegs;
import com.jaymospowers.power.nanite.form.NanoAttachments;
import com.jaymospowers.power.nanite.form.NanoForm;
import com.jaymospowers.power.nanite.form.NanoState;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * The swarm's back unit (Andy's nanite suit pick a3): a small gunmetal block between your shoulders with an amethyst seam
 * down its middle, there while the suit (or a piece of it) is on, or the back legs are out, or you're in another form. The
 * suit spreads out from it as it goes on ({@code SuitRenderer}'s ripple starts at its middle), and the legs pour
 * from it. In the suit's colours; the seam in its light colour, dimmed as the swarm's energy runs low.
 * <p>Not drawn over a Reactor Implant or an Octo Core, which have a back unit of their own (RigOctoClient).
 */
public final class BackUnitLook {
	private BackUnitLook() {
	}

	/** Where the ripple starts (body bone pixels): the unit's middle, on the back between the shoulders. */
	public static final float RIPPLE_X = 0.0F, RIPPLE_Y = 3.5F, RIPPLE_Z = 2.5F;
	/** How far (pixels) it stands out over a chestplate. */
	private static final float OVER_ARMOUR = 1.05F;
	static final Identifier TEXTURE = JaymosPowers.id("textures/entity/nanite/back_unit.png");
	static final Identifier SEAM = JaymosPowers.id("textures/entity/nanite/back_unit_seam.png");

	private static @Nullable ModelPart unit;

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> avatar) {
				helper.register(new Layer(avatar));
			}
		});
	}

	private static ModelPart unit() {
		if (unit == null) {
			final MeshDefinition mesh = new MeshDefinition();
			// a block five pixels wide and tall, a pixel deep on the back, with a lip at the top where the legs pour out
			mesh.getRoot().addOrReplaceChild("unit", CubeListBuilder.create()
				.texOffs(0, 0).addBox(-2.5F, 1.0F, 2.0F, 5.0F, 5.0F, 1.0F, new CubeDeformation(0.0F))
				.texOffs(0, 8).addBox(-1.5F, 0.5F, 2.0F, 3.0F, 1.0F, 1.5F, new CubeDeformation(0.0F)), PartPose.ZERO);
			unit = LayerDefinition.create(mesh, 16, 16).bakeRoot().getChild("unit");
		}
		return unit;
	}

	/** Whether {@code player} shows the unit now. */
	public static boolean shows(final Player player) {
		final NanoState state = NanoAttachments.get(player);
		if (!state.absorbed() || player.isInvisible() || player.isSpectator() || !NanoLook.drawsCubes(player)) {
			return false;
		}
		if (com.jaymospowers.rig.RigImplant.in(player) || com.jaymospowers.rig.RigOcto.wears(player)
			|| com.jaymospowers.power.nanite.wild.WildNanites.wild(player)) {
			// (wild nanites have no back unit: their suit pours from where they went in, WildSuitLook)
			return false;
		}
		return state.form() != NanoForm.HUMAN || BackLegs.four(player) || SuitLook.update(player).any();
	}

	static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		Layer(final RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
		}

		@Override
		public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final AvatarRenderState state,
			final float yRot, final float xRot) {
			final Minecraft minecraft = Minecraft.getInstance();
			if (state.isInvisible || minecraft.level == null) {
				return;
			}
			final Entity entity = minecraft.level.getEntity(state.id);
			if (!(entity instanceof Player player) || !shows(player)) {
				return;
			}
			final int colors = SuitColors.of(player);
			final int plates = SuitColors.platePaint(colors, com.jaymospowers.power.nanite.form.Looks.style(com.jaymospowers.power.nanite.form.Looks.of(player)));
			final int lights = SuitColors.lightPaint(colors, com.jaymospowers.power.nanite.form.Looks.style(com.jaymospowers.power.nanite.form.Looks.of(player)));
			final float energy = Math.max(0.35F, NanoLook.energy(player));
			final boolean over = !player.getItemBySlot(EquipmentSlot.CHEST).isEmpty() && !HiddenArmor.hidden(player, EquipmentSlot.CHEST);
			final ModelPart part = unit();
			part.z = over ? OVER_ARMOUR : 0.0F;
			poseStack.pushPose();
			this.getParentModel().body.translateAndRotate(poseStack);
			collector.submitModelPart(part, poseStack, RenderTypes.entityCutout(TEXTURE), light, OverlayTexture.NO_OVERLAY, null, 0xFF000000 | plates);
			collector.submitModelPart(part, poseStack, RenderTypes.eyes(SEAM), light, OverlayTexture.NO_OVERLAY, null, 0xFF000000 | dim(lights, energy));
			poseStack.popPose();
		}
	}

	private static int dim(final int rgb, final float by) {
		final int r = (int) (((rgb >> 16) & 0xFF) * by), g = (int) (((rgb >> 8) & 0xFF) * by), b = (int) ((rgb & 0xFF) * by);
		return r << 16 | g << 8 | b;
	}
}
