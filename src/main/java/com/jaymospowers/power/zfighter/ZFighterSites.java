package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.core.Powers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.trading.ItemCost;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * The world of the Z Fighter (all built by hand the first time someone comes near, no structure files):
 * <ul>
 * <li><b>Seven shrines</b>, each with a wish orb in a chest buried under its middle stone ({@link ZFighterWishes}).</li>
 * <li><b>The Tower</b>: a white spire some 500-800 blocks out, climbed by the ladder inside. At the top lives the Hermit
 * (a trader who never leaves: Hermit Beans and their seeds).</li>
 * <li><b>The Lookout</b>: a floating temple above the Tower, reached up the pole from the Tower's roof (or by flight).
 * Its Keeper blesses visitors once a day, and its two doors lead to the <b>Time Chamber</b> (a white void where training
 * pays double and hunger bites twice as hard) and the <b>Verdant World</b> (green skies, Verdant villages).</li>
 * </ul>
 * Where everything is lives on the overworld ({@link #DATA}).
 */
public final class ZFighterSites {
	// ---- the shrines ----
	static final int ORBS = 7;
	static final int SHRINE_MIN = 300;
	static final int SHRINE_MAX = 2000;
	/** A shrine is built when a player comes this near (blocks, flat). */
	static final int BUILD_NEAR = 48;
	// ---- the Tower and the Lookout ----
	static final int TOWER_MIN = 500;
	static final int TOWER_MAX = 800;
	static final int TOWER_NEAR = 96;
	static final int TOWER_RADIUS = 4;
	static final int TOWER_TOP = 196;
	static final int ROOM_RADIUS = 6;
	static final int ROOM_HEIGHT = 5;
	static final int LOOKOUT_Y = 236;
	/** (0.17.60) The platform's radius: the bigger Lookout ({@link ZFighterLookout}); it was 13. */
	static final int LOOKOUT_RADIUS = ZFighterLookout.RADIUS;
	// ---- the Time Chamber ----
	public static final ResourceKey<Level> TIME_CHAMBER = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("time_chamber"));
	public static final ResourceKey<Level> VERDANT_WORLD = ResourceKey.create(Registries.DIMENSION, JaymosPowers.id("verdant_world"));
	/** Training pays this many times over in the Time Chamber, and hunger bites this much harder. */
	public static final float CHAMBER_TRAINING = 2.0F;
	static final float CHAMBER_EXHAUSTION = 0.02F;
	/** The chamber's floor (the flat world's top layer is at y 3). */
	static final int CHAMBER_FLOOR = 4;
	// ---- the Keeper ----
	static final int BLESSING_TICKS = 6000;
	static final int BLESSING_TP = 75;
	static final long DAY = 24000L;

	static final String KEEPER_TAG = "jaymospowers_keeper";
	static final String HERMIT_TAG = "jaymospowers_hermit";

	/** Where everything is (on the overworld): the shrines, which are built, when the orbs may be found again, the Tower. */
	public record Data(List<BlockPos> shrines, int built, long restUntil, Optional<BlockPos> tower, boolean towerBuilt) {
		public static final Codec<Data> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.listOf().fieldOf("shrines").forGetter(Data::shrines),
			Codec.INT.fieldOf("built").forGetter(Data::built),
			Codec.LONG.fieldOf("rest_until").forGetter(Data::restUntil),
			BlockPos.CODEC.optionalFieldOf("tower").forGetter(Data::tower),
			Codec.BOOL.fieldOf("tower_built").forGetter(Data::towerBuilt)
		).apply(i, Data::new));
		static final Data EMPTY = new Data(List.of(), 0, 0L, Optional.empty(), false);

		boolean isBuilt(int orb) {
			return (built & 1 << orb) != 0;
		}
	}

	public static final AttachmentType<Data> DATA = AttachmentRegistry.create(JaymosPowers.id("zfighter_sites"),
		builder -> builder.persistent(Data.CODEC));
	/** When each player was last blessed by the Keeper (game time). Saved. */
	public static final AttachmentType<Long> BLESSED = AttachmentRegistry.create(JaymosPowers.id("zfighter_blessed"),
		builder -> builder.persistent(Codec.LONG));

	public static Block CHAMBER_DOOR;
	public static Block VERDANT_GATE;

	private ZFighterSites() {
	}

	static void init() {
		CHAMBER_DOOR = door("chamber_door", MapColor.SNOW);
		VERDANT_GATE = door("verdant_gate", MapColor.EMERALD);
		// (The Chamber-Worn's Years) its tally wall block, and its beats
		ZFighterChamberWorn.init();
		ServerTickEvents.END_SERVER_TICK.register(ZFighterSites::tick);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (level.isClientSide() || !entity.entityTags().contains(KEEPER_TAG) || ZFighterNpcs.viaMca(entity)) {
				// ((0.17.146) as an MCA villager, the Keeper's menu leads to his talk: keeperTalk)
				return InteractionResult.PASS;
			}
			// (Awakening pick) sneak and right-click empty-handed: buy a threat tracker (the MCA Keeper sells it in his talk)
			if (hand == net.minecraft.world.InteractionHand.MAIN_HAND && player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
				sellTracker((ServerPlayer)player, entity instanceof LivingEntity keeper ? keeper : null, null);
				return InteractionResult.SUCCESS;
			}
			// (0.17.61) sneak and right-click holding anything: talk about the story and jobs, not the blessing
			if (hand == net.minecraft.world.InteractionHand.MAIN_HAND && player.isShiftKeyDown() && !player.getMainHandItem().isEmpty()) {
				ZFighterSagas.speak((ServerPlayer)player, entity, true);
				return InteractionResult.SUCCESS;
			}
			bless((ServerPlayer)player, entity instanceof LivingEntity keeper ? keeper : null);
			return InteractionResult.SUCCESS;
		});
	}

	private static Block door(String name, MapColor color) {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id(name));
		Block block = Registry.register(BuiltInRegistries.BLOCK, key, new Door(BlockBehaviour.Properties.of().mapColor(color).strength(-1.0F, 3600000.0F)
			.noLootTable().lightLevel(state -> 12).sound(SoundType.AMETHYST).pushReaction(PushReaction.IMMOVEABLE).setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id(name));
		Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(block, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()
			.rarity(Rarity.EPIC)));
		return block;
	}

	static Data data(MinecraftServer server) {
		ServerLevel overworld = server.overworld();
		Data data = overworld.getAttached(DATA);
		if (data == null || data.shrines().size() != ORBS || data.tower().isEmpty()) {
			RandomSource random = overworld.getRandom();
			List<BlockPos> shrines = data != null && data.shrines().size() == ORBS ? data.shrines() : scatter(random);
			BlockPos tower = data != null && data.tower().isPresent() ? data.tower().get() : ring(random, random.nextFloat() * Mth.TWO_PI,
				TOWER_MIN, TOWER_MAX);
			data = new Data(shrines, data == null ? 0 : data.built(), data == null ? 0L : data.restUntil(), Optional.of(tower),
				data != null && data.towerBuilt());
			overworld.setAttached(DATA, data);
		}
		return data;
	}

	static void save(MinecraftServer server, Data data) {
		server.overworld().setAttached(DATA, data);
	}

	/** Seven new shrine spots, spread round the world's middle. */
	static List<BlockPos> scatter(RandomSource random) {
		List<BlockPos> spots = new ArrayList<>();
		float start = random.nextFloat() * Mth.TWO_PI;
		for (int i = 0; i < ORBS; i++) {
			float angle = start + i * Mth.TWO_PI / ORBS + (random.nextFloat() - 0.5F) * 0.6F;
			spots.add(ring(random, angle, SHRINE_MIN, SHRINE_MAX));
		}
		return spots;
	}

	private static BlockPos ring(RandomSource random, float angle, int min, int max) {
		double distance = min + random.nextDouble() * (max - min);
		return new BlockPos(Mth.floor(Math.cos(angle) * distance), 0, Mth.floor(Math.sin(angle) * distance));
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.level().dimension() == TIME_CHAMBER && !player.isCreative() && !player.isSpectator()) {
				player.causeFoodExhaustion(CHAMBER_EXHAUSTION);
			}
		}
		if (now % 20 != 0) {
			return;
		}
		ServerLevel overworld = server.overworld();
		Data data = data(server);
		Data changed = data;
		for (ServerPlayer player : overworld.players()) {
			if (player.isSpectator()) {
				continue;
			}
			if (now >= data.restUntil()) {
				for (int i = 0; i < ORBS; i++) {
					BlockPos spot = data.shrines().get(i);
					if (!changed.isBuilt(i) && near(player, spot, BUILD_NEAR)) {
						buildShrine(overworld, spot, i);
						changed = new Data(changed.shrines(), changed.built() | 1 << i, changed.restUntil(), changed.tower(), changed.towerBuilt());
					}
				}
			}
			BlockPos tower = data.tower().orElseThrow();
			if (!changed.towerBuilt() && near(player, tower, TOWER_NEAR)) {
				buildTower(overworld, tower);
				changed = new Data(changed.shrines(), changed.built(), changed.restUntil(), changed.tower(), true);
			}
		}
		if (changed != data) {
			save(server, changed);
		}
	}

	private static boolean near(Player player, BlockPos spot, int distance) {
		double dx = player.getX() - spot.getX() - 0.5;
		double dz = player.getZ() - spot.getZ() - 0.5;
		return dx * dx + dz * dz <= (double)distance * distance;
	}

	/** Whether shrine {@code orb} still holds its orb (an unbuilt one does; a far, unloaded one is taken to). */
	static boolean holdsOrb(ServerLevel overworld, Data data, int orb) {
		if (ZFighterOrbHunt.bandHolds(overworld.getServer(), orb)) {
			// (W3) the hunters have it: its shrine is empty
			return false;
		}
		if (!data.isBuilt(orb)) {
			return true;
		}
		BlockPos chest = chestPos(overworld, data.shrines().get(orb));
		if (chest == null || !com.jaymospowers.core.Loaded.made(overworld, chest)) {
			return true;
		}
		if (!(overworld.getBlockEntity(chest) instanceof Container container)) {
			return false;
		}
		for (int i = 0; i < container.getContainerSize(); i++) {
			if (ZFighterWishes.isOrb(container.getItem(i))) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- building

	private static void set(ServerLevel level, BlockPos pos, BlockState state) {
		level.setBlock(pos, state, Block.UPDATE_CLIENTS);
	}

	private static int surface(ServerLevel level, int x, int z) {
		return level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
	}

	/** Where a shrine's chest sits: under the middle stone (the shrine's floor is at the spot's surface, built once). */
	private static BlockPos chestPos(ServerLevel level, BlockPos spot) {
		if (!com.jaymospowers.core.Loaded.made(level, spot)) {
			return null;
		}
		for (int y = level.getMaxY(); y > level.getMinY(); y--) {
			BlockPos at = new BlockPos(spot.getX(), y, spot.getZ());
			if (level.getBlockState(at).is(Blocks.CHISELED_STONE_BRICKS)) {
				return at.below();
			}
		}
		return null;
	}

	/** A little ring of mossy stone round a carved stone; under it, a chest with the orb. */
	private static void buildShrine(ServerLevel level, BlockPos spot, int orb) {
		int x = spot.getX();
		int z = spot.getZ();
		int y = surface(level, x, z);
		RandomSource random = level.getRandom();
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				if (dx * dx + dz * dz > 10) {
					continue;
				}
				set(level, new BlockPos(x + dx, y - 1, z + dz), random.nextBoolean() ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState()
					: Blocks.STONE_BRICKS.defaultBlockState());
				for (int up = 0; up < 4; up++) {
					set(level, new BlockPos(x + dx, y + up, z + dz), Blocks.AIR.defaultBlockState());
				}
			}
		}
		for (int[] corner : new int[][] {{-2, -2}, {2, -2}, {-2, 2}, {2, 2}}) {
			int height = 1 + random.nextInt(3);
			for (int up = 0; up < height; up++) {
				set(level, new BlockPos(x + corner[0], y + up, z + corner[1]), up == height - 1 && random.nextBoolean()
					? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
			}
		}
		BlockPos stone = new BlockPos(x, y - 1, z);
		set(level, stone, Blocks.CHISELED_STONE_BRICKS.defaultBlockState());
		BlockPos chest = stone.below();
		set(level, chest, Blocks.CHEST.defaultBlockState());
		if (level.getBlockEntity(chest) instanceof Container container && !ZFighterOrbHunt.bandHolds(level.getServer(), orb)) {
			// (an orb the hunters hold isn't here: its chest is empty)
			container.setItem(13, new ItemStack(ZFighterWishes.ORB[orb]));
		}
		set(level, new BlockPos(x, y, z), Blocks.SOUL_LANTERN.defaultBlockState());
		// (W2) one shrine in three has someone living by it who won't give the orb up for nothing
		ZFighterOrbHunt.shrineBuilt(level, spot, y, orb);
	}

	private static void buildTower(ServerLevel level, BlockPos spot) {
		int cx = spot.getX();
		int cz = spot.getZ();
		// make sure the ground round it exists
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				level.getChunk((cx >> 4) + dx, (cz >> 4) + dz);
			}
		}
		int ground = Integer.MAX_VALUE;
		for (int dx = -TOWER_RADIUS; dx <= TOWER_RADIUS; dx++) {
			for (int dz = -TOWER_RADIUS; dz <= TOWER_RADIUS; dz++) {
				ground = Math.min(ground, surface(level, cx + dx, cz + dz));
			}
		}
		int base = Math.max(level.getMinY() + 2, ground - 3);
		BlockState wall = Blocks.SMOOTH_QUARTZ.defaultBlockState();
		BlockState stripe = Blocks.CHISELED_QUARTZ_BLOCK.defaultBlockState();
		BlockState ladder = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH);
		// the spire: a hollow round wall with a ladder up its north side, a door to the south at the foot
		for (int y = base; y < TOWER_TOP; y++) {
			for (int dx = -TOWER_RADIUS; dx <= TOWER_RADIUS; dx++) {
				for (int dz = -TOWER_RADIUS; dz <= TOWER_RADIUS; dz++) {
					double d = Math.sqrt(dx * dx + dz * dz);
					if (d > TOWER_RADIUS + 0.5) {
						continue;
					}
					BlockPos at = new BlockPos(cx + dx, y, cz + dz);
					if (y == base) {
						set(level, at, wall);
					} else if (d > TOWER_RADIUS - 0.5) {
						boolean doorway = dx == 0 && dz == TOWER_RADIUS && y <= base + 2;
						boolean window = (dx == 0 || dz == 0) && y % 16 == 0 && !(dx == 0 && dz < 0);
						set(level, at, doorway || window ? Blocks.AIR.defaultBlockState() : y % 24 == 0 ? stripe : wall);
					} else if (dx == 0 && dz == -(TOWER_RADIUS - 1) && y > base) {
						set(level, at, ladder);
					} else {
						set(level, at, Blocks.AIR.defaultBlockState());
					}
				}
			}
		}
		// the Hermit's room on top: a wider round floor, low walls with windows, a roof; the pole goes on up from its middle
		int floor = TOWER_TOP;
		for (int dx = -ROOM_RADIUS; dx <= ROOM_RADIUS; dx++) {
			for (int dz = -ROOM_RADIUS; dz <= ROOM_RADIUS; dz++) {
				double d = Math.sqrt(dx * dx + dz * dz);
				if (d > ROOM_RADIUS + 0.5) {
					continue;
				}
				boolean hatch = dx == 0 && dz == -(TOWER_RADIUS - 1);
				set(level, new BlockPos(cx + dx, floor, cz + dz), hatch ? ladder : Blocks.QUARTZ_BRICKS.defaultBlockState());
				for (int up = 1; up < ROOM_HEIGHT; up++) {
					BlockPos at = new BlockPos(cx + dx, floor + up, cz + dz);
					boolean edge = d > ROOM_RADIUS - 0.5;
					boolean window = edge && up == 2 && (Math.abs(dx) <= 1 || Math.abs(dz) <= 1);
					set(level, at, edge && !window ? wall : Blocks.AIR.defaultBlockState());
				}
				boolean poleHole = dx == 0 && dz == 1;
				set(level, new BlockPos(cx + dx, floor + ROOM_HEIGHT, cz + dz), poleHole ? ladderOn(Direction.SOUTH)
					: d > ROOM_RADIUS - 1.5 ? Blocks.GOLD_BLOCK.defaultBlockState() : Blocks.SMOOTH_QUARTZ_SLAB.defaultBlockState());
			}
		}
		set(level, new BlockPos(cx + 3, floor + 1, cz + 3), Blocks.LANTERN.defaultBlockState());
		set(level, new BlockPos(cx - 3, floor + 1, cz + 3), Blocks.FLOWER_POT.defaultBlockState());
		// the pole: a pillar from the room's floor to the Lookout, a ladder on its south face
		for (int y = floor + 1; y < LOOKOUT_Y; y++) {
			set(level, new BlockPos(cx, y, cz), Blocks.STRIPPED_BIRCH_LOG.defaultBlockState());
			set(level, new BlockPos(cx, y, cz + 1), ladderOn(Direction.SOUTH));
		}
		ZFighterLookout.build(level, cx, cz, true);
		spawnNpc(level, new Vec3(cx + 3.5, floor + 1, cz - 2.5), HERMIT_TAG, "entity.jaymospowers.hermit", hermitOffers());
	}

	private static BlockState ladderOn(Direction facing) {
		return Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, facing);
	}

	/**
	 * A trader who never leaves, never moves and can't be hurt: the Hermit (who sells) or the Keeper (who blesses).
	 * (0.17.146) With Kingdoms and MCA, an MCA villager held at the spot instead ({@link ZFighterNpcs#villager}).
	 */
	static void spawnNpc(ServerLevel level, Vec3 at, String tag, String name, MerchantOffers offers) {
		if (ZFighterNpcs.villager(level, at, 180.0F, tag, name, ZFighterNpcs.female(tag)) != null) {
			return;
		}
		WanderingTrader npc = EntityTypes.WANDERING_TRADER.create(level, EntitySpawnReason.STRUCTURE);
		if (npc == null) {
			return;
		}
		npc.snapTo(at.x, at.y, at.z, 180.0F, 0.0F);
		npc.setNoAi(true);
		npc.setPermanentlyInvulnerable(true);
		npc.setPersistenceRequired();
		npc.setDespawnDelay(0);
		npc.addTag(tag);
		npc.setCustomName(Component.translatable(name));
		npc.setCustomNameVisible(true);
		MerchantOffers own = npc.getOffers();
		own.clear();
		own.addAll(offers);
		level.addFreshEntity(npc);
	}

	/** The hermit's wares. (0.20.0) The emerald cost is only the price table: the count is the price in silver (see {@link #hermitTalk}). */
	private static MerchantOffers hermitOffers() {
		MerchantOffers offers = new MerchantOffers();
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 12), new ItemStack(ZFighterItems.HERMIT_BEAN), 999, 0, 0.0F));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 6), new ItemStack(ZFighterItems.HERMIT_BEAN_SEEDS, 2), 999, 0, 0.0F));
		offers.add(new MerchantOffer(new ItemCost(Items.EMERALD, 24), new ItemStack(ZFighterWishes.RADAR), 999, 0, 0.0F));
		return offers;
	}

	// ---------------------------------------------------------------- talking (0.17.146)

	/** The Keeper's talk (MCA's "Talk about work"): his blessing, and the old story and its jobs. */
	static void keeperTalk(ServerPlayer player, LivingEntity keeper) {
		Long last = player.getAttached(BLESSED);
		boolean blessed = last != null && player.level().getGameTime() - last < DAY;
		Runnable back = () -> keeperTalk(player, keeper);
		List<ZFighterNpcs.Option> options = new ArrayList<>(List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.keeper.bless", !blessed, () -> ZFighterNpcs.reply(player, keeper, () -> bless(player, keeper), back)),
			ZFighterNpcs.Option.of("talk.jaymospowers.keeper.trial", ZFighterLookoutBoss.canAsk(player, blessed),
				() -> ZFighterNpcs.reply(player, keeper, () -> ZFighterLookoutBoss.begin(player), back)),
			// (gaps 2) the rite that wakes a fighter's potential, for the Keeper's own
			ZFighterPotential.option(player, keeper, true, back),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.story", true,
				() -> ZFighterNpcs.reply(player, keeper, () -> ZFighterSagas.speak(player, keeper, true), back)),
			// (Awakening pick) the threat tracker, sold on the Lookout
			ZFighterNpcs.Option.of("talk.jaymospowers.keeper.tracker", KingdomsMoney.canPay(player, KingdomsMoney.worth(com.jaymospowers.tracker.ThreatTracker.PRICE)),
				() -> sellTracker(player, keeper, back),
				KingdomsMoney.text(player, KingdomsMoney.worth(com.jaymospowers.tracker.ThreatTracker.PRICE)))));
		// (The Chamber-Worn's Years, CW1) the marks in the white, asked about
		ZFighterNpcs.Option marks = ZFighterChamberWorn.keeperOption(player, keeper);
		if (marks != null) {
			options.add(marks);
		}
		ZFighterNpcs.ask(player, keeper, Component.translatable(blessed ? "talk.jaymospowers.keeper.greet_blessed" : "talk.jaymospowers.keeper.greet"), options);
	}

	/** The Hermit's talk: his wares for silver coins (he no longer keeps a trader's stall). (0.20.0) Was emeralds; prices unchanged, 1 silver = 1 old emerald. */
	static void hermitTalk(ServerPlayer player, LivingEntity hermit) {
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		for (MerchantOffer offer : hermitOffers()) {
			ItemStack ware = offer.getResult();
			int price = offer.getCostA().getCount();
			options.add(ZFighterNpcs.Option.of("talk.jaymospowers.hermit.buy", KingdomsMoney.canPay(player, KingdomsMoney.worth(price)),
				() -> buy(player, hermit, ware.copy(), price), ware.getCount(), ware.getHoverName(), KingdomsMoney.text(player, KingdomsMoney.worth(price))));
		}
		// (W1) after a wish, he remembers what you told him you'd wish for
		Component remembered = ZFighterOrbHunt.hermitGreet(player);
		ZFighterNpcs.ask(player, hermit, remembered != null ? remembered : Component.translatable("talk.jaymospowers.hermit.greet"), options);
	}

	private static void buy(ServerPlayer player, LivingEntity hermit, ItemStack ware, int price) {
		// (0.20.0) paid through KingdomsMoney (coins, purses and bundles; a creative player pays nothing)
		if (!KingdomsMoney.charge(player, KingdomsMoney.worth(price))) {
			ZFighterNpcs.ask(player, hermit, Component.translatable("talk.jaymospowers.hermit.poor", KingdomsMoney.text(player, KingdomsMoney.worth(price))),
				List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, () -> hermitTalk(player, hermit))));
			return;
		}
		Component name = ware.getHoverName();
		int count = ware.getCount();
		boolean radar = ware.is(ZFighterWishes.RADAR);
		if (!player.addItem(ware)) {
			player.drop(ware, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.level().playSound(null, hermit.getX(), hermit.getY(), hermit.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 0.8F);
		if (radar && ZFighterOrbHunt.radarBought(player, hermit)) {
			// (W1) the first radar comes with his story of the last one who gathered all seven, and his question
			return;
		}
		ZFighterNpcs.ask(player, hermit, Component.translatable("talk.jaymospowers.hermit.sold", count, name),
			List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, () -> hermitTalk(player, hermit))));
	}

	// ---------------------------------------------------------------- the Keeper

	/**
	 * (Awakening pick) The Keeper sells a threat tracker for silver: from his talk ({@code back} leads back to it), or, as the
	 * old trader without MCA, on a sneaking empty-handed click (said on the action bar).
	 */
	private static void sellTracker(ServerPlayer player, @org.jspecify.annotations.Nullable LivingEntity keeper, @org.jspecify.annotations.Nullable Runnable back) {
		int price = com.jaymospowers.tracker.ThreatTracker.PRICE;
		if (!KingdomsMoney.charge(player, KingdomsMoney.worth(price))) {
			Component poor = Component.translatable("talk.jaymospowers.keeper.tracker_poor", KingdomsMoney.text(player, KingdomsMoney.worth(price)));
			if (keeper != null && back != null) {
				ZFighterNpcs.ask(player, keeper, poor, List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
			} else {
				player.sendOverlayMessage(poor.copy().withStyle(ChatFormatting.GRAY));
			}
			return;
		}
		ItemStack ware = new ItemStack(com.jaymospowers.tracker.ThreatTracker.TRACKER);
		if (!player.addItem(ware)) {
			player.drop(ware, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 1.0F, 0.8F);
		Component sold = Component.translatable("talk.jaymospowers.keeper.tracker_sold");
		if (keeper != null && back != null) {
			ZFighterNpcs.ask(player, keeper, sold, List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
		} else {
			player.sendOverlayMessage(sold.copy().withStyle(ChatFormatting.GOLD));
		}
	}

	/** The blessing: its strength, and (L1) the Keeper's scene and his line about your day ({@link ZFighterBlessing}). */
	private static void bless(ServerPlayer player, @org.jspecify.annotations.Nullable LivingEntity keeper) {
		long now = player.level().getGameTime();
		Long last = player.getAttached(BLESSED);
		if (last != null && now - last < DAY) {
			player.sendSystemMessage(Component.translatable("message.jaymospowers.zfighter_keeper_again").withStyle(ChatFormatting.GRAY));
			return;
		}
		player.setAttached(BLESSED, now);
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, 600, 1));
		player.addEffect(new MobEffectInstance(MobEffects.STRENGTH, BLESSING_TICKS, 0));
		player.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, BLESSING_TICKS, 0));
		if (Powers.has(player, ZFighterPower.INSTANCE)) {
			ZFighterTraining.grant(player, BLESSING_TP);
		}
		ZFighterBlessing.scene(player, keeper, last);
	}

	// ---------------------------------------------------------------- the doors

	/** The Lookout's doors (and their twins on the far side): right click to pass through. */
	static final class Door extends Block {
		Door(BlockBehaviour.Properties properties) {
			super(properties);
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (!(player instanceof ServerPlayer server)) {
				return InteractionResult.SUCCESS;
			}
			if (state.is(CHAMBER_DOOR) && ZFighterTrialBeats.watch(server)) {
				// (L5) pulled out of the trial that's on: you come out to watch from the doorway
				return InteractionResult.SUCCESS;
			}
			pass(server, state.is(CHAMBER_DOOR) ? TIME_CHAMBER : VERDANT_WORLD);
			return InteractionResult.SUCCESS;
		}
	}

	/** Through a door: from the overworld to {@code far}; from {@code far}, back to the Lookout. */
	static void pass(ServerPlayer player, ResourceKey<Level> far) {
		MinecraftServer server = player.level().getServer();
		ServerLevel to;
		Vec3 at;
		if (player.level().dimension() == far) {
			to = server.overworld();
			BlockPos tower = data(server).tower().orElseThrow();
			// (0.17.198) one who was raised in the Verdant World may come through before anyone has walked up to the Tower
			ensureTower(server);
			at = new Vec3(tower.getX() + 0.5, LOOKOUT_Y + 2, tower.getZ() - 1.5);
		} else {
			to = server.getLevel(far);
			if (to == null) {
				return;
			}
			at = far == TIME_CHAMBER ? arriveChamber(to) : arriveVerdant(to, player);
			if (far == TIME_CHAMBER) {
				// (counted: The Chamber-Worn's Years waits on a fighter's second trip in)
				ZFighterMemory.bump(player, ZFighterChamberWorn.VISITS);
			}
		}
		player.teleportTo(to, at.x, at.y, at.z, Set.of(), player.getYRot(), player.getXRot(), true);
		if (to.dimension() == TIME_CHAMBER) {
			// (L6) the wall of trials won, and a new tally shown
			ZFighterTrialBeats.arrived(player, to);
		}
		to.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_TELEPORT, SoundSource.PLAYERS, 1.0F, far == TIME_CHAMBER ? 1.4F : 0.8F);
		player.sendOverlayMessage(Component.translatable(to.dimension() == TIME_CHAMBER ? "message.jaymospowers.zfighter_chamber"
			: to.dimension() == VERDANT_WORLD ? "message.jaymospowers.zfighter_verdant" : "message.jaymospowers.zfighter_lookout")
			.withStyle(ChatFormatting.AQUA));
	}

	/** The Time Chamber's one building: a white floor with the door home, and a bed. */
	private static Vec3 arriveChamber(ServerLevel chamber) {
		BlockPos door = new BlockPos(0, CHAMBER_FLOOR, 0);
		if (!chamber.getBlockState(door).is(CHAMBER_DOOR)) {
			for (int dx = -4; dx <= 4; dx++) {
				for (int dz = -4; dz <= 4; dz++) {
					set(chamber, new BlockPos(dx, CHAMBER_FLOOR - 1, dz), Blocks.QUARTZ_BRICKS.defaultBlockState());
				}
			}
			for (int up = 0; up < 2; up++) {
				set(chamber, door.above(up), CHAMBER_DOOR.defaultBlockState());
			}
			set(chamber, new BlockPos(-3, CHAMBER_FLOOR, -3), Blocks.LANTERN.defaultBlockState());
			set(chamber, new BlockPos(3, CHAMBER_FLOOR, -3), Blocks.WATER_CAULDRON.defaultBlockState());
		}
		return new Vec3(0.5, CHAMBER_FLOOR, 2.5);
	}

	/** (0.17.198) The Tower and its Lookout, built now if no one has come near them yet (the way back from the Verdant World lands on it). */
	static void ensureTower(MinecraftServer server) {
		Data data = data(server);
		if (!data.towerBuilt()) {
			buildTower(server.overworld(), data.tower().orElseThrow());
			save(server, new Data(data.shrines(), data.built(), data.restUntil(), data.tower(), true));
		}
	}

	/** Out in the Verdant World where the Lookout floats over the other world: a little ring of stone with the gate back. */
	private static Vec3 arriveVerdant(ServerLevel verdant, ServerPlayer player) {
		return verdantGate(verdant, Mth.floor(player.getX()), Mth.floor(player.getZ()));
	}

	/**
	 * (0.17.198) A ring of mossy stone at (x, z) in the Verdant World with the gate back to the Lookout on its north side
	 * (built if it isn't there); returns where to stand in it.
	 */
	public static Vec3 verdantGate(ServerLevel verdant, int x, int z) {
		verdant.getChunk(x >> 4, z >> 4);
		int y = surface(verdant, x, z);
		BlockPos gate = new BlockPos(x, y, z - 2);
		if (!verdant.getBlockState(gate).is(VERDANT_GATE)) {
			for (int dx = -2; dx <= 2; dx++) {
				for (int dz = -4; dz <= 1; dz++) {
					set(verdant, new BlockPos(x + dx, y - 1, z + dz), Blocks.MOSSY_COBBLESTONE.defaultBlockState());
					for (int up = 0; up < 3; up++) {
						set(verdant, new BlockPos(x + dx, y + up, z + dz), Blocks.AIR.defaultBlockState());
					}
				}
			}
			for (int up = 0; up < 2; up++) {
				set(verdant, gate.above(up), VERDANT_GATE.defaultBlockState());
			}
		}
		return new Vec3(x + 0.5, y, z + 0.5);
	}
}
