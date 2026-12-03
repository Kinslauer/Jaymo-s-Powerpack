package com.jaymoskingdoms.client.disasters;

import com.jaymoskingdoms.disasters.Storms;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Blaze;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Fire that roars (Andy's smoke picks, 2026-12-02, after Physics Mod's fire look; our own code). Every
 * {@link #SCAN_EVERY} ticks the fires and lit campfires within {@link #RANGE} blocks of the camera are found (chunk
 * sections without any are skipped at once); then each tick, on a budget:
 * <ul>
 * <li><b>Flames</b>: tongues of flame (Jaymo's Powers' {@code flame_lick}; vanilla's flame without it) leap up off burning
 * blocks, taller than vanilla's, leaning along the wind under the open sky.</li>
 * <li><b>Embers</b>: many more of them, swirling in the updraft ({@link EmberParticle}) and drifting downwind; a block
 * that burns out (a beam gone, a tree fallen, a roof caved in) throws a gust of them and a burst of flame.</li>
 * <li><b>Campfires</b>: a lazy column of smoke that leans downwind and thins out slowly; a signal fire's climbs higher
 * and lasts longer.</li>
 * <li><b>Blazes</b> trail dark smoke and embers as they fly.</li>
 * </ul>
 * Low-end mode keeps a third of each budget. The plumes, the high smog, the low bank and the ground smoke are
 * {@link FireSmoke}'s and keep their heights and spread.
 */
final class BlazingFires {
	static final int SCAN_EVERY = 10, RANGE = 32;
	/** The most fires and campfires remembered from a scan. */
	static final int MOST_FIRES = 768, MOST_CAMPFIRES = 32;
	/** A tick's flames (per fire known, and the most), embers, and burn-out gusts a scan (low-end keeps a third). */
	static final float FLAMES_PER_FIRE = 0.5F, EMBERS_PER_FIRE = 0.12F;
	static final int FLAME_BUDGET = 40, EMBER_BUDGET = 12, GUSTS = 5, GUST_EMBERS = 12, GUST_FLAMES = 4;
	/** How far the wind leans the flames (share of its push) and how fast they leap. */
	static final double FLAME_LEAN = 0.35, FLAME_LEAP = 0.07;
	/** Campfire smoke: the odds a campfire puffs a tick, its size, life, rise, swell, greys and how thick. */
	static final float CAMPFIRE_PUFF = 0.2F, CAMPFIRE_SIZE = 1.1F, CAMPFIRE_RISE = 0.035F, SIGNAL_RISE = 0.06F, CAMPFIRE_SWELL = 2.4F;
	static final int CAMPFIRE_LIFE = 150, SIGNAL_LIFE = 260;
	static final float CAMPFIRE_GREY_FOOT = 0.3F, CAMPFIRE_GREY_TOP = 0.62F, CAMPFIRE_ALPHA = 0.32F, CAMPFIRE_LEAN = 0.7F;
	/** Blazes: how far round the camera, and how often (ticks) they trail smoke and an ember. */
	static final double BLAZE_RANGE = 48.0;
	static final int BLAZE_SMOKE_EVERY = 2, BLAZE_EMBER_EVERY = 3;

	private static LongArrayList fires = new LongArrayList();
	private static LongOpenHashSet fireSet = new LongOpenHashSet();
	private static LongArrayList campfires = new LongArrayList();
	private static int clock;
	private static boolean low;
	private static @Nullable ParticleOptions lick;
	private static boolean lookedForLick;

	private BlazingFires() {
	}

	static void clear() {
		fires = new LongArrayList();
		fireSet = new LongOpenHashSet();
		campfires = new LongArrayList();
	}

	/** Jaymo's Powers' tongue of flame, or vanilla's flame without it. */
	private static ParticleOptions lick() {
		if (!lookedForLick) {
			lookedForLick = true;
			lick = BuiltInRegistries.PARTICLE_TYPE.getOptional(Identifier.fromNamespaceAndPath("jaymospowers", "flame_lick"))
				.filter(type -> type instanceof SimpleParticleType).map(type -> (ParticleOptions)type).orElse(null);
		}
		return lick != null ? lick : ParticleTypes.FLAME;
	}

	static void tick(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random) {
		if (++clock % SCAN_EVERY == 0) {
			low = CloudDecks.lowEnd();
			scan(level, eye, random);
		}
		double wx = Math.cos(Storms.clientWindAngle) * Storms.clientWindSpeed, wz = Math.sin(Storms.clientWindAngle) * Storms.clientWindSpeed;
		BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
		if (!fires.isEmpty()) {
			int flames = Math.min(budget(FLAME_BUDGET), Math.max(1, (int)(fires.size() * FLAMES_PER_FIRE)));
			for (int i = 0; i < flames; i++) {
				at.set(fires.getLong(random.nextInt(fires.size())));
				if (level.getBlockState(at).is(BlockTags.FIRE)) {
					flame(level, at, random, wx, wz);
				}
			}
			int embers = Math.min(budget(EMBER_BUDGET), Math.max(1, (int)(fires.size() * EMBERS_PER_FIRE + random.nextFloat())));
			for (int i = 0; i < embers; i++) {
				at.set(fires.getLong(random.nextInt(fires.size())));
				if (level.getBlockState(at).is(BlockTags.FIRE)) {
					ember(level, at, random, 0.6 + random.nextDouble() * 0.6, 1.0, wx, wz);
				}
			}
		}
		for (int i = 0; i < campfires.size(); i++) {
			if (random.nextFloat() < CAMPFIRE_PUFF * (low ? 0.4F : 1.0F)) {
				BlockState state = level.getBlockState(at.set(campfires.getLong(i)));
				if (state.is(BlockTags.CAMPFIRES) && state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT)) {
					campfireSmoke(level, at, state, random, wx, wz);
				}
			}
		}
		if (clock % BLAZE_SMOKE_EVERY == 0) {
			blazes(minecraft, level, eye, random, wx, wz);
		}
	}

	private static int budget(int full) {
		return low ? Math.max(1, full / 3) : full;
	}

	/** Finds the fires and lit campfires round the camera; a fire that has burnt out since the last scan throws a gust. */
	private static void scan(ClientLevel level, Vec3 eye, RandomSource random) {
		LongArrayList found = new LongArrayList();
		LongOpenHashSet foundSet = new LongOpenHashSet();
		LongArrayList lit = new LongArrayList();
		int cx = SectionPos.blockToSectionCoord(eye.x), cy = SectionPos.blockToSectionCoord(eye.y), cz = SectionPos.blockToSectionCoord(eye.z);
		int reach = RANGE >> 4;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int sx = cx - reach; sx <= cx + reach; sx++) {
			for (int sz = cz - reach; sz <= cz + reach; sz++) {
				LevelChunk chunk = level.getChunkSource().getChunk(sx, sz, false);
				if (chunk == null) {
					continue;
				}
				for (int sy = cy - reach; sy <= cy + reach; sy++) {
					int index = level.getSectionIndexFromSectionY(sy);
					if (index < 0 || index >= chunk.getSectionsCount()) {
						continue;
					}
					LevelChunkSection section = chunk.getSection(index);
					if (section.hasOnlyAir() || !section.maybeHas(BlazingFires::burning)) {
						continue;
					}
					for (int y = 0; y < 16; y++) {
						for (int z = 0; z < 16; z++) {
							for (int x = 0; x < 16; x++) {
								BlockState state = section.getBlockState(x, y, z);
								if (!burning(state)) {
									continue;
								}
								long key = cursor.set((sx << 4) + x, (sy << 4) + y, (sz << 4) + z).asLong();
								if (state.is(BlockTags.FIRE)) {
									if (found.size() < MOST_FIRES) {
										found.add(key);
										foundSet.add(key);
									}
								} else if (lit.size() < MOST_CAMPFIRES) {
									lit.add(key);
								}
							}
						}
					}
				}
			}
		}
		// what burnt out since: a gust of embers and a last burst of flame
		int gusts = budget(GUSTS);
		double wx = Math.cos(Storms.clientWindAngle) * Storms.clientWindSpeed, wz = Math.sin(Storms.clientWindAngle) * Storms.clientWindSpeed;
		for (int i = 0; i < fires.size() && gusts > 0; i++) {
			long key = fires.getLong(i);
			if (foundSet.contains(key)) {
				continue;
			}
			cursor.set(key);
			if (!level.isLoaded(cursor) || !level.getBlockState(cursor).isAir() || eye.distanceToSqr(cursor.getX(), cursor.getY(), cursor.getZ()) > RANGE * RANGE) {
				continue;
			}
			gusts--;
			for (int e = 0; e < GUST_EMBERS; e++) {
				ember(level, cursor, random, random.nextDouble() * 0.8, 2.2, wx, wz);
			}
			for (int f = 0; f < GUST_FLAMES; f++) {
				flame(level, cursor, random, wx, wz);
			}
		}
		fires = found;
		fireSet = foundSet;
		campfires = lit;
	}

	private static boolean burning(BlockState state) {
		return state.is(BlockTags.FIRE) || state.is(BlockTags.CAMPFIRES) && state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
	}

	/** A tongue of flame off the fire at {@code at}, leaning with the wind under the open sky. */
	private static void flame(ClientLevel level, BlockPos at, RandomSource random, double wx, double wz) {
		boolean open = level.canSeeSky(at);
		double lx = open ? wx * FLAME_LEAN : 0.0, lz = open ? wz * FLAME_LEAN : 0.0;
		level.addParticle(lick(), at.getX() + 0.15 + random.nextDouble() * 0.7, at.getY() + 0.05 + random.nextDouble() * 0.4,
			at.getZ() + 0.15 + random.nextDouble() * 0.7, lx + (random.nextDouble() - 0.5) * 0.02, FLAME_LEAP + random.nextDouble() * 0.06,
			lz + (random.nextDouble() - 0.5) * 0.02);
	}

	/** An ember thrown up from {@code from} up the block at {@code at}, {@code force} times as hard as a fire's usual. */
	private static void ember(ClientLevel level, BlockPos at, RandomSource random, double from, double force, double wx, double wz) {
		if (StormsClient.cloudSprites == null) {
			return;
		}
		Minecraft.getInstance().particleEngine.add(new EmberParticle(level, at.getX() + 0.2 + random.nextDouble() * 0.6, at.getY() + from,
			at.getZ() + 0.2 + random.nextDouble() * 0.6, (random.nextDouble() - 0.5) * 0.04 * force,
			SkiesClient.EMBER_RISE * (0.6 + random.nextDouble() * 0.8) * force, (random.nextDouble() - 0.5) * 0.04 * force,
			StormsClient.cloudSprites.get(random), SkiesClient.EMBER_SIZE * (0.7F + random.nextFloat() * 0.6F),
			SkiesClient.EMBER_LIFE + random.nextInt(SkiesClient.EMBER_LIFE_SPREAD), wx, wz));
	}

	/** A puff of a campfire's lazy column: it leans downwind under the open sky and thins out slowly. */
	private static void campfireSmoke(ClientLevel level, BlockPos at, BlockState state, RandomSource random, double wx, double wz) {
		if (StormsClient.cloudSprites == null) {
			return;
		}
		boolean signal = state.hasProperty(CampfireBlock.SIGNAL_FIRE) && state.getValue(CampfireBlock.SIGNAL_FIRE);
		boolean open = level.canSeeSky(at.above());
		double lx = open ? wx * CAMPFIRE_LEAN : 0.0, lz = open ? wz * CAMPFIRE_LEAN : 0.0;
		float size = CAMPFIRE_SIZE * (0.8F + random.nextFloat() * 0.4F);
		int life = (signal ? SIGNAL_LIFE : CAMPFIRE_LIFE) + random.nextInt(60);
		Minecraft.getInstance().particleEngine.add(new StormParticle(level, at.getX() + 0.5 + (random.nextDouble() - 0.5) * 0.3, at.getY() + 0.9,
			at.getZ() + 0.5 + (random.nextDouble() - 0.5) * 0.3, StormsClient.cloudSprites.get(random), StormParticle.SMOKE, 0, size, life,
			CAMPFIRE_GREY_FOOT, CAMPFIRE_GREY_FOOT * 0.97F, CAMPFIRE_GREY_FOOT * 0.94F, CAMPFIRE_ALPHA)
			.smoke(signal ? SIGNAL_RISE : CAMPFIRE_RISE, lx, lz, CAMPFIRE_SWELL, CAMPFIRE_GREY_FOOT, CAMPFIRE_GREY_TOP).lit(0.5F));
	}

	/** Blazes round the camera trail dark smoke and embers. */
	private static void blazes(Minecraft minecraft, ClientLevel level, Vec3 eye, RandomSource random, double wx, double wz) {
		if (StormsClient.cloudSprites == null) {
			return;
		}
		for (Entity entity : level.entitiesForRendering()) {
			if (!(entity instanceof Blaze blaze) || !blaze.isAlive() || blaze.isInvisible() || blaze.distanceToSqr(eye) > BLAZE_RANGE * BLAZE_RANGE) {
				continue;
			}
			double mx = blaze.getX() - blaze.xo, my = blaze.getY() - blaze.yo, mz = blaze.getZ() - blaze.zo;
			double x = blaze.getX() + (random.nextDouble() - 0.5) * 0.5, y = blaze.getY() + 0.4 + random.nextDouble() * 0.8, z = blaze.getZ() + (random.nextDouble() - 0.5) * 0.5;
			minecraft.particleEngine.add(new StormParticle(level, x, y, z, StormsClient.cloudSprites.get(random), StormParticle.SMOKE, 0,
				0.7F + random.nextFloat() * 0.4F, 50 + random.nextInt(30), 0.1F, 0.09F, 0.08F, 0.6F)
				.smoke(0.02F, wx * 0.3 + mx * 0.2, wz * 0.3 + mz * 0.2, 1.8F, 0.1F, 0.35F).lit(0.7F));
			if ((blaze.tickCount + blaze.getId()) % BLAZE_EMBER_EVERY == 0) {
				ember(level, BlockPos.containing(x, y - 0.6, z), random, 0.6, 1.0, wx, wz);
			}
		}
	}
}
