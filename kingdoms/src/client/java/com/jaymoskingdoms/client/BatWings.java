package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.dragons.GrownWings;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.jaymoskingdoms.night.vampires.NightGifts;
import com.mojang.blaze3d.vertex.PoseStack;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * A vampire's bat wings ({@link NightGifts#batWings}), spread while it glides with no elytra on: grown ones
 * ({@code wings/vampire.json}), an arm, a fan of long fingers and one skin between them, rooted at the shoulder blades. They're
 * {@link BackWings}, riding the body MCA, Fresh Animations or our own poses give it. They lie up the back shut, so gliding
 * face down they lie flat on the air: they open out of the back as the glide starts, beat as it goes, and sweep back and hold
 * steadier the faster it gets.
 */
final class BatWings extends RenderLayer<AvatarRenderState, PlayerModel> {
	static final RenderStateDataKey<Boolean> SPREAD = RenderStateDataKey.create(() -> "jaymoskingdoms:bat_wings");
	private static final RenderStateDataKey<HeldWings.Pair> PAIR = RenderStateDataKey.create(() -> "jaymoskingdoms:bat_wings_held");
	private static final Identifier TEXTURE = JaymosKingdoms.id("textures/entity/wings/vampire.png");

	/** One beat (seconds), and how hard it is gliding slowly and fast (from {@link #FAST_FROM} to {@link #FAST_FULL} blocks a tick). */
	static final double BEAT = 0.9, SLOW_POWER = 0.9, FAST_POWER = 0.25;
	static final float FAST_FROM = 0.5F, FAST_FULL = 1.5F;
	/** How its arms are held: slow, and swept back fast. */
	private static final double[] ARM = {16.0, 20.0, 6.0, -16.0}, FAST_ARM = {14.0, 44.0, 8.0, 10.0};
	/** Ticks to open, and how far up off the back they still are as they start to (degrees). */
	static final float OPEN_TICKS = 7.0F;
	static final double OPEN_PITCH = -25.0;

	private final WingMoves.Ease open = new WingMoves.Ease(), fast = new WingMoves.Ease();
	private final BackWings model;
	private HeldWings wings;

	BatWings(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
		super(renderer);
		this.model = new BackWings(this::getParentModel, PAIR, false);
	}

	/** Called from the render-state mixin. */
	static Boolean spread(LivingEntity entity) {
		return entity instanceof Player p && NightGifts.onBatWings(p) ? Boolean.TRUE : null;
	}

	@Override
	public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
		if (state.isInvisible) {
			return;
		}
		boolean spread = Boolean.TRUE.equals(state.getData(SPREAD));
		float age = state.ageInTicks;
		float open = WingMoves.smooth(this.open.to(state.id, age, spread ? 1.0F : 0.0F, OPEN_TICKS, OPEN_TICKS, 0.0F));
		if (!spread && open <= 0.0F) {
			return;
		}
		net.minecraft.client.multiplayer.ClientLevel level = net.minecraft.client.Minecraft.getInstance().level;
		net.minecraft.world.entity.Entity who = level == null ? null : level.getEntity(state.id);
		float speed = who == null ? 0.0F : (float)who.getDeltaMovement().length();
		float fast = this.fast.to(state.id, age, WingMoves.smooth((speed - FAST_FROM) / (FAST_FULL - FAST_FROM)), 20.0F, 20.0F);
		if (this.wings == null) {
			this.wings = HeldWings.skin("vampire");
		}
		GrownWings.Hold hold = new GrownWings.Hold(open, Mth.lerp(open, 0.12, Mth.lerp(fast, SLOW_POWER, FAST_POWER)), WingMoves.phase(age, BEAT, state.id), 0.0,
			OPEN_PITCH * (1.0 - open), fast > 0.0F ? WingMoves.arm(ARM, FAST_ARM, fast) : null, WingMoves.LIFT);
		state.setData(PAIR, this.wings.pair(hold, false, state.distanceToCameraSq));
		collector.order(1).submitModel(this.model, state, poseStack, RenderTypes.entityCutout(TEXTURE), lightCoords, OverlayTexture.NO_OVERLAY, -1,
			null, state.outlineColor);
	}
}
