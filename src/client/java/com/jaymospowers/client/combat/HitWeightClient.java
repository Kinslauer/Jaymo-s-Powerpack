package com.jaymospowers.client.combat;

import com.jaymospowers.client.HitStopClient;
import com.jaymospowers.client.ScreenShake;
import com.jaymospowers.client.sound.MusicFilter;
import com.jaymospowers.combat.HeavyHold;
import com.jaymospowers.combat.HitWeight;
import com.jaymospowers.client.MotionSettings;
import com.jaymospowers.combat.Fighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The weight of a blow on this side ({@link HitWeight}; Andy's AAA polish tips, 2026-12-02). Every hit the server tells
 * this client about (its damage event: {@code HitWeightDamageEventMixin}) is felt here:
 * <ul>
 * <li><b>A white flash on the body struck</b> for its first {@link #FLASH_MS} ms, in place of the red tint, which follows
 * as before (vanilla and GeckoLib bodies alike: {@code HitFlashMixin}, {@code HitFlashGeoMixin}).</li>
 * <li><b>Light hit-stop:</b> your own melee blow holds you and the one you hit for {@link #LIGHT_MS} ms, about two frames
 * (a heavy's longer hold is {@code HitStop}'s, and wins where both land).</li>
 * <li><b>Where it came from:</b> a blow on you is remembered by its side ({@link #hitSide}), so the hurt edge
 * ({@code PainHud}) brightens on that side of the screen instead of all round.</li>
 * <li><b>The music:</b> muffled for a moment when you're hit ({@link MusicFilter#hit}); dipped as your heavy is let go,
 * half a beat before it lands, so the blow has a gap to land in ({@link MusicFilter#dip}).</li>
 * <li><b>The finishing push</b> ({@link HitWeight.Push}): the view moved in a touch and eased back. No FOV change; less
 * under Reduced motion, none with the shake off.</li>
 * </ul>
 */
public final class HitWeightClient {
	// ===== the knobs ================================================================================================
	/** The white flash: how long (ms) and how white at its start (0-1; it fades to nothing, then the red tint shows). */
	static final long FLASH_MS = 90L;
	static final float FLASH_WHITE = 0.7F;
	/** A light blow's hold (ms): two frames at 60 a second, a little more. */
	static final long LIGHT_MS = 40L;
	/** A blow on you is remembered by its side this long (ticks), for the hurt edge. */
	static final int SIDE_TICKS = 10;
	/** The finishing push comes on over this many ticks, then eases back over the rest. */
	static final float PUSH_IN = 1.5F;
	// ================================================================================================================

	/** On a body's render state: how white it flashes now (0-1), when it does. */
	public static final RenderStateDataKey<Float> FLASH = RenderStateDataKey.create(() -> "jaymospowers:hit_flash");

	/** Entity id → when (ms) it was last struck. */
	private static final Map<Integer, Long> STRUCK = new HashMap<>();
	/** The last blow on you: its side (degrees from straight ahead, + to your right), and the tick it landed. */
	private static float side;
	private static int sideAt = Integer.MIN_VALUE / 2;
	private static int ticks;
	/** The push on now: how deep, how long, how far in (ticks). */
	private static float pushDepth;
	private static int pushTicks, pushAge;
	/** The heavy you hold: the release last seen, so its dip goes once. */
	private static long heavyReleased = Long.MIN_VALUE;

	private HitWeightClient() {
	}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(HitWeight.Push.TYPE, (payload, context) -> {
			pushDepth = payload.depth();
			pushTicks = Math.max(1, payload.ticks());
			pushAge = 0;
		});
		ClientTickEvents.END_CLIENT_TICK.register(HitWeightClient::tick);
	}

	/** From the damage event, on this side: {@code victim} was struck by {@code source}. */
	public static void struck(LivingEntity victim, DamageSource source) {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		long now = Util.getMillis();
		STRUCK.put(victim.getId(), now);
		Entity cause = source.getEntity();
		if (cause == player && source.getDirectEntity() == player && victim != player) {
			HitStopClient.flick(player.getId(), victim.getId(), LIGHT_MS);
		}
		if (victim == player) {
			Vec3 from = source.getSourcePosition();
			if (from == null && cause != null && cause != player) {
				from = cause.getBoundingBox().getCenter();
			}
			if (from != null) {
				double dx = from.x - player.getX(), dz = from.z - player.getZ();
				if (dx * dx + dz * dz > 1.0E-4) {
					// degrees round from the way you face: 0 ahead, +90 your right, ±180 behind
					float toward = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
					side = Mth.wrapDegrees(toward - player.getYRot());
					sideAt = ticks;
				}
			}
			MusicFilter.hit();
		}
	}

	/** The side the last blow on you came from (see {@link #side}), if it landed just now and came from somewhere. */
	public static @Nullable Float hitSide() {
		return ticks - sideAt <= SIDE_TICKS ? side : null;
	}

	/** How white {@code entityId} flashes now (0: not at all). */
	static float flash(int entityId) {
		Long at = STRUCK.get(entityId);
		if (at == null) {
			return 0.0F;
		}
		long age = Util.getMillis() - at;
		return age >= FLASH_MS || age < 0L ? 0.0F : FLASH_WHITE * (1.0F - age / (float) FLASH_MS);
	}

	/** From the render state's extraction (vanilla bodies). */
	public static void extract(LivingEntity entity, LivingEntityRenderState state) {
		float white = flash(entity.getId());
		if (white > 0.0F) {
			state.setData(FLASH, white);
		}
	}

	/** A vanilla body's overlay: white while it flashes, else as it was. */
	public static int overlay(LivingEntityRenderState state, int was) {
		Float white = state.getData(FLASH);
		return white == null || white <= 0.0F ? was : OverlayTexture.pack(OverlayTexture.u(white), OverlayTexture.v(false));
	}

	/** A GeckoLib body's overlay: white while it flashes, else as it was. */
	public static int overlay(Entity entity, int was) {
		float white = entity == null ? 0.0F : flash(entity.getId());
		return white <= 0.0F ? was : OverlayTexture.pack(OverlayTexture.u(white), OverlayTexture.v(false));
	}

	private static void tick(Minecraft minecraft) {
		ticks++;
		if (pushTicks > 0 && ++pushAge >= pushTicks) {
			pushTicks = 0;
		}
		if (!STRUCK.isEmpty()) {
			long now = Util.getMillis();
			STRUCK.values().removeIf(at -> now - at > FLASH_MS * 4L);
		}
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		// your heavy: a soft dip while it's held back, the full one as it's let go (it lands a few ticks later)
		HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
		if (hold != null && hold.released() < 0L && player.level().getGameTime() - hold.start() > HeavyHold.CATCH) {
			MusicFilter.holding();
		}
		if (hold != null && hold.released() >= 0L && hold.released() != heavyReleased) {
			heavyReleased = hold.released();
			if (player.level().getGameTime() - hold.released() <= 2L) {
				MusicFilter.dip(Math.max(1, hold.left()));
			}
		}
	}

	/** With the hurt bob: the finishing push moves the view in a touch. */
	public static void applyCamera(PoseStack poseStack, float partialTicks) {
		heavyCamera(poseStack, partialTicks);
		float depth = push(partialTicks);
		if (depth > 0.0F) {
			poseStack.translate(0.0F, 0.0F, depth);
		}
	}

	/**
	 * How far the finishing push has moved the view in just now (blocks, 0 when it isn't): your own body drawn in first
	 * person stays where it stands, so a boxer's fists are brought along with it ({@code BoxingFirstPerson}).
	 */
	public static float push(float partialTicks) {
		if (pushTicks <= 0) {
			return 0.0F;
		}
		float age = pushAge + partialTicks;
		float k = age < PUSH_IN ? age / PUSH_IN : (1.0F - (age - PUSH_IN) / Math.max(1.0F, pushTicks - PUSH_IN));
		k = Mth.clamp(k, 0.0F, 1.0F);
		return Math.max(0.0F, pushDepth * k * k * Math.min(1.0F, ScreenShake.intensity())
			* (com.jaymospowers.client.MotionSettings.reduced() ? com.jaymospowers.client.MotionSettings.REDUCED_SHARE : 1.0F));
	}

	/** Tilt back as the arm loads, pass through level on release and settle after contact. */
	private static void heavyCamera(PoseStack pose, float partialTicks) {
		Minecraft game = Minecraft.getInstance();
		LocalPlayer player = game.player;
		if (player == null || !game.options.getCameraType().isFirstPerson() || game.getCameraEntity() != player
			|| ScreenShake.intensity() <= 0.0F || !player.isAlive() || player.isUsingItem()) {
			return;
		}
		HeavyHold.Hold hold = player.getAttached(HeavyHold.HOLD);
		if (hold == null) {
			return;
		}
		float age = player.level().getGameTime() - hold.start() + partialTicks;
		float release = hold.released() < 0L ? age : hold.released() - hold.start();
		float tilt = swingTilt(age, release, hold.left());
		if (tilt != 0.0F) {
			float strength = Math.min(1.0F, ScreenShake.intensity()) * (MotionSettings.reduced() ? MotionSettings.REDUCED_SHARE : 1.0F);
			float side = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT ? 1.0F : -1.0F;
			pose.rotateDegrees(Axis.XP, tilt * strength);
			pose.rotateDegrees(Axis.ZP, side * 0.55F * tilt * strength);
		}
	}

	static float swingTilt(float age, float release, int left) {
		float load = ease((Math.min(age, release) - Fighting.HOLD_TICKS) / 8.0F);
		float since = age - release;
		if (since <= 0.0F) {
			return -0.65F * load;
		}
		if (load <= 0.0F || left <= 0 || since >= left + 5.0F) {
			return 0.0F;
		}
		float peak = 0.55F + 0.65F * load;
		return since < left ? Mth.lerp(ease(since / left), -0.65F * load, peak)
			: peak * (1.0F - ease((since - left) / 5.0F));
	}

	private static float ease(float t) {
		t = Mth.clamp(t, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}
}
