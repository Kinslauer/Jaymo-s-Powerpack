package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.mixin.MobAccessor;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Fish that breed (Andy's ocean picks, 2026-12-26: "schools spawn in spring in reeds and kelp, fry grow up there,
 * overfished water comes back slowly from those left").
 *
 * <ul>
 * <li><b>Fry</b>: in spring, where {@link #SHOAL} or more of a kind gather by kelp, seagrass or reeds, a brood of tiny ones
 * hatches in the plants. They keep in among them, growing for {@link #GROWS_DAYS} days, and then go out as fish like any
 * other. Whatever eats small fish eats them too. (Pond and river fish also have Powers' own spring shallows.)</li>
 * <li><b>Stock</b>: every stretch of water ({@link #ACROSS} blocks square) holds so many fish and no more. Each one a player
 * lands or kills leaves it with fewer, and the world puts no new ones in past what the water has left. It comes back by
 * itself from those left ({@link #later}): quickest from half full, hardly at all from nearly none, faster in spring; a
 * brood hatched there or a fish put back helps it along. Water nobody fishes stays full.</li>
 * </ul>
 */
public final class Nursery {
	/** A stretch of water's size (blocks, a power of two's shift too), the wild fish it holds when full, and what one fish is of that. */
	static final int ACROSS_SHIFT = 6, ACROSS = 1 << ACROSS_SHIFT, HOLDS = 24;
	static final float ONE = 1.0F / 36.0F;
	/** Never quite empty: this much always finds its way in from the waters round it. */
	static final float LEAST = 0.06F;
	/** How much of itself the stock grows by in a day, by what room is left (spring, and the rest of the year). */
	static final float SPRING_GROWTH = 0.45F, GROWTH = 0.16F;
	/** How long a count of a stretch's fish is good for (ticks). */
	static final long COUNTED_FOR = 60L;

	/** How often (ticks) spawners near each player are looked for, the fish that make a shoal, how near (blocks) to plants. */
	static final int LOOK_EVERY = 200, SHOAL = 3, PLANTS_NEAR = 7;
	static final double LOOK = 40.0, TOGETHER = 9.0;
	/** The chance a shoal by plants spawns when it's looked at, the fry in a brood, the most of them in one stretch, and the rest between broods there (ticks). */
	static final float SPAWNS = 0.35F;
	static final int BROOD_LEAST = 4, BROOD_MORE = 4, MOST_FRY = 14;
	static final long BETWEEN = 9000L;
	/** What a brood gives the stock back, and how long fry take to grow up (days). */
	static final float BROOD_GIVES = 0.08F;
	static final float GROWS_DAYS = 6.0F;
	/** A hatchling's share of its grown weight and size; it leaves the plants this far grown. */
	static final float BORN_KG = 0.05F, BORN_SIZE = 0.35F, LEAVES = 0.7F;
	/** How far from its plants a fry strays (blocks). */
	static final double STRAYS = 2.5;

	/** What a stretch has left (0 to 1) as of {@code day}. */
	record Stock(float left, long day) {
		static final Codec<Stock> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.FLOAT.fieldOf("left").forGetter(Stock::left),
			Codec.LONG.fieldOf("day").forGetter(Stock::day)).apply(i, Stock::new));
	}

	/** Where and when a fry hatched, and what it will weigh grown (kg; below 0 for a fish whose weight we don't keep). */
	record Fry(BlockPos home, long born, float grown) {
		static final Codec<Fry> CODEC = RecordCodecBuilder.create(i -> i.group(BlockPos.CODEC.fieldOf("home").forGetter(Fry::home),
			Codec.LONG.fieldOf("born").forGetter(Fry::born), Codec.FLOAT.fieldOf("grown").forGetter(Fry::grown)).apply(i, Fry::new));

		float age(ServerLevel level) {
			return Mth.clamp((level.getGameTime() - this.born) / (24000.0F * GROWS_DAYS), 0.0F, 1.0F);
		}
	}

	/** The stretches that aren't full, by "x,z" (kept with each level); a full one has no line. */
	static final AttachmentType<Map<String, Stock>> STOCKS = AttachmentRegistry.create(JaymosKingdoms.id("fish_stocks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Stock.CODEC)));
	static final AttachmentType<Fry> FRY = AttachmentRegistry.create(JaymosKingdoms.id("fry"), builder -> builder.persistent(Fry.CODEC));

	/** Fry in play, the stretches' last broods, and their fish as last counted ({ticks, count}). None of it saved. */
	private static final Set<AbstractFish> YOUNG = Collections.newSetFromMap(new WeakHashMap<>());
	private static final Map<String, Long> BROODS = new HashMap<>();
	private static final Map<ServerLevel, Long2ObjectOpenHashMap<long[]>> COUNTS = new WeakHashMap<>();

	private Nursery() {
	}

	static void register() {
		// (not Powers' fish of the open sky, over the same sea in a stacked world)
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof AbstractFish && entity.getType().getCategory() != net.minecraft.world.entity.MobCategory.AMBIENT && source.getEntity() instanceof Player && entity.level() instanceof ServerLevel level) {
				taken(level, entity.blockPosition(), 1);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof AbstractFish fish && fish.hasAttached(FRY)) {
				YOUNG.add(fish);
				((MobAccessor)fish).jaymoskingdoms$goals().addGoal(1, new KeepIn(fish));
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> YOUNG.remove(entity));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			YOUNG.clear();
			BROODS.clear();
			COUNTS.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(Nursery::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % LOOK_EVERY != 57) {
			return;
		}
		for (AbstractFish fry : List.copyOf(YOUNG)) {
			if (fry.isAlive() && fry.level() instanceof ServerLevel level) {
				grow(level, fry);
			}
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty() || !"spring".equals(KitchenCompat.season(level))) {
				continue;
			}
			for (ServerPlayer player : level.players()) {
				if (!player.isSpectator()) {
					spawners(level, player);
				}
			}
		}
	}

	// ---- the stock -----------------------------------------------------------------------------------------------------------

	private static String key(int x, int z) {
		return (x >> ACROSS_SHIFT) + "," + (z >> ACROSS_SHIFT);
	}

	/** How full the stretch of water at {@code pos} is now, from {@link #LEAST} to 1. */
	public static float stock(ServerLevel level, BlockPos pos) {
		Map<String, Stock> stocks = level.getAttached(STOCKS);
		Stock s = stocks == null || stocks.isEmpty() ? null : stocks.get(key(pos.getX(), pos.getZ()));
		return s == null ? 1.0F : grown(level, s);
	}

	private static float grown(ServerLevel level, Stock s) {
		return later(s.left(), level.getGameTime() / 24000L - s.day(), "spring".equals(KitchenCompat.season(level)) ? SPRING_GROWTH : GROWTH);
	}

	/** What's become of a stock of {@code left} after {@code days} left alone, growing by {@code rate} of itself a day while there's room. */
	static float later(float left, long days, float rate) {
		float now = Mth.clamp(left, LEAST, 1.0F);
		for (long d = 0; d < days && now < 0.995F; d++) {
			now += now * (1.0F - now) * rate;
		}
		return now >= 0.995F ? 1.0F : now;
	}

	/** {@code count} fish were taken by a player at {@code pos} (put back, below 0). Powers' fishing calls this by reflection. */
	public static void taken(ServerLevel level, BlockPos pos, int count) {
		change(level, pos, -count * ONE);
	}

	private static void change(ServerLevel level, BlockPos pos, float by) {
		float now = Mth.clamp(stock(level, pos) + by, LEAST, 1.0F);
		Map<String, Stock> stocks = new HashMap<>(level.getAttachedOrElse(STOCKS, Map.of()));
		String key = key(pos.getX(), pos.getZ());
		if (now >= 0.995F) {
			if (stocks.remove(key) == null) {
				return;
			}
		} else {
			stocks.put(key, new Stock(now, level.getGameTime() / 24000L));
		}
		// (stretches that have filled up again by themselves are forgotten on the way)
		stocks.values().removeIf(s -> grown(level, s) >= 1.0F);
		level.setAttached(STOCKS, Map.copyOf(stocks));
	}

	/** Whether the world may put another wild fish in at {@code pos}: always in water that's full, else only up to what it has left. */
	public static boolean room(ServerLevel level, BlockPos pos) {
		float stock = stock(level, pos);
		if (stock >= 1.0F) {
			return true;
		}
		int rx = pos.getX() >> ACROSS_SHIFT, rz = pos.getZ() >> ACROSS_SHIFT;
		Long2ObjectOpenHashMap<long[]> counts = COUNTS.computeIfAbsent(level, l -> new Long2ObjectOpenHashMap<>());
		long key = (long)rx << 32 | rz & 0xFFFFFFFFL, now = level.getGameTime();
		long[] counted = counts.get(key);
		if (counted == null || now - counted[0] >= COUNTED_FOR || now < counted[0]) {
			AABB box = new AABB(rx << ACROSS_SHIFT, pos.getY() - 64, rz << ACROSS_SHIFT, (rx + 1) << ACROSS_SHIFT, pos.getY() + 64, (rz + 1) << ACROSS_SHIFT);
			counted = new long[] {now, level.getEntitiesOfClass(AbstractFish.class, box, f -> f.isAlive() && !f.hasAttached(FRY)).size()};
			counts.put(key, counted);
		}
		return counted[1] < Math.max(1, Math.round(stock * HOLDS));
	}

	// ---- fry -----------------------------------------------------------------------------------------------------------------

	/** (Spring) a shoal by plants near {@code player} may spawn. */
	private static void spawners(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		List<AbstractFish> near = level.getEntitiesOfClass(AbstractFish.class, player.getBoundingBox().inflate(LOOK, 24.0, LOOK),
			f -> f.isAlive() && f.isInWater() && !f.hasAttached(FRY) && !f.fromBucket());
		if (near.size() < SHOAL || random.nextFloat() >= SPAWNS) {
			return;
		}
		AbstractFish one = near.get(random.nextInt(near.size()));
		String key = key(one.getBlockX(), one.getBlockZ());
		long now = level.getGameTime(), last = BROODS.getOrDefault(key, Long.MIN_VALUE / 2);
		if (now - last < BETWEEN && now >= last) {
			return;
		}
		int shoal = 0;
		for (AbstractFish f : near) {
			if (f.getType() == one.getType() && f.distanceToSqr(one) < TOGETHER * TOGETHER) {
				shoal++;
			}
		}
		if (shoal < SHOAL || level.getEntitiesOfClass(AbstractFish.class, one.getBoundingBox().inflate(ACROSS / 2.0, 24.0, ACROSS / 2.0),
			f -> f.hasAttached(FRY)).size() >= MOST_FRY) {
			return;
		}
		BlockPos plants = plants(level, one.blockPosition(), random);
		if (plants != null && brood(level, one, plants, BROOD_LEAST + random.nextInt(BROOD_MORE + 1)) > 0) {
			BROODS.put(key, now);
			change(level, plants, BROOD_GIVES);
		}
	}

	/** Whether {@code entity} is a fry still growing up in its plants. */
	public static boolean fry(Entity entity) {
		return entity.hasAttached(FRY);
	}

	/** Hatches {@code count} of {@code parent}'s kind in the plants at {@code home}; how many did. */
	static int brood(ServerLevel level, AbstractFish parent, BlockPos home, int count) {
		RandomSource random = level.getRandom();
		int out = 0;
		for (int i = 0; i < count; i++) {
			if (!(parent.getType().create(level, EntitySpawnReason.BREEDING) instanceof AbstractFish fry)) {
				return out;
			}
			fry.snapTo(home.getX() + 0.2 + random.nextDouble() * 0.6, home.getY() + 0.1 + random.nextDouble() * 0.5, home.getZ() + 0.2 + random.nextDouble() * 0.6,
				random.nextFloat() * 360.0F, 0.0F);
			fry.finalizeSpawn(level, level.getCurrentDifficultyAt(home), EntitySpawnReason.BREEDING, null);
			fry.setAttached(FRY, new Fry(home.immutable(), level.getGameTime(), WildSea.weight(parent)));
			// (it has days to grow: it isn't tidied away with the grown ones)
			fry.setPersistenceRequired();
			size(fry, 0.0F);
			if (level.addFreshEntity(fry)) {
				out++;
			}
		}
		if (out > 0) {
			level.sendParticles(ParticleTypes.BUBBLE, home.getX() + 0.5, home.getY() + 0.6, home.getZ() + 0.5, 12, 0.6, 0.4, 0.6, 0.02);
		}
		return out;
	}

	/** Makes a fry as big as one {@code age} (0 to 1) of the way grown. */
	private static void size(AbstractFish fry, float age) {
		Fry f = fry.getAttached(FRY);
		if (f != null && f.grown() > 0.0F && WildSea.weigh(fry, f.grown() * (BORN_KG + (1.0F - BORN_KG) * age * age))) {
			return;
		}
		AttributeInstance scale = fry.getAttribute(Attributes.SCALE);
		if (scale != null) {
			scale.setBaseValue(Mth.lerp(age, BORN_SIZE, 1.0F));
		}
	}

	private static void grow(ServerLevel level, AbstractFish fry) {
		Fry f = fry.getAttached(FRY);
		if (f == null) {
			return;
		}
		float age = f.age(level);
		if (age < 1.0F) {
			size(fry, age);
			return;
		}
		// grown: it goes on as one of the wild fish, that come and go like the rest
		if (fry.getType().create(level, EntitySpawnReason.BREEDING) instanceof AbstractFish fish) {
			fish.snapTo(fry.getX(), fry.getY(), fry.getZ(), fry.getYRot(), fry.getXRot());
			fish.finalizeSpawn(level, level.getCurrentDifficultyAt(fry.blockPosition()), EntitySpawnReason.BREEDING, null);
			if (f.grown() > 0.0F) {
				WildSea.weigh(fish, f.grown());
			}
			if (level.addFreshEntity(fish)) {
				fry.discard();
			}
		}
	}

	/** Water plants near {@code at} (one block of them, in water), or null. */
	private static @Nullable BlockPos plants(ServerLevel level, BlockPos at, RandomSource random) {
		List<BlockPos> found = new ArrayList<>();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int tries = 0; tries < 90 && found.size() < 3; tries++) {
			p.set(at.getX() + random.nextInt(PLANTS_NEAR * 2 + 1) - PLANTS_NEAR, at.getY() + random.nextInt(9) - 6, at.getZ() + random.nextInt(PLANTS_NEAR * 2 + 1) - PLANTS_NEAR);
			if (level.isLoaded(p) && plant(level.getBlockState(p)) && OpenSea.water(level, p)) {
				found.add(p.immutable());
			}
		}
		return found.isEmpty() ? null : found.get(random.nextInt(found.size()));
	}

	/** Whether {@code state} is kelp, seagrass, or another mod's reeds and weeds under water. */
	static boolean plant(BlockState state) {
		if (state.isAir() || state.is(Blocks.WATER)) {
			return false;
		}
		Block block = state.getBlock();
		if (block == Blocks.KELP || block == Blocks.KELP_PLANT || block == Blocks.SEAGRASS || block == Blocks.TALL_SEAGRASS) {
			return true;
		}
		String path = BuiltInRegistries.BLOCK.getKey(block).getPath();
		return path.contains("reed") || path.contains("cattail") || path.contains("seaweed") || path.contains("eelgrass") || path.contains("water_weed");
	}

	/** A fry keeps in among its plants till it's most of the way grown. */
	private static final class KeepIn extends Goal {
		private final AbstractFish fry;

		KeepIn(AbstractFish fry) {
			this.fry = fry;
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		private @Nullable BlockPos home() {
			Fry f = this.fry.getAttached(FRY);
			return f == null || !(this.fry.level() instanceof ServerLevel level) || f.age(level) >= LEAVES ? null : f.home();
		}

		@Override
		public boolean canUse() {
			BlockPos home = this.home();
			return home != null && this.fry.isInWater() && home.distToCenterSqr(this.fry.position()) > STRAYS * STRAYS && !WildSea.hooked(this.fry);
		}

		@Override
		public boolean canContinueToUse() {
			BlockPos home = this.home();
			return home != null && home.distToCenterSqr(this.fry.position()) > 1.0 && !this.fry.getNavigation().isDone() && !WildSea.hooked(this.fry);
		}

		@Override
		public void start() {
			BlockPos home = this.home();
			if (home != null) {
				this.fry.getNavigation().moveTo(home.getX() + 0.5, home.getY() + 0.3, home.getZ() + 0.5, 1.0);
			}
		}
	}

	/** (The gamemasters' test) the nearest fish to {@code player} has a brood where it is, in plants if there are any by it. */
	static boolean hatch(ServerLevel level, ServerPlayer player) {
		AbstractFish parent = null;
		for (Entity e : level.getEntitiesOfClass(AbstractFish.class, player.getBoundingBox().inflate(LOOK), f -> f.isAlive() && f.isInWater() && !f.hasAttached(FRY))) {
			if (parent == null || e.distanceToSqr(player) < parent.distanceToSqr(player)) {
				parent = (AbstractFish)e;
			}
		}
		if (parent == null) {
			return false;
		}
		BlockPos home = plants(level, parent.blockPosition(), level.getRandom());
		return brood(level, parent, home == null ? parent.blockPosition() : home, BROOD_LEAST) > 0;
	}
}
