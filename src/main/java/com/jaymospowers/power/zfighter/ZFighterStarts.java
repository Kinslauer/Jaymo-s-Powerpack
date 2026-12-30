package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.backpack.Backpack;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.wounds.MedicineItems;
import com.jaymospowers.power.zfighter.breath.Breath;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.StructureTags;
import net.minecraft.util.Mth;
import net.minecraft.util.Prediction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NetherPortalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.198) Andy: "add new starts, involving the other worlds". Jaymo's Kingdoms' life story ends with where you wake; these
 * six wake you off the overworld, and Kingdoms calls {@link #land} (by reflection) to put you there:
 * <ul>
 * <li><b>Stranded on the Pale Moon</b> ({@code moon}): your miners' pod came down hard, far from the moon's pad. The
 * {@link #WRECK} won't fly as it is. (0.18.49) Right-click it and it comes apart into a pod missing its tank, canopy, mast and two
 * plates: the parts to mend her are found, not smelted (the torn pod log in your pack says as much).</li>
 * <li><b>Raised under the green sky</b> ({@code verdant}, Verdant-born only): you wake in a village of the Verdant World near
 * where the Lookout floats over it, in your foster mother's house, and she gives you a compass the village keyed to the gate
 * back ({@link ZFighterSites#verdantGate}) at her door ({@link ZFighterVerdantStart}).</li>
 * <li><b>Escaped the Iron-Master's mines</b> ({@code rustfall}): you break out at a mine mouth under Rustfall's weight, the
 * Iron-Master's overseers ({@link #HUNTED}) hunt you for a day, and the way home is the pod on their pad. The miner who got
 * you out is caught behind the bars ({@link ZFighterRustfallStart}).</li>
 * <li><b>Salvager at the Maw</b> ({@code maw}): the pull has taken your crew; you wake on the Maw's pad by a working pod, with
 * deck plates to reach the wrecks, a sealed helm on (air), a backpack on your back, an iron pickaxe and a lantern.</li>
 * <li><b>Raised by a demon master</b> ({@code demon}): you leave a demon village's hall in the Nether's demon biomes, its army
 * leaving you be ({@link #WARD}) till you first leave the Nether, with an old portal close by.</li>
 * <li><b>Back from the afterlife</b> ({@code afterlife}): you wake among the dead in the Other World
 * ({@link ZFighterAfterlife#strand}), and go back by its own ways. (Kingdoms makes you Divine-born for it.)</li>
 * <li><b>Recruited into the Patrol</b> ({@code patrol}): you wake in a bunk in the Farwatch's rock, a Rookie ({@link PatrolStart}).</li>
 * </ul>
 * Kingdoms keeps where you landed as your respawn till you first leave that world.
 */
public final class ZFighterStarts {
	// ---- tuning ----
	/** The moon: how far from the moon's middle (where its pad is looked for first) the wreck lies (blocks), and how many spots are tried. */
	static final int WRECK_MIN = 600, WRECK_MAX = 900, SPOT_TRIES = 24;
	/** The scorched ground round the wreck (radius, blocks) and the bits of hull strewn about. */
	static final int SCORCH_RADIUS = 4, DEBRIS = 6;
	/** The moon start's torches. */
	static final int MOON_TORCHES = 16;
	/**
	 * The Verdant World: how far the village is looked for from where the Lookout floats over it, and how far from the
	 * village the gate is (blocks). The search counts rings of the village spacing (findNearestMapStructure's unit, not
	 * chunks), each candidate made on the server thread: 100 could run past the watchdog; 8 still reaches thousands of blocks.
	 */
	static final int VILLAGE_SEARCH = 8, VILLAGE_NEAR = 14, GATE_MIN = 150, GATE_MAX = 300;
	/** The Verdant start's seeds and bandages. */
	static final int VERDANT_SEEDS = 8, VERDANT_BANDAGES = 3;
	/** Rustfall: how far from the Iron-Master's pad the mine mouth is (blocks). */
	static final int MINE_MIN = 160, MINE_MAX = 260;
	/** The overseers' hunt: how long (ticks: a day), how many at once, how often another comes (ticks), how far off they come (blocks), and how near counts. */
	static final long HUNT_TICKS = 24000L;
	static final int HUNTERS = 2, HUNT_EVERY = 900, HUNT_MIN = 20, HUNT_MAX = 36;
	static final double HUNT_NEAR = 64.0;
	/** The overseers' health. */
	static final double OVERSEER_HEALTH = 20.0;
	/** The Maw: the salvager's deck plates. */
	static final int DECK_PLATES = 48;
	/** The demon start: how far the Gloam is looked for (blocks, and the steps), how many cells round it a village is looked for, and how far off the old portal stands (blocks). */
	static final int DEMON_SEARCH = 4096, DEMON_STEP = 32, DEMON_CELLS = 3, PORTAL_MIN = 14, PORTAL_MAX = 24;
	/** Spots tried for the portal. */
	static final int PORTAL_TRIES = 16;
	/**
	 * The Forbidden Castle (Incendium): how many rings of its spacing round the Gloam are looked at (a prediction, no chunk
	 * made; its spacing is 30 chunks, shared with the sanctum and the reactor), how many castles are tried in turn, the
	 * Nether height its biome is read at (its fixed start height), and how far round the throne hall's middle a floor is
	 * looked for (blocks).
	 */
	static final int CASTLE_RINGS = 4, CASTLE_TRIES = 6, CASTLE_Y = 33, HALL_REACH = 6;
	static final ResourceKey<net.minecraft.world.level.levelgen.structure.Structure> FORBIDDEN_CASTLE = ResourceKey.create(Registries.STRUCTURE,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("incendium", "forbidden_castle"));
	/**
	 * (Andy 2026-12-15: "the start in the nether with the demon master should be at the decaying kingdom") Kingdoms'
	 * Decaying Kingdom (its one piece is the hall): how many rings of its spacing round spawn are looked at (its spacing is
	 * 60 chunks) and the Nether height its biome is read at (its fixed start height).
	 */
	static final int KINGDOM_RINGS = 3, KINGDOM_Y = 33;
	static final ResourceKey<net.minecraft.world.level.levelgen.structure.Structure> DECAYING_KINGDOM = ResourceKey.create(Registries.STRUCTURE,
		net.minecraft.resources.Identifier.fromNamespaceAndPath("jaymoskingdoms", "decaying_kingdom"));
	/** The trials start's gear: bread, bandages and healing potions. */
	static final int TRIAL_BREAD = 12, TRIAL_BANDAGES = 4, TRIAL_HEALING = 3;
	/**
	 * (Tiv: every player's start their own) A Verdant village someone else started in is looked past this many times, each
	 * from this much further off (blocks); a demon hall someone else started in, for a new one this far off (blocks, each try).
	 */
	static final int FREE_TRIES = 3, FREE_STEP = 480, DEMON_FREE_STEP = 160;
	/** (Tiv) A Maw salvager whose pad is taken gets a deck of their own on a ring this far round the hole (blocks: past the wrecks, inside its pull), one of this many. */
	static final int MAW_DECK_RADIUS = 70, MAW_DECKS = 10;

	static final String OVERSEER_TAG = "jaymospowers_overseer";

	/** On a Rustfall escapee: the game time the overseers give up the hunt. Saved, kept through death; gone when they leave Rustfall. */
	public static final AttachmentType<Long> HUNTED = AttachmentRegistry.create(JaymosPowers.id("start_hunted"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());
	/** On a demon master's ward: the demon army leaves them be. Saved, kept through death; gone when they first leave the Nether. */
	public static final AttachmentType<Boolean> WARD = AttachmentRegistry.create(JaymosPowers.id("start_ward"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());

	public static Block WRECK;
	/** Who wrote the stranded crew's pod log (how it's known in a pack). */
	static final String LOG_AUTHOR = "Pilot Venn";

	/** When each hunted escapee's next overseer may come (game time). Not saved. */
	private static final Map<UUID, Long> NEXT_HUNTER = new HashMap<>();

	private ZFighterStarts() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("space_pod_wreck"));
		WRECK = Registry.register(BuiltInRegistries.BLOCK, key, new WreckBlock(BlockBehaviour.Properties.of().strength(-1.0F, 3600000.0F)
			.noOcclusion().noLootTable().sound(SoundType.COPPER).setId(key)));
		ServerTickEvents.END_SERVER_TICK.register(ZFighterStarts::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> NEXT_HUNTER.clear());
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> {
			if (origin.dimension() == Level.NETHER) {
				player.removeAttached(WARD);
			}
			if (origin.dimension() == ZFighterSpace.DESTS[ZFighterSpace.RUSTFALL].level()) {
				player.removeAttached(HUNTED);
			}
		});
	}

	/** Whether {@code player} is a demon master's ward the army leaves be. */
	public static boolean ward(Player player) {
		return Boolean.TRUE.equals(player.getAttached(WARD));
	}

	// ---------------------------------------------------------------- landing

	/**
	 * Jaymo's Kingdoms (by reflection): puts {@code player} where life story start {@code start} wakes them, makes what it needs
	 * and hands them its own few things. {@code back} is a spot in the overworld for one who'll come back there (the afterlife's
	 * way home). False if the start's world isn't there or no place could be found (Kingdoms falls back to the wild).
	 */
	public static boolean land(ServerPlayer player, String start, BlockPos back) {
		return land(player, start, back, (level, at) -> true);
	}

	/**
	 * The same, (Tiv: "Every player should have their own start") only where {@code free} says a place on a level is nobody
	 * else's start (Kingdoms keeps the starts): a crash site, a mine mouth, a Verdant village, a demon hall, a deck in the Maw,
	 * a spot among the dead. With none free, the next thing that is, else what it always was.
	 */
	public static boolean land(ServerPlayer player, String start, BlockPos back, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		MinecraftServer server = player.level().getServer();
		RandomSource random = player.getRandom();
		try {
			return switch (start.toLowerCase(Locale.ROOT)) {
				case "moon" -> moon(server, player, random, free);
				case "verdant" -> verdant(server, player, random, free);
				case "rustfall" -> rustfall(server, player, random, free);
				case "solmere" -> solmere(server, player, false);
				case "solmere_isles" -> solmere(server, player, true);
				case "maw" -> maw(server, player, free);
				case "demon" -> demon(server, player, random, free);
				case "patrol" -> PatrolStart.land(server, player, back);
				case "wroth" -> com.jaymospowers.power.zfighter.wroth.WrothStart.land(player);
				case "afterlife" -> ZFighterAfterlife.strand(player, server.overworld(), back, free);
				default -> false;
			};
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't land {} for the {} start", player.getGameProfile().name(), start, e);
			return false;
		}
	}

	private static void put(ServerPlayer player, ServerLevel level, BlockPos feet) {
		player.teleportTo(level, feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, Set.of(), player.getRandom().nextFloat() * 360.0F, 0.0F, true);
		player.resetFallDistance();
		player.setDeltaMovement(Vec3.ZERO);
	}

	private static void give(ServerPlayer player, ItemStack stack) {
		player.getInventory().placeItemBackInInventory(stack, Prediction.SERVER_ONLY);
	}

	/**
	 * (Andy 2026-12-15) The demon master's trials start: "adequate gear", iron and no better. Iron armour, a shield, bread,
	 * bandages and three healing potions; the weapon they pick from him ({@code ZFighterDemonHome.offerWeapon}).
	 */
	private static void trialGear(ServerPlayer player) {
		wear(player, new ItemStack(Items.IRON_HELMET), EquipmentSlot.HEAD);
		wear(player, new ItemStack(Items.IRON_CHESTPLATE), EquipmentSlot.CHEST);
		wear(player, new ItemStack(Items.IRON_LEGGINGS), EquipmentSlot.LEGS);
		wear(player, new ItemStack(Items.IRON_BOOTS), EquipmentSlot.FEET);
		wear(player, new ItemStack(Items.SHIELD), EquipmentSlot.OFFHAND);
		give(player, new ItemStack(Items.BREAD, TRIAL_BREAD));
		if (MedicineItems.LINEN_BANDAGE != null) {
			give(player, new ItemStack(MedicineItems.LINEN_BANDAGE, TRIAL_BANDAGES));
		}
		for (int i = 0; i < TRIAL_HEALING; i++) {
			give(player, PotionContents.createItemStack(Items.POTION, Potions.HEALING));
		}
	}

	/** Puts {@code stack} on in {@code slot} if that slot is free; into the pack if not. */
	private static void wear(ServerPlayer player, ItemStack stack, EquipmentSlot slot) {
		if (player.getItemBySlot(slot).isEmpty()) {
			player.setItemSlot(slot, stack);
		} else {
			give(player, stack);
		}
	}

	/** A compass that points at {@code at} in {@code level}, as a lodestone's does (no lodestone needed). */
	static ItemStack compass(ResourceKey<Level> level, BlockPos at) {
		ItemStack stack = new ItemStack(Items.COMPASS);
		stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(GlobalPos.of(level, at)), false));
		return stack;
	}

	/** Open ground at column (x, z): two clear blocks over a dry floor; null if not. */
	private static @Nullable BlockPos open(ServerLevel level, int x, int z, int[] made) {
		if (!ZFighterSpace.reach(level, x, z, made)) {
			return null;
		}
		BlockPos feet = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
		BlockState floor = level.getBlockState(feet.below());
		if (feet.getY() <= level.getMinY() + 4 || !floor.getFluidState().isEmpty() || !floor.isFaceSturdy(level, feet.below(), Direction.UP)
			|| !level.getBlockState(feet).isAir() || !level.getBlockState(feet.above()).isAir()) {
			return null;
		}
		return feet;
	}

	/** Open ground {@code min}-{@code max} blocks from {@code centre}, flat enough for a pad if it can be; null if none. */
	private static @Nullable BlockPos spotNear(ServerLevel level, BlockPos centre, int min, int max, RandomSource random, boolean flat) {
		return spotNear(level, centre, min, max, random, flat, (l, at) -> true);
	}

	/** The same, only where {@code free} (a column: its y unused); tested before the ground there is made. */
	private static @Nullable BlockPos spotNear(ServerLevel level, BlockPos centre, int min, int max, RandomSource random, boolean flat,
		java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		BlockPos rough = null;
		int[] made = {ZFighterSpace.NEW_CHUNKS};
		for (int i = 0; i < SPOT_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int d = min + random.nextInt(Math.max(1, max - min + 1));
			int x = centre.getX() + Mth.floor(Math.cos(angle) * d), z = centre.getZ() + Mth.floor(Math.sin(angle) * d);
			if (!free.test(level, new BlockPos(x, 0, z))) {
				continue;
			}
			BlockPos feet = open(level, x, z, made);
			if (feet == null) {
				continue;
			}
			if (!flat || ZFighterSpace.surface(level, x, z) != null) {
				return feet;
			}
			if (rough == null) {
				rough = feet;
			}
		}
		return rough;
	}

	// ---------------------------------------------------------------- the Pale Moon

	private static boolean moon(MinecraftServer server, ServerPlayer player, RandomSource random, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		ServerLevel moon = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.MOON].level());
		if (moon == null) {
			return false;
		}
		// (Tiv) a crash site nobody else woke at, further out if the ring is full
		BlockPos spot = spotNear(moon, BlockPos.ZERO, WRECK_MIN, WRECK_MAX, random, true, free);
		if (spot == null) {
			spot = spotNear(moon, BlockPos.ZERO, WRECK_MAX, WRECK_MAX * 2, random, true, free);
		}
		if (spot == null) {
			return false;
		}
		// (wave 6, q5) the wreck and its crater come with the fall, in the opening once they begin (ZFighterMoonStart); they lie
		// at the crater's edge, on the far side from the fall
		put(player, moon, ZFighterMoonStart.landed(player, moon, spot, random));
		give(player, com.jaymospowers.tinkering.CrudeTools.make(Items.STONE_PICKAXE, player));
		give(player, new ItemStack(Items.TORCH, MOON_TORCHES));
		give(player, podLog());
		// (q7) and a lantern to read the log by
		give(player, new ItemStack(Items.LANTERN));
		return true;
	}

	/** The crash: a ring of scorched ground, the wreck in the middle, bits of hull strewn round it, and a little smoke. */
	static void crashAt(ServerLevel level, BlockPos spot, RandomSource random) {
		for (int dx = -SCORCH_RADIUS; dx <= SCORCH_RADIUS; dx++) {
			for (int dz = -SCORCH_RADIUS; dz <= SCORCH_RADIUS; dz++) {
				if (dx * dx + dz * dz > SCORCH_RADIUS * SCORCH_RADIUS || random.nextInt(4) == 0) {
					continue;
				}
				BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.offset(dx, 0, dz)).below();
				if (Math.abs(ground.getY() - spot.getY() + 1) <= 2 && level.getBlockState(ground).isSolidRender()) {
					level.setBlock(ground, (random.nextInt(3) == 0 ? Blocks.BLACKSTONE : random.nextBoolean() ? Blocks.TUFF : Blocks.COBBLED_DEEPSLATE)
						.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
			}
		}
		level.setBlock(spot, WRECK.defaultBlockState(), Block.UPDATE_ALL);
		Block[] bits = {Blocks.IRON_BARS, Blocks.POLISHED_ANDESITE_SLAB, Blocks.IRON_TRAPDOOR, Blocks.ANVIL};
		for (int i = 0; i < DEBRIS; i++) {
			int dx = random.nextInt(SCORCH_RADIUS * 2 + 3) - SCORCH_RADIUS - 1, dz = random.nextInt(SCORCH_RADIUS * 2 + 3) - SCORCH_RADIUS - 1;
			if (Math.abs(dx) < 2 && Math.abs(dz) < 2) {
				continue;
			}
			BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot.offset(dx, 0, dz));
			if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).isSolidRender()) {
				level.setBlock(at, bits[random.nextInt(bits.length)].defaultBlockState(), Block.UPDATE_CLIENTS);
			}
		}
		level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, spot.getX() + 0.5, spot.getY() + 1.0, spot.getZ() + 0.5, 12, 0.4, 0.2, 0.4, 0.01);
	}

	/** The torn pod log: a few pages in the pilot's hand (written in the lang file), the last of them how to mend her. */
	private static ItemStack podLog() {
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		List<Filterable<Component>> pages = List.of(
			Filterable.passThrough(Component.translatable("book.jaymospowers.pod_log.page1")),
			Filterable.passThrough(Component.translatable("book.jaymospowers.pod_log.page2")),
			Filterable.passThrough(Component.translatable("book.jaymospowers.pod_log.page3")),
			// (wave 6, q9) a scrawl in another hand: where Teo went
			Filterable.passThrough(Component.translatable("book.jaymospowers.pod_log.page4")));
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Pod Log"), LOG_AUTHOR, 2, pages, true));
		return book;
	}

	/**
	 * The wreck of a pod: it can't be broken. (0.18.49) Right-click it and it comes apart into a wrecked pod you can mend with
	 * parts ({@link #wreckedPod}): the keel, three fins (one bent), the bell and two plates are still on; the tank, the canopy,
	 * the mast and the other two plates are missing, and so is the fuel. The chat names what is missing. The block's old
	 * mending steps are gone (the properties stay so saved worlds load).
	 */
	static final class WreckBlock extends Block {
		static final IntegerProperty STEP = IntegerProperty.create("step", 0, 3);
		static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 7);
		private static final VoxelShape SHAPE = Block.box(1, 0, 1, 15, 12, 15);

		WreckBlock(BlockBehaviour.Properties properties) {
			super(properties);
			registerDefaultState(stateDefinition.any().setValue(STEP, 0).setValue(FILL, 0));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(STEP, FILL);
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (level instanceof ServerLevel server) {
				server.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				PodEntity pod = wreckedPod(server, Vec3.atBottomCenterOf(pos), server.getRandom().nextFloat() * 360.0F);
				server.playSound(null, pos, SoundEvents.COPPER_HIT, SoundSource.BLOCKS, 0.8F, 0.7F);
				server.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 12, 0.4, 0.2, 0.4, 0.01);
				missing(player, pod);
			}
			return InteractionResult.SUCCESS;
		}
	}

	/** The wreck as a pod: keel, three fins (one bent), bell and two plates on; the rest missing; no fuel. */
	static PodEntity wreckedPod(ServerLevel level, Vec3 at, float yaw) {
		PodEntity pod = PodEntity.spawn(level, at, false, 0);
		pod.setParts(PodPart.KEEL.bits() | PodPart.FIN.bits() | PodPart.BELL.bits() | PodPart.PLATE.bit(0) | PodPart.PLATE.bit(2), PodPart.FIN.bit(1));
		pod.setYRot(yaw);
		return pod;
	}

	/** Tells {@code player} which parts the pod lacks (named by the parts' blocks), and that its fins want mending. */
	static void missing(Player player, PodEntity pod) {
		net.minecraft.network.chat.MutableComponent list = Component.empty();
		boolean first = true;
		for (PodPart part : PodPart.ORDER) {
			int free = part.count - pod.countOf(part);
			if (free > 0) {
				if (!first) {
					list.append(Component.literal(", "));
				}
				list.append(free > 1 ? Component.literal(free + " ").append(Component.translatable("block.jaymospowers.pod_" + part.key))
					: Component.translatable("block.jaymospowers.pod_" + part.key));
				first = false;
			}
		}
		player.sendOverlayMessage(Component.translatable(first ? "message.jaymospowers.pod_wreck.whole" : "message.jaymospowers.pod_wreck.missing", list)
			.withStyle(ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------- the Verdant World

	private static boolean verdant(MinecraftServer server, ServerPlayer player, RandomSource random, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		ServerLevel verdant = server.getLevel(ZFighterSites.VERDANT_WORLD);
		if (verdant == null) {
			return false;
		}
		BlockPos tower = ZFighterSites.data(server).tower().orElseThrow();
		BlockPos below = new BlockPos(tower.getX(), verdant.getSeaLevel(), tower.getZ());
		// (Tiv) the village nearest the Lookout that nobody else was raised in, looked past a few taken ones (each search from
		// further off); with none free, a plain spot of their own further out from the first
		BlockPos village = null, first = null, from = below;
		for (int i = 0; i <= FREE_TRIES; i++) {
			// (Scout: worked out without making chunks; making them held the server thread behind a long generation queue)
			BlockPos found = com.jaymospowers.core.Scout.nearest(verdant, StructureTags.VILLAGE, from, VILLAGE_SEARCH);
			if (found == null) {
				break;
			}
			if (first == null) {
				first = found;
			}
			if (free.test(verdant, found)) {
				village = found;
				break;
			}
			double angle = random.nextDouble() * Math.PI * 2.0;
			from = below.offset(Mth.floor(Math.cos(angle) * FREE_STEP * (i + 1)), 0, Mth.floor(Math.sin(angle) * FREE_STEP * (i + 1)));
		}
		BlockPos home = village != null ? village : first != null ? first : below;
		BlockPos feet = spotNear(verdant, home, 0, VILLAGE_NEAR, random, false, free);
		if (feet == null) {
			feet = spotNear(verdant, home, VILLAGE_NEAR, VILLAGE_NEAR * 4, random, false, free);
		}
		if (feet == null) {
			feet = spotNear(verdant, home, VILLAGE_NEAR * 4, VILLAGE_NEAR * 16, random, false, free);
		}
		if (feet == null) {
			return false;
		}
		// the gate stands out on dry, open ground a walk away
		BlockPos ring = spotNear(verdant, home, GATE_MIN, GATE_MAX, random, true);
		if (ring == null) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			ring = home.offset(Mth.floor(Math.cos(angle) * GATE_MIN), 0, Mth.floor(Math.sin(angle) * GATE_MIN));
		}
		Vec3 gate = ZFighterSites.verdantGate(verdant, ring.getX(), ring.getZ());
		put(player, verdant, feet);
		// (wave 6, q14) the compass is given at her door, in the opening once they begin (ZFighterVerdantStart)
		ZFighterVerdantStart.landed(player, BlockPos.containing(gate));
		give(player, new ItemStack(Items.WHEAT_SEEDS, VERDANT_SEEDS));
		give(player, com.jaymospowers.tinkering.CrudeTools.make(Items.WOODEN_HOE, player));
		if (MedicineItems.LINEN_BANDAGE != null) {
			give(player, new ItemStack(MedicineItems.LINEN_BANDAGE, VERDANT_BANDAGES));
		}
		return true;
	}

	// ---------------------------------------------------------------- Rustfall

	/** Born Solmeri: on open ground in the great city, one of its own, or ({@code isles}) on a wild island past the ring of sea; the compass points to where pods come down. */
	private static boolean solmere(MinecraftServer server, ServerPlayer player, boolean isles) {
		ZFighterSpace.Dest dest = ZFighterSpace.DESTS[ZFighterSpace.SOLMERE];
		ServerLevel solmere = server.getLevel(dest.level());
		if (solmere == null || com.jaymospowers.power.zfighter.solmere.Solmere.closed(server) != null) {
			return false;
		}
		BlockPos feet = isles ? com.jaymospowers.power.zfighter.solmere.Solmere.isle(solmere) : null;
		put(player, solmere, feet != null ? feet : com.jaymospowers.power.zfighter.solmere.Solmere.landing(solmere));
		give(player, compass(dest.level(), ZFighterSpace.pad(solmere, dest)));
		return true;
	}

	private static boolean rustfall(MinecraftServer server, ServerPlayer player, RandomSource random, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		ZFighterSpace.Dest dest = ZFighterSpace.DESTS[ZFighterSpace.RUSTFALL];
		ServerLevel rustfall = server.getLevel(dest.level());
		if (rustfall == null) {
			return false;
		}
		BlockPos pad = ZFighterSpace.pad(rustfall, dest);
		// (Tiv) a mine mouth nobody else escaped from, further out if the ring is full
		BlockPos feet = spotNear(rustfall, pad, MINE_MIN, MINE_MAX, random, false, free);
		if (feet == null) {
			feet = spotNear(rustfall, pad, MINE_MAX, MINE_MAX * 2, random, false, free);
		}
		if (feet == null) {
			return false;
		}
		mineMouth(rustfall, feet, random);
		put(player, rustfall, feet);
		// (wave 6, q19) the hunt begins as the escape's opening ends, once they begin (ZFighterRustfallStart)
		ZFighterRustfallStart.landed(player, feet.north(2), pad);
		give(player, com.jaymospowers.tinkering.CrudeTools.make(Items.STONE_PICKAXE, player));
		give(player, compass(dest.level(), pad));
		return true;
	}

	/**
	 * A mine mouth behind where they stand: a timber frame, and (wave 6, q19) the dark of the mine behind it, a walled
	 * tunnel sloping down with rails along its floor ({@link ZFighterRustfallStart#tunnel}). The bars come down in the
	 * opening.
	 */
	private static void mineMouth(ServerLevel level, BlockPos feet, RandomSource random) {
		BlockPos mouth = feet.north(2);
		ZFighterRustfallStart.tunnel(level, mouth);
		BlockState post = Blocks.STRIPPED_DARK_OAK_LOG.defaultBlockState();
		for (int up = 0; up < 3; up++) {
			level.setBlock(mouth.west(2).above(up), post, Block.UPDATE_CLIENTS);
			level.setBlock(mouth.east(2).above(up), post, Block.UPDATE_CLIENTS);
		}
		for (int dx = -2; dx <= 2; dx++) {
			level.setBlock(mouth.offset(dx, 3, 0), Blocks.DARK_OAK_PLANKS.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
		BlockPos lamp = mouth.south().west(3);
		if (level.getBlockState(lamp).canBeReplaced() && level.getBlockState(lamp.below()).isSolidRender()) {
			level.setBlock(lamp, Blocks.LANTERN.defaultBlockState(), Block.UPDATE_CLIENTS);
		}
	}

	/** (wave 6, q19) The overseers' hunt for {@code player} begins: for a day, the first a little while off. */
	static void hunt(ServerPlayer player, ServerLevel rustfall) {
		player.setAttached(HUNTED, rustfall.getGameTime() + HUNT_TICKS);
		NEXT_HUNTER.put(player.getUUID(), rustfall.getGameTime() + HUNT_EVERY / 3);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 0) {
			return;
		}
		// (0.20.30) a One Dimension world's Nether is a band of the Overworld, so leaving it changes no level: a ward who has
		// climbed out of it is let go here instead
		if (Stacked.joined(server, Level.NETHER)) {
			for (ServerPlayer player : server.overworld().players()) {
				if (ward(player) && !Stacked.in(player, Level.NETHER)) {
					player.removeAttached(WARD);
				}
			}
		}
		ServerLevel rustfall = server.getLevel(ZFighterSpace.DESTS[ZFighterSpace.RUSTFALL].level());
		if (rustfall == null) {
			return;
		}
		long now = rustfall.getGameTime();
		for (ServerPlayer player : rustfall.players()) {
			Long until = player.getAttached(HUNTED);
			if (until == null) {
				continue;
			}
			if (now >= until) {
				player.removeAttached(HUNTED);
				NEXT_HUNTER.remove(player.getUUID());
				continue;
			}
			if (!player.isAlive() || player.isCreative() || player.isSpectator()) {
				continue;
			}
			long next = NEXT_HUNTER.getOrDefault(player.getUUID(), 0L);
			if (now < next) {
				continue;
			}
			int near = rustfall.getEntitiesOfClass(Vindicator.class, player.getBoundingBox().inflate(HUNT_NEAR),
				e -> e.isAlive() && e.entityTags().contains(OVERSEER_TAG)).size();
			if (near < HUNTERS) {
				overseer(rustfall, player);
			}
			NEXT_HUNTER.put(player.getUUID(), now + HUNT_EVERY);
		}
	}

	/** One of the Iron-Master's overseers, come out of the dust after the escapee (bare-handed: they want him back alive). */
	private static void overseer(ServerLevel level, ServerPlayer player) {
		RandomSource random = level.getRandom();
		BlockPos at = spotNear(level, player.blockPosition(), HUNT_MIN, HUNT_MAX, random, false);
		if (at == null) {
			return;
		}
		Vindicator overseer = EntityTypes.VINDICATOR.create(level, EntitySpawnReason.EVENT);
		if (overseer == null) {
			return;
		}
		overseer.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360.0F, 0.0F);
		overseer.setCustomName(Component.translatable("entity.jaymospowers.overseer"));
		overseer.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(OVERSEER_HEALTH);
		overseer.setHealth((float)OVERSEER_HEALTH);
		overseer.addTag(OVERSEER_TAG);
		overseer.setPersistenceRequired();
		overseer.setTarget(player);
		level.addFreshEntity(overseer);
		level.playSound(null, at, SoundEvents.VINDICATOR_CELEBRATE, SoundSource.HOSTILE, 1.0F, 0.8F);
	}

	// ---------------------------------------------------------------- the Maw

	private static boolean maw(MinecraftServer server, ServerPlayer player, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		ZFighterSpace.Dest dest = ZFighterSpace.DESTS[ZFighterSpace.MAW];
		ServerLevel maw = server.getLevel(dest.level());
		if (maw == null) {
			return false;
		}
		BlockPos pad = ZFighterSpace.pad(maw, dest);
		BlockPos deck = pad;
		if (!free.test(maw, pad)) {
			// (Tiv) the pad is someone else's start: a deck of their own (a pad and its pod) on a ring round the hole, from the
			// pad's side on round; with every one taken, the pad after all
			for (int i = 1; i <= MAW_DECKS; i++) {
				double angle = Math.atan2(pad.getZ(), pad.getX()) + Math.PI * 2.0 * i / (MAW_DECKS + 1);
				BlockPos at = new BlockPos(Mth.floor(Math.cos(angle) * MAW_DECK_RADIUS), pad.getY(), Mth.floor(Math.sin(angle) * MAW_DECK_RADIUS));
				if (free.test(maw, at)) {
					ZFighterSpace.deck(maw, dest, at);
					deck = at;
					break;
				}
			}
		}
		put(player, maw, deck.offset(0, 0, 2));
		// (Andy 2026-11-17) a salvager's kit: a sealed helm on (the Maw has no air: Breath), a pack on their back, a pick for
		// the wrecks and the rock, a lantern, and the deck plates
		wear(player, new ItemStack(Breath.SEALED_HELM), EquipmentSlot.HEAD);
		if (Backpack.wearing(player)) {
			give(player, new ItemStack(Backpack.ITEM));
		} else {
			Backpack.putOn(player, new ItemStack(Backpack.ITEM));
		}
		give(player, new ItemStack(Items.IRON_PICKAXE));
		give(player, new ItemStack(Items.LANTERN));
		give(player, new ItemStack(Items.POLISHED_BLACKSTONE_BRICKS, DECK_PLATES));
		// (wave 6, q23 to q25) one of the crew is alive, sealed in a wreck: not the nearest, a ship's if it can be
		BlockPos wreck = crewWreck(deck, player.getRandom());
		if (wreck != null) {
			com.jaymospowers.power.chrono.future.MawCrew.landed(player, maw, deck, wreck);
		}
		return true;
	}

	/** The wreck a salvager's crewmate is sealed in: one of the Maw's, not the nearest to {@code deck}, a ship's by choice. */
	private static @Nullable BlockPos crewWreck(BlockPos deck, RandomSource random) {
		List<MawWorld.Wreck> wrecks = new java.util.ArrayList<>(MawWorld.wrecks());
		if (wrecks.size() < 2) {
			return null;
		}
		wrecks.sort(java.util.Comparator.comparingDouble(w -> w.centre().distSqr(deck)));
		wrecks.remove(0);
		List<MawWorld.Wreck> ships = wrecks.stream().filter(w -> w.deck() % 2 == 0).toList();
		List<MawWorld.Wreck> from = ships.isEmpty() ? wrecks : ships;
		return from.get(random.nextInt(from.size())).centre();
	}

	// ---------------------------------------------------------------- the demon realm

	private static boolean demon(MinecraftServer server, ServerPlayer player, RandomSource random, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		ServerLevel nether = Stacked.level(server, Level.NETHER);
		if (nether == null) {
			JaymosPowers.LOGGER.warn("Demon master start for {}: no Nether level", player.getGameProfile().name());
			return false;
		}
		BlockPos spawn = server.overworld().getRespawnData().pos();
		// (0.20.104) a Nether band of a One Dimension world lies under the Overworld block for block, not at an eighth of it
		boolean stacked = nether.dimension() != Level.NETHER;
		int scale = stacked ? 1 : 8;
		BlockPos from = new BlockPos(spawn.getX() / scale, 64 + Stacked.shift(server, Level.NETHER), spawn.getZ() / scale);
		// (0.20.114) Andy: "there is still a long black screen on load". A 3D search runs the whole height of the level, which
		// in a One Dimension world is every band stacked (about 1,400 blocks), on the server thread while the player waits.
		// The Nether's biomes barely change with height, so one sweep at the Nether's y 64 finds the same places far faster.
		BlockPos gloam = demonBiome(nether, from, b -> b.is(ZFighterDemonRealm.BIOMES.get(0)));
		if (gloam == null) {
			gloam = demonBiome(nether, from, b -> ZFighterDemonRealm.BIOMES.stream().anyMatch(b::is));
		}
		BlockPos near = gloam != null ? gloam : from;
		// Andy (2026-11-19): "place our demon king in one of its new structures and make us spawn there with that start". With
		// Incendium, the Master of the Gloam keeps his court in the Forbidden Castle (its castles rise in the Gloam too):
		// you start in its throne hall, beside him. Without one near, the demon hall as before.
		// (Andy 2026-12-13, a new Emberborn woke in a demon village: "this start also needs to be in the specified structure")
		// looked for from the Gloam, or from under spawn without one, and every castle in reach tried before the village
		// (Andy 2026-12-15) with Kingdoms, his hall is the Decaying Kingdom's, under it his trials: the student starts there,
		// armed and armoured, and his first words send them down
		BlockPos kingdom = hallIn(nether, DECAYING_KINGDOM, "decaying_kingdom/hall", from, KINGDOM_RINGS, KINGDOM_Y, free);
		if (kingdom != null) {
			JaymosPowers.LOGGER.info("Demon master start for {}: the Decaying Kingdom's hall at {}", player.getGameProfile().name(), kingdom);
			ZFighterDemonRealm.keepPost(nether, kingdom);
			put(player, nether, kingdom);
			player.setAttached(WARD, true);
			ZFighterDemonBeats.raised(player, kingdom);
			// his trials dug under the hall (and the kingdom's own sleeping king gone from it: the hall is his now)
			Object stair = KingdomsCompat.call("demontrials.NetherTrials", "begin", new Class<?>[] {ServerPlayer.class, BlockPos.class}, null, player, kingdom);
			ZFighterDemonRealm.master(nether, kingdom);
			ZFighterDemonHome.landedForTrials(player, kingdom, stair instanceof BlockPos at ? at : null);
			trialGear(player);
			ItemStack potion = new ItemStack(Items.POTION);
			potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.FIRE_RESISTANCE));
			give(player, potion);
			return true;
		}
		BlockPos hall = throneHall(nether, near, free);
		if (hall != null) {
			JaymosPowers.LOGGER.info("Demon master start for {}: the Forbidden Castle's throne hall at {}", player.getGameProfile().name(), hall);
			ZFighterDemonRealm.keepPost(nether, hall);
			put(player, nether, hall);
			player.setAttached(WARD, true);
			// (Z Fighter beat sheet V3) the master who raised them speaks to them always
			ZFighterDemonBeats.raised(player, hall);
			ZFighterDemonRealm.master(nether, hall);
			// (Y5) he walks them down the hall once they begin, and sends for them later
			ZFighterDemonHome.landed(player, hall, true);
			ItemStack potion = new ItemStack(Items.POTION);
			potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.FIRE_RESISTANCE));
			give(player, potion);
			return true;
		}
		JaymosPowers.LOGGER.warn("Demon master start for {}: no Forbidden Castle throne hall to start in near {}; a demon village instead",
			player.getGameProfile().name(), near);
		// (Tiv) a hall nobody else was raised in: one someone else's is passed over for the next, or a new one raised
		BlockPos village = gloam == null ? null : ZFighterDemonRealm.raiseHome(nether, near, DEMON_CELLS, false, free);
		if (village == null) {
			// (0.21.3) Andy's singleplayer log: a demon biome was found, but no village spot near it had a floor, and the wider
			// searches that followed generated chunk after chunk for minutes while he waited. Now the hall goes up right
			// where the biome was found (or under spawn without one), carved out of the rock if there's no floor there.
			JaymosPowers.LOGGER.warn("Demon master start for {}: {} near {} (stacked: {}); raising the hall right there",
				player.getGameProfile().name(), gloam == null ? "no demon biome" : "no village spot", near, stacked);
			BlockPos at = near;
			for (int i = 1; i <= FREE_TRIES && !free.test(nether, at); i++) {
				// (Tiv) not on top of a hall someone else started in: a little further off each try
				double angle = random.nextDouble() * Math.PI * 2.0;
				at = near.offset(Mth.floor(Math.cos(angle) * DEMON_FREE_STEP * i), 0, Mth.floor(Math.sin(angle) * DEMON_FREE_STEP * i));
			}
			village = ZFighterDemonRealm.raiseAt(nether, at.getX(), at.getZ());
		}
		JaymosPowers.LOGGER.info("Demon master start for {}: the hall at {}", player.getGameProfile().name(), village);
		// before the master's door, the fire at your back
		Vec3 master = ZFighterDemonRealm.masterSpot(village);
		put(player, nether, BlockPos.containing(master.x + 2.0, village.getY(), master.z));
		player.setAttached(WARD, true);
		// (Z Fighter beat sheet V3) raised here: no yard to win, the master speaks to them always
		ZFighterDemonBeats.raised(player, village);
		ZFighterDemonRealm.master(nether, village);
		// (Y5) he walks them to the village's edge once they begin, and sends for them later
		ZFighterDemonHome.landed(player, village, false);
		oldPortal(nether, village, random);
		ItemStack potion = new ItemStack(Items.POTION);
		potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.FIRE_RESISTANCE));
		give(player, potion);
		return true;
	}

	/**
	 * The throne hall of the Forbidden Castle nearest {@code from} (in the Gloam or the ash barrens round it, where Incendium
	 * raises them) that is nobody else's start: a floor in the hall with another two blocks east of it (where his master
	 * stands, {@code ZFighterDemonRealm.masterSpot}). A castle without a hall to stand in is passed over for the next, up to
	 * {@link #CASTLE_TRIES}. Null without Incendium or without such a castle in {@link #CASTLE_RINGS} rings. Castles are found
	 * by prediction ({@code Scout}); only the chunks of those tried are made.
	 */
	private static @Nullable BlockPos throneHall(ServerLevel nether, BlockPos from, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		return hallIn(nether, FORBIDDEN_CASTLE, "throne_room", from, CASTLE_RINGS, CASTLE_Y, free);
	}

	/**
	 * As {@link #throneHall}, in the nearest {@code key} structure with a piece whose template's name holds {@code piece}
	 * (looked for in {@code rings} rings of its spacing, its biome read at {@code biomeY}).
	 */
	private static @Nullable BlockPos hallIn(ServerLevel nether, ResourceKey<net.minecraft.world.level.levelgen.structure.Structure> key, String piece,
		BlockPos from, int rings, int biomeY, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		Optional<net.minecraft.core.Holder.Reference<net.minecraft.world.level.levelgen.structure.Structure>> castle =
			nether.registryAccess().lookupOrThrow(Registries.STRUCTURE).get(key);
		if (castle.isEmpty()) {
			JaymosPowers.LOGGER.warn("Demon master start: no {} in this world", key);
			return null;
		}
		java.util.Set<BlockPos> tried = new java.util.HashSet<>();
		for (int i = 0; i < CASTLE_TRIES; i++) {
			long started = System.nanoTime();
			com.mojang.datafixers.util.Pair<BlockPos, net.minecraft.core.Holder<net.minecraft.world.level.levelgen.structure.Structure>> found =
				com.jaymospowers.core.Scout.find(nether, Level.NETHER, net.minecraft.core.HolderSet.direct(castle.get()), from, rings, biomeY,
					at -> !tried.contains(at) && free.test(nether, at));
			JaymosPowers.LOGGER.info("Demon master start: {} search from {} took {} ms, found {}", key, from,
				(System.nanoTime() - started) / 1_000_000L, found == null ? "nothing" : found.getFirst());
			if (found == null) {
				return null;
			}
			tried.add(found.getFirst());
			BlockPos hall = throneHallOf(nether, castle.get().value(), found.getFirst(), piece, free);
			if (hall != null) {
				return hall;
			}
		}
		return null;
	}

	/** In the castle that starts at {@code castleAt}: where to stand in its throne hall, as {@link #throneHall}; null if nowhere. */
	private static @Nullable BlockPos throneHallOf(ServerLevel nether, net.minecraft.world.level.levelgen.structure.Structure castle, BlockPos castleAt,
		String hallPiece, java.util.function.BiPredicate<ServerLevel, BlockPos> free) {
		net.minecraft.world.level.ChunkPos chunk = net.minecraft.world.level.ChunkPos.containing(castleAt);
		net.minecraft.world.level.levelgen.structure.StructureStart start = nether.getChunk(chunk.x(), chunk.z(),
			net.minecraft.world.level.chunk.status.ChunkStatus.STRUCTURE_STARTS, true).getStartForStructure(castle);
		if (start == null || !start.isValid()) {
			JaymosPowers.LOGGER.info("Demon master start: no castle made at {} after all", castleAt);
			return null;
		}
		for (net.minecraft.world.level.levelgen.structure.StructurePiece piece : start.getPieces()) {
			// a jigsaw piece's element names its template: Single[Left[incendium:castle/rooms/2x2/throne_room]]
			if (!(piece instanceof net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece pool)
				|| !pool.getElement().toString().contains(hallPiece)) {
				continue;
			}
			net.minecraft.world.level.levelgen.structure.BoundingBox box = piece.getBoundingBox();
			BlockPos middle = box.getCenter();
			if (!free.test(nether, middle)) {
				JaymosPowers.LOGGER.info("Demon master start: the castle at {} is someone else's start", castleAt);
				return null;
			}
			// the hall's chunks made in full, so the castle's blocks are there to stand on
			for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
				for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
					nether.getChunk(cx, cz);
				}
			}
			for (int r = 0; r <= HALL_REACH; r++) {
				for (int dx = -r; dx <= r; dx++) {
					for (int dz = -r; dz <= r; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
							continue;
						}
						for (int y = box.minY() + 1; y <= box.maxY() - 2; y++) {
							BlockPos at = new BlockPos(middle.getX() + dx, y, middle.getZ() + dz);
							if (box.isInside(at.east(2)) && standable(nether, at) && standable(nether, at.east(2))) {
								return at;
							}
						}
					}
				}
			}
			JaymosPowers.LOGGER.info("Demon master start: no floor in the throne hall of the castle at {}", castleAt);
			return null;
		}
		JaymosPowers.LOGGER.info("Demon master start: the castle at {} has no throne hall", castleAt);
		return null;
	}

	/** Solid ground under {@code at} and two blocks of air from it up. */
	private static boolean standable(ServerLevel level, BlockPos at) {
		return level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)
			&& level.getBlockState(at).getCollisionShape(level, at).isEmpty() && level.getBlockState(at).getFluidState().isEmpty()
			&& level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty();
	}

	/** (0.20.114) The nearest spot round {@code from}, at its height, whose biome {@code want}s; null if none within {@link #DEMON_SEARCH}. */
	private static @Nullable BlockPos demonBiome(ServerLevel nether, BlockPos from,
		java.util.function.Predicate<net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> want) {
		long started = System.nanoTime();
		com.mojang.datafixers.util.Pair<BlockPos, net.minecraft.core.Holder<net.minecraft.world.level.biome.Biome>> found =
			nether.getChunkSource().getGenerator().getBiomeSource().findBiomeHorizontal(from.getX(), from.getY(), from.getZ(), DEMON_SEARCH,
				DEMON_STEP, want, nether.getRandom(), true, nether.getChunkSource().randomState());
		JaymosPowers.LOGGER.info("Demon master start: biome search from {} took {} ms, found {}", from, (System.nanoTime() - started) / 1_000_000L,
			found == null ? "nothing" : found.getFirst());
		return found == null ? null : found.getFirst();
	}

	/** An old portal near the village, still alight: an obsidian frame worn half to crying obsidian, a little blackstone at its foot. */
	private static void oldPortal(ServerLevel level, BlockPos village, RandomSource random) {
		for (int i = 0; i < PORTAL_TRIES; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			int d = PORTAL_MIN + random.nextInt(PORTAL_MAX - PORTAL_MIN + 1);
			int x = village.getX() + Mth.floor(Math.cos(angle) * d), z = village.getZ() + Mth.floor(Math.sin(angle) * d);
			int y = ZFighterDemonRealm.floorAt(level, x, z);
			// on a floor near the village's height, the same under both of its inner columns
			if (y < 0 || Math.abs(y - village.getY()) > 6 || ZFighterDemonRealm.floorAt(level, x + 1, z) != y) {
				continue;
			}
			BlockPos base = new BlockPos(x, y, z);
			// the frame: 4 wide, 5 tall, along x, the inside 2 by 3
			for (int dx = -1; dx <= 2; dx++) {
				for (int up = -1; up <= 3; up++) {
					BlockPos at = base.offset(dx, up, 0);
					boolean frame = dx == -1 || dx == 2 || up == -1 || up == 3;
					if (frame) {
						level.setBlock(at, (random.nextInt(3) == 0 ? Blocks.CRYING_OBSIDIAN : Blocks.OBSIDIAN).defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
			for (int dx = 0; dx <= 1; dx++) {
				for (int up = 0; up <= 2; up++) {
					// room to walk in from either side
					for (int dz = -1; dz <= 1; dz += 2) {
						if (!level.getBlockState(base.offset(dx, up, dz)).isAir()) {
							level.setBlock(base.offset(dx, up, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
						}
					}
					level.setBlock(base.offset(dx, up, 0), Blocks.NETHER_PORTAL.defaultBlockState().setValue(NetherPortalBlock.AXIS, Direction.Axis.X),
						Block.UPDATE_CLIENTS);
				}
			}
			for (int dx = -2; dx <= 3; dx++) {
				for (int dz = -1; dz <= 1; dz += 2) {
					BlockPos foot = base.offset(dx, -1, dz);
					if (random.nextBoolean() && !level.getBlockState(foot).isAir()) {
						level.setBlock(foot, Blocks.BLACKSTONE.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
			return;
		}
	}
}
