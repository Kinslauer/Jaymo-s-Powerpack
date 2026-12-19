package com.jaymospowers.client.combat;

import com.jaymospowers.combat.AttackTells;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * (0.20.4) {@link AttackTells#GLINT}: an attack tell's star. One of our four-point glint sprites, tinted the tell's
 * colour (white: parry it, red: dodge or block it), full bright so it reads in daylight and at night. It pops past full
 * size in its first two ticks, settles, turns a little, holds through the wind-up and then shrinks away.
 * <p>
 * One told at a body ({@link AttackTells.Glint#follow}) rides it (docs/Crowd-Fights-Plan.md, step 4): it keeps the place on
 * the body it was put at, turned with the body, and goes with the body, or at once when the blow is called off
 * ({@link AttackTells.Called}).
 */
public final class TellGlintParticle extends SingleQuadParticle {
	/**
	 * Quad size for a glint of scale 1 (vanilla's quadSize is half the width). Was 0.5 (about a block across); Andy
	 * (2026-12-03): "reduce the size of the spark by 80%", "every star", so a fifth of that ({@link AttackTells#STAR_SHARE}).
	 */
	static final float SIZE = 0.5F * AttackTells.STAR_SHARE;
	/** Life in ticks past the wind-up, the pop's length and how far past full it overshoots. */
	static final int LIFE_PAST = 3, POP = 2;
	static final float OVERSHOOT = 1.25F;
	/** Turn per tick (radians). */
	static final float SPIN = 0.12F;

	private final float fullSize;
	/** The body it rides (-1: none), where on it (from its feet, as it faced then), and which way it faced then (degrees). */
	private final int follow;
	private final Vec3 offset;
	private final float facing;

	/** The stars riding each body just now, by its id, so a blow called off takes them at once. */
	private static final java.util.Map<Integer, java.util.List<TellGlintParticle>> RIDING = new java.util.HashMap<>();

	private TellGlintParticle(ClientLevel level, double x, double y, double z, int color, float scale, int windup, int follow, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		Entity owner = follow < 0 ? null : level.getEntity(follow);
		this.follow = owner == null ? -1 : follow;
		this.offset = owner == null ? Vec3.ZERO : new Vec3(x, y, z).subtract(owner.position());
		this.facing = owner == null ? 0.0F : yaw(owner);
		if (owner != null) {
			RIDING.computeIfAbsent(follow, k -> new java.util.ArrayList<>()).add(this);
		}
		this.xd = 0.0;
		this.yd = 0.0;
		this.zd = 0.0;
		this.gravity = 0.0F;
		this.hasPhysics = false;
		this.fullSize = SIZE * scale;
		this.quadSize = this.fullSize;
		this.lifetime = (windup > 0 ? windup : AttackTells.WINDUP) + LIFE_PAST;
		// (the Colour-blind colours switch)
		color = CombatColours.shown(color);
		this.setColor((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F);
		this.alpha = 1.0F;
		this.roll = 0.0F; // the star and its heart turn together
		this.oRoll = this.roll;
	}

	public static void register() {
		ParticleProviderRegistry.getInstance().register(AttackTells.GLINT,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new TellGlintParticle(level, x, y, z, options.color(), options.scale(), options.windup(),
				options.follow(), sprites));
		TellShapeParticle.register();
		ParticleProviderRegistry.getInstance().register(AttackTells.GLINT_CORE,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new TellGlintParticle(level, x, y, z, options.color(), options.scale(), options.windup(),
				options.follow(), sprites));
	}

	/** The blow {@code owner} (entity id) was winding up is off: every star riding it goes now. */
	public static void calledOff(int owner) {
		TellShapeParticle.calledOff(owner);
		java.util.List<TellGlintParticle> stars = RIDING.remove(owner);
		if (stars != null) {
			for (TellGlintParticle star : stars) {
				star.remove();
			}
		}
	}

	/** Which way a body faces (degrees): a living one's body, anything else its look. */
	private static float yaw(Entity entity) {
		return entity instanceof LivingEntity living ? living.yBodyRot : entity.getYRot();
	}

	@Override
	public void remove() {
		super.remove();
		if (this.follow >= 0) {
			java.util.List<TellGlintParticle> stars = RIDING.get(this.follow);
			if (stars != null && stars.remove(this) && stars.isEmpty()) {
				RIDING.remove(this.follow);
			}
		}
	}

	@Override
	public void tick() {
		super.tick();
		if (this.follow >= 0 && !this.removed) {
			Entity owner = this.level.getEntity(this.follow);
			if (owner == null || !owner.isAlive()) {
				this.remove();
				return;
			}
			// kept where it was put on the body, turned as the body has turned since
			Vec3 at = owner.position().add(this.offset.yRot((float)Math.toRadians(this.facing - yaw(owner))));
			this.setPos(at.x, at.y, at.z);
		}
		this.oRoll = this.roll;
		this.roll += SPIN;
		int fadeFrom = this.lifetime - 2;
		this.alpha = this.age < fadeFrom ? 1.0F : Mth.clamp(1.0F - (this.age - fadeFrom) / 2.0F, 0.0F, 1.0F);
	}

	@Override
	public float getQuadSize(float partial) {
		float t = this.age + partial;
		if (t < POP) {
			// pop: from a speck to past full
			return this.fullSize * OVERSHOOT * Mth.clamp(0.25F + 0.75F * t / POP, 0.0F, 1.0F);
		}
		float shrinkFrom = this.lifetime - 3;
		if (t < shrinkFrom) {
			// settle back to full
			return this.fullSize * Mth.lerp(Mth.clamp((t - POP) / 2.0F, 0.0F, 1.0F), OVERSHOOT, 1.0F);
		}
		return this.fullSize * Mth.clamp(1.0F - (t - shrinkFrom) / 3.0F * 0.8F, 0.0F, 1.0F);
	}

	@Override
	protected int getLightCoords(float partial) {
		return 0xF000F0;
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}
}
