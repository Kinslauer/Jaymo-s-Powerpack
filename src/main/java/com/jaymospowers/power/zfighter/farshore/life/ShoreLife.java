package com.jaymospowers.power.zfighter.farshore.life;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreCamp;
import com.jaymospowers.power.zfighter.farshore.ShoreTown;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import com.jaymospowers.power.zfighter.pangaea.PangaeaRules;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * What lives on the Far Shore's worlds, and how it comes to be there. The worlds have no night and no spawners of vanilla's, so every
 * {@link #EVERY} ticks each player there has a few places round them looked over, and something that belongs in one of them comes,
 * up to {@link #HUNTERS} that hunt and {@link #GRAZERS} that don't. Only on land that's already loaded.
 */
public final class ShoreLife {
	// ---- tuning ----
	private static final int EVERY = 40, TRIES = 3, HUNTERS = 9, GRAZERS = 9;
	private static final double ROUND = 80.0, NEAREST = 26.0, FARTHEST = 60.0;
	/** Under the ground by this much, somebody is in the caves, and what comes is found a floor there. */
	private static final int UNDER = 10;
	/** Longbone: this many blocks dug, and as many again at the most, before the white ones come; how many do. */
	private static final int DUG = 9, WHITE = 2, WHITES = 7;
	/** Twain: one time in this many, something lets go of the land overhead. */
	private static final int LETS_GO = 9;

	/** One of what lives somewhere: how likely, and how many come together. */
	private record Folk(ShoreKind kind, int weight, int least, int most, int atOnce) {
	}

	private static final Map<ShoreWorld, List<Folk>> LIVES = new EnumMap<>(ShoreWorld.class);
	public static final Map<ShoreKind, Item> EGGS = new EnumMap<>(ShoreKind.class);
	private static final Map<UUID, Integer> DIGGING = new HashMap<>();

	private ShoreLife() {
	}

	public static void init() {
		type(ShoreKind.DUSKSTRIDER, ShoreGrazer.Duskstrider::new);
		type(ShoreKind.SUNBACK, ShoreHunter.Sunback::new);
		type(ShoreKind.PALEHOUND, ShoreHunter.Palehound::new);
		type(ShoreKind.RAFTBACK, ShoreDrifter.Raftback::new);
		type(ShoreKind.LAMPJAW, ShoreDrifter.Lampjaw::new);
		type(ShoreKind.SKIMMER, ShoreDrifter.Skimmer::new);
		type(ShoreKind.TWINHORN, ShoreGrazer.Twinhorn::new);
		type(ShoreKind.GAPWING, ShoreDrifter.Gapwing::new);
		type(ShoreKind.UNDERLING, ShoreHunter.Underling::new);
		type(ShoreKind.SHARDBACK, ShoreHunter.Shardback::new);
		type(ShoreKind.GLASSWING, ShoreDrifter.Glasswing::new);
		type(ShoreKind.CHIMER, ShoreGrazer.Chimer::new);
		type(ShoreKind.HIDEWALKER, ShoreGrazer.Hidewalker::new);
		type(ShoreKind.GORGETICK, ShoreHunter.Gorgetick::new);
		type(ShoreKind.WHITECELL, ShoreHunter.Whitecell::new);
		type(ShoreKind.PORTER, ShoreGrazer.Porter::new);
		type(ShoreKind.LAMPLEGS, ShoreHunter.Lamplegs::new);
		type(ShoreKind.DROPFORGE, ShoreHunter.Dropforge::new);
		lives(ShoreWorld.HALFDAY, new Folk(ShoreKind.DUSKSTRIDER, 6, 2, 4, 6), new Folk(ShoreKind.SUNBACK, 5, 1, 2, 4), new Folk(ShoreKind.PALEHOUND, 5, 3, 5, 8));
		lives(ShoreWorld.FATHOM, new Folk(ShoreKind.RAFTBACK, 2, 1, 1, 1), new Folk(ShoreKind.LAMPJAW, 5, 1, 1, 3), new Folk(ShoreKind.SKIMMER, 5, 4, 7, 8));
		lives(ShoreWorld.TWAIN, new Folk(ShoreKind.TWINHORN, 6, 3, 4, 6), new Folk(ShoreKind.GAPWING, 3, 1, 1, 2));
		lives(ShoreWorld.CULLET, new Folk(ShoreKind.SHARDBACK, 6, 1, 2, 4), new Folk(ShoreKind.GLASSWING, 3, 5, 8, 9), new Folk(ShoreKind.CHIMER, 3, 1, 1, 2));
		lives(ShoreWorld.LONGBONE, new Folk(ShoreKind.HIDEWALKER, 6, 2, 4, 7), new Folk(ShoreKind.GORGETICK, 5, 1, 2, 4));
		lives(ShoreWorld.WORKS, new Folk(ShoreKind.PORTER, 6, 1, 3, 6), new Folk(ShoreKind.LAMPLEGS, 4, 1, 1, 3), new Folk(ShoreKind.DROPFORGE, 2, 1, 1, 2));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> EGGS.values().forEach(output::accept));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				ShoreWorld world = ShoreWorld.of(player.level());
				if (world == null) {
					// (or a piece of one that came down at home)
					world = PangaeaRules.shore(player);
				}
				if (world != null && player.isAlive() && !player.isSpectator()) {
					comes(player.level(), player, world);
				}
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer digger && ShoreWorld.of(level) == ShoreWorld.LONGBONE && !player.isCreative()) {
				dug(server, digger, pos);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> DIGGING.clear());
	}

	private static void lives(ShoreWorld world, Folk... folk) {
		LIVES.put(world, List.of(folk));
	}

	private static <T extends ShoreBeast> void type(ShoreKind kind, EntityType.EntityFactory<T> made) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id(kind.key));
		EntityType.Builder<T> builder = EntityType.Builder.of(made, kind.hostile ? MobCategory.MONSTER : MobCategory.CREATURE).sized(kind.wide, kind.high)
			.clientTrackingRange(kind == ShoreKind.GAPWING || kind == ShoreKind.RAFTBACK ? 12 : 8);
		if (kind.hostile) {
			builder = builder.notInPeaceful();
		}
		if (kind == ShoreKind.SUNBACK || kind.world == ShoreWorld.WORKS) {
			builder = builder.fireImmune();
		}
		if (kind == ShoreKind.GAPWING) {
			builder = builder.passengerAttachments(0.9F, 0.9F);
		} else if (kind == ShoreKind.DUSKSTRIDER) {
			builder = builder.passengerAttachments(2.2F);
		}
		EntityType<T> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
		FabricDefaultAttributeRegistry.register(type, ShoreBeast.attributes(kind));
		kind.type = type;
		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, JaymosPowers.id(kind.key + "_spawn_egg"));
		EGGS.put(kind, Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().setId(egg).spawnEgg(type))));
	}

	/** One of {@code kind}, stood at {@code at} and as strong as {@code player} makes it; not in the world yet. */
	public static @Nullable ShoreBeast make(ServerLevel level, ShoreKind kind, double x, double y, double z, @Nullable ServerPlayer player) {
		ShoreBeast beast = kind.type().create(level, EntitySpawnReason.NATURAL);
		if (beast != null) {
			beast.snapTo(x, y, z, level.getRandom().nextFloat() * 360.0F, 0.0F);
			beast.yBodyRot = beast.yHeadRot = beast.getYRot();
			if (player != null) {
				beast.grow(player);
			}
		}
		return beast;
	}

	private static void comes(ServerLevel level, ServerPlayer player, ShoreWorld world) {
		RandomSource random = level.getRandom();
		List<ShoreBeast> round = level.getEntitiesOfClass(ShoreBeast.class, new AABB(player.blockPosition()).inflate(ROUND, 120.0, ROUND));
		int hunters = 0, grazers = 0;
		for (ShoreBeast beast : round) {
			if (beast.kind().hostile) {
				hunters++;
			} else {
				grazers++;
			}
		}
		if (world == ShoreWorld.of(level) && world == ShoreWorld.TWAIN && level.getDifficulty() != Difficulty.PEACEFUL && random.nextInt(LETS_GO) == 0
			&& round.stream().noneMatch(b -> b instanceof ShoreHunter.Underling)) {
			letsGo(level, player);
		}
		for (int tries = 0; tries < TRIES; tries++) {
			Folk folk = pick(random, LIVES.get(world));
			boolean hunts = folk.kind.hostile;
			if (hunts ? hunters >= HUNTERS || level.getDifficulty() == Difficulty.PEACEFUL : grazers >= GRAZERS) {
				continue;
			}
			if (round.stream().filter(b -> b.kind() == folk.kind).count() >= folk.atOnce) {
				continue;
			}
			double turn = random.nextDouble() * Math.PI * 2.0, off = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
			int x = (int) Math.floor(player.getX() + Math.cos(turn) * off), z = (int) Math.floor(player.getZ() + Math.sin(turn) * off);
			int many = folk.least + random.nextInt(folk.most - folk.least + 1), came = 0;
			for (int i = 0; i < many; i++) {
				int px = x + (i == 0 ? 0 : random.nextInt(9) - 4), pz = z + (i == 0 ? 0 : random.nextInt(9) - 4);
				BlockPos at = place(level, folk.kind, player, px, pz);
				ShoreBeast beast = at == null ? null : make(level, folk.kind, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, player);
				if (beast == null) {
					if (i == 0) {
						break;
					}
					continue;
				}
				if (beast instanceof ShoreDrifter.Skimmer skimmer && i == 0 && random.nextInt(3) == 0) {
					skimmer.big();
				}
				if (beast instanceof ShoreHunter.Gorgetick tick) {
					tick.sleeps();
				}
				if (folk.kind != ShoreKind.RAFTBACK && !level.noCollision(beast)) {
					continue;
				}
				level.addFreshEntity(beast);
				came++;
			}
			if (came > 0) {
				return;
			}
		}
	}

	private static Folk pick(RandomSource random, List<Folk> from) {
		int all = 0;
		for (Folk folk : from) {
			all += folk.weight;
		}
		int roll = random.nextInt(all);
		for (Folk folk : from) {
			roll -= folk.weight;
			if (roll < 0) {
				return folk;
			}
		}
		return from.get(0);
	}

	/** Where one of {@code kind} could be at that column, or null. */
	private static @Nullable BlockPos place(ServerLevel level, ShoreKind kind, ServerPlayer player, int x, int z) {
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return null;
		}
		ShoreWorld world = ShoreWorld.of(level);
		if (world == null) {
			return piece(level, kind, x, z);
		}
		ShoreCamp camp = ShoreCamp.of(world);
		if (camp != null && kind != ShoreKind.GAPWING && Math.hypot(x - camp.x, z - camp.z) < ShoreCamp.REACH + 14) {
			return null;
		}
		if (world == ShoreWorld.LONGBONE && com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig.off(x, z) < com.jaymospowers.power.zfighter.farshore.wakes.LongboneDig.REACH + 14) {
			return null;
		}
		switch (kind) {
			case DUSKSTRIDER, SUNBACK, PALEHOUND -> {
				double day = ShoreWorld.day(x);
				if (ShoreTown.in(x, z, 12) || (kind == ShoreKind.DUSKSTRIDER ? day < 0.36 || day > 0.66 : kind == ShoreKind.SUNBACK ? day < 0.68 : day > 0.34)) {
					return null;
				}
			}
			case RAFTBACK -> {
				return ShoreLand.of(world, level.getSeed()).open(x, z, 14) ? new BlockPos(x, ShoreLand.SEA - 1, z) : null;
			}
			case SKIMMER -> {
				return ShoreLand.of(world, level.getSeed()).open(x, z, 5) ? new BlockPos(x, ShoreLand.SEA - 3, z) : null;
			}
			case LAMPJAW -> {
				int bed = ShoreLand.of(world, level.getSeed()).ground(x, z);
				int y = Math.clamp(player.getBlockY() - 6 + level.getRandom().nextInt(12), bed + 3, ShoreLand.SEA - 18);
				return y > bed + 2 && player.isInWater() ? new BlockPos(x, y, z) : null;
			}
			case GAPWING -> {
				return new BlockPos(x, ShoreWorld.MIDDLE - 10, z);
			}
			default -> {
			}
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		boolean within = world == ShoreWorld.WORKS || player.getBlockY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - UNDER;
		return within ? floor(level, x, player.getBlockY(), z) : stands(level, new BlockPos(x, top, z)) ? new BlockPos(x, top, z) : null;
	}

	/** The same on a piece of that world on the joined land: what walks, on the ground; the shoals in what's left of their sea; the rest didn't live through it. */
	private static @Nullable BlockPos piece(ServerLevel level, ShoreKind kind, int x, int z) {
		if (kind == ShoreKind.RAFTBACK || kind == ShoreKind.LAMPJAW || kind == ShoreKind.GAPWING || !PangaeaRules.shore(level, x, z, kind.world)) {
			return null;
		}
		BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
		if (kind == ShoreKind.SKIMMER) {
			BlockPos under = top.below(3);
			return level.getFluidState(under).isEmpty() || level.getFluidState(under.below(3)).isEmpty() ? null : under;
		}
		return stands(level, top) ? top : null;
	}

	/** A floor with room over it near that height, or null. */
	private static @Nullable BlockPos floor(ServerLevel level, int x, int y, int z) {
		for (int off = 0; off <= 12; off++) {
			for (int way = -1; way <= 1; way += 2) {
				BlockPos at = new BlockPos(x, y + off * way, z);
				if (stands(level, at)) {
					return at;
				}
			}
		}
		return null;
	}

	private static boolean stands(ServerLevel level, BlockPos at) {
		return level.getBlockState(at.below()).isFaceSturdy(level, at.below(), net.minecraft.core.Direction.UP) && level.getBlockState(at).getCollisionShape(level, at).isEmpty()
			&& level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty() && level.getFluidState(at).isEmpty();
	}

	/** Twain: one of those with too many hands, on the land right over {@code player}, about to let go. */
	private static void letsGo(ServerLevel level, ServerPlayer player) {
		int high = ShoreLand.of(ShoreWorld.TWAIN, level.getSeed()).overhead(player.getBlockX(), player.getBlockZ());
		if (high < 0 || !level.canSeeSky(player.blockPosition()) && level.getHeight(Heightmap.Types.MOTION_BLOCKING, player.getBlockX(), player.getBlockZ()) < high) {
			return;
		}
		ShoreBeast beast = make(level, ShoreKind.UNDERLING, player.getX() + level.getRandom().nextInt(5) - 2, high - 1.2, player.getZ() + level.getRandom().nextInt(5) - 2, player);
		if (beast instanceof ShoreHunter.Underling underling) {
			underling.hang();
			level.addFreshEntity(underling);
		}
	}

	/** Longbone: somebody's digging in it. */
	private static void dug(ServerLevel level, ServerPlayer player, BlockPos at) {
		int left = DIGGING.getOrDefault(player.getUUID(), DUG + level.getRandom().nextInt(DUG)) - 1;
		if (left > 0) {
			DIGGING.put(player.getUUID(), left);
			return;
		}
		DIGGING.remove(player.getUUID());
		if (level.getDifficulty() == Difficulty.PEACEFUL
			|| level.getEntitiesOfClass(ShoreHunter.Whitecell.class, new AABB(at).inflate(40.0)).size() >= WHITES) {
			return;
		}
		RandomSource random = level.getRandom();
		List<BlockPos> spots = new ArrayList<>();
		for (int tries = 0; tries < 24 && spots.size() < WHITE + random.nextInt(2); tries++) {
			double turn = random.nextDouble() * Math.PI * 2.0, off = 5.0 + random.nextDouble() * 9.0;
			int x = (int) Math.floor(at.getX() + Math.cos(turn) * off), z = (int) Math.floor(at.getZ() + Math.sin(turn) * off);
			BlockPos spot = level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null ? null : floor(level, x, at.getY(), z);
			if (spot != null) {
				spots.add(spot);
			}
		}
		for (BlockPos spot : spots) {
			ShoreBeast cell = make(level, ShoreKind.WHITECELL, spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, player);
			if (cell != null && level.noCollision(cell)) {
				level.addFreshEntity(cell);
				cell.setTarget(player);
			}
		}
		if (!spots.isEmpty()) {
			level.playSound(null, at, net.minecraft.sounds.SoundEvents.SLIME_SQUISH, net.minecraft.sounds.SoundSource.HOSTILE, 1.6F, 0.5F);
		}
	}
}
