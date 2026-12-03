package com.jaymoskingdoms.client.blast;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * One lump of a blast's smoke or dust, drawn with Incoming's smoke frames ({@code tools/incoming_smoke_bake.py}) and
 * moved by its blast's model ({@link BlastSmokeClient.Blast}, {@link BlastCloud}): a puff of the cloud or its stem, a
 * lump of the ground skirt, a jet of the ejecta curtain, or the fireball. Big lumps are culled by their whole size, not
 * their middle ({@code client.mixin.disasters.BigParticleCullMixin}).
 */
public final class BlastSmokeParticle extends SingleQuadParticle {
	public static final int CLOUD = 0, STEM = 1, SKIRT = 2, EJECT = 3, FIREBALL = 4;
	/** It fades in over this many ticks, and out over this many when its blast is done with it. */
	static final int FADE_IN = 6, FADE_OUT = 40;
	/** The fireball's warm light on the smoke over it: its colour, and how long after the ball it lasts (times its shine). */
	static final float[] FIRELIGHT = {1.0F, 0.55F, 0.25F};
	static final double GLOW_FOR = 4.0;
	/** Seen from inside, a lump thins out within this share of its size of the eye. */
	static final float NEAR_SHARE = 0.8F;

	final BlastSmokeClient.Blast blast;
	final int kind;
	final SpriteSet sprites;
	/** Where in the cloud (a unit offset, flattened), its own size and its sprite's start (cloud lumps and the skirt). */
	final double ox, oy, oz;
	final float scale;
	final int frameShift;
	/** The ejecta: its speed (blocks a tick) and the height it was thrown from. */
	double vx, vy, vz;
	final double fromY;
	/** It has been told to go: it fades out from this age. */
	int leaving = -1;
	float base;

	BlastSmokeParticle(ClientLevel level, BlastSmokeClient.Blast blast, int kind, SpriteSet sprites, double ox, double oy, double oz, float scale) {
		super(level, blast.at.x, blast.at.y, blast.at.z, sprites.first());
		this.blast = blast;
		this.kind = kind;
		this.sprites = sprites;
		this.ox = ox;
		this.oy = oy;
		this.oz = oz;
		this.scale = scale;
		this.frameShift = this.random.nextInt(4);
		this.fromY = blast.at.y;
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.friction = 1.0F;
		this.lifetime = Integer.MAX_VALUE;
		this.roll = this.random.nextFloat() * Mth.TWO_PI;
		this.oRoll = this.roll;
		this.alpha = 0.0F;
		this.base = 0.0F;
	}

	/** An ejecta jet thrown at (vx, vy, vz) blocks a tick. */
	BlastSmokeParticle thrown(double vx, double vy, double vz) {
		this.vx = vx;
		this.vy = vy;
		this.vz = vz;
		return this;
	}

	/** Its blast is done with it: it fades out and goes. */
	void leave() {
		if (this.leaving < 0) {
			this.leaving = this.age;
		}
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		this.oRoll = this.roll;
		this.age++;
		double t = this.blast.seconds();
		BlastCloud c = this.blast.cloud;
		float opacity;
		switch (this.kind) {
			case CLOUD -> {
				double r = this.blast.seenRadius();
				// the cloud is round as it rises, and flattens as the air spreads it (it spreads out more than up)
				double tall = Math.min(r, c.thermal(t) * 1.15);
				this.x = this.blast.cloudX() + this.ox * r * 0.75;
				this.y = this.blast.at.y + c.height(t) + this.oy * tall * 0.6;
				this.z = this.blast.cloudZ() + this.oz * r * 0.75;
				this.quadSize = (float) (r * 0.62 * this.scale);
				this.roll += 0.0008F;
				opacity = this.layer(c.depth(r));
				this.frame(t / 40.0);
			}
			case STEM -> {
				// the dust drawn up behind the rising cloud, which the stir soon takes apart
				double top = c.height(t) - c.thermal(t) * 0.5;
				double share = this.oy;
				this.x = Mth.lerp(share, this.blast.at.x + this.blast.driftX(1.0), this.blast.cloudX());
				this.y = this.blast.at.y + Math.max(0.5, top * share);
				this.z = Mth.lerp(share, this.blast.at.z + this.blast.driftZ(1.0), this.blast.cloudZ());
				this.quadSize = (float) (Math.max(1.0, c.thermal(t) * 0.38) * this.scale);
				opacity = this.layer(c.depth(this.blast.seenRadius())) * (float) Math.max(0.0, 1.0 - t / 35.0);
				this.frame(t / 30.0);
			}
			case SKIRT -> {
				double out = c.skirtOut(t), spread = BlastCloud.spread(this.blast.groundWind() * t);
				double reach = out + spread;
				this.x = this.blast.at.x + this.ox * reach + this.blast.driftX(2.0);
				this.z = this.blast.at.z + this.oz * reach + this.blast.driftZ(2.0);
				// it rolls out low, then hangs and sinks as it settles
				double up = c.skirtHeight * (0.3 + 0.3 * Math.min(1.0, t / 2.0)) - 0.02 * t;
				this.y = this.blast.ground + Math.max(0.3, up * this.oy);
				this.quadSize = (float) ((c.skirtHeight * 0.55 + spread * 0.5) * this.scale);
				this.roll += 0.002F;
				opacity = this.layer(c.skirtDepth(t, Math.max(1.0, reach)) * 4.0);
				this.frame(t / 20.0);
			}
			case EJECT -> {
				this.vy -= BlastSmokeClient.GRAVITY;
				this.x += this.vx;
				this.y += this.vy;
				this.z += this.vz;
				double flown = Math.sqrt((this.x - this.blast.at.x) * (this.x - this.blast.at.x) + (this.z - this.blast.at.z) * (this.z - this.blast.at.z));
				// the jet widens by its angular spread (10 degrees) over the path, never thinner than a quarter of the crater
				this.quadSize = (float) Math.max(c.crater * 0.5, flown * 0.18 + c.crater * 0.25) * this.scale;
				this.roll += 0.01F;
				opacity = this.vy < 0.0 && this.y < this.fromY ? 0.0F : 0.85F;
				if (this.vy < 0.0 && this.y < this.fromY + 0.5) {
					this.leave();
				}
				this.frame(this.age / 60.0);
			}
			default -> {
				// the fireball: it swells to its radius as it burns, rises a little and darkens to soot as it cools
				double life = this.blast.fireLife;
				double s = this.age / life;
				this.y += 0.03;
				this.quadSize = (float) (c.ball * (0.7 + 0.55 * Math.min(1.0, s * 2.0)) * this.scale);
				opacity = 1.0F;
				this.frame(s);
				if (this.age >= life) {
					this.leave();
				}
			}
		}
		float fade = Math.min(1.0F, this.age / (float) FADE_IN);
		if (this.leaving >= 0) {
			int out = this.kind == FIREBALL ? 3 : this.kind == EJECT ? 6 : FADE_OUT;
			fade *= 1.0F - (this.age - this.leaving) / (float) out;
			if (this.age - this.leaving >= out) {
				this.remove();
				return;
			}
		}
		this.base = Mth.clamp(opacity * fade, 0.0F, 1.0F);
		this.alpha = this.base * this.near();
		this.tint(t);
	}

	/** One of several overlapping lumps: its own opacity, so together they show the cloud's (1 - e^-depth), at most 0.9. */
	private float layer(double depth) {
		double whole = Math.min(0.9, 1.0 - Math.exp(-depth));
		return (float) (1.0 - Math.pow(1.0 - whole, 0.5));
	}

	/** Shows the frame {@code share} of the way through its set (and a little apart from its neighbours). */
	private void frame(double share) {
		int frame = Mth.clamp((int) (share * 15.0) + (this.kind == FIREBALL ? 0 : this.frameShift), 0, 15);
		this.setSprite(this.sprites.get(frame, 15));
	}

	/** Seen from right inside it, it thins (a cloud you're in is a haze, not a grey wall). */
	private float near() {
		if (this.kind == FIREBALL || this.kind == EJECT) {
			return 1.0F;
		}
		Vec3 eye = Minecraft.getInstance().gameRenderer.mainCamera().position();
		double away = Math.sqrt((this.x - eye.x) * (this.x - eye.x) + (this.y - eye.y) * (this.y - eye.y) + (this.z - eye.z) * (this.z - eye.z));
		return Mth.clamp((float) (away / Math.max(1.0, this.quadSize * NEAR_SHARE)), 0.25F, 1.0F);
	}

	/** Its colour: the blast's smoke or dust, warmed from below by the fireball while it's young. */
	private void tint(double t) {
		float[] own = this.kind == SKIRT || this.kind == EJECT ? this.blast.dustColour : this.blast.smokeColour;
		float glow = 0.0F;
		if (this.kind == CLOUD || this.kind == STEM) {
			glow = (float) Math.max(0.0, 1.0 - t / (this.blast.cloud.shine * GLOW_FOR + 0.3)) * 0.8F;
		}
		if (this.kind == FIREBALL) {
			this.setColor(1.0F, 1.0F, 1.0F);
			return;
		}
		this.setColor(Mth.lerp(glow, own[0], FIRELIGHT[0]), Mth.lerp(glow, own[1], FIRELIGHT[1]), Mth.lerp(glow, own[2], FIRELIGHT[2]));
	}

	/** Whether it's big enough that its middle leaving the view isn't enough to stop drawing it. */
	public float reach() {
		return this.quadSize;
	}

	@Override
	protected int getLightCoords(float partialTick) {
		if (this.kind == FIREBALL) {
			return LightCoordsUtil.FULL_BRIGHT;
		}
		int light = super.getLightCoords(partialTick);
		// what's high up in open air is lit by the sky, whatever's under it
		int sky = Math.max(light >> 20 & 0xF, this.kind == CLOUD ? 15 : light >> 20 & 0xF);
		return light & 0xFFFF | sky << 20;
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
}
