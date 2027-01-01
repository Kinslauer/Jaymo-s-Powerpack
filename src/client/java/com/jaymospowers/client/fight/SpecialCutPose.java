package com.jaymospowers.client.fight;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.fight.SpecialCut;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;

/**
 * A special cut ({@link SpecialCut}) drawn on the player making it, for everyone. While it lasts it has the arms, so no
 * stroke or stance is drawn under it ({@link SwingPose#extract}) and the weapon stays in the hand as it's held out of a
 * fight; the springs ({@link PoseBlend}) ease it in and out.
 * <ul>
 * <li><b>The Wheel Cut</b>: the blade circles overhead through the wind-up ({@link #WHEEL_CIRCLE_TICKS} a turn,
 * {@link #WHEEL_RADIUS} wide) with the body wound back, then comes across in one blow over the last
 * {@link #WHEEL_SWEEP_TICKS}.</li>
 * <li><b>The Figure Eight</b>: the blade traces an eight before the body, once every {@link #EIGHT_TICKS}.</li>
 * <li><b>The hurled blade</b>: the arm goes back, then snaps forward over the last {@link #HURL_SNAP_TICKS}.</li>
 * <li><b>The Mill Charge</b>: both hands on the shaft before the body, turning it over and over ({@link #MILL_TICKS} a
 * turn).</li>
 * </ul>
 */
public final class SpecialCutPose {
	/** Arm angles are in radians: x raised ahead when negative, y turned in toward the chest, z lifted out to the side. */
	static final float WHEEL_CIRCLE_TICKS = 12.5F, WHEEL_RADIUS = 0.35F, WHEEL_WIND = 0.55F;
	static final int WHEEL_SWEEP_TICKS = 8;
	static final float[] WHEEL_HIGH = {-2.75F, 0.0F, 0.1F}, WHEEL_FROM = {-1.9F, -0.9F, 0.5F}, WHEEL_TO = {-1.0F, 1.0F, 0.0F};
	static final float EIGHT_TICKS = 14.0F, EIGHT_RISE = 0.8F, EIGHT_ACROSS = 0.9F, EIGHT_TURN = 0.25F;
	static final float[] EIGHT_MID = {-1.25F, 0.1F, 0.15F};
	static final int HURL_SNAP_TICKS = 6;
	static final float[] HURL_BACK = {0.7F, -0.3F, 0.5F}, HURL_OUT = {-1.7F, 0.25F, 0.0F};
	static final float HURL_TURN = 0.5F;
	static final float MILL_TICKS = 6.0F, MILL_SWING = 0.9F;
	static final float[] MILL_MID = {-1.3F, 0.45F, 0.0F};
	/** The other arm of a one-armed cut, held back and out a little. */
	static final float OTHER_BACK = 0.2F, OTHER_OUT = 0.3F;
	/** On their feet: the body lowered (pixels), the feet set fore and aft and apart. */
	static final float DROP = 0.6F, STRIDE = 0.2F, SPREAD = 0.08F;
	/** How quick it comes up and goes (the weight's spring, times its usual). */
	static final float SPEED = 1.2F;
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("special_cut");

	private SpecialCutPose() {
	}

	/** Whether {@code player} is at a special cut now, so no other fight pose has the arms. */
	static boolean poses(Player player) {
		return SpecialCut.of(player) != null;
	}

	/** Whether a special cut is drawn on {@code state}'s body, or easing out of it. */
	public static boolean on(AvatarRenderState state) {
		return BLEND.peek(state.id) != null;
	}

	public static void applyModel(Model<?> model, Object state) {
		Minecraft minecraft = Minecraft.getInstance();
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> humanoid) || minecraft.level == null) {
			return;
		}
		SpecialCut cut = minecraft.level.getEntity(avatar.id) instanceof Player player && !avatar.isVisuallySwimming && !avatar.isFallFlying ? SpecialCut.of(player) : null;
		PoseBlend.Track track = BLEND.track(avatar.id, cut != null, 0.0F, SPEED);
		if (track == null) {
			return;
		}
		if (cut == null) {
			track.apply(humanoid, null);
			return;
		}
		float t = minecraft.level.getGameTime() - cut.start() + avatar.ageInTicks - (float) Math.floor(avatar.ageInTicks);
		boolean right = avatar.mainArm != HumanoidArm.LEFT;
		float side = right ? 1.0F : -1.0F;
		int mainArm = right ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, otherArm = right ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		PoseBlend.Frame f = new PoseBlend.Frame(humanoid);
		float[] main = {f.get(mainArm), -side * f.get(mainArm + 1), side * f.get(mainArm + 2)};
		float yaw = pose(cut, t, main);
		f.set(mainArm, main[0], -side * main[1], side * main[2]);
		if (cut.kind() == SpecialCut.MILL) {
			// (one hand over the other, so it goes the other way round)
			f.set(otherArm, 2.0F * MILL_MID[0] - main[0], side * MILL_MID[1], -side * MILL_MID[2]);
		} else {
			f.add(otherArm, OTHER_BACK);
			f.add(otherArm + 2, -side * OTHER_OUT);
		}
		// the weapon shoulder forward, the head still looking where it looks
		f.set(PoseBlend.HIP_YAW, -side * yaw);
		f.add(PoseBlend.HEAD + 1, side * yaw);
		if (!avatar.isCrouching) {
			f.set(PoseBlend.DROP, DROP);
			f.add(right ? PoseBlend.RIGHT_LEG : PoseBlend.LEFT_LEG, -STRIDE);
			f.add(right ? PoseBlend.LEFT_LEG : PoseBlend.RIGHT_LEG, STRIDE);
			f.add(PoseBlend.RIGHT_LEG + 2, SPREAD);
			f.add(PoseBlend.LEFT_LEG + 2, -SPREAD);
		}
		track.apply(humanoid, f);
	}

	/** The weapon arm {@code t} ticks into {@code cut}, from where it is into {@code main} (as a right-hander's); returns how far the body turns with it. */
	private static float pose(SpecialCut cut, float t, float[] main) {
		switch (cut.kind()) {
			case SpecialCut.WHEEL -> {
				float windUp = cut.ticks() - WHEEL_SWEEP_TICKS;
				if (t < windUp) {
					float a = t * Mth.TWO_PI / WHEEL_CIRCLE_TICKS;
					float rise = PoseBlend.smooth(t / 5.0F);
					main[0] = Mth.lerp(rise, main[0], WHEEL_HIGH[0] + Mth.cos(a) * WHEEL_RADIUS);
					main[1] = Mth.lerp(rise, main[1], WHEEL_HIGH[1] + Mth.sin(a) * WHEEL_RADIUS);
					main[2] = Mth.lerp(rise, main[2], WHEEL_HIGH[2]);
					return -WHEEL_WIND * PoseBlend.smooth(t / windUp);
				}
				float k = PoseBlend.smooth((t - windUp) / (WHEEL_SWEEP_TICKS * 0.6F));
				for (int i = 0; i < 3; i++) {
					main[i] = Mth.lerp(k, WHEEL_FROM[i], WHEEL_TO[i]);
				}
				return Mth.lerp(k, -WHEEL_WIND, WHEEL_WIND);
			}
			case SpecialCut.EIGHT -> {
				float a = t * Mth.TWO_PI / EIGHT_TICKS;
				main[0] = EIGHT_MID[0] + Mth.sin(2.0F * a) * EIGHT_RISE;
				main[1] = EIGHT_MID[1] + Mth.sin(a) * EIGHT_ACROSS;
				main[2] = EIGHT_MID[2];
				return Mth.sin(a) * EIGHT_TURN;
			}
			case SpecialCut.HURL -> {
				float back = cut.ticks() - HURL_SNAP_TICKS;
				float k = PoseBlend.smooth((t - back) / (HURL_SNAP_TICKS * 0.5F));
				float reach = PoseBlend.smooth(t / Math.max(1.0F, back));
				for (int i = 0; i < 3; i++) {
					main[i] = Mth.lerp(k, Mth.lerp(reach, main[i], HURL_BACK[i]), HURL_OUT[i]);
				}
				return Mth.lerp(k, -HURL_TURN * reach, HURL_TURN);
			}
			case SpecialCut.MILL -> {
				main[0] = MILL_MID[0] + Mth.sin(t * Mth.TWO_PI / MILL_TICKS) * MILL_SWING;
				main[1] = MILL_MID[1];
				main[2] = MILL_MID[2];
				return 0.0F;
			}
			default -> {
				return 0.0F;
			}
		}
	}
}
