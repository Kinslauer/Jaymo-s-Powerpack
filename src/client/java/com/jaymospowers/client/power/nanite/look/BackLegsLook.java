package com.jaymospowers.client.power.nanite.look;

import com.jaymospowers.client.power.nanite.NanoSettings;
import com.jaymospowers.power.nanite.form.BackLegs;
import com.jaymospowers.power.nanite.form.SuitColors;
import com.jaymospowers.power.nanite.net.NanoPayloads;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The four legs out of your back, drawn (Andy's nanite suit picks x1, x2, 2026-12-16; the rules are {@link BackLegs}).
 * <p>
 * Pouring out (x2, about half a second): four streams of the swarm's cubes pour out from between your shoulders along where
 * the legs will stand, then, root first, the streams lock into solid beams of packed cubes, and the tips harden into points
 * last. Going in, the same backwards: the points soften, the beams loosen into streams and run back in.
 * <p>
 * Out, each leg arches up over your shoulder and down to a foot planted round you; the feet stay put as you walk and step
 * after you two at a time, like a spider's. A strike (x4, x5) flicks a leg's point into its foe and back; a tug (x7) holds two
 * points on the foe's hands, trembling; a hold against a shove (x3) spreads and digs the feet in, the light flaring down the
 * legs. Hanging on a wall or under a ceiling (r2) the four feet hold the face. Past their toughness they burst into loose cubes
 * (x8), which then tumble edge over edge back over the ground to you while they're gone (r1); a torn suit plate (s7) comes back
 * the same way.
 * <p>
 * Out in the world's own pass (as {@link NaniteTail}), so it shows whoever draws your body; in first person the cubes right at
 * your eye are left out. Costs per player in view: about 4 x 30 beam cubes, 4 x 36 stream cubes only while pouring; half the
 * stream in low-end mode.
 */
public final class BackLegsLook {
	private BackLegsLook() {
	}

	/** One body pixel, in blocks (the player model is drawn at 0.9375). */
	private static final float PX = 0.9375F / 16.0F;
	/** How long the pour takes (seconds), and how much quicker when they burst out to save you. */
	private static final float POUR = BackLegs.POUR_TICKS / 20.0F, CRISIS_QUICKER = 2.0F;
	/** A strike's flick out and back, a hold's dig-in, and a tug's grip shown after the last pull (seconds). */
	private static final float STRIKE = 0.3F, BRACE = 0.35F, TUG = 0.6F;
	/** A foot steps once it's this far (blocks, at your size) from where it should stand; a step takes this long (seconds). */
	private static final float STEP_FAR = 0.75F, STEP_TIME = 0.16F, STEP_LIFT = 0.35F;
	/** The burst (x8): how many loose cubes, how long they fly (seconds); and how many crawl back over the ground. */
	private static final int BURST_CUBES = 120, CRAWL_CUBES = 36;
	private static final float BURST_TIME = 1.1F;
	/** A leg's thickness at its root and before the point (pixels, half). */
	private static final float ROOT = 1.6F, BEFORE_POINT = 0.9F;
	/** Where the point starts (share of the leg). */
	private static final float POINT = 0.84F;

	/**
	 * Where each leg's foot stands, round you (blocks at your size: to your right, forward): the upper pair beside you, the
	 * lower pair behind; and which side of you its root is.
	 */
	private static final float[][] FEET = {{-1.05F, -0.15F}, {1.05F, -0.15F}, {-0.8F, -0.95F}, {0.8F, -0.95F}};

	private static final class Legs {
		float out;
		float time = Float.NaN;
		float quickUntil;
		final float[] strikeAt = {-9.0F, -9.0F, -9.0F, -9.0F};
		final int[] strikeTarget = {-1, -1, -1, -1};
		float braceAt = -9.0F, burstAt = -9.0F, tugAt = -9.0F;
		int tugTarget = -1;
		final double[][] foot = new double[4][3];
		final double[][] stepFrom = new double[4][3];
		final float[] stepAt = {-9.0F, -9.0F, -9.0F, -9.0F};
		boolean laid;
		/** The legs as last drawn (root, knee, foot each), for the burst. */
		final double[][] last = new double[12][3];
		boolean hadLast;
	}

	private static final Map<Integer, Legs> LEGS = new HashMap<>();

	/** Gone with the world. */
	public static void clear() {
		LEGS.clear();
	}

	/** What the world says the legs did ({@link NanoPayloads.LegFx}). */
	public static void fx(final NanoPayloads.LegFx fx) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		final float now = seconds(minecraft, 0.0F);
		final Legs legs = LEGS.computeIfAbsent(fx.playerId(), id -> new Legs());
		final int leg = Math.floorMod(fx.leg(), 4);
		switch (fx.kind()) {
			case NanoPayloads.LegFx.STRIKE -> {
				legs.strikeAt[leg] = now;
				legs.strikeTarget[leg] = fx.target();
			}
			case NanoPayloads.LegFx.BRACE -> legs.braceAt = now;
			case NanoPayloads.LegFx.BURST -> {
				legs.burstAt = now;
				legs.out = 0.0F;
			}
			case NanoPayloads.LegFx.TUG -> {
				legs.tugAt = now;
				legs.tugTarget = fx.target();
			}
			case NanoPayloads.LegFx.CRISIS -> legs.quickUntil = now + 1.5F;
			default -> {
			}
		}
	}

	private static float seconds(final Minecraft minecraft, final float partial) {
		return minecraft.level == null ? 0.0F : (float) (((minecraft.level.getGameTime() % 2000000L) + partial) / 20.0);
	}

	private static float smooth(final float x) {
		final float t = Mth.clamp(x, 0.0F, 1.0F);
		return t * t * (3.0F - 2.0F * t);
	}

	private static float hi(final int color) {
		return (float) (color >>> 16);
	}

	private static float lo(final int color) {
		return (float) (color & 0xFFFF);
	}

	private static int color(final float hi, final float lo) {
		return (int) hi << 16 | (int) lo;
	}

	/** Every frame, in the world's pass: move every player's legs on, and draw them. */
	public static void draw(final LevelRenderContext context) {
		final Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || !NanoSettings.enabled) {
			LEGS.clear();
			return;
		}
		final float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		final float now = seconds(minecraft, partial);
		final Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		final boolean firstPerson = minecraft.options.getCameraType().isFirstPerson();
		final List<float[]> solids = new ArrayList<>();
		final List<float[]> glows = new ArrayList<>();
		final Set<Integer> seen = new HashSet<>();
		for (AbstractClientPlayer player : minecraft.level.players()) {
			if (player.distanceToSqr(eye) > 64.0 * 64.0) {
				continue;
			}
			final boolean mine = firstPerson && player == minecraft.player;
			if (step(player, partial, now, eye, mine, solids, glows)) {
				seen.add(player.getId());
			}
			if (!player.isInvisible() && !player.isSpectator()) {
				loose(player, partial, now, new Sink(eye, mine, minecraft.getEntityRenderDispatcher().getPackedLightCoords(player, partial), solids, glows));
			}
		}
		LEGS.keySet().removeIf(id -> !seen.contains(id));
		if (solids.isEmpty() && glows.isEmpty()) {
			return;
		}
		final com.mojang.blaze3d.vertex.PoseStack poseStack = context.poseStack();
		if (!solids.isEmpty()) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.entityCutout(com.jaymospowers.client.power.nanite.cloud.CloudDraw.WHITE),
				(pose, buffer) -> {
					final float[] a = new float[9];
					for (float[] c : solids) {
						System.arraycopy(c, 3, a, 0, 9);
						NanoCubes.box(buffer, pose, c[0], c[1], c[2], a, color(c[12], c[13]), (int) c[14]);
					}
				});
		}
		if (!glows.isEmpty() && NanoSettings.glow) {
			context.submitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.lightning(), (pose, buffer) -> {
				final org.joml.Matrix4f m = pose.pose();
				final org.joml.Vector3f c = new org.joml.Vector3f(), d = new org.joml.Vector3f();
				final float[] a = new float[9];
				for (float[] g : glows) {
					m.transformPosition(g[0], g[1], g[2], c);
					for (int j = 0; j < 3; j++) {
						m.transformDirection(g[3 + j * 3], g[4 + j * 3], g[5 + j * 3], d);
						a[j * 3] = d.x;
						a[j * 3 + 1] = d.y;
						a[j * 3 + 2] = d.z;
					}
					Glow.box(buffer, c.x, c.y, c.z, a, color(g[12], g[13]));
				}
			});
		}
	}

	/** One player's legs this frame; whether there's anything of them to keep. */
	private static boolean step(final AbstractClientPlayer player, final float partial, final float now, final Vec3 eye, final boolean mine,
		final List<float[]> solids, final List<float[]> glows) {
		final boolean want = BackLegs.four(player);
		final boolean scattered = BackLegs.scattered(player);
		Legs legs = LEGS.get(player.getId());
		if (legs == null) {
			if (!want && !scattered) {
				return false;
			}
			legs = new Legs();
			// first seen with them already out (just come into view): no pour to show
			legs.out = want ? 1.0F : 0.0F;
			LEGS.put(player.getId(), legs);
		}
		final float dt = Float.isNaN(legs.time) ? 0.0F : Mth.clamp(now - legs.time, 0.0F, 0.1F);
		legs.time = now;
		final float rate = dt / POUR * (now < legs.quickUntil ? CRISIS_QUICKER : 1.0F);
		legs.out = want ? Math.min(1.0F, legs.out + rate) : Math.max(0.0F, legs.out - rate);
		final boolean hidden = player.isInvisible() || player.isSpectator() || player.isSleeping();
		final int light = Minecraft.getInstance().getEntityRenderDispatcher().getPackedLightCoords(player, partial);
		final float energy = Math.max(0.35F, com.jaymospowers.client.power.nanite.NanoLook.energy(player));
		final int colors = SuitColors.of(player);
		final int plates = SuitColors.platePaint(colors, com.jaymospowers.power.nanite.form.Looks.style(com.jaymospowers.power.nanite.form.Looks.of(player)));
		final int lights = SuitColors.lightPaint(colors, com.jaymospowers.power.nanite.form.Looks.style(com.jaymospowers.power.nanite.form.Looks.of(player)));
		final Sink sink = new Sink(eye, mine, light, solids, glows);
		final boolean bursting = now - legs.burstAt < BURST_TIME;
		if (!hidden && bursting && legs.hadLast) {
			burst(player, legs, now, plates, lights, energy, sink);
		}
		if (!hidden && scattered) {
			crawl(player, legs, partial, now, plates, sink);
		}
		if (legs.out > 0.0F) {
			place(player, legs, partial, now, dt);
			if (!hidden) {
				for (int i = 0; i < 4; i++) {
					leg(player, legs, i, now, plates, lights, energy, sink);
				}
			}
		} else {
			legs.laid = false;
		}
		return want || scattered || legs.out > 0.0F || bursting;
	}

	// ---------------------------------------------------------------- where the legs stand

	/** Every leg's root, knee and foot this frame (world), into {@code legs.last}. */
	private static void place(final Player player, final Legs legs, final float partial, final float now, final float dt) {
		final Vec3 at = player.getPosition(partial);
		final float scale = player.getScale();
		final float yaw = Mth.rotLerp(partial, player.yBodyRotO, player.yBodyRot) * Mth.DEG_TO_RAD;
		final double fx = -Mth.sin(yaw), fz = Mth.cos(yaw), rx = -Mth.cos(yaw), rz = -Mth.sin(yaw);
		final boolean lying = player.isVisuallySwimming() || player.isFallFlying() || player.isAutoSpinAttack();
		final double shoulders = (lying ? 0.45 : player.isCrouching() ? 1.05 : 1.3) * scale;
		final boolean hanging = BackLegs.hanging(player);
		final Direction wall = hanging ? wallBeside(player) : null;
		final boolean ceiling = hanging && wall == null;
		final boolean braced = now - legs.braceAt < BRACE;
		final float dig = braced ? Mth.sin((now - legs.braceAt) / BRACE * Mth.PI) : 0.0F;
		final boolean allOut = BackLegs.allOut(player);
		final double[] want = new double[3];
		// (Andy, 2026-12-16/17) the get-up, the shield wrap, the fall caught, the perch and the idle (client/limbs/LimbPose)
		com.jaymospowers.client.limbs.LimbPose.Frame limbs = com.jaymospowers.client.limbs.LimbPose.of(player, partial);
		if (limbs != null && limbs.kind() != com.jaymospowers.core.limbs.LimbLift.NANITE) {
			limbs = null;
		}
		final boolean rising = limbs != null && limbs.rising();
		for (int i = 0; i < 4; i++) {
			final double side = FEET[i][0] < 0 ? -1.0 : 1.0;
			final double upper = i < 2 ? 0.07 : -0.07;
			// the root: between your shoulders, a little out to its side, the upper pair higher
			double rootX = at.x - fx * 0.2 * scale + rx * side * 0.08 * scale;
			double rootY = at.y + shoulders + upper * scale;
			double rootZ = at.z - fz * 0.2 * scale + rz * side * 0.08 * scale;
			if (rising) {
				// getting up: from between the shoulders wherever the body is as it's lifted
				final Vec3 root = at.add(limbs.onBody(side * 0.08, 1.3 + upper, 0.2));
				rootX = root.x;
				rootY = root.y;
				rootZ = root.z;
			} else if (limbs != null && limbs.idle() > 0.0F) {
				// breathing
				rootY += 0.02 * scale * Mth.sin(limbs.time() * 0.1F) * limbs.idle();
			}
			final double spread = (1.0 + dig * 0.18) * (limbs == null ? 1.0 : 1.0 + 0.25 * limbs.perch());
			// where this foot should stand
			if (hanging && wall != null) {
				// on the wall: the feet hold the face round you, up and down it, left and right
				final double wx = wall.getStepX(), wz = wall.getStepZ();
				final double ax = -wz, az = wx;
				want[0] = at.x + wx * 0.45 * scale + ax * side * 0.75 * scale;
				want[1] = at.y + (i < 2 ? 1.6 : 0.1) * scale;
				want[2] = at.z + wz * 0.45 * scale + az * side * 0.75 * scale;
			} else if (ceiling) {
				want[0] = at.x + (rx * FEET[i][0] + fx * FEET[i][1]) * scale;
				want[1] = player.getBoundingBox().maxY + 0.05;
				want[2] = at.z + (rz * FEET[i][0] + fz * FEET[i][1]) * scale;
			} else if ((allOut || limbs != null && limbs.mood() > 0.5F && !limbs.ownView()) && i < 2 && !lying) {
				// all out: the upper pair stays raised, points out, ready
				final float sway = 0.08F * Mth.sin(now * 3.0F + i * 2.0F);
				want[0] = rootX + (rx * side * 1.0 + fx * (0.45 + sway)) * scale;
				want[1] = rootY + 0.35 * scale;
				want[2] = rootZ + (rz * side * 1.0 + fz * (0.45 + sway)) * scale;
			} else {
				final double ox = (rx * FEET[i][0] * spread + fx * FEET[i][1] * spread) * scale;
				final double oz = (rz * FEET[i][0] * spread + fz * FEET[i][1] * spread) * scale;
				final double ground = ground(player, at.x + ox, rootY, at.z + oz);
				if (lying || ground < at.y - 2.5 * scale) {
					// nothing under them (or swimming, flying): they hang folded behind you
					want[0] = rootX + (rx * side * 0.45 - fx * 0.7) * scale;
					want[1] = rootY - 0.7 * scale;
					want[2] = rootZ + (rz * side * 0.45 - fz * 0.7) * scale;
				} else {
					want[0] = at.x + ox;
					want[1] = ground - dig * 0.12 * scale;
					want[2] = at.z + oz;
				}
			}
			if (limbs != null) {
				limbFoot(player, limbs, i, side, at, want);
			}
			stepFoot(legs, i, want, now, scale, dt);
			if (limbs != null && (rising || limbs.wrap() > 0.0F || limbs.fall() > 0.0F)) {
				// planted, wrapped or reaching: no stepping, straight there
				System.arraycopy(want, 0, legs.foot[i], 0, 3);
				legs.stepAt[i] = -9.0F;
			}
			final double[] foot = footNow(legs, i, now, scale);
			// a strike or a tug takes the point off its foot and into the foe
			reach(player, legs, i, now, foot);
			final double[] root = legs.last[i * 3], knee = legs.last[i * 3 + 1], end = legs.last[i * 3 + 2];
			root[0] = rootX;
			root[1] = rootY;
			root[2] = rootZ;
			end[0] = foot[0];
			end[1] = foot[1];
			end[2] = foot[2];
			// the knee: up over the shoulder and out to its side, higher the further the foot is
			final double mx = (rootX + foot[0]) * 0.5, mz = (rootZ + foot[2]) * 0.5;
			final double far = Math.sqrt((foot[0] - rootX) * (foot[0] - rootX) + (foot[2] - rootZ) * (foot[2] - rootZ));
			knee[0] = mx + rx * side * 0.25 * scale;
			knee[1] = Math.max(rootY, foot[1]) + (0.35 + 0.3 * Math.min(1.5, far)) * scale;
			knee[2] = mz + rz * side * 0.25 * scale;
		}
		legs.hadLast = true;
		legs.laid = true;
	}

	/**
	 * (Andy's picks, 2026-12-17) Where foot {@code i} goes for the limbs' moments ({@code want} as worked out, moved): planted
	 * round the body to hoist it up (pushing off the ground for a kick, the upper pair crossed in front for the guard),
	 * wrapped round the front tumbling limp, reaching down for the ground in a fall; idle, a tip tapping, the footing
	 * shifting, a leg lifted and flexed, a ripple through it. Never on a creature: the free spot beside, or lifted clear.
	 */
	private static void limbFoot(final Player player, final com.jaymospowers.client.limbs.LimbPose.Frame f, final int i, final double side,
		final Vec3 at, final double[] want) {
		final double along = i < 2 ? -0.6 : 0.6;
		Vec3 goal = null;
		float weight = 1.0F;
		if (f.rising()) {
			weight = f.hoist();
			if (f.option() == 2 && i < 2) {
				goal = at.add(f.onBody(-side * 0.25, 1.1, -0.45));
			} else {
				goal = com.jaymospowers.client.limbs.LimbPose.planted(player, at.add(f.world(side * (f.option() >= 3 ? 0.75 : 1.05), 0.0, along)));
			}
		} else if (f.wrap() > 0.0F) {
			weight = f.wrap();
			goal = at.add(f.world(-side * 0.25, 0.6 + (i < 2 ? 0.4 : 0.0), -0.4));
		} else if (f.fall() > 0.0F) {
			weight = f.fall();
			goal = com.jaymospowers.client.limbs.LimbPose.planted(player, at.add(f.world(side * 0.9, -f.below(), along * 0.7)));
		} else if (f.idle() > 0.9F && f.fidget() >= 0 && f.mood() < 0.5F && f.fidget() % 4 == i) {
			final float k = f.fidgetAt(), bell = Mth.sin(Mth.PI * k);
			final double scale = player.getScale();
			switch ((f.fidget() / 4) % 4) {
				case 0 -> want[1] += 0.12 * scale * Math.abs(Mth.sin(3.0F * Mth.PI * k));
				case 1 -> {
					final double dx = want[0] - at.x, dz = want[2] - at.z, d = Math.max(1.0E-3, Math.sqrt(dx * dx + dz * dz));
					want[0] += dx / d * 0.2 * scale * bell;
					want[1] += 0.15 * scale * bell;
					want[2] += dz / d * 0.2 * scale * bell;
				}
				case 2 -> want[1] += 0.55 * scale * bell;
				default -> {
					want[0] += 0.03 * scale * Mth.sin(f.time() * 2.7F) * bell;
					want[2] += 0.03 * scale * Mth.cos(f.time() * 3.1F) * bell;
				}
			}
		}
		if (goal != null) {
			want[0] += (goal.x - want[0]) * weight;
			want[1] += (goal.y - want[1]) * weight;
			want[2] += (goal.z - want[2]) * weight;
		}
		final Vec3 foot = new Vec3(want[0], want[1], want[2]);
		if (com.jaymospowers.client.limbs.LimbPose.creatureAt(player, foot)) {
			final double dx = want[0] - at.x, dz = want[2] - at.z, d = Math.max(1.0E-3, Math.sqrt(dx * dx + dz * dz));
			final Vec3 beside = foot.add(-dz / d * side * 0.7, 0.0, dx / d * side * 0.7);
			if (!com.jaymospowers.client.limbs.LimbPose.creatureAt(player, beside)) {
				want[0] = beside.x;
				want[2] = beside.z;
			} else {
				want[1] += 0.8 * player.getScale();
			}
		}
	}

	/** Moves foot {@code i} toward where it should stand: planted until it's too far, then a quick step there (two at a time). */
	private static void stepFoot(final Legs legs, final int i, final double[] want, final float now, final float scale, final float dt) {
		final double[] foot = legs.foot[i];
		if (!legs.laid) {
			System.arraycopy(want, 0, foot, 0, 3);
			legs.stepAt[i] = -9.0F;
			return;
		}
		final boolean stepping = now - legs.stepAt[i] < STEP_TIME;
		final double dx = want[0] - foot[0], dy = want[1] - foot[1], dz = want[2] - foot[2];
		final double far = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (stepping) {
			// the step goes to where it should stand now
			System.arraycopy(want, 0, foot, 0, 3);
			return;
		}
		if (far > STEP_FAR * scale || far > 0.05 && far < 0.25 * scale) {
			// (the pairs across from each other step together: 0 with 3, 1 with 2)
			final int partner = 3 - i;
			final boolean otherPair = now - legs.stepAt[i == 0 || i == 3 ? 1 : 0] < STEP_TIME || now - legs.stepAt[i == 0 || i == 3 ? 2 : 3] < STEP_TIME;
			if (far > STEP_FAR * scale && !otherPair || far > 2.5 * scale) {
				System.arraycopy(foot, 0, legs.stepFrom[i], 0, 3);
				legs.stepAt[i] = now;
				if (now - legs.stepAt[partner] >= STEP_TIME) {
					System.arraycopy(legs.foot[partner], 0, legs.stepFrom[partner], 0, 3);
					legs.stepAt[partner] = now;
				}
				System.arraycopy(want, 0, foot, 0, 3);
			} else if (far < 0.25 * scale) {
				// a little off (the body turned in place): it slides there
				final double k = 1.0 - Math.exp(-dt * 12.0);
				foot[0] += dx * k;
				foot[1] += dy * k;
				foot[2] += dz * k;
			}
		}
	}

	/** Where foot {@code i} is drawn now: mid-step, on its way along an arc. */
	private static double[] footNow(final Legs legs, final int i, final float now, final float scale) {
		final float k = (now - legs.stepAt[i]) / STEP_TIME;
		final double[] foot = legs.foot[i];
		if (k >= 1.0F || k < 0.0F) {
			return new double[] {foot[0], foot[1], foot[2]};
		}
		final float e = smooth(k);
		final double[] from = legs.stepFrom[i];
		return new double[] {from[0] + (foot[0] - from[0]) * e, from[1] + (foot[1] - from[1]) * e + Mth.sin(k * Mth.PI) * STEP_LIFT * scale,
			from[2] + (foot[2] - from[2]) * e};
	}

	/** A strike's flick or a tug's grip: the point goes from its foot into the foe (and back). */
	private static void reach(final Player player, final Legs legs, final int i, final float now, final double[] foot) {
		float k = 0.0F;
		int target = -1;
		boolean tremble = false;
		final float struck = (now - legs.strikeAt[i]) / STRIKE;
		if (struck >= 0.0F && struck < 1.0F) {
			// out fast, back slower
			k = struck < 0.3F ? smooth(struck / 0.3F) : 1.0F - smooth((struck - 0.3F) / 0.7F);
			target = legs.strikeTarget[i];
		} else if (i < 2 && now - legs.tugAt < TUG && legs.tugTarget >= 0) {
			k = 1.0F;
			target = legs.tugTarget;
			tremble = true;
		}
		if (k <= 0.0F) {
			return;
		}
		final Entity foe = target >= 0 ? player.level().getEntity(target) : null;
		final double tx, ty, tz;
		if (foe != null) {
			// a tug holds its hands, a strike goes for its middle
			final Vec3 c = foe.position();
			tx = c.x;
			ty = c.y + foe.getBbHeight() * (tremble ? 0.55 : 0.6);
			tz = c.z;
		} else {
			final Vec3 look = player.getViewVector(1.0F);
			tx = player.getX() + look.x * 3.0;
			ty = player.getEyeY() + look.y * 3.0;
			tz = player.getZ() + look.z * 3.0;
		}
		final double shake = tremble ? 0.04 * Mth.sin(now * 60.0F + i * 2.0F) : 0.0;
		foot[0] += (tx - foot[0]) * k + shake;
		foot[1] += (ty - foot[1]) * k;
		foot[2] += (tz - foot[2]) * k - shake;
	}

	/** Which side of you a wall is, while hanging; null under a ceiling. */
	private static Direction wallBeside(final Player player) {
		final AABB box = player.getBoundingBox();
		for (Direction d : Direction.Plane.HORIZONTAL) {
			if (!player.level().noCollision(player, box.move(d.getStepX() * 0.15, 0.0, d.getStepZ() * 0.15).deflate(0.0, 0.1, 0.0))) {
				return d;
			}
		}
		return null;
	}

	/** The top of whatever is under a point, up to four blocks down (far below, when there's nothing). */
	private static double ground(final Player player, final double x, final double y, final double z) {
		final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
		for (int i = 0; i < 5; i++) {
			final BlockState state = player.level().getBlockState(pos);
			final VoxelShape shape = state.getCollisionShape(player.level(), pos);
			if (!shape.isEmpty()) {
				final double top = pos.getY() + shape.max(Direction.Axis.Y);
				if (top <= y + 0.01) {
					return top;
				}
			}
			pos.move(0, -1, 0);
		}
		return y - 100.0;
	}

	// ---------------------------------------------------------------- drawing

	/** The leg's line: a curve from the root up over the knee down to the point. */
	private static void along(final double[] root, final double[] knee, final double[] foot, final float s, final double[] at, final double[] way) {
		final double u = 1.0 - s;
		for (int j = 0; j < 3; j++) {
			at[j] = u * u * root[j] + 2.0 * u * s * knee[j] + s * s * foot[j];
			way[j] = 2.0 * u * (knee[j] - root[j]) + 2.0 * s * (foot[j] - knee[j]);
		}
		final double len = Math.sqrt(way[0] * way[0] + way[1] * way[1] + way[2] * way[2]);
		if (len < 1.0E-6) {
			way[0] = 0.0;
			way[1] = -1.0;
			way[2] = 0.0;
		} else {
			way[0] /= len;
			way[1] /= len;
			way[2] /= len;
		}
	}

	/**
	 * One leg. Pouring ({@code out} under a half), a stream of cubes reaching out along the line; then, root first, the
	 * stream locks into a solid beam; the point hardens last. A hold against a shove flares the light down it.
	 */
	private static void leg(final Player player, final Legs legs, final int i, final float now, final int plates, final int lights, final float energy,
		final Sink sink) {
		final double[] root = legs.last[i * 3], knee = legs.last[i * 3 + 1], foot = legs.last[i * 3 + 2];
		final float px = PX * player.getScale();
		final float out = legs.out;
		// the stream reaches out over the first 60%, the beam locks from the root from 40%, the point at the last
		final float reached = smooth(out / 0.6F);
		final float locked = Mth.clamp((out - 0.4F) / 0.5F, 0.0F, 1.0F) * POINT;
		final float pointed = Mth.clamp((out - 0.9F) / 0.1F, 0.0F, 1.0F);
		final int seed = player.getId() * 31 + i * 7;
		if (locked < POINT || pointed < 1.0F) {
			final double[] r = {-(root[2] - foot[2]), 0.0, root[0] - foot[0]};
			final CubeStream.Curve curve = (s, at, way) -> along(root, knee, foot, s, at, way);
			final int count = com.jaymospowers.client.LowEndMode.on() ? 18 : 36;
			final float fade = 1.0F - locked / POINT;
			CubeStream.draw(curve, new CubeStream.Look(count, ROOT * px * 1.3F, BEFORE_POINT * px, px, 0.4F, 1.0F), now, seed, (s, h) -> NanoCubes.shade(plates, h),
				energy, fade, reached, r, (s, cos, sin, h, pos) -> {
				}, new CubeStream.Sink() {
					@Override
					public void cube(final double x, final double y, final double z, final float[] a, final int c) {
						// the stream's cubes already locked into the beam aren't drawn twice
						if (locked <= 0.0F || streamS(root, knee, foot, x, y, z) >= locked) {
							sink.cube(x, y, z, a, c);
						}
					}

					@Override
					public void glow(final double x, final double y, final double z, final float[] a, final int c) {
						sink.glow(x, y, z, a, c);
					}
				});
		}
		if (locked <= 0.0F) {
			return;
		}
		// the beam: packed cubes along the line, each square to it, thinning to the point
		final double length = curveLength(root, knee, foot);
		final int slices = Math.max(6, Math.min(48, Mth.ceil(length / (px * 1.35F))));
		final double[] at = new double[3], way = new double[3], n1 = new double[3], n2 = new double[3];
		final float[] axes = new float[9];
		final float braceGlow = Math.max(0.0F, 1.0F - (now - legs.braceAt) / BRACE);
		for (int k = 0; k < slices; k++) {
			final float s = (k + 0.5F) / slices;
			if (s > locked && s < POINT || s >= POINT && pointed <= 0.0F) {
				continue;
			}
			along(root, knee, foot, s, at, way);
			frame(way, root, foot, n1, n2);
			float half;
			if (s < POINT) {
				half = Mth.lerp(s / POINT, ROOT, BEFORE_POINT) * px;
			} else {
				// the point: thinning to nothing, hardening in last
				half = Mth.lerp((s - POINT) / (1.0F - POINT), BEFORE_POINT, 0.12F) * px * pointed;
			}
			final float along = (float) (length / slices) * 0.5F * (1.0F - NanoCubes.GAP * 0.5F);
			for (int j = 0; j < 3; j++) {
				axes[j] = (float) n1[j] * half;
				axes[3 + j] = (float) way[j] * along;
				axes[6 + j] = (float) n2[j] * half;
			}
			final int h = NanoCubes.hash(seed, k, 3, 17);
			// every few cubes a darker joint, so the beam reads as packed plates
			final int shade = k % 4 == 0 ? darker(NanoCubes.shade(plates, h)) : NanoCubes.shade(plates, h);
			sink.cube(at[0], at[1], at[2], axes, shade);
			// the light in the seams: steady and faint, flaring down the leg when it holds
			if (energy > 0.0F && k % 4 == 0 && s < POINT) {
				final float flare = braceGlow * (float) Math.max(0.0, 1.0 - Math.abs(s - (1.0F - braceGlow)) * 3.0);
				for (int j = 0; j < 9; j++) {
					axes[j] *= j / 3 == 1 ? 0.35F : 1.12F;
				}
				sink.glow(at[0], at[1], at[2], axes, Glow.color((0.22F + 0.6F * flare) * energy, 0.2F + 0.5F * flare, 0.0F, lights));
			}
		}
	}

	/** Roughly how far down the leg a point is (0 root, 1 point): by its nearest sample. */
	private static float streamS(final double[] root, final double[] knee, final double[] foot, final double x, final double y, final double z) {
		final double[] at = new double[3], way = new double[3];
		float best = 0.0F;
		double bestD = Double.MAX_VALUE;
		for (int k = 0; k <= 12; k++) {
			final float s = k / 12.0F;
			along(root, knee, foot, s, at, way);
			final double d = (at[0] - x) * (at[0] - x) + (at[1] - y) * (at[1] - y) + (at[2] - z) * (at[2] - z);
			if (d < bestD) {
				bestD = d;
				best = s;
			}
		}
		return best;
	}

	private static double curveLength(final double[] root, final double[] knee, final double[] foot) {
		final double[] a = new double[3], b = new double[3], way = new double[3];
		along(root, knee, foot, 0.0F, a, way);
		double length = 0.0;
		for (int k = 1; k <= 10; k++) {
			along(root, knee, foot, k / 10.0F, b, way);
			length += Math.sqrt((b[0] - a[0]) * (b[0] - a[0]) + (b[1] - a[1]) * (b[1] - a[1]) + (b[2] - a[2]) * (b[2] - a[2]));
			System.arraycopy(b, 0, a, 0, 3);
		}
		return length;
	}

	/** Two ways across the leg, square to it and each other: one across the leg's own plane (so the beam doesn't spin as it swings). */
	private static void frame(final double[] t, final double[] root, final double[] foot, final double[] n1, final double[] n2) {
		// across: the leg's plane is upright through root and foot; its sideways is square to that
		double rx = -(foot[2] - root[2]), ry = 0.0, rz = foot[0] - root[0];
		double len = Math.sqrt(rx * rx + rz * rz);
		if (len < 1.0E-5) {
			rx = 1.0;
			rz = 0.0;
			len = 1.0;
		}
		rx /= len;
		rz /= len;
		final double dot = rx * t[0] + ry * t[1] + rz * t[2];
		rx -= t[0] * dot;
		ry -= t[1] * dot;
		rz -= t[2] * dot;
		len = Math.sqrt(rx * rx + ry * ry + rz * rz);
		if (len < 1.0E-5) {
			rx = 0.0;
			ry = 1.0;
			rz = 0.0;
			len = 1.0;
		}
		n1[0] = rx / len;
		n1[1] = ry / len;
		n1[2] = rz / len;
		n2[0] = t[1] * n1[2] - t[2] * n1[1];
		n2[1] = t[2] * n1[0] - t[0] * n1[2];
		n2[2] = t[0] * n1[1] - t[1] * n1[0];
	}

	/** Burst apart (x8): the legs fly into loose cubes, flung out and falling. */
	private static void burst(final Player player, final Legs legs, final float now, final int plates, final int lights, final float energy, final Sink sink) {
		final float t = now - legs.burstAt;
		final float px = PX * player.getScale();
		final double[] at = new double[3], way = new double[3];
		final float[] axes = new float[9];
		final int seed = player.getId() * 53;
		final int count = com.jaymospowers.client.LowEndMode.on() ? BURST_CUBES / 2 : BURST_CUBES;
		for (int c = 0; c < count; c++) {
			final int h = NanoCubes.hash(seed, c, 5, 3);
			final int i = c % 4;
			along(legs.last[i * 3], legs.last[i * 3 + 1], legs.last[i * 3 + 2], rnd(h, 0), at, way);
			// flung out every way, mostly up and out, then falling
			final double vx = (rnd(h, 1) - 0.5) * 5.0, vy = 1.5 + rnd(h, 2) * 3.0, vz = (rnd(h, 3) - 0.5) * 5.0;
			final double x = at[0] + vx * t, y = Math.max(ground(player, at[0] + vx * t, at[1] + 1.0, at[2] + vz * t), at[1] + vy * t - 9.0 * t * t),
				z = at[2] + vz * t;
			final float half = px * 0.45F * (0.6F + 0.8F * rnd(h, 4));
			final float spin = t * (4.0F + 8.0F * rnd(h, 5));
			final org.joml.Quaternionf turn = new org.joml.Quaternionf().rotationXYZ(spin, spin * 0.7F, spin * 0.3F);
			axes(turn, half, axes);
			sink.cube(x, y, z, axes, NanoCubes.shade(plates, h));
			if ((h & 7) == 0 && energy > 0.0F) {
				axes(turn, half * 1.5F, axes);
				sink.glow(x, y, z, axes, Glow.color(0.7F * energy * Math.max(0.0F, 1.0F - t / BURST_TIME), 0.5F, 0.0F, lights));
			}
		}
	}

	/**
	 * While burst apart: the loose cubes come back over the ground to you (Andy's nanite suit pick r1), each tumbling edge over
	 * edge from its own spot round you, closer as they near the end of their way back.
	 */
	private static void crawl(final Player player, final Legs legs, final float partial, final float now, final int plates, final Sink sink) {
		final Long back = player.getAttached(BackLegs.SCATTERED);
		if (back == null) {
			return;
		}
		final float left = Mth.clamp((back - player.level().getGameTime() - partial) / BackLegs.SCATTER_TICKS, 0.0F, 1.0F);
		final Vec3 at = player.getPosition(partial);
		final float px = PX * player.getScale();
		final float[] axes = new float[9];
		final double[] spot = new double[3];
		final int seed = player.getId() * 59;
		final int count = com.jaymospowers.client.LowEndMode.on() ? CRAWL_CUBES / 2 : CRAWL_CUBES;
		for (int c = 0; c < count; c++) {
			final int h = NanoCubes.hash(seed, c, 9, 1);
			final float angle = rnd(h, 0) * Mth.TWO_PI;
			final float far = 0.6F + 3.2F * rnd(h, 2);
			final float cos = Mth.cos(angle), sin = Mth.sin(angle);
			final float half = px * 0.4F * (0.6F + 0.6F * rnd(h, 3));
			final float rolled = far * (1.0F - Math.max(0.08F, left));
			final double x = at.x + cos * (far - rolled), z = at.z + sin * (far - rolled);
			final double y = ground(player, x, at.y + 0.6, z);
			if (y < at.y - 3.0) {
				continue;
			}
			tumble(at.x + cos * far, y, at.z + sin * far, -cos, -sin, rolled, half, spot, axes);
			sink.cube(spot[0], spot[1], spot[2], axes, NanoCubes.shade(plates, h));
		}
	}

	/** How many cubes a torn plate (SuitSkin) comes back as, and how far they spread round its way (blocks). */
	private static final int LOOSE_CUBES = 22;
	private static final float LOOSE_SPREAD = 0.35F;

	/**
	 * A torn plate on its way back to you (Andy's nanite suit picks s7 and r1): its cubes tumble edge over edge over the
	 * ground from where it came off, in a loose knot, and reach you as it closes back over you.
	 */
	private static void loose(final Player player, final float partial, final float now, final Sink sink) {
		final com.jaymospowers.power.nanite.form.NanoAttachments.Loose loose = player.getAttached(com.jaymospowers.power.nanite.form.NanoAttachments.LOOSE);
		if (loose == null) {
			return;
		}
		final float done = Mth.clamp((player.level().getGameTime() + partial - loose.start())
			/ com.jaymospowers.power.nanite.form.NanoAttachments.LOOSE_TICKS, 0.0F, 1.0F);
		final Vec3 at = player.getPosition(partial);
		final double wx = at.x - loose.x(), wz = at.z - loose.z();
		final double way = Math.sqrt(wx * wx + wz * wz);
		if (way < 1.0E-3) {
			return;
		}
		final float dx = (float) (wx / way), dz = (float) (wz / way);
		final int plates = SuitColors.plateTint(SuitColors.plates(SuitColors.of(player)));
		final float px = PX * player.getScale();
		final float[] axes = new float[9];
		final double[] spot = new double[3];
		final int seed = player.getId() * 61 + (int) loose.start();
		final int count = com.jaymospowers.client.LowEndMode.on() ? LOOSE_CUBES / 2 : LOOSE_CUBES;
		for (int c = 0; c < count; c++) {
			final int h = NanoCubes.hash(seed, c, 7, 3);
			// each from its own place in the knot (across the way and along it), the stragglers a little behind
			final float across = (rnd(h, 0) - 0.5F) * 2.0F * LOOSE_SPREAD * (1.0F - done);
			final float behind = rnd(h, 1) * LOOSE_SPREAD * (1.0F - done);
			final float half = px * 0.45F * (0.7F + 0.6F * rnd(h, 2));
			final float rolled = (float) Math.max(0.0, way * done - behind);
			final double sx = loose.x() - dz * across, sz = loose.z() + dx * across;
			final double y = ground(player, sx + dx * rolled, Math.max(loose.y(), at.y) + 0.6, sz + dz * rolled);
			if (y < at.y - 3.0) {
				continue;
			}
			tumble(sx, y, sz, dx, dz, rolled, half, spot, axes);
			sink.cube(spot[0], spot[1], spot[2], axes, NanoCubes.shade(plates, h));
		}
	}

	/**
	 * (Andy's nanite suit pick r1) A cube of half size {@code half} tumbled edge over edge along the ground, {@code rolled}
	 * blocks from ({@code x}, {@code z}) along ({@code dx}, {@code dz}) (flat, length 1), on ground at {@code y}: each roll
	 * tips it over its leading bottom edge, a quarter turn, so it rises and drops as it goes. Its centre into {@code at}, its
	 * axes into {@code axes}.
	 */
	static void tumble(final double x, final double y, final double z, final float dx, final float dz, final float rolled, final float half,
		final double[] at, final float[] axes) {
		final float edge = half * 2.0F;
		final float rolls = rolled / edge;
		final int done = Mth.floor(rolls);
		final float tip = (rolls - done) * Mth.HALF_PI;
		// the centre swings round the leading edge: from behind it, up over it, to the far side a whole edge on
		final float along = done * edge + half - half * Mth.cos(tip) + half * Mth.sin(tip);
		final float up = half * Mth.cos(tip) + half * Mth.sin(tip);
		at[0] = x + dx * along;
		at[1] = y + up;
		at[2] = z + dz * along;
		final org.joml.Quaternionf turn = new org.joml.Quaternionf().rotationY((float) Math.atan2(dx, dz)).rotateX(tip);
		axes(turn, half, axes);
	}

	/** A colour three quarters as bright (a joint between plates). */
	private static int darker(final int argb) {
		final int r = ((argb >> 16) & 0xFF) * 3 / 4, g = ((argb >> 8) & 0xFF) * 3 / 4, b = (argb & 0xFF) * 3 / 4;
		return argb & 0xFF000000 | r << 16 | g << 8 | b;
	}

	private static float rnd(final int hash, final int k) {
		return (NanoCubes.hash(hash, k, 13, 19) & 0xFFFF) / 65536.0F;
	}

	private static void axes(final org.joml.Quaternionf turn, final float half, final float[] out) {
		final org.joml.Vector3f a = new org.joml.Vector3f();
		turn.transform(half, 0.0F, 0.0F, a);
		out[0] = a.x;
		out[1] = a.y;
		out[2] = a.z;
		turn.transform(0.0F, half, 0.0F, a);
		out[3] = a.x;
		out[4] = a.y;
		out[5] = a.z;
		turn.transform(0.0F, 0.0F, half, a);
		out[6] = a.x;
		out[7] = a.y;
		out[8] = a.z;
	}

	/** Collects cubes (world space) as camera-relative draw lists; in first person, none right at your eye. */
	private static final class Sink {
		private final Vec3 eye;
		private final boolean mine;
		private final int light;
		private final List<float[]> solids, glows;

		Sink(final Vec3 eye, final boolean mine, final int light, final List<float[]> solids, final List<float[]> glows) {
			this.eye = eye;
			this.mine = mine;
			this.light = light;
			this.solids = solids;
			this.glows = glows;
		}

		private boolean atEye(final double x, final double y, final double z) {
			if (!mine) {
				return false;
			}
			final double dx = x - eye.x, dy = y - eye.y, dz = z - eye.z;
			return dx * dx + dy * dy + dz * dz < 0.5 * 0.5;
		}

		void cube(final double x, final double y, final double z, final float[] a, final int color) {
			if (!atEye(x, y, z)) {
				solids.add(new float[] {(float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8],
					hi(color), lo(color), light});
			}
		}

		void glow(final double x, final double y, final double z, final float[] a, final int color) {
			if (!atEye(x, y, z)) {
				glows.add(new float[] {(float) (x - eye.x), (float) (y - eye.y), (float) (z - eye.z), a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8],
					hi(color), lo(color)});
			}
		}
	}
}
