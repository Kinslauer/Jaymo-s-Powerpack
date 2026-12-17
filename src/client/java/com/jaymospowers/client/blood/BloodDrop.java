package com.jaymospowers.client.blood;

import com.jaymospowers.core.blood.BloodParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.joml.Vector3fc;

/**
 * (0.15.93) One drop of a {@link BloodParticles.Spray} (Iron's Simple Blood's {@code BloodParticle} and
 * {@code SpriteSheetBloodParticle}, ported): tossed up, falls hard, and where it lands leaves a {@link BloodPuddle}.
 * A sprite sheet ({@code frames} over 1: a spatter, spurt or swipe) plays its frames side by side; a swipe or spurt
 * ({@code directional}) turns to face the way it flies. Under water it drifts, slows, spreads and fades instead.
 * <p>(0.20.41) One that flies into a wall splats on it ({@link BloodWallMark#splat}). Magma blood glows as it flies.
 */
final class BloodDrop extends SingleQuadParticle {
	/** Ticks a sheet's frame shows for. */
	static final int TICKS_PER_FRAME = 3;
	/** How hard it falls, and how long it can fly (ticks: at least this, up to this many more). */
	static final float GRAVITY = 1.5F;
	static final int LIFE = 100, LIFE_SPREAD = 40;
	/** A drop starts this many times a vanilla particle's size (times the spray's scale). */
	static final float SIZE = 2.5F;
	/** Under water: its speed and fall are cut to this, and it fades this much a frame (and grows a little). */
	static final float UNDERWATER_SLOW = 0.5F, UNDERWATER_FALL = 0.1F, UNDERWATER_FADE = 0.005F;

	private final int color;
	private final int frames;
	private final boolean directional;
	private final float growIn;
	private boolean underwater;
	/** The drops alive now, counted for the F3 line ({@link #flying}). */
	private static final java.util.Set<BloodDrop> LIVE = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	/** Fell into water: it spreads this much bigger as a cloud. Into lava: it hisses this loud. A splat on landing: this loud, at most every this many ticks. */
	static final float CLOUD_GROW = 1.6F, HISS_VOLUME = 0.12F, SPLAT_VOLUME = 0.07F;
	static final int SPLAT_GAP = 3;
	/** A drop rising faster than this (blocks a tick) checks for a ceiling above it. */
	static final double CEILING_SPEED = 0.05;
	private static long lastSplat;
	/** (0.17.182) Whether it leaves its own splash where it lands (a cut's drip doesn't: the server lays its stain). */
	private final boolean stains;
	private boolean mirrored;
	/** (0.20.86) A drip: drawn on its sheet's first frame only. */
	private boolean still;
	/** Thrown by an artery's jet: where it lands it draws a line along the way it flew ({@link KitchenStains#jet}). */
	private boolean jet;

	BloodDrop(ClientLevel level, double x, double y, double z, double xd, double yd, double zd, SpriteSet sprites, int frames,
		int textureSize, boolean directional, int color, float scale, boolean stains) {
		super(level, x, y, z, xd, yd, zd, sprites.first());
		color = BloodSettings.tint(color);
		this.color = color;
		this.stains = stains;
		this.frames = frames;
		this.directional = directional;
		this.xd = xd;
		this.yd = yd * 1.5 + 0.15;
		this.zd = zd;
		this.quadSize *= 1.0F + this.random.nextFloat();
		this.scale(scale * SIZE);
		this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD);
		this.gravity = GRAVITY;
		this.setSprite(frames > 1 ? sprites.get(0, 1) : sprites.get(this.random));
		if (frames > 1) {
			this.quadSize *= textureSize / 16.0F;
		}
		this.setColor(BloodPuddle.red(color), BloodPuddle.green(color), BloodPuddle.blue(color));
		this.growIn = 1.0F + this.random.nextFloat();
		this.mirrored = this.random.nextBoolean();
		var spawnedIn = level.getFluidState(BlockPos.containing(x, y, z));
		this.underwater = !spawnedIn.isEmpty();
		if (spawnedIn.is(net.minecraft.tags.FluidTags.LAVA)) {
			// blood let out in lava is gone at once
			this.remove();
			return;
		}
		LIVE.add(this);
		if (this.underwater) {
			this.xd *= UNDERWATER_SLOW;
			this.yd *= UNDERWATER_SLOW;
			this.zd *= UNDERWATER_SLOW;
			this.gravity *= UNDERWATER_FALL;
		}
	}

	/** How many drops are in the air now. */
	static int flying() {
		int n = 0;
		for (BloodDrop drop : LIVE) {
			if (drop.isAlive()) {
				n++;
			}
		}
		return n;
	}

	/** An artery's jet threw it: with Kitchen's stains, it draws a line where it lands. */
	void jet() {
		this.jet = true;
	}

	/** Its size as one of Kitchen's drops (about 0.4 to 1.6). */
	private float kitchenSize() {
		return Mth.clamp(this.getQuadSize(0.0F) * 2.0F, 0.4F, 1.6F);
	}

	/** (0.20.41) A drop off the end of a run on a wall: no toss, it just falls. */
	BloodDrop drip() {
		// (0.20.86) it stays a drop the whole way down (its sheet's first frame), never opening into the star
		this.still = true;
		this.xd = 0.0;
		this.zd = 0.0;
		this.yd = -0.02;
		return this;
	}

	@Override
	protected int getLightCoords(float partialTick) {
		// (0.20.41) magma glows
		return this.color == BloodParticles.MAGMA ? 0xF000F0 : super.getLightCoords(partialTick);
	}

	@Override
	public void tick() {
		double px = this.x, py = this.y, pz = this.z, pxd = this.xd, pyd = this.yd, pzd = this.zd;
		super.tick();
		if (this.stains && !this.underwater && !this.removed && !this.onGround && this.alpha > 0.5F && pyd > CEILING_SPEED) {
			// it flew up into the underside of a block: a splat there that drips
			Vec3 up = new Vec3(px, py, pz);
			var roof = this.level.clip(new ClipContext(up, up.add(0.0, pyd + 0.1, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
				CollisionContext.empty()));
			if (roof.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && roof.getDirection() == net.minecraft.core.Direction.DOWN) {
				BloodCeilingMark.splat(this.level, roof.getLocation().x, roof.getLocation().y, roof.getLocation().z, this.color, this.getQuadSize(0.0F));
				this.remove();
				return;
			}
		}
		if (this.stains && !this.underwater && !this.removed && !this.onGround && this.alpha > 0.5F
			&& (pxd != 0.0 && this.xd == 0.0 || pzd != 0.0 && this.zd == 0.0)) {
			// (0.20.41) it hit a wall: find the face it hit and splat there
			Vec3 from = new Vec3(px, py, pz);
			Vec3 to = from.add(pxd * 2.0 + Math.signum(pxd) * 0.1, pyd, pzd * 2.0 + Math.signum(pzd) * 0.1);
			var hit = this.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
			if (hit.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK && hit.getDirection().getAxis() != net.minecraft.core.Direction.Axis.Y) {
				if (this.jet && KitchenStains.on()) {
					KitchenStains.jet(this.level, hit, new Vec3(pxd, pyd, pzd), this.color, this.kitchenSize());
					this.remove();
					return;
				}
				BloodWallMark.splat(this.level, hit.getBlockPos(), hit.getLocation(), hit.getDirection(), this.color, this.getQuadSize(0.0F));
				this.remove();
				return;
			}
		}
		if (this.underwater) {
			this.gravity *= 0.99F;
		} else if (!this.removed && this.enterFluid()) {
			return;
		}
		if (this.onGround) {
			if (this.stains && this.alpha > 0.5F) {
				// (a drop that has faded under water leaves nothing)
				Vec3 at = new Vec3(this.x, this.y, this.z);
				Vec3 ground = this.level.clip(new ClipContext(at.add(0.0, 0.6, 0.0), at, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE,
					CollisionContext.empty())).getLocation();
				if (this.jet && KitchenStains.on() && this.color != BloodParticles.MAGMA) {
					// an artery's jet: a line along the floor the way it flew (and up a wall it meets)
					KitchenStains.jet(this.level, new net.minecraft.world.phys.BlockHitResult(ground, net.minecraft.core.Direction.UP,
						BlockPos.containing(ground.x, ground.y - 0.01, ground.z), false), new Vec3(pxd, pyd, pzd), this.color, this.kitchenSize());
					this.splat();
					this.remove();
					return;
				}
				this.level.addParticle(new BloodParticles.Puddle(this.color, this.getQuadSize(0.0F)), true, false, ground.x, ground.y, ground.z,
					0.0, 0.0, 0.0);
				this.splat();
			}
			this.remove();
		}
	}

	/**
	 * Falling into water, it turns to a cloud that drifts, spreads and fades; into lava, it hisses away in a puff of
	 * smoke. True if it's gone.
	 */
	private boolean enterFluid() {
		BlockPos pos = BlockPos.containing(this.x, this.y, this.z);
		var fluid = this.level.getFluidState(pos);
		if (fluid.isEmpty()) {
			return false;
		}
		if (fluid.is(net.minecraft.tags.FluidTags.LAVA)) {
			this.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, this.x, pos.getY() + fluid.getHeight(this.level, pos), this.z,
				0.0, 0.05, 0.0);
			this.level.playLocalSound(this.x, this.y, this.z, net.minecraft.sounds.SoundEvents.LAVA_EXTINGUISH, net.minecraft.sounds.SoundSource.BLOCKS,
				HISS_VOLUME, 1.8F + this.random.nextFloat() * 0.4F, false);
			this.remove();
			return true;
		}
		// (the first time it meets water) a cloud on the surface and heavy bits that sink
		BloodCloud.spill(this.level, this.x, pos.getY() + fluid.getHeight(this.level, pos), this.z, this.color, this.getQuadSize(0.0F));
		this.underwater = true;
		this.xd *= UNDERWATER_SLOW;
		this.yd *= UNDERWATER_SLOW * 0.5;
		this.zd *= UNDERWATER_SLOW;
		this.gravity *= UNDERWATER_FALL;
		this.scale(CLOUD_GROW);
		return false;
	}

	/** A quiet wet splat where it lands, now and then (a spray of many drops makes one or two, not a rattle). */
	private void splat() {
		long now = this.level.getGameTime();
		if (now - lastSplat < SPLAT_GAP || this.color == BloodParticles.MAGMA) {
			return;
		}
		lastSplat = now;
		this.level.playLocalSound(this.x, this.y, this.z, net.minecraft.sounds.SoundEvents.SLIME_SQUISH_SMALL, net.minecraft.sounds.SoundSource.NEUTRAL,
			SPLAT_VOLUME, 1.3F + this.random.nextFloat() * 0.5F, false);
	}

	@Override
	public float getQuadSize(float partialTick) {
		float age = this.age + partialTick;
		return super.getQuadSize(partialTick) * (age > this.growIn ? 1.0F : age / (this.growIn * 2.0F) + 0.5F);
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return this.underwater ? SingleQuadParticle.Layer.TRANSLUCENT : SingleQuadParticle.Layer.OPAQUE;
	}

	/**
	 * (0.20.66) A drop this close (blocks, sideways) under a first-person camera isn't drawn: it is the viewer's own
	 * bleeding, falling past their eyes, and drawn there it looked like the stains ahead splattering by themselves (Andy:
	 * "the stains on the ground were splattering when it should have been static"). Its stain still lands.
	 */
	static final double OWN_DRIP_REACH = 0.45;

	@Override
	public void extract(QuadParticleRenderState state, Camera camera, float partialTick) {
		if (ownDrip(camera, partialTick) || atTheEye(camera, partialTick)) {
			return;
		}
		if (KitchenStains.on()) {
			// drawn as one of Kitchen's streaks (Andy's pick: flying drops as small red streaks); in water it's Kitchen's cloud
			if (this.underwater) {
				this.remove();
				return;
			}
			KitchenStains.streak(Mth.lerp(partialTick, this.xo, this.x), Mth.lerp(partialTick, this.yo, this.y), Mth.lerp(partialTick, this.zo, this.z),
				this.xd, this.yd, this.zd, this.color, this.kitchenSize());
			return;
		}
		if (this.directional) {
			Vector3fc left = camera.leftVector();
			double length = Math.sqrt(this.xd * this.xd + this.zd * this.zd);
			if (length > 1.0E-6) {
				double dot = (left.x() * this.xd + left.z() * this.zd) / length;
				if (Math.abs(dot) > 0.1) {
					// the sheet is drawn flying right: mirror it when it flies left on screen
					this.mirrored = dot >= 0.0;
				}
			}
		}
		if (this.underwater) {
			this.alpha -= UNDERWATER_FADE;
			this.scale(1.005F);
			if (this.alpha < 0.1F) {
				this.remove();
				return;
			}
		}
		super.extract(state, camera, partialTick);
	}

	/** (0.20.66) Whether it falls right past a first-person viewer's eyes ({@link #OWN_DRIP_REACH}). */
	private boolean ownDrip(Camera camera, float partialTick) {
		if (camera.isDetached()) {
			return false;
		}
		Vec3 eye = camera.position();
		double x = Mth.lerp(partialTick, this.xo, this.x), y = Mth.lerp(partialTick, this.yo, this.y), z = Mth.lerp(partialTick, this.zo, this.z);
		double dx = x - eye.x, dz = z - eye.z;
		return y < eye.y + 0.1 && dx * dx + dz * dz < OWN_DRIP_REACH * OWN_DRIP_REACH;
	}

	/** Whether it has already landed on the screen ({@link BloodScreen}): it lands once. */
	private boolean onScreen;

	/**
	 * Whether it's within {@link BloodScreen#NEAR} of a first-person eye: not drawn there (its 16-pixel picture, that
	 * close, filled the bottom of the view with red blocks). One in front of the eye and flying at it lands on the screen
	 * where it would have hit, once; it still flies on and leaves its stain where it falls.
	 */
	private boolean atTheEye(Camera camera, float partialTick) {
		if (camera.isDetached()) {
			return false;
		}
		Vec3 eye = camera.position();
		double dx = Mth.lerp(partialTick, this.xo, this.x) - eye.x, dy = Mth.lerp(partialTick, this.yo, this.y) - eye.y,
			dz = Mth.lerp(partialTick, this.zo, this.z) - eye.z;
		double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
		if (distance >= BloodScreen.NEAR) {
			return false;
		}
		if (!this.onScreen && !this.underwater && comingAtTheEye(dx, dy, dz)) {
			this.onScreen = true;
			BloodScreen.drop(camera, dx, dy, dz, this.getQuadSize(partialTick), this.color);
		}
		return true;
	}

	/** Whether, {@code (dx, dy, dz)} from the eye, it's flying at it: closing in, on a line passing within {@link BloodScreen#EYE_MISS}. */
	private boolean comingAtTheEye(double dx, double dy, double dz) {
		double speed = this.xd * this.xd + this.yd * this.yd + this.zd * this.zd;
		double closing = this.xd * dx + this.yd * dy + this.zd * dz;
		if (speed < 1.0E-6 || closing >= 0.0) {
			return false;
		}
		// (how far the line it flies on passes from the eye: what's left of the way to it once its run toward the eye is taken off)
		double miss = dx * dx + dy * dy + dz * dz - closing * closing / speed;
		return miss < BloodScreen.EYE_MISS * BloodScreen.EYE_MISS;
	}

	@Override
	protected float getU0() {
		return this.mirrored ? this.frameU(1) : this.frameU(0);
	}

	@Override
	protected float getU1() {
		return this.mirrored ? this.frameU(0) : this.frameU(1);
	}

	/** The left ({@code 0}) or right ({@code 1}) edge of the frame showing now. */
	private float frameU(int edge) {
		float u0 = super.getU0(), u1 = super.getU1();
		if (this.frames <= 1) {
			return edge == 0 ? u0 : u1;
		}
		int frame = this.still ? 0 : Math.min(this.age / TICKS_PER_FRAME, this.frames - 1);
		return Mth.lerp((frame + edge) / (float) this.frames, u0, u1);
	}
}
