package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.disasters.Storm;
import com.jaymoskingdoms.disasters.Storms;
import com.jaymoskingdoms.disasters.Tornado;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;

/**
 * (0.6.12) A puff of a storm: a storm cloud drifting with its cell, a wisp of a tornado's funnel whirling up round it,
 * or the dust and debris churned up at its foot. Spawned by the client alone ({@link StormsClient}) from its copy of
 * the storms; it follows its storm or tornado as that moves, and fades away if it's gone.
 */
final class StormParticle extends SingleQuadParticle {
	static final int CLOUD = 0, FUNNEL = 1, DEBRIS = 2;
	/** A bank of ground fog that belongs to no storm: it drifts the way it was sent and turns slowly. */
	static final int FOG = 3;
	/** Smoke off a big fire ({@link FireSmoke}): it rises, slowing, leans downwind as it climbs, swells, pales and thins. */
	static final int SMOKE = 4;
	/** A bank of dark smog hanging high over a burning forest ({@link FireSmoke}): it drifts downwind at its height,
	 * heaves slowly and swells, and lingers after the fire below has gone out. */
	static final int PALL = 5;
	/** How many ticks it takes to fade in and out (smog takes longer, so a bank gathers and clears slowly). */
	private static final int FADE = 25, PALL_FADE = 120;

	/** Ground fog is not drawn within FOG_CLEAR blocks of the camera, and thins in over the next FOG_THIN. */
	private static final double FOG_CLEAR = 5.0, FOG_THIN = 9.0;
	private float near = 1.0F;

	private final int kind;
	/** The storm or tornado it belongs to. */
	private final int owner;
	private final float baseAlpha;
	/** A funnel wisp: its height above the ground, its angle round the funnel, how far out (share of the radius), how fast it climbs. */
	private float h, angle, out, climb;
	/** A cloud: where it sits relative to its storm. */
	private double offX, offZ;
	/** Smoke: how fast it starts rising, the wind it leans into aloft, how much it swells, and its grey at the top. */
	private float rise, swell, greyTop, baseSize, greyFoot;
	private double windX, windZ;
	/** Smoke: how fast it spreads out sideways by the end of its life, settling (blocks a tick, each way). */
	private double outX, outZ;
	/** Smoke lit from below by the flames under it (0..1): warm and bright at its foot, gone by {@link #LIT_FOR} of its life. */
	private float lit, glow;
	static final float LIT_FOR = 0.25F;
	static final float[] FIRELIGHT = {1.0F, 0.56F, 0.26F};

	StormParticle(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite, int kind, int owner, float size, int life,
		float r, float g, float b, float alpha) {
		super(level, x, y, z, sprite);
		this.kind = kind;
		this.owner = owner;
		this.quadSize = size;
		this.lifetime = life;
		this.hasPhysics = false;
		this.gravity = 0.0F;
		this.friction = 1.0F;
		this.baseAlpha = alpha;
		this.roll = this.random.nextFloat() * Mth.TWO_PI;
		this.oRoll = this.roll;
		this.setColor(r, g, b);
		this.setAlpha(0.0F);
		this.screen = com.jaymoskingdoms.client.films.LoreFilmClient.screen();
	}

	/**
	 * Whose screen this puff was made for: a lore film's, or null for the world's own. Smoke and smog ({@link #SMOKE},
	 * {@link #PALL}) do not outlast it: the world's smoke is gone from a film's sky the tick the film begins, and a
	 * film's own smoke is gone when it ends.
	 */
	private final @org.jspecify.annotations.Nullable Object screen;

	/** A cloud puff sits at (offX, offZ) from its storm's middle. */
	StormParticle cloud(double offX, double offZ) {
		this.offX = offX;
		this.offZ = offZ;
		return this;
	}

	/** Smoke rises {@code rise} a tick at first, leans into (windX, windZ) aloft, swells by {@code swell} times and pales from {@code greyFoot} to {@code greyTop}. */
	StormParticle smoke(float rise, double windX, double windZ, float swell, float greyFoot, float greyTop) {
		this.rise = rise;
		this.windX = windX;
		this.windZ = windZ;
		this.swell = swell;
		this.greyTop = greyTop;
		this.baseSize = this.quadSize;
		this.greyFoot = greyFoot;
		return this;
	}

	/** Smoke spreads out sideways as it settles, up to (outX, outZ) a tick by the end of its life. */
	StormParticle spread(double outX, double outZ) {
		this.outX = outX;
		this.outZ = outZ;
		return this;
	}

	/** Smoke that starts out lit from below by the fire under it, {@code lit} (0..1) of the way to the flames' colour. */
	StormParticle lit(float lit) {
		this.lit = lit;
		return this;
	}

	/** Smog hangs where it is put, drifts with (windX, windZ), heaves up and down a little and swells by {@code swell} times over its life. */
	StormParticle pall(double windX, double windZ, float swell) {
		this.windX = windX;
		this.windZ = windZ;
		this.swell = swell;
		this.baseSize = this.quadSize;
		this.h = (float)y;
		this.angle = this.random.nextFloat() * Mth.TWO_PI;
		return this;
	}

	/** A funnel wisp starts {@code h} up, at {@code angle}, {@code out} of the radius, climbing {@code climb} a tick. */
	StormParticle funnel(float h, float angle, float out, float climb) {
		this.h = h;
		this.angle = angle;
		this.out = out;
		this.climb = climb;
		return this;
	}

	@Override
	public void tick() {
		this.xo = this.x;
		this.yo = this.y;
		this.zo = this.z;
		this.oRoll = this.roll;
		if (this.age++ >= this.lifetime || (this.kind == SMOKE || this.kind == PALL) && this.screen != com.jaymoskingdoms.client.films.LoreFilmClient.screen()) {
			this.remove();
			return;
		}
		boolean alive = true;
		if (this.kind == PALL) {
			float t = this.age / (float)this.lifetime;
			this.xd = this.windX;
			this.zd = this.windZ;
			this.x += this.xd;
			this.z += this.zd;
			// (h is the height it was put at: it heaves a block or so round it, as a cloud does)
			this.angle += 0.01F;
			this.y = this.h + Mth.sin(this.angle) * 1.2F;
			this.roll += 0.0015F;
			this.quadSize = this.baseSize * (1.0F + this.swell * t);
			// (thin close to, so flying up through it is not a wall of grey)
			net.minecraft.world.phys.Vec3 eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
			double away = Math.sqrt((this.x - eye.x) * (this.x - eye.x) + (this.y - eye.y) * (this.y - eye.y) + (this.z - eye.z) * (this.z - eye.z));
			this.near = Mth.clamp((float)((away - FOG_CLEAR * 2.0) / (FOG_THIN * 2.0)), 0.0F, 1.0F);
		} else if (this.kind == SMOKE) {
			float t = this.age / (float)this.lifetime;
			// rising fast off the flames and slowing as it cools; the wind takes it more the higher it gets
			// (and, settling, it spreads out sideways)
			this.xd = Mth.lerp(Math.min(1.0F, t * 2.5F), 0.0, this.windX) + this.outX * t;
			this.zd = Mth.lerp(Math.min(1.0F, t * 2.5F), 0.0, this.windZ) + this.outZ * t;
			// (Disasterpiece picks, x-gaps) it doesn't go through walls: it banks up against them and rises, and comes in
			// only where there's a gap
			if (!GustParticle.solid(this.level, this.x + this.xd, this.y, this.z + this.zd)) {
				this.x += this.xd;
				this.z += this.zd;
			}
			float up = this.rise * (1.0F - 0.6F * t);
			if (!GustParticle.solid(this.level, this.x, this.y + up, this.z)) {
				this.y += up;
			}
			this.roll += 0.004F;
			this.quadSize = this.baseSize * (1.0F + this.swell * t);
			float grey = Mth.lerp(Math.min(1.0F, t * 1.5F), this.greyFoot, this.greyTop);
			// lit from below while it's low over the flames: warm at its foot, cooling to the smoke's own grey as it climbs
			this.glow = this.lit * (1.0F - Mth.clamp(t / LIT_FOR, 0.0F, 1.0F));
			this.setColor(Mth.lerp(this.glow, grey, FIRELIGHT[0]), Mth.lerp(this.glow, grey * 0.97F, FIRELIGHT[1]),
				Mth.lerp(this.glow, grey * 0.94F, FIRELIGHT[2]));
			net.minecraft.world.phys.Vec3 eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
			double away = Math.sqrt((this.x - eye.x) * (this.x - eye.x) + (this.y - eye.y) * (this.y - eye.y) + (this.z - eye.z) * (this.z - eye.z));
			this.near = Mth.clamp((float)((away - FOG_CLEAR) / FOG_THIN), 0.0F, 1.0F) * (1.0F - 0.7F * t);
		} else if (this.kind == FOG) {
			this.x += this.xd;
			this.z += this.zd;
			this.roll += 0.002F;
			// (thin close to: a bank of it seen from inside is only a grey wall)
			net.minecraft.world.phys.Vec3 eye = net.minecraft.client.Minecraft.getInstance().gameRenderer.mainCamera().position();
			double away = Math.sqrt((this.x - eye.x) * (this.x - eye.x) + (this.z - eye.z) * (this.z - eye.z));
			this.near = Mth.clamp((float)((away - FOG_CLEAR) / FOG_THIN), 0.0F, 1.0F);
		} else if (this.kind == CLOUD) {
			Storm s = storm(this.owner);
			if (s == null) {
				alive = false;
				this.x += this.xd;
				this.z += this.zd;
			} else {
				this.xd = s.vx;
				this.zd = s.vz;
				this.x = s.x + this.offX;
				this.z = s.z + this.offZ;
			}
			this.roll += 0.001F;
		} else {
			Tornado t = tornado(this.owner);
			if (t == null) {
				alive = false;
				this.y += 0.1;
			} else {
				float r = Math.max(0.6F, t.radiusAt(this.h) * this.out);
				// faster nearer the middle
				float spin = (this.kind == FUNNEL ? 2.4F : 1.4F) / Math.max(1.5F, r) * (0.6F + 0.4F * t.formed());
				this.angle += spin;
				this.h += this.climb;
				if (this.kind == DEBRIS) {
					this.out += 0.012F;
				}
				// round the funnel's own middle at this height, so the wisps lean with it
				this.x = t.centreX(this.h) + Mth.cos(this.angle) * r;
				this.z = t.centreZ(this.h) + Mth.sin(this.angle) * r;
				this.y = t.y + this.h;
				// (x-gaps) dust churned up at its foot stops at a wall
				if (this.kind == DEBRIS && GustParticle.solid(this.level, this.x, this.y, this.z)) {
					this.remove();
					return;
				}
				if (this.h > t.height()) {
					this.age = Math.max(this.age, this.lifetime - FADE);
				}
			}
			this.roll += 0.05F;
		}
		int fadeTicks = this.kind == PALL ? PALL_FADE : FADE;
		float fade = Math.min(1.0F, Math.min(this.age / (float)fadeTicks, (this.lifetime - this.age) / (float)fadeTicks));
		if (!alive) {
			this.age = Math.max(this.age, this.lifetime - FADE);
		}
		this.alpha = this.baseAlpha * Mth.clamp(fade, 0.0F, 1.0F) * this.near;
	}

	/** Smoke lit by the fire under it takes the fire's light. */
	@Override
	protected int getLightCoords(float partialTick) {
		int light = super.getLightCoords(partialTick);
		if (this.glow <= 0.0F) {
			return light;
		}
		int block = Math.max(light >> 4 & 0xF, Math.round(this.glow * 15.0F));
		return light & 0xFFFF0000 | block << 4;
	}

	@Override
	protected SingleQuadParticle.Layer getLayer() {
		return SingleQuadParticle.Layer.TRANSLUCENT;
	}

	static Storm storm(int id) {
		for (Storm s : Storms.CLIENT) {
			if (s.id == id) {
				return s;
			}
		}
		return null;
	}

	static Tornado tornado(int id) {
		for (Tornado t : Storms.CLIENT_TORNADOES) {
			if (t.id == id) {
				return t;
			}
		}
		return null;
	}
}
