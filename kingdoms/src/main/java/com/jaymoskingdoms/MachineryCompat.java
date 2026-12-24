package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

/**
 * Immersive Machinery (Conczin's, ported to 26.3 in {@code ports/immersive-machinery}), Andy's picks (2026-12-23):
 * <ul>
 * <li><b>Tunnel Digger</b> (m1): a steam town machine for mines. The towns' engineers sell it and its iron drill (the
 * drill is otherwise forged at the Tinker Station, Jaymo's Powers' {@code ToolBuilds}). What it digs goes into its hold,
 * as he made it, and the roof over its tunnels may come down as under a pick ({@link #caveIn}, Powers' cave-ins).</li>
 * <li><b>Bamboo Bee</b> (m2): kept for players, and a steam town keeps one in its storehouse, carrying what comes into
 * its first chest along to the others ({@link #upkeep}).</li>
 * <li><b>Redstone Sheep</b> (m3): kept for players, and a steam town keeps a little field on its deck with one working
 * it; what it reaps goes into the town's storage when it comes home.</li>
 * <li><b>Copperfin</b> (m4): a Tideborn haven's fisherman sells it, for the drowned courts, sunken ships and wrecks.</li>
 * </ul>
 * Reached by reflection only (Kingdoms doesn't compile against it); its cave-in hook is
 * {@code mixin/machinery/TunnelCaveInMixin}.
 * <p>
 * <b>Cost</b>: every ten seconds, for each steam town with a player near, a look for its bee and sheep (two entity
 * lookups) and, once, a search for a free spot on its deck for the field. A machine lost (broken up, taken) comes back
 * after a day. {@link #MISSING} has one entry a town while a machine is unaccounted for.
 */
public final class MachineryCompat {
	public static final String MOD = "immersive_machinery";
	public static final boolean LOADED = FabricLoader.getInstance().isModLoaded(MOD);

	// ---- tuning ----
	/** Upkeep every this many ticks; a town is seen to while a player is this near its bell. */
	static final int UPKEEP_EVERY = 200;
	static final double PLAYER_NEAR = 96.0;
	/** A machine not found where it should be for this many looks is missing; a lost one comes back after this long. */
	static final int MISSING_LOOKS = 3;
	static final long REPLACE_TICKS = 24000L;
	/** The field: its half width (the crops; one more round it is kept clear), how far from the bell it is looked for. */
	static final int FIELD_HALF = 3, FIELD_MIN = 14, FIELD_MAX = 40, FIELD_STEP = 3, FIELD_ANGLES = 24;
	/** Coal kept in the sheep's boiler. */
	static final int SHEEP_COAL = 16;
	/** Prices (emeralds) and how many a stall sells before it restocks. */
	static final int DIGGER = 30, DRILL = 10, MECHANISM = 6, COPPERFIN = 30, CRAFT_USES = 1, PART_USES = 4, XP = 5;
	static final float PRICE_MULT = 0.05F;

	/** A steam town's machines: its storehouse bee, its field's sheep, the field's middle, when each was last lost. */
	record Kept(Optional<UUID> bee, Optional<UUID> sheep, Optional<BlockPos> field, long beeLost, long sheepLost) {
		static final Kept NONE = new Kept(Optional.empty(), Optional.empty(), Optional.empty(), -1L, -1L);
		static final Codec<Kept> CODEC = RecordCodecBuilder.create(i -> i.group(
				UUIDUtil.CODEC.optionalFieldOf("bee").forGetter(Kept::bee),
				UUIDUtil.CODEC.optionalFieldOf("sheep").forGetter(Kept::sheep),
				BlockPos.CODEC.optionalFieldOf("field").forGetter(Kept::field),
				Codec.LONG.optionalFieldOf("bee_lost", -1L).forGetter(Kept::beeLost),
				Codec.LONG.optionalFieldOf("sheep_lost", -1L).forGetter(Kept::sheepLost))
			.apply(i, Kept::new));

		Kept withBee(@Nullable UUID id, long lost) {
			return new Kept(Optional.ofNullable(id), this.sheep, this.field, lost, this.sheepLost);
		}

		Kept withSheep(@Nullable UUID id, long lost) {
			return new Kept(this.bee, Optional.ofNullable(id), this.field, this.beeLost, lost);
		}

		Kept withField(BlockPos field) {
			return new Kept(this.bee, this.sheep, Optional.of(field), this.beeLost, this.sheepLost);
		}
	}

	/** Every steam town's machines (town id → them), kept on the Overworld. */
	static final AttachmentType<Map<String, Kept>> KEPT = AttachmentRegistry.create(JaymosKingdoms.id("steam_town_machines"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Kept.CODEC)));

	/** "town:bee" / "town:sheep" → looks it has been missing. */
	private static final Map<String, Integer> MISSING = new HashMap<>();

	private MachineryCompat() {
	}

	static void register() {
		if (!LOADED) {
			return;
		}
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			ServerLevel level = Factions.level(server);
			if (level.getGameTime() % UPKEEP_EVERY == 53) {
				upkeep(level);
			}
		});
	}

	// ---- the tunnels' roofs ------------------------------------------------------------------------------------------

	private static @Nullable MethodHandle machineMined;
	private static boolean lookedPowers;

	/** (From {@code TunnelCaveInMixin}, before the tunnel digger takes the block at {@code pos}) Powers' cave-ins, as under a pick. */
	public static void caveIn(ServerLevel level, BlockPos pos) {
		if (!lookedPowers) {
			lookedPowers = true;
			try {
				Class<?> caveIns = Class.forName("com.jaymospowers.ground.CaveIns");
				machineMined = MethodHandles.publicLookup().findStatic(caveIns, "machineMined",
					MethodType.methodType(void.class, ServerLevel.class, BlockPos.class, BlockState.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				// (without Powers there are no cave-ins)
				machineMined = null;
			}
		}
		if (machineMined != null) {
			try {
				machineMined.invoke(level, pos, level.getBlockState(pos));
			} catch (Throwable e) {
				machineMined = null;
			}
		}
	}

	// ---- who sells them ------------------------------------------------------------------------------------------------

	private static @Nullable Item item(String path) {
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.fromNamespaceAndPath(MOD, path));
		return item == Items.AIR ? null : item;
	}

	private static void sell(List<MerchantOffer> out, String path, int price, int uses) {
		Item item = item(path);
		if (item != null) {
			out.add(new MerchantOffer(new ItemCost(Items.EMERALD, price), new ItemStack(item), uses, XP, PRICE_MULT));
		}
	}

	/** A steam town engineer's stall ({@link SteamTrades}): the tunnel digger and its iron drill. */
	static void steamEngineer(List<MerchantOffer> out) {
		if (LOADED) {
			sell(out, "tunnel_digger", DIGGER, CRAFT_USES);
			sell(out, "iron_drill", DRILL, PART_USES);
		}
	}

	/** A steam town tinker's stall ({@link SteamTrades}): the redstone mechanism the bee and the sheep are built round. */
	static void steamTinker(List<MerchantOffer> out) {
		if (LOADED) {
			sell(out, "redstone_mechanism", MECHANISM, PART_USES);
		}
	}

	/** A settlement fisherman's stall ({@link FrontierWear#offers}): the copperfin, in a Tideborn haven only. */
	static void fisherman(ServerLevel level, Faction f, MerchantOffers offers) {
		if (!LOADED) {
			return;
		}
		Item sub = item("copperfin");
		if (sub == null || offers.stream().anyMatch(o -> o.getResult().is(sub))) {
			return;
		}
		if (Heritage.Kind.TIDEBORN.key().equals(Havens.of(level.getServer(), f))) {
			offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, COPPERFIN), new ItemStack(sub), CRAFT_USES, XP, PRICE_MULT));
		}
	}

	// ---- the steam towns' own --------------------------------------------------------------------------------------

	private static void upkeep(ServerLevel level) {
		MinecraftServer server = level.getServer();
		long now = level.getGameTime();
		Map<String, Kept> all = new HashMap<>(level.getAttachedOrElse(KEPT, Map.of()));
		boolean changed = false;
		for (SteamTowns.Town town : SteamTowns.all(level)) {
			Faction f = Factions.get(server, town.id());
			if (f == null || f.fallen() || !level.isPositionEntityTicking(f.seat()) || !Raids.playerNear(level, f.seat(), PLAYER_NEAR)) {
				continue;
			}
			String key = Integer.toString(town.id());
			Kept was = all.getOrDefault(key, Kept.NONE);
			Kept kept = bee(level, f, key, was, now);
			kept = sheep(level, f, key, kept, now);
			if (!kept.equals(was)) {
				all.put(key, kept);
				changed = true;
			}
		}
		if (changed) {
			level.setAttached(KEPT, Map.copyOf(all));
		}
	}

	/**
	 * Whether the machine {@code id} is gone: not found while where it works is loaded, {@link #MISSING_LOOKS} looks in a
	 * row (it may only be loading). Found, it's counted present again.
	 */
	private static boolean gone(ServerLevel level, String missingKey, UUID id, BlockPos where) {
		Entity e = level.getEntity(id);
		if (e != null && !e.isRemoved()) {
			MISSING.remove(missingKey);
			return false;
		}
		if (!level.isPositionEntityTicking(where)) {
			return false;
		}
		int looks = MISSING.merge(missingKey, 1, Integer::sum);
		if (looks < MISSING_LOOKS) {
			return false;
		}
		MISSING.remove(missingKey);
		return true;
	}

	/** The storehouse bee: from the first of the town's chests to the rest. */
	private static Kept bee(ServerLevel level, Faction f, String key, Kept kept, long now) {
		List<BlockPos> chests = f.holdings().storage();
		if (chests.size() < 2) {
			return kept;
		}
		if (kept.bee().isPresent()) {
			if (!gone(level, key + ":bee", kept.bee().get(), chests.getFirst())) {
				return kept;
			}
			kept = kept.withBee(null, now);
		}
		if (kept.beeLost() >= 0 && now - kept.beeLost() < REPLACE_TICKS) {
			return kept;
		}
		Entity bee = spawn(level, "bamboo_bee", chests.getFirst().above());
		if (bee == null) {
			return kept;
		}
		program(bee, chests);
		level.addFreshEntity(bee);
		return kept.withBee(bee.getUUID(), -1L);
	}

	/** The field and its sheep: the field laid once on open deck, the sheep's harvest put in the town's storage. */
	private static Kept sheep(ServerLevel level, Faction f, String key, Kept kept, long now) {
		if (kept.field().isEmpty()) {
			BlockPos field = field(level, f.seat());
			if (field == null) {
				return kept;
			}
			lay(level, field);
			kept = kept.withField(field);
		}
		BlockPos field = kept.field().get();
		if (kept.sheep().isPresent()) {
			UUID id = kept.sheep().get();
			Entity sheep = level.getEntity(id);
			if (sheep != null && !sheep.isRemoved() && sheep instanceof Container hold) {
				MISSING.remove(key + ":sheep");
				tend(level, f, sheep, hold, field);
				return kept;
			}
			if (!gone(level, key + ":sheep", id, field)) {
				return kept;
			}
			kept = kept.withSheep(null, now);
		}
		if (kept.sheepLost() >= 0 && now - kept.sheepLost() < REPLACE_TICKS) {
			return kept;
		}
		// (its home is where it's put down: the field's edge)
		Entity sheep = spawn(level, "redstone_sheep", field.offset(FIELD_HALF + 1, 0, 0));
		if (sheep == null) {
			return kept;
		}
		level.addFreshEntity(sheep);
		if (sheep instanceof Container hold) {
			tend(level, f, sheep, hold, field);
		}
		return kept.withSheep(sheep.getUUID(), -1L);
	}

	/** Coal kept in its boiler; at home with a harvest aboard, the harvest goes into the town's storage. */
	private static void tend(ServerLevel level, Faction f, Entity sheep, Container hold, BlockPos field) {
		for (int i : AircraftFlights.slots(sheep, "boiler")) {
			ItemStack fuel = hold.getItem(i);
			if (fuel.isEmpty() || fuel.is(Items.COAL) && fuel.getCount() < SHEEP_COAL) {
				hold.setItem(i, new ItemStack(Items.COAL, SHEEP_COAL));
			}
		}
		if (sheep.distanceToSqr(field.getX() + FIELD_HALF + 1.5, field.getY(), field.getZ() + 0.5) > 4.0 || !Storage.loaded(level, f)) {
			return;
		}
		for (int i : AircraftFlights.slots(sheep, "inventory")) {
			ItemStack stack = hold.getItem(i);
			if (!stack.isEmpty()) {
				hold.setItem(i, Storage.put(level, f, stack.copy()));
			}
		}
	}

	private static @Nullable Entity spawn(ServerLevel level, String path, BlockPos at) {
		EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.fromNamespaceAndPath(MOD, path)).orElse(null);
		Entity e = type == null ? null : type.create(level, EntitySpawnReason.EVENT);
		if (e != null) {
			e.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0.0F, 0.0F);
		}
		return e;
	}

	// ---- the field ---------------------------------------------------------------------------------------------------

	/** A spot on the town's deck, clear and open over a ring one wider than the field, for the field's middle; null if none. */
	private static @Nullable BlockPos field(ServerLevel level, BlockPos bell) {
		int half = FIELD_HALF + 1;
		for (int r = FIELD_MIN; r <= FIELD_MAX; r += FIELD_STEP) {
			for (int a = 0; a < FIELD_ANGLES; a++) {
				double angle = Math.PI * 2.0 * a / FIELD_ANGLES;
				BlockPos c = new BlockPos(bell.getX() + Mth.floor(Math.cos(angle) * r), bell.getY(), bell.getZ() + Mth.floor(Math.sin(angle) * r));
				if (Raids.horizontal(c, bell) > (SteamTowns.TOWN_REACH - half) * (SteamTowns.TOWN_REACH - half)) {
					continue;
				}
				if (open(level, c, half)) {
					return c;
				}
			}
		}
		return null;
	}

	private static boolean open(ServerLevel level, BlockPos c, int half) {
		if (!Loaded.made(level, c.offset(-half, 0, -half), c.offset(half, 0, half))) {
			return false;
		}
		for (int dx = -half; dx <= half; dx++) {
			for (int dz = -half; dz <= half; dz++) {
				BlockState floor = level.getBlockState(c.offset(dx, -1, dz));
				if (!floor.is(Blocks.STONE_BRICKS) && !floor.is(Blocks.CRACKED_STONE_BRICKS) && !floor.is(Blocks.MOSSY_STONE_BRICKS)) {
					return false;
				}
				for (int dy = 0; dy < 3; dy++) {
					if (!level.getBlockState(c.offset(dx, dy, dz)).isAir()) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** Lays the field round {@code c}: tilled earth with water in its middle, rows of wheat, carrots and potatoes. */
	private static void lay(ServerLevel level, BlockPos c) {
		RandomSource random = level.getRandom();
		Block[] rows = {Blocks.WHEAT, Blocks.WHEAT, Blocks.CARROTS, Blocks.WHEAT, Blocks.POTATOES, Blocks.WHEAT, Blocks.WHEAT};
		for (int dx = -FIELD_HALF; dx <= FIELD_HALF; dx++) {
			for (int dz = -FIELD_HALF; dz <= FIELD_HALF; dz++) {
				BlockPos ground = c.offset(dx, -1, dz);
				if (dx == 0 && dz == 0) {
					level.setBlock(ground, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
					continue;
				}
				level.setBlock(ground, Blocks.FARMLAND.defaultBlockState().setValue(BlockStateProperties.MOISTURE, 7), Block.UPDATE_ALL);
				Block crop = rows[dx + FIELD_HALF];
				if (crop instanceof CropBlock cb) {
					level.setBlock(ground.above(), cb.getStateForAge(random.nextInt(cb.getMaxAge() + 1)), Block.UPDATE_ALL);
				}
			}
		}
	}

	// ---- his code, by reflection ---------------------------------------------------------------------------------

	private static @Nullable MethodHandle fromItemStack;
	private static java.lang.reflect.@Nullable Constructor<?> containerPosition;
	private static boolean looked;

	/** The bee told its chests: the first an input, the rest outputs (as a player marks them with the bee in hand). */
	@SuppressWarnings("unchecked")
	private static void program(Entity bee, List<BlockPos> chests) {
		if (!looked) {
			looked = true;
			try {
				Class<?> vehicle = Class.forName("immersive_aircraft.entity.VehicleEntity");
				fromItemStack = MethodHandles.publicLookup().findVirtual(vehicle, "fromItemStack", MethodType.methodType(void.class, ItemStack.class));
				containerPosition = Class.forName("immersive_machinery.entity.inventory.ContainerPosition")
					.getConstructor(BlockPos.class, String.class, boolean.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				fromItemStack = null;
				JaymosKingdoms.LOGGER.warn("Immersive Machinery's bee couldn't be told its chests: {}", e.toString());
			}
		}
		Item item = item("bamboo_bee");
		DataComponentType<?> positions = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(Identifier.withDefaultNamespace("container_positions"));
		if (fromItemStack == null || containerPosition == null || item == null || positions == null) {
			return;
		}
		try {
			List<Object> list = new ArrayList<>();
			for (int i = 0; i < chests.size(); i++) {
				list.add(containerPosition.newInstance(chests.get(i), i == 0 ? "storehouse" : "store " + i, i == 0));
			}
			ItemStack stack = new ItemStack(item);
			stack.set((DataComponentType<Object>) positions, list);
			fromItemStack.invoke(bee, stack);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Immersive Machinery's bee couldn't be told its chests: {}", e.toString());
		}
	}
}
