package com.jaymospowers.client.hats;

import com.jaymospowers.client.baubles.TradeHatLayer;
import com.jaymospowers.client.baubles.WornLooks;
import com.jaymospowers.core.hats.Hats;
import com.jaymospowers.core.hats.HatPickup;
import com.jaymospowers.core.hats.LooseHat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * A hat that's come off ({@link LooseHat}), drawn exactly as it's worn: an unseen body wearing nothing but the hat, turned about the
 * hat's own middle, so whatever draws it on a head (armour, an item model, a bauble's look, a trade hat's) draws it here. Flipping
 * through the air, rolling on its brim, lying on its brim or its crown, or in the hand of whoever is putting it on
 * ({@link HatPickupPose#hatAt}).
 */
public final class LooseHatRenderer extends EntityRenderer<LooseHat, LooseHatRenderer.State> {
	// ===== the knobs (blocks) =======================================================================================
	/** How high the middle of a hat is over the wearer's feet, and of a helmet. */
	static final float HAT_MIDDLE = 1.87F, HELMET_MIDDLE = 1.64F;
	/** From its middle to its brim or crown, and out to the brim's edge: what it lies and rolls on. */
	static final float HAT_DEEP = 0.13F, HAT_WIDE = 0.4F, HELMET_DEEP = 0.27F, HELMET_WIDE = 0.27F;
	// ================================================================================================================

	/** On the unseen body a loose hat is drawn on. */
	static final RenderStateDataKey<Boolean> LOOSE = RenderStateDataKey.create(() -> "jaymospowers:loose_hat");

	/** Whether what {@code state} wears is hidden with it: it's invisible, and not a loose hat's stand-in. */
	public static boolean unseen(EntityRenderState state) {
		return state.isInvisible && state.getData(LOOSE) == null;
	}

	public static final class State extends EntityRenderState {
		final AvatarRenderState body = new AvatarRenderState();
		boolean empty;
		float turn, flip, middle, deep, wide;
		/** In a hand: where its middle is from this entity's own place, and the tilt of it (degrees). */
		@Nullable Vector3f held;
		float tilt;
	}

	public LooseHatRenderer(EntityRendererProvider.Context context) {
		super(context);
		this.shadowRadius = 0.25F;
		this.shadowStrength = 0.6F;
	}

	@Override
	public State createRenderState() {
		return new State();
	}

	@Override
	protected AABB getBoundingBoxForCulling(LooseHat entity, float partialTicks) {
		AABB box = super.getBoundingBoxForCulling(entity, partialTicks);
		return entity.taker() == 0 ? box.inflate(0.3) : box.inflate(2.5);
	}

	@Override
	public void extractRenderState(LooseHat entity, State state, float partialTicks) {
		super.extractRenderState(entity, state, partialTicks);
		ItemStack stack = entity.stack();
		state.empty = stack.isEmpty();
		if (state.empty) {
			return;
		}
		boolean hat = stack.is(Hats.HATS);
		state.middle = hat ? HAT_MIDDLE : HELMET_MIDDLE;
		state.deep = hat ? HAT_DEEP : HELMET_DEEP;
		state.wide = hat ? HAT_WIDE : HELMET_WIDE;
		state.turn = entity.getYRot() + Mth.lerp(partialTicks, entity.turnO, entity.turn);
		state.flip = Mth.lerp(partialTicks, entity.flipO, entity.flip);
		dress(entity, stack, state);
		state.held = null;
		if (entity.level().getEntity(entity.taker()) instanceof LivingEntity who) {
			HatPickup.Pickup pickup = HatPickup.at(who);
			if (pickup != null) {
				float age = entity.level().getGameTime() + partialTicks - pickup.start();
				float yaw = Mth.rotLerp(partialTicks, who.yBodyRotO, who.yBodyRot) * Mth.DEG_TO_RAD;
				Vec3 body = who.getPosition(partialTicks);
				Vector3f at = HatPickupPose.hatAt(age, who.getBbHeight() / 1.8F);
				// out of the body's own space (x to its left, z ahead)
				double wx = body.x + Mth.cos(yaw) * at.x - Mth.sin(yaw) * at.z, wz = body.z + Mth.sin(yaw) * at.x + Mth.cos(yaw) * at.z;
				Vector3f held = new Vector3f((float) (wx - state.x), (float) (body.y + at.y - state.y), (float) (wz - state.z));
				// (from where it lies into the hand, as the hand comes down to it)
				float taken = HatPickupPose.ease(age, HatPickup.DOWN - 3.0F, HatPickup.LIFT);
				state.held = new Vector3f(0.0F, rest(state, state.flip), 0.0F).lerp(held, taken);
				state.turn = Mth.rotLerp(taken, state.turn, yaw * Mth.RAD_TO_DEG);
				state.flip = Mth.rotLerp(taken, state.flip, HatPickupPose.tiltAt(age));
			}
		}
	}

	/** The unseen body, wearing {@code stack} the way it goes on. */
	private static void dress(LooseHat entity, ItemStack stack, State state) {
		AvatarRenderState body = state.body;
		body.entityType = EntityTypes.PLAYER;
		body.id = entity.getId();
		body.isInvisible = true;
		body.isInvisibleToPlayer = true;
		body.setData(LOOSE, true);
		body.ageInTicks = state.ageInTicks;
		body.lightCoords = state.lightCoords;
		body.outlineColor = state.outlineColor;
		body.bodyRot = 0.0F;
		body.showCape = false;
		body.headItem.clear();
		body.headEquipment = ItemStack.EMPTY;
		if (entity.getHatSlot() == EquipmentSlot.HEAD) {
			body.headEquipment = stack;
			if (!HumanoidArmorLayer.shouldRender(stack, EquipmentSlot.HEAD)) {
				Minecraft.getInstance().getItemModelResolver().updateForTopItem(body.headItem, stack, ItemDisplayContext.HEAD, entity.level(), null, 0);
			}
			TradeHatLayer.loose(ItemStack.EMPTY, body);
			body.setData(WornLooks.WORN, null);
		} else {
			TradeHatLayer.loose(stack, body);
			WornLooks.loose(BuiltInRegistries.ITEM.getKey(stack.getItem()), body);
		}
	}

	/** How high its middle is off the ground, flipped {@code flip} degrees over. */
	private static float rest(State state, float flip) {
		float a = flip * Mth.DEG_TO_RAD;
		return Mth.abs(Mth.cos(a)) * state.deep + Mth.abs(Mth.sin(a)) * state.wide;
	}

	@Override
	public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera) {
		super.submit(state, poseStack, collector, camera);
		if (state.empty) {
			return;
		}
		AvatarRenderer<?> renderer = Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(state.body);
		poseStack.pushPose();
		if (state.held != null) {
			poseStack.translate(state.held.x, state.held.y, state.held.z);
		} else {
			poseStack.translate(0.0F, rest(state, state.flip), 0.0F);
		}
		poseStack.rotate(Axis.YP.rotationDegrees(-state.turn));
		poseStack.rotate(Axis.XP.rotationDegrees(state.flip));
		poseStack.translate(0.0F, -state.middle, 0.0F);
		renderer.submit(state.body, poseStack, collector, camera);
		poseStack.popPose();
	}
}
