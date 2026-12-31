package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.Stacked;
import com.jaymospowers.core.Shakes;
import com.jaymospowers.core.Solar;
import com.jaymospowers.power.chrono.future.Future;
import com.jaymospowers.power.zfighter.dimmet.Dimmet;
import com.jaymospowers.power.zfighter.dimmet.DimmetLand;
import com.jaymospowers.power.zfighter.farwatch.hold.FarwatchHold;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.jaymospowers.power.zfighter.outer.Outer;
import com.jaymospowers.power.zfighter.outer.OuterTrouble;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.PodPart;
import com.jaymospowers.power.zfighter.pod.PodGrades;
import com.jaymospowers.power.zfighter.pod.PodClass;
import com.jaymospowers.power.zfighter.pod.PodLog;
import com.jaymospowers.power.zfighter.pod.PodModules;
import com.jaymospowers.power.zfighter.pod.PodBeacons;
import com.jaymospowers.power.zfighter.pod.PodReturn;
import com.jaymospowers.power.zfighter.pod.PodTow;
import com.jaymospowers.power.zfighter.pod.PodSpace;
import com.jaymospowers.power.zfighter.pod.SpacePlaces;
import com.jaymospowers.power.zfighter.solmere.Solmere;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.codec.ByteBufCodecs;
import com.jaymospowers.power.zfighter.sky.Charts;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * (0.17.62, Andy's NOEA picks) The space pod: a craftable ship, placed like a block. Right-click it to open the star map and pick
 * where to fly: the Pale Moon (low gravity), Rustfall (a heavy red world), Glacia (a frozen sea), Cinder (a forge world of lava and
 * ore), the Maw (a broken world hung in its own pull over a ruined country, with wrecks to salvage: {@link MawWorld}) and the Verdant
 * World. (0.18.4, Andy) You ride the pod there
 * ({@link ZFighterPodTrip}): a countdown, a lift-off, a flight shown on screen, and a landing on open ground anywhere on the far
 * world; the pod you came in stands there for the way back. A pod holds fuel ({@link #FUEL}, coal or blaze powder used on it) and
 * each trip burns some by distance ({@link #COSTS}). The pads ({@link #PAD}) are now only the life-story starts' ports.
 * (0.18.50) The pod is now an entity built from parts ({@link PodEntity}); the old pod block stays registered so saved worlds load,
 * and becomes a complete pod, holding its fuel, the first time anyone uses it.
 * <p>
 * Where you flew from is kept ({@link #HOME}) when it was not one of the far places, so "Home" on any pod brings you down where you
 * left from (or the world spawn if that world is gone). Gravity is an attribute modifier (the moon light, Rustfall heavy); Z Fighters
 * train {@link #RUSTFALL_TRAINING} times faster in Rustfall. The planet missions are in {@link ZFighterSpaceMissions}.
 */
public final class ZFighterSpace {
	// ---- tuning ----
	/** The wait after a landing before another launch (ticks). The countdown, lift, flight and landing are in {@link ZFighterPodTrip}. */
	static final int COOLDOWN_TICKS = 100;
	/** How far from the pod a launch may start (blocks), and how long the open star map stays good (ticks). */
	static final double POD_REACH = 10.0;
	static final int OPEN_TICKS = 1200;
	/** (0.18.6) The fuel a pod holds at most, and how long the way to each world is (leagues from home), by destination index. */
	public static final int MAX_FUEL = 12;
	public static final IntegerProperty FUEL = IntegerProperty.create("fuel", 0, MAX_FUEL);
	public static final int[] COSTS = {1, 3, 3, 4, 6, 2, 0, 3, 8, 8, 10, 10, 10, 10, 10, 10, 10, 10, 10, 8};
	/**
	 * What lifting a pod off a world burns, by index (Andy, 2026-12-26: "pay for taking off and boosting; cruising free"): the heavier
	 * the world, the more. {@link #LIFT_HOME} from home and anywhere that isn't a far world.
	 */
	public static final int[] LIFTS = {1, 4, 3, 3, 2, 3, 2, 2, 3, 4, 3, 3, 2, 2, 3, 3, 3, 3, 3, 2};
	public static final int LIFT_HOME = 2;
	/** The blue giant's ring from its own moon, the Verdant World, and back: a short hop. */
	public static final int GIANT_HOP_COST = 1;
	/** A trip between two worlds of the Far Shore burns this. */
	public static final int SHORE_HOP_COST = 3;
	/** What Home burns from anywhere that isn't a far world (the overworld, the Nether...). */
	public static final int HOME_COST = 1;
	/** The landing pad's radius, and how far (blocks) the search for a flat place widens each try; how many tries. */
	static final int PAD_RADIUS = 3, SEARCH_STEP = 28, SEARCH_TRIES = 36;
	/** How much the surface may rise and fall across a pad before the spot is passed over. */
	static final int PAD_SLOPE = 4;
	/**
	 * With no dry ground near a world's middle, how far out land is looked for from the seed (blocks), how far apart the
	 * rings are, and how many spots that read dry may have their chunks made before the middle is settled for.
	 */
	static final int FAR_LAND = 2048, FAR_LAND_STEP = 48, FAR_LAND_MADE = 6;
	/** The moon's gravity (share of normal) and the extra fall it forgives; Rustfall's gravity, slowing and jump. */
	public static final double MOON_GRAVITY = 0.35, MOON_SAFE_FALL = 8.0;
	/** On the heaviest of the joined land a fall never hurts more than this many times over. */
	public static final double MOST_FALL = 2.0;
	public static final double RUSTFALL_GRAVITY = 2.2, RUSTFALL_SPEED = -0.15, RUSTFALL_JUMP = -0.2;
	/** The ring's weight (share of normal: the gravilite holds it up) and the extra fall it forgives. */
	public static final double GIANT_GRAVITY = 0.5, GIANT_SAFE_FALL = 6.0;
	/** Fall below this height off the ring and the giant's winds throw you back up to the pod, hurt this much. */
	static final int GIANT_FALL_Y = -24;
	static final float GIANT_FALL_DAMAGE = 6.0F;
	/** How far round (blocks) the winds look for a drift to set you on, and the height of a pad built in open air. */
	static final int GIANT_CATCH_RANGE = 48, GIANT_PAD_Y = 100;
	/** Z Fighters train this many times faster under Rustfall's weight. */
	public static final float RUSTFALL_TRAINING = 2.0F;
	/** Cinder's heat: extra hunger every second. */
	static final float CINDER_EXHAUSTION = 0.15F;
	/**
	 * The Maw: the pad's height (the broken world's heart is 2 above it, high enough over the ruined ground to hang clear of its
	 * tallest ruins and low enough to stay in sight of them), where the pad is, how far the pull reaches, and the pull far out and
	 * near the heart. The world itself, its rubble and the wrecks are {@link MawWorld}.
	 */
	static final int MAW_Y = 188;
	static final int MAW_PAD_X = -44;
	public static final double MAW_PULL_RANGE = 90.0, MAW_PULL_FAR = 0.008, MAW_PULL_NEAR = 0.03;
	/** Inside this many blocks of the heart the tide throws you out and hurts you ({@link #MAW_TIDE_DAMAGE} every half second). */
	public static final double MAW_TIDE_RANGE = 9.0, MAW_TIDE_PUSH = 1.3;
	static final float MAW_TIDE_DAMAGE = 6.0F;

	/** The star map's commands. */
	public static final int GO = 0, BEGIN_MISSION = 1, ABANDON_MISSION = 2, SKIP = 3, TOGGLE_SPOT = 4;
	/** (Patch 9) Go, but flown by hand: the autopilot is left off (GO engages it; either can be switched in flight). */
	public static final int GO_MANUAL = 5;
	/** The star map, opened under way ({@link Open#FLYING}): with it up, go sets the course the ship is on. */
	public static final int MAP = 6;
	/** Home, as a destination index. */
	public static final int HOME_INDEX = -1;

	/** What a place is made of, which sets how a landing is found (the Maw's: on a wreck's deck). */
	public enum Kind {
		SURFACE, FORGE, WRECKS, FUTURE
	}

	/** A place the pod flies to: its key (lang), its dimension, how a landing is found, the pad's floor and light blocks. */
	public record Dest(String key, ResourceKey<Level> level, Kind kind, Block floor, Block light) {
	}

	public static final int MOON = 0, RUSTFALL = 1, GLACIA = 2, CINDER = 3, MAW = 4, VERDANT = 5, FUTURE = 6, GIANT = 7, REEF = 8, SOLMERE = 9;
	/** The Far Shore's six, by the red sun ({@code farshore/ShoreWorld}, in its order). */
	public static final int HALFDAY = 10, FATHOM = 11, TWAIN = 12, CULLET = 13, LONGBONE = 14, WORKS = 15;
	/** The other Overworlds, each by a sun of its own ({@code others/OtherSun}, in its order). */
	public static final int HUSH = 16, WROTH = 17, SPARED = 18;
	/** The one world still alive by the Black Reef ({@code dimmet/Dimmet}). */
	public static final int DIMMET = 19;

	private static ResourceKey<Level> dimension(String name) {
		return ResourceKey.create(Registries.DIMENSION, JaymosPowers.id(name));
	}

	public static final Dest[] DESTS = {
		new Dest("moon", dimension("moon"), Kind.SURFACE, Blocks.POLISHED_ANDESITE, Blocks.SEA_LANTERN),
		new Dest("rustfall", dimension("rustfall"), Kind.SURFACE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SEA_LANTERN),
		new Dest("glacia", dimension("glacia"), Kind.SURFACE, Blocks.QUARTZ_BRICKS, Blocks.SEA_LANTERN),
		new Dest("cinder", dimension("cinder"), Kind.FORGE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SHROOMLIGHT),
		new Dest("maw", dimension("maw"), Kind.WRECKS, Blocks.OBSIDIAN, Blocks.CRYING_OBSIDIAN),
		new Dest("verdant", ZFighterSites.VERDANT_WORLD, Kind.SURFACE, Blocks.MOSSY_STONE_BRICKS, Blocks.SEA_LANTERN),
		new Dest("future", Future.FUTURE, Kind.FUTURE, Blocks.STONE_BRICKS, Blocks.SEA_LANTERN),
		new Dest("giant", dimension("giant_ring"), Kind.SURFACE, Blocks.CALCITE, Blocks.SEA_LANTERN),
		new Dest("reef", dimension("deep_reef"), Kind.SURFACE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SHROOMLIGHT),
		new Dest("solmere", Solmere.LEVEL, Kind.SURFACE, Blocks.QUARTZ_BRICKS, Blocks.SEA_LANTERN),
		new Dest("halfday", dimension("halfday"), Kind.SURFACE, Blocks.STONE_BRICKS, Blocks.SEA_LANTERN),
		new Dest("fathom", dimension("fathom"), Kind.SURFACE, Blocks.MOSSY_STONE_BRICKS, Blocks.SEA_LANTERN),
		new Dest("twain", dimension("twain"), Kind.SURFACE, Blocks.CALCITE, Blocks.SEA_LANTERN),
		new Dest("cullet", dimension("cullet"), Kind.SURFACE, Blocks.QUARTZ_BRICKS, Blocks.SEA_LANTERN),
		new Dest("longbone", dimension("longbone"), Kind.SURFACE, Blocks.CALCITE, Blocks.SHROOMLIGHT),
		new Dest("works", dimension("works"), Kind.SURFACE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SHROOMLIGHT),
		new Dest("hush", com.jaymospowers.power.zfighter.others.Others.HUSH, Kind.SURFACE, Blocks.MOSSY_STONE_BRICKS, Blocks.SEA_LANTERN),
		new Dest("wroth", com.jaymospowers.power.zfighter.wroth.Wroth.LEVEL, Kind.SURFACE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SHROOMLIGHT),
		new Dest("spared", com.jaymospowers.power.zfighter.others.Others.SPARED, Kind.SURFACE, Blocks.STONE_BRICKS, Blocks.SEA_LANTERN),
		// (not a lamp on it: they'd see)
		new Dest("dimmet", dimension("dimmet"), Kind.SURFACE, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.POLISHED_BLACKSTONE),
	};

	/** Where a player came from before the far places, kept through death: the dimension and the pod he used. */
	public record Home(String dimension, BlockPos pos) {
		public static final Codec<Home> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("dimension").forGetter(Home::dimension),
			BlockPos.CODEC.fieldOf("pos").forGetter(Home::pos)).apply(i, Home::new));
	}

	public static final AttachmentType<Home> HOME = AttachmentRegistry.create(JaymosPowers.id("zfighter_space_home"),
		builder -> builder.persistent(Home.CODEC).copyOnDeath());
	/** A place's landing pad (where the pod stands), saved on the place. */
	public static final AttachmentType<BlockPos> PAD = AttachmentRegistry.create(JaymosPowers.id("zfighter_space_pad"),
		builder -> builder.persistent(BlockPos.CODEC));

	/**
	 * Server → client: open the star map, for a pod holding {@code fuel} of grade {@code grade} (0.18.48: the tank's grade).
	 * (0.18.53) {@code read} is the set of star charts the pilot has read (bit w: destination w): only those worlds are on the map.
	 * {@code places} is the places out there they know of ({@link SpacePlaces}, a bit each).
	 */
	public record Open(int fuel, int maxFuel, int grade, int read, int stages, int flags, int marked, int clazz, List<Integer> there, List<Integer> back, int places)
		implements CustomPacketPayload {
		public static final Type<Open> TYPE = new Type<>(JaymosPowers.id("zfighter_space_open"));
		private static final StreamCodec<io.netty.buffer.ByteBuf, List<Integer>> INTS = ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list());
		public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = CustomPacketPayload.codec((p, buf) -> {
			buf.writeVarInt(p.fuel);
			buf.writeVarInt(p.maxFuel);
			buf.writeVarInt(p.grade);
			buf.writeVarInt(p.read);
			buf.writeVarInt(p.stages);
			buf.writeVarInt(p.flags);
			buf.writeVarInt(p.marked);
			buf.writeVarInt(p.clazz);
			INTS.encode(buf, p.there);
			INTS.encode(buf, p.back);
			buf.writeVarInt(p.places);
		}, buf -> new Open(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
			buf.readVarInt(), INTS.decode(buf), INTS.decode(buf), buf.readVarInt()));

		/** The flags: a kick stage is fitted (trips cost less, already in {@code there} and {@code back}), the next landing is to be somewhere new, the ship is under way in deep space. */
		public static final int KICK = 1, NEW_SPOT = 2, FLYING = 4;

		@Override
		public Type<Open> type() {
			return TYPE;
		}
	}

	/** Client → server: a star map button ({@link #GO} to a place or home, begin or give up the mission here). */
	public record Command(int action, int arg) implements CustomPacketPayload {
		public static final Type<Command> TYPE = new Type<>(JaymosPowers.id("zfighter_space_command"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Command> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.action);
				buf.writeVarInt(p.arg);
			},
			buf -> new Command(buf.readVarInt(), buf.readVarInt()));

		@Override
		public Type<Command> type() {
			return TYPE;
		}
	}

	public static Block POD;
	public static Item POD_ITEM;

	private static final Identifier GRAVITY_ID = JaymosPowers.id("space_gravity");
	private static final Identifier FALL_ID = JaymosPowers.id("space_fall");
	private static final Identifier SAFE_FALL_ID = JaymosPowers.id("space_safe_fall");
	private static final Identifier SPEED_ID = JaymosPowers.id("space_speed");
	private static final Identifier JUMP_ID = JaymosPowers.id("space_jump");

	/** A star map a player has open: the pod (its entity's id) and when. */
	private record Opened(UUID pod, long at) {
	}

	private static final Map<UUID, Opened> OPENED = new HashMap<>();
	private static final Map<UUID, Long> NEXT_LAUNCH = new HashMap<>();

	private ZFighterSpace() {
	}

	static void init() {
		ResourceKey<Block> key = ResourceKey.create(Registries.BLOCK, JaymosPowers.id("space_pod"));
		POD = Registry.register(BuiltInRegistries.BLOCK, key, new PodBlock(BlockBehaviour.Properties.of().strength(3.0F, 6.0F).noOcclusion()
			.lightLevel(state -> 6).sound(SoundType.COPPER).setId(key)));
		ResourceKey<Item> itemKey = ResourceKey.create(Registries.ITEM, JaymosPowers.id("space_pod"));
		POD_ITEM = Registry.register(BuiltInRegistries.ITEM, itemKey, new BlockItem(POD, new Item.Properties().setId(itemKey).useBlockDescriptionPrefix()
			.rarity(Rarity.RARE)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> output.accept(POD_ITEM));
		PodEntity.init();
		PayloadTypeRegistry.clientboundPlay().register(Open.TYPE, Open.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Command.TYPE, Command.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Command.TYPE, (payload, ctx) -> command(ctx.player(), payload));
		ServerTickEvents.END_SERVER_TICK.register(ZFighterSpace::tick);
		ZFighterSpaceMissions.init();
		ZFighterPlanetBeats.init();
		ZFighterPodTrip.init();
		Solmere.init();
		Dimmet.register();
		MawCities.init();
		com.jaymospowers.power.zfighter.perrito.Perrito.init();
	}

	// ---------------------------------------------------------------- the pod

	/** The old pod block (0.18.50: kept so saved worlds load): right-click and it becomes a pod entity; coal or blaze powder still fuels it. */
	static final class PodBlock extends Block {
		private static final VoxelShape SHAPE = net.minecraft.world.phys.shapes.Shapes.or(Block.box(3, 0, 3, 13, 9, 13), Block.box(4, 9, 4, 12, 13, 12),
			Block.box(6, 13, 6, 10, 16, 10), Block.box(1, 0, 7, 3, 5, 9), Block.box(13, 0, 7, 15, 5, 9));

		PodBlock(BlockBehaviour.Properties properties) {
			super(properties);
			registerDefaultState(stateDefinition.any().setValue(FUEL, 0));
		}

		@Override
		protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
			builder.add(FUEL);
		}

		/**
		 * (Andy, 2026-11-25: the pod's "in game model need work") Set down from the item, it stands up as the pod itself at
		 * once, facing the way its placer looked, instead of showing the old block until it is right-clicked.
		 */
		@Override
		public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
			super.setPlacedBy(level, pos, state, placer, stack);
			if (level instanceof ServerLevel serverLevel) {
				serverLevel.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				PodEntity pod = PodEntity.spawn(serverLevel, Vec3.atBottomCenterOf(pos), true, state.getValue(FUEL));
				if (placer != null) {
					pod.setYRot(placer.getYRot());
				}
			}
		}

		@Override
		protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
			BlockHitResult hit) {
			int worth = fuelWorth(stack);
			if (worth <= 0) {
				return InteractionResult.TRY_WITH_EMPTY_HAND;
			}
			int fuel = state.getValue(FUEL);
			if (fuel >= MAX_FUEL) {
				if (!level.isClientSide()) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_fuel_full", MAX_FUEL).withStyle(ChatFormatting.GRAY));
				}
				return InteractionResult.FAIL;
			}
			if (!level.isClientSide()) {
				int now = Math.min(MAX_FUEL, fuel + worth);
				level.setBlock(pos, state.setValue(FUEL, now), Block.UPDATE_ALL);
				stack.consume(1, player);
				level.playSound(null, pos, SoundEvents.FIRECHARGE_USE, SoundSource.BLOCKS, 0.5F, 1.4F);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_fuel", now, MAX_FUEL).withStyle(ChatFormatting.GOLD));
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
			return SHAPE;
		}

		@Override
		protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
			if (level instanceof ServerLevel serverLevel && player instanceof ServerPlayer server) {
				// (0.18.50) an old pod block becomes a complete pod standing where it was, with its fuel
				serverLevel.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
				open(server, PodEntity.spawn(serverLevel, Vec3.atBottomCenterOf(pos), true, state.getValue(FUEL)));
			}
			return InteractionResult.SUCCESS;
		}
	}

	/** (0.18.50) Opens the star map for {@code player} at {@code pod}. */
	public static void open(ServerPlayer player, PodEntity pod) {
		Level level = player.level();
		OPENED.put(player.getUUID(), new Opened(pod.getUUID(), level.getGameTime()));
		ZFighterAtlas.noteBed(player);
		ResourceKey<Level> from = level.dimension();
		List<Integer> there = new ArrayList<>(), back = new ArrayList<>();
		for (int i = 0; i < DESTS.length; i++) {
			there.add(liftCost(pod, from));
			back.add(liftCost(pod, DESTS[i].level()));
		}
		there.add(liftCost(pod, from));
		int flags = (PodModules.has(pod, PodModules.Kind.KICK_STAGE) ? Open.KICK : 0) | (PodMarks.wantsNew(player) ? Open.NEW_SPOT : 0);
		ServerPlayNetworking.send(player, new Open(pod.fuel(), pod.maxFuel(), PodFuel.effective(pod), readCharts(player), PodReturn.packed(player, pod), flags,
			PodMarks.marked(player), PodClass.of(pod).ordinal(), there, back, SpacePlaces.known(player, PodModules.has(pod, PodModules.Kind.WAYDIAL_DRIVE))));
		PodScanner.wind(player, pod);
		level.playSound(null, pod.getX(), pod.getY() + 1.0, pod.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 0.6F, 1.6F);
	}

	/** The star map for {@code player}, at the controls of {@code ship} out in deep space: picking somewhere sets its course. */
	private static void openFlying(ServerPlayer player, PodSpace ship) {
		List<Integer> none = java.util.Collections.nCopies(DESTS.length + 1, 0);
		ServerPlayNetworking.send(player, new Open((int) ship.fuel(), (int) Math.round(ship.fuelMost()), PodFuel.MAX_GRADE, readCharts(player), 0,
			Open.FLYING | (PodMarks.wantsNew(player) ? Open.NEW_SPOT : 0), PodMarks.marked(player), 0, none, none, SpacePlaces.known(player, ship.drives())));
	}

	/** (0.18.53) The worlds {@code player} may fly to: the charts he has read (a creative pilot has them all). */
	public static int readCharts(ServerPlayer player) {
		return (player.isCreative() ? Charts.ALL : Charts.readMask(player)) | (player.isCreative() || com.jaymospowers.power.web.ReefWorld.charted(player) ? 1 << REEF : 0)
			| (Solmere.charted(player) ? 1 << SOLMERE : 0) | (player.isCreative() || com.jaymospowers.power.zfighter.farshore.FarShore.been(player) ? SHORE : 0) | others(player)
			| (player.isCreative() || Dimmet.charted(player) ? 1 << DIMMET : 0);
	}

	/** Each of the other Overworlds that {@code player} has stood on, a bit each. */
	private static int others(ServerPlayer player) {
		int bits = 0;
		for (com.jaymospowers.power.zfighter.others.OtherSun one : com.jaymospowers.power.zfighter.others.OtherSun.values()) {
			bits |= player.isCreative() || one.been(player) ? 1 << one.dest() : 0;
		}
		return bits;
	}

	/** The Far Shore's six, a bit each. */
	private static final int SHORE = 0b111111 << HALFDAY;

	/** How much fuel one of {@code stack} puts in a pod (0: none). (0.18.48) The numbers and grades are {@link PodFuel}'s. */
	public static int fuelWorth(ItemStack stack) {
		return PodFuel.worth(stack);
	}

	/** What a trip to {@code index} (or Home) burns from {@code from}. */
	/** The worlds out past the Hollow (the black hole beyond the outer orbits): a trip between them and the rest skirts it. */
	public static boolean pastHollow(int index) {
		return index == GLACIA || index == VERDANT || index == GIANT || index == SOLMERE;
	}

	/** A trip from world {@code from} to world {@code to} (indices; {@link #HOME_INDEX} for home) passes the Hollow and is dragged off course. */
	public static boolean skirtsHollow(int from, int to) {
		// (one to the Black Reef or back goes through it)
		return from != REEF && to != REEF && from != DIMMET && to != DIMMET && pastHollow(from) != pastHollow(to);
	}

	/** The index of the far world {@code level} is, or {@link #HOME_INDEX}. */
	public static int indexOf(ResourceKey<Level> level) {
		for (int i = 0; i < DESTS.length; i++) {
			if (DESTS[i].level() == level) {
				return i;
			}
		}
		return HOME_INDEX;
	}

	/** What lifting off from {@code from} burns from {@code pod}: the world's own ({@link #LIFTS}), less a grade I discount and a kick stage's fifth. */
	public static int liftCost(PodEntity pod, ResourceKey<Level> from) {
		if (from == SpaceFlight.DEEP_SPACE || from == FarwatchHold.LEVEL) {
			// (off a trade stop there's nothing to lift against)
			return 0;
		}
		int at = indexOf(from);
		int lift = from == com.jaymospowers.power.zfighter.incursion.Landing.WORLD ? LIFTS[MOON] : at == HOME_INDEX ? LIFT_HOME : LIFTS[at];
		return PodModules.kicked(PodGrades.discount(pod.grade(), pod.liftOf(lift)), PodModules.has(pod, PodModules.Kind.KICK_STAGE));
	}

	/** Whether a return stage lifts a pod with too little fuel off {@code level}: it is one of the far worlds. */
	public static boolean needsStage(ResourceKey<Level> level) {
		return far(level);
	}

	/**
	 * How long the way to {@code index} (or Home) from {@code from} is (leagues): the way's own length ({@link
	 * #COSTS}), stretched or shrunk by how far apart the two ends are now in deep space against how far the world is from home
	 * on average (Andy: "Real distance and fuel"), as the worlds go round the sun ({@code Solar.mapPlace}). Never under one, nor
	 * over a full tank. The Pale Moon goes with home and the giant's hop stays short, so those keep their cost.
	 */
	public static int cost(int index, ResourceKey<Level> from) {
		if (index == GIANT && from == DESTS[VERDANT].level()) {
			return GIANT_HOP_COST;
		}
		if (index == VERDANT && from == DESTS[GIANT].level()) {
			return GIANT_HOP_COST;
		}
		int at = indexOf(from);
		boolean shore = com.jaymospowers.power.zfighter.farshore.ShoreWorld.is(at);
		if (shore && com.jaymospowers.power.zfighter.farshore.ShoreWorld.is(index)) {
			// (from one of the Far Shore's to another: near neighbours)
			return SHORE_HOP_COST;
		}
		if (index == DIMMET && at == REEF || index == REEF && at == DIMMET) {
			return SHORE_HOP_COST;
		}
		if (index == REEF || index == DIMMET || (at == REEF || at == DIMMET) && !shore) {
			// (through the Hollow, which stands still)
			return COSTS[REEF];
		}
		if (com.jaymospowers.power.zfighter.others.OtherSun.is(index) || com.jaymospowers.power.zfighter.others.OtherSun.is(at)) {
			// (through a tear, and so does each of theirs)
			return COSTS[HUSH];
		}
		if (shore && index != HOME_INDEX) {
			// (back through the tear)
			return COSTS[at];
		}
		int base;
		if (index != HOME_INDEX) {
			base = index >= 0 && index < COSTS.length ? COSTS[index] : HOME_COST;
		} else {
			base = at == HOME_INDEX ? HOME_COST : Math.max(HOME_COST, COSTS[at]);
		}
		if (base <= 0) {
			return base;
		}
		return Mth.clamp(Math.round((float) (base * stretch(index == HOME_INDEX ? at : index, at, index))), 1, MAX_FUEL);
	}

	/** How much longer than its average a way between {@code from} and {@code to} is now, for world {@code world}'s cost (1 when there's no telling). */
	private static double stretch(int world, int from, int to) {
		double mean = Solar.meanFromHome(world);
		if (world == HOME_INDEX || mean <= 0.0) {
			return 1.0;
		}
		Vec3 a = SpaceFlight.centre(from), b = SpaceFlight.centre(to);
		if (a == null || b == null) {
			return 1.0;
		}
		return a.distanceTo(b) / (mean * Solar.SCALE);
	}

	// ---------------------------------------------------------------- what the places are

	public static @Nullable Dest here(Level level) {
		for (Dest dest : DESTS) {
			if (dest.level() == level.dimension()) {
				return dest;
			}
		}
		return null;
	}

	/** Whether {@code level} is one of the places the pod made new (not the Verdant World or the future): five, the giant's ring, the Black Reef, Dimmet and Solmere. */
	static boolean far(ResourceKey<Level> level) {
		for (int i = MOON; i <= MAW; i++) {
			if (DESTS[i].level() == level) {
				return true;
			}
		}
		return com.jaymospowers.power.zfighter.outer.OuterWorld.LEVEL == level || DESTS[GIANT].level() == level || DESTS[REEF].level() == level || DESTS[SOLMERE].level() == level || DESTS[DIMMET].level() == level
			|| com.jaymospowers.power.zfighter.farshore.ShoreWorld.is(indexOf(level)) || com.jaymospowers.power.zfighter.others.OtherSun.is(indexOf(level));
	}

	/** Whether {@code index} is on {@code read}'s star map: a read chart, or the giant, seen over the Verdant World whose chart is read, the Black Reef, found in a beaten hive's heart, Solmere, found by whoever nears it, or one of the Far Shore's, for whoever has been through the tear. */
	public static boolean charted(int read, int index) {
		return index == GIANT ? (read & 1 << VERDANT) != 0 : index == REEF || index >= SOLMERE && index < DESTS.length ? (read & 1 << index) != 0 : index >= 0 && index < Charts.WORLDS && (read & 1 << index) != 0;
	}

	/** The share of training Rustfall's weight gives a Z Fighter, or a heavy piece of the joined land's: Rustfall's as much as Rustfall, Solmere's by how heavy it is. */
	public static float trainingRate(ServerPlayer player) {
		com.jaymospowers.power.zfighter.pangaea.PangaeaRules.Piece piece = com.jaymospowers.power.zfighter.pangaea.PangaeaRules.under(player);
		return piece != null ? training(weight(piece.world()), piece.strength()) : player.level().dimension() == DESTS[RUSTFALL].level() ? RUSTFALL_TRAINING : 1.0F;
	}

	/** How fast ground trains him that weighs {@code weight} times home's, felt this much (0 to 1). Light ground takes nothing away. */
	public static float training(double weight, double felt) {
		return 1.0F + (RUSTFALL_TRAINING - 1.0F) * (float) (Mth.clamp((weight - 1.0) / (RUSTFALL_GRAVITY - 1.0), 0.0, 1.0) * felt);
	}

	/** What {@code world} weighs, as a share of home: the moon and the giant's ring light, Rustfall and Solmere heavy, everywhere else as home. */
	public static double weight(ResourceKey<Level> world) {
		return world == DESTS[MOON].level() ? MOON_GRAVITY : world == DESTS[GIANT].level() ? GIANT_GRAVITY : world == DESTS[RUSTFALL].level() ? RUSTFALL_GRAVITY
			: world == Solmere.LEVEL ? Solmere.GRAVITY : 1.0;
	}

	// ---------------------------------------------------------------- the star map's commands

	private static void command(ServerPlayer player, Command command) {
		switch (command.action()) {
			case GO, GO_MANUAL -> {
				PodSpace ship = PodSpace.flownBy(player);
				if (ship == null) {
					go(player, command.arg(), command.action() == GO);
				} else if (command.arg() == HOME_INDEX || SpacePlaces.knows(player, command.arg()) || SpacePlaces.fold(command.arg()) && ship.drives() || Outer.knows(player, command.arg()) || SpacePlaces.galaxy(command.arg()) != null || OuterTrouble.is(command.arg()) || command.arg() != FUTURE && charted(readCharts(player), command.arg())) {
					ship.order(player, command.arg(), command.action() == GO);
				}
			}
			case MAP -> {
				PodSpace ship = PodSpace.flownBy(player);
				if (ship != null) {
					openFlying(player, ship);
				}
			}
			case BEGIN_MISSION -> ZFighterSpaceMissions.begin(player);
			case ABANDON_MISSION -> ZFighterSpaceMissions.abandon(player);
			case TOGGLE_SPOT -> PodMarks.toggle(player);
			default -> {
			}
		}
	}

	private static void go(ServerPlayer player, int index, boolean auto) {
		MinecraftServer server = player.level().getServer();
		UUID id = player.getUUID();
		if (ZFighterPodTrip.flying(player)) {
			return;
		}
		Opened opened = OPENED.get(id);
		long now = player.level().getGameTime();
		PodEntity pod = opened != null && player.level().getEntity(opened.pod()) instanceof PodEntity found && found.isAlive() && !found.locked() ? found : null;
		if (pod == null || now - opened.at() > OPEN_TICKS || player.distanceToSqr(pod) > POD_REACH * POD_REACH) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_no_pod").withStyle(ChatFormatting.GRAY));
			return;
		}
		Long next = NEXT_LAUNCH.get(id);
		if (next != null && now < next) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_cooldown", (next - now + 19) / 20).withStyle(ChatFormatting.GRAY));
			return;
		}
		if (player.level().dimension() == DESTS[FUTURE].level()) {
			// (0.18.4, Andy) a lifetime on, every world the pod knows is dust: only going back in time leads home
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_future_dead").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (index == HOME_INDEX) {
			// nothing to do if he is already where home is: the overworld with no trip taken
		} else if (index == FUTURE) {
			// (0.18.6) the future is off the star map
			return;
		} else if (Outer.knows(player, index) && Outer.index(player.level(), player.getX()) == index) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_here").withStyle(ChatFormatting.GRAY));
			return;
		} else if (SpacePlaces.fold(index)) {
			// (the fold: only for a pod with a Waydial drive, and there's no going there from inside it)
			if (!PodModules.has(pod, PodModules.Kind.WAYDIAL_DRIVE) || FarwatchHold.inside(player)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_here").withStyle(ChatFormatting.GRAY));
				return;
			}
		} else if (SpacePlaces.knows(player, index) || Outer.knows(player, index) || SpacePlaces.galaxy(index) != null || OuterTrouble.is(index)) {
			// (nowhere to land there: the ship is out in deep space when it comes to it; or one of the outer worlds)
		} else if (index < 0 || index >= DESTS.length || DESTS[index].level() == player.level().dimension()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_here").withStyle(ChatFormatting.GRAY));
			return;
		} else if (server.getLevel(DESTS[index].level()) == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_unreachable").withStyle(ChatFormatting.RED));
			return;
		}
		if (com.jaymospowers.power.zfighter.incursion.LostWorlds.is(server, index)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.incursion.gone").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (index != HOME_INDEX && !SpacePlaces.is(index) && !Outer.knows(player, index) && SpacePlaces.galaxy(index) == null && !OuterTrouble.is(index) && !charted(readCharts(player), index)) {
			// (0.18.53) a world whose chart is unread is not on the map: the pod will not fly there
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_unread").withStyle(ChatFormatting.GRAY));
			return;
		}
		if (index == SOLMERE) {
			Component closed = Solmere.closed(server);
			if (closed != null) {
				player.sendOverlayMessage(closed.copy().withStyle(ChatFormatting.GRAY));
				return;
			}
		}
		PodPart missing = pod.missingForLaunch();
		if (missing != null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.missing", Component.translatable("block.jaymospowers.pod_" + missing.key))
				.withStyle(ChatFormatting.RED));
			return;
		}
		if (!pod.finished()) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.unfinished").withStyle(ChatFormatting.RED));
			return;
		}
		// (Patch 9, tr_tow) a crashed pod made fast to this one goes home with it, and only home
		PodEntity towed = PodTow.hooked(player, pod);
		if (towed != null && index != HOME_INDEX && !pod.hull().hauls) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.pod.tow_home_only").withStyle(ChatFormatting.RED));
			return;
		}
		int fuel = pod.fuel();
		int cost = player.isCreative() ? 0 : liftCost(pod, player.level().dimension()) + (towed != null && !pod.hull().hauls ? PodTow.EXTRA_FUEL : 0);
		// (0.18.56) a thrifty meal: this launch burns one less, once (the meal is used up when the trip starts)
		boolean thrifty = cost > 0 && com.jaymospowers.power.zfighter.backhome.FarFood.thrifty(player);
		if (thrifty) {
			cost--;
		}
		// a return stage lifts a pod off a far world when its own tank can't
		boolean spare = fuel < cost && far(player.level().dimension()) && PodReturn.packed(player, pod) > 0;
		if (spare) {
			cost = 0;
			thrifty = false;
		}
		if (fuel < cost) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_no_fuel", cost, fuel).withStyle(ChatFormatting.RED));
			return;
		}
		// (0.18.50) the tank's fuel must be fine enough for the world
		int need = PodFuel.needed(index);
		int grade = PodFuel.effective(pod);
		if (!player.isCreative() && grade < need && !spare) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_grade", PodFuel.roman(need), PodFuel.roman(grade))
				.withStyle(ChatFormatting.RED));
			return;
		}
		ResourceKey<Level> from = player.level().dimension();
		if (player.isPassenger()) {
			player.stopRiding();
		}
		if (far(from)) {
			if (spare) {
				PodReturn.spend(player, pod);
			}
			// the spot lifted off from is where the next landing here can be
			PodMarks.lifted(player, Outer.index(player.level(), pod.getX()), pod.blockPosition());
		} else if (from != SpaceFlight.DEEP_SPACE && from != FarwatchHold.LEVEL && !PodBeacons.homeIsBeacon(player)) {
			// a lit landing beacon keeps being home; otherwise it is where this pod stood
			player.setAttached(HOME, new Home(from.identifier().toString(), pod.blockPosition()));
		}
		PodLog.note(player, PodLog.Step.LAUNCHED);
		OPENED.remove(id);
		if (thrifty) {
			com.jaymospowers.power.zfighter.backhome.FarFood.spendThrift(player);
		}
		ZFighterPodTrip.start(player, index, pod, fuel - cost, fuel, auto, towed);
	}

	// ---------------------------------------------------------------- every tick

	private static void tick(MinecraftServer server) {
		long now = server.getTickCount();
		ZFighterPodTrip.tick(server);
		if (now % 10 == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				weigh(player);
			}
		}
		ServerLevel maw = server.getLevel(DESTS[MAW].level());
		if (maw != null && !maw.players().isEmpty()) {
			pull(maw);
		}
		ServerLevel giant = server.getLevel(DESTS[GIANT].level());
		if (giant != null && now % 5 == 0) {
			for (ServerPlayer player : giant.players()) {
				if (player.isAlive() && !player.isSpectator() && player.getY() < GIANT_FALL_Y && !ZFighterPodTrip.flying(player)) {
					thrownBack(giant, player);
				}
			}
		}
		ServerLevel cinder = server.getLevel(DESTS[CINDER].level());
		if (cinder != null && now % 20 == 0) {
			for (ServerPlayer player : cinder.players()) {
				if (player.isAlive() && !player.isCreative() && !player.isSpectator()) {
					player.causeFoodExhaustion(CINDER_EXHAUSTION);
				}
			}
		}
	}

	// ---------------------------------------------------------------- gravity

	/** Gravity and weight for where {@code player} is: the moon and the giant's ring light, Rustfall and Solmere heavy, deep space weightless, everywhere else nothing. */
	private static void weigh(ServerPlayer player) {
		// (a piece of the joined land weighs you as its own world does, more the farther in you are)
		com.jaymospowers.power.zfighter.pangaea.PangaeaRules.Piece piece = com.jaymospowers.power.zfighter.pangaea.PangaeaRules.under(player);
		ResourceKey<Level> where = piece == null ? player.level().dimension() : piece.world();
		double felt = piece == null ? 1.0 : piece.strength();
		boolean moon = where == DESTS[MOON].level();
		boolean rustfall = where == DESTS[RUSTFALL].level();
		boolean giant = where == DESTS[GIANT].level();
		boolean solmere = where == Solmere.LEVEL;
		// (Twain pulls less the nearer the middle)
		double twain = where == DESTS[TWAIN].level() ? com.jaymospowers.power.zfighter.farshore.TwainWeight.pull(player.getY()) - 1.0 : 0.0;
		// (the Farwatch's station and the trade stops have weight of their own)
		boolean deep = where == SpaceFlight.DEEP_SPACE && !com.jaymospowers.power.zfighter.pod.SpaceDecks.sheltered(player);
		// (someone with the Solmeri's Gravitas is at home on heavy ground)
		boolean strong = com.jaymospowers.power.zfighter.solmere.SolmereArms.strong(player), slowed = rustfall && !strong;
		// (the joined land is heavier again than its pieces' own worlds, and a fall there hurts by what it all weighs)
		double land = com.jaymospowers.power.zfighter.pangaea.PangaeaRules.weight(player), own = weight(where);
		set(player, Attributes.GRAVITY, GRAVITY_ID, land != 1.0 ? land - 1.0 + twain * felt : own != 1.0 ? own - 1.0
			: deep ? SpaceFlight.GRAVITY - 1.0 : Outer.weight(player) != 1.0 ? Outer.weight(player) - 1.0 : twain, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		set(player, Attributes.FALL_DAMAGE_MULTIPLIER, FALL_ID, strong ? 0.0 : fallHurts(land) - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		set(player, Attributes.SAFE_FALL_DISTANCE, SAFE_FALL_ID, (moon ? MOON_SAFE_FALL : giant ? GIANT_SAFE_FALL : 0.0) * felt, AttributeModifier.Operation.ADD_VALUE);
		set(player, Attributes.MOVEMENT_SPEED, SPEED_ID, slowed ? RUSTFALL_SPEED * felt : 0.0, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		set(player, Attributes.JUMP_STRENGTH, JUMP_ID, (slowed ? RUSTFALL_JUMP : solmere ? Solmere.JUMP : 0.0) * felt, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
	}

	/** How many times over a fall hurts on joined land that weighs {@code land} times the old: by the weight, up to {@link #MOST_FALL}; light ground breaks no falls this way. */
	public static double fallHurts(double land) {
		return Mth.clamp(land, 1.0, MOST_FALL);
	}

	private static void set(ServerPlayer player, Holder<Attribute> attribute, Identifier id, double amount, AttributeModifier.Operation operation) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		if (amount != 0.0) {
			AttributeModifier current = instance.getModifier(id);
			if (current == null || current.amount() != amount) {
				instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, operation));
			}
		} else if (instance.hasModifier(id)) {
			instance.removeModifier(id);
		}
	}

	// ---------------------------------------------------------------- off the edge of the ring

	/**
	 * Fallen off the ring toward the giant: its winds throw {@code player} back up onto the nearest drift (or beside the pod, if
	 * no drift is near), hurt and shaken.
	 */
	private static void thrownBack(ServerLevel giant, ServerPlayer player) {
		BlockPos at = nearestDrift(giant, player.getBlockX(), player.getBlockZ());
		if (at == null) {
			at = pad(giant, DESTS[GIANT]).south(2);
		}
		player.teleportTo(giant, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, java.util.Set.of(), player.getYRot(), player.getXRot(), true);
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
		player.syncVelocity = true;
		if (!player.isCreative()) {
			player.hurtServer(giant, giant.damageSources().fall(), GIANT_FALL_DAMAGE);
		}
		giant.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.PLAYERS, 1.0F, 0.6F);
		Shakes.send(player, 0.7F, player.position());
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.space_giant_winds").withStyle(ChatFormatting.AQUA));
	}

	/** The top of the nearest drift to column (x, z) in loaded chunks, searched in rings out to {@link #GIANT_CATCH_RANGE}, or null. */
	private static @Nullable BlockPos nearestDrift(ServerLevel level, int x, int z) {
		for (int r = 0; r <= GIANT_CATCH_RANGE; r += 4) {
			for (int dx = -r; dx <= r; dx += 4) {
				for (int dz = -r; dz <= r; dz += 4) {
					if (Math.max(Math.abs(dx), Math.abs(dz)) != r || level.getChunkSource().getChunkNow((x + dx) >> 4, (z + dz) >> 4) == null) {
						continue;
					}
					int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
					if (top > GIANT_FALL_Y + 8) {
						return new BlockPos(x + dx, top, z + dz);
					}
				}
			}
		}
		return null;
	}

	// ---------------------------------------------------------------- the broken world's pull

	/** The middle of the Maw's broken world: its heart, where the pull draws to and the tide throws out from. */
	static Vec3 mawHeart() {
		return new Vec3(0.5, MAW_Y + 2.5, 0.5);
	}

	/** The Maw's slow pull on everyone in it, and the tide at its heart. */
	private static void pull(ServerLevel maw) {
		Vec3 middle = mawHeart();
		for (ServerPlayer player : maw.players()) {
			if (!player.isAlive() || player.isSpectator() || player.getAbilities().flying || ZFighterPodTrip.flying(player)) {
				continue;
			}
			Vec3 to = middle.subtract(player.position().add(0.0, player.getBbHeight() * 0.5, 0.0));
			double distance = to.length();
			if (distance > MAW_PULL_RANGE || distance < 0.01) {
				continue;
			}
			Vec3 direction = to.scale(1.0 / distance);
			if (distance < MAW_TIDE_RANGE) {
				// the tide: thrown out, hurt
				player.setDeltaMovement(direction.scale(-MAW_TIDE_PUSH).add(0.0, 0.25, 0.0));
				player.syncVelocity = true;
				if (maw.getGameTime() % 10 == 0 && !player.isCreative()) {
					player.hurtServer(maw, maw.damageSources().magic(), MAW_TIDE_DAMAGE);
					maw.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.PLAYERS, 0.6F, 0.5F);
					Shakes.send(player, 0.9F, middle);
				}
				continue;
			}
			double share = 1.0 - distance / MAW_PULL_RANGE;
			double pull = MAW_PULL_FAR + (MAW_PULL_NEAR - MAW_PULL_FAR) * share * share;
			player.setDeltaMovement(player.getDeltaMovement().add(direction.scale(pull)));
			player.syncVelocity = true;
			if (maw.getGameTime() % 40 == 0) {
				Shakes.send(player, 0.08F + (float)share * 0.2F, middle);
			}
		}
	}

	// ---------------------------------------------------------------- arriving

	/** Down on {@code dest} (null: home): told where, weighed for the place, and any mission there spoken of. */
	static void arrived(ServerPlayer player, @Nullable Dest dest) {
		player.sendOverlayMessage(Component.translatable(dest == null ? "message.jaymospowers.space_home" : "message.jaymospowers.space_landed",
			Component.translatable("space.jaymospowers.dest." + (dest == null ? "home" : dest.key()))).withStyle(ChatFormatting.AQUA));
		weigh(player);
		NEXT_LAUNCH.put(player.getUUID(), player.level().getGameTime() + COOLDOWN_TICKS);
		PodLog.note(player, dest == null ? PodLog.Step.RETURNED : PodLog.Step.LANDED);
		ZFighterSpaceMissions.arrived(player);
		ZFighterPatrol.arrived(player, dest);
		if (dest != null) {
			ZFighterAtlas.landed(player, dest);
		}
	}

	// ---------------------------------------------------------------- the landing pad

	/**
	 * The place's pad: where its pod stands. Found and built the first time (or again, if the pod is gone), then kept. The Maw's
	 * is always at {@link #MAW_PAD_X}, {@link #MAW_Y} (a pad saved anywhere else is from before the Maw was remade, and left behind).
	 */
	static BlockPos pad(ServerLevel level, Dest dest) {
		return pad(level, dest, true);
	}

	/**
	 * The same; {@code withPod} false when a pod is about to come down on it (a trip that found nowhere else to land), so the
	 * pad isn't given a pod of its own as well: that was the second pod standing beside the one you flew in.
	 */
	static BlockPos pad(ServerLevel level, Dest dest, boolean withPod) {
		if (dest == DESTS[SOLMERE]) {
			// nothing of ours is built in the homeland
			return Solmere.landing(level);
		}
		BlockPos saved = level.getAttached(PAD);
		BlockPos fixed = dest.kind() == Kind.WRECKS ? new BlockPos(MAW_PAD_X, MAW_Y, 0) : null;
		if (saved != null && (fixed == null || saved.equals(fixed))) {
			level.getChunk(saved.getX() >> 4, saved.getZ() >> 4);
			if (!withPod || podStands(level, saved)) {
				return saved;
			}
		}
		BlockPos spot = fixed != null ? fixed : saved != null ? saved : dest == DESTS[REEF] ? com.jaymospowers.power.web.reef.ReefLand.landing(level)
			: dest == DESTS[DIMMET] ? DimmetLand.landing(level) : find(level, dest);
		build(level, dest, spot, withPod);
		level.setAttached(PAD, spot);
		if (dest.kind() == Kind.WRECKS) {
			MawWorld.build(level);
		}
		return spot;
	}

	/**
	 * New chunks one search for ground may make. Making a chunk holds the server thread till it's done, which on the Steam
	 * Deck can be seconds a chunk, and the searches here tried 24-40 random spots in land nobody had seen.
	 */
	static final int NEW_CHUNKS = 6;

	/** Whether (x, z)'s chunk is there to look at: made ones always; one not yet made only while {@code made[0]} lasts. */
	static boolean reach(ServerLevel level, int x, int z, int[] made) {
		if (level.getChunkSource().getChunkNow(x >> 4, z >> 4) != null) {
			return true;
		}
		// (Andy: "avoid oceans for spawns") land the seed says will be under water isn't made only to be passed over
		if (made[0] <= 0 || Boolean.FALSE.equals(foreseenDry(level, x, z))) {
			return false;
		}
		made[0]--;
		level.getChunk(x >> 4, z >> 4);
		return true;
	}

	/** A flat place of this world to stand: the surface, or a floor in the forge's caves. Falls back to the middle of the map. */
	private static BlockPos find(ServerLevel level, Dest dest) {
		int[] made = {NEW_CHUNKS};
		for (int i = 0; i < SEARCH_TRIES; i++) {
			double angle = i * 2.399963;
			double distance = i == 0 ? 0.0 : SEARCH_STEP * (1.0 + i / 6.0);
			int x = (int)Math.round(Math.cos(angle) * distance);
			int z = (int)Math.round(Math.sin(angle) * distance);
			if (!reach(level, x, z, made)) {
				continue;
			}
			BlockPos spot = dest.kind() == Kind.FORGE ? forgeFloor(level, x, z) : surface(level, x, z);
			if (spot != null) {
				return spot;
			}
		}
		if (dest.kind() == Kind.FORGE) {
			level.getChunk(0, 0);
			return new BlockPos(0, 80, 0);
		}
		BlockPos land = farLand(level);
		if (land != null) {
			return land;
		}
		level.getChunk(0, 0);
		int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, 0, 0);
		// a world with no ground under the middle (the giant's ring): the pad is built hanging in the air at the drifts' height
		return new BlockPos(0, top > level.getMinY() + 4 ? top : GIANT_PAD_Y, 0);
	}

	/**
	 * Whether the top of the ground at (x, z) will be dry once its chunk is made, read from the seed as /locate reads land,
	 * without making or loading anything: the world generator's own column of blocks there (land, sea, lakes; not yet trees
	 * or buildings). True for dry ground, false for water or lava on top, null when the seed shows no ground there (the giant's
	 * ring, whose drifts aren't in the noise) or the generator can't say.
	 */
	static @Nullable Boolean foreseenDry(ServerLevel level, int x, int z) {
		try {
			Stacked.Ground ground = Stacked.ground(level, level.dimension());
			NoiseColumn blocks = ground.generator().getBaseColumn(x, z, ground.heights(), ground.randomState());
			for (int y = ground.heights().getMaxY(); y >= ground.heights().getMinY(); y--) {
				BlockState state = blocks.getBlock(y);
				if (!state.isAir()) {
					return state.getFluidState().isEmpty();
				}
			}
			return null;
		} catch (RuntimeException e) {
			JaymosPowers.LOGGER.debug("Couldn't read the ground at {}, {} from the seed", x, z, e);
			return null;
		}
	}

	/**
	 * (Andy, set down in the sea: "avoid oceans for spawns") When nothing near the middle of a world was dry ground: the
	 * nearest land the seed shows, looked for in rings out to {@link #FAR_LAND} (read, not made), and only the chunks of a
	 * spot that reads dry made, at most {@link #FAR_LAND_MADE} spots. Null if the seed shows none (an all-sea world).
	 */
	private static @Nullable BlockPos farLand(ServerLevel level) {
		return farLand(level, 0, 0);
	}

	/** {@link #farLand(ServerLevel)} searched in rings round (centreX, centreZ) instead of the world's middle (a remembered landing spot). */
	static @Nullable BlockPos farLand(ServerLevel level, int centreX, int centreZ) {
		int madeSpots = 0;
		for (int r = FAR_LAND_STEP; r <= FAR_LAND && madeSpots < FAR_LAND_MADE; r += FAR_LAND_STEP) {
			int around = Math.max(8, (int)(2.0 * Math.PI * r / FAR_LAND_STEP));
			for (int i = 0; i < around && madeSpots < FAR_LAND_MADE; i++) {
				double angle = i * 2.0 * Math.PI / around;
				int x = centreX + (int)Math.round(Math.cos(angle) * r);
				int z = centreZ + (int)Math.round(Math.sin(angle) * r);
				if (!Boolean.TRUE.equals(foreseenDry(level, x, z))) {
					continue;
				}
				madeSpots++;
				for (int dx = -PAD_RADIUS; dx <= PAD_RADIUS; dx += PAD_RADIUS * 2) {
					for (int dz = -PAD_RADIUS; dz <= PAD_RADIUS; dz += PAD_RADIUS * 2) {
						level.getChunk((x + dx) >> 4, (z + dz) >> 4);
					}
				}
				BlockPos spot = surface(level, x, z);
				if (spot != null) {
					return spot;
				}
				BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
				if (top.getY() > level.getMinY() + 4 && level.getBlockState(top.below()).getFluidState().isEmpty()) {
					return top;
				}
			}
		}
		return null;
	}

	/**
	 * Whether a pod stands on the pad at {@code saved}. While the chunk's entities are still being read from the save (they
	 * come in after its blocks), the pod built there is taken to be there: looking too soon found none, and a second was built.
	 */
	private static boolean podStands(ServerLevel level, BlockPos saved) {
		if (level.getBlockState(saved).is(POD)) {
			return true;
		}
		boolean loaded = true;
		for (int dx = -PAD_RADIUS; dx <= PAD_RADIUS; dx += PAD_RADIUS * 2) {
			for (int dz = -PAD_RADIUS; dz <= PAD_RADIUS; dz += PAD_RADIUS * 2) {
				loaded &= level.areEntitiesLoaded(ChunkPos.pack(new BlockPos(saved.getX() + dx, saved.getY(), saved.getZ() + dz)));
			}
		}
		return !loaded || !level.getEntitiesOfClass(PodEntity.class, new AABB(saved).inflate(PAD_RADIUS)).isEmpty();
	}

	/** A flat spot of open ground at column (x, z) for a pad (no water under it, no steep slope across it), or null. */
	public static @Nullable BlockPos surface(ServerLevel level, int x, int z) {
		int low = Integer.MAX_VALUE;
		int high = Integer.MIN_VALUE;
		int y = 0;
		// (a pad over a chunk not yet made is no ground: never make one on the server thread)
		for (int dx = -PAD_RADIUS; dx <= PAD_RADIUS; dx += PAD_RADIUS) {
			for (int dz = -PAD_RADIUS; dz <= PAD_RADIUS; dz += PAD_RADIUS) {
				if (level.getChunkSource().getChunkNow((x + dx) >> 4, (z + dz) >> 4) == null) {
					return null;
				}
			}
		}
		for (int dx = -PAD_RADIUS; dx <= PAD_RADIUS; dx += PAD_RADIUS) {
			for (int dz = -PAD_RADIUS; dz <= PAD_RADIUS; dz += PAD_RADIUS) {
				int height = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz);
				BlockState below = level.getBlockState(new BlockPos(x + dx, height - 1, z + dz));
				if (!below.getFluidState().isEmpty() || height <= level.getMinY() + 4) {
					return null;
				}
				low = Math.min(low, height);
				high = Math.max(high, height);
				if (dx == 0 && dz == 0) {
					y = height;
				}
			}
		}
		return high - low <= PAD_SLOPE ? new BlockPos(x, y, z) : null;
	}

	static @Nullable BlockPos forgeFloor(ServerLevel level, int x, int z) {
		for (int y = 116; y > 36; y--) {
			BlockPos feet = new BlockPos(x, y, z);
			BlockState floor = level.getBlockState(feet.below());
			if (floor.isSolidRender() && floor.getFluidState().isEmpty() && level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir()
				&& level.getBlockState(feet.above(2)).isAir() && noLava(level, feet)) {
				return feet;
			}
		}
		return null;
	}

	private static boolean noLava(ServerLevel level, BlockPos feet) {
		for (int dx = -PAD_RADIUS - 1; dx <= PAD_RADIUS + 1; dx++) {
			for (int dz = -PAD_RADIUS - 1; dz <= PAD_RADIUS + 1; dz++) {
				for (int dy = -2; dy <= 2; dy++) {
					if (!level.getBlockState(feet.offset(dx, dy, dz)).getFluidState().isEmpty()) {
						return false;
					}
				}
			}
		}
		return true;
	}

	/** The pad: a floor of {@link Dest#floor}, a lamp at each corner, the air above cleared, and a pod (a complete one, no fuel) in the middle. */
	/** (Tiv, from {@link ZFighterStarts}) A Maw salvager's deck of their own at {@code spot}: a pad and its pod, as the Maw's own. */
	static void deck(ServerLevel level, Dest dest, BlockPos spot) {
		build(level, dest, spot, true);
	}

	private static void build(ServerLevel level, Dest dest, BlockPos spot, boolean withPod) {
		for (int dx = -PAD_RADIUS; dx <= PAD_RADIUS; dx++) {
			for (int dz = -PAD_RADIUS; dz <= PAD_RADIUS; dz++) {
				boolean corner = Math.abs(dx) == PAD_RADIUS && Math.abs(dz) == PAD_RADIUS;
				BlockPos floor = spot.offset(dx, -1, dz);
				level.setBlock(floor, (corner ? dest.light() : dest.floor()).defaultBlockState(), Block.UPDATE_CLIENTS);
				BlockPos under = floor.below();
				BlockState underState = level.getBlockState(under);
				if (dest.kind() != Kind.WRECKS && (underState.isAir() || !underState.getFluidState().isEmpty())) {
					level.setBlock(under, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
				}
				for (int up = 0; up <= 4; up++) {
					BlockPos at = spot.offset(dx, up, dz);
					if (!level.getBlockState(at).isAir() && !level.getBlockState(at).is(Blocks.BEDROCK)) {
						level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
					}
				}
			}
		}
		if (withPod) {
			PodEntity.spawn(level, Vec3.atBottomCenterOf(spot), true, 0);
		}
	}
}
