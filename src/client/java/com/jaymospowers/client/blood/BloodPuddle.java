package com.jaymospowers.client.blood;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.jaymospowers.core.blood.BloodBurn;
import com.jaymospowers.core.blood.BloodParticles;
import com.jaymospowers.core.blood.BloodTrail;
import java.util.List;
import java.util.Arrays;

/**
 * (0.15.93) A pool of blood on the ground (Iron's Simple Blood's {@code BloodGroundParticle}, ported): a square of one
 * of its puddle sprites, turned a random quarter, laid flat over the tops of the blocks under it (slabs, stairs and
 * steps too, each top its own piece, fainter the further down it falls), up to {@link #MAX_DROP} below where it landed.
 * It splats in, stays, then shrinks and fades. Drawn by {@link BloodDecals}, not as a camera-facing quad.
 *
 * <p>(0.17.182) One of the server's lasting stains ({@link BloodTrail}) lies as long as the server says, darkening to a
 * dried brown as it ages (so a trail reads fresh to old), and fades over {@link BloodTrail#FADE}.
 *
 * <p>(0.20.41, Hematic's ideas) A pool that spreads over the edge of a drop-off pours down the side
 * ({@link BloodWallMark#edges}). A bloody footprint ({@link BloodParticles.Puddle#print}) is one sole, turned the way its
 * walker went and laid flat where it fell. Magma blood ({@link BloodParticles#MAGMA}) glows bright and cools to a dark crust
 * ({@link #shade}, {@link #glow}), smoking while it's hot.
 *
 * <p>(Cruor's ideas) What it lies on changes it ({@link BloodSurfaces}): cloth soaks it small and dark, earth drinks it
 * dull and soon, glass and ice smear it thin; a fresh pool on a thin floor drips through from the underside. A passing
 * pool lasts as long as the player's blood setting says ({@link BloodSettings}).
 */
public final class BloodPuddle extends Particle implements BloodDecals.Decal {
	/** Its starting opacity; how long it takes to splat in (ticks); how far down it can lie (blocks). */
	static final float ALPHA = 0.7F, SPLAT_IN = 1.5F, MAX_DROP = 2.0F;
	/** How long it lasts (ticks: at least this, up to this many more), the last {@link #FADE} of them fading. */
	static final int LIFE = 1200, LIFE_SPREAD = 600, FADE = 150;
	/** (0.17.182) A stain is fully dried this far through its life, and dried blood is this dark. */
	static final float DRIED_AT = 0.5F, DRIED = 0.45F;
	/** A puddle is this many blocks across at scale 1. */
	static final float SIZE = 1.5F;
	/** (0.19.55) A smear ({@code BloodTrail.smear}) is this many times as long as a puddle across, and this many times as narrow. */
	static final float SMEAR_LONG = 1.9F, SMEAR_NARROW = 0.5F;
	/** (0.19.62) A stain drawn smaller by blood magic eases down this share of its size a tick; one restained with fewer than this many ticks left (drawn dry) fades over them. */
	static final float DRAWN_EASE = 0.12F;
	static final int QUICK_FADE_UNDER = 100;
	private static final double SAME_HEIGHT = 1.0E-4;
	/**
	 * How far a decal sits above the surface it's drawn on, plus a per-decal jitter so overlapping decals don't
	 * flicker in step. Kept to a few thousandths of a block: enough to clear coplanar z-fighting with the block, small
	 * enough that a puddle hanging over a slab edge or lying on a carpet or snow layer stays flush instead of floating.
	 * The flicker itself is stopped by drawing through {@link BloodDecals#DECAL_LAYER}: its pipeline is the translucent
	 * particle pipeline with a depth bias, so a decal coplanar with a block stays flush past a few dozen blocks; the
	 * lift stays tiny and only needs to clear exact coplanarity.
	 */
	static final float DECAL_LIFT = 0.002F, DECAL_LIFT_JITTER = 0.002F;
	/** (0.21.x) Puddles at the edge of view distance fade out over these last blocks instead of popping at it. */
	static final float DRAW_DISTANCE_FADE = 8.0F;
	/** (0.19.63) A water puddle's opacity, its colour, how long it takes to dry up (ticks), and the biggest it grows (scale). */
	static final float WET_ALPHA = 0.5F;
	static final int WATER = 0x8EA4B6;
	static final int WET_FADE = 400;
	static final float WET_MAX_SCALE = 1.6F;
	/**
	 * A pool grown big lies thicker: from this scale up to that one it goes from {@link #ALPHA} to this opacity and its
	 * colour to this share of itself (magma keeps its glow).
	 */
	static final float THICK_FROM = 0.6F, THICK_FULL = 1.8F, THICK_ALPHA = 0.88F, THICK_DARK = 0.72F;
	/** A piece of a drag trail is this opaque: the pieces overlap, so the smear darkens where they pile up. */
	static final float DRAG_ALPHA = 0.55F;
	/**
	 * Splash pools (not the server's stains): another drop landing on one adds this share of its own size (by area) to it,
	 * to at most this scale; a grown pool eases out by this share of its size a tick.
	 */
	static final float POOL_GROW = 1.0F, POOL_MAX_SCALE = 1.8F, POOL_EASE = 0.15F;
	/** A pool soaked into a bigger one it touched shrinks away over this many ticks. */
	static final int POOLED_FADE = 20;

	private float baseSize;
	/** (0.19.62) The size it's easing to (blood magic drawing it down), and how long its last fade takes once drawn dry (ticks; 0: the usual). */
	private float targetSize;
	private int quickFade;
	/** (0.17.182) Whether it's one of the server's lasting stains (darkens as it dries, fades slowly). */
	private final boolean stain;
	/** (0.19.63) Whether it's water (rain or drips: never darkens, dries up slowly). */
	private final boolean wet;
	private final float yaw;
	/** (0.19.55) Its stretch east-west and north-south (1 and 1 round; a smear long one way and narrow the other). */
	private final float stretchX, stretchZ;
	private final float r, g, b;
	private final float zFight;
	private final TextureAtlasSprite sprite;
	/** Round (not a smear, drag piece or footprint), and a piece of a drag trail. */
	private final boolean round, drag;
	/** The game time it was made. */
	private final long born;
	/** (0.20.41) A footprint: its turn (radians, as yaw) and whether it's a right foot (its sole mirrored); its colour as it is. */
	private final boolean print;
	private final float printYaw;
	private final boolean rightFoot;
	private final int color;
	private final boolean magma;
	/** What it lies on, and the thin floor it soaks through (null: none). */
	private final BloodSurfaces.Surface surface;
	private final @org.jspecify.annotations.Nullable BlockPos soakThrough;
	/** Drops it can still let fall through {@link #soakThrough}. */
	private int soakDrops = BloodSurfaces.SOAK_DROPS;
	/**
	 * With Kitchen's stains ({@link KitchenStains}): the size (blocks across) painted into them so far (0: not yet), whether
	 * its fading away has been passed on, and whether it ran into a bigger pool (its blood stays, part of that one).
	 */
	private float painted;
	private boolean fadeSent, pooledAway;
	/** Painted blood lies this share of its size across from its middle (the round sprites' blood filled about this much of them). */
	static final float PAINT_RADIUS = 0.32F;

	BloodPuddle(ClientLevel level, double x, double y, double z, SpriteSet sprites, int color, float scale, int age, int life) {
		this(level, x, y, z, sprites, color, scale, age, life, BloodParticles.Puddle.ROUND);
	}

	BloodPuddle(ClientLevel level, double x, double y, double z, SpriteSet sprites, int color, float scale, int age, int life, int shape) {
		this(level, x, y, z, sprites, color, scale, age, life, shape, false);
	}

	/**
	 * (0.19.63) A puddle of water (rain pooling, drips off a wet body) this big, lying {@code life} ticks before it starts to
	 * dry up; {@link #feed} keeps it (and grows it) while more water falls on it.
	 */
	public static BloodPuddle water(ClientLevel level, double x, double y, double z, SpriteSet sprites, float scale, int life) {
		return new BloodPuddle(level, x, y, z, sprites, WATER, scale, 0, life, BloodParticles.Puddle.ROUND, true);
	}

	private BloodPuddle(ClientLevel level, double x, double y, double z, SpriteSet sprites, int color, float scale, int age, int life, int shape,
		boolean wet) {
		super(level, x, y, z, 0.0, 0.0, 0.0);
		this.wet = wet;
		this.color = color;
		this.magma = color == BloodParticles.MAGMA;
		this.print = BloodParticles.Puddle.print(shape);
		int printDir = this.print ? (shape - BloodParticles.Puddle.PRINT) % BloodParticles.Puddle.PRINT_RIGHT : 0;
		this.rightFoot = this.print && shape - BloodParticles.Puddle.PRINT >= BloodParticles.Puddle.PRINT_RIGHT;
		this.printYaw = printDir * Mth.PI / 8.0F;
		if (this.print) {
			shape = BloodParticles.Puddle.ROUND;
		}
		this.xd = 0.0;
		this.yd = 0.0;
		this.zd = 0.0;
		this.baseSize = SIZE * scale;
		this.targetSize = this.baseSize;
		boolean round = shape == BloodParticles.Puddle.ROUND;
		this.round = round && !this.print;
		this.born = level.getGameTime();
		this.drag = BloodParticles.Puddle.drag(shape);
		// (0.19.55) a smear is only ever turned end for end, so its sprite stays drawn out along its length
		this.yaw = (round ? this.random.nextInt(4) : this.random.nextInt(2) * 2) * Mth.HALF_PI;
		if (this.drag) {
			// a drag-trail piece: as wide as the body that left it, a little longer the way it was dragged
			boolean alongX = shape == BloodParticles.Puddle.DRAG_X;
			this.stretchX = alongX ? BloodParticles.Puddle.DRAG_LONG : BloodParticles.Puddle.DRAG_WIDE;
			this.stretchZ = alongX ? BloodParticles.Puddle.DRAG_WIDE : BloodParticles.Puddle.DRAG_LONG;
		} else {
			this.stretchX = round ? 1.0F : shape == BloodParticles.Puddle.SMEAR_X ? SMEAR_LONG : SMEAR_NARROW;
			this.stretchZ = round ? 1.0F : shape == BloodParticles.Puddle.SMEAR_Z ? SMEAR_LONG : SMEAR_NARROW;
		}
		this.stain = !wet && life > 0;
		if (wet) {
			this.lifetime = life + WET_FADE;
		} else if (this.stain) {
			this.age = age;
			this.lifetime = age + life;
		} else {
			this.lifetime = LIFE + this.random.nextInt(LIFE_SPREAD);
		}
		this.gravity = 1.0F;
		SpriteSet prints = BloodClient.printSprites();
		this.sprite = this.print && prints != null ? prints.get(0, 1) : sprites.get(this.random);
		this.r = red(color);
		this.g = green(color);
		this.b = blue(color);
		this.zFight = this.random.nextFloat();
		if (!wet && !this.print) {
			this.surface = BloodSurfaces.under(level, x, y, z);
			this.baseSize *= this.surface.size;
			this.targetSize = this.baseSize;
			if (!this.stain) {
				this.lifetime = Math.max(FADE + 20, Math.round(this.lifetime * this.surface.life * BloodSettings.lifeShare()));
			} else {
				this.lifetime = this.age + this.drawnLife(life);
			}
			this.soakThrough = BloodSurfaces.soaksThrough(level, x, y, z);
		} else {
			this.surface = BloodSurfaces.Surface.PLAIN;
			this.soakThrough = null;
		}
		if (!wet && !this.print && round) {
			// (0.20.41) a pool spread over a ledge pours down its side
			BloodWallMark.edges(level, x, y, z, this.baseSize, color, this.age, this.lifetime - this.age, this.stain, this);
		}
		if (this.magma && this.age < 40) {
			level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, x, y + 0.05, z, 0.0, 0.04, 0.0);
			level.addParticle(net.minecraft.core.particles.ParticleTypes.LAVA, x, y + 0.05, z, 0.0, 0.0, 0.0);
		}
	}

	/**
	 * (0.20.41) The colour blood of {@code color} shows {@code age} ticks after it was spilt: a lasting stain
	 * ({@code stain}) darkens to dried brown; magma glows its own orange, then cools to a crust.
	 */
	static int shade(int color, float age, boolean stain) {
		if (color == BloodParticles.MAGMA) {
			float cool = Mth.clamp(age / BloodParticles.MAGMA_COOLS, 0.0F, 1.0F);
			return ARGB.srgbLerp(cool * cool, BloodParticles.MAGMA, BloodParticles.MAGMA_CRUST) & 0xFFFFFF;
		}
		if (!stain) {
			return color & 0xFFFFFF;
		}
		float dried = Mth.lerp(Mth.clamp(age / (BloodTrail.LIFE * DRIED_AT), 0.0F, 1.0F), 1.0F, DRIED);
		return ARGB.color(0, Math.round(red(color) * dried * 255.0F), Math.round(green(color) * dried * 255.0F), Math.round(blue(color) * dried * 255.0F))
			& 0xFFFFFF;
	}

	/** (0.20.41) Hot magma blood lights itself: {@code light} with its block light raised by how hot it still is. */
	static int glow(int light, float age) {
		float heat = 1.0F - Mth.clamp(age / BloodParticles.MAGMA_COOLS, 0.0F, 1.0F);
		int block = Math.max(light >> 4 & 0xF, Math.round(heat * 15.0F));
		return light & 0xFFFF0000 | block << 4;
	}

	/** (0.17.182) The server grew this stain (more blood fell on it): its new size, age and the ticks it has left. */
	/**
	 * How long a lasting stain with {@code life} ticks left is drawn here: the surface's share (glass and ice wipe off
	 * soon, earth drinks it, cloth keeps it) and the blood setting's. Only the drawing: the server keeps the stain for
	 * tracking and blood magic all the same. A stain being drawn dry ({@link #QUICK_FADE_UNDER}) keeps its own time.
	 */
	private int drawnLife(int life) {
		if (life < QUICK_FADE_UNDER || this.surface == null) {
			return life;
		}
		return Math.max(FADE + 20, Math.round(life * this.surface.life * BloodSettings.lifeShare()));
	}

	void restain(float scale, int age, int life) {
		this.targetSize = SIZE * scale;
		if (this.targetSize > this.baseSize) {
			// (grown: at once; drawn smaller by blood magic: it eases down, tick)
			this.baseSize = this.targetSize;
		}
		this.age = Math.max(this.age, age);
		this.lifetime = this.age + this.drawnLife(life);
		// (0.19.62) drawn dry: it fades over the little time it has left, not all at once (fresh blood on it: as before)
		this.quickFade = life < QUICK_FADE_UNDER ? Math.max(1, life) : 0;
	}

	/** (0.20.54) How often a passing pool checks for rain on it (ticks), and how long it then takes to wash away. */
	static final int RAIN_CHECK = 20, RAIN_WASH = 100;
	/** A passing pool beside fire or lava burns away over this many ticks. */
	static final int BURN_AWAY = 20;
	/** A pool on a stair or slab runs down to the step below this often (ticks, by chance), at most this many times. */
	static final int STEP_EVERY = 12, STEPS = 4;
	static final float STEP_CHANCE = 0.6F;
	private int stepsLeft = STEPS;

	/** Whether water stands or runs at this spot (a bucket poured over it, a flood): it washes the blood that's only for show away. */
	static boolean underWater(ClientLevel level, double x, double y, double z) {
		net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(x, y, z);
		return level.hasChunkAt(pos) && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER);
	}

	/** Scrubbed off ({@code BloodClient.wipe}): a passing pool fades away over {@code ticks}. Lasting stains are the server's to scrub. */
	void wipe(int ticks) {
		if (!this.wet && !this.stain && this.lifetime - this.age > ticks) {
			this.lifetime = this.age + ticks;
			this.quickFade = ticks;
		}
	}

	/** Whether it is a lasting stain that has been scrubbed, washed or drawn away (or is gone): the runs it fed down a wall go with it. */
	boolean emptied() {
		return !this.isAlive() || this.stain && this.targetSize <= 0.0F;
	}

	/** Whether there's blood to see here: not water, and not already going. */
	boolean bloody() {
		return this.isAlive() && !this.wet && this.targetSize > 0.0F && this.quickFade == 0;
	}

	/** (0.20.54) Whether rain falls on this spot (a client-side check, for the blood that's only for show). */
	static boolean rainedOn(ClientLevel level, double x, double y, double z) {
		if (!level.isRaining()) {
			return false;
		}
		net.minecraft.core.BlockPos pos = net.minecraft.core.BlockPos.containing(x, y, z);
		return level.hasChunkAt(pos) && level.isRainingAt(pos);
	}

	@Override
	public void tick() {
		super.tick();
		// (0.20.54) rain washes a passing pool away (a lasting stain is washed by the server, BloodTrail.wash)
		if (!this.wet && !this.stain && this.age % RAIN_CHECK == 0 && this.lifetime - this.age > RAIN_WASH
			&& (rainedOn(this.level, this.x, this.y + 0.5, this.z) || underWater(this.level, this.x, this.y + 0.05, this.z))) {
			this.lifetime = this.age + RAIN_WASH;
			this.quickFade = RAIN_WASH;
		}
		// fire or lava beside it burns a passing pool away (a lasting stain is burned by the server, BloodTrail.wash)
		if (!this.wet && !this.stain && this.age % RAIN_CHECK == 0 && this.lifetime - this.age > BURN_AWAY
			&& BloodBurn.near(this.level, net.minecraft.core.BlockPos.containing(this.x, this.y + 0.1, this.z))) {
			this.lifetime = this.age + BURN_AWAY;
			this.quickFade = BURN_AWAY;
			this.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, this.x, this.y + 0.1, this.z, 0.0, 0.03, 0.0);
		}
		// a pool lying on a stair or slab runs down to the step below
		if (this.stepsLeft > 0 && this.round && !this.wet && !this.print && this.quickFade == 0 && this.age % STEP_EVERY == 0
			&& this.random.nextFloat() < STEP_CHANCE && BloodWallMark.stepDown(this.level, this.x, this.y, this.z, this.baseSize, this.color)) {
			this.stepsLeft--;
		}
		// a fresh pool on a thin floor drips through from its underside
		if (this.soakThrough != null && this.soakDrops > 0 && this.age < BloodSurfaces.SOAK_TICKS && !this.magma
			&& this.random.nextFloat() < BloodSurfaces.SOAK_DRIP * Math.min(1.5F, this.baseSize / SIZE)) {
			this.soakDrops--;
			double dx = Mth.clamp(this.x + (this.random.nextFloat() - 0.5F) * this.baseSize * 0.5, this.soakThrough.getX() + 0.05,
				this.soakThrough.getX() + 0.95);
			double dz = Mth.clamp(this.z + (this.random.nextFloat() - 0.5F) * this.baseSize * 0.5, this.soakThrough.getZ() + 0.05,
				this.soakThrough.getZ() + 0.95);
			BlockState floor = this.level.getBlockState(this.soakThrough);
			double bottom = floor.getShape(this.level, this.soakThrough).isEmpty() ? 0.0 : floor.getShape(this.level, this.soakThrough).min(
				net.minecraft.core.Direction.Axis.Y);
			BloodClient.drip(this.level, dx, this.soakThrough.getY() + bottom - 0.03, dz, this.color, 0.6F);
		}
		if (this.magma && this.age < BloodParticles.MAGMA_COOLS / 2 && this.random.nextFloat() < 0.03F) {
			this.level.addParticle(net.minecraft.core.particles.ParticleTypes.SMOKE, this.x + (this.random.nextFloat() - 0.5F) * this.baseSize * 0.6,
				this.y + 0.05, this.z + (this.random.nextFloat() - 0.5F) * this.baseSize * 0.6, 0.0, 0.03, 0.0);
		}
		if (this.baseSize > this.targetSize) {
			this.baseSize = Math.max(this.targetSize, this.baseSize - Math.max(DRAWN_EASE * this.baseSize, 0.01F));
		} else if (this.baseSize < this.targetSize) {
			// pooled into: it spreads out to its new size
			this.baseSize = Math.min(this.targetSize, this.baseSize + Math.max(POOL_EASE * this.baseSize, 0.01F));
		}
		if (!this.wet && KitchenStains.on()) {
			this.paint();
		}
	}

	/**
	 * Paints it into Kitchen's stains: laid when it lands, more as it grows, its edges peeled in as blood magic draws it
	 * smaller, and faded when it's wiped, washed or burned away. Kitchen keeps the pixels (drying, ten minutes) after this
	 * pool is gone.
	 */
	private void paint() {
		if (this.quickFade > 0) {
			if (!this.fadeSent && !this.pooledAway && this.painted > 0.0F) {
				this.fadeSent = true;
				if (this.stain && this.targetSize < this.painted * 0.92F) {
					// drawn dry by blood magic: what's left peels away toward the caster's thread
					KitchenStains.erode(this.level, this.x, this.y, this.z, this.painted * PAINT_RADIUS * 1.4F + 0.2F, 0.0F);
				} else {
					KitchenStains.fade(this.level, this.x, this.y, this.z, this.painted * PAINT_RADIUS, this.quickFade);
				}
			}
			return;
		}
		if (this.print) {
			if (this.painted == 0.0F) {
				this.painted = this.baseSize;
				KitchenStains.print(this.level, this.x, this.y, this.z, this.printYaw, this.color, 0.8F, Mth.clamp(this.baseSize / (SIZE * 0.35F),
					0.6F, 1.4F));
			}
			return;
		}
		if (this.baseSize > this.painted * 1.06F + 0.01F) {
			float thick = this.round ? Mth.clamp((this.baseSize / SIZE - THICK_FROM) / (THICK_FULL - THICK_FROM), 0.0F, 1.0F) : 0.0F;
			KitchenStains.pool(this.level, this.x, this.y, this.z, this.color, this.baseSize * PAINT_RADIUS, this.stretchX,
				this.stretchZ, this.drag ? 0.0F : thick, this.magma);
			this.painted = this.baseSize;
		} else if (this.painted > 0.0F && this.baseSize < this.painted * 0.92F) {
			// drawn smaller (blood magic): its edges peel in toward what's left
			KitchenStains.erode(this.level, this.x, this.y, this.z, this.painted * PAINT_RADIUS * 1.4F + 0.2F, this.baseSize * PAINT_RADIUS);
			this.painted = this.baseSize;
		}
	}

	/** (0.19.63) More water fell on this puddle: it lasts at least {@code life} more ticks and grows by {@code grow} (scale). */
	public void feed(int life, float grow) {
		if (!this.wet) {
			return;
		}
		this.lifetime = Math.max(this.lifetime, this.age + life + WET_FADE);
		this.baseSize = Math.min(SIZE * WET_MAX_SCALE, this.baseSize + SIZE * grow);
		// (kept: it no longer eases back down to the size it was laid at)
		this.targetSize = Math.max(this.targetSize, this.baseSize);
	}

	/** Whether a splash of {@code color} landing on it may pool into it: a passing pool of that blood, round and not yet fading away. */
	boolean poolable(int color) {
		// (one the particle engine never took never ticks: past a few ticks unticked it's no pool to grow)
		boolean lying = this.age > 0 || this.level.getGameTime() - this.born < 5L;
		return lying && !this.wet && !this.stain && this.round && this.color == color && this.isAlive() && this.quickFade == 0
			&& this.targetSize > 0.0F && this.lifetime - this.age > FADE;
	}

	/** The size it's growing to (blocks across). */
	float grownSize() {
		return this.targetSize;
	}

	/**
	 * More blood landed on this pool, a splash {@code size} blocks across: it spreads out by that much more area (to at most
	 * {@link #POOL_MAX_SCALE}), lies thicker and darker for it ({@link #THICK_FROM}), and lies fresh again. Returns whether
	 * full, it stays as big but still lies fresh.
	 */
	void pool(float size) {
		float grown = (float) Math.sqrt(this.targetSize * this.targetSize + POOL_GROW * size * size);
		this.targetSize = Math.max(this.targetSize, Math.min(SIZE * POOL_MAX_SCALE, grown));
		this.lifetime = Math.max(this.lifetime, this.age + LIFE);
	}

	/** Whether {@code other} (a pool it now touches) fits into it; if so it takes it, and {@code other} shrinks away. */
	boolean absorb(BloodPuddle other) {
		float both = (float) Math.sqrt(this.targetSize * this.targetSize + other.targetSize * other.targetSize);
		if (both > SIZE * POOL_MAX_SCALE) {
			return false;
		}
		this.targetSize = both;
		this.lifetime = Math.max(this.lifetime, this.age + LIFE);
		other.targetSize = 0.0F;
		other.lifetime = Math.min(other.lifetime, other.age + POOLED_FADE);
		other.quickFade = POOLED_FADE;
		other.pooledAway = true;
		return true;
	}

	/** (0.19.63) Where it lies. */
	public Vec3 position() {
		return new Vec3(this.x, this.y, this.z);
	}

	/** (0.19.63) Its size now (blocks across). */
	public float size() {
		return this.baseSize;
	}

	static float red(int color) {
		return (color >> 16 & 0xFF) / 255.0F;
	}

	static float green(int color) {
		return (color >> 8 & 0xFF) / 255.0F;
	}

	static float blue(int color) {
		return (color & 0xFF) / 255.0F;
	}

	@Override
	public ParticleRenderType getGroup() {
		return BloodDecals.TYPE;
	}

	/** Whether the camera could see where it lies. */
	@Override
	public boolean visible(net.minecraft.client.renderer.culling.Frustum frustum) {
		// culled by the quad's own bounds, not just its centre point: a big puddle near the screen edge
		// stays drawn until the whole quad is out of view instead of popping out
		float r = this.baseSize * Math.max(this.stretchX, this.stretchZ) * 0.6F;
		return frustum.isVisible(new net.minecraft.world.phys.AABB(this.x - r, this.y - 0.1F, this.z - r,
				this.x + r, this.y + 0.1F, this.z + r));
	}

	/** Lays its pieces into {@code decals} for this frame. */
	@Override
	public void emit(BloodDecals.State decals, Camera camera, float partialTick) {
		if (BloodSettings.off() || !this.wet && KitchenStains.on()) {
			// (painted into Kitchen's stains instead)
			return;
		}
		float size = this.baseSize;
		float age = this.age + partialTick;
		if (age <= SPLAT_IN) {
			size *= age / (SPLAT_IN * 2.0F) + 0.5F;
		}
		int fade = this.quickFade > 0 ? this.quickFade : this.wet ? WET_FADE : this.stain ? BloodTrail.FADE : FADE;
		int fadeFrom = this.lifetime - fade;
		// a big pool lies thicker: more opaque and darker
		float thick = this.round && !this.wet ? Mth.clamp((this.baseSize / SIZE - THICK_FROM) / (THICK_FULL - THICK_FROM), 0.0F, 1.0F) : 0.0F;
		float alpha = this.wet ? WET_ALPHA : this.drag ? DRAG_ALPHA : Mth.lerp(thick, ALPHA, THICK_ALPHA);
		alpha = Math.min(0.95F, alpha * this.surface.alpha);
		if (age > fadeFrom) {
			size *= Mth.smoothstep(1.0F - Math.max(age - fadeFrom - 60.0F, 0.0F) / fade);
			// (worked out each frame, so a pool that grows again after it began to fade is whole again)
			alpha = Math.min(alpha, 1.0F - Mth.clamp((age - fadeFrom) / fade, 0.0F, 1.0F));
		}
		double cx = Mth.lerp(partialTick, this.xo, this.x);
		double cy = Mth.lerp(partialTick, this.yo, this.y);
		double cz = Mth.lerp(partialTick, this.zo, this.z);
		// (0.21.x) at the edge of view distance fade out over the last blocks instead of popping at it
		if (alpha > 0.0F) {
			float drawDistance = Minecraft.getInstance().options.renderDistance().get() * 16.0F;
			Vec3 at = new Vec3(cx, cy, cz);
			double dx = camera.position().x - at.x, dy = camera.position().y - at.y, dz = camera.position().z - at.z;
			float dist = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
			float fadeStart = drawDistance - DRAW_DISTANCE_FADE;
			if (dist > fadeStart) {
				alpha *= 1.0F - Mth.clamp((dist - fadeStart) / DRAW_DISTANCE_FADE, 0.0F, 1.0F);
			}
		}
		double halfX = size * this.stretchX * 0.5, halfZ = size * this.stretchZ * 0.5;
		double minX = cx - halfX, maxX = cx + halfX, minZ = cz - halfZ, maxZ = cz + halfZ;
		int light = this.getLightCoords(partialTick);
		if (this.magma) {
			light = glow(light, age);
		}
		this.drawAlpha = alpha;
		this.shown = shade(this.color, this.magma ? age : age * this.surface.dry, this.stain);
		if (this.surface.pink && !this.magma) {
			this.shown = ARGB.srgbLerp(BloodSurfaces.PINK_MIX, this.shown, BloodSurfaces.PINK) & 0xFFFFFF;
		}
		if (thick > 0.0F && !this.magma) {
			float dark = Mth.lerp(thick, 1.0F, THICK_DARK);
			this.shown = ARGB.color(0, Math.round(red(this.shown) * dark * 255.0F), Math.round(green(this.shown) * dark * 255.0F),
				Math.round(blue(this.shown) * dark * 255.0F)) & 0xFFFFFF;
		}
		if (this.surface.dark < 1.0F && !this.magma && !this.wet) {
			float dark = this.surface.dark;
			this.shown = ARGB.color(0, Math.round(red(this.shown) * dark * 255.0F), Math.round(green(this.shown) * dark * 255.0F),
				Math.round(blue(this.shown) * dark * 255.0F)) & 0xFFFFFF;
		}
		if (this.print) {
			this.printQuad(decals, camera, cx, cy, cz, size, light);
			return;
		}
		int top = Mth.floor(cy + 1.0), bottom = Mth.floor(cy - MAX_DROP);
		for (int bx = Mth.floor(minX); bx <= Mth.floor(maxX); bx++) {
			for (int bz = Mth.floor(minZ); bz <= Mth.floor(maxZ); bz++) {
				this.column(decals, camera, bx, bz, top, bottom, cx, cy, cz, minX, maxX, minZ, maxZ, size, light);
			}
		}
	}

	/** (0.20.41) This frame's colour (RGB): {@link #shade}. */
	private int shown;

	/** (0.21.55) This frame's opacity: its own alpha with the view-distance fade; never written back to {@link #alpha}. */
	private float drawAlpha;

	/** (0.20.41) A footprint: one sole lying flat where it fell, toes the way its walker went. */
	private void printQuad(BloodDecals.State decals, Camera camera, double cx, double cy, double cz, float size, int light) {
		float u0 = this.sprite.getU0(), u1 = this.sprite.getU1(), v0 = this.sprite.getV0(), v1 = this.sprite.getV1();
		if (this.rightFoot) {
			float swap = u0;
			u0 = u1;
			u1 = swap;
		}
		Vec3 cam = camera.position();
		// forward (the toes) and across, from its yaw (0 = south)
		float fx = -Mth.sin(this.printYaw), fz = Mth.cos(this.printYaw);
		float rx = Mth.cos(this.printYaw), rz = Mth.sin(this.printYaw);
		float h = size * 0.5F;
		float lift = DECAL_LIFT + this.zFight * DECAL_LIFT_JITTER;
		int color = ARGB.color(Math.round(this.drawAlpha * 0.85F * 255.0F), this.shown);
		float[][] corners = {{-h, -h, u0, v1}, {-h, h, u0, v0}, {h, h, u1, v0}, {h, -h, u1, v1}};
		for (float[] c : corners) {
			double x = cx + rx * c[0] + fx * c[1], z = cz + rz * c[0] + fz * c[1];
			decals.add(BloodDecals.DECAL_LAYER, (float) (x - cam.x), (float) (cy - cam.y) + lift, (float) (z - cam.z), c[2], c[3], color,
				light);
		}
	}

	/** Lays it on the highest block top in this column at or under it. */
	private void column(BloodDecals.State decals, Camera camera, int bx, int bz, int top, int bottom, double cx, double cy, double cz,
		double minX, double maxX, double minZ, double maxZ, float size, int light) {
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int y = top; y >= bottom; y--) {
			pos.set(bx, y - 1, bz);
			BlockState state = this.level.getBlockState(pos);
			if (state.getRenderShape() == RenderShape.INVISIBLE || state.getCollisionShape(this.level, pos).isEmpty()) {
				continue;
			}
			VoxelShape shape = state.getShape(this.level, pos, CollisionContext.empty());
			if (!shape.isEmpty() && this.onBlock(decals, camera, pos, shape, cx, cy, cz, minX, maxX, minZ, maxZ, size, light)) {
				return;
			}
		}
	}

	private boolean onBlock(BloodDecals.State decals, Camera camera, BlockPos pos, VoxelShape shape, double cx, double cy, double cz,
		double minX, double maxX, double minZ, double maxZ, float size, int light) {
		AABB bounds = shape.bounds();
		double x0 = Math.max(minX, pos.getX() + bounds.minX), x1 = Math.min(maxX, pos.getX() + bounds.maxX);
		double z0 = Math.max(minZ, pos.getZ() + bounds.minZ), z1 = Math.min(maxZ, pos.getZ() + bounds.maxZ);
		if (x0 >= x1 || z0 >= z1) {
			return false;
		}
		boolean laid = false;
		if (shape == Shapes.block()) {
			// a full cube (most ground): one box, one top; skip splitting the shape into boxes every frame
			double topY = pos.getY() + 1.0;
			if (topY <= cy + 0.25) {
				float fade = Mth.lerp(Mth.clamp((float) (cy - topY) / MAX_DROP, 0.0F, 1.0F), 1.0F, 0.25F);
				this.plane(decals, camera, x0, x1, z0, z1, topY, cx, cz, size, light, fade);
				this.soak(decals, camera, pos, x0, x1, z0, z1, topY, cx, cz, size, light, fade);
				laid = true;
			}
			return laid;
		}
		List<AABB> boxes = shape.toAabbs();
		// each distinct box top, lowest first
		double[] tops = new double[boxes.size()];
		int count = 0;
		for (AABB box : boxes) {
			int at = Arrays.binarySearch(tops, 0, count, box.maxY);
			if (at < 0) {
				at = -at - 1;
				System.arraycopy(tops, at, tops, at + 1, count - at);
				tops[at] = box.maxY;
				count++;
			}
		}
		for (int t = 0; t < count; t++) {
			double localTop = tops[t];
			double topY = pos.getY() + localTop;
			if (topY > cy + 0.25) {
				continue;
			}
			float fade = Mth.lerp(Mth.clamp((float) (cy - topY) / MAX_DROP, 0.0F, 1.0F), 1.0F, 0.25F);
			for (AABB box : boxes) {
				if (Math.abs(box.maxY - localTop) > SAME_HEIGHT) {
					continue;
				}
				double px0 = Math.max(x0, pos.getX() + box.minX), px1 = Math.min(x1, pos.getX() + box.maxX);
				double pz0 = Math.max(z0, pos.getZ() + box.minZ), pz1 = Math.min(z1, pos.getZ() + box.maxZ);
				if (px0 >= px1 || pz0 >= pz1) {
					continue;
				}
				this.plane(decals, camera, px0, px1, pz0, pz1, topY, cx, cz, size, light, fade);
				this.soak(decals, camera, pos, px0, px1, pz0, pz1, topY, cx, cz, size, light, fade);
				laid = true;
			}
		}
		return laid;
	}

	/** Soaked into the block's pattern: this share of the puddle's opacity at its heart, falling off to nothing at its rim. */
	static final float SOAK_ALPHA = 0.55F;
	/** The soak is laid as a grid this many squares a side over each piece, so its fall-off is smooth. */
	static final int SOAK_GRID = 4;
	/** Where the soak reaches to, as a share of the puddle's half size. */
	static final float SOAK_REACH = 0.85F;

	/**
	 * Andy's Visceral pick (2026-12-01): "stains follow the block's own pixels". Under the puddle's own shape, the blood
	 * soaks into the block it lies on: the block's own texture laid over it in the blood's colour, so it's darker in the
	 * cracks of cobble and the grain of planks, strongest at the heart and gone by the rim. Not water, magma or a footprint.
	 */
	private void soak(BloodDecals.State decals, Camera camera, BlockPos pos, double x0, double x1, double z0, double z1, double y, double cx,
		double cz, float size, int light, float fade) {
		if (this.wet || this.magma || this.print || BloodSettings.off()) {
			return;
		}
		TextureAtlasSprite block = BloodDecals.blockSprite(this.level.getBlockState(pos));
		if (block == null) {
			return;
		}
		Vec3 cam = camera.position();
		float cos = Mth.cos(this.yaw), sin = Mth.sin(this.yaw);
		float lift = DECAL_LIFT * 0.5F + this.zFight * DECAL_LIFT_JITTER;
		float halfX = size * this.stretchX * 0.5F * SOAK_REACH, halfZ = size * this.stretchZ * 0.5F * SOAK_REACH;
		float most = this.drawAlpha * fade * SOAK_ALPHA;
		if (most <= 0.01F || halfX <= 0.0F || halfZ <= 0.0F) {
			return;
		}
		float bu0 = block.getU0(), bu1 = block.getU1(), bv0 = block.getV0(), bv1 = block.getV1();
		// the grid's corners are shared by up to four squares: work each one out once
		int n = SOAK_GRID + 1;
		double[] gx = this.soakX, gz = this.soakZ;
		float[] ga = this.soakAlpha, gu = this.soakU, gv = this.soakV;
		for (int i = 0; i < n; i++) {
			gx[i] = Mth.lerp(i / (double) SOAK_GRID, x0, x1);
			gz[i] = Mth.lerp(i / (double) SOAK_GRID, z0, z1);
			gu[i] = bu0 + (bu1 - bu0) * (float) Mth.clamp(gx[i] - pos.getX(), 0.0, 1.0);
			gv[i] = bv0 + (bv1 - bv0) * (float) Mth.clamp(gz[i] - pos.getZ(), 0.0, 1.0);
		}
		for (int i = 0; i < n; i++) {
			for (int k = 0; k < n; k++) {
				float dx = (float) (gx[i] - cx), dz = (float) (gz[k] - cz);
				float lx = dx * cos - dz * sin, lz = dx * sin + dz * cos;
				float e = Mth.sqrt((lx / halfX) * (lx / halfX) + (lz / halfZ) * (lz / halfZ));
				ga[i * n + k] = e >= 1.0F ? 0.0F : most * (float) Math.pow(1.0F - e, 0.6);
			}
		}
		float camY = (float) (y - cam.y) + lift;
		for (int i = 0; i < SOAK_GRID; i++) {
			for (int k = 0; k < SOAK_GRID; k++) {
				// corners in the order (x0, z0), (x0, z1), (x1, z1), (x1, z0)
				float a0 = ga[i * n + k], a1 = ga[i * n + k + 1], a2 = ga[(i + 1) * n + k + 1], a3 = ga[(i + 1) * n + k];
				if (Math.max(Math.max(a0, a1), Math.max(a2, a3)) <= 0.005F) {
					continue;
				}
				this.soakVertex(decals, cam, gx[i], gz[k], camY, gu[i], gv[k], a0, light);
				this.soakVertex(decals, cam, gx[i], gz[k + 1], camY, gu[i], gv[k + 1], a1, light);
				this.soakVertex(decals, cam, gx[i + 1], gz[k + 1], camY, gu[i + 1], gv[k + 1], a2, light);
				this.soakVertex(decals, cam, gx[i + 1], gz[k], camY, gu[i + 1], gv[k], a3, light);
			}
		}
	}

	/** {@link #soak}'s grid corners for this frame, kept so each frame allocates nothing. */
	private final double[] soakX = new double[SOAK_GRID + 1], soakZ = new double[SOAK_GRID + 1];
	private final float[] soakU = new float[SOAK_GRID + 1], soakV = new float[SOAK_GRID + 1];
	private final float[] soakAlpha = new float[(SOAK_GRID + 1) * (SOAK_GRID + 1)];

	private void soakVertex(BloodDecals.State decals, Vec3 cam, double x, double z, float y, float u, float v, float alpha, int light) {
		decals.add(BloodDecals.SOAK_LAYER, (float) (x - cam.x), y, (float) (z - cam.z), u, v, ARGB.color(Math.round(alpha * 255.0F), this.shown), light);
	}

	/** One flat piece of the puddle, its sprite cut to fit. */
	private void plane(BloodDecals.State decals, Camera camera, double x0, double x1, double z0, double z1, double y, double cx, double cz,
		float size, int light, float fade) {
		float u0 = this.sprite.getU0(), u1 = this.sprite.getU1(), v0 = this.sprite.getV0(), v1 = this.sprite.getV1();
		Vec3 cam = camera.position();
		float cos = Mth.cos(this.yaw), sin = Mth.sin(this.yaw);
		// above the block top, with a per-puddle jitter so overlapping decals don't lock in step and flicker
		float lift = DECAL_LIFT + this.zFight * DECAL_LIFT_JITTER;
		// (0.20.41) drying darker, or magma cooling: shade()
		int color = this.wet ? ARGB.colorFromFloat(this.drawAlpha * fade, this.r, this.g, this.b)
			: ARGB.color(Math.round(this.drawAlpha * fade * 255.0F), this.shown);
		double[][] corners = {{x0, z0}, {x0, z1}, {x1, z1}, {x1, z0}};
		for (double[] corner : corners) {
			float dx = (float) (corner[0] - cx), dz = (float) (corner[1] - cz);
			float lx = dx * cos - dz * sin, lz = dx * sin + dz * cos;
			// (the yaw is a quarter turn: a smear's is half turns, so its local axes stay its world ones)
			float u = (lx / (size * this.stretchX) + 0.5F) * (u1 - u0) + u0;
			float v = (lz / (size * this.stretchZ) + 0.5F) * (v1 - v0) + v0;
			decals.add(BloodDecals.DECAL_LAYER, (float) (corner[0] - cam.x), (float) (y - cam.y) + lift,
				(float) (corner[1] - cam.z), u, v, color, light);
		}
	}
}
