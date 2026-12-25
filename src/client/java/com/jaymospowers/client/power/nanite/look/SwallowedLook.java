package com.jaymospowers.client.power.nanite.look;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.ArrayList;
import java.util.List;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.monster.slime.SlimeModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.SlimeRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * What a nanite slime has swallowed (see mob.NaniteMobTricks), stuck in its jelly where you can see it: round its
 * middle, between its core and its skin, spread across whichever side you're looking at, swaying and bobbing a little.
 * So you know which slime has your things.
 */
public final class SwallowedLook extends RenderLayer<SlimeRenderState, SlimeModel> {
	/** Where the jelly is, in the model's own units (a size-1 slime's skin is 8 pixels across, its core 6, its middle 20 down). */
	private static final float MIDDLE_Y = 20.0F / 16.0F;
	private static final float DEPTH = 3.5F / 16.0F;
	/** A block (or anything else that isn't flat) is drawn smaller, and a little deeper in, so it stays inside the skin. */
	private static final float SOLID = 0.6F;
	private static final float SOLID_DEPTH = 3.2F / 16.0F;
	/** How big each thing is drawn (its longest side), and how far up or down from the middle they sit. */
	private static final float SIZE = 2.6F / 16.0F;
	private static final float LEVELS = 1.5F / 16.0F;
	/** How far round they spread across the side you're looking at (each way from straight at you), and a little step in depth between neighbours. */
	private static final float SPREAD = (float) Math.toRadians(40.0);
	private static final float STEP = 0.15F / 16.0F;
	/** Up to this many are drawn full size; more, and they're all drawn a little smaller, so they still fit. */
	private static final int ROOMY = 4;
	/** A quarter turn (a face of the slime each way round), how far the skin is from the middle, and how far in from it things are kept. */
	private static final float QUARTER = (float) (Math.PI / 2.0);
	private static final float SKIN = 4.0F / 16.0F;
	private static final float MARGIN = 0.25F / 16.0F;
	/** A tiny step in depth for each thing, so no two ever sit at exactly the same depth. */
	private static final float TIE = 0.01F / 16.0F;

	public SwallowedLook(final RenderLayerParent<SlimeRenderState, SlimeModel> parent) {
		super(parent);
	}

	/** The things to draw for this slime, read the way the game reads things lying on the ground. */
	public static List<ItemStackRenderState> drawn(final Entity slime, final List<ItemStack> swallowed) {
		final Minecraft minecraft = Minecraft.getInstance();
		final List<ItemStackRenderState> out = new ArrayList<>(swallowed.size());
		for (int i = 0; i < swallowed.size(); i++) {
			final ItemStackRenderState drawn = new ItemStackRenderState();
			minecraft.getItemModelResolver().updateForTopItem(drawn, swallowed.get(i), ItemDisplayContext.GROUND, slime.level(), null, slime.getId() * 31 + i);
			out.add(drawn);
		}
		return out;
	}

	@Override
	public void submit(final PoseStack poseStack, final SubmitNodeCollector collector, final int light, final SlimeRenderState state, final float yRot,
		final float xRot) {
		final List<ItemStackRenderState> items = ((FabricRenderState) state).getData(CloudRegistry.SWALLOWED);
		if (items == null || items.isEmpty() || state.isInvisible) {
			return;
		}
		final int count = items.size();
		// where you are, round the slime's middle (as seen from it: everything is drawn from where the eye is)
		poseStack.pushPose();
		poseStack.translate(0.0F, MIDDLE_Y, 0.0F);
		final Vector3f eye = new Matrix4f(poseStack.last().pose()).invert().transformPosition(new Vector3f());
		poseStack.popPose();
		final float toward = (float) Math.atan2(eye.x(), eye.z());
		final float fit = count <= ROOMY ? 1.0F : (float) Math.sqrt((double) ROOMY / count);
		for (int i = 0; i < count; i++) {
			final ItemStackRenderState item = items.get(i);
			if (item.isEmpty()) {
				continue;
			}
			// spread across the side you're looking at, so they're all on show whichever way you look (round the far side the
			// slime's core would hide them), swaying a little: each lies flat on the face of the slime nearest where it would
			// like to be, in the jelly between its core and its skin, kept in from the corners so it doesn't poke out, facing
			// out at you; each a little in front of the one before, so where they overlap they don't flicker
			final AABB box = item.getModelBoundingBox();
			final double longest = Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize()));
			final boolean solid = Math.min(box.getXsize(), Math.min(box.getYsize(), box.getZsize())) > longest * 0.5;
			final float size = SIZE * (solid ? SOLID : 1.0F) * fit;
			final float scale = longest > 1.0E-4 ? (float) (size / longest) : size;
			final float across = count == 1 ? 0.0F : (i / (float) (count - 1) - 0.5F) * 2.0F * SPREAD;
			final float ideal = toward + across + (float) Math.sin(state.ageInTicks * 0.02F + i * 1.3F) * 0.06F;
			final float normal = Math.round(ideal / QUARTER) * QUARTER;
			final float depth = solid ? SOLID_DEPTH - i * TIE : DEPTH + ((i % 3) - 1) * STEP + i * TIE;
			final float room = SKIN - size / 2.0F - MARGIN;
			final float along = Math.max(-room, Math.min(room, depth * (float) Math.tan(ideal - normal)));
			final float up = (count == 1 ? 0.0F : ((i % 3) - 1) * LEVELS * fit) + (float) Math.sin(state.ageInTicks * 0.05F + i * 1.7F) * 0.3F / 16.0F;
			poseStack.pushPose();
			poseStack.translate(0.0F, MIDDLE_Y + up, 0.0F);
			poseStack.rotate(Axis.YP.rotation(normal));
			poseStack.translate(along, 0.0F, depth);
			// (and since the model is drawn upside down, the right way up)
			poseStack.rotate(Axis.ZP.rotationDegrees(180.0F));
			poseStack.rotate(Axis.YP.rotationDegrees((float) Math.sin(state.ageInTicks * 0.03F + i) * 12.0F));
			poseStack.scale(scale, scale, scale);
			poseStack.translate(-box.getCenter().x, -box.getCenter().y, -box.getCenter().z);
			item.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
			poseStack.popPose();
		}
	}
}
