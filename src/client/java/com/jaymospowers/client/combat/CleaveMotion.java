package com.jaymospowers.client.combat;

import com.jaymospowers.combat.Bash;
import com.jaymospowers.mortal.AirCombo;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;

/** Weapon-relative hand travel sampled from DH1120's Cleave. See ports/cleave/PORT.md. */
final class CleaveMotion {
	private record Motion(float x, float y, float z, boolean right) {}
	private static final RenderStateDataKey<Motion> KEY = RenderStateDataKey.create(() -> "jaymospowers:cleave_motion");
	private static final float[][] GUARD_BASH = {
		{0.000F, 0.037F, 0.078F, 0.060F, -0.081F, -0.135F, -0.112F, -0.049F, 0.000F},
		{0.000F, -0.055F, -0.078F, -0.120F, -0.218F, 0.060F, 0.126F, 0.015F, 0.000F},
		{0.000F, 0.136F, 0.303F, 0.502F, 0.580F, -0.373F, -0.436F, -0.029F, 0.000F},
	};
	private static final float[][] PLUNGE_ENTER = {
		{0.000F, -0.141F, -0.282F, -0.375F, -0.551F, -0.704F, -0.812F, -0.973F, -1.000F},
		{0.000F, 0.103F, 0.266F, 0.758F, 1.000F, 0.718F, 0.143F, 0.163F, -0.791F},
		{0.000F, 0.060F, 0.034F, -0.127F, -0.579F, -0.875F, -1.000F, -0.892F, -0.948F},
	};
	private static final float[][] PLUNGE_IMPACT = {
		{0.000F, 0.183F, 0.534F, 0.546F, 0.354F, 0.208F, 0.236F, 0.356F, 0.406F},
		{0.000F, 0.068F, -0.406F, -0.920F, -1.000F, -0.989F, -0.866F, -0.761F, -0.744F},
		{0.000F, -0.095F, -0.168F, -0.129F, 0.155F, 0.416F, 0.472F, 0.581F, 0.698F},
	};
	private static final float[][] RISING_ATTACK = {
		{0.000F, 0.122F, 0.858F, 0.526F, -0.170F, -0.500F, -0.257F, 1.000F, 0.919F},
		{0.000F, -0.011F, -0.023F, 0.213F, 0.842F, 1.000F, -0.124F, -0.118F, 0.046F},
		{0.000F, 0.083F, -0.238F, -0.193F, -0.265F, -0.093F, 1.000F, 0.310F, -0.142F},
	};
	private static final float[][] AERIAL_ATTACK = {
		{0.000F, 0.215F, -1.000F, -0.638F, 0.347F, 0.337F, 0.211F, 0.061F, 0.000F},
		{0.000F, -0.480F, -0.431F, 1.000F, 0.231F, -0.050F, -0.016F, 0.024F, 0.000F},
		{0.000F, 0.522F, 0.229F, -0.086F, 0.576F, 1.000F, 0.810F, 0.338F, 0.000F},
	};

	private static float axis(float[] values, float t) {
		float frame = Mth.clamp(t, 0, 1) * 8;
		int i = Math.min(7, (int)frame);
		return Mth.lerp(frame - i, values[i], values[i + 1]);
	}

	private static Motion sample(Player player, float[][] clip, float t, boolean hold) {
		float w = hold ? 1 : Mth.clamp((1 - t) * 4, 0, 1);
		return new Motion(axis(clip[0], t) * w, axis(clip[1], t) * w, axis(clip[2], t) * w,
			player.getMainArm() == HumanoidArm.RIGHT);
	}

	private static @Nullable Motion motion(Player player, float partial) {
		long now = player.level().getGameTime();
		Long start = player.getAttached(AirCombo.PLUNGE);
		if (start != null) {
			return sample(player, PLUNGE_ENTER, (now - start + partial) / AirCombo.WINDUP, true);
		}
		start = player.getAttached(AirCombo.IMPACT);
		if (start != null && now - start < 7) {
			return sample(player, PLUNGE_IMPACT, (now - start + partial) / 7, false);
		}
		Bash.Move move = player.getAttached(Bash.MOVE);
		if (move != null && (move.kind() == Bash.SHOVE || move.kind() == Bash.SHOVE_HANDS)) {
			return sample(player, GUARD_BASH, (now - move.start() + partial) / move.ticks(), false);
		}
		start = player.getAttached(AirCombo.AIR_SLASH);
		if (start != null && !player.onGround() && now < start - 10) {
			return sample(player, AERIAL_ATTACK, 0.44F + (now - start + 25 + partial) * 0.56F / 15, false);
		}
		start = player.getAttached(AirCombo.RISING);
		return start != null && now - start < 12 ? sample(player, RISING_ATTACK, (now - start + partial) / 12, false) : null;
	}

	static void extract(LivingEntity body, LivingEntityRenderState state, float partial) {
		state.setData(KEY, body instanceof Player player ? motion(player, partial) : null);
	}

	static void arm(LivingEntityRenderState state, ModelPart right, ModelPart left) {
		Motion m = state.getData(KEY);
		if (m != null) {
			ModelPart arm = m.right ? right : left;
			arm.xRot -= m.y * 0.8F + m.z * 0.35F;
			arm.zRot += (m.right ? 1 : -1) * m.x * 0.55F;
		}
	}

	static void held(Player player, PoseStack pose, float partial) {
		Motion m = motion(player, partial);
		if (m != null) {
			float side = m.right ? 1 : -1;
			pose.translate(side * m.x * 0.14F, m.y * 0.18F, m.z * 0.2F);
			pose.rotateDegrees(Axis.XP, -32 * m.y);
			pose.rotateDegrees(Axis.ZP, side * 28 * m.x);
		}
	}
}
