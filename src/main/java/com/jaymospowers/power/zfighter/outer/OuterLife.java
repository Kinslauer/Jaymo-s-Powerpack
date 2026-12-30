package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.SpaceFlight;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Where the ten {@link OuterBeast}s come from: every {@link #EVERY} ticks the land (or the dark) round each player out there is looked over,
 * and something that belongs there may come, up to {@link #HUNTERS} that hunt and {@link #OTHERS} that don't. Nothing that hunts comes near a
 * town, nor in peaceful. Only on what's already loaded; they're gone again once nobody's by, as any wild thing is.
 */
public final class OuterLife {
	// ---- tuning ----
	private static final int EVERY = 40, TRIES = 3, HUNTERS = 6, OTHERS = 8;
	private static final double ROUND = 90.0, NEAREST = 28.0, FARTHEST = 60.0;
	/** Nothing that hunts comes this near a town's middle (blocks). */
	private static final double TOWN = 90.0;
	/** Under the ground by this much, somebody's in the caves, and what comes is found a floor there. */
	private static final int UNDER = 10;
	/** Out in the dark: one look in this many finds something by, how far off, how fast is too fast to meet anything (blocks a tick), and how far off any world. */
	private static final int LONELY = 14;
	private static final double DARK_NEAR = 45.0, DARK_FAR = 85.0, TOO_FAST = 2.0, CLEAR = 60.0;
	/** This near a wreck (blocks) the leeches come to whoever does, this many at the most. */
	private static final double WRECK = 60.0;
	private static final int LEECHES = 5;

	/** One of what lives somewhere: how likely, how many come together, and how many are about at once. */
	private record Folk(OuterBeast.Kind kind, int weight, int least, int most, int atOnce) {
	}

	private static final Map<OuterKind, List<Folk>> LIVES = new EnumMap<>(OuterKind.class);
	public static final Map<OuterBeast.Kind, Item> EGGS = new EnumMap<>(OuterBeast.Kind.class);

	private OuterLife() {
	}

	static void init() {
		for (OuterBeast.Kind kind : OuterBeast.Kind.values()) {
			type(kind);
		}
		Folk moth = new Folk(OuterBeast.Kind.LANTERN_MOTH, 4, 2, 4, 5), horn = new Folk(OuterBeast.Kind.MIREHORN, 4, 2, 3, 4), maw = new Folk(OuterBeast.Kind.DUSTMAW, 3, 1, 1, 2),
			stalker = new Folk(OuterBeast.Kind.RIME_STALKER, 3, 1, 1, 2), shard = new Folk(OuterBeast.Kind.SHARD_SKITTERER, 5, 2, 3, 5);
		lives(OuterKind.ICE, stalker);
		lives(OuterKind.GLASS, stalker, shard);
		lives(OuterKind.DESERT, maw);
		lives(OuterKind.MESA, maw);
		lives(OuterKind.VOLCANIC, maw);
		lives(OuterKind.SHARD, shard);
		lives(OuterKind.FUNGAL, moth, shard);
		lives(OuterKind.JUNGLE, moth, horn);
		lives(OuterKind.MARSH, moth, horn);
		lives(OuterKind.GROVE, moth, horn);
		lives(OuterKind.BLOSSOM, moth, horn);
		lives(OuterKind.HONEY, moth);
		lives(OuterKind.PRAIRIE, horn);
		// (it won't have anything on it that hunts)
		lives(OuterKind.LIVING, moth, horn);
		lives(OuterKind.SLIME, horn);
		lives(OuterKind.CORAL, new Folk(OuterBeast.Kind.VOID_RAY, 1, 1, 2, 2));
		lives(OuterKind.GIANT, new Folk(OuterBeast.Kind.VAPOR_HOUND, 4, 3, 4, 5), new Folk(OuterBeast.Kind.CLOUDBACK, 2, 1, 2, 2), new Folk(OuterBeast.Kind.VOID_RAY, 1, 1, 1, 1));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.SPAWN_EGGS).register(output -> EGGS.values().forEach(output::accept));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % EVERY != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!player.isAlive() || player.isSpectator()) {
					continue;
				}
				OuterWorld world = OuterWorld.of(player);
				if (world != null) {
					comes(player.level(), player, world);
				} else if (player.level().dimension() == SpaceFlight.DEEP_SPACE) {
					dark(player.level(), player);
				}
			}
		});
	}

	private static void lives(OuterKind kind, Folk... folk) {
		LIVES.put(kind, List.of(folk));
	}

	private static void type(OuterBeast.Kind kind) {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id(kind.key));
		EntityType.Builder<OuterBeast> builder = EntityType.Builder.<OuterBeast>of((type, level) -> new OuterBeast(kind, type, level), kind.hunts ? MobCategory.MONSTER : MobCategory.CREATURE)
			.sized(kind.wide, kind.high).clientTrackingRange(kind.wide > 2.0F ? 12 : 8);
		if (kind.hunts) {
			builder = builder.notInPeaceful();
		}
		if (kind == OuterBeast.Kind.VOID_RAY) {
			builder = builder.passengerAttachments(1.0F, 1.0F);
		}
		EntityType<OuterBeast> type = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, builder.build(key));
		FabricDefaultAttributeRegistry.register(type, OuterBeast.attributes(kind));
		kind.type = type;
		ResourceKey<Item> egg = ResourceKey.create(Registries.ITEM, JaymosPowers.id(kind.key + "_spawn_egg"));
		EGGS.put(kind, Registry.register(BuiltInRegistries.ITEM, egg, new SpawnEggItem(new Item.Properties().setId(egg).spawnEgg(type))));
	}

	/** What may come to live on worlds of {@code kind}. */
	static List<OuterBeast.Kind> on(OuterKind kind) {
		return LIVES.getOrDefault(kind, List.of()).stream().map(Folk::kind).toList();
	}

	/** One of {@code kind} at {@code at}, as strong as {@code player} makes it, put in the world if there's room for it; null if not. */
	static @Nullable OuterBeast put(ServerLevel level, OuterBeast.Kind kind, Vec3 at, ServerPlayer player) {
		OuterBeast beast = kind.type().create(level, EntitySpawnReason.NATURAL);
		if (beast == null) {
			return null;
		}
		beast.snapTo(at.x, at.y, at.z, level.getRandom().nextFloat() * 360.0F, 0.0F);
		beast.yBodyRot = beast.yHeadRot = beast.getYRot();
		beast.grow(player);
		if (!level.noCollision(beast)) {
			return null;
		}
		level.addFreshEntity(beast);
		return beast;
	}

	private static void comes(ServerLevel level, ServerPlayer player, OuterWorld world) {
		RandomSource random = level.getRandom();
		List<Folk> lives = LIVES.getOrDefault(world.kind, List.of());
		List<OuterBeast> round = level.getEntitiesOfClass(OuterBeast.class, new AABB(player.blockPosition()).inflate(ROUND, 120.0, ROUND));
		long hunters = round.stream().filter(b -> b.kind().hunts).count(), others = round.size() - hunters;
		OuterTowns towns = OuterLand.of(world, level.getSeed()).towns();
		for (int tries = 0; tries < TRIES && !lives.isEmpty(); tries++) {
			Folk folk = pick(random, lives);
			if (folk.kind.hunts ? hunters >= HUNTERS || level.getDifficulty() == Difficulty.PEACEFUL : others >= OTHERS) {
				continue;
			}
			if (round.stream().filter(b -> b.kind() == folk.kind).count() >= folk.atOnce) {
				continue;
			}
			double turn = random.nextDouble() * Math.PI * 2.0, off = NEAREST + random.nextDouble() * (FARTHEST - NEAREST);
			int x = (int) Math.floor(player.getX() + Math.cos(turn) * off), z = (int) Math.floor(player.getZ() + Math.sin(turn) * off);
			if (folk.kind.hunts && towns != null) {
				OuterTowns.Town town = towns.near(x, z);
				if (town != null && town.off(x, z) < TOWN) {
					continue;
				}
			}
			int came = 0;
			for (int i = 0, many = folk.least + random.nextInt(folk.most - folk.least + 1); i < many; i++) {
				Vec3 at = place(level, folk.kind, world, player, x + (i == 0 ? 0 : random.nextInt(9) - 4), z + (i == 0 ? 0 : random.nextInt(9) - 4));
				came += at != null && put(level, folk.kind, at, player) != null ? 1 : 0;
			}
			if (came > 0) {
				return;
			}
		}
	}

	private static Folk pick(RandomSource random, List<Folk> from) {
		int roll = random.nextInt(from.stream().mapToInt(Folk::weight).sum());
		for (Folk folk : from) {
			roll -= folk.weight;
			if (roll < 0) {
				return folk;
			}
		}
		return from.get(0);
	}

	/** Where one of {@code kind} could be at that column, or null. */
	private static @Nullable Vec3 place(ServerLevel level, OuterBeast.Kind kind, OuterWorld world, ServerPlayer player, int x, int z) {
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) == null) {
			return null;
		}
		if (kind.flies && world.kind == OuterKind.GIANT) {
			return new Vec3(x + 0.5, player.getY() + level.getRandom().nextInt(24) - 6, z + 0.5);
		}
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
		if (kind == OuterBeast.Kind.VOID_RAY) {
			return new Vec3(x + 0.5, top + 16.0, z + 0.5);
		}
		boolean within = player.getBlockY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, player.getBlockX(), player.getBlockZ()) - UNDER;
		BlockPos at = within ? floor(level, x, player.getBlockY(), z) : new BlockPos(x, top, z);
		return at == null || !stands(level, at) ? null : Vec3.atBottomCenterOf(at).add(0.0, kind.flies ? 0.6 : 0.0, 0.0);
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
		return level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP) && level.getBlockState(at).getCollisionShape(level, at).isEmpty()
			&& level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty() && level.getFluidState(at).isEmpty();
	}

	// ---------------------------------------------------------------- out in the dark

	private static void dark(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		List<OuterBeast> round = level.getEntitiesOfClass(OuterBeast.class, player.getBoundingBox().inflate(DARK_FAR + 40.0));
		if (level.getDifficulty() != Difficulty.PEACEFUL && player.getVehicle() == null) {
			for (OuterTrouble one : OuterTrouble.all()) {
				if (one.what() == OuterTrouble.What.WRECK && one.at().distanceTo(player.position()) < WRECK) {
					if (round.stream().filter(b -> b.kind() == OuterBeast.Kind.HULL_LEECH).count() < LEECHES) {
						put(level, OuterBeast.Kind.HULL_LEECH, near(random, one.at(), 14.0, 26.0), player);
					}
					return;
				}
			}
		}
		if (!round.isEmpty() || random.nextInt(LONELY) != 0 || player.getRootVehicle().getDeltaMovement().length() > TOO_FAST) {
			return;
		}
		Vec3 at = near(random, player.position(), DARK_NEAR, DARK_FAR);
		if (level.getChunkSource().getChunkNow((int) Math.floor(at.x) >> 4, (int) Math.floor(at.z) >> 4) == null || !clear(at)) {
			return;
		}
		int roll = random.nextInt(10);
		if (roll < 6) {
			for (int i = 0, many = 1 + random.nextInt(3); i < many; i++) {
				put(level, OuterBeast.Kind.VOID_RAY, at.add(i * 9.0, i * 3.0, i * 7.0), player);
			}
		} else if (roll < 9 || level.getDifficulty() == Difficulty.PEACEFUL) {
			put(level, OuterBeast.Kind.NEBULA_STRIDER, at, player);
		} else {
			for (int i = 0; i < 3; i++) {
				put(level, OuterBeast.Kind.HULL_LEECH, at.add(i * 2.0, i, 0.0), player);
			}
		}
	}

	private static Vec3 near(RandomSource random, Vec3 middle, double least, double most) {
		double turn = random.nextDouble() * Math.PI * 2.0, off = least + random.nextDouble() * (most - least);
		return middle.add(Math.cos(turn) * off, (random.nextDouble() - 0.5) * off * 0.5, Math.sin(turn) * off);
	}

	/** Whether {@code at} is well away from every world. */
	private static boolean clear(Vec3 at) {
		List<Integer> all = new ArrayList<>();
		for (int i = -1; i <= 9; i++) {
			all.add(i);
		}
		for (OuterWorld world : OuterWorld.values()) {
			all.add(world.course());
		}
		for (int world : all) {
			Vec3 centre = SpaceFlight.centre(world);
			if (centre != null && centre.distanceTo(at) < SpaceFlight.size(world) + CLEAR) {
				return false;
			}
		}
		return true;
	}
}
