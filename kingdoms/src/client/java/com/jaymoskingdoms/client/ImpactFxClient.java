package com.jaymoskingdoms.client;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.sailing.ImpactFx;
import com.jaymoskingdoms.sailing.ImpactFx.Look;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The client's half of {@link ImpactFx}: each hit a gun or a mangonel lands is drawn here, from one small packet, so a
 * barrage costs the server nothing extra. Everything is made of vanilla particles, sized by the hit's {@link Look}:
 * <ul>
 * <li><b>Plume</b>: smoke that keeps rising from the hit for a while, mostly white with grey and black streaks; tall for
 * a shell or a mortar shell, a short puff for round and heavy shot ({@link Plume}).</li>
 * <li><b>Fireball</b>: a burst of flame and sparks at the heart of a shell's blast, in place of vanilla's grey puff.</li>
 * <li><b>Dust</b>: a low cloud rolling out along the ground from the hit, in the colour of the block it struck.</li>
 * <li><b>Debris</b>: chunks of the struck block thrown out on arcs, trailing a little smoke, bouncing as they land
 * ({@link Debris}). They are particles, not blocks: nothing to pick up, nothing left on the ground. A mangonel stone
 * breaks into rubble that rolls.</li>
 * <li><b>Haze</b>: a hit on dirt, sand or gravel close by puts a soft brown haze over your eyes for about a second,
 * fading out (a smooth wash, no pixels).</li>
 * <li><b>Water</b>: a hit on water throws up a tall white column of spray that falls back as rain, and a ring of foam
 * spreading on the surface; a shell's is biggest ({@link Column}, {@link Ring}). No dust, chunks or haze off water.</li>
 * <li><b>Grape and chain</b>: grape kicks up a spray of small dirt puffs across its spread; chain striking wood (a mast,
 * a wall, a cart, a ship's planks) throws splinters of it.</li>
 * </ul>
 * The game's particle setting (All, Decreased, Minimal) scales all of it, and {@link #MAX_DEBRIS}, {@link #MAX_PLUMES},
 * {@link #MAX_COLUMNS} and {@link #MAX_RINGS} cap what is in the air at once, so a whole siege battery firing stays cheap.
 */
public final class ImpactFxClient {
	/** The most debris chunks and rising plumes in flight at once, over every hit. */
	static final int MAX_DEBRIS = 120, MAX_PLUMES = 16;
	/** The most water columns and spreading rings at once, over every hit. */
	static final int MAX_COLUMNS = 12, MAX_RINGS = 16;
	/** How many ticks a water column climbs, and how long its spray falls back after. */
	static final int COLUMN_RISE = 7, COLUMN_FALL = 14;
	/** How many ticks a ring takes to spread out, and how wide it gets for each block of the hit's burst. */
	static final int RING_LIFE = 22;
	static final double RING_PER_SIZE = 1.1;
	/** How far (blocks) the dust haze reaches you, and how thick it is right at the hit (0-1). */
	static final double HAZE_REACH = 8.0;
	/** Past this (blocks) a hit's dust and chunks aren't drawn: too small to see, only the plume and fireball are. */
	static final double GROUND_REACH = 64.0;
	static final float HAZE_PEAK = 0.55F;
	/** How fast the haze clears each tick (it is gone in about a second from its thickest). */
	static final float HAZE_FADE = 0.03F;
	/** Gravity and drag on a debris chunk each tick, and how much of its speed a bounce keeps. */
	static final double DEBRIS_GRAVITY = 0.045, DEBRIS_DRAG = 0.98, BOUNCE_UP = 0.35, BOUNCE_ALONG = 0.6, ROLL_ALONG = 0.85;
	/** The most ticks a chunk flies. */
	static final int DEBRIS_LIFE = 45;
	/** The haze's colour (dusty brown). */
	static final int HAZE_RGB = 0x7A6244;
	/** The dust's colour off a body or the air (a pale grey-brown). */
	static final int DUST_RGB = 0xB8AE9E;

	private static final List<Plume> PLUMES = new ArrayList<>();
	private static final List<Debris> DEBRIS = new ArrayList<>();
	private static final List<Column> COLUMNS = new ArrayList<>();
	private static final List<Ring> RINGS = new ArrayList<>();
	private static final RandomSource RANDOM = RandomSource.create();
	private static float haze, hazeBefore;

	private ImpactFxClient() {
	}

	public static void register() {
		ClientPlayNetworking.registerGlobalReceiver(ImpactFx.Hit.TYPE, (hit, context) -> start(hit));
		ClientTickEvents.END_CLIENT_TICK.register(client -> tick(client));
		HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, JaymosKingdoms.id("impact_haze"), ImpactFxClient::drawHaze);
	}

	/** A rising column of smoke: it puffs out {@code rate} particles a tick for {@code ticks} more ticks, climbing as it goes. */
	private static final class Plume {
		final Vec3 at;
		final double spread, climb;
		final int length;
		int ticks;
		final float rate;

		Plume(Vec3 at, int ticks, float rate, double spread, double climb) {
			this.at = at;
			this.length = ticks;
			this.ticks = ticks;
			this.rate = rate;
			this.spread = spread;
			this.climb = climb;
		}
	}

	/** A column of white spray thrown up off the water: it climbs to {@code height}, then falls back as rain. */
	private static final class Column {
		final Vec3 at;
		final double height, width;
		final float rate;
		int age;

		Column(Vec3 at, double height, double width, float rate) {
			this.at = at;
			this.height = height;
			this.width = width;
			this.rate = rate;
		}
	}

	/** A ring of foam spreading out on the water from a hit, to {@code reach} blocks. */
	private static final class Ring {
		final Vec3 at;
		final double reach;
		final float share;
		int age;

		Ring(Vec3 at, double reach, float share) {
			this.at = at;
			this.reach = reach;
			this.share = share;
		}
	}

	/** A thrown chunk of the ground. */
	private static final class Debris {
		double x, y, z, dx, dy, dz;
		final BlockParticleOption look;
		final boolean rolls;
		int life, bounces;

		Debris(Vec3 at, Vec3 velocity, BlockState state, boolean rolls) {
			this.x = at.x;
			this.y = at.y;
			this.z = at.z;
			this.dx = velocity.x;
			this.dy = velocity.y;
			this.dz = velocity.z;
			this.look = new BlockParticleOption(ParticleTypes.BLOCK, state);
			this.rolls = rolls;
		}
	}

	/** How much of everything to draw: the game's particle setting. */
	private static float share(Minecraft minecraft) {
		ParticleStatus status = minecraft.options.particles().get();
		return status == ParticleStatus.ALL ? 1.0F : status == ParticleStatus.DECREASED ? 0.5F : 0.2F;
	}

	private static int count(int full, float share) {
		return share <= 0.0F ? 0 : Math.max(full > 0 ? 1 : 0, Math.round(full * share));
	}

	private static void start(ImpactFx.Hit hit) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || hit.look() < 0 || hit.look() >= Look.values().length) {
			return;
		}
		Look look = Look.values()[hit.look()];
		Vec3 at = new Vec3(hit.x(), hit.y(), hit.z());
		Vec3 eye = minecraft.gameRenderer.mainCamera().position();
		double away = eye.distanceTo(at);
		// far off, only what shows from far off: the plume and the fireball, not the dust and chunks on the ground
		float share = share(minecraft), near = away > GROUND_REACH ? 0.0F : share;
		@Nullable BlockState ground = hit.ground() == 0 ? null : Block.stateById(hit.ground());
		if (ground != null && ground.isAir()) {
			ground = null;
		}
		double size = Mth.clamp(hit.size(), 0.5F, 10.0F);
		if ((hit.flags() & ImpactFx.WATER) != 0) {
			water(level, at, look, size, share, near);
			return;
		}
		boolean wood = (hit.flags() & ImpactFx.SHIP) != 0 || ground != null && wooden(ground);
		switch (look) {
			case SHELL, MORTAR -> {
				fireball(level, at, look == Look.SHELL ? 1.0 : 0.85, share);
				plume(at, look == Look.SHELL ? 30 : 24, 3.0F * share, size * 0.35, look == Look.SHELL ? 0.16 : 0.13);
				dust(level, at, ground, look == Look.SHELL ? 30 : 24, size, near);
				debris(at, ground, look == Look.SHELL ? 16 : 13, look == Look.SHELL ? 1.0 : 0.85, near, false);
			}
			case HEAVY -> {
				puff(level, at, 8, share);
				plume(at, 9, 2.0F * share, 0.6, 0.08);
				dust(level, at, ground, 18, size, near);
				debris(at, ground, 10, 0.7, near, false);
			}
			case ROUND -> {
				puff(level, at, 6, share);
				plume(at, 6, 1.5F * share, 0.4, 0.07);
				dust(level, at, ground, 12, size, near);
				debris(at, ground, 7, 0.55, near, false);
			}
			case CHAIN -> {
				spray(level, ParticleTypes.CRIT, at, count(10, near), 0.4, 0.2);
				if (wood && ground != null) {
					splinters(level, at, ground, near);
				} else {
					dust(level, at, ground, 6, 1.5, near);
					debris(at, ground, 3, 0.4, near, false);
				}
			}
			case GRAPE -> {
				spray(level, ParticleTypes.CRIT, at, count(30, near), 1.6, 0.4);
				spray(level, ParticleTypes.SMOKE, at, count(14, near), 1.2, 0.05);
				dust(level, at, ground, 8, 2.0, near);
				debris(at, ground, 4, 0.4, near, false);
				kicks(level, at, size, near);
			}
			case STONE -> {
				BlockState stone = Blocks.COBBLESTONE.defaultBlockState();
				puff(level, at, 4, share);
				plume(at, 5, 1.0F * share, 0.5, 0.05);
				// a ring of stone dust, and the ground's own
				dust(level, at, stone, 14, size, near);
				dust(level, at, ground, 12, size, near);
				// the stone breaks into rubble that rolls, and throws a little of the ground
				debris(at, stone, 12, 0.5, near, true);
				debris(at, ground, 5, 0.55, near, false);
			}
			case FIRE -> {
				fireball(level, at, 0.45, share);
				plume(at, 6, 1.2F * share, 0.4, 0.06);
			}
		}
		if (ground != null && dusty(ground)) {
			double d = away;
			if (d < HAZE_REACH) {
				float weight = switch (look) {
					case SHELL, MORTAR, STONE -> 1.0F;
					case HEAVY -> 0.8F;
					case ROUND -> 0.6F;
					default -> 0.35F;
				};
				haze = Math.max(haze, HAZE_PEAK * weight * (float) (1.0 - d / HAZE_REACH));
			}
		}
	}

	/**
	 * A hit on water: a tall white column of spray (a shell's tallest, grape and chain only a spurt), a ring of foam spreading
	 * out on the surface, and a shell's or fire ball's flash just over the water. Grape's spread lands as a scatter of small
	 * splashes.
	 */
	private static void water(ClientLevel level, Vec3 at, Look look, double size, float share, float near) {
		double height = switch (look) {
			case SHELL -> 9.0;
			case MORTAR -> 8.0;
			case HEAVY -> 6.0;
			case STONE -> 5.0;
			case ROUND -> 4.5;
			case FIRE -> 3.0;
			case CHAIN, GRAPE -> 2.0;
		};
		if (look == Look.SHELL || look == Look.MORTAR) {
			fireball(level, at, look == Look.SHELL ? 0.7 : 0.6, share);
		} else if (look == Look.FIRE) {
			// a fire ball goes out with a hiss of steam
			spray(level, ParticleTypes.CLOUD, at, count(10, share), 0.6, 0.08);
		}
		if (COLUMNS.size() < MAX_COLUMNS && share > 0.0F) {
			COLUMNS.add(new Column(at, height, 0.25 + height * 0.05, (float) (height * 0.9) * share));
		}
		if (RINGS.size() < MAX_RINGS && near > 0.0F) {
			RINGS.add(new Ring(at, Math.max(1.5, size * RING_PER_SIZE), near));
		}
		// the first burst of spray, thrown up and out at once
		spray(level, ParticleTypes.SPLASH, at, count((int) Math.round(height * 6), share), 0.5, 0.5);
		if (look == Look.GRAPE) {
			kicks(level, at, size, near);
		}
	}

	/**
	 * Grape's spread: small kicks of the ground scattered round the hit, each a little puff of dust in the colour of what it
	 * struck with a few specks of it, or a little splash where it lands on water.
	 */
	private static void kicks(ClientLevel level, Vec3 at, double size, float share) {
		int n = count(9, share);
		Minecraft minecraft = Minecraft.getInstance();
		for (int i = 0; i < n; i++) {
			double angle = RANDOM.nextDouble() * Mth.TWO_PI, out = size * (0.25 + RANDOM.nextDouble() * 0.75);
			double x = at.x + Math.cos(angle) * out, z = at.z + Math.sin(angle) * out;
			// the top of whatever is there, a little above or below the hit
			BlockPos top = null;
			for (BlockPos pos = BlockPos.containing(x, at.y + 2.0, z); pos.getY() >= at.y - 3.0; pos = pos.below()) {
				BlockState state = level.getBlockState(pos);
				if (!state.getFluidState().isEmpty() || !state.getCollisionShape(level, pos).isEmpty()) {
					top = pos;
					break;
				}
			}
			if (top == null) {
				continue;
			}
			BlockState state = level.getBlockState(top);
			double y = top.getY() + 1.0;
			if (!state.getFluidState().isEmpty()) {
				y = top.getY() + state.getFluidState().getHeight(level, top);
				for (int j = 0; j < 4; j++) {
					level.addParticle(ParticleTypes.SPLASH, x, y, z, RANDOM.triangle(0.0, 0.1), 0.2, RANDOM.triangle(0.0, 0.1));
				}
				continue;
			}
			int col = state.getMapColor(level, top).col;
			int rgb = col != 0 ? pale(col, 0.25F) : DUST_RGB;
			for (int j = 0; j < 2; j++) {
				Particle puff = minecraft.particleEngine.createParticle(ParticleTypes.WHITE_SMOKE, x, y + 0.1, z, 0.0, 0.0, 0.0);
				if (puff == null) {
					continue;
				}
				puff.setParticleSpeed(RANDOM.triangle(0.0, 0.03), 0.03 + RANDOM.nextDouble() * 0.03, RANDOM.triangle(0.0, 0.03));
				puff.scale(0.8F + RANDOM.nextFloat() * 0.5F);
				puff.setLifetime(14 + RANDOM.nextInt(10));
				if (puff instanceof SingleQuadParticle quad) {
					quad.setColor(ARGB.red(rgb) / 255.0F, ARGB.green(rgb) / 255.0F, ARGB.blue(rgb) / 255.0F);
				}
			}
			if (state.getRenderShape() != net.minecraft.world.level.block.RenderShape.INVISIBLE) {
				BlockParticleOption specks = new BlockParticleOption(ParticleTypes.BLOCK, state);
				for (int j = 0; j < 3; j++) {
					level.addParticle(specks, x, y + 0.1, z, RANDOM.triangle(0.0, 0.08), 0.15 + RANDOM.nextDouble() * 0.1, RANDOM.triangle(0.0, 0.08));
				}
			}
		}
	}

	/** Chain striking wood: splinters of it thrown out fast, and a few bigger pieces of it on arcs. */
	private static void splinters(ClientLevel level, Vec3 at, BlockState wood, float share) {
		BlockParticleOption shards = new BlockParticleOption(ParticleTypes.BLOCK, wood);
		int n = count(22, share);
		for (int i = 0; i < n; i++) {
			Vec3 dir = randomDir(0.4);
			double speed = 0.25 + RANDOM.nextDouble() * 0.35;
			level.addParticle(shards, at.x, at.y + 0.2, at.z, dir.x * speed, dir.y * speed + 0.1, dir.z * speed);
		}
		debris(at, wood, 5, 0.6, share, false);
	}

	/** Timber that splinters: logs, planks and the wooden doors, fences, gates, stairs, slabs and trapdoors. */
	private static boolean wooden(BlockState state) {
		return state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_FENCES)
			|| state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_SLABS)
			|| state.is(BlockTags.WOODEN_TRAPDOORS);
	}

	/** Loose ground that throws dust into the eyes: dirt, sand, gravel, and the like. */
	private static boolean dusty(BlockState state) {
		return state.is(BlockTags.DIRT) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL) || state.is(Blocks.SUSPICIOUS_GRAVEL)
			|| state.is(Blocks.FARMLAND) || state.is(Blocks.DIRT_PATH) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL);
	}

	/** A shell's fireball: a tight knot of flame thrown out fast, then slowing, with sparks flying off it. */
	private static void fireball(ClientLevel level, Vec3 at, double scale, float share) {
		int flames = count((int) Math.round(34 * scale), share);
		for (int i = 0; i < flames; i++) {
			Vec3 dir = randomDir(0.6);
			double speed = (0.12 + RANDOM.nextDouble() * 0.22) * scale;
			level.addAlwaysVisibleParticle(ParticleTypes.FLAME, true, at.x + dir.x * 0.4, at.y + 0.3 + dir.y * 0.4, at.z + dir.z * 0.4,
				dir.x * speed, dir.y * speed + 0.04, dir.z * speed);
		}
		int sparks = count((int) Math.round(10 * scale), share);
		for (int i = 0; i < sparks; i++) {
			level.addParticle(ParticleTypes.LAVA, at.x, at.y + 0.3, at.z, 0.0, 0.0, 0.0);
		}
		level.addAlwaysVisibleParticle(ParticleTypes.EXPLOSION, true, at.x, at.y + 0.5, at.z, 0.0, 0.0, 0.0);
	}

	/** A quick grey puff where a solid shot strikes. */
	private static void puff(ClientLevel level, Vec3 at, int full, float share) {
		level.addParticle(ParticleTypes.EXPLOSION, at.x, at.y + 0.3, at.z, 0.0, 0.0, 0.0);
		spray(level, ParticleTypes.LARGE_SMOKE, at, count(full, share), 0.4, 0.03);
	}

	/** {@code n} of {@code particle} scattered within {@code spread} of {@code at}, each moving at up to {@code speed}. */
	private static void spray(ClientLevel level, ParticleOptions particle, Vec3 at, int n, double spread, double speed) {
		for (int i = 0; i < n; i++) {
			level.addParticle(particle, at.x + RANDOM.triangle(0.0, spread), at.y + RANDOM.triangle(0.0, spread * 0.5), at.z + RANDOM.triangle(0.0, spread),
				RANDOM.triangle(0.0, speed), RANDOM.triangle(0.0, speed) + speed * 0.3, RANDOM.triangle(0.0, speed));
		}
	}

	private static void plume(Vec3 at, int ticks, float rate, double spread, double climb) {
		if (PLUMES.size() < MAX_PLUMES && rate > 0.0F) {
			PLUMES.add(new Plume(at, ticks, rate, spread, climb));
		}
	}

	/**
	 * The dust cloud: soft smoke rolling out low along the ground from the hit, tinted the colour of the block it struck
	 * (its map colour), with a few specks of the block itself; wider for a bigger burst. Pale grey off a body or the air.
	 */
	private static void dust(ClientLevel level, Vec3 at, @Nullable BlockState ground, int full, double size, float share) {
		int n = count(full, share);
		int rgb = DUST_RGB;
		if (ground != null) {
			int col = ground.getMapColor(level, BlockPos.containing(at)).col;
			if (col != 0) {
				// a little paler than the block: dust in the air
				rgb = pale(col, 0.25F);
			}
		}
		float r = ARGB.red(rgb) / 255.0F, g = ARGB.green(rgb) / 255.0F, b = ARGB.blue(rgb) / 255.0F;
		double reach = 0.14 + size * 0.035;
		Minecraft minecraft = Minecraft.getInstance();
		for (int i = 0; i < n; i++) {
			double angle = RANDOM.nextDouble() * Mth.TWO_PI;
			double out = reach * (0.5 + RANDOM.nextDouble() * 0.7);
			double cx = Math.cos(angle), cz = Math.sin(angle);
			Particle puff = minecraft.particleEngine.createParticle(ParticleTypes.WHITE_SMOKE, at.x + cx * 0.4, at.y + 0.15, at.z + cz * 0.4, 0.0, 0.0, 0.0);
			if (puff == null) {
				continue;
			}
			puff.setParticleSpeed(cx * out, 0.01 + RANDOM.nextDouble() * 0.03, cz * out);
			puff.scale(1.6F + RANDOM.nextFloat() * 1.4F);
			puff.setLifetime(28 + RANDOM.nextInt(24));
			if (puff instanceof SingleQuadParticle quad) {
				float shade = 0.9F + RANDOM.nextFloat() * 0.15F;
				quad.setColor(Math.min(1.0F, r * shade), Math.min(1.0F, g * shade), Math.min(1.0F, b * shade));
			}
		}
		if (ground != null) {
			BlockParticleOption specks = new BlockParticleOption(ParticleTypes.BLOCK, ground);
			for (int i = 0, m = Math.max(1, n / 2); i < m; i++) {
				double angle = RANDOM.nextDouble() * Mth.TWO_PI;
				level.addParticle(specks, at.x + Math.cos(angle) * 0.5, at.y + 0.2, at.z + Math.sin(angle) * 0.5,
					Math.cos(angle) * reach, 0.15 + RANDOM.nextDouble() * 0.15, Math.sin(angle) * reach);
			}
		}
	}

	/** Chunks of {@code ground} thrown out from the hit; {@code rolls}: a broken stone's rubble, thrown low, rolling on. */
	private static void debris(Vec3 at, @Nullable BlockState ground, int full, double force, float share, boolean rolls) {
		if (ground == null || ground.getRenderShape() == net.minecraft.world.level.block.RenderShape.INVISIBLE) {
			return;
		}
		int n = count(full, share);
		for (int i = 0; i < n && DEBRIS.size() < MAX_DEBRIS; i++) {
			double angle = RANDOM.nextDouble() * Mth.TWO_PI;
			double out = (rolls ? 0.18 + RANDOM.nextDouble() * 0.2 : 0.15 + RANDOM.nextDouble() * 0.3) * force;
			double up = (rolls ? 0.12 + RANDOM.nextDouble() * 0.15 : 0.35 + RANDOM.nextDouble() * 0.4) * force;
			Vec3 velocity = new Vec3(Math.cos(angle) * out, up, Math.sin(angle) * out);
			DEBRIS.add(new Debris(at.add(0.0, 0.3, 0.0), velocity, ground, rolls));
		}
	}

	/** {@code rgb} moved {@code by} (0-1) of the way to white. */
	private static int pale(int rgb, float by) {
		int r = (rgb >> 16) & 0xFF, g = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
		return Math.round(r + (255 - r) * by) << 16 | Math.round(g + (255 - g) * by) << 8 | Math.round(b + (255 - b) * by);
	}

	private static Vec3 randomDir(double upBias) {
		Vec3 v = new Vec3(RANDOM.nextGaussian(), Math.abs(RANDOM.nextGaussian()) * upBias + RANDOM.nextGaussian() * (1.0 - upBias), RANDOM.nextGaussian());
		double length = v.length();
		return length < 1.0E-4 ? new Vec3(0.0, 1.0, 0.0) : v.scale(1.0 / length);
	}

	private static void tick(Minecraft minecraft) {
		hazeBefore = haze;
		haze = Math.max(0.0F, haze - HAZE_FADE);
		ClientLevel level = minecraft.level;
		if (level == null) {
			PLUMES.clear();
			DEBRIS.clear();
			COLUMNS.clear();
			RINGS.clear();
			haze = hazeBefore = 0.0F;
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		for (Iterator<Plume> it = PLUMES.iterator(); it.hasNext(); ) {
			Plume p = it.next();
			if (--p.ticks < 0) {
				it.remove();
				continue;
			}
			// it climbs from the ground and widens as it goes
			int age = p.length - p.ticks;
			double rise = age * p.climb * 2.5;
			double width = p.spread * (1.0 + age * 0.06);
			int n = (int) p.rate + (RANDOM.nextFloat() < p.rate - (int) p.rate ? 1 : 0);
			for (int i = 0; i < n; i++) {
				double x = p.at.x + RANDOM.triangle(0.0, width), y = p.at.y + 0.3 + rise * RANDOM.nextDouble(), z = p.at.z + RANDOM.triangle(0.0, width);
				float pick = RANDOM.nextFloat();
				// mostly white, now and then a grey or a black streak
				ParticleOptions smoke = pick < 0.62F ? ParticleTypes.CAMPFIRE_COSY_SMOKE : pick < 0.86F ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE;
				double up = smoke == ParticleTypes.CAMPFIRE_COSY_SMOKE ? p.climb * 0.5 : p.climb;
				level.addAlwaysVisibleParticle(smoke, true, x, y, z, RANDOM.triangle(0.0, 0.02), up, RANDOM.triangle(0.0, 0.02));
			}
		}
		for (Iterator<Column> it = COLUMNS.iterator(); it.hasNext(); ) {
			Column c = it.next();
			if (++c.age > COLUMN_RISE + COLUMN_FALL) {
				it.remove();
				continue;
			}
			if (c.age <= COLUMN_RISE) {
				// it climbs: white spray at the rising top, thinner and splashing below it
				double top = c.height * c.age / COLUMN_RISE;
				int n = (int) c.rate + (RANDOM.nextFloat() < c.rate - (int) c.rate ? 1 : 0);
				for (int i = 0; i < n; i++) {
					double y = c.at.y + top * (0.6 + RANDOM.nextDouble() * 0.4);
					double w = c.width * (1.0 + top * 0.08);
					Particle spray = minecraft.particleEngine.createParticle(ParticleTypes.WHITE_SMOKE, c.at.x + RANDOM.triangle(0.0, w), y,
						c.at.z + RANDOM.triangle(0.0, w), 0.0, 0.0, 0.0);
					if (spray != null) {
						spray.setParticleSpeed(RANDOM.triangle(0.0, 0.03), 0.06 + RANDOM.nextDouble() * 0.05, RANDOM.triangle(0.0, 0.03));
						spray.scale(1.4F + RANDOM.nextFloat() * 1.2F);
						spray.setLifetime(16 + RANDOM.nextInt(12));
						if (spray instanceof SingleQuadParticle quad) {
							// sea spray: white with a hint of blue
							quad.setColor(0.93F, 0.97F, 1.0F);
						}
					}
					level.addAlwaysVisibleParticle(ParticleTypes.SPLASH, true, c.at.x + RANDOM.triangle(0.0, w), c.at.y + top * RANDOM.nextDouble(),
						c.at.z + RANDOM.triangle(0.0, w), 0.0, 0.3, 0.0);
				}
			} else {
				// and falls back: drops raining out of where it stood
				int n = Math.max(1, (int) (c.rate * 0.6F));
				double w = c.width * (1.0 + c.height * 0.12);
				for (int i = 0; i < n; i++) {
					level.addAlwaysVisibleParticle(ParticleTypes.FALLING_WATER, true, c.at.x + RANDOM.triangle(0.0, w),
						c.at.y + c.height * (0.4 + RANDOM.nextDouble() * 0.6), c.at.z + RANDOM.triangle(0.0, w), 0.0, 0.0, 0.0);
				}
			}
		}
		for (Iterator<Ring> it = RINGS.iterator(); it.hasNext(); ) {
			Ring r = it.next();
			if (++r.age > RING_LIFE) {
				it.remove();
				continue;
			}
			// it spreads fast, then slows, and thins as it goes
			float t = (float) r.age / RING_LIFE;
			double radius = 0.5 + (r.reach - 0.5) * (1.0 - (1.0 - t) * (1.0 - t));
			int n = count((int) Math.round(Math.min(28.0, radius * 4.0) * (1.0F - t * 0.6F)), r.share);
			for (int i = 0; i < n; i++) {
				double angle = RANDOM.nextDouble() * Mth.TWO_PI;
				double x = r.at.x + Math.cos(angle) * radius, z = r.at.z + Math.sin(angle) * radius;
				level.addParticle((i & 1) == 0 ? ParticleTypes.FISHING : ParticleTypes.BUBBLE_POP, x, r.at.y + 0.05, z,
					Math.cos(angle) * 0.03, 0.0, Math.sin(angle) * 0.03);
				if (RANDOM.nextFloat() < 0.25F) {
					level.addParticle(ParticleTypes.SPLASH, x, r.at.y + 0.1, z, 0.0, 0.1, 0.0);
				}
			}
		}
		for (Iterator<Debris> it = DEBRIS.iterator(); it.hasNext(); ) {
			Debris d = it.next();
			if (++d.life > DEBRIS_LIFE) {
				it.remove();
				continue;
			}
			d.dy -= DEBRIS_GRAVITY;
			d.dx *= DEBRIS_DRAG;
			d.dy *= DEBRIS_DRAG;
			d.dz *= DEBRIS_DRAG;
			double nx = d.x + d.dx, ny = d.y + d.dy, nz = d.z + d.dz;
			BlockPos below = BlockPos.containing(nx, ny, nz);
			if (!level.getBlockState(below).getCollisionShape(level, below).isEmpty()) {
				// it lands: it bounces up a little and skids (rubble rolls on)
				double along = d.rolls ? ROLL_ALONG : BOUNCE_ALONG;
				d.dx *= along;
				d.dz *= along;
				d.dy = d.dy < 0.0 ? -d.dy * BOUNCE_UP : 0.0;
				if (++d.bounces > (d.rolls ? 5 : 2) || Math.abs(d.dy) < 0.02 && Math.hypot(d.dx, d.dz) < 0.02) {
					level.addParticle(d.look, d.x, d.y, d.z, 0.0, 0.0, 0.0);
					it.remove();
					continue;
				}
				// a stone wall: it stops short, a bit of it crumbling off
				BlockPos ahead = BlockPos.containing(nx, d.y, nz);
				if (!level.getBlockState(ahead).getCollisionShape(level, ahead).isEmpty()) {
					d.dx *= -0.3;
					d.dz *= -0.3;
				}
				nx = d.x + d.dx;
				ny = d.y;
				nz = d.z + d.dz;
			}
			d.x = nx;
			d.y = ny;
			d.z = nz;
			level.addParticle(d.look, d.x, d.y, d.z, 0.0, 0.0, 0.0);
			if (d.bounces == 0 && !d.rolls && (d.life & 1) == 0) {
				// a faint trail of smoke behind it while it's in the air
				level.addParticle(ParticleTypes.SMOKE, d.x, d.y, d.z, 0.0, 0.01, 0.0);
			}
		}
	}

	private static void drawHaze(GuiGraphicsExtractor graphics, DeltaTracker delta) {
		float a = Mth.lerp(delta.getGameTimeDeltaPartialTick(false), hazeBefore, haze);
		if (a <= 0.005F) {
			return;
		}
		graphics.fill(0, 0, graphics.guiWidth(), graphics.guiHeight(), ARGB.color(Math.round(a * 255.0F), HAZE_RGB));
	}
}
