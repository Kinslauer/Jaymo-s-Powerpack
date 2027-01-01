package com.jaymoskingdoms.client.blast;

import com.jaymoskingdoms.fight.blasts.BlastSmoke;
import com.jaymoskingdoms.disasters.Storms;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.server.level.ParticleStatus;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Draws each blast's smoke and dust ({@link BlastSmoke}) by Incoming's laws ({@link BlastCloud}): the fireball, a cloud of
 * {@link #CLOUD_PUFFS} lumps rising and spreading with its stem, a skirt of {@link #SKIRT_LUMPS} lumps of ground dust rolling
 * out, and on loose ground {@link #JETS} jets of thrown soil in {@link #BANDS} speeds (ported from Incoming: Air Strikes
 * &amp; Nukes by ZentixUA, GNU GPL v3).
 * <p>It stays light for TNT chains: a blast near a cloud still young joins that cloud (one cloud, more smoke in it) instead
 * of making its own, at most {@link #MOST_BLASTS} blasts are drawn at once (the oldest gives way), a cloud is let go after
 * {@link #LONGEST} seconds however thick it still is, and the game's particle setting thins it all.
 */
public final class BlastSmokeClient {
	/** Gravity on thrown soil (blocks a tick, squared). */
	static final double GRAVITY = BlastCloud.G / 400.0;
	/** Lumps in a cloud and its stem, in the skirt, ejecta jets and their speeds (shares of the crater's radius they're thrown from). */
	static final int CLOUD_PUFFS = 12, STEM_PUFFS = 3, SKIRT_LUMPS = 16, JETS = 8;
	static final double[] BANDS = {0.3, 0.5, 0.75};
	/** The most blasts drawn at once; how long (seconds) a cloud is kept at most; a blast within this many blocks more than a
	 * young cloud's own radius, and this young (seconds), joins it. */
	static final int MOST_BLASTS = 24;
	static final double LONGEST = 180.0, JOIN_REACH = 8.0, JOIN_YOUNG = 20.0;
	/** Soot's own colour (dark grey: its albedo is about 0.375), and how much paler than the ground its dust looks. */
	static final float[] SOOT = {0.17F, 0.16F, 0.15F};
	static final float DUST_PALER = 0.25F;
	/** Wind (m/s at 10 m) when the storms haven't said. */
	static final double CALM = 1.5;

	static SpriteSet puffs, air, eject, crush, fireball;
	private static final List<Blast> BLASTS = new ArrayList<>();

	private BlastSmokeClient() {
	}

	/** One blast as drawn: its model, where, its colours and its lumps. */
	public static final class Blast {
		final BlastCloud cloud;
		final Vec3 at;
		final double ground;
		final float[] smokeColour, dustColour;
		final List<BlastSmokeParticle> lumps = new ArrayList<>();
		final ClientLevel level;
		/** Its age (ticks), how long its fireball lasts (ticks), the wind (direction and speed at 10 m). */
		int ticks;
		final double fireLife;
		double windX, windZ, wind10;
		/** How far the wind has carried the cloud so far (blocks). */
		double cloudDX, cloudDZ;
		boolean hasCloud;

		Blast(ClientLevel level, BlastCloud cloud, Vec3 at, double ground, float[] dust, boolean fiery) {
			this.level = level;
			this.cloud = cloud;
			this.at = at;
			this.ground = ground;
			this.dustColour = dust;
			float soot = (float) Math.pow(cloud.sootShare(), 0.7);
			this.smokeColour = new float[] {Mth.lerp(soot, dust[0], SOOT[0]), Mth.lerp(soot, dust[1], SOOT[1]), Mth.lerp(soot, dust[2], SOOT[2])};
			this.fireLife = Math.max(8.0, cloud.shine * 20.0 * 1.5 * (fiery ? 1.5 : 1.0));
			float angle = Storms.clientWindAngle;
			this.wind10 = Storms.clientWindSpeed > 0.0F ? Storms.clientWindSpeed * 20.0 : CALM;
			this.windX = Math.cos(angle);
			this.windZ = Math.sin(angle);
		}

		double seconds() {
			return this.ticks / 20.0;
		}

		double seenRadius() {
			return this.cloud.radius(this.seconds(), BlastCloud.windAt(this.wind10, this.cloud.height(this.seconds())));
		}

		double cloudX() {
			return this.at.x + this.cloudDX;
		}

		double cloudZ() {
			return this.at.z + this.cloudDZ;
		}

		/** The ground wind (m/s, 2 m up). */
		double groundWind() {
			return BlastCloud.windAt(this.wind10, 2.0);
		}

		/** How far the wind {@code z} metres up has carried something since the blast (blocks, x and z). */
		double driftX(double z) {
			return this.windX * BlastCloud.windAt(this.wind10, z) * this.seconds();
		}

		double driftZ(double z) {
			return this.windZ * BlastCloud.windAt(this.wind10, z) * this.seconds();
		}

		void tick() {
			this.ticks++;
			double t = this.seconds();
			double up = BlastCloud.windAt(this.wind10, this.cloud.height(t)) / 20.0;
			this.cloudDX += this.windX * up;
			this.cloudDZ += this.windZ * up;
		}

		/** Whether it's done: thinned out of sight, or kept as long as it may be. */
		boolean done() {
			double t = this.seconds();
			if (!this.hasCloud) {
				return t > 75.0;
			}
			return t > LONGEST || t > 5.0 && this.cloud.depth(this.seenRadius()) < BlastCloud.SEEN;
		}
	}

	public static void register() {
		ParticleProviderRegistry registry = ParticleProviderRegistry.getInstance();
		registry.register(BlastSmoke.PUFF, sprites -> keep(sprites, 0));
		registry.register(BlastSmoke.AIR, sprites -> keep(sprites, 1));
		registry.register(BlastSmoke.EJECT, sprites -> keep(sprites, 2));
		registry.register(BlastSmoke.CRUSH, sprites -> keep(sprites, 3));
		registry.register(BlastSmoke.FIREBALL, sprites -> keep(sprites, 4));
		ClientPlayNetworking.registerGlobalReceiver(BlastSmoke.Puff.TYPE, (puff, context) -> start(puff));
		ClientTickEvents.END_CLIENT_TICK.register(BlastSmokeClient::tick);
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> BLASTS.clear());
	}

	/** Keeps a sprite set (the client draws these itself, so the types spawn nothing on their own). */
	private static net.minecraft.client.particle.ParticleProvider<SimpleParticleType> keep(SpriteSet sprites, int which) {
		switch (which) {
			case 0 -> puffs = sprites;
			case 1 -> air = sprites;
			case 2 -> eject = sprites;
			case 3 -> crush = sprites;
			default -> fireball = sprites;
		}
		return (options, level, x, y, z, xa, ya, za, random) -> null;
	}

	private static float share(Minecraft minecraft) {
		ParticleStatus status = minecraft.options.particles().get();
		return status == ParticleStatus.ALL ? 1.0F : status == ParticleStatus.DECREASED ? 0.5F : 0.0F;
	}

	private static void start(BlastSmoke.Puff puff) {
		Minecraft minecraft = Minecraft.getInstance();
		ClientLevel level = minecraft.level;
		if (level == null || puffs == null || air == null || eject == null || crush == null || fireball == null) {
			return;
		}
		@Nullable BlockState ground = puff.ground() == 0 ? null : Block.stateById(puff.ground());
		if (ground != null && ground.isAir()) {
			ground = null;
		}
		boolean loose = ground != null && (ground.is(BlockTags.MINEABLE_WITH_SHOVEL) || ground.is(BlockTags.LEAVES));
		boolean hard = ground != null && !loose;
		Vec3 at = new Vec3(puff.x(), puff.y(), puff.z());
		BlastCloud model = new BlastCloud(puff.kg(), hard);
		float[] dust = dustColour(level, ground, at);
		double floor = Math.floor(at.y - 0.05);
		Blast blast = new Blast(level, model, at, ground == null ? at.y : floor + 1.0, dust, (puff.flags() & BlastSmoke.FIERY) != 0);
		float share = share(minecraft);
		RandomSource random = level.getRandom();
		// a TNT chain makes one cloud: a blast next to a young one adds its smoke to it
		Blast joined = null;
		for (Blast b : BLASTS) {
			if (b.hasCloud && b.seconds() < JOIN_YOUNG && horizontal(b.at, at) < b.seenRadius() + JOIN_REACH + model.ball) {
				joined = b;
				break;
			}
		}
		if (joined != null) {
			joined.cloud.join(model);
		} else {
			blast.hasCloud = true;
			int puffCount = Math.max(5, Math.round(CLOUD_PUFFS * Math.max(0.5F, share)));
			for (int i = 0; i < puffCount; i++) {
				// spread through the ball, more toward its outside (what's seen), flattened a little
				double u = random.nextDouble() * 2.0 - 1.0, a = random.nextDouble() * Mth.TWO_PI;
				double s = Math.sqrt(1.0 - u * u), r = Math.cbrt(0.3 + 0.7 * random.nextDouble());
				add(blast, new BlastSmokeParticle(level, blast, BlastSmokeParticle.CLOUD, puffs, Math.cos(a) * s * r, u * r, Math.sin(a) * s * r,
					0.8F + random.nextFloat() * 0.4F));
			}
			if (share > 0.0F) {
				for (int i = 0; i < STEM_PUFFS; i++) {
					add(blast, new BlastSmokeParticle(level, blast, BlastSmokeParticle.STEM, puffs, 0.0, (i + 0.5) / STEM_PUFFS, 0.0,
						0.8F + random.nextFloat() * 0.4F));
				}
			}
		}
		add(blast, new BlastSmokeParticle(level, blast, BlastSmokeParticle.FIREBALL, fireball, 0.0, 0.0, 0.0, 1.0F));
		if (ground != null && share > 0.0F) {
			int lumps = Math.round(SKIRT_LUMPS * share);
			for (int i = 0; i < lumps; i++) {
				double a = (i + random.nextDouble() * 0.6) * Mth.TWO_PI / lumps;
				double out = 0.55 + 0.45 * random.nextDouble();
				add(blast, new BlastSmokeParticle(level, blast, BlastSmokeParticle.SKIRT, hard ? crush : air,
					Math.cos(a) * out, 0.6 + 0.8 * random.nextDouble(), Math.sin(a) * out, 0.8F + random.nextFloat() * 0.4F));
			}
			if (loose) {
				for (int j = 0; j < Math.round(JETS * share); j++) {
					double heading = (j + random.nextDouble() * 0.5) * Mth.TWO_PI / JETS;
					for (double band : BANDS) {
						double speed = model.ejectSpeed(band) / 20.0;
						double angle = Math.toRadians(45.0 + (random.nextDouble() * 2.0 - 1.0) * 10.0);
						double flat = Math.cos(angle) * speed;
						BlastSmokeParticle jet = new BlastSmokeParticle(level, blast, BlastSmokeParticle.EJECT, eject, 0.0, 0.0, 0.0,
							0.8F + random.nextFloat() * 0.3F).thrown(Math.cos(heading) * flat, Math.sin(angle) * speed, Math.sin(heading) * flat);
						jet.setPos(at.x + Math.cos(heading) * model.crater * band, blast.ground + 0.2, at.z + Math.sin(heading) * model.crater * band);
						add(blast, jet);
					}
				}
			}
		}
		BLASTS.add(blast);
		// too many at once: the oldest gives way
		while (BLASTS.size() > MOST_BLASTS) {
			Blast old = BLASTS.remove(0);
			old.lumps.forEach(BlastSmokeParticle::leave);
		}
	}

	private static void add(Blast blast, BlastSmokeParticle particle) {
		blast.lumps.add(particle);
		Minecraft.getInstance().particleEngine.add(particle);
	}

	private static double horizontal(Vec3 a, Vec3 b) {
		return Math.hypot(a.x - b.x, a.z - b.z);
	}

	/** The colour of the ground's dust: its map colour, a little paler; plain grey dust where there's no ground. */
	private static float[] dustColour(ClientLevel level, @Nullable BlockState ground, Vec3 at) {
		if (ground == null) {
			return new float[] {0.55F, 0.53F, 0.5F};
		}
		int rgb = ground.getMapColor(level, BlockPos.containing(at).below()).col;
		float r = (rgb >> 16 & 0xFF) / 255.0F, g = (rgb >> 8 & 0xFF) / 255.0F, b = (rgb & 0xFF) / 255.0F;
		if (rgb == 0) {
			r = g = b = 0.5F;
		}
		return new float[] {Mth.lerp(DUST_PALER, r, 0.8F), Mth.lerp(DUST_PALER, g, 0.78F), Mth.lerp(DUST_PALER, b, 0.74F)};
	}

	private static void tick(Minecraft minecraft) {
		if (minecraft.level == null) {
			BLASTS.clear();
			return;
		}
		if (minecraft.isPaused()) {
			return;
		}
		for (Iterator<Blast> it = BLASTS.iterator(); it.hasNext(); ) {
			Blast b = it.next();
			if (b.level != minecraft.level) {
				it.remove();
				continue;
			}
			b.tick();
			b.lumps.removeIf(p -> !p.isAlive());
			if (b.done()) {
				b.lumps.forEach(BlastSmokeParticle::leave);
			}
			if (b.lumps.isEmpty()) {
				it.remove();
			}
		}
	}
}
