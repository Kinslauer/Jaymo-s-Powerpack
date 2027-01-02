package com.jaymoskitchen.client.footing;

import com.geckolib.animation.state.BoneSnapshot;
import com.geckolib.animation.state.ControllerState;
import com.geckolib.cache.animation.Animation;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;
import net.minecraft.util.Mth;
import org.jspecify.annotations.Nullable;

/**
 * One body's pose carried over from one animation to the next. Many mobs change animations from one frame to the next with
 * nothing between, and every limb is suddenly elsewhere. Here how each bone was last drawn is kept, and when what's playing
 * changes the difference fades over {@link #TICKS}. The new animation runs at its own time from its first frame, so a blow
 * is where it was by the time it lands. Kept by the client for each body it draws.
 */
final class GeoEase {
	/** How long the last pose takes to fade (ticks), and how long ago it may have been drawn. */
	private static final float TICKS = 3.0F, LOST = 3.0F;
	/** A bone that moves further than this at once (model pixels) is put away or brought out, not moved. */
	private static final float AWAY = 24.0F;
	private static final int EACH = 6, MOST = 8;

	private final GeoBone[] bones;
	/** Each bone as it was last drawn and how far that was from the animation now playing: its turn, then its shift. */
	private final float[] last, off;
	private final @Nullable Animation[] playing = new Animation[MOST];
	private double time = Double.NaN, began;
	private boolean easing;

	GeoEase(GeoBone[] bones) {
		this.bones = bones;
		this.last = new float[bones.length * EACH];
		this.off = new float[bones.length * EACH];
	}

	void update(ControllerState[] states, BoneSnapshots set, double now) {
		double dt = now - this.time;
		boolean fresh = !(dt >= 0.0 && dt < LOST), changed = false;
		for (int i = 0; i < MOST; i++) {
			Animation plays = i < states.length ? states[i].animationPoint().animation() : null;
			changed |= this.playing[i] != plays;
			this.playing[i] = plays;
		}
		this.time = now;
		if (fresh) {
			this.easing = false;
		} else if (changed) {
			this.easing = true;
			this.began = now - Math.min(dt, 1.0);
		}
		float s = this.easing ? (float) (now - this.began) / TICKS : 1.0F, share = s >= 1.0F ? 0.0F : 1.0F - s * s * (3.0F - 2.0F * s);
		this.easing &= s < 1.0F;
		for (int b = 0, o = 0; b < this.bones.length; b++, o += EACH) {
			BoneSnapshot bone = this.bones[b].frameSnapshot;
			float rx = 0.0F, ry = 0.0F, rz = 0.0F, x = 0.0F, y = 0.0F, z = 0.0F;
			if (bone != null) {
				rx = bone.getRotX();
				ry = bone.getRotY();
				rz = bone.getRotZ();
				x = bone.getTranslateX();
				y = bone.getTranslateY();
				z = bone.getTranslateZ();
			}
			if (this.easing) {
				if (changed) {
					this.off[o] = turn(this.last[o] - rx);
					this.off[o + 1] = turn(this.last[o + 1] - ry);
					this.off[o + 2] = turn(this.last[o + 2] - rz);
					float dx = this.last[o + 3] - x, dy = this.last[o + 4] - y, dz = this.last[o + 5] - z;
					boolean away = dx * dx + dy * dy + dz * dz > AWAY * AWAY;
					this.off[o + 3] = away ? 0.0F : dx;
					this.off[o + 4] = away ? 0.0F : dy;
					this.off[o + 5] = away ? 0.0F : dz;
				}
				boolean turned = Math.abs(this.off[o]) + Math.abs(this.off[o + 1]) + Math.abs(this.off[o + 2]) > 1.0E-3F;
				boolean shifted = Math.abs(this.off[o + 3]) + Math.abs(this.off[o + 4]) + Math.abs(this.off[o + 5]) > 1.0E-2F;
				if (turned || shifted) {
					if (bone == null) {
						bone = set.get(this.bones[b]);
					}
					bone.setRotation(rx += this.off[o] * share, ry += this.off[o + 1] * share, rz += this.off[o + 2] * share);
					bone.setTranslation(x += this.off[o + 3] * share, y += this.off[o + 4] * share, z += this.off[o + 5] * share);
				}
			}
			this.last[o] = rx;
			this.last[o + 1] = ry;
			this.last[o + 2] = rz;
			this.last[o + 3] = x;
			this.last[o + 4] = y;
			this.last[o + 5] = z;
		}
	}

	/** A turn the short way round. */
	private static float turn(float by) {
		return Math.abs(by) <= Mth.PI ? by : by - Mth.TWO_PI * Math.round(by / Mth.TWO_PI);
	}
}
