package com.jaymospowers.core.wet;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.mixin.LightningBoltAccess;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PathBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Where rain puddles lie. The map of where they gather and the rule for flat ground are Puddles &amp; Floods' (MIT, pigcart;
 * {@code licenses/puddles-floods}); there each player's own game laid them by chance. Here the water {@link #height} rises
 * while it rains and sinks after, the server tells everyone ({@link Height}), and a puddle lies wherever the map is lower
 * than that. So every client draws the same ones, and the server knows them ({@link #at}) without a single block set:
 * <ul>
 * <li>guards hear feet splash through them (Kingdoms' {@code Footsteps}, by reflection);</li>
 * <li>lightning that strikes a puddle, or anyone standing in one, runs through it to whoever else is
 * ({@link #conduct}).</li>
 * </ul>
 * Rain gathers on open ground and under leaves (they drip), on whole blocks and dirt paths; not on sand or farmland (it
 * soaks in) and not where it would run off an edge.
 */
public final class Puddles {
	/** The water's full height in rain and in a thunderstorm, of 255 (the map's darkest 23% and 51%). */
	static final float RAIN_LEVEL = 90.0F, STORM_LEVEL = 130.0F;
	/** How often the water is moved (ticks), and how far it rises and sinks each time: a storm fills in 4 minutes, rain dries in 5. */
	static final int CHECK = 20;
	static final float RISE = 0.55F, SINK = 0.3F;
	/** Clients are told once it has moved this far (each time costs them a redraw of the ground near them). */
	static final int STEP = 8;
	/** Lightning runs this far through a puddle (blocks from where it went in, and puddles in all), at this share of its harm. */
	static final int REACH = 10, MOST = 128;
	static final float SHARE = 0.5F;
	/** A bolt's own harm, the sparks it shows on the water at most. */
	static final float BOLT = 5.0F;
	static final int SPARKS = 24;

	/** {@link #floor}: nothing water can lie on, a dirt path, a whole block (sixteenths). */
	public static final int NONE = 0, PATH = 15, WHOLE = 16;

	private static final ResourceKey<DamageType> SPELL_LIGHTNING = ResourceKey.create(Registries.DAMAGE_TYPE,
		Identifier.fromNamespaceAndPath("spell_power", "lightning"));

	/** Water, drawn as the biome's; and blood or a potion, in a colour of its own. */
	public static PuddleBlock WATER, TINTED;

	private static int mapWide = 1, mapDeep = 1;
	/** Where puddles gather first (0) and last (255). */
	private static int[] map = {255};

	private static final class Water {
		float height;
		/** What clients were told, and the server goes by. */
		int told;
	}

	private static final Map<ServerLevel, Water> LEVELS = new WeakHashMap<>();
	private static final Map<ServerPlayer, Height> TOLD = new WeakHashMap<>();
	private static final List<LightningBolt> STRUCK = new ArrayList<>();
	/** Set while lightning runs through a puddle, so it doesn't run on from each body it reaches. */
	private static boolean running;

	private Puddles() {
	}

	/** The server's word on how high the rain water stands here (0: none, to 255). {@code world}: tells one level's from the next. */
	public record Height(int height, int world) implements CustomPacketPayload {
		public static final Type<Height> TYPE = new Type<>(JaymosPowers.id("puddle_height"));
		public static final StreamCodec<ByteBuf, Height> CODEC = StreamCodec.of((buf, h) -> {
			buf.writeByte(h.height);
			buf.writeInt(h.world);
		}, buf -> new Height(buf.readUnsignedByte(), buf.readInt()));

		@Override
		public Type<Height> type() {
			return TYPE;
		}
	}

	public static void init() {
		readMap();
		WATER = register("puddle");
		TINTED = register("tinted_puddle");
		PayloadTypeRegistry.clientboundPlay().register(Height.TYPE, Height.CODEC);
		ServerTickEvents.END_SERVER_TICK.register(Puddles::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LightningBolt bolt) {
				STRUCK.add(bolt);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LEVELS.clear();
			TOLD.clear();
			STRUCK.clear();
		});
	}

	private static PuddleBlock register(String name) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(name));
		Function<BlockBehaviour.Properties, PuddleBlock> make = PuddleBlock::new;
		return Registry.register(BuiltInRegistries.BLOCK, key, make.apply(BlockBehaviour.Properties.of().setId(key).replaceable().noCollision()
			.instabreak().noLootTable().noOcclusion().pushReaction(PushReaction.POPPED)));
	}

	private static void readMap() {
		try (InputStream in = Puddles.class.getResourceAsStream("/jaymospowers/puddle_map.png")) {
			BufferedImage image = in == null ? null : ImageIO.read(in);
			if (image == null) {
				JaymosPowers.LOGGER.warn("No map of where puddles gather: there won't be any");
				return;
			}
			int wide = image.getWidth(), deep = image.getHeight();
			int[] read = new int[wide * deep];
			for (int z = 0; z < deep; z++) {
				for (int x = 0; x < wide; x++) {
					read[z * wide + x] = image.getRaster().getSample(x, z, 0);
				}
			}
			mapWide = wide;
			mapDeep = deep;
			map = read;
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't read the map of where puddles gather: there won't be any", e);
		}
	}

	// ---- the rule, the same on both sides ----

	/** Whether water standing {@code height} high reaches this column. */
	public static boolean gathers(int x, int z, int height) {
		return map[Math.floorMod(z, mapDeep) * mapWide + Math.floorMod(x, mapWide)] < height;
	}

	/** What water lies on at the top of the block at {@code pos}: {@link #WHOLE}, {@link #PATH} or {@link #NONE}. */
	public static int floor(BlockGetter level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (state.isAir()) {
			return NONE;
		}
		if (state.getBlock() instanceof PathBlock) {
			return PATH;
		}
		return !state.is(BlockTags.LEAVES) && state.isFaceSturdy(level, pos, Direction.UP) ? WHOLE : NONE;
	}

	/** Whether water would stay lying at {@code pos}: a floor under it, and none of the four sides lower. */
	public static boolean flat(BlockGetter level, BlockPos pos) {
		int floor = floor(level, pos.below());
		if (floor == NONE) {
			return false;
		}
		BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
		for (Direction side : Direction.Plane.HORIZONTAL) {
			beside.setWithOffset(pos, side);
			if (level.getBlockState(beside).isSolidRender()) {
				continue;
			}
			beside.move(Direction.DOWN);
			if (floor(level, beside) < floor && !level.getFluidState(beside).is(FluidTags.WATER)) {
				return false;
			}
		}
		return true;
	}

	/** Whether rain (not snow) comes down on the ground at {@code pos}, straight or off the leaves over it. */
	public static boolean rainsOn(Level level, BlockPos pos) {
		if (level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, pos.getX(), pos.getZ()) != pos.getY()) {
			return false;
		}
		BlockPos sky = pos.atY(Math.max(pos.getY(), level.getHeight(Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ())));
		return level.getBiome(sky).value().getPrecipitationAt(sky, level.getSeaLevel()) == Biome.Precipitation.RAIN;
	}

	/** Whether rain water {@code height} high lies at {@code pos}, whatever stands there now. */
	public static boolean lies(Level level, BlockPos pos, int height) {
		if (height <= 0 || !gathers(pos.getX(), pos.getZ(), height)) {
			return false;
		}
		BlockState floor = level.getBlockState(pos.below());
		return !floor.is(BlockTags.SAND) && !floor.is(Blocks.FARMLAND) && rainsOn(level, pos) && flat(level, pos);
	}

	/** The block whoever stands at this height has their feet in (on a dirt path they stand a little inside the path's own). */
	public static BlockPos feet(LivingEntity body) {
		return BlockPos.containing(body.getX(), body.getY() + 0.1, body.getZ());
	}

	// ---- the server ----

	/** How high the rain water stands in {@code level}, as its players were told. */
	public static int height(ServerLevel level) {
		Water water = LEVELS.get(level);
		return water == null ? 0 : water.told;
	}

	/** Sets how high the rain water stands (the game tests; it rises and sinks from there as ever). */
	public static void setHeight(ServerLevel level, int height) {
		Water water = LEVELS.computeIfAbsent(level, l -> new Water());
		water.height = height;
		water.told = height;
	}

	/** Whether a rain puddle lies at {@code pos}. For Jaymo's Kingdoms too (by reflection). */
	public static boolean at(ServerLevel level, BlockPos pos) {
		int height = height(level);
		return height > 0 && gathers(pos.getX(), pos.getZ(), height) && level.hasChunkAt(pos) && level.getBlockState(pos).isAir()
			&& lies(level, pos, height);
	}

	/** Whether {@code body} stands in a rain puddle. For Jaymo's Kingdoms too (by reflection). */
	public static boolean standsIn(LivingEntity body) {
		return body.onGround() && body.level() instanceof ServerLevel level && at(level, feet(body));
	}

	private static void tick(MinecraftServer server) {
		if (!STRUCK.isEmpty()) {
			List<LightningBolt> bolts = List.copyOf(STRUCK);
			STRUCK.clear();
			for (LightningBolt bolt : bolts) {
				// (asked now: a bolt only for show is often told so just after it's let into the world)
				if (bolt.level() instanceof ServerLevel level && !((LightningBoltAccess) bolt).jaymospowers$isVisualOnly()) {
					run(level, bolt.blockPosition(), level.damageSources().lightningBolt(), BOLT * SHARE, null);
				}
			}
		}
		if (server.getTickCount() % CHECK != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.players().isEmpty() && !LEVELS.containsKey(level)) {
				continue;
			}
			Water water = LEVELS.computeIfAbsent(level, l -> new Water());
			float full = !level.isRaining() ? 0.0F : level.isThundering() ? STORM_LEVEL : RAIN_LEVEL;
			water.height = water.height < full ? Math.min(full, water.height + RISE) : Math.max(full, water.height - SINK);
			int now = Math.round(water.height);
			if (Math.abs(now - water.told) >= STEP || now != water.told && water.height == full) {
				water.told = now;
			}
			Height height = new Height(water.told, level.dimension().identifier().hashCode());
			for (ServerPlayer player : level.players()) {
				if (!height.equals(TOLD.get(player)) && ServerPlayNetworking.canSend(player, Height.TYPE)) {
					TOLD.put(player, height);
					ServerPlayNetworking.send(player, height);
				}
			}
		}
	}

	/** From {@link Wet#incoming}: lightning hurt {@code struck}. Standing in a puddle, it runs on through the water. */
	static void conduct(ServerLevel level, LivingEntity struck, DamageSource source, float damage) {
		if (!running && height(level) > 0 && (source.is(DamageTypeTags.IS_LIGHTNING) || source.is(SPELL_LIGHTNING)) && standsIn(struck)) {
			run(level, feet(struck), source, damage * SHARE, struck);
		}
	}

	/** Lightning goes into the puddle at {@code from}, if there is one: everyone standing in it but {@code struck} is hurt. Returns how many were. */
	public static int run(ServerLevel level, BlockPos from, DamageSource source, float damage, @Nullable LivingEntity struck) {
		LongSet water = joined(level, from);
		if (water.isEmpty()) {
			return 0;
		}
		int sparks = 0;
		for (long cell : water) {
			if (sparks++ >= SPARKS) {
				break;
			}
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, BlockPos.getX(cell) + 0.5, BlockPos.getY(cell) + 0.1, BlockPos.getZ(cell) + 0.5,
				2, 0.3, 0.02, 0.3, 0.05);
		}
		int hurt = 0;
		running = true;
		try {
			for (LivingEntity body : level.getEntitiesOfClass(LivingEntity.class, new AABB(from).inflate(REACH + 1.0, 1.5, REACH + 1.0),
				e -> e != struck && e.isAlive() && e.onGround() && water.contains(feet(e).asLong()))) {
				if (body.hurtServer(level, source, damage)) {
					hurt++;
				}
			}
		} finally {
			running = false;
		}
		return hurt;
	}

	/** The puddle at {@code from} and every one joined to it, within {@link #REACH} (empty: none there). */
	static LongSet joined(ServerLevel level, BlockPos from) {
		LongOpenHashSet water = new LongOpenHashSet();
		if (!at(level, from)) {
			return water;
		}
		LongArrayFIFOQueue next = new LongArrayFIFOQueue();
		water.add(from.asLong());
		next.enqueue(from.asLong());
		BlockPos.MutableBlockPos beside = new BlockPos.MutableBlockPos();
		while (!next.isEmpty() && water.size() < MOST) {
			BlockPos cell = BlockPos.of(next.dequeueLong());
			for (Direction side : Direction.Plane.HORIZONTAL) {
				beside.setWithOffset(cell, side);
				if (Math.abs(beside.getX() - from.getX()) <= REACH && Math.abs(beside.getZ() - from.getZ()) <= REACH
					&& !water.contains(beside.asLong()) && at(level, beside)) {
					water.add(beside.asLong());
					next.enqueue(beside.asLong());
				}
			}
		}
		return water;
	}
}
