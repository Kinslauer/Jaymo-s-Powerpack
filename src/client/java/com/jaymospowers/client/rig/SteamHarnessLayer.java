package com.jaymospowers.client.rig;

import com.jaymospowers.client.Dismembered;
import com.jaymospowers.rig.SteamHarness;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * A steam work harness on the body ({@link SteamHarness}): its two brass arms and the boiler between them, drawn on any
 * humanoid (a player's from the back slot, a steam-town worker's from what Jaymo's Kingdoms gives them) by RigOctoClient's
 * own arm model. While they're out the boiler breathes steam, more when the arms are at the work.
 */
public final class SteamHarnessLayer {
	/** Steam off the boiler: one puff in this many ticks at rest, in this many at work; a hiss one in this many. */
	static final int PUFF_ONE_IN = 14, WORK_PUFF_ONE_IN = 4, HISS_ONE_IN = 90;
	/** How near (blocks) a worker must be for its boiler's steam to show. */
	static final double NEAR = 32.0;

	private SteamHarnessLayer() {
	}

	public static void init() {
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer<?> || renderer.getModel() instanceof HumanoidModel<?>) {
				helper.register(layer(renderer));
			}
		});
		ClientTickEvents.END_CLIENT_TICK.register(SteamHarnessLayer::steam);
	}

	@SuppressWarnings({"unchecked", "rawtypes"})
	private static Layer<?> layer(LivingEntityRenderer<?, ?, ?> renderer) {
		return new Layer((RenderLayerParent) renderer);
	}

	/** From the living renderer's extractRenderState: the harness's arms, if one is worn. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		if (state instanceof HumanoidRenderState) {
			RigOctoClient.extractHarness(entity, state, partialTicks);
		}
	}

	static final class Layer<S extends HumanoidRenderState> extends RenderLayer<S, HumanoidModel<S>> {
		Layer(RenderLayerParent<S, HumanoidModel<S>> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, S state, float yRot, float xRot) {
			// (nor on a severed head or limb, drawn as the whole body with only that part showing)
			if (state.isInvisible || state.getData(Dismembered.ONLY) != null) {
				return;
			}
			RigOctoClient.submitHarness(poseStack, collector, lightCoords, state, this.getParentModel());
		}
	}

	/** Every tick: steam off the boiler of every harness near you that's out (a worker's is always out). */
	private static void steam(Minecraft minecraft) {
		if (minecraft.level == null || minecraft.isPaused() || minecraft.player == null) {
			return;
		}
		RandomSource random = minecraft.level.getRandom();
		for (Entity e : minecraft.level.entitiesForRendering()) {
			if (!(e instanceof LivingEntity body) || !body.isAlive() || body.isInvisible() || e.distanceToSqr(minecraft.player) > NEAR * NEAR
				|| !SteamHarness.wears(body)) {
				continue;
			}
			boolean working;
			if (body instanceof Player player) {
				if (!SteamHarness.working(player)) {
					continue;
				}
				working = player.getAttached(com.jaymospowers.rig.RigOctoWork.DIGS) != null;
			} else {
				working = body.isSwinging();
			}
			if (random.nextInt(working ? WORK_PUFF_ONE_IN : PUFF_ONE_IN) != 0) {
				continue;
			}
			// out of the valve on top of the boiler, between the shoulders, a little behind the back
			float yaw = body.yBodyRot * Mth.DEG_TO_RAD;
			double x = body.getX() + Mth.sin(yaw) * 0.32, y = body.getY() + body.getBbHeight() * 0.8, z = body.getZ() - Mth.cos(yaw) * 0.32;
			minecraft.level.addParticle(ParticleTypes.CLOUD, x, y, z, (random.nextDouble() - 0.5) * 0.02, 0.05 + random.nextDouble() * 0.03,
				(random.nextDouble() - 0.5) * 0.02);
			if (working && random.nextInt(HISS_ONE_IN / WORK_PUFF_ONE_IN) == 0) {
				minecraft.level.playLocalSound(x, y, z, SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.12F, 1.7F + random.nextFloat() * 0.2F, false);
			}
		}
	}
}
