package com.jaymospowers.client.power.nanite.look;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SplittableRandom;
import com.jaymospowers.client.power.nanite.cloud.CloudRegistry;
import com.jaymospowers.client.power.nanite.voxel.VoxelStretch;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The nano tool's other hand. When a block you dig with the nano tool breaks, what it drops pops out, and your other
 * arm darts out to it as a chain of its own cubes (the grapple arm's way, see VoxelStretch), grips it in mid-air and
 * pulls it back in, where it shrinks into your hand with the game's pickup sound. In first person the arm shoots out
 * from the other bottom corner of the screen, so your tool hand keeps digging the whole time.
 *
 * Only the look of it: the world has already put the drop in your inventory when the block broke (see DropGrab), so
 * nothing here slows digging down. Dig faster than the arm can go out and back, and it goes straight on to the next
 * drop: the one it had shrinks away where it is (it's yours already).
 */
public final class GrabLook {
	private GrabLook() {
	}

	/** The arm darts out (ticks), holds on for a moment, and pulls back in. */
	public static final float OUT = 3.0F;
	public static final float GRIP = 1.0F;
	public static final float BACK = 4.0F;
	public static final float TOTAL = OUT + GRIP + BACK;
	/** How long a drop the arm left behind (it went straight on to the next) takes to shrink away (ticks). */
	public static final float CUT = 2.0F;
	/** How high a drop pops up out of the broken block before the hand catches it (blocks). */
	public static final double HOP = 0.2;
	/** How far above its spot a drop's middle is, lying there the way dropped items do (blocks). */
	public static final double MIDDLE = 0.29;

	/**
	 * @param reach how far out the arm is: 0 in, 1 all the way to the drop
	 * @param target where the hand reaches for (the middle of the drop, where it catches it)
	 * @param left the grabbing arm is the left one (your other arm: the left for right-handed players)
	 * @param held the hand has the drop (it's being carried back); before that it's still popping out of the block
	 * @param size how big the carried drop still is (it shrinks into the hand at the very end)
	 * @param items what it's grabbing
	 * @param time a steady clock (seconds), for the chain's twist and its light
	 * @param wave how much the chain still whips (just thrown out)
	 * @param age how far into the grab (ticks)
	 * @param seed for the drop's own spin
	 * @param spot where the drop popped out
	 * @param hand the carried drops ready to draw in the hand (third person), or null
	 */
	public record Pose(float reach, Vec3 target, boolean left, boolean held, float size, List<ItemStack> items, float time, float wave,
		float age, int seed, Vec3 spot, @Nullable List<ItemStackRenderState> hand) {
		public static final Pose OFF = new Pose(0.0F, Vec3.ZERO, false, false, 0.0F, List.of(), 0.0F, 0.0F, 0.0F, 0, Vec3.ZERO, null);

		/** Is the arm out at all? */
		public boolean any() {
			return this.reach > 0.001F;
		}

		/** Is the grab on at all (the arm out, or the drop still popping out before the arm gets going)? */
		public boolean on() {
			return !this.items.isEmpty();
		}
	}

	/** A drop the arm left where it was (it went on to the next one): it shrinks away there. */
	public record Fade(Vec3 at, List<ItemStack> items, double start, int seed) {
	}

	private static final class Grab {
		final double start;
		final Vec3 spot;
		final List<ItemStack> items;
		/** How far out the arm already was when this grab started (it was still out for the one before). */
		final float from;
		final int seed;
		boolean gripped;
		boolean done;

		Grab(final double start, final Vec3 spot, final List<ItemStack> items, final float from, final int seed) {
			this.start = start;
			this.spot = spot;
			this.items = items;
			this.from = from;
			this.seed = seed;
		}

		Vec3 target() {
			return this.spot.add(0.0, HOP + MIDDLE, 0.0);
		}
	}

	private static final class State {
		@Nullable Grab grab;
		final List<Fade> fades = new ArrayList<>();
	}

	private static final Map<Integer, State> STATES = new HashMap<>();

	/** A block this player dug with the nano tool broke, and these drops went into their inventory from {@code spot}. */
	public static void start(final int playerId, final Vec3 spot, final List<ItemStack> items) {
		final ClientLevel level = Minecraft.getInstance().level;
		if (level == null || items.isEmpty()) {
			return;
		}
		final State state = STATES.computeIfAbsent(playerId, id -> new State());
		final double now = level.getGameTime();
		final Entity player = level.getEntity(playerId);
		float from = 0.0F;
		final Grab old = state.grab;
		if (old != null && !old.done) {
			// still busy with the last one: straight on to this one, from as far out as the arm already is
			final float t = (float) (now - old.start);
			from = reach(old, t);
			Vec3 at = old.spot.add(0.0, hop(t) + MIDDLE, 0.0);
			if (t >= OUT && player != null) {
				// it was in the hand on its way back: about where the hand is now
				final Vec3 shoulder = player.position().add(0.0, player.getBbHeight() * 0.78, 0.0);
				at = shoulder.add(old.target().subtract(shoulder).scale(from));
			}
			state.fades.add(new Fade(at, old.items, now, old.seed));
			old.done = true;
			pickupSound(level, at);
		}
		state.grab = new Grab(now, spot, List.copyOf(items), from, playerId * 31 + (int) (now % 100000L));
	}

	/** Where this player's grab is right now (for drawing). */
	public static Pose update(final Player player, final float partialTicks) {
		final State state = STATES.get(player.getId());
		final Grab grab = state != null ? state.grab : null;
		if (grab == null || grab.done) {
			return Pose.OFF;
		}
		final double clock = player.level().getGameTime() + (double) partialTicks;
		final float t = Math.max(0.0F, (float) (clock - grab.start));
		if (t >= TOTAL) {
			return Pose.OFF;
		}
		final boolean held = t >= OUT;
		final float shrinkFrom = TOTAL - BACK * 0.35F;
		final float size = t > shrinkFrom ? Mth.clamp((TOTAL - t) / (TOTAL - shrinkFrom), 0.0F, 1.0F) : 1.0F;
		final float wave = t < OUT ? 0.45F * (1.0F - t / OUT) : 0.0F;
		final boolean left = player.getMainArm() == HumanoidArm.RIGHT;
		final float time = (float) ((clock % 72000.0) / 20.0);
		return new Pose(reach(grab, t), grab.target(), left, held, size, grab.items, time, wave, t, grab.seed, grab.spot, null);
	}

	/** The same, with the carried drops made ready to draw in the hand (third person: the game's way of holding an item). */
	public static Pose withHand(final Pose pose, final Player player) {
		if (!pose.held() || pose.items().isEmpty()) {
			return pose;
		}
		final List<ItemStackRenderState> hand = new ArrayList<>(pose.items().size());
		final ItemDisplayContext context = pose.left() ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
		for (ItemStack stack : pose.items()) {
			final ItemStackRenderState drawn = new ItemStackRenderState();
			Minecraft.getInstance().getItemModelResolver().updateForLiving(drawn, stack, context, player);
			hand.add(drawn);
		}
		return new Pose(pose.reach(), pose.target(), pose.left(), pose.held(), pose.size(), pose.items(), pose.time(), pose.wave(), pose.age(),
			pose.seed(), pose.spot(), hand);
	}

	/** How high a drop has popped up out of the block this far into the grab (blocks). */
	public static double hop(final float t) {
		final float k = Mth.clamp(t / OUT, 0.0F, 1.0F);
		return HOP * k * (2.0F - k);
	}

	/** How far out the arm is this far into a grab. */
	private static float reach(final Grab grab, final float t) {
		if (t < OUT) {
			// fast out of the shoulder, easing in as the hand gets there
			final float k = 1.0F - Mth.clamp(t / OUT, 0.0F, 1.0F);
			return grab.from + (1.0F - grab.from) * (1.0F - k * k * k);
		}
		if (t < OUT + GRIP) {
			return 1.0F;
		}
		if (t < TOTAL) {
			final float k = 1.0F - (t - OUT - GRIP) / BACK;
			return k * k * (3.0F - 2.0F * k);
		}
		return 0.0F;
	}

	/** Players with a grab (or a drop shrinking away) right now. */
	public static Set<Integer> players() {
		return STATES.keySet();
	}

	/** This player's drops shrinking away where the arm left them. */
	public static List<Fade> fades(final int playerId) {
		final State state = STATES.get(playerId);
		return state != null ? state.fades : List.of();
	}

	/** Every tick: the hand closing on a drop, the pickup sound as it goes in, and forgetting finished grabs. */
	public static void tick(final Minecraft minecraft) {
		final ClientLevel level = minecraft.level;
		if (level == null) {
			STATES.clear();
			return;
		}
		final double now = level.getGameTime();
		final Iterator<Map.Entry<Integer, State>> it = STATES.entrySet().iterator();
		while (it.hasNext()) {
			final Map.Entry<Integer, State> entry = it.next();
			final State state = entry.getValue();
			state.fades.removeIf(fade -> now - fade.start() > CUT + 1.0 || now < fade.start());
			final Grab grab = state.grab;
			if (grab != null && !grab.done) {
				final double t = now - grab.start;
				final Entity player = level.getEntity(entry.getKey());
				if (t < -20.0 || t > TOTAL + 20.0 || player == null) {
					grab.done = true; // (the clock jumped, or they're gone)
				} else {
					if (t >= OUT && !grab.gripped) {
						grab.gripped = true;
						grip(level, grab.target(), grab.seed);
					}
					if (t >= TOTAL) {
						grab.done = true;
						pickupSound(level, player.position().add(0.0, player.getBbHeight() * 0.55, 0.0));
					}
				}
			}
			if ((state.grab == null || state.grab.done) && state.fades.isEmpty()) {
				it.remove();
			}
		}
	}

	public static void clear() {
		STATES.clear();
	}

	/** The hand's nanites closing around the drop: a few flick out round it and are gone. */
	private static void grip(final ClientLevel level, final Vec3 at, final int seed) {
		final SplittableRandom random = new SplittableRandom(seed * 7919L + level.getGameTime());
		final int[] colors = {0xFF20252B, 0xFF2B3138, 0xFF363D46, 0xFF8E2CE1};
		for (int k = 0; k < 7; k++) {
			final double angle = random.nextDouble() * Math.PI * 2.0;
			final double rise = random.nextDouble() * 1.2 - 0.6;
			final double speed = 0.5 + 0.7 * random.nextDouble();
			final float vx = (float) (Math.cos(angle) * speed);
			final float vy = (float) (rise * speed);
			final float vz = (float) (Math.sin(angle) * speed);
			Dust.nanite(at.x, at.y, at.z, vx, vy, vz, 0.18F + 0.14F * (float) random.nextDouble(), colors[random.nextInt(colors.length)],
				0.5F / 16.0F * (0.35F + 0.3F * (float) random.nextDouble()), 0.0F, 6.0F, Dust.NO_FLOOR, -1, 0.0F, k == 0);
		}
	}

	/** The game's own pickup pop. */
	private static void pickupSound(final ClientLevel level, final Vec3 at) {
		level.playLocalSound(at.x, at.y, at.z, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.2F,
			(level.getRandom().nextFloat() - level.getRandom().nextFloat()) * 1.4F + 2.0F, false);
	}

	// ------------------------------------------------------------------ the arm

	/**
	 * The grabbing arm points straight at the drop while it's out (called after the game has posed the model, see
	 * ThrustPoseMixin), swinging back to the game's own pose as it comes in.
	 */
	public static void pose(final HumanoidModel<?> model, final HumanoidRenderState state, final Pose grab) {
		final ModelPart arm = model.getArm(grab.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
		final Vector3f spot = GrappleLook.inModel(state, grab.target()).sub(arm.x, arm.y, arm.z);
		final float length = spot.length();
		if (length < 1.0E-3F) {
			return;
		}
		spot.div(length);
		final float xRot = -(float) Math.acos(Mth.clamp(spot.y, -1.0F, 1.0F));
		final float yRot = (float) Math.atan2(-spot.x, -spot.z);
		final float w = Mth.clamp(grab.reach() * 3.0F, 0.0F, 1.0F);
		arm.xRot += (xRot - arm.xRot) * w;
		arm.yRot += Mth.wrapDegrees((yRot - arm.yRot) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * w;
		arm.zRot += (0.0F - arm.zRot) * w;
	}

	/** How far out the grabbing arm reaches (model pixels from its shoulder joint to the end of the hand). */
	public static float length(final HumanoidRenderState state, final ModelPart arm, final Pose grab) {
		final float distance = GrappleLook.inModel(state, grab.target()).sub(arm.x, arm.y, arm.z).length();
		return GrappleLook.ARM_LENGTH + Math.max(0.0F, distance - GrappleLook.ARM_LENGTH) * grab.reach();
	}

	/**
	 * How far the grabbing arm of this model is stretched out right now, and which parts stretch (see
	 * GrappleLook.reach). Null when it isn't out far enough to need stretching. Call after the model has been posed.
	 */
	public static VoxelStretch.@Nullable Reach reach(final Model model, final Object state) {
		if (!(state instanceof FabricRenderState data) || !(state instanceof HumanoidRenderState humanoid) || !(model instanceof HumanoidModel<?> body)) {
			return null;
		}
		final Pose grab = data.getData(CloudRegistry.GRAB);
		if (grab == null || !grab.any()) {
			return null;
		}
		final ModelPart arm = body.getArm(grab.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
		final float length = length(humanoid, arm, grab);
		if (length < GrappleLook.ARM_LENGTH + 0.5F) {
			return null;
		}
		final Set<ModelPart> parts = new HashSet<>();
		GrappleLook.collect(arm, parts);
		return new VoxelStretch.Reach(parts, length, grab.wave(), grab.time(), false, true);
	}

	/**
	 * How far past its normal place a hand is right now, out at the end of a stretched arm (model pixels along the arm;
	 * 0 for a hand that isn't out). Whatever is in that hand goes along with it (see HandStretchMixin).
	 */
	public static float handOut(final HumanoidModel<?> model, final HumanoidRenderState state, final HumanoidArm side) {
		if (!(state instanceof FabricRenderState data)) {
			return 0.0F;
		}
		final Pose grab = data.getData(CloudRegistry.GRAB);
		if (grab != null && grab.any() && (grab.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT) == side) {
			return Math.max(0.0F, length(state, model.getArm(side), grab) - GrappleLook.ARM_LENGTH);
		}
		final GrappleLook.Pose grapple = data.getData(CloudRegistry.GRAPPLE);
		if (grapple != null && grapple.any() && (grapple.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT) == side) {
			final ModelPart arm = model.getArm(side);
			final float distance = GrappleLook.inModel(state, grapple.anchor()).sub(arm.x, arm.y, arm.z).length();
			return Math.max(0.0F, distance - GrappleLook.ARM_LENGTH) * grapple.reach();
		}
		return 0.0F;
	}
}
