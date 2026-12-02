package com.jaymospowers.client.power.zfighter;

import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.ApeRage;
import com.jaymospowers.power.zfighter.ZFighterAndroid;
import com.jaymospowers.power.zfighter.ZFighterAura;
import com.jaymospowers.power.zfighter.ZFighterBranchForms;
import com.jaymospowers.power.zfighter.ZFighterForms;
import com.jaymospowers.power.zfighter.ZFighterLineage;
import com.jaymospowers.power.zfighter.ZFighterOverburn;
import com.jaymospowers.power.zfighter.ZFighterPower;
import com.jaymospowers.power.zfighter.ZFighterTraining;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * (0.16.20) Andy, pointing at JinGames' Dragon Block C (no licence published, so All Rights Reserved; the idea only):
 * "the aura i want appears when charging, after achieving max it stays for a bit until your ki falls, and it pulses as
 * you are transformed with the current rising debris". A flame-shaped shell of light round the whole body, widest at
 * the hips and breaking at the top into tongues that flicker and lick up past the head, with flames scrolling up it
 * (original texture), in his ki colour (a form's colour in a form). Two layers, the inner
 * one brighter, turning against each other. Full while charging; held after a full charge ({@link ZFighterPower#AURA_HOLD});
 * in a form it flares up and dies back every so often, quicker each form. The faint {@link ZFighterKiGlow} stays the
 * look in between. Not on the Great Ape, while hidden, nor round your own camera in first person.
 * <p>
 * (0.17.46, Andy's NOEA picks) Three styles ({@link ZFighterAura}, picked on the training screen): this flame is
 * "Sparking" (with {@link ZFighterKiAuraStyles#sparks} on it); Smooth and Godly are drawn by {@link ZFighterKiAuraStyles}
 * under the same rules. The fourth number on the render state is the style.
 * <p>
 * (0.17.85) Andy: "all auras need to be more of a wisp making contact and dissipating rather than being a solid mesh":
 * the shells are gone. Every style is now wisps of light that touch the body, lick off it and fade
 * ({@link ZFighterKiAuraStyles#draw}); this class still decides when it shows, how strong, how big and what colour, and
 * the fifth number is how far it streams back in flight.
 * <p>
 * (0.17.133) Andy: "ki charge should expand the size of the aura, then it levels back out as your ki diminishes". The
 * aura swells with his ki ({@link ZFighterPower#KI_SHARE}): normal size at {@link #SWELL_FROM} of full and below, up to
 * {@link #SWELL} bigger at full, so it grows as he charges and eases back as he spends it.
 */
public final class ZFighterKiAura {
	/** On his render state: the aura's colour (RGB), strength (0-1), size, style and trail (0-1), or null for none. */
	public static final RenderStateDataKey<float[]> KEY = RenderStateDataKey.create(() -> "jaymospowers:zfighter_ki_aura");
	/** Overburn's crimson aura overlay: {color, strength, size, style, trail}, or null when inactive. */
	public static final RenderStateDataKey<float[]> OVERBURN_KEY = RenderStateDataKey.create(() -> "jaymospowers:zfighter_overburn_aura");
	static final int FULL_BRIGHT = 0xF000F0;
	/** Overburn aura growth per stage (1..4). */
	static final float OVERBURN_STRENGTH_BASE = 0.55F, OVERBURN_STRENGTH_STEP = 0.12F;
	static final float OVERBURN_SIZE_BASE = 1.05F, OVERBURN_SIZE_STEP = 0.16F;

	/** Strength while charging, and held after a full charge; how fast it grows in and dies out (share a tick). */
	static final float CHARGING = 1.0F, HOLDING = 0.85F, GROW = 0.35F, FADE = 0.12F;
	/**
	 * (0.17.91) Bigger each step up the Super line, to its largest at Super 3 (and no bigger past it: Andy, "it increases
	 * in size to a maximum with 3"), and a flicker of size while charging.
	 */
	static final float SIZE_PER_FORM = 0.12F, CHARGE_FLICKER = 0.04F;
	static final int SIZE_STEPS = ZFighterTraining.FORMS;
	/**
	 * In a form: a pulse every this many ticks (fewer each form, down to the least), rising over this share of it and
	 * dying back this fast; at its height this strong, and this strong in between (0: only the glow shows).
	 */
	static final int PULSE_EVERY = 46, PULSE_PER_FORM = 5, PULSE_LEAST = 24;
	static final float PULSE_RISE = 0.12F, PULSE_DECAY = 5.0F, PULSE_HIGH = 0.75F, PULSE_LOW = 0.0F;
	/** A pulse swells the aura out by this much at its height. */
	static final float PULSE_SWELL = 0.1F;
	/** (0.17.133) Bigger by up to this at full ki, from this share of full up; and how fast its size follows his ki (a tick). */
	static final float SWELL = 0.5F, SWELL_FROM = 0.3F, SWELL_EASE = 0.12F;
	/** Flying: the aura starts to stream back at this speed (blocks a tick) and fully at this one. */
	static final double TRAIL_FROM = 0.2, TRAIL_FULL = 1.0;

	/** How strong each one's charge/hold aura is now (eased in and out), the age it was last eased at, and its swell (0-1). */
	private static final Map<Player, float[]> EASED = new WeakHashMap<>();

	private ZFighterKiAura() {
	}

	static void extract(Avatar entity, AvatarRenderState state) {
		// (0.19.70) only the attuned see ki (KiSight)
		boolean sees = entity instanceof Player player && KiSight.sees(player);
		state.setData(KEY, sees ? aura((Player)entity, state.ageInTicks) : null);
		state.setData(OVERBURN_KEY, sees ? overburnAura((Player)entity, state.ageInTicks) : null);
	}

	private static float @Nullable [] overburnAura(Player player, float age) {
		int stage = ZFighterOverburn.stage(player);
		if (stage <= 0 || !Powers.has(player, ZFighterPower.INSTANCE) || player.isInvisible() || player.isSpectator()
			|| ZFighterLineage.ape(player) || ZFighterAndroid.android(player)) {
			return null;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			return null;
		}
		float strength = Math.min(1.0F, OVERBURN_STRENGTH_BASE + OVERBURN_STRENGTH_STEP * (stage - 1));
		float size = OVERBURN_SIZE_BASE + OVERBURN_SIZE_STEP * (stage - 1) + 0.04F * stage * Mth.sin(age * 1.4F);
		float trail = 0.0F;
		Integer flight = player.getAttached(ZFighterPower.FLIGHT);
		if (flight != null && flight > 0) {
			double dx = player.getX() - player.xo, dy = player.getY() - player.yo, dz = player.getZ() - player.zo;
			double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
			trail = (float)Mth.clamp((speed - TRAIL_FROM) / (TRAIL_FULL - TRAIL_FROM), 0.0, 1.0);
		}
		return new float[] {ZFighterOverburn.COLOR, strength, size, ZFighterAura.SPARKING, trail};
	}

	private static float @Nullable [] aura(Player player, float age) {
		if (!Powers.has(player, ZFighterPower.INSTANCE) || player.isInvisible() || player.isSpectator() || ZFighterLineage.ape(player)
			// (0.17.93) an android has no aura: its ki doesn't burn off it
			|| ZFighterAndroid.android(player)) {
			EASED.remove(player);
			return null;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (player == minecraft.player && minecraft.options.getCameraType().isFirstPerson()) {
			return null;
		}
		Integer form = player.getAttached(ZFighterPower.FORM);
		// (0.17.50) a branch form or Ego reads as a higher form
		int f = ZFighterBranchForms.tier(player, form == null ? 0 : form);
		boolean charging = player.hasAttached(ZFighterPower.CHARGE);
		Long hold = player.getAttached(ZFighterPower.AURA_HOLD);
		boolean holding = hold != null && player.level().getGameTime() < hold;
		float target = charging ? CHARGING : holding ? HOLDING : 0.0F;

		float[] eased = EASED.computeIfAbsent(player, p -> new float[] {0.0F, age, 0.0F});
		float dt = Mth.clamp(age - eased[1], 0.0F, 10.0F);
		eased[1] = age;
		float rate = target > eased[0] ? GROW : FADE;
		eased[0] += (target - eased[0]) * Math.min(1.0F, dt * rate);
		Integer share = player.getAttached(ZFighterPower.KI_SHARE);
		float ki = share == null ? 0.0F : (float)share / ZFighterPower.KI_SHARE_STEPS;
		float swell = Mth.clamp((ki - SWELL_FROM) / (1.0F - SWELL_FROM), 0.0F, 1.0F);
		eased[2] += (swell - eased[2]) * Math.min(1.0F, dt * SWELL_EASE);

		float pulse = 0.0F;
		if (f > 0) {
			int every = Math.max(PULSE_LEAST, PULSE_EVERY - PULSE_PER_FORM * com.jaymospowers.power.zfighter.ZFighterForms.tier(f));
			float phase = (age % every) / every;
			float flare = phase < PULSE_RISE ? phase / PULSE_RISE : (float)Math.exp(-(phase - PULSE_RISE) * PULSE_DECAY);
			pulse = PULSE_LOW + (PULSE_HIGH - PULSE_LOW) * flare;
		}
		float strength = Math.max(eased[0], pulse);
		if (strength < 0.01F) {
			return null;
		}
		float size = 1.0F + SIZE_PER_FORM * Math.min(SIZE_STEPS, com.jaymospowers.power.zfighter.ZFighterForms.tier(f)) + (pulse > eased[0] ? PULSE_SWELL * pulse : 0.0F)
			+ (charging ? CHARGE_FLICKER * Mth.sin(age * 1.3F) : 0.0F) + SWELL * eased[2];
		float trail = 0.0F;
		Integer flight = player.getAttached(ZFighterPower.FLIGHT);
		if (flight != null && flight > 0) {
			// (from where he was last tick: a remote player's motion isn't sent)
			double dx = player.getX() - player.xo, dy = player.getY() - player.yo, dz = player.getZ() - player.zo;
			double speed = Math.sqrt(dx * dx + dy * dy + dz * dz);
			trail = (float)Mth.clamp((speed - TRAIL_FROM) / (TRAIL_FULL - TRAIL_FROM), 0.0, 1.0);
		}
		return new float[] {ZFighterKiGlow.color(player, f), strength, size, style(player, form == null ? 0 : form), trail};
	}

	/**
	 * (0.17.91) Andy: "base form and supers 1-3 should use the sparking aura ... then primal uses either god or smooth.
	 * legendary saiyans have sparking". So the form decides: base, Supers 1-3 and the legendary line are always Sparking;
	 * Super Primal Super is Godly or Smooth, whichever he picked (Godly if his pick is Sparking); Primal Super always Smooth;
	 * any other form shows his pick.
	 * <p>
	 * Andy (Z Fighter beat sheet, S1 note): "the ki aura shouldnt be selectable, it should change through forms". Nothing is
	 * picked now: Super Primal Super is Godly; Primal Super, the god form and the calm, stretching and holy forms are
	 * Smooth; the Divine-born's forms are Godly; everything else (base, Supers 1-3, the legendary line, the raw and dark
	 * forms) is Sparking.
	 */
	static int style(Player player, int form) {
		if (form <= ZFighterTraining.FORMS || form >= ZFighterForms.LEGEND_1 && form <= ZFighterForms.LEGEND_3) {
			return ZFighterAura.SPARKING;
		}
		if (form == ApeRage.SUPER_4 || form == ZFighterForms.DIVINE_LIGHT || form == ZFighterForms.DIVINE_DARK) {
			return ZFighterAura.GODLY;
		}
		if (form == ApeRage.PRIMAL_SUPER || form == ZFighterForms.GOD || form == ZFighterForms.RUBBER_STRETCH || form == ZFighterForms.RUBBER_GIANT) {
			// (0.17.190) Andy: Primal Super has the smooth aura; (0.17.50) the god form's is the calm one
			return ZFighterAura.SMOOTH;
		}
		return ZFighterAura.SPARKING;
	}

	static final class Layer extends RenderLayer<AvatarRenderState, PlayerModel> {
		Layer(RenderLayerParent<AvatarRenderState, PlayerModel> renderer) {
			super(renderer);
		}

		@Override
		public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords, AvatarRenderState state, float yRot, float xRot) {
			if (state.isInvisible) {
				return;
			}
			float[] aura = state.getData(KEY);
			if (aura != null) {
				// (0.17.85) whichever style, wisps now; the style decides their look
				ZFighterKiAuraStyles.draw(poseStack, collector, (int)aura[3], (int)aura[0], aura[1], aura[2], aura[4], state.ageInTicks);
			}
			float[] overburn = state.getData(OVERBURN_KEY);
			if (overburn != null) {
				// Overburn: crimson red aura growing by stage, layered slightly outside any form aura
				float outer = aura != null ? Math.max(overburn[2], aura[2] + 0.12F) : overburn[2];
				ZFighterKiAuraStyles.draw(poseStack, collector, (int)overburn[3], (int)overburn[0], overburn[1], outer, overburn[4], state.ageInTicks + 17.0F);
			}
		}

		/** Additive: the colour's brightness is how strongly it shows. */
		static int tint(int color, float light) {
			light = Mth.clamp(light, 0.0F, 1.0F);
			return ARGB.color(255, (int)(ARGB.red(color) * light), (int)(ARGB.green(color) * light), (int)(ARGB.blue(color) * light));
		}

		static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z, float u, float v, int color) {
			buffer.addVertex(pose, x, y, z).setColor(color).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(FULL_BRIGHT)
				.setNormal(pose, 0.0F, -1.0F, 0.0F);
		}
	}
}
