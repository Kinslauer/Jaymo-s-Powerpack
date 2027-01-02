package com.jaymospowers.client.wet;

import com.jaymospowers.client.KneelLegs;
import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.core.wet.ArmourWashing;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.player.Player;

/**
 * Washing a piece of armour in water ({@link ArmourWashing}), drawn for everyone. How high the water's top is over the
 * feet ({@link ArmourWashing#surfaceAbove}) decides the pose:
 * <ul>
 * <li>at the feet or below them (a puddle, the bank of a river or a pond): down on one knee, the left, right foot planted,
 * leaning in and reaching down to it, further the lower it is;</li>
 * <li>wading, shin to thigh deep: standing, legs straight, bent over from the hips to the water, less the deeper it is;</li>
 * <li>at the chest: upright, the piece washed just in front.</li>
 * </ul>
 * Both hands hold the piece and dip it, once every {@link ArmourWashing#DIP_TICKS} on the server's own beat
 * ({@link ArmourWashing#dipping}), so each splash the server sends comes as it goes in: down into the water with the
 * shoulders following it in, a scrub at the bottom, then lifted out ahead. It eases in, and back up when the wash ends.
 */
public final class WashPose {
	/** Down into the pose, and back up (ticks). */
	static final float IN = 7.0F, OUT = 8.0F;
	/** The water's top under this height over the feet (blocks) and you kneel to it; over it you bend. */
	static final float KNEEL_UNDER = 0.45F;
	/** Kneeling: the lean (degrees) with the water at the knee's height, and with it a block below the feet. */
	static final float KNEEL_LEAN_HIGH = 38.0F, KNEEL_LEAN_LOW = 64.0F;
	/** Bending: the lean (degrees) with the water just over the ankles, and at the chest ({@link #CHEST}). */
	static final float BEND_LEAN_LOW = 72.0F, BEND_LEAN_HIGH = 8.0F, CHEST = 1.15F;
	/** Each dip: the shoulders go this much further down (degrees), the arms lift out ahead this far (radians). */
	static final float DIP_LEAN = 7.0F, LIFT = 0.6F;
	/** The scrub at the bottom of a dip: how fast (radians a tick) and how far (radians) the hands work side to side. */
	static final float SCRUB_RATE = 0.9F, SCRUB = 0.1F;
	/** How far the body sinks onto the knee (blocks); the hips over the feet standing (blocks). */
	static final float HIP = 0.75F;
	/** Bending, the knees give a little (radians). */
	static final float SOFT_KNEE = 0.18F;

	/** {@code down}: 0 standing to 1 in the pose; {@code kneel}: 0 bent over to 1 on the knee; {@code lean} (degrees); {@code dip} 0 to 1; {@code time} ticks. */
	public record Wash(float down, float kneel, float lean, float dip, float time) {
	}

	public static final RenderStateDataKey<Wash> KEY = RenderStateDataKey.create(() -> "jaymospowers:washing_armour");

	private static final class Track {
		float down, kneel = -1.0F, lean, dip;
		float since = -1.0F, releasedAt = -1.0F, releasedDown;
	}

	private static final Int2ObjectOpenHashMap<Track> TRACKS = new Int2ObjectOpenHashMap<>();

	private WashPose() {
	}

	public static void extract(Avatar entity, AvatarRenderState state, float partialTicks) {
		Track track = TRACKS.get(entity.getId());
		boolean washing = entity instanceof Player player && ArmourWashing.washing(player) && !player.isSwimming() && !player.isPassenger()
			&& !entity.isRemoved();
		if (!washing && track == null) {
			state.setData(KEY, null);
			return;
		}
		float now = entity.level().getGameTime() + partialTicks;
		if (washing) {
			Player player = (Player) entity;
			if (track == null) {
				track = new Track();
				TRACKS.put(entity.getId(), track);
			}
			if (track.since < 0.0F || track.releasedAt >= 0.0F) {
				// (back in from part way up: carry on from there)
				track.since = now - IN * (track.releasedAt >= 0.0F ? track.down : 0.0F);
				track.releasedAt = -1.0F;
			}
			float h = ArmourWashing.surfaceAbove(player);
			if (Float.isNaN(h)) {
				h = 0.0F;
			}
			float kneel = h < KNEEL_UNDER ? 1.0F : 0.0F;
			float lean = kneel > 0.5F ? Mth.clampedMap(h, -1.0F, KNEEL_UNDER, KNEEL_LEAN_LOW, KNEEL_LEAN_HIGH)
				: Mth.clampedMap(h, KNEEL_UNDER, CHEST, BEND_LEAN_LOW, BEND_LEAN_HIGH);
			if (track.kneel < 0.0F) {
				track.kneel = kneel;
				track.lean = lean;
			}
			track.kneel = Mth.lerp(0.2F, track.kneel, kneel);
			track.lean = Mth.lerp(0.2F, track.lean, lean);
			track.down = PoseBlend.smooth((now - track.since) / IN);
			track.dip = ArmourWashing.dipping(player.getTicksUsingItem() + partialTicks);
			state.isCrouching = false;
			state.setData(KEY, new Wash(track.down, track.kneel, track.lean, track.dip, now));
			return;
		}
		// done: back up, from however far down they were
		if (track.releasedAt < 0.0F) {
			track.releasedAt = now;
			track.releasedDown = track.down;
		}
		float up = (now - track.releasedAt) / OUT;
		if (up >= 1.0F || entity.isRemoved()) {
			TRACKS.remove(entity.getId());
			state.setData(KEY, null);
			return;
		}
		track.down = track.releasedDown * (1.0F - PoseBlend.smooth(up));
		track.dip *= 0.85F;
		state.setData(KEY, new Wash(track.down, track.kneel, track.lean, track.dip, now));
	}

	/** After the body faces its way: sunk onto the knee (kneeling), leaning in from the hips, deeper at each dip. */
	public static void rotate(AvatarRenderState state, PoseStack poseStack) {
		Wash wash = state.getData(KEY);
		if (wash == null || state.deathTime > 0.0F) {
			return;
		}
		poseStack.translate(0.0F, -KneelLegs.sink(wash.kneel() * wash.down(), KneelLegs.UP_THIGH, KneelLegs.UP_KNEE, KneelLegs.DOWN_THIGH, KneelLegs.DOWN_KNEE), 0.0F);
		poseStack.translate(0.0F, HIP, 0.0F);
		poseStack.rotate(Axis.XP.rotationDegrees(-lean(wash) * wash.down()));
		poseStack.translate(0.0F, -HIP, 0.0F);
	}

	/** After the model animates: the legs kneeling or standing under the lean, both hands dipping the piece. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h) || state.deathTime > 0.0F) {
			return;
		}
		Wash wash = state.getData(KEY);
		if (wash == null) {
			return;
		}
		float k = Mth.clamp(wash.down(), 0.0F, 1.0F);
		float kneel = Mth.clamp(wash.kneel(), 0.0F, 1.0F);
		float pitch = lean(wash) * Mth.DEG_TO_RAD;
		blend(h.body, 0.0F, 0.0F, 0.0F, k);
		// the legs as the world sees them, so they stay where they are under the lean: on the knee, the right foot planted
		// and the left knee down (KneelLegs); bent over, straight down from the hips, the knees soft
		float right = Mth.lerp(kneel, 0.0F, KneelLegs.UP_THIGH) - pitch;
		float left = Mth.lerp(kneel, 0.0F, KneelLegs.DOWN_THIGH) - pitch;
		blend(h.rightLeg, right, 0.1F, 0.0F, k);
		blend(h.leftLeg, left, -0.1F, 0.0F, k);
		KneelLegs.want(state, Mth.lerp(kneel, SOFT_KNEE, KneelLegs.UP_KNEE) * k, Mth.lerp(kneel, SOFT_KNEE, KneelLegs.DOWN_KNEE) * k);
		// both hands on the piece: straight down to the water at the bottom of the dip, lifted out ahead at the top,
		// working it side to side while it's under
		float arms = -pitch - LIFT * (1.0F - wash.dip());
		float scrub = Mth.sin(wash.time() * SCRUB_RATE) * SCRUB * wash.dip();
		blend(h.rightArm, arms, -0.25F + scrub, 0.05F, k);
		blend(h.leftArm, arms, 0.25F + scrub, -0.05F, k);
		// the head keeps looking where the player looks, not down past it with the lean
		blend(h.head, Math.max(h.head.xRot - pitch, -0.7F), h.head.yRot, h.head.zRot, k);
	}

	/** In first person, how far the held piece drops into the water at the bottom of a dip, and goes out ahead (blocks). */
	static final float VIEW_DROP = 0.28F, VIEW_AHEAD = 0.12F;

	/** Your own view: the piece you wash dipped down out of sight and lifted back up, on the same beat. */
	public static void firstPerson(Player player, PoseStack poseStack, float partialTicks) {
		float dip = ArmourWashing.dipping(player.getTicksUsingItem() + partialTicks);
		poseStack.translate(0.0F, -VIEW_DROP * dip, -VIEW_AHEAD * dip);
	}

	private static float lean(Wash wash) {
		return wash.lean() + DIP_LEAN * wash.dip();
	}

	private static void blend(ModelPart part, float x, float y, float z, float k) {
		part.xRot = Mth.lerp(k, part.xRot, x);
		part.yRot = Mth.lerp(k, part.yRot, y);
		part.zRot = Mth.lerp(k, part.zRot, z);
	}
}
