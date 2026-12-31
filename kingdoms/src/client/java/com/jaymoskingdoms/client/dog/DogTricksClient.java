package com.jaymoskingdoms.client.dog;

import com.jaymoskingdoms.world.animals.DogTricks;
import com.jaymoskingdoms.world.animals.Hounds;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.mixin.tweaks.WolfModelAccessor;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.animal.wolf.WolfModel;
import net.minecraft.client.renderer.entity.WolfRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.entity.state.WolfRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * The dog on the client ({@link DogTricks}, {@link Hounds}): the ] wheel's Dog slot and its whistle wheel, the tricks
 * drawn (sat up begging, rolled over, on its side playing dead, a backflip; a botched try wobbles), its looks and what it
 * carries in its mouth ({@link DogLooks}).
 */
public final class DogTricksClient {
	/** This frame's trick: {trick, ticks into it, botched (0 or 1), its length}. */
	static final RenderStateDataKey<float[]> TRICK = RenderStateDataKey.create(() -> "jaymoskingdoms:dog_trick");
	/** The dog's look bits ({@link Hounds#SCARRED}, {@link Hounds#BRIGHT}), and what it carries. */
	static final RenderStateDataKey<Integer> LOOK = RenderStateDataKey.create(() -> "jaymoskingdoms:dog_look");
	static final RenderStateDataKey<ItemStack> CARRIED = RenderStateDataKey.create(() -> "jaymoskingdoms:dog_carried");
	/** How far away your dog can be for the wheel (blocks). */
	static final double NEAR = 24.0;

	private DogTricksClient() {
	}

	public static void register() {
		FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:dog_wheel_known", (Predicate<Player>)p -> nearest(p) != null);
		FabricLoader.getInstance().getObjectShare().put("jaymoskingdoms:dog_wheel_open",
			(Runnable)() -> Minecraft.getInstance().gui.setScreen(new DogWheelScreen(Minecraft.getInstance().player == null ? null : nearest(Minecraft.getInstance().player))));
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((type, renderer, helper, context) -> {
			if (renderer instanceof WolfRenderer wolves) {
				helper.register(new DogLooks(wolves));
			}
		});
		JaymosKingdoms.LOGGER.debug("dog tricks client ready");
	}

	/** {@code player}'s nearest grown dog. */
	static @Nullable Wolf nearest(Player player) {
		Wolf best = null;
		double bestD = NEAR * NEAR;
		for (Wolf w : player.level().getEntitiesOfClass(Wolf.class, player.getBoundingBox().inflate(NEAR), w -> w.isAlive() && w.isOwnedBy(player) && !w.isBaby())) {
			double d = w.distanceToSqr(player);
			if (d < bestD) {
				best = w;
				bestD = d;
			}
		}
		return best;
	}

	public static void extract(Wolf wolf, WolfRenderState state, float partialTicks) {
		Long v = wolf.getAttached(DogTricks.DOING);
		DogTricks.Trick t = DogTricks.doing(wolf);
		if (v == null || t == null) {
			state.setData(TRICK, null);
		} else {
			float age = wolf.level().getGameTime() - (v >> 4) + partialTicks;
			boolean botched = DogTricks.botched(v);
			state.setData(TRICK, new float[] {t.ordinal(), age, botched ? 1.0F : 0.0F, t.ticks});
			if (!botched && (t == DogTricks.Trick.SIT || t == DogTricks.Trick.BEG)) {
				state.isSitting = true;
			}
		}
		state.setData(LOOK, wolf.getAttachedOrElse(Hounds.LOOK, 0));
		ItemStack carried = wolf.getAttached(DogTricks.CARRIED);
		state.setData(CARRIED, carried == null || carried.isEmpty() ? null : carried);
	}

	/** The whole body turned for the trick (right after the body's own turn). */
	public static void rotate(LivingEntityRenderState state, PoseStack pose, float scale) {
		float[] t = state.getData(TRICK);
		if (t == null) {
			return;
		}
		DogTricks.Trick trick = DogTricks.Trick.values()[(int)t[0]];
		float age = t[1];
		if (t[2] > 0.0F) {
			// a botched try: a wobble, and it doesn't come off
			pose.rotateAround(Axis.ZP.rotationDegrees(Mth.sin(age * 0.5F) * 18.0F * Math.max(0.0F, 1.0F - age / 30.0F)), 0.0F, 0.3F * scale, 0.0F);
			return;
		}
		float p = Mth.clamp(age / t[3], 0.0F, 1.0F);
		// easing into a pose and out of it at the end
		float in = Mth.clamp(age / 6.0F, 0.0F, 1.0F) * Mth.clamp((t[3] - age) / 6.0F, 0.0F, 1.0F);
		switch (trick) {
			case BEG -> pose.rotateAround(Axis.XP.rotationDegrees(42.0F * in), 0.0F, 0.0F, 0.32F * scale);
			case ROLL_OVER -> {
				pose.translate(0.0F, -0.15F * scale * Mth.sin(p * Mth.PI), 0.0F);
				pose.rotateAround(Axis.ZP.rotationDegrees(360.0F * p), 0.0F, 0.3F * scale, 0.0F);
			}
			case PLAY_DEAD -> {
				pose.translate(0.0F, -0.12F * scale * in, 0.0F);
				pose.rotateAround(Axis.ZP.rotationDegrees(90.0F * in), 0.0F, 0.3F * scale, 0.0F);
			}
			case BACKFLIP -> pose.rotateAround(Axis.XP.rotationDegrees(-360.0F * p), 0.0F, 0.45F * scale, 0.0F);
			default -> {
			}
		}
	}

	/** The legs and tail for the trick (after the wolf's own posing). */
	public static void apply(Model<?> model, LivingEntityRenderState state) {
		float[] t = state.getData(TRICK);
		if (t == null || !(model instanceof WolfModel) || !(model instanceof WolfModelAccessor parts) || t[2] > 0.0F) {
			return;
		}
		DogTricks.Trick trick = DogTricks.Trick.values()[(int)t[0]];
		float age = t[1];
		switch (trick) {
			case BEG -> {
				// front paws up and paddling
				float paddle = Mth.sin(age * 0.6F) * 0.25F;
				parts.jaymoskingdoms$rightFrontLeg().xRot = -1.1F + paddle;
				parts.jaymoskingdoms$leftFrontLeg().xRot = -1.1F - paddle;
			}
			case ROLL_OVER -> {
				// legs tucked as it goes over
				parts.jaymoskingdoms$rightFrontLeg().xRot = -0.9F;
				parts.jaymoskingdoms$leftFrontLeg().xRot = -0.9F;
				parts.jaymoskingdoms$rightHindLeg().xRot = 0.9F;
				parts.jaymoskingdoms$leftHindLeg().xRot = 0.9F;
			}
			case PLAY_DEAD -> {
				// legs out stiff, tail limp, head down
				parts.jaymoskingdoms$rightFrontLeg().xRot = -0.3F;
				parts.jaymoskingdoms$leftFrontLeg().xRot = -0.3F;
				parts.jaymoskingdoms$rightHindLeg().xRot = 0.3F;
				parts.jaymoskingdoms$leftHindLeg().xRot = 0.3F;
				parts.jaymoskingdoms$tail().xRot = 0.4F;
				parts.jaymoskingdoms$head().xRot = 0.35F;
			}
			case BACKFLIP -> {
				parts.jaymoskingdoms$rightFrontLeg().xRot = -0.7F;
				parts.jaymoskingdoms$leftFrontLeg().xRot = -0.7F;
				parts.jaymoskingdoms$rightHindLeg().xRot = 0.7F;
				parts.jaymoskingdoms$leftHindLeg().xRot = 0.7F;
			}
			default -> {
			}
		}
	}
}
