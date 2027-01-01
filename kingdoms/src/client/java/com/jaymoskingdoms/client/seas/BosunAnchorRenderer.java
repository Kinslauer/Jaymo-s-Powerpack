package com.jaymoskingdoms.client.seas;

import com.jaymoskingdoms.client.ShackleTether;
import com.jaymoskingdoms.seas.BosunAnchor;
import com.jaymoskingdoms.seas.BosunAnchorThrown;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The {@link BosunAnchorThrown anchor} out on its chain: its crown where it is, its shank back along the chain to the thrower's fist. */
public final class BosunAnchorRenderer extends EntityRenderer<BosunAnchorThrown, BosunAnchorRenderer.State> {
	/** As big as it's held; how far over the model's middle its crown is, and how far under it the ring (blocks of the model). */
	private static final float SIZE = 0.85F, CROWN = 1.05F, RING = 1.45F;
	/** A link's width (blocks), and how much the slack chain sags for each block of it. */
	private static final double LINK = 0.17, SAG = 0.06;

	public static final class State extends EntityRenderState {
		final ItemStackRenderState item = new ItemStackRenderState();
		float yRot, xRot, size;
		Vec3 @Nullable [] chain;
	}

	private final ItemModelResolver models;
	private @Nullable ItemStack stack;

	private BosunAnchorRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.models = context.getItemModelResolver();
	}

	public static void register() {
		EntityRenderers.register(BosunAnchor.THROWN, BosunAnchorRenderer::new);
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	/** Where {@code who}'s fist is: under the eye in their own first person, else out at their right side. */
	private static Vec3 fist(LivingEntity who, float partialTicks) {
		Minecraft minecraft = Minecraft.getInstance();
		if (who == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			Vec3 look = who.getViewVector(partialTicks);
			Vec3 side = look.cross(new Vec3(0.0, 1.0, 0.0)).normalize();
			return who.getEyePosition(partialTicks).add(look.scale(0.5)).add(side.scale(0.32)).add(0.0, -0.32, 0.0);
		}
		float body = Mth.rotLerp(partialTicks, who.yBodyRotO, who.yBodyRot) * Mth.DEG_TO_RAD;
		double out = 0.38 * who.getScale(), ahead = 0.45 * who.getScale();
		return who.getPosition(partialTicks).add(-Math.cos(body) * out - Math.sin(body) * ahead, who.getBbHeight() * 0.62, -Math.sin(body) * out + Math.cos(body) * ahead);
	}

	@Override
	public void extractRenderState(BosunAnchorThrown anchor, State state, float partialTicks) {
		super.extractRenderState(anchor, state, partialTicks);
		if (this.stack == null) {
			this.stack = new ItemStack(BosunAnchor.ITEM);
		}
		this.models.updateForNonLiving(state.item, this.stack, ItemDisplayContext.NONE, anchor);
		Vec3 here = new Vec3(state.x, state.y, state.z);
		state.chain = null;
		state.size = SIZE;
		Vec3 away = anchor.getDeltaMovement();
		if (anchor.getOwner() instanceof LivingEntity who) {
			Vec3 fist = fist(who, partialTicks);
			away = here.subtract(fist);
			state.size = SIZE * who.getScale();
			double free = away.length() - (CROWN + RING) * state.size;
			if (free > 0.2) {
				Vec3 end = fist.subtract(here), ring = end.normalize().scale((CROWN + RING) * state.size);
				int links = Mth.clamp((int)Math.ceil(free / (LINK * 1.5)), 2, 96);
				Vec3[] chain = new Vec3[links + 1];
				for (int i = 0; i <= links; i++) {
					double t = i / (double)links;
					chain[i] = end.lerp(ring, t).add(0.0, -4.0 * t * (1.0 - t) * SAG * free, 0.0);
				}
				state.chain = chain;
			}
		}
		if (away.lengthSqr() > 1.0E-6) {
			state.yRot = (float)(Mth.atan2(away.x, away.z) * Mth.RAD_TO_DEG);
			state.xRot = (float)(Mth.atan2(away.y, away.horizontalDistance()) * Mth.RAD_TO_DEG);
		}
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		poseStack.pushPose();
		poseStack.rotateDegrees(Axis.YP, state.yRot + 180.0F);
		poseStack.rotateDegrees(Axis.XP, state.xRot);
		// (the model stands with its crown up: laid down with it foremost)
		poseStack.rotateDegrees(Axis.XP, -90.0F);
		poseStack.scale(state.size, state.size, state.size);
		poseStack.translate(0.0F, -CROWN, 0.0F);
		state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, state.outlineColor);
		poseStack.popPose();
		Vec3[] chain = state.chain;
		if (chain != null) {
			ShackleTether.submitChain(poseStack, collector, chain, LINK, state.lightCoords);
		}
		super.submit(state, poseStack, collector, camera);
	}

	/** Its chain reaches far past it: drawn whenever either end is in view. */
	@Override
	protected AABB getBoundingBoxForCulling(BosunAnchorThrown anchor, float partialTicks) {
		AABB box = super.getBoundingBoxForCulling(anchor, partialTicks).inflate(2.5);
		return anchor.getOwner() == null ? box : box.minmax(anchor.getOwner().getBoundingBox());
	}
}
