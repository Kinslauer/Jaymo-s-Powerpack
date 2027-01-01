package com.jaymospowers.client.power.web;

import com.jaymospowers.client.LowEndMode;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The slender body's flesh, never still (Andy, 2026-12-31: "the red body full size needs more tendrils, and more of it's body
 * should morph and contort with the tendrils ... it should look fleshy and visceral"). All of it is part of the body's own
 * model ({@link WebSlenderMesh}), so every pose carries it:
 * <ul>
 *   <li>the ropes of muscle wound round the trunk and every limb slide round it and swell in waves, their loose ends curling
 *   off it, and lash when the tendrils do;</li>
 *   <li>the loose strands on its skin (the original's, which were stiff) writhe the same way;</li>
 *   <li>the sinews between the trunk and the arms and thighs are strung afresh each frame ({@link #string}), thinner the
 *   further they're pulled, and let go past {@code SINEW_TEARS};</li>
 *   <li>its chest, arms and legs swell and sink as the flesh moves under them.</li>
 * </ul>
 * How wild it all is follows {@link WebSlender#surge}. Low-end mode leaves the ropes and sinews out.
 */
final class WebSlenderFlesh {
	/** The ropes: how far they slide round the limb (radians) and how fast, how much they swell, and a surge's swelling. */
	private static final float SLIDE = 0.22F, SLIDE_RATE = 0.045F, SWELL = 0.16F, SWELL_RATE = 0.16F, SURGE_SWELL = 0.25F;
	/** Their loose ends: how far each length curls (radians) and how fast, at rest and what a surge adds, and how much longer that makes them. */
	private static final float CURL = 0.22F, SURGE_CURL = 0.35F, CURL_RATE = 0.13F, LASH_RATE = 0.2F, SURGE_REACH = 0.6F;
	/** The skin's strands: how far they sway, and how long they are. */
	private static final float WISP = 0.16F, SURGE_WISP = 0.3F, WISP_LONG = 1.25F, SURGE_WISP_LONG = 0.6F;
	/** The body under them: how far its parts swell across, and what a surge adds. */
	private static final float HEAVE = 0.025F, SURGE_HEAVE = 0.05F, HEAVE_RATE = 0.14F;
	/** A sinew this long (the original's pixels) is half as thick as it starts; longer than {@code SINEW_TEARS} it has let go. */
	private static final float SINEW_THINS = 5.5F, SINEW_TEARS = 13.0F, SINEW_SAG = 0.16F, SINEW_SAG_MOST = 1.2F;
	/** The length each half of a sinew is modelled at. */
	private static final float SINEW_LENGTH = 4.0F;

	private final ModelPart[][] ropes;
	private final ModelPart[][] wisps;
	/** Each sinew's two halves, and the parts from the root down to the limb it's strung to. */
	private final ModelPart[][] sinews;
	private final ModelPart[][] limbs;
	private final ModelPart[] trunk;
	/** What swells: the chest, then each arm and leg, the top of it and then its lower half. */
	private final ModelPart[] muscles;
	private final Matrix4f trunkPose = new Matrix4f(), limbPose = new Matrix4f();
	private final Vector3f from = new Vector3f(), to = new Vector3f(), middle = new Vector3f(), along = new Vector3f();
	private final Vector3f angles = new Vector3f();
	private final Quaternionf turn = new Quaternionf();

	WebSlenderFlesh(ModelPart root) {
		int lengths = WebSlenderMesh.ROPE_WOUND + WebSlenderMesh.ROPE_FREE;
		this.ropes = new ModelPart[WebSlenderMesh.ROPES.length][lengths];
		for (int i = 0; i < this.ropes.length; i++) {
			ModelPart[] way = way(root, WebSlenderMesh.ROPES[i]);
			ModelPart part = way[way.length - 1];
			this.ropes[i][0] = part;
			for (int k = 1; k < lengths; k++) {
				part = part.getChild("rope" + i + "_" + k);
				this.ropes[i][k] = part;
			}
		}
		this.wisps = new ModelPart[WebSlenderMesh.WISPS.length][];
		for (int i = 0; i < this.wisps.length; i++) {
			String path = WebSlenderMesh.WISPS[i];
			ModelPart[] way = way(root, path);
			ModelPart base = way[way.length - 1];
			this.wisps[i] = new ModelPart[] {base, base.getChild(path.substring(path.lastIndexOf('/') + 1) + "_tip")};
		}
		this.trunk = way(root, WebSlenderMesh.TORSO);
		ModelPart torso = this.trunk[this.trunk.length - 1];
		this.sinews = new ModelPart[WebSlenderMesh.SINEW_LIMBS.length][];
		this.limbs = new ModelPart[this.sinews.length][];
		for (int i = 0; i < this.sinews.length; i++) {
			this.sinews[i] = new ModelPart[] {torso.getChild("sinew" + i + "a"), torso.getChild("sinew" + i + "b")};
			this.limbs[i] = way(root, WebSlenderMesh.SINEW_LIMBS[i]);
		}
		this.muscles = new ModelPart[9];
		this.muscles[0] = torso;
		String[] tops = {"right_arm", "left_arm", "right_leg", "left_leg"};
		String[] lower = {"right_forearm", "left_forearm", "right_shin", "left_shin"};
		for (int i = 0; i < tops.length; i++) {
			this.muscles[1 + i * 2] = root.getChild(tops[i]).getChild("slender").getChild(tops[i]);
			this.muscles[2 + i * 2] = this.muscles[1 + i * 2].getChild(lower[i]);
		}
	}

	/** The parts down a path from the root. */
	private static ModelPart[] way(ModelPart root, String path) {
		String[] names = path.split("/");
		ModelPart[] out = new ModelPart[names.length];
		ModelPart part = root;
		for (int i = 0; i < names.length; i++) {
			part = part.getChild(names[i]);
			out[i] = part;
		}
		return out;
	}

	/** Moves it all for this frame, from each part's own rest (so posing the body twice moves it once). */
	void move(AvatarRenderState state) {
		float time = state.ageInTicks, surge = WebSlender.surge(state);
		boolean low = LowEndMode.on();
		for (int i = 0; i < this.ropes.length; i++) {
			ModelPart[] rope = this.ropes[i];
			rope[0].visible = !low;
			if (low) {
				continue;
			}
			// slid round the limb: where it starts, and the way it lies, turned about the limb's own line
			float slide = Mth.sin(time * SLIDE_RATE + i * 2.3F) * SLIDE;
			float x = rope[0].getInitialPose().x(), z = rope[0].getInitialPose().z(), c = Mth.cos(slide), s = Mth.sin(slide);
			rope[0].x = x * c + z * s;
			rope[0].z = z * c - x * s;
			this.turn.rotationY(slide).mul(new Quaternionf().rotationZYX(rope[0].getInitialPose().zRot(), rope[0].getInitialPose().yRot(),
				rope[0].getInitialPose().xRot())).getEulerAnglesZYX(this.angles);
			rope[0].xRot = this.angles.x;
			rope[0].yRot = this.angles.y;
			rope[0].zRot = this.angles.z;
			float swell = 1.0F + SWELL * Mth.sin(time * SWELL_RATE - i * 0.9F) + SURGE_SWELL * surge;
			rope[0].xScale = swell;
			rope[0].yScale = swell;
			for (int k = WebSlenderMesh.ROPE_WOUND; k < rope.length; k++) {
				int free = k - WebSlenderMesh.ROPE_WOUND;
				float share = (free + 1) / (float)WebSlenderMesh.ROPE_FREE;
				float wave = time * (CURL_RATE + LASH_RATE * surge) + i * 1.9F - free * 0.9F;
				float curl = (CURL + SURGE_CURL * surge) * share;
				rope[k].xRot = rope[k].getInitialPose().xRot() + Mth.sin(wave) * curl;
				rope[k].yRot = rope[k].getInitialPose().yRot() + Mth.cos(wave * 0.8F) * curl * 0.9F;
				if (free == 0) {
					rope[k].zScale = 1.0F + SURGE_REACH * surge;
				}
			}
		}
		for (int i = 0; i < this.wisps.length; i++) {
			for (int k = 0; k < 2; k++) {
				ModelPart part = this.wisps[i][k];
				float wave = time * (CURL_RATE + LASH_RATE * surge) + i * 1.37F - k * 0.9F;
				float sway = (WISP + SURGE_WISP * surge) * (k == 0 ? 1.0F : 1.5F);
				part.xRot = part.getInitialPose().xRot() + Mth.sin(wave) * sway;
				part.zRot = part.getInitialPose().zRot() + Mth.cos(wave * 0.83F) * sway * 0.8F;
			}
			this.wisps[i][0].yScale = WISP_LONG + SURGE_WISP_LONG * surge;
		}
		// a swelling that runs out from the chest down each limb
		for (int i = 0; i < this.muscles.length; i++) {
			float down = i == 0 ? 0.0F : 0.9F + (i - 1) % 2 * 0.9F + (i - 1) / 2 * 0.5F;
			float heave = 1.0F + (HEAVE + SURGE_HEAVE * surge) * Mth.sin(time * (HEAVE_RATE + HEAVE_RATE * surge) - down);
			this.muscles[i].xScale = heave;
			this.muscles[i].zScale = heave;
		}
	}

	/** Strings the sinews between the trunk and the limbs where they are now: after every other pose. */
	void string() {
		boolean low = LowEndMode.on();
		float det = low ? 0.0F : Math.abs(pose(this.trunk, this.trunkPose).determinant());
		// (not while the trunk is still flowing on: there's nothing to string them to)
		boolean there = det > 1.0E-3F;
		if (there) {
			this.trunkPose.invert();
		}
		for (int i = 0; i < this.sinews.length; i++) {
			ModelPart[] sinew = this.sinews[i];
			boolean strung = there && Math.abs(pose(this.limbs[i], this.limbPose).determinant()) > 1.0E-3F;
			float length = 0.0F;
			if (strung) {
				float[] ends = WebSlenderMesh.SINEW_ENDS[i];
				this.from.set(ends[0], ends[1], ends[2]);
				this.trunkPose.transformPosition(this.limbPose.transformPosition(this.to.set(ends[3], ends[4], ends[5])));
				length = this.from.distance(this.to);
				strung = length > 0.1F && length < SINEW_TEARS;
			}
			sinew[0].visible = strung;
			sinew[1].visible = strung;
			if (!strung) {
				continue;
			}
			this.from.lerp(this.to, 0.5F, this.middle).add(0.0F, Math.min(SINEW_SAG_MOST, length * SINEW_SAG), 0.0F);
			float thick = Math.min(1.0F, SINEW_THINS / length);
			lay(sinew[0], this.from, this.middle, thick);
			lay(sinew[1], this.middle, this.to, thick);
		}
	}

	/** Lays a sinew's half from one point to another (the torso's space). */
	private void lay(ModelPart part, Vector3f a, Vector3f b, float thick) {
		b.sub(a, this.along);
		float length = this.along.length();
		part.x = a.x;
		part.y = a.y;
		part.z = a.z;
		part.xRot = (float)-Math.asin(Mth.clamp(this.along.y / Math.max(length, 1.0E-4F), -1.0F, 1.0F));
		part.yRot = (float)Math.atan2(this.along.x, this.along.z);
		part.zRot = 0.0F;
		part.xScale = thick;
		part.yScale = thick;
		part.zScale = length / SINEW_LENGTH;
	}

	/** Where the last of these nested parts is (pixels), as they're drawn. */
	private static Matrix4f pose(ModelPart[] way, Matrix4f out) {
		out.identity();
		for (ModelPart part : way) {
			out.translate(part.x, part.y, part.z).rotateZYX(part.zRot, part.yRot, part.xRot).scale(part.xScale, part.yScale, part.zScale);
		}
		return out;
	}
}
