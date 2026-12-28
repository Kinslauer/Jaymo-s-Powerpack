package com.jaymospowers.power.chrono.future;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.ButterfingersCompat;
import com.jaymospowers.compat.ButterfingersFuture;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.breath.Breath;
import com.jaymospowers.tinkering.TinkerMaterial;
import com.jaymospowers.tinkering.ToolStats;
import com.jaymospowers.tinkering.ToolType;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.animal.rabbit.Rabbit;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Maw's holdouts (Z Fighter's beat sheet, Y4; Andy, 2026-12-02: "the Maw should be inhabited (check Lore): future humans
 * with mechs fighting androids and zombies, not all future tech, maybe one prototype walker"; the Lore's "The Maw's
 * holdouts"; his picks, 2026-12-09). Some of Mosslorn's holdouts followed the androids back down the years to the Maw's last
 * days, came out under the broken world and stayed. They are the future's survivors ({@link FutureSurvivors}): MCA's people,
 * driven the same way, fighting the same foes.
 * <ul>
 * <li><b>Where.</b> The ground under the Maw is cut into {@link #CELL}-block squares; about half of them ({@link #CHANCE}) have a
 * walled base near a spot fixed by the square, never under the broken world ({@link #CLEAR_OF_MIDDLE}). One more, the base
 * nearest the pad, stands at {@link #WALKER_SPOT} and keeps the prototype walker ({@link MawWalker}). A base is raised once, the
 * first time a player comes within {@link #BUILD_NEAR}, and kept on its spot's chunk ({@link #BASE}).</li>
 * <li><b>The base.</b> The ruins are cleared round it and a ring wall of scrap and blackstone put up ({@link #WALL}), with a
 * gate. Inside: the scrubber (a blast furnace under a rod and bars) and its fire, a scrap shack where the stores are, two crop
 * plots in hauled-in soil under lamps, and a pen of rabbits. With Butterfingers, sentry turrets inside the wall, two Spider
 * Quads, and in about one base in three ({@link #CRADLE_SHARE}) a crewed Cradle outside it. Nothing else of the future's
 * finer kit.</li>
 * <li><b>Air.</b> The Maw has none, but their walls hold it: inside a base's wall you breathe, and air gear fills again as it
 * does by a pod ({@link #breathable}, read by {@code Breath}). Outside the wall they wear sealed helms ({@link #dress}), and
 * mended plate carriers always.</li>
 * <li><b>Their foes.</b> The Warrior-born dead come out of hives in the ruins as in Mosslorn ({@link #HIVES}, through
 * {@link FutureHives}); the androids arrive in a flash out of time, a few at a time near a player and now and then in a push
 * on a base ({@link #androids}).</li>
 * <li><b>Trust.</b> Their own ({@link #TRUST}), earned as with Mosslorn's: put down the dead or the machines near them.
 * Trusted fully in one, the other starts you halfway ({@link FutureSurvivors#earn}). A Warrior-born earns it at half the rate
 * and gets hard words. A stranger may come in out of the dust to breathe, but not into the shack.</li>
 * </ul>
 */
public final class MawHoldouts {
	/** A raised base: its yard's middle (the scrubber), its shack's middle (the stores), its gate's bearing (radians), when it
	 * last took people in, its walker's scaffold (or none), and when a lost walker stands again (0: it hasn't been lost). */
	public record Base(BlockPos yard, BlockPos shack, double gate, long refilled, Optional<BlockPos> dock, long rebuilt) {
		public static final Codec<Base> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("yard").forGetter(Base::yard),
			BlockPos.CODEC.fieldOf("shack").forGetter(Base::shack),
			Codec.DOUBLE.fieldOf("gate").forGetter(Base::gate),
			Codec.LONG.fieldOf("refilled").forGetter(Base::refilled),
			BlockPos.CODEC.optionalFieldOf("dock").forGetter(Base::dock),
			Codec.LONG.optionalFieldOf("rebuilt", 0L).forGetter(Base::rebuilt)).apply(i, Base::new));
	}

	/** On a square's spot chunk: its base once raised. */
	public static final AttachmentType<Base> BASE = AttachmentRegistry.create(JaymosPowers.id("maw_base"), builder -> builder.persistent(Base.CODEC));
	/** On a square's spot chunk: looked at, and no base could stand there. */
	public static final AttachmentType<Boolean> NONE_FIT = AttachmentRegistry.create(JaymosPowers.id("maw_base_none"),
		builder -> builder.persistent(Codec.BOOL));
	/** A player's standing with the Maw's holdouts. Kept through death. */
	public static final AttachmentType<Integer> TRUST = AttachmentRegistry.create(JaymosPowers.id("maw_holdout_trust"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	/** On the holdout who flies the walker. */
	public static final String PILOT_TAG = "jaymospowers_maw_pilot";
	/** The Kingdoms tag on a Warrior-born player. */
	static final String WARRIOR_TAG = "jaymoskingdoms_heritage_warriorborn";

	public static EntityType<MawWalker> WALKER;

	// ---- tuning ----
	/** The squares' size, how far in from their edges a spot sits, and the share with a base (blocks). */
	static final int CELL = 384, MARGIN = 64;
	static final float CHANCE = 0.5F;
	/** No base or hive this near the middle (under the broken world, its rubble and its trail). */
	static final double CLEAR_OF_MIDDLE = 140.0;
	/** The walker's base (nearest the pad, off past the trail), and how far the other bases keep from it. */
	static final BlockPos WALKER_SPOT = new BlockPos(-176, 0, 24);
	static final double WALKER_APART = 200.0;
	/** A base is raised once a player is this near its spot, with the land this far round loaded (chunks). */
	static final double BUILD_NEAR = 128.0;
	static final int LOADED_ROUND = 2;
	/** The ring wall's radius and height; the ground cleared round it (blocks), more round the walker's base. */
	static final double WALL = 9.0;
	static final int WALL_HIGH = 3, CLEARED = 13, CLEARED_WALKER = 19, CLEARED_UP = 40;
	/** The gate's half-width (degrees), the shack's middle from the yard's, the scaffold's. */
	static final double GATE = 12.0;
	static final int SHACK_OUT = 5, DOCK_OUT = 14;
	/** Air: from this far under the yard's floor to this far over it. */
	static final int AIR_DOWN = 2, AIR_UP = 10;
	/** How many live there at first, when newcomers come, how many, and how often (a day). */
	static final int PEOPLE_MIN = 4, PEOPLE_MAX = 6, FEW = 2, NEWCOMERS = 2;
	static final long REFILL = 24000L;
	/** People are counted this far round the yard; a stranger this near the shack is turned back, with a word this often. */
	static final double COUNT_RANGE = 40.0, KEEP_OUT = 3.2;
	static final int WARN_EVERY = 100;
	/** The share of bases with a crewed Cradle; a lost walker stands again after this long (ticks: two days). */
	static final float CRADLE_SHARE = 1.0F / 3.0F;
	static final long REBUILD = 48000L;
	/** A mended plate carrier: worn this far down (a share of its durability). */
	static final float WORN_MIN = 0.3F, WORN_MAX = 0.6F;
	/**
	 * The androids: one check in this many (with the hordes, every 2 s) brings a few out of time near a player (this many, while
	 * fewer than the cap are near); one in this many brings a push on a base near a player (this many, this far out, one push
	 * in so many led by an android mech).
	 */
	static final int ARRIVE_CHANCE = 60, ARRIVE_MIN = 2, ARRIVE_MAX = 4, ANDROID_CAP = 5;
	static final int PUSH_CHANCE = 150, PUSH_MIN = 4, PUSH_MAX = 6, PUSH_MECH = 3;
	static final double ANDROID_NEAR = 64.0, PUSH_FROM_MIN = 22.0, PUSH_FROM_MAX = 30.0, PUSHED_NEAR = 128.0;
	/** The dead's hives under the Maw: the share of squares with one, and how far from a base's spot. */
	static final float HIVE_CHANCE = 1.0F / 3.0F;
	static final double HIVE_CLEAR = 96.0;

	/** Where the dead's hives may be under the Maw ({@link FutureHives}). */
	static final FutureHives.Grid HIVES = new FutureHives.Grid(CELL, MARGIN, HIVE_CHANCE, 0x4D415748L, MawHoldouts::clearForHive, MawHoldouts::ready);

	private static final Map<UUID, Long> WARNED = new HashMap<>();

	private MawHoldouts() {
	}

	static void init() {
		MawCrew.init();
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("maw_walker"));
		WALKER = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<MawWalker>of(MawWalker::new, MobCategory.MISC)
			.sized(2.6F, 5.0F).eyeHeight(4.4F).clientTrackingRange(12).noLootTable().build(key));
		FabricDefaultAttributeRegistry.register(WALKER, MawWalker.createWalkerAttributes());
	}

	// ---------------------------------------------------------------- the Maw

	/** The Maw's level, or null. */
	static @Nullable ServerLevel level(MinecraftServer server) {
		return server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MAW].level());
	}

	/** {@code level} is the Maw. */
	public static boolean in(Level level) {
		return level.dimension() == ZFighterSpace.DESTS[ZFighterSpace.MAW].level();
	}

	private static double flat(double ax, double az, double bx, double bz) {
		return Mth.square(ax - bx) + Mth.square(az - bz);
	}

	// ---------------------------------------------------------------- where

	/** The spot of square ({@code cellX}, {@code cellZ}), or null if it has no base (none stands in Los Perrito: its streets are the dead's). */
	static @Nullable BlockPos anchor(ServerLevel level, int cellX, int cellZ) {
		long h = level.getSeed() ^ cellX * 0x9E3779B97F4A7C15L ^ cellZ * 0xC2B2AE3D27D4EB4FL ^ 0x4D41574241534553L;
		RandomSource random = RandomSource.create(h);
		if (random.nextFloat() >= CHANCE) {
			return null;
		}
		int x = cellX * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		int z = cellZ * CELL + MARGIN + random.nextInt(CELL - 2 * MARGIN);
		if (flat(x, z, 0, 0) < CLEAR_OF_MIDDLE * CLEAR_OF_MIDDLE || flat(x, z, WALKER_SPOT.getX(), WALKER_SPOT.getZ()) < WALKER_APART * WALKER_APART
			|| com.jaymospowers.power.zfighter.perrito.PerritoMap.covers(new ChunkPos(x >> 4, z >> 4))) {
			return null;
		}
		return new BlockPos(x, 0, z);
	}

	/** Every base spot within a square of {@code at} (its own and its neighbours'), the walker's among them if near. */
	static List<BlockPos> spotsNear(ServerLevel level, double x, double z) {
		List<BlockPos> out = new ArrayList<>(10);
		int cx = Math.floorDiv(Mth.floor(x), CELL), cz = Math.floorDiv(Mth.floor(z), CELL);
		for (int dx = -1; dx <= 1; dx++) {
			for (int dz = -1; dz <= 1; dz++) {
				BlockPos spot = anchor(level, cx + dx, cz + dz);
				if (spot != null) {
					out.add(spot);
				}
			}
		}
		if (flat(x, z, WALKER_SPOT.getX(), WALKER_SPOT.getZ()) < Mth.square(CELL * 1.5)) {
			out.add(WALKER_SPOT);
		}
		return out;
	}

	/** A hive's spot: off the middle, and clear of every base. */
	private static boolean clearForHive(ServerLevel level, BlockPos spot) {
		if (flat(spot.getX(), spot.getZ(), 0, 0) < CLEAR_OF_MIDDLE * CLEAR_OF_MIDDLE) {
			return false;
		}
		for (BlockPos base : spotsNear(level, spot.getX(), spot.getZ())) {
			if (flat(base.getX(), base.getZ(), spot.getX(), spot.getZ()) < HIVE_CLEAR * HIVE_CLEAR) {
				return false;
			}
		}
		return true;
	}

	/** The land round {@code pos} is all made and loaded. */
	static boolean ready(ServerLevel level, ChunkPos pos) {
		for (int dx = -LOADED_ROUND; dx <= LOADED_ROUND; dx++) {
			for (int dz = -LOADED_ROUND; dz <= LOADED_ROUND; dz++) {
				if (level.getChunkSource().getChunkNow(pos.x() + dx, pos.z() + dz) == null) {
					return false;
				}
			}
		}
		return true;
	}

	/** The base of the spot {@code spot}, if it's raised and its chunk is loaded. */
	static @Nullable Base base(ServerLevel level, BlockPos spot) {
		ChunkPos pos = ChunkPos.containing(spot);
		LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
		return chunk == null ? null : chunk.getAttached(BASE);
	}

	/** The raised bases near ({@code x}, {@code z}) whose chunks are loaded. */
	static List<Base> basesNear(ServerLevel level, double x, double z) {
		List<Base> out = new ArrayList<>(4);
		for (BlockPos spot : spotsNear(level, x, z)) {
			Base base = base(level, spot);
			if (base != null) {
				out.add(base);
			}
		}
		return out;
	}

	// ---------------------------------------------------------------- each check

	/** With the hordes' check (every 2 s for each player in the Maw): raises and keeps the bases near, and brings the androids. */
	static void check(ServerLevel level, ServerPlayer player) {
		for (BlockPos spot : spotsNear(level, player.getX(), player.getZ())) {
			if (flat(spot.getX() + 0.5, spot.getZ() + 0.5, player.getX(), player.getZ()) > BUILD_NEAR * BUILD_NEAR) {
				continue;
			}
			ChunkPos pos = ChunkPos.containing(spot);
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			if (chunk == null) {
				continue;
			}
			Base base = chunk.getAttached(BASE);
			if (base != null) {
				keep(level, chunk, base, player);
			} else if (!Boolean.TRUE.equals(chunk.getAttached(NONE_FIT)) && ready(level, pos)) {
				raise(level, chunk, spot, spot.equals(WALKER_SPOT));
			}
		}
		if (!player.isCreative()) {
			androids(level, player);
		}
	}

	// ---------------------------------------------------------------- air

	/** {@code player} stands inside a base's wall in the Maw, where the scrubber keeps air. */
	public static boolean breathable(Player player) {
		if (!(player.level() instanceof ServerLevel level) || !in(level)) {
			return false;
		}
		for (Base base : basesNear(level, player.getX(), player.getZ())) {
			BlockPos yard = base.yard();
			if (flat(player.getX(), player.getZ(), yard.getX() + 0.5, yard.getZ() + 0.5) < Mth.square(WALL - 0.5)
				&& player.getY() >= yard.getY() - AIR_DOWN && player.getY() <= yard.getY() + AIR_UP) {
				return true;
			}
		}
		return false;
	}

	/** (On each holdout's step in the Maw) a sealed helm on outside the wall, off again inside it. */
	static void dress(Mob man) {
		if (!man.hasHome() || Breath.SEALED_HELM == null) {
			return;
		}
		BlockPos home = man.getHomePosition();
		boolean out = flat(man.getX(), man.getZ(), home.getX() + 0.5, home.getZ() + 0.5) > Mth.square(WALL - 1.0);
		ItemStack head = man.getItemBySlot(EquipmentSlot.HEAD);
		if (out && head.isEmpty()) {
			man.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Breath.SEALED_HELM));
			man.setDropChance(EquipmentSlot.HEAD, 0.0F);
		} else if (!out && head.is(Breath.SEALED_HELM)) {
			man.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
		}
	}

	// ---------------------------------------------------------------- keeping a base

	private static void keep(ServerLevel level, LevelChunk chunk, Base base, ServerPlayer player) {
		BlockPos yard = base.yard();
		if (player.distanceToSqr(Vec3.atBottomCenterOf(yard)) > COUNT_RANGE * COUNT_RANGE) {
			return;
		}
		// (Y4) a salvager's crewmate who came down here
		MawCrew.atBase(level, yard, player);
		long now = level.getGameTime();
		List<Mob> people = FutureSurvivors.near(level, yard, COUNT_RANGE);
		if (people.size() <= FEW && now - base.refilled() >= REFILL) {
			for (int i = 0; i < NEWCOMERS; i++) {
				make(level, Vec3.atBottomCenterOf(yard).add(level.getRandom().nextInt(5) - 2, 0.0, level.getRandom().nextInt(5) - 2),
					level.getRandom().nextFloat() * 360.0F, yard);
			}
			base = new Base(yard, base.shack(), base.gate(), now, base.dock(), base.rebuilt());
			save(chunk, base);
		}
		// a lost walker stands again on its scaffold
		if (base.dock().isPresent() && base.rebuilt() > 0L && now >= base.rebuilt()) {
			walker(level, base.dock().get(), base.gate());
			save(chunk, new Base(yard, base.shack(), base.gate(), base.refilled(), base.dock(), 0L));
		}
		// a stranger in the shack is turned back (the trusted come and go); the yard is open to anyone who needs the air
		BlockPos shack = base.shack();
		if (!people.isEmpty() && !FutureSurvivors.trusted(player) && !player.isCreative() && !player.isSpectator()
			&& flat(player.getX(), player.getZ(), shack.getX() + 0.5, shack.getZ() + 0.5) < KEEP_OUT * KEEP_OUT
			&& Math.abs(player.getY() - shack.getY()) < 4.0) {
			Vec3 out = player.position().subtract(Vec3.atBottomCenterOf(shack)).multiply(1.0, 0.0, 1.0);
			out = out.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : out.normalize();
			player.setDeltaMovement(out.x * 0.9, 0.3, out.z * 0.9);
			player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player.getId(), player.getDeltaMovement()));
			if (now - WARNED.getOrDefault(player.getUUID(), -WARN_EVERY * 2L) >= WARN_EVERY) {
				WARNED.put(player.getUUID(), now);
				Mob nearest = people.get(0);
				for (Mob m : people) {
					if (m.distanceToSqr(player) < nearest.distanceToSqr(player)) {
						nearest = m;
					}
				}
				FutureSurvivors.say(level, player, nearest, warriorborn(player) ? "keep_out_warrior" : "keep_out");
			}
		}
	}

	private static void save(LevelChunk chunk, Base base) {
		chunk.setAttached(BASE, base);
		chunk.markUnsaved();
	}

	/** (From the walker's wreck) the base whose scaffold is {@code dock} starts on a new walker. */
	static void walkerLost(ServerLevel level, BlockPos dock) {
		for (BlockPos spot : spotsNear(level, dock.getX(), dock.getZ())) {
			ChunkPos pos = ChunkPos.containing(spot);
			LevelChunk chunk = level.getChunkSource().getChunkNow(pos.x(), pos.z());
			Base base = chunk == null ? null : chunk.getAttached(BASE);
			if (base != null && base.dock().isPresent() && base.dock().get().equals(dock)) {
				save(chunk, new Base(base.yard(), base.shack(), base.gate(), base.refilled(), base.dock(), level.getGameTime() + REBUILD));
				return;
			}
		}
	}

	/** {@code player} is Warrior-born (Kingdoms' heritage). */
	static boolean warriorborn(Player player) {
		return player.entityTags().contains(WARRIOR_TAG);
	}

	// ---------------------------------------------------------------- raising a base

	private static void raise(ServerLevel level, LevelChunk chunk, BlockPos spot, boolean walker) {
		int street = FutureHoldouts.street(level, spot);
		if (street <= level.getMinY() + 4) {
			// nothing under it: the void
			chunk.setAttached(NONE_FIT, true);
			chunk.markUnsaved();
			return;
		}
		RandomSource random = RandomSource.create(spot.asLong() ^ level.getSeed() ^ 0x4D4157L);
		BlockPos yard = new BlockPos(spot.getX(), street, spot.getZ());
		double gate = random.nextDouble() * Math.PI * 2.0;
		clear(level, yard, walker ? CLEARED_WALKER : CLEARED, random);
		wall(level, yard, gate, random);
		BlockPos shack = at(yard, gate + Math.PI, SHACK_OUT);
		shack(level, shack, yard, random);
		scrubber(level, yard, gate);
		for (int side = -1; side <= 1; side += 2) {
			plot(level, at(yard, gate + side * Math.PI * 0.45, 5), random);
		}
		pen(level, at(yard, gate - Math.PI * 0.8, 6), random);
		BlockPos dock = walker ? at(yard, gate + Math.PI * 0.5, DOCK_OUT) : null;
		save(chunk, new Base(yard, shack, gate, level.getGameTime(), Optional.ofNullable(dock), 0L));
		int count = PEOPLE_MIN + random.nextInt(PEOPLE_MAX - PEOPLE_MIN + 1);
		List<Mob> made = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			BlockPos at = yard.offset(random.nextInt(7) - 3, 0, random.nextInt(7) - 3);
			Mob man = make(level, Vec3.atBottomCenterOf(clearAt(level, at) ? at : at(yard, gate, 3)), random.nextFloat() * 360.0F, yard);
			if (man != null) {
				made.add(man);
			}
		}
		if (walker && !made.isEmpty()) {
			made.get(0).addTag(PILOT_TAG);
		}
		defences(level, yard, gate, made, random);
		if (dock != null) {
			scaffold(level, dock, gate);
			walker(level, dock, gate);
		}
	}

	/** The spot {@code out} blocks from {@code from} at bearing {@code angle}, at its height. */
	private static BlockPos at(BlockPos from, double angle, double out) {
		return from.offset((int)Math.round(Math.cos(angle) * out), 0, (int)Math.round(Math.sin(angle) * out));
	}

	private static boolean clearAt(ServerLevel level, BlockPos pos) {
		return FutureHoldouts.clear(level, pos) && FutureHoldouts.clear(level, pos.above());
	}

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_ALL);
	}

	/** The ruins cleared away round the yard, down to a firm floor of rubble at its height. */
	private static void clear(ServerLevel level, BlockPos yard, int radius, RandomSource random) {
		BlockState[] floor = {Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.TUFF.defaultBlockState(), Blocks.GRAVEL.defaultBlockState(),
			Blocks.BLACKSTONE.defaultBlockState()};
		int street = yard.getY();
		for (int x = -radius; x <= radius; x++) {
			for (int z = -radius; z <= radius; z++) {
				if (x * x + z * z > radius * radius) {
					continue;
				}
				int wx = yard.getX() + x, wz = yard.getZ() + z;
				int top = Math.min(level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz), street + CLEARED_UP);
				for (int y = street; y < top; y++) {
					BlockPos at = new BlockPos(wx, y, wz);
					if (!level.getBlockState(at).isAir()) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
				// a firm floor: holes and cellars filled a few deep with rubble
				for (int d = 1; d <= 6; d++) {
					BlockPos at = new BlockPos(wx, street - d, wz);
					if (level.getBlockState(at).isFaceSturdy(level, at, Direction.UP)) {
						break;
					}
					level.setBlock(at, floor[random.nextInt(floor.length)], Block.UPDATE_CLIENTS);
				}
			}
		}
	}

	/** The ring wall: scrap, blackstone and plate, three high, iron bars along its top in places; a gate toward {@code gate}. */
	private static void wall(ServerLevel level, BlockPos yard, double gate, RandomSource random) {
		BlockState[] stuff = {Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState(), Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS.defaultBlockState(),
			Blocks.COBBLED_DEEPSLATE.defaultBlockState(), Blocks.IRON_BLOCK.defaultBlockState(), Blocks.BLACKSTONE.defaultBlockState(),
			Blocks.DEEPSLATE_TILES.defaultBlockState()};
		int r = Mth.ceil(WALL) + 1;
		for (int x = -r; x <= r; x++) {
			for (int z = -r; z <= r; z++) {
				double d = Math.sqrt(x * x + z * z);
				if (Math.abs(d - WALL) >= 0.5) {
					continue;
				}
				double a = Math.atan2(z, x) - gate;
				if (Math.abs(Math.toDegrees(Math.atan2(Math.sin(a), Math.cos(a)))) < GATE) {
					continue;
				}
				for (int y = 0; y < WALL_HIGH; y++) {
					set(level, yard.offset(x, y, z), stuff[random.nextInt(stuff.length)]);
				}
				if (random.nextInt(3) == 0) {
					set(level, yard.offset(x, WALL_HIGH, z), Blocks.IRON_BARS.defaultBlockState());
				}
			}
		}
		// the gate's posts: a chain hanging from each
		for (int side = -1; side <= 1; side += 2) {
			BlockPos post = at(yard, gate + side * Math.toRadians(GATE + 4.0), WALL);
			for (int y = 0; y <= WALL_HIGH; y++) {
				set(level, post.above(y), Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
			}
			set(level, post.above(WALL_HIGH + 1), Blocks.LANTERN.defaultBlockState());
		}
	}

	/** The shack: a 5 by 5 of scrap with a door toward the yard, its stores, a bench and a lamp inside. */
	private static void shack(ServerLevel level, BlockPos middle, BlockPos yard, RandomSource random) {
		BlockState[] stuff = {Blocks.IRON_BLOCK.defaultBlockState(), Blocks.DEEPSLATE_TILES.defaultBlockState(), Blocks.COBBLED_DEEPSLATE.defaultBlockState(),
			Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState()};
		int dx = Integer.signum(yard.getX() - middle.getX()), dz = Integer.signum(yard.getZ() - middle.getZ());
		// the door: the side facing the yard most
		Direction door = Math.abs(yard.getX() - middle.getX()) >= Math.abs(yard.getZ() - middle.getZ())
			? (dx >= 0 ? Direction.EAST : Direction.WEST) : (dz >= 0 ? Direction.SOUTH : Direction.NORTH);
		BlockPos doorAt = middle.relative(door, 2);
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				boolean edge = Math.abs(x) == 2 || Math.abs(z) == 2;
				for (int y = 0; y <= 2; y++) {
					BlockPos at = middle.offset(x, y, z);
					if (edge && !(at.getX() == doorAt.getX() && at.getZ() == doorAt.getZ() && y < 2)) {
						set(level, at, stuff[random.nextInt(stuff.length)]);
					} else if (!edge) {
						set(level, at, Blocks.AIR.defaultBlockState());
					}
				}
				set(level, middle.offset(x, 3, z), Blocks.IRON_TRAPDOOR.defaultBlockState().setValue(BlockStateProperties.HALF,
					net.minecraft.world.level.block.state.properties.Half.BOTTOM));
				set(level, middle.offset(x, -1, z), Blocks.DEEPSLATE_TILES.defaultBlockState());
			}
		}
		Direction back = door.getOpposite();
		stores(level, middle.relative(back).relative(back.getClockWise()), back.getOpposite(), random);
		stores(level, middle.relative(back).relative(back.getCounterClockWise()), back.getOpposite(), random);
		set(level, middle.relative(door.getClockWise()), Blocks.CRAFTING_TABLE.defaultBlockState());
		set(level, middle.above(2), Blocks.LANTERN.defaultBlockState().setValue(BlockStateProperties.HANGING, true));
	}

	/** A chest of the base's stores. */
	private static void stores(ServerLevel level, BlockPos at, Direction facing, RandomSource random) {
		set(level, at, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing));
		if (level.getBlockEntity(at) instanceof Container chest) {
			ItemStack[] stock = {new ItemStack(Items.BAKED_POTATO, 2 + random.nextInt(5)), new ItemStack(Items.COOKED_RABBIT, 1 + random.nextInt(4)),
				new ItemStack(Items.CARROT, 3 + random.nextInt(6)), new ItemStack(Items.IRON_NUGGET, 4 + random.nextInt(10)),
				new ItemStack(Items.REDSTONE, 2 + random.nextInt(6)), new ItemStack(Items.NETHERITE_SCRAP, random.nextInt(2)),
				new ItemStack(Items.TORCH, 4 + random.nextInt(8))};
			for (ItemStack s : stock) {
				if (!s.isEmpty() && random.nextInt(3) != 0) {
					chest.setItem(random.nextInt(chest.getContainerSize()), s);
				}
			}
		}
	}

	/** The scrubber in the yard's middle (a blast furnace, bars and a rod over it, a fire beside it toward the gate). */
	private static void scrubber(ServerLevel level, BlockPos yard, double gate) {
		set(level, yard, Blocks.BLAST_FURNACE.defaultBlockState().setValue(BlockStateProperties.LIT, true)
			.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.fromYRot(Math.toDegrees(gate) - 90.0)));
		set(level, yard.above(), Blocks.IRON_BARS.defaultBlockState());
		set(level, yard.above(2), Blocks.LIGHTNING_ROD.waxed().unaffected().defaultBlockState());
		set(level, at(yard, gate, 3), Blocks.CAMPFIRE.defaultBlockState());
	}

	/** A 3 by 3 plot of hauled-in soil: water in the middle, farmland round it, crops part grown, a lamp on a post beside it. */
	private static void plot(ServerLevel level, BlockPos centre, RandomSource random) {
		CropBlock[] crops = {(CropBlock)Blocks.POTATOES, (CropBlock)Blocks.CARROTS, (CropBlock)Blocks.WHEAT, (CropBlock)Blocks.BEETROOTS};
		CropBlock crop = crops[random.nextInt(crops.length)];
		for (int x = -1; x <= 1; x++) {
			for (int z = -1; z <= 1; z++) {
				BlockPos ground = centre.offset(x, -1, z);
				if (x == 0 && z == 0) {
					set(level, ground, Blocks.WATER.defaultBlockState());
					continue;
				}
				set(level, ground.below(), Blocks.COBBLED_DEEPSLATE.defaultBlockState());
				set(level, ground, Blocks.FARMLAND.defaultBlockState());
				set(level, ground.above(), crop.getStateForAge(random.nextInt(crop.getMaxAge() + 1)));
			}
		}
		BlockPos post = centre.offset(2, 0, 0);
		if (clearAt(level, post)) {
			set(level, post, Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState());
			set(level, post.above(), Blocks.LANTERN.defaultBlockState());
		}
	}

	/** A 3 by 3 pen of fence with three rabbits in it. */
	private static void pen(ServerLevel level, BlockPos centre, RandomSource random) {
		for (int x = -2; x <= 2; x++) {
			for (int z = -2; z <= 2; z++) {
				if (Math.abs(x) == 2 || Math.abs(z) == 2) {
					set(level, centre.offset(x, 0, z), Blocks.OAK_FENCE.defaultBlockState());
				} else {
					set(level, centre.offset(x, -1, z), Blocks.COARSE_DIRT.defaultBlockState());
				}
			}
		}
		set(level, centre.offset(1, 0, 1), Blocks.HAY_BLOCK.defaultBlockState());
		for (int i = 0; i < 3; i++) {
			Rabbit rabbit = EntityTypes.RABBIT.create(level, EntitySpawnReason.EVENT);
			if (rabbit != null) {
				rabbit.snapTo(centre.getX() + 0.5 + random.nextInt(3) - 1, centre.getY(), centre.getZ() + 0.5 + random.nextInt(3) - 1,
					random.nextFloat() * 360.0F, 0.0F);
				rabbit.setPersistenceRequired();
				level.addFreshEntity(rabbit);
			}
		}
	}

	/** With Butterfingers: three sentry turrets inside the wall away from the gate, two Spider Quads, and now and then a crewed Cradle outside. */
	private static void defences(ServerLevel level, BlockPos yard, double gate, List<Mob> made, RandomSource random) {
		if (!ButterfingersFuture.LOADED || ButterfingersCompat.item("sentry_turret") == null) {
			return;
		}
		for (int i = 0; i < 3; i++) {
			double a = gate + Math.PI * (2.0 / 3.0) * (i + 0.5);
			BlockPos at = at(yard, a, WALL - 1.5);
			if (clearAt(level, at)) {
				ButterfingersCompat.place(level, "sentry_turret", at, Direction.fromYRot(Math.toDegrees(a) - 90.0));
			}
		}
		for (int i = 0; i < 2; i++) {
			BlockPos at = at(yard, gate + (i == 0 ? 0.6 : -0.6), 6);
			if (clearAt(level, at)) {
				ButterfingersCompat.spawn(level, "spider_quad", at, random.nextFloat() * 360.0F);
			}
		}
		if (random.nextFloat() < CRADLE_SHARE && !made.isEmpty()) {
			BlockPos pad = at(yard, gate - Math.PI * 0.35, WALL + 2.5);
			net.minecraft.world.entity.Entity cradle = ButterfingersCompat.spawn(level, random.nextBoolean() ? "cradle_fa" : "cradle_h", pad, random.nextFloat() * 360.0F);
			if (cradle != null) {
				cradle.addTag(FutureSurvivorMachines.HOLDOUT_TAG);
				Mob crew = made.get(made.size() - 1);
				if (!ButterfingersCompat.board(crew, cradle, at(yard, gate, WALL + 4.0), 24)) {
					crew.snapTo(Vec3.atBottomCenterOf(yard));
				}
			}
		}
	}

	/** The walker's scaffold: two frames of wall and chain either side of where it stands, a lamp on each. */
	private static void scaffold(ServerLevel level, BlockPos dock, double gate) {
		double across = gate;
		for (int side = -1; side <= 1; side += 2) {
			BlockPos foot = at(dock, across, side * 3);
			for (int y = 0; y < 6; y++) {
				set(level, foot.above(y), y % 2 == 0 ? Blocks.POLISHED_BLACKSTONE_WALL.defaultBlockState() : Blocks.IRON_BARS.defaultBlockState());
			}
			set(level, foot.above(6), Blocks.IRON_BLOCK.defaultBlockState());
			set(level, foot.above(7), Blocks.LANTERN.defaultBlockState());
		}
		for (int y = 4; y >= 2; y--) {
			BlockPos hang = at(dock, across, 2).above(y);
			if (clearAt(level, hang)) {
				set(level, hang, Blocks.IRON_CHAIN.defaultBlockState());
			}
		}
	}

	/** A walker on its scaffold. */
	private static void walker(ServerLevel level, BlockPos dock, double gate) {
		MawWalker w = WALKER.create(level, EntitySpawnReason.EVENT);
		if (w == null) {
			return;
		}
		w.snapTo(dock.getX() + 0.5, dock.getY(), dock.getZ() + 0.5, (float)Math.toDegrees(gate) - 90.0F, 0.0F);
		w.setAttached(MawWalker.DOCK, dock);
		w.setPersistenceRequired();
		level.addFreshEntity(w);
	}

	// ---------------------------------------------------------------- people

	/** A holdout of the Maw: a survivor, in a mended plate carrier, living at {@code yard}. */
	static @Nullable Mob make(ServerLevel level, Vec3 at, float yaw, BlockPos yard) {
		Mob man = FutureSurvivors.make(level, at, yaw, yard);
		if (man != null && GunGear.PLATE_CARRIER != null) {
			ItemStack carrier = new ItemStack(GunGear.PLATE_CARRIER);
			RandomSource random = level.getRandom();
			carrier.setDamageValue(Mth.floor(carrier.getMaxDamage() * (WORN_MIN + random.nextFloat() * (WORN_MAX - WORN_MIN))));
			man.setItemSlot(EquipmentSlot.CHEST, carrier);
			man.setDropChance(EquipmentSlot.CHEST, 0.0F);
		}
		return man;
	}

	// ---------------------------------------------------------------- the androids

	/** Now and then a few androids out of time near {@code player}; now and then a push on a base near them. */
	private static void androids(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		if (random.nextInt(ARRIVE_CHANCE) == 0
			&& level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(ANDROID_NEAR), m -> m.isAlive() && FutureAndroids.is(m)).size() < ANDROID_CAP) {
			BlockPos at = FutureMachines.spot(level, player, random);
			if (at != null && !insideAny(level, at)) {
				arrive(level, at, ARRIVE_MIN + random.nextInt(ARRIVE_MAX - ARRIVE_MIN + 1), false, random);
			}
		}
		if (random.nextInt(PUSH_CHANCE) == 0) {
			for (Base base : basesNear(level, player.getX(), player.getZ())) {
				if (player.distanceToSqr(Vec3.atBottomCenterOf(base.yard())) > PUSHED_NEAR * PUSHED_NEAR) {
					continue;
				}
				double out = PUSH_FROM_MIN + random.nextDouble() * (PUSH_FROM_MAX - PUSH_FROM_MIN);
				BlockPos from = at(base.yard(), random.nextDouble() * Math.PI * 2.0, out);
				if (!com.jaymospowers.core.Loaded.made(level, from)) {
					continue;
				}
				arrive(level, new BlockPos(from.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, from.getX(), from.getZ()), from.getZ()),
					PUSH_MIN + random.nextInt(PUSH_MAX - PUSH_MIN + 1), random.nextInt(PUSH_MECH) == 0, random);
				break;
			}
		}
	}

	/** {@code at} is inside a base's wall. */
	private static boolean insideAny(ServerLevel level, BlockPos at) {
		for (Base base : basesNear(level, at.getX(), at.getZ())) {
			if (flat(at.getX(), at.getZ(), base.yard().getX(), base.yard().getZ()) < Mth.square(WALL + 3.0)) {
				return true;
			}
		}
		return false;
	}

	/** {@code count} androids (and an android mech if {@code mech}) step out of a flash at {@code at}. */
	private static void arrive(ServerLevel level, BlockPos at, int count, boolean mech, RandomSource random) {
		int made = 0;
		for (int i = 0; i < count; i++) {
			FutureAndroid room = FutureMachines.ANDROID.create(level, EntitySpawnReason.EVENT);
			if (room != null && FutureMachines.place(level, room, at.offset(random.nextInt(5) - 2, 0, random.nextInt(5) - 2))
				&& FutureAndroids.make(level, room.position(), room.getYRot(), false) != null) {
				made++;
			}
		}
		if (mech) {
			FutureMech lead = FutureMachines.ANDROID_MECH.create(level, EntitySpawnReason.EVENT);
			if (lead != null && FutureMachines.place(level, lead, at)) {
				level.addFreshEntity(lead);
				made++;
			}
		}
		if (made > 0) {
			flash(level, Vec3.atBottomCenterOf(at));
		}
	}

	/** The air torn open where they come through: a burst of light and violet motes, the crack of it. */
	private static void flash(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1.0, at.z, 60, 1.2, 1.0, 1.2, 0.4);
		level.sendParticles(ParticleTypes.END_ROD, at.x, at.y + 1.0, at.z, 24, 0.8, 1.0, 0.8, 0.15);
		level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y + 1.0, at.z, 20, 1.0, 1.0, 1.0, 0.2);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 2.0F, 0.5F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_DEACTIVATE, SoundSource.HOSTILE, 1.5F, 1.6F);
	}

	// ---------------------------------------------------------------- trade

	/** The Maw holdouts' wares: what they mended, what they carried, what the Maw gives (for emeralds). */
	static void trade(ServerPlayer player, LivingEntity survivor) {
		if (!FutureSurvivors.trusted(player) || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		RandomSource random = level.getRandom();
		MerchantOffers offers = new MerchantOffers();
		if (GunGear.PLATE_CARRIER != null) {
			ItemStack carrier = new ItemStack(GunGear.PLATE_CARRIER);
			carrier.setDamageValue(Mth.floor(carrier.getMaxDamage() * WORN_MIN));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 10), Optional.empty(), carrier, 3, 0, 0.0F));
		}
		FutureGuns.Gun gun = FutureGuns.MODERN[random.nextInt(FutureGuns.MODERN.length)];
		if (GunGear.MAGAZINE != null && net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("tacz")) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 3), Optional.empty(), GunGear.magazine(gun, gun.magazine()), 8, 0, 0.0F));
		}
		if (GunGear.TRACER_ROUND != null) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 2), Optional.empty(), new ItemStack(GunGear.TRACER_ROUND, 8), 8, 0, 0.0F));
		}
		if (Breath.SEALED_HELM != null) {
			// air: a full helm
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 6), Optional.empty(), new ItemStack(Breath.SEALED_HELM), 3, 0, 0.0F));
		}
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 12), Optional.empty(), new ItemStack(Items.NETHERITE_SCRAP), 4, 0, 0.0F));
		try {
			ItemStack pick = ToolStats.build(ToolType.PICKAXE, List.of(TinkerMaterial.VOID_SHARD, TinkerMaterial.VOID_SHARD, TinkerMaterial.VOID_SHARD));
			ItemStack sword = ToolStats.build(ToolType.SWORD, List.of(TinkerMaterial.VOID_SHARD, TinkerMaterial.VOID_SHARD, TinkerMaterial.VOID_SHARD));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 24), Optional.empty(), pick, 1, 0, 0.0F));
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 24), Optional.empty(), sword, 1, 0, 0.0F));
		} catch (RuntimeException e) {
			// no tinkering tools in this pack: none of those
		}
		new FutureSurvivorMachines.Stores(offers, survivor).openTradingScreen(player, survivor.getDisplayName(), 1);
	}
}
