package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.KMth;
import com.jaymoskitchen.pw.combat.AttackTells;
import com.jaymoskitchen.pw.combat.GuardStances;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * {@link AttackTells#SHAPE}: one mote of the shape beside a blow's star that says which line it comes on. Andy
 * (2026-12-11): "The markers should form into a straight line for middle, up arrow for high, and down arrow for low. the
 * particles should form together solid at the last .8s so you can still react." The nine motes of a shape start loose
 * round its place, dim and small, and drift together; for the last {@link AttackTells.Shape#solid} ticks of the wind-up
 * they stand solid and full bright: a straight line across, or a chevron pointing up or down (2026-12-12: "just be a
 * chevron like dawnwalker"). The shape always faces the
 * camera (it turns about the upright, so a chevron still points up or down), and rides the body like the star, going with
 * it, or at once when the blow is called off ({@link #calledOff}). When a feint turns the blade, the motes of the old
 * shape scatter as the new one gathers.
 * <p>
 * Andy (2026-12-13): "Attack indicators from the left or right should show a chevron in their respective direction". A
 * middle blow comes from the side, so where it was a straight line it forms a chevron lying on its side, pointing to the
 * side its weapon is on as you see it ({@link IncomingBlowsClient#weaponSide}), worked out each frame as you move round
 * it; a shape on nothing's body keeps the straight line.
 */
public final class TellShapeParticle extends SingleQuadParticle {
	/** A mote's quad size (vanilla's quadSize is half the width), while gathering (share) and as it sets (pop). */
	static final float SIZE = 0.032F, LOOSE_SHARE = 0.6F, POP = 1.35F;
	/** How far (blocks) a mote starts from its place, least and most, and its light while loose. */
	static final double SCATTER_LEAST = 0.2, SCATTER_MOST = 0.45;
	static final float LOOSE_ALPHA = 0.35F;
	/** Life in ticks past the wind-up; ticks a scattered mote takes to fade, and how fast it drifts off (blocks a tick). */
	static final int LIFE_PAST = 3, SCATTER_TICKS = 3;
	static final double SCATTER_SPEED = 0.06;

	/** Each mote's place in its shape, in shape heights (across, up), for each line. */
	private static final double[][] MIDDLE = row();
	/** A middle blow's chevron pointing to your right (mirrored for your left). */
	private static final double[][] SIDE = side();
	private static final double[][] HIGH = arrow(1.0);
	private static final double[][] LOW = arrow(-1.0);

	/** The shapes riding each body just now, by its id, so a feint or a blow called off takes them. */
	private static final java.util.Map<Integer, java.util.List<TellShapeParticle>> RIDING = new java.util.HashMap<>();

	private final int follow;
	private final Vec3 offset;
	private final float facing;
	/** Where it starts, from its place (blocks; the across part along the camera's right), and where it is in its shape. */
	private final Vec3 loose;
	private final double across, up;
	/** Its place in the side chevron for a middle blow (pointing right, in shape heights), or null. */
	private final double[] sideways;
	/** The line it shows ({@link GuardStances}): the crosshair cue forms the same shape ({@link #line}). */
	private final int line;
	/** Ticks of the gather before it sets solid. */
	private final int gather;
	private Vec3 anchor;
	/** Scattering after a feint: ticks since, and which way it drifts. */
	private int scattered = -1;
	private Vec3 drift = Vec3.ZERO;

	private TellShapeParticle(ClientLevel level, double x, double y, double z, AttackTells.Shape shape, SpriteSet sprites) {
		super(level, x, y, z, sprites.get(level.getRandom()));
		Entity owner = shape.follow() < 0 ? null : level.getEntity(shape.follow());
		this.follow = owner == null ? -1 : shape.follow();
		this.anchor = new Vec3(x, y, z);
		this.offset = owner == null ? Vec3.ZERO : this.anchor.subtract(owner.position());
		this.facing = owner == null ? 0.0F : yaw(owner);
		if (owner != null) {
			java.util.List<TellShapeParticle> riding = RIDING.computeIfAbsent(this.follow, k -> new java.util.ArrayList<>());
			if (shape.index() == 0) {
				// a new shape on this body (a feint's): the old one's motes scatter
				for (TellShapeParticle old : riding) {
					old.scatter();
				}
				riding.removeIf(old -> old.scattered >= 0);
			}
			riding.add(this);
		}
		this.line = shape.line();
		double[][] places = shape.line() == GuardStances.HIGH ? HIGH : shape.line() == GuardStances.LOW ? LOW : MIDDLE;
		double[] place = places[KMth.clamp(shape.index(), 0, places.length - 1)];
		this.across = place[0] * AttackTells.SHAPE_SIZE;
		this.up = place[1] * AttackTells.SHAPE_SIZE;
		this.sideways = shape.line() == GuardStances.MID && this.follow >= 0 ? SIDE[KMth.clamp(shape.index(), 0, SIDE.length - 1)] : null;
		RandomSource random = level.getRandom();
		double reach = Mth.lerp(random.nextDouble(), SCATTER_LEAST, SCATTER_MOST);
		this.loose = new Vec3(random.nextGaussian(), random.nextGaussian() * 0.7, random.nextGaussian()).normalize().scale(reach);
		int windup = shape.windup() > 0 ? shape.windup() : AttackTells.WINDUP;
		this.gather = Math.max(0, windup - Math.max(1, shape.solid()));
		this.lifetime = windup + LIFE_PAST;
		this.xd = 0.0;
		this.yd = 0.0;
		this.zd = 0.0;
		this.gravity = 0.0F;
		this.hasPhysics = false;
		int color = shape.color();
		this.setColor((color >> 16 & 0xFF) / 255.0F, (color >> 8 & 0xFF) / 255.0F, (color & 0xFF) / 255.0F);
		Vec3 at = this.at(0.0F);
		this.setPos(at.x, at.y, at.z);
		this.xo = at.x;
		this.yo = at.y;
		this.zo = at.z;
		this.alpha = this.gather > 0 ? LOOSE_ALPHA : 1.0F;
		this.quadSize = this.size(0.0F);
	}

	public static void register() {
		ParticleProviderRegistry.getInstance().register(AttackTells.SHAPE,
			sprites -> (options, level, x, y, z, xd, yd, zd, random) -> new TellShapeParticle(level, x, y, z, options, sprites));
	}

	/** The blow {@code owner} (entity id) was winding up is off: its shape goes now. */
	public static void calledOff(int owner) {
		java.util.List<TellShapeParticle> motes = RIDING.remove(owner);
		if (motes != null) {
			for (TellShapeParticle mote : java.util.List.copyOf(motes)) {
				mote.remove();
			}
		}
	}

	/** The shape now gathering or set on {@code owner}'s blow (not one scattering after a feint), or null. */
	private static TellShapeParticle current(int owner) {
		java.util.List<TellShapeParticle> motes = RIDING.get(owner);
		if (motes != null) {
			for (TellShapeParticle mote : motes) {
				if (mote.scattered < 0 && mote.isAlive()) {
					return mote;
				}
			}
		}
		return null;
	}

	/** The line ({@link GuardStances}) of the shape on {@code owner}'s blow, or {@link GuardStances#MID} with none. */
	public static int line(int owner) {
		TellShapeParticle mote = current(owner);
		return mote == null ? GuardStances.MID : mote.line;
	}

	/** How far {@code owner}'s shape has gathered (0 loose, 1 set), or -1 when its blow shows none (a player's swing). */
	public static float formed(int owner, float partial) {
		TellShapeParticle mote = current(owner);
		return mote == null ? -1.0F : mote.settled(partial);
	}

	/** A straight line across, the middle of it at the star. */
	private static double[][] row() {
		double[][] places = new double[AttackTells.SHAPE_MOTES][];
		for (int i = 0; i < places.length; i++) {
			places[i] = new double[] {-0.5 + i / (double) (places.length - 1), 0.0};
		}
		return places;
	}

	/**
	 * A chevron pointing up ({@code way} 1) or down (-1), its tip and four motes down each wing, the star at the middle of
	 * its height. Andy (2026-12-12): "instead of a full arrow it should just be a chevron like dawnwalker".
	 */
	private static double[][] arrow(double way) {
		double[][] places = new double[AttackTells.SHAPE_MOTES][];
		places[0] = new double[] {0.0, 0.25 * way};
		for (int i = 1; i < places.length; i++) {
			int out = (i + 1) / 2;
			double side = (i & 1) == 1 ? -1.0 : 1.0;
			places[i] = new double[] {side * 0.125 * out, (0.25 - 0.125 * out) * way};
		}
		return places;
	}

	/**
	 * A chevron lying on its side, pointing to the right: its tip and four motes back along each wing, the star at the
	 * middle of its width (the up and down chevrons of {@link #arrow}, turned).
	 */
	private static double[][] side() {
		double[][] places = new double[AttackTells.SHAPE_MOTES][];
		places[0] = new double[] {0.25, 0.0};
		for (int i = 1; i < places.length; i++) {
			int out = (i + 1) / 2;
			double side = (i & 1) == 1 ? -1.0 : 1.0;
			places[i] = new double[] {0.25 - 0.125 * out, side * 0.125 * out};
		}
		return places;
	}

	/** Which way a body faces (degrees): a living one's body, anything else its look. */
	private static float yaw(Entity entity) {
		return entity instanceof LivingEntity living ? living.yBodyRot : entity.getYRot();
	}

	/** The motes of an old shape drift off and fade (a feint turned the blade). */
	private void scatter() {
		if (this.scattered >= 0) {
			return;
		}
		this.scattered = 0;
		Vec3 out = new Vec3(this.x, this.y, this.z).subtract(this.anchor);
		this.drift = (out.lengthSqr() < 1.0E-4 ? this.loose : out).normalize().scale(SCATTER_SPEED);
	}

	/** How far through its gather it is (0 loose, 1 set), eased to slow as it arrives. */
	private float settled(float partial) {
		if (this.gather <= 0) {
			return 1.0F;
		}
		float t = KMth.clamp((this.age + partial) / this.gather, 0.0F, 1.0F);
		float left = 1.0F - t;
		return 1.0F - left * left * left;
	}

	/** Where it is now: its place in the shape, facing the camera, eased in from where it started. */
	private Vec3 at(float partial) {
		Entity camera = Minecraft.getInstance().getCameraEntity();
		Vec3 right = new Vec3(1.0, 0.0, 0.0);
		if (camera != null) {
			Vec3 toward = this.anchor.subtract(camera.getEyePosition());
			Vec3 flat = new Vec3(-toward.z, 0.0, toward.x);
			if (flat.lengthSqr() > 1.0E-6) {
				right = flat.normalize();
			}
		}
		double across = this.across, up = this.up;
		Entity owner = this.sideways == null ? null : this.level.getEntity(this.follow);
		if (owner != null) {
			// a middle blow: the chevron points to the side its weapon is on as you see it
			across = this.sideways[0] * IncomingBlowsClient.weaponSide(owner, partial) * AttackTells.SHAPE_SIZE;
			up = this.sideways[1] * AttackTells.SHAPE_SIZE;
		}
		Vec3 place = this.anchor.add(right.scale(across)).add(0.0, up, 0.0);
		return place.add(this.loose.scale(1.0F - this.settled(partial)));
	}

	private float size(float partial) {
		if (this.gather <= 0) {
			float t = this.age + partial;
			return SIZE * (t < 2.0F ? Mth.lerp(t / 2.0F, POP, 1.0F) : 1.0F);
		}
		float t = this.age + partial - this.gather;
		if (t < 0.0F) {
			return SIZE * Mth.lerp(this.settled(partial), LOOSE_SHARE, 1.0F);
		}
		// it sets with a small pop
		return SIZE * (t < 2.0F ? Mth.lerp(t / 2.0F, POP, 1.0F) : 1.0F);
	}

	@Override
	public void remove() {
		super.remove();
		if (this.follow >= 0) {
			java.util.List<TellShapeParticle> motes = RIDING.get(this.follow);
			if (motes != null && motes.remove(this) && motes.isEmpty()) {
				RIDING.remove(this.follow);
			}
		}
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		if (this.age++ >= this.lifetime) {
			this.remove();
			return;
		}
		if (this.scattered >= 0) {
			if (++this.scattered > SCATTER_TICKS) {
				this.remove();
				return;
			}
			this.setPos(this.x + this.drift.x, this.y + this.drift.y, this.z + this.drift.z);
			this.alpha = Math.max(0.0F, this.alpha * (1.0F - this.scattered / (float) SCATTER_TICKS));
			return;
		}
		if (this.follow >= 0) {
			Entity owner = this.level.getEntity(this.follow);
			if (owner == null || !owner.isAlive()) {
				this.remove();
				return;
			}
			// kept where it was put on the body, turned as the body has turned since
			this.anchor = owner.position().add(this.offset.yRot((float) Math.toRadians(this.facing - yaw(owner))));
		}
		Vec3 at = this.at(0.0F);
		this.setPos(at.x, at.y, at.z);
		int fadeFrom = this.lifetime - 2;
		float light = Mth.lerp(this.settled(0.0F), LOOSE_ALPHA, 1.0F);
		this.alpha = this.age < fadeFrom ? light : KMth.clamp(1.0F - (this.age - fadeFrom) / 2.0F, 0.0F, 1.0F);
	}

	@Override
	public float getQuadSize(float partial) {
		return this.size(partial);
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
