/*
 * Derived from Limb by Limb (https://github.com/sh4de0/limb-by-limb), client/gore/Decapitations.java and
 * client/gore/HeadRenderer.java.
 * Copyright (C) 2026 sh4de0 and the Limb by Limb contributors.
 * Licensed under the GNU Lesser General Public License, version 3 only (LGPL-3.0-only); see LICENSE_limb_by_limb.
 * Changed here: followed by the id of whatever entity the head is (Jaymo's Powers' severed parts, the Kitchen's gibs), hung
 * from the head where its own model draws it, drawn in that model's passes, and simulated only while it is seen and moving.
 */
package com.jaymoskitchen.client.gore.torn;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The spines torn-off heads pulled out, on this client ({@link Spine}): in both packs, Jaymo's Powers' severed heads (it
 * says which have one through {@link TornBridge#spine}) and Vanilla+'s ({@code corpse.Gib#LIMB}). Each is followed by the id
 * of the entity the head is, and hangs from the head where its own model draws it: while the head's neck is drawn
 * ({@link TornDraw}), the skull's socket is read from the very pose it's drawn with, the spine's nodes are worked out for that
 * frame and its vertebrae drawn in the same pass, so it never lags or floats off the head. With gore, they're drawn in the
 * torn ends' pass, in bone and flesh; without, in the body's own pass, in the chin's skin, darker.
 * <p>
 * A head first seen while its spine is still coming out ({@link Track#pulling}) pulls it out of the hole it left, vertebra by
 * vertebra, each one cracking as it comes through; any other hangs from the head at once. With blood on, a body that bleeds
 * drips from the spine's torn end a while.
 * <p>
 * What it costs: a spine is simulated only while its head is drawn (near enough to see, in view) and still moving, at most
 * {@link SpineTuning#MAX_SIMULATED} at once (the oldest rest first); a settled one rests until its head moves. Meshes are
 * built once per vertebra and cached, and a frame makes nothing new. Ticked at the end of every client tick.
 */
public final class Spines {
	/** On a severed head's render state: its spine, or null for none. */
	public static final RenderStateDataKey<Track> TRACK = RenderStateDataKey.create(() -> "jaymoskitchen:spine");
	/** The model space of a body's own model, in pixels: a sixteenth of its units. */
	static final float MODEL_UNIT = 1.0F / 16.0F;

	private static final Map<Integer, Track> TRACKS = new LinkedHashMap<>();
	private static final RandomSource RANDOM = RandomSource.create();
	private static long ticks;
	private static boolean registered;

	/** Scratch for drawing, on the render thread. */
	private static final Vector3f SKULL = new Vector3f(), NECK = new Vector3f(), BACK = new Vector3f(), ACROSS = new Vector3f(), AT = new Vector3f(),
		NORMAL = new Vector3f();
	private static final Matrix4f VERTEBRA = new Matrix4f();

	private Spines() {
	}

	/** One head's spine, followed by its entity's id. */
	public static final class Track {
		final int key;
		/** First seen still coming out of the body: it's pulled out, cracking. */
		final boolean pulling;
		/** Its blood (RGB), or -1 for none. */
		int blood = -1;
		/** Where its entity is, for telling the world's pass from another's (a shadow's). */
		double entityX, entityY, entityZ;
		/** As its neck is drawn: what it's made of, gore shown, its variant, the chin's texels and the skull's socket (head pixels). */
		TornKind kind = TornKind.FLESH;
		boolean gore;
		int seed;
		@Nullable SkinMap chin;
		float socketX, socketY, socketZ;
		/** The skull, its neck and its back as last drawn (world), and blocks a model pixel. */
		double skullX, skullY, skullZ;
		float neckX, neckY = -1.0F, neckZ, backX, backY, backZ = 1.0F;
		double pixel;
		/** The tick it was last drawn on. */
		long drawnAt = Long.MIN_VALUE / 2;
		@Nullable Spine spine;
		/** Where the skull was when it was last simulated (world), and for how many ticks it has lain still. */
		double restX, restY, restZ;
		int still;
		int age;
		/** Vertebrae through the hole so far, ticks since it started coming out, and where the hole is (world). */
		int popped, pulled;
		double holeX, holeY, holeZ;
		/** What {@link TornDraw} draws its neck as, with the spine (made once). */
		@Nullable Object emit, emitBase;

		Track(int key, boolean pulling) {
			this.key = key;
			this.pulling = pulling;
		}

		/** Its entity is at {@code x}, {@code y}, {@code z} this frame. */
		public void at(double x, double y, double z) {
			this.entityX = x;
			this.entityY = y;
			this.entityZ = z;
		}

		/** Its blood (RGB), or -1 for none. */
		public void blood(int rgb) {
			this.blood = rgb;
		}

		/** Hung from the neck {@code neck} (a severed head's, in its head's pixels), of a body {@code torn} says. */
		void dress(TornShape.Neck neck, TornState torn) {
			this.kind = torn.kind();
			this.gore = torn.gore();
			this.seed = torn.seed();
			this.chin = neck.chin();
			this.socketX = neck.x();
			this.socketY = neck.y() + TornTuning.NECK_HANG - TornTuning.NECK_SOCKET;
			this.socketZ = neck.z() + SpineTuning.DEPTH;
		}

		/** The same, for a loose head (a Vanilla+ gib) whose kind and gore setting are given. */
		public void dress(TornShape.Neck neck, int seed, TornKind kind, boolean gore) {
			dress(neck, new TornState(0, false, 1, 0, seed, kind, gore));
		}
	}

	/** Whether a body of {@code kind} has a spine to pull out: flesh and bone, not stone, slime, snow, wood or spirit. */
	static boolean drawable(TornKind kind) {
		return kind.style() != TornKind.Style.SOLID;
	}

	/** The spine of the head that is entity {@code key}, followed from now on; {@code pulling}: still coming out of the body. */
	public static Track track(int key, boolean pulling) {
		register();
		Track track = TRACKS.get(key);
		if (track == null) {
			track = new Track(key, pulling);
			TRACKS.put(key, track);
		}
		return track;
	}

	private static void register() {
		if (registered) {
			return;
		}
		registered = true;
		ClientTickEvents.END_CLIENT_TICK.register(Spines::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> TRACKS.clear());
	}

	// --- Ticking ---

	private static void tick(Minecraft minecraft) {
		ClientLevel level = minecraft.level;
		if (level == null) {
			TRACKS.clear();
			return;
		}
		ticks++;
		int awake = 0;
		for (Track track : TRACKS.values()) {
			if (track.spine != null && ticks - track.drawnAt <= SpineTuning.UNSEEN_TICKS && track.still < SpineTuning.SETTLED_TICKS) {
				awake++;
			}
		}
		// past the cap, the oldest rest as they are
		int rest = Math.max(0, awake - SpineTuning.MAX_SIMULATED);
		for (Iterator<Track> it = TRACKS.values().iterator(); it.hasNext();) {
			Track track = it.next();
			track.age++;
			if (level.getEntity(track.key) == null || ticks - track.drawnAt > SpineTuning.FORGOTTEN_TICKS) {
				// its head is gone (taken, eaten, sunk away, out of reach), or long unseen
				it.remove();
				continue;
			}
			Spine spine = track.spine;
			if (spine == null || ticks - track.drawnAt > SpineTuning.UNSEEN_TICKS) {
				continue;
			}
			double moved = Math.abs(track.skullX - track.restX) + Math.abs(track.skullY - track.restY) + Math.abs(track.skullZ - track.restZ);
			if (spine.free() && track.still >= SpineTuning.SETTLED_TICKS && moved < SpineTuning.SETTLED_MOTION) {
				// settled: it lies as it is until its head moves
				continue;
			}
			if (rest > 0 && track.still < SpineTuning.SETTLED_TICKS) {
				rest--;
				spine.still();
				continue;
			}
			if (!spine.free() && ++track.pulled > SpineTuning.PULL_TICKS) {
				// the head came to rest too near the hole to pull the rest out: it comes out and hangs
				spine.release();
			}
			spine.tick(level, new Vec3(track.skullX, track.skullY, track.skullZ), new Vec3(track.neckX, track.neckY, track.neckZ));
			track.still = spine.motion() < SpineTuning.SETTLED_MOTION && moved < SpineTuning.SETTLED_MOTION ? track.still + 1 : 0;
			track.restX = track.skullX;
			track.restY = track.skullY;
			track.restZ = track.skullZ;
			cracks(level, track, spine);
			if (track.gore && track.kind.style() == TornKind.Style.FLESH && track.blood != -1 && track.age < SpineTuning.DRIP_TICKS
				&& RANDOM.nextFloat() < SpineTuning.DRIP_CHANCE) {
				Vec3 end = spine.end();
				com.jaymoskitchen.client.splat.StainApi.drip(end.x, end.y, end.z, (RANDOM.nextDouble() - 0.5) * 0.02, -0.02,
					(RANDOM.nextDouble() - 0.5) * 0.02, track.blood, 0.4F);
			}
		}
	}

	/** Each vertebra coming out through the hole cracks. */
	private static void cracks(ClientLevel level, Track track, Spine spine) {
		int out = spine.vertebraeOut();
		if (!track.pulling || out <= track.popped) {
			track.popped = Math.max(track.popped, out);
			return;
		}
		track.popped = out;
		float pitch = 1.3F + RANDOM.nextFloat() * 0.4F;
		if (track.gore || track.kind.style() != TornKind.Style.FLESH) {
			level.playLocalSound(track.holeX, track.holeY, track.holeZ, SoundEvents.BONE_BLOCK_BREAK, SoundSource.HOSTILE, SpineTuning.POP_VOLUME, pitch,
				false);
			if (track.kind.style() == TornKind.Style.FLESH) {
				level.playLocalSound(track.holeX, track.holeY, track.holeZ, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.HOSTILE,
					SpineTuning.POP_VOLUME * 0.6F, 0.6F, false);
			}
		} else {
			level.playLocalSound(track.holeX, track.holeY, track.holeZ, SoundEvents.WOOL_HIT, SoundSource.HOSTILE, SpineTuning.POP_VOLUME, pitch, false);
		}
	}

	// --- Drawing ---

	/**
	 * From the drawing of a severed head's neck ({@link TornDraw#emit}), with {@code pose} (its head part's, in the model's
	 * units) into {@code buffer}: the spine, in the pass that draws it ({@code gorePass}: the torn ends' sheet, else the body's
	 * own texture).
	 */
	static void draw(Track track, PoseStack.Pose pose, VertexConsumer buffer, int light, int tint, boolean gorePass) {
		draw(track, pose, MODEL_UNIT, buffer, light, tint, gorePass, 0.0);
	}

	/**
	 * A loose head's spine (a Vanilla+ gib: {@code pose} in pixels), in the pass {@code gorePass} says, sunk {@code sink}
	 * blocks into the ground with its head at the end of its time.
	 */
	public static void drawLoose(Track track, PoseStack.Pose pose, VertexConsumer buffer, int light, boolean gorePass, double sink) {
		draw(track, pose, 1.0F, buffer, light, -1, gorePass, sink);
	}

	private static void draw(Track track, PoseStack.Pose pose, float unit, VertexConsumer buffer, int light, int tint, boolean gorePass, double sink) {
		SkinMap chin = track.chin;
		if (gorePass != track.gore || chin == null || !drawable(track.kind)) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		CameraRenderState camera = minecraft.gameRenderer.gameRenderState().levelRenderState.cameraRenderState;
		if (level == null || camera == null || camera.pos == null) {
			return;
		}
		Matrix4f matrix = pose.pose();
		matrix.transformPosition(track.socketX * unit, track.socketY * unit, track.socketZ * unit, SKULL);
		matrix.transformDirection(0.0F, unit, 0.0F, NECK);
		matrix.transformDirection(0.0F, 0.0F, unit, BACK);
		double pixel = matrix.transformDirection(unit, 0.0F, 0.0F, ACROSS).length();
		if (pixel < 1.0E-5 || NECK.lengthSquared() < 1.0E-12F || BACK.lengthSquared() < 1.0E-12F) {
			return;
		}
		NECK.normalize();
		BACK.normalize();
		Vec3 cam = camera.pos;
		double x = cam.x + SKULL.x, y = cam.y + SKULL.y + sink, z = cam.z + SKULL.z;
		double fx = x - track.entityX, fy = y - track.entityY, fz = z - track.entityZ;
		double reach = SpineTuning.FOREIGN_PASS * Math.max(1.0, pixel * 16.0);
		if (fx * fx + fy * fy + fz * fz > reach * reach) {
			// drawn for another pass than the world's (a shadow's, from somewhere else): no spine there
			return;
		}
		boolean unseen = ticks - track.drawnAt > SpineTuning.UNSEEN_TICKS;
		if (track.spine != null && unseen) {
			double jx = x - track.skullX, jy = y - track.skullY, jz = z - track.skullZ;
			if (jx * jx + jy * jy + jz * jz > SpineTuning.LOST_JUMP * SpineTuning.LOST_JUMP || Math.abs(pixel - track.pixel) > track.pixel * 0.25) {
				// moved a long way while unseen (or drawn at another size): it hangs from where the head is now
				track.spine = null;
			} else {
				track.spine.still();
			}
		}
		track.skullX = x;
		track.skullY = y;
		track.skullZ = z;
		track.neckX = NECK.x;
		track.neckY = NECK.y;
		track.neckZ = NECK.z;
		track.backX = BACK.x;
		track.backY = BACK.y;
		track.backZ = BACK.z;
		track.drawnAt = ticks;
		Spine spine = track.spine;
		if (spine == null) {
			Vec3 skull = new Vec3(x, y, z);
			// the body's way in from the hole: the way the neck pointed, under the head as it left (else straight down)
			Vec3 inward = NECK.y < -0.5F ? new Vec3(NECK.x, NECK.y, NECK.z) : new Vec3(0.0, -1.0, 0.0);
			boolean pulling = track.pulling && track.popped == 0 && track.age < SpineTuning.DRIP_TICKS;
			spine = new Spine(level, skull, skull, new Vec3(NECK.x, NECK.y, NECK.z), pixel, pulling ? skull : null, inward);
			track.spine = spine;
			track.pixel = pixel;
			track.holeX = x;
			track.holeY = y;
			track.holeZ = z;
			track.restX = x;
			track.restY = y;
			track.restZ = z;
			track.still = 0;
		}
		float partial = minecraft.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		float out = spine.drawn(partial, x, y, z);
		spine.turns(BACK.x, BACK.y, BACK.z);
		float scale = (float) pixel;
		for (int i = 0; i < Spine.NODES - 1; i++) {
			if (i * SpineTuning.PITCH >= out) {
				// the rest is still in the body
				break;
			}
			float mx = (float) ((spine.drawnX[i] + spine.drawnX[i + 1]) * 0.5 - cam.x);
			float my = (float) ((spine.drawnY[i] + spine.drawnY[i + 1]) * 0.5 - cam.y - sink);
			float mz = (float) ((spine.drawnZ[i] + spine.drawnZ[i + 1]) * 0.5 - cam.z);
			VERTEBRA.translation(mx, my, mz).rotate(spine.turns[i]).scale(scale);
			List<TornMesh.Quad> quads = SpineMesh.of(i, track.seed, track.gore, track.kind, chin);
			for (TornMesh.Quad quad : quads) {
				spine.turns[i].transform(quad.normal().x(), quad.normal().y(), quad.normal().z(), NORMAL);
				int color = multiply(quad.color(), tint);
				for (float[] corner : quad.corners()) {
					VERTEBRA.transformPosition(corner[0], corner[1], corner[2], AT);
					buffer.addVertex(AT.x(), AT.y(), AT.z(), color, corner[3], corner[4], OverlayTexture.NO_OVERLAY, light, NORMAL.x(), NORMAL.y(),
						NORMAL.z());
				}
			}
		}
	}

	private static int multiply(int a, int b) {
		if (b == -1) {
			return a;
		}
		int alpha = (a >>> 24) * (b >>> 24) / 255;
		int red = (a >> 16 & 0xFF) * (b >> 16 & 0xFF) / 255;
		int green = (a >> 8 & 0xFF) * (b >> 8 & 0xFF) / 255;
		int blue = (a & 0xFF) * (b & 0xFF) / 255;
		return alpha << 24 | red << 16 | green << 8 | blue;
	}
}
