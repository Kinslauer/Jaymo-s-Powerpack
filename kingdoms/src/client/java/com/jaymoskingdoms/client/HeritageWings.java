package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.client.dragons.GrownWings.Hold;
import com.jaymoskingdoms.client.dragons.GrownWings.Mesh;
import com.jaymoskingdoms.client.wings.FeatherWings;
import com.jaymoskingdoms.client.wings.HeldWings;
import com.jaymoskingdoms.client.wings.PaneWings;
import com.jaymoskingdoms.client.wings.PaneWings.Flutter;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import org.jspecify.annotations.Nullable;

/**
 * The wings some are born with: an Avian's, a bird's ({@link FeatherWings}) folded on the back, and a fae's clear panes
 * ({@link PaneWings}), a butterfly's on a Faerie and a dragonfly's on a Sprite. Drawn by {@link BeastParts} on the body as it's
 * posed.
 *
 * <p>An Avian's open a little at a run, spread to slow a fall, and stretch now and then while it stands. A fae's rest half shut
 * with a quick shiver every few seconds, flutter back at a run and whirr as it jumps. Both stand further out over a chestplate
 * or a cape, and off to the sides of a backpack.
 */
final class HeritageWings {
	enum Kind {
		AVIAN, FAERIE, SPRITE;

		final Identifier skin, glow;

		Kind() {
			String name = name().toLowerCase(java.util.Locale.ROOT);
			this.skin = JaymosKingdoms.id("textures/entity/wings/" + name + ".png");
			this.glow = JaymosKingdoms.id("textures/entity/wings/" + name + "_glow.png");
		}
	}

	/**
	 * How one moves just now: how long it's been off its feet (0-1, {@link #air}), its place in its wings' beat (radians), a run
	 * (0-1), how far its back has risen with its breath, and how far it's stretching its wings (0 mostly).
	 */
	record Moving(float air, double phase, float run, double breath, float stretch, float shiver) {
	}

	/** An Avian's, off its feet: this long to count as falling (ticks), going down and not, and to settle again; they open over the last of it. */
	private static final float FALLING = 16.0F, FLOATING = 28.0F, LANDED = 9.0F, OPEN_FROM = 0.55F;
	/** A fae's whirr as it jumps: how soon it comes and goes (ticks). */
	private static final float WHIRR = 3.0F, WHIRR_OUT = 8.0F;
	/** Spread to slow a fall: how far open, how the arms are held, and how far up off a back they lean (degrees). */
	private static final double FALL_OPEN = 0.92, FALL_POWER = 0.10, FALL_PITCH = -38.0, FALL_LIFT = 0.35, FALL_RATE = 0.55;
	private static final double[] ARM = {16.0, 16.0, 4.0, -20.0, 0.0, 6.0}, FALL_ARM = {30.0, 14.0, 20.0, -12.0, 16.0, 8.0};
	/** At a run they're held this far open, riding this much with each stride; with a backpack on, this far out round it. */
	private static final double RUN_OPEN = 0.10, RUN_RIDE = 0.04, PACK_OPEN = 0.32;
	/** A fae's beat (radians a tick): at rest, in a shiver, at a run and jumping. */
	private static final double REST_RATE = 0.16, SHIVER_RATE = 2.6, RUN_RATE = 0.9, JUMP_RATE = 3.0;
	/** A fae shivers its wings once in so many ticks, from here to here of them. */
	private static final float SHIVER_EVERY = 60.0F, SHIVER_FROM = 0.55F, SHIVER_TO = 0.72F;
	/** A fae's round a backpack: swung this much further out (degrees). */
	private static final double PACK_CLOSE = -28.0;

	private static final WingMoves.Ease AIR = new WingMoves.Ease();
	private static final WingMoves.Beat BEATS = new WingMoves.Beat();
	private static @Nullable HeldWings avian;
	private static final Map<Kind, PaneWings> PANES = new EnumMap<>(Kind.class);

	private HeritageWings() {
	}

	/** How {@code entity} moves, for its wings (its render state's age and stride are already set). */
	static Moving extract(LivingEntity entity, LivingEntityRenderState state, Kind kind) {
		int id = entity.getId();
		float age = state.ageInTicks, run = Mth.clamp(state.walkAnimationSpeed, 0.0F, 1.0F);
		boolean off = !entity.onGround() && !entity.isInWater() && !entity.isPassenger() && !entity.onClimbable() && !entity.isFallFlying()
			&& !entity.isSleeping();
		if (kind == Kind.AVIAN) {
			float air = AIR.to(id, age, off ? 1.0F : 0.0F, entity.getY() - entity.yo < -0.08 ? FALLING : FLOATING, LANDED);
			boolean still = air <= 0.0F && run < 0.05F && !entity.isCrouching() && !entity.isPassenger() && !entity.isSleeping();
			return new Moving(air, BEATS.at(id, age, FALL_RATE), run, HeldWings.breath(age, id), still ? WingMoves.stretch(id, age) : 0.0F, 0.0F);
		}
		float air = WingMoves.smooth(AIR.to(id, age, off ? 1.0F : 0.0F, WHIRR, WHIRR_OUT));
		float at = (age + Math.floorMod(id * 7, (int) SHIVER_EVERY)) % SHIVER_EVERY / SHIVER_EVERY;
		float shiver = WingMoves.smooth((at - SHIVER_FROM) / 0.03F) * (1.0F - WingMoves.smooth((at - SHIVER_TO) / 0.04F)) * (1.0F - run);
		double rate = Mth.lerp(air, Mth.lerp(run, Mth.lerp(shiver, REST_RATE, SHIVER_RATE), RUN_RATE), JUMP_RATE);
		return new Moving(air, BEATS.at(id, age, rate), run, Math.sin((age + id * 11) * 0.07), 0.0F, shiver);
	}

	static void draw(Kind kind, Moving moving, HumanoidRenderState state, HumanoidModel<?> body, PoseStack poseStack, SubmitNodeCollector collector,
		int light) {
		boolean pack = PowersCover.backpack(state);
		int overlay = LivingEntityRenderer.getOverlayCoords(state, 0.0F);
		poseStack.pushPose();
		body.body.translateAndRotate(poseStack);
		poseStack.translate(0.0F, 0.0F, BackWings.out(state) / 16.0F);
		if (kind == Kind.AVIAN) {
			if (avian == null) {
				avian = new HeldWings(FeatherWings.load("avian"));
			}
			avian.pair(avian(moving, state.walkAnimationPos, pack), false, state.distanceToCameraSq).draw(poseStack, collector.order(1),
				RenderTypes.entityCutout(kind.skin), light, overlay, -1);
		} else {
			Mesh panes = PANES.computeIfAbsent(kind, k -> PaneWings.load(k == Kind.FAERIE ? "faerie" : "sprite")).held(flutter(moving, pack), 0.0);
			collector.order(1).submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(kind.skin), (at, buffer) -> panes.draw(at, buffer, light, overlay, -1));
			collector.order(2).submitCustomGeometry(poseStack, RenderTypes.eyes(kind.glow), (at, buffer) -> panes.glow(at, buffer, light, -1));
		}
		poseStack.popPose();
	}

	private static Hold avian(Moving m, float stride, boolean pack) {
		double fall = WingMoves.smooth((m.air - OPEN_FROM) / (1.0F - OPEN_FROM));
		double ground = Math.max(m.stretch, m.run * (RUN_OPEN + RUN_RIDE * Math.sin(stride * 0.6662 * 2.0)));
		double open = Mth.lerp(fall, pack ? Math.max(PACK_OPEN, ground) : ground, FALL_OPEN);
		if (open <= 0.004) {
			return WingMoves.shut(m.breath);
		}
		return new Hold(open, FALL_POWER * fall, m.phase, m.breath, FALL_PITCH * fall, fall > 0.0 ? WingMoves.arm(ARM, FALL_ARM, fall) : null,
			Mth.lerp(fall, WingMoves.LIFT, FALL_LIFT));
	}

	private static Flutter flutter(Moving m, boolean pack) {
		double close = Mth.lerp(m.run, 10.0 + 7.0 * m.breath, 18.0), beat = Mth.lerp(m.run, 1.5 + 9.0 * m.shiver, 7.0);
		double twist = Mth.lerp(m.run, 4.0, 5.0), lag = Mth.lerp(m.run, 0.5 + 0.7 * m.shiver, 0.9);
		return new Flutter(Mth.lerp(m.air, close, -6.0) + (pack ? PACK_CLOSE : 0.0), Mth.lerp(m.air, beat, 30.0), m.phase, Mth.lerp(m.air, twist, 12.0),
			Mth.lerp(m.air, lag, 1.2), Mth.lerp(m.air, 1.0, 1.1));
	}
}
