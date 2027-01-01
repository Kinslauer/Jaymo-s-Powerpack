package com.jaymoskingdoms.sailing;

import com.jaymoskingdoms.JaymosKingdoms;
import io.netty.buffer.ByteBuf;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.InterpolationHandler;
import net.minecraft.world.entity.LinearInterpolationHandler;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.7) A ship built from blocks, under sail. Every block joined to a {@link HelmBlock} leaves the world and sails
 * as one piece: drawn block for block, floating as deep as its weight against the water its hull keeps out ({@link Hull}),
 * driven by its sails and steered from the helm (W/S set the sails, A/D the rudder). You can walk its decks while it
 * sails ({@link Ships#collisions}), open the chests in its hold, and sneak at the helm to drop anchor: it swings to the
 * nearest straight heading and becomes blocks again.
 *
 * <p>Its blocks are kept in its own frame: x across (to port, the ship's left, is +x), y up from the keel, z along it
 * (forward is +z), the column amidships (halfway along its length and beam) at x = z = 0, about which it turns. The
 * entity's position is that column's middle at the keel.
 */
public final class Ship extends Entity {
	/**
	 * The most blocks one ship may hold, and its longest side: room for Jaki's galleon, Moog's long ship (about 6,000
	 * blocks, 83 long) and Towns and Towers' pillager ship (7,099 with her sails).
	 */
	static final int MOST_BLOCKS = 10000, LONGEST = 96;
	/** The most blocks of a ship borne up whatever her cloth ({@link Crew#lifted}): the Solmeri's great ship has 11,500. */
	static final int MOST_BLOCKS_LIFTED = 12000;
	/** Top speed (blocks/tick): per block of waterline, per (square root of) sail, its paddling speed with no sails, and the most. */
	static final double PER_LENGTH = 0.04, PER_SAIL = 0.1, PADDLE = 0.05, FASTEST = 0.8;
	/** How quickly it gathers or loses way (a share of the gap a tick), and its sails set or furled (a share a tick). */
	static final double GATHER = 0.015, SAIL_RATE = 0.02;
	/** Its best turn (degrees/tick), for a ship this long or shorter; longer ones turn slower. */
	static final float TURN = 2.5F, NIMBLE_LENGTH = 12.0F;
	/**
	 * (0.7.260) Warped off (a crew's captain, lying stuck: her boats out with a kedge, hauling her astern): how fast she
	 * goes, and how quickly she gathers that way.
	 */
	static final double KEDGE = 0.09, KEDGE_GATHER = 0.08;
	/** (0.7.307) How fast her way comes off her riding at anchor (share a tick). */
	static final double RIDING_GATHER = 0.25;
	/** How quickly she loses her way with something holding her hull. */
	static final double HELD_GATHER = 0.35;
	/** (0.7.285) The least a crew at her sweeps rows her (blocks a tick), however heavy she is. */
	static final double CREW_SWEEPS = 0.07;
	/** How far (blocks) it may be nudged to find room to drop anchor. */
	static final int NUDGE = 2;
	/** Slower than this (blocks/tick) it lies still enough to drop anchor. */
	static final double STILL = 0.05;
	private static final Rotation[] QUARTERS = {Rotation.NONE, Rotation.CLOCKWISE_90, Rotation.CLOCKWISE_180, Rotation.COUNTERCLOCKWISE_90};
	/** How fast it settles to its waterline (share of the gap a tick, and the most a tick). */
	static final double SETTLE = 0.12, SETTLE_MOST = 0.08;
	/** With no one aboard for this long (ticks), it anchors itself. */
	static final int ADRIFT = 100;
	/** How near a player must be to use a block of it. */
	static final double REACH = 7.0;
	/**
	 * (0.7.18) Rowing: her speed per (square root of) oar, held back by her weight per this much, the fastest oars take
	 * her, backing water's share of that, how long a stroke takes (ticks), and what it takes out of the one rowing (food
	 * exhaustion a tick).
	 */
	static final double ROW_PER_OAR = 0.12, ROW_MASS = 20.0, ROW_FASTEST = 0.22, ROW_BACK = 0.5;
	public static final int STROKE = 30;
	static final float ROW_TIRE = 0.008F;
	/**
	 * (0.7.18) Holed by round shot: how far round where it strikes her blocks are smashed out, the share of those that
	 * wash up as items, how fast she goes down once she can't float (blocks a tick), and the longest she takes to reach
	 * the bottom (ticks) before she's laid there as a wreck.
	 */
	static final double HOLE = 1.3, SINK = 0.03;
	/** (0.7.490) How far round chain shot tears her sails (blocks). */
	static final double CHAIN_REACH = 2.2;
	static final float SALVAGE = 0.25F;
	static final int SINKING_MOST = 600;
	/** (0.7.18) A broadside fires the guns pointing within this of where you look (a cosine), this many ticks apart. */
	static final double BROADSIDE_ARC = 0.5;
	/** (0.7.28) How often (ticks) its torches and lanterns move their light along with it. */
	static final int LIGHT_EVERY = 2;
	static final int BROADSIDE_GAP = 3;
	/**
	 * A balloon ship ({@link Hull#airworthy}) in the air: how fast she climbs or comes down (blocks a tick, Space and
	 * Sprint at her wheel), the most she makes per block of her length, and how near the top of the sky she may go.
	 */
	static final double CLIMB = 0.12, AIR_PER_LENGTH = 0.045;
	/** The least of the wind a balloon catches, whatever her heading. */
	static final float AIR_CATCH = 0.5F;
	static final int SKY_HEADROOM = 4;
	/** A balloon shot out of the air: the fastest she falls (blocks a tick), and how quickly she gathers that (a tick). */
	static final double FALL = 0.45, FALL_GATHER = 0.01;
	/** A ship borne up under a bag falls with less than this share of its cloth left; an arrow through it tears this far round, a burning one this. */
	static final double BAG_KEPT = 2.0 / 3.0, TEAR = 0.6, TEAR_BURNING = 1.6;
	/** What has flown through a bag already, and torn it. */
	private static final java.util.Set<Entity> TORE = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
	/**
	 * Nobody at her wheel (her helmsman fallen, or her wheel let go): how fast she drifts on the wind at sea and in the air
	 * (blocks a tick, at a fresh wind), and how fast a balloon lets down till she lies on the ground or the water (blocks a tick).
	 */
	static final double DRIFT_SEA = 0.02, DRIFT_AIR = 0.05, LET_DOWN = 0.008;
	/** How hard the wind at her height (layers and gusts, {@link Winds#aloft}) pushes a balloon ship that is under way (blocks a tick, at a fresh wind). */
	static final double LAYER_PUSH = 0.012;

	/**
	 * A star ship ({@link StarEngineBlock}) in a world's air: how fast she cruises and goes under boost (blocks a tick, W and
	 * Sprint), how fast her engine gets her there (a tick), how much of her way she keeps with it off, how fast she rises on
	 * Space, how hard S slows her and how fast she lets herself down on it once she's still, how fast she can turn (degrees a
	 * tick; a longer ship than this slower) and the steepest she climbs or dives. Her deck stays level whatever she does.
	 */
	static final double STAR_CRUISE = 0.95, STAR_BOOST = 2.2, STAR_PUSH = 0.03, STAR_BOOST_PUSH = 0.07, STAR_KEEPS = 0.985, STAR_RISE = 0.45, STAR_BRAKE = 0.92, STAR_DOWN = 0.16;
	static final float STAR_TURN = 2.4F, STAR_LENGTH = 28.0F, STAR_STEEP = 60.0F;
	/** Faster than this her move is looked at in halves, so she never passes through anything (blocks a tick). */
	static final double STAR_HALVES = 0.9;
	/** With more than this share of her blocks shot away her engine can't hold her up. */
	static final double STAR_BROKEN = 0.45;

	/**
	 * Where something stands on a star ship's deck, in her frame: sent to everyone near, whose games draw them there however
	 * fast she goes. {@code ship} is her entity's number.
	 */
	public record OnDeck(int ship, float x, float y, float z) {
		public static final StreamCodec<ByteBuf, OnDeck> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.INT, OnDeck::ship,
			ByteBufCodecs.FLOAT, OnDeck::x, ByteBufCodecs.FLOAT, OnDeck::y, ByteBufCodecs.FLOAT, OnDeck::z, OnDeck::new);
	}

	public static final AttachmentType<OnDeck> DECK = AttachmentRegistry.create(JaymosKingdoms.id("star_deck"),
		builder -> builder.syncWith(OnDeck.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/** One block of the ship, in its own frame. */
	public record Piece(int state, int x, int y, int z) {
		public static final StreamCodec<ByteBuf, Piece> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Piece::state,
			ByteBufCodecs.VAR_INT, Piece::x, ByteBufCodecs.VAR_INT, Piece::y, ByteBufCodecs.VAR_INT, Piece::z, Piece::new);

		public BlockState blockState() {
			return Block.stateById(this.state);
		}
	}

	public static final AttachmentType<List<Piece>> PIECES = AttachmentRegistry.create(JaymosKingdoms.id("ship_pieces"),
		builder -> builder.syncWith(Piece.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));
	/**
	 * (0.7.42) Where one of a ship's crew stands aboard her, in her frame (set on the crewman, kept and sent to everyone):
	 * crewmen ride the ship, each at their station, so they stay at their guns and the helm wherever she sails.
	 */
	public static final AttachmentType<Vec3> SEAT = AttachmentRegistry.create(JaymosKingdoms.id("ship_seat"),
		builder -> builder.persistent(Vec3.CODEC).syncWith(Vec3.STREAM_CODEC, AttachmentSyncPredicate.all()));
	/**
	 * What her client needs to draw the block entities aboard that have a look of their own (a sign's words, a banner's
	 * pattern): each one's piece and the data its block sends to players ashore. Kept and sent to everyone.
	 */
	public record Shown(int piece, CompoundTag tag) {
		public static final StreamCodec<ByteBuf, Shown> STREAM_CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Shown::piece,
			ByteBufCodecs.COMPOUND_TAG, Shown::tag, Shown::new);
	}

	/**
	 * How deep she sits (blocks from her bottom) when the world made her solid below her deck, as Moog's boats are: the
	 * lines she was laid on, which she keeps ({@link Hull}). Kept and sent to everyone; none for a ship anyone built.
	 */
	public static final AttachmentType<Float> LINES = AttachmentRegistry.create(JaymosKingdoms.id("ship_lines"),
		builder -> builder.persistent(com.mojang.serialization.Codec.FLOAT).syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.all()));
	/**
	 * On the level: the helms (packed, as text) of boats the world made, and of ships with {@link #LINES} anchored there,
	 * each with her lines ({@link #AS_SHE_LIES}: taken from where she lies when she casts off).
	 */
	static final AttachmentType<Map<String, Float>> LAID = AttachmentRegistry.create(JaymosKingdoms.id("laid_lines"),
		builder -> builder.persistent(com.mojang.serialization.Codec.unboundedMap(com.mojang.serialization.Codec.STRING, com.mojang.serialization.Codec.FLOAT)));
	public static final float AS_SHE_LIES = -1.0F;
	/**
	 * On each level: the helm (packed) of a boat the world made → the box she is cast off within. A ship moored among
	 * other pieces of the same place (a raft town's ships, joined to its floating walks, {@link com.jaymoskingdoms.TidalTowns})
	 * takes only her own blocks when she casts off, not the walks and the rest of the town.
	 */
	static final AttachmentType<Map<String, net.minecraft.world.level.levelgen.structure.BoundingBox>> BOUNDS = AttachmentRegistry.create(
		JaymosKingdoms.id("ship_bounds"), builder -> builder.persistent(com.mojang.serialization.Codec.unboundedMap(com.mojang.serialization.Codec.STRING,
			net.minecraft.world.level.levelgen.structure.BoundingBox.CODEC)));
	public static final AttachmentType<List<Shown>> SHOWN = AttachmentRegistry.create(JaymosKingdoms.id("ship_shown"),
		builder -> builder.syncWith(Shown.STREAM_CODEC.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));
	/** (0.7.42) The most crew aboard one ship. */
	public static final int MOST_CREW = 24;

	/**
	 * (0.7.42) What sails a crewed ship ({@link Crew}) when no player is at her wheel: Jaymo's Kingdoms' pirates, navies and
	 * merchantmen ({@code com.jaymoskingdoms.Corsairs}). Called on the server only.
	 */
	public interface Captaincy {
		/** Her helm this tick (as a player's keys would set it), or null if nobody is steering her (her captain is gone). */
		@Nullable Input helm(ServerLevel level, Ship ship, Crew crew);

		/** She's going down, holed by {@code by} (her crew go down with her). */
		void foundering(ServerLevel level, Ship ship, Crew crew, @Nullable Entity by);

		/** {@code player} opens her hold: per player, what's theirs to take (null: it isn't theirs yet, and they're told why). */
		@Nullable Container hold(ServerLevel level, Ship ship, Crew crew, ServerPlayer player);
	}

	public static @Nullable Captaincy captaincy;

	/** Who flies a balloon ship that has no pilot and no sea crew (the sky folk's ferries). */
	public interface Skyfaring {
		/** Her helm this tick, or null if she isn't one of theirs (she drifts, then moors herself where she is). */
		@Nullable Input helm(ServerLevel level, Ship ship);

		/** Her wheel is theirs while she flies (no player may take it), as a steam town's airship's is. */
		default boolean keepsWheel(Ship ship) {
			return false;
		}
	}

	public static @Nullable Skyfaring skyfaring;

	/**
	 * Who sails a ship with no crew of her own when no player has her wheel: someone her owner has put at the helm
	 * ({@code com.jaymoskingdoms.Helmsmen}: a hired sea captain, or one of their own companions).
	 */
	public interface Helmsmanship {
		/** Her helm this tick, or null if nobody is posted at her wheel. */
		@Nullable Input helm(ServerLevel level, Ship ship);

		/** Whether somebody is posted at her wheel (she isn't anchored by a player stepping away from it). */
		boolean posted(Ship ship);
	}

	public static @Nullable Helmsmanship helmsmanship;

	public static EntityType<Ship> TYPE;
	/** The client's part each tick (carrying you with the deck), set by the client. */
	public static Consumer<Ship> clientTick = ship -> {
	};

	private @Nullable Hull hull;
	private @Nullable List<Piece> hullOf;
	private float hullLines = Float.NaN;
	/** Server: how far its sails are set (0 furled to 1 full), its way (blocks/tick) and its turn (degrees/tick). */
	private double sail, speed;
	private static final EntityDataAccessor<Float> SET = SynchedEntityData.defineId(Ship.class, EntityDataSerializers.FLOAT);
	/** (0.7.18) Whether she's rowing: 1 ahead, -1 astern, 0 not. */
	private static final EntityDataAccessor<Byte> ROWING = SynchedEntityData.defineId(Ship.class, EntityDataSerializers.BYTE);
	/** (0.7.18) Whether she's going down (her hold's flooded). */
	private static final EntityDataAccessor<Boolean> FOUNDERING = SynchedEntityData.defineId(Ship.class, EntityDataSerializers.BOOLEAN);
	/** How many blocks of water lie in her hold ({@link Flooding}: a raised wreck's, till it's pumped out). */
	private static final EntityDataAccessor<Integer> FLOODED = SynchedEntityData.defineId(Ship.class, EntityDataSerializers.INT);
	/** How her star engine burns: 0 she isn't flying on one, 1 hanging still, 2 under way, 3 under boost. */
	private static final EntityDataAccessor<Byte> STAR = SynchedEntityData.defineId(Ship.class, EntityDataSerializers.BYTE);
	/** Server: a star ship's way (blocks a tick), how many blocks she cast off with, and what is on her deck now. */
	private Vec3 starWay = Vec3.ZERO;
	private int whole;
	/** Server: how much cloth her bag had when she cast off ({@link Hull#cloth}), and whether she's borne up whatever it weighs, crewed or not. */
	private int bag;
	private boolean borne;
	private @Nullable Vec3 stepsOff;
	private final java.util.Set<Entity> onDeck = new java.util.HashSet<>();
	/** (0.7.18) Server: ticks since she began to go down (0: afloat), and the guns of a broadside still to fire (piece, tick). */
	private int sinking;
	/** A balloon ship in the air: the height her keel is making for (NaN: she isn't flying). */
	private double aloft = Double.NaN;
	private final List<int[]> volley = new ArrayList<>();
	/** (0.7.490) Guns run back by their recoil: {piece index, tick they're run out again}. */
	private final List<long[]> recoiled = new ArrayList<>();
	private float turn;
	private int adrift;
	/** Server: a balloon come to rest on something under her (she can sink no further). */
	private boolean settled;
	/**
	 * Server: her helmsman fell at her wheel (a player pilot killed or downed there, or her own fliers' captain): she drifts on
	 * the wind, a balloon sinking, till someone takes her wheel. A ship simply stepped off isn't let go: she anchors as before.
	 */
	private boolean letGo;
	/**
	 * Server: ticks her engine stays jammed (a tuning key's, {@code com.jaymoskingdoms.GunJams}): in the air nobody can
	 * steer her, she drifts and lets down, and her guns misfire.
	 */
	private int jammed;
	/** Server: the player at her wheel last tick (to tell a helmsman fallen from one stepping off). */
	private java.util.@Nullable UUID lastPilot;
	/** (0.7.260) Server: ticks still to warp her off astern ({@link #kedge}). */
	private int kedging;
	/** (0.7.307) Server: ticks still to ride at anchor out at sea ({@link #rideAtAnchor}). */
	private int riding;
	/** Server: ticks still held fast by something under her ({@link #holdFast}). */
	private int heldFast;
	/**
	 * (0.7.28) Server: where its torches and lanterns light the world as it sails, and how brightly. The game doesn't light
	 * the world from an entity, so each one aboard leaves an invisible light block in the world cell it's passing
	 * through, moved as the ship moves and taken up when it anchors, sinks or unloads.
	 */
	private final it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap lit = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
	/** Server: the block entities aboard (chests and the like), by piece. */
	private final Map<Integer, BlockEntity> cargo = new HashMap<>();
	private final Map<Integer, CompoundTag> cargoTags = new HashMap<>();
	private boolean registered;
	/** (0.7.42) Her crew, if she has one (a pirate, a navy's warship, a merchantman); null for a ship players built and sail. */
	public @Nullable Crew crew;
	/** (0.7.42) Server: who last holed her, and how fast she's moving over the ground (blocks a tick, x and z). */
	private java.util.@Nullable UUID holedBy;
	private Vec3 drift = Vec3.ZERO;
	/** (0.7.206) Pulls on her from outside (a harpoon line to a whale: whaling), taken up at her next move (blocks this tick). */
	private Vec3 towed = Vec3.ZERO;
	/** Client: how far it heels over in its turns (degrees, now and last tick). */
	public float heel, heelO;

	public Ship(EntityType<? extends Ship> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("ship"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Ship>of(Ship::new, MobCategory.MISC)
			.noLootTable()
			// (a hull on lava is never on fire herself: it's her timbers that keep it out)
			.fireImmune()
			.sized(1.0F, 1.0F)
			.clientTrackingRange(12)
			.updateInterval(1)
			.build(key));
	}

	// ---- its frame ----

	/** Its blocks, worked out (null while it has none). */
	public @Nullable Hull hull() {
		List<Piece> pieces = this.getAttached(PIECES);
		if (pieces == null || pieces.isEmpty()) {
			return null;
		}
		Float laid = this.getAttached(LINES);
		float lines = laid == null ? Float.NaN : laid;
		if (this.hull == null || this.hullOf != pieces || Float.compare(this.hullLines, lines) != 0) {
			this.hull = new Hull(pieces, lines);
			this.hullOf = pieces;
			this.hullLines = lines;
			// (the box is otherwise only measured as she moves: one hanging still would stay a block wide, and hold nobody)
			this.setBoundingBox(this.makeBoundingBox(this.position()));
		}
		return this.hull;
	}

	/** A point in its frame, in the world, with it at {@code at} turned {@code yaw}. */
	public static Vec3 toWorld(double x, double y, double z, Vec3 at, float yaw) {
		float c = Mth.cos(yaw * Mth.DEG_TO_RAD), s = Mth.sin(yaw * Mth.DEG_TO_RAD);
		return new Vec3(at.x + x * c - z * s, at.y + y, at.z + x * s + z * c);
	}

	/** A point in the world, in its frame, with it at {@code at} turned {@code yaw}. */
	public static Vec3 toLocal(double wx, double wy, double wz, Vec3 at, float yaw) {
		float c = Mth.cos(yaw * Mth.DEG_TO_RAD), s = Mth.sin(yaw * Mth.DEG_TO_RAD);
		double dx = wx - at.x, dz = wz - at.z;
		return new Vec3(dx * c + dz * s, wy - at.y, -dx * s + dz * c);
	}

	public Vec3 toWorld(double x, double y, double z) {
		return toWorld(x, y, z, this.position(), this.getYRot());
	}

	public Vec3 toLocal(Vec3 world) {
		return toLocal(world.x, world.y, world.z, this.position(), this.getYRot());
	}

	/** Whether a point (in its frame) is aboard: over its decks, up to a little above its highest block. */
	public boolean aboard(Vec3 local, double margin) {
		Hull h = this.hull();
		return h != null && local.x > h.minX - 0.5 - margin && local.x < h.maxX + 0.5 + margin && local.z > h.minZ - 0.5 - margin
			&& local.z < h.maxZ + 0.5 + margin && local.y > h.minY - 0.5 && local.y < h.maxY + 3.0;
	}

	@Override
	protected AABB makeBoundingBox(Vec3 pos) {
		Hull h = this.hull;
		if (h == null) {
			return super.makeBoundingBox(pos);
		}
		return new AABB(pos.x - h.radius, pos.y + h.minY, pos.z - h.radius, pos.x + h.radius, pos.y + h.maxY + 1.5, pos.z + h.radius);
	}

	/**
	 * (lag fix) The vanilla fluid check reads every block in the bounding box each tick, and a ship's box is her whole
	 * hull square (a cargo ship's is tens of thousands of blocks): a few moored ships took an eighth of the server's
	 * tick. A ship keeps her own waterline, so she skips it.
	 */
	@Override
	protected boolean updateFluidInteraction() {
		return false;
	}

	@Override
	public boolean isPushedByFluid() {
		return false;
	}

	@Override
	protected InterpolationHandler createInterpolationHandler() {
		return LinearInterpolationHandler.create(this, 3);
	}

	// ---- casting off ----

	/** The boat whose helm is at {@code helm} was laid on {@code lines} (blocks from her bottom; {@link #AS_SHE_LIES}: as she lies). */
	public static void laidOn(ServerLevel level, BlockPos helm, float lines) {
		Map<String, Float> all = new HashMap<>(level.getAttachedOrElse(LAID, Map.of()));
		all.put(Long.toString(helm.asLong()), lines);
		level.setAttached(LAID, Map.copyOf(all));
	}

	/** The boat whose helm is at {@code helm} casts off within {@code box} only ({@link #BOUNDS}). */
	public static void boundTo(ServerLevel level, BlockPos helm, net.minecraft.world.level.levelgen.structure.BoundingBox box) {
		Map<String, net.minecraft.world.level.levelgen.structure.BoundingBox> all = new HashMap<>(level.getAttachedOrElse(BOUNDS, Map.of()));
		all.put(Long.toString(helm.asLong()), box);
		level.setAttached(BOUNDS, Map.copyOf(all));
	}

	/** The boat whose helm stood at {@code from} has it at {@code to} now: the lines she lies on and her box go with it. */
	public static void moveHelm(ServerLevel level, BlockPos from, BlockPos to) {
		Float lines = takeLaid(level, from);
		if (lines != null) {
			laidOn(level, to, lines);
		}
		net.minecraft.world.level.levelgen.structure.BoundingBox box = bound(level, from, true);
		if (box != null) {
			boundTo(level, to, box);
		}
	}

	/** The box the boat whose helm is at {@code helm} casts off within, forgotten there if {@code take}; null if none. */
	private static net.minecraft.world.level.levelgen.structure.@Nullable BoundingBox bound(ServerLevel level, BlockPos helm, boolean take) {
		Map<String, net.minecraft.world.level.levelgen.structure.BoundingBox> all = level.getAttachedOrElse(BOUNDS, Map.of());
		net.minecraft.world.level.levelgen.structure.BoundingBox box = all.get(Long.toString(helm.asLong()));
		if (box != null && take) {
			Map<String, net.minecraft.world.level.levelgen.structure.BoundingBox> rest = new HashMap<>(all);
			rest.remove(Long.toString(helm.asLong()));
			level.setAttached(BOUNDS, Map.copyOf(rest));
		}
		return box;
	}

	/** The lines of the boat whose helm is at {@code helm}, now she casts off (forgotten there), or null if she has none. */
	private static @Nullable Float takeLaid(ServerLevel level, BlockPos helm) {
		Map<String, Float> all = level.getAttachedOrElse(LAID, Map.of());
		Float lines = all.get(Long.toString(helm.asLong()));
		if (lines != null) {
			Map<String, Float> rest = new HashMap<>(all);
			rest.remove(Long.toString(helm.asLong()));
			level.setAttached(LAID, Map.copyOf(rest));
		}
		return lines;
	}

	/**
	 * {@code player} casts off the hull whose helm is at {@code helm}: every block joined to it leaves the world and sails
	 * as a ship, with them at the wheel. Tells them why if it can't.
	 */
	static void castOff(ServerLevel level, BlockPos helm, ServerPlayer player) {
		castOff(level, helm, player, null);
	}

	/**
	 * (0.7.42) Casts off the hull whose helm is at {@code helm}, with {@code player} at the wheel, or with nobody (a crewed
	 * ship: {@code crew}, launched by {@link Fleet}). The ship, or null (and {@code player} is told why) if it can't.
	 */
	static @Nullable Ship castOff(ServerLevel level, BlockPos helm, @Nullable ServerPlayer player, @Nullable Crew crew) {
		return castOff(level, helm, player, crew, false);
	}

	/** As above; {@code borne}: she flies whatever her cloth weighs, as the fleets do ({@link Crew#lifted}), with no crew of her own. */
	static @Nullable Ship castOff(ServerLevel level, BlockPos helm, @Nullable ServerPlayer player, @Nullable Crew crew, boolean borne) {
		BlockState helmState = level.getBlockState(helm);
		if (!(helmState.getBlock() instanceof HelmBlock)) {
			return null;
		}
		// every block joined to the helm (water and loose plants are where the hull ends); a wreck joined to the sea bed
		// is searched again stopping at the ground she lies on (salvage: a vanilla shipwreck, pumped out and patched)
		var within = bound(level, helm, false);
		if (within == null && !level.getAttachedOrElse(LAID, Map.of()).containsKey(Long.toString(helm.asLong()))) {
			// (a helm someone set on one of the world's own ships, never rigged by us and never anchored by a ship of ours:
			// she casts off with her own piece only, not the ship moored beside her, and keeps the lines she lies on)
			within = com.jaymoskingdoms.TownsTowersShips.pieceAt(level, helm);
			if (within != null) {
				// (kept, so trying again after she's refused is held to her own piece too)
				boundTo(level, helm, within);
				laidOn(level, helm, AS_SHE_LIES);
			}
		}
		int most = borne || crew != null && crew.lifted() ? MOST_BLOCKS_LIFTED : MOST_BLOCKS;
		Object search = joined(level, helm, false, within, most);
		boolean salvage = false;
		if (search instanceof String && !"ship.jaymoskingdoms.finish_frame".equals(search)) {
			Object wreck = joined(level, helm, true, within, most);
			if (wreck instanceof List<?>) {
				search = wreck;
				salvage = true;
			}
		}
		if (search instanceof String why) {
			tell(player, why.equals("ship.jaymoskingdoms.too_big") ? Component.translatable(why, most)
				: why.equals("ship.jaymoskingdoms.too_long") ? Component.translatable(why, LONGEST) : Component.translatable(why));
			return null;
		}
		@SuppressWarnings("unchecked")
		List<BlockPos> found = (List<BlockPos>)search;
		int x0 = helm.getX(), x1 = x0, y0 = helm.getY(), y1 = y0, z0 = helm.getZ(), z1 = z0;
		for (BlockPos p : found) {
			x0 = Math.min(x0, p.getX());
			x1 = Math.max(x1, p.getX());
			y0 = Math.min(y0, p.getY());
			y1 = Math.max(y1, p.getY());
			z0 = Math.min(z0, p.getZ());
			z1 = Math.max(z1, p.getZ());
		}
		// it must float on water: water under some of its keel, and the sea's level beside it
		int sea = Integer.MIN_VALUE, lavaSea = Integer.MIN_VALUE;
		boolean wetKeel = false, hotKeel = false;
		LongOpenHashSet mine = new LongOpenHashSet();
		for (BlockPos p : found) {
			mine.add(p.asLong());
		}
		for (BlockPos p : found) {
			if (!mine.contains(p.below().asLong()) && level.getFluidState(p.below()).is(FluidTags.WATER)) {
				wetKeel = true;
			}
			hotKeel |= !mine.contains(p.below().asLong()) && LavaSea.lava(level, p.below());
			for (Direction d : Direction.Plane.HORIZONTAL) {
				BlockPos q = p.relative(d);
				if (!mine.contains(q.asLong()) && level.getFluidState(q).is(FluidTags.WATER)) {
					sea = Math.max(sea, q.getY());
				} else if (!mine.contains(q.asLong()) && LavaSea.lava(level, q)) {
					lavaSea = Math.max(lavaSea, q.getY());
				}
			}
		}
		// (no water about her, but a sea of lava: she floats on that, if she's built for it)
		boolean lava = !(wetKeel && sea != Integer.MIN_VALUE) && hotKeel && lavaSea != Integer.MIN_VALUE;
		if (lava) {
			wetKeel = true;
			sea = lavaSea;
		}
		// (a balloon needs no water: looked at once her hull is worked out; a wreck lies on the bottom, the sea all round her)
		boolean afloat = (wetKeel || salvage) && sea != Integer.MIN_VALUE;
		if (!afloat) {
			sea = Integer.MIN_VALUE;
		}
		Direction facing = helmState.getValue(HelmBlock.FACING);
		Frame frame = Frame.of(helm, facing, found);
		Rotation turn = frame.turn(), back = frame.back();
		BlockPos middle = frame.middle(), origin = frame.origin();
		int keel = frame.keel();
		List<Piece> pieces = new ArrayList<>(found.size());
		Map<Integer, CompoundTag> tags = new HashMap<>();
		Map<Long, int[]> heads = new HashMap<>();
		for (BlockPos p : found) {
			BlockState state = level.getBlockState(p);
			if (state.getBlock() instanceof net.minecraft.world.level.block.BedBlock
				&& state.getValue(net.minecraft.world.level.block.BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD) {
				BlockPos l = p.subtract(helm).rotate(turn).subtract(middle);
				heads.put(p.asLong(), new int[] {l.getX(), l.getY() - keel, l.getZ()});
			}
			BlockEntity be = level.getBlockEntity(p);
			if (be != null) {
				tags.put(pieces.size(), be.saveWithFullMetadata(level.registryAccess()));
			}
			pieces.add(frame.piece(p, state));
		}
		Hull hull = new Hull(List.copyOf(pieces));
		boolean lifted = hull.airworthy || borne || crew != null && crew.lifted();
		if (!afloat && !lifted) {
			tell(player, Component.translatable("ship.jaymoskingdoms.not_afloat"));
			return null;
		}
		if (lava && afloat && !lifted && !hull.lavaProof) {
			tell(player, Component.translatable("ship.jaymoskingdoms.lava_burns"));
			return null;
		}
		// the water in her hold comes up with her: a wreck's, or one anchored with her hold still flooded (Flooding)
		int flooded = 0;
		boolean wasFlooded = Flooding.wasFlooded(level, helm);
		if (afloat && (salvage || wasFlooded)) {
			for (long cell : hull.enclosed) {
				BlockPos at = origin.offset(BlockPos.of(cell).offset(0, keel, 0).rotate(back));
				if (level.getFluidState(at).is(lava ? FluidTags.LAVA : FluidTags.WATER)) {
					flooded++;
				}
			}
		}
		if (!lifted && Float.isNaN(hull.floodedDraft(flooded))) {
			tell(player, Component.translatable(hull.floats ? "ship.jaymoskingdoms.salvage.too_flooded" : "ship.jaymoskingdoms.too_heavy"));
			return null;
		}
		if (salvage && !hull.floats && !lifted) {
			tell(player, Component.translatable("ship.jaymoskingdoms.too_heavy"));
			return null;
		}
		Ship ship = new Ship(TYPE, level);
		ship.setFlooded(flooded);
		if (wasFlooded) {
			Flooding.forget(level, helm);
		}
		if (salvage) {
			tell(player, Component.translatable(flooded > 0 ? "ship.jaymoskingdoms.salvage.raised_flooded" : "ship.jaymoskingdoms.salvage.raised", flooded));
		}
		if (!afloat || !hull.floats) {
			// she hangs where she was moored
			ship.aloft = origin.getY() + keel;
		}
		// a boat the world made keeps the lines she was laid on (and a ship of hers anchored, hers)
		Float laid = afloat ? takeLaid(level, helm) : null;
		if (laid != null) {
			ship.setAttached(LINES, laid < 0.0F ? sea + 0.9F - y0 : laid);
		}
		ship.setAttached(PIECES, hull.pieces);
		ship.whole = pieces.size();
		ship.bag = hull.cloth;
		ship.borne = borne;
		ship.hull();
		ship.cargoTags.putAll(tags);
		ship.loadCargo(level);
		ship.snapTo(origin.getX() + 0.5, origin.getY() + keel, origin.getZ() + 0.5, facing.toYRot(), 0.0F);
		ship.crew = crew;
		// the blocks leave the world: water fills in below the sea's level, air above (the dry hold too)
		BlockState water = (lava ? Blocks.LAVA : Blocks.WATER).defaultBlockState(), air = Blocks.AIR.defaultBlockState();
		int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS | Block.UPDATE_SKIP_BLOCK_ENTITY_SIDEEFFECTS;
		List<BlockPos> order = new ArrayList<>(found);
		order.sort((a, b) -> Boolean.compare(level.getBlockState(a).isCollisionShapeFullBlock(level, a), level.getBlockState(b).isCollisionShapeFullBlock(level, b)));
		for (BlockPos p : order) {
			level.setBlock(p, p.getY() <= sea ? water : air, quiet);
		}
		for (long cell : hull.enclosed) {
			BlockPos p = origin.offset(BlockPos.of(cell).offset(0, keel, 0).rotate(back));
			if (p.getY() <= sea && level.getBlockState(p).isAir()) {
				level.setBlock(p, water, quiet);
			}
		}
		bound(level, helm, true);
		level.addFreshEntity(ship);
		Berths.castOff(level, ship, heads);
		if (player != null) {
			player.startRiding(ship);
			level.playSound(null, helm, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.0F, 0.6F);
			level.playSound(null, helm, lava ? SoundEvents.BUCKET_FILL_LAVA : afloat ? SoundEvents.BOAT_PADDLE_WATER : SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.4F, 0.7F);
			// (a raft town's own ship sailed off is taken from it)
			com.jaymoskingdoms.TidalTowns.sailedOff(level, helm, player);
		}
		return ship;
	}

	/**
	 * The frame of the hull whose helm is at {@code helm}: turned by {@code turn} out of the world ({@code back} into it) so
	 * the way her helm faces is forward (+z), about the {@code middle} of her length and beam ({@code origin} in the
	 * world), her lowest block {@code keel} below her helm (negative).
	 */
	private record Frame(BlockPos helm, Rotation turn, Rotation back, BlockPos middle, BlockPos origin, int keel) {
		static Frame of(BlockPos helm, Direction facing, List<BlockPos> blocks) {
			Rotation turn = Rotation.NONE;
			for (Rotation r : Rotation.values()) {
				if (r.rotate(facing) == Direction.SOUTH) {
					turn = r;
				}
			}
			int low = helm.getY();
			int ax = Integer.MAX_VALUE, bx = Integer.MIN_VALUE, az = Integer.MAX_VALUE, bz = Integer.MIN_VALUE;
			for (BlockPos p : blocks) {
				BlockPos local = p.subtract(helm).rotate(turn);
				low = Math.min(low, p.getY());
				ax = Math.min(ax, local.getX());
				bx = Math.max(bx, local.getX());
				az = Math.min(az, local.getZ());
				bz = Math.max(bz, local.getZ());
			}
			Rotation back = turn.getRotated(turn).getRotated(turn);
			BlockPos middle = new BlockPos(Math.floorDiv(ax + bx, 2), 0, Math.floorDiv(az + bz, 2));
			return new Frame(helm, turn, back, middle, helm.offset(middle.rotate(back)), low - helm.getY());
		}

		/** The block {@code state} at {@code p}, dry, as a piece of her. */
		Piece piece(BlockPos p, BlockState state) {
			if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
				state = state.setValue(BlockStateProperties.WATERLOGGED, false);
			}
			state = state.rotate(this.turn);
			if (state.getBlock() instanceof SailBlock) {
				// sails belly forward, with the wind
				state = SailBlock.toward(state, Direction.SOUTH);
			}
			BlockPos local = p.subtract(this.helm).rotate(this.turn).subtract(this.middle);
			return new Piece(Block.getId(state), local.getX(), local.getY() - this.keel, local.getZ());
		}
	}

	/**
	 * A ship still lying in the world as blocks: the {@code deck} she'd have cast off, in the frame she'd have, and where
	 * that frame is ({@code at}, turned by {@code yaw}: {@link #toWorld(double, double, double, Vec3, float)}).
	 */
	public record Moored(Deck deck, Vec3 at, float yaw) {
		public Vec3 world(Vec3 local) {
			return toWorld(local.x, local.y, local.z, this.at, this.yaw);
		}

		public Vec3 local(Vec3 world) {
			return toLocal(world.x, world.y, world.z, this.at, this.yaw);
		}
	}

	/** The ship lying in the world whose helm is at {@code helm}; null if she couldn't be told from what's round her. Nothing's changed. */
	public static @Nullable Moored moored(ServerLevel level, BlockPos helm) {
		BlockState state = level.getBlockState(helm);
		if (!(state.getBlock() instanceof HelmBlock) || !(joined(level, helm, false, bound(level, helm, false)) instanceof List<?> found)) {
			return null;
		}
		@SuppressWarnings("unchecked")
		List<BlockPos> blocks = (List<BlockPos>)found;
		Direction facing = state.getValue(HelmBlock.FACING);
		Frame frame = Frame.of(helm, facing, blocks);
		List<Piece> pieces = new ArrayList<>(blocks.size());
		for (BlockPos p : blocks) {
			pieces.add(frame.piece(p, level.getBlockState(p)));
		}
		Hull hull = new Hull(List.copyOf(pieces));
		return new Moored(new Deck(hull, Fleet.stations(hull)),
			new Vec3(frame.origin().getX() + 0.5, frame.origin().getY() + frame.keel(), frame.origin().getZ() + 0.5), facing.toYRot());
	}

	/**
	 * Every block joined to the helm at {@code helm} (water and loose plants are where a hull ends), or why not (a lang key):
	 * too big, too long, an unfinished build kit, or run into the land. A {@code wreck} is searched only as far as the ground
	 * she lies on (sand, gravel, clay, earth, stone, coral, ice): a vanilla shipwreck on the sea bed. Nothing outside
	 * {@code within} counts as hers, where she has such a box ({@link #BOUNDS}).
	 */
	static Object joined(ServerLevel level, BlockPos helm, boolean wreck,
		net.minecraft.world.level.levelgen.structure.@Nullable BoundingBox within) {
		return joined(level, helm, wreck, within, MOST_BLOCKS);
	}

	private static Object joined(ServerLevel level, BlockPos helm, boolean wreck,
		net.minecraft.world.level.levelgen.structure.@Nullable BoundingBox within, int most) {
		List<BlockPos> found = new ArrayList<>();
		LongOpenHashSet seen = new LongOpenHashSet();
		ArrayDeque<BlockPos> open = new ArrayDeque<>();
		open.add(helm);
		seen.add(helm.asLong());
		int x0 = helm.getX(), x1 = x0, y0 = helm.getY(), y1 = y0, z0 = helm.getZ(), z1 = z0;
		while (!open.isEmpty()) {
			BlockPos p = open.poll();
			found.add(p);
			if (found.size() > most) {
				return "ship.jaymoskingdoms.too_big";
			}
			x0 = Math.min(x0, p.getX());
			x1 = Math.max(x1, p.getX());
			y0 = Math.min(y0, p.getY());
			y1 = Math.max(y1, p.getY());
			z0 = Math.min(z0, p.getZ());
			z1 = Math.max(z1, p.getZ());
			if (x1 - x0 >= LONGEST || y1 - y0 >= LONGEST || z1 - z0 >= LONGEST) {
				return "ship.jaymoskingdoms.too_long";
			}
			for (int i = 0; i < AROUND.length; i++) {
				BlockPos q = p.offset(AROUND[i]);
				BlockState there = level.getBlockState(q);
				if (seen.contains(q.asLong()) || !part(there) || within != null && !within.isInside(q)) {
					continue;
				}
				boolean corner = i >= FACES;
				if (corner && !cornerPart(level, q, there)) {
					// (touching her only at an edge or a corner, the ground and the sea bed are never hers: they're looked
					// at again if she reaches them face to face)
					continue;
				}
				seen.add(q.asLong());
				if (there.getBlock() instanceof ShipFrameBlock) {
					return "ship.jaymoskingdoms.finish_frame";
				}
				if (wreck && seaBed(there)) {
					continue;
				}
				if (there.getDestroySpeed(level, q) < 0.0F) {
					return "ship.jaymoskingdoms.land";
				}
				open.add(q);
			}
		}
		return found;
	}

	/**
	 * The cells round a cell a hull is joined through: its six faces first ({@link #FACES} of them), then its twelve
	 * edges and eight corners. Andy (2026-12-23), of Towns and Towers' pillager ship that wouldn't move: a sail or a spar
	 * touching the rest of her only at a corner is still hers. Left in the world, those blocks held her where she lay.
	 */
	static final Vec3i[] AROUND;
	static final int FACES = 6;

	static {
		List<Vec3i> around = new ArrayList<>(26);
		for (Direction d : Direction.values()) {
			around.add(d.getUnitVec3i());
		}
		for (int dx = -1; dx <= 1; dx++) {
			for (int dy = -1; dy <= 1; dy++) {
				for (int dz = -1; dz <= 1; dz++) {
					if (Math.abs(dx) + Math.abs(dy) + Math.abs(dz) >= 2) {
						around.add(new Vec3i(dx, dy, dz));
					}
				}
			}
		}
		AROUND = around.toArray(Vec3i[]::new);
	}

	/**
	 * Whether {@code there}, at {@code at}, touching a hull's block only at an edge or a corner, is hers too: anything
	 * of a ship's that isn't the ground, the sea bed or something nobody could break (Andy's pick: "corner-touching
	 * blocks go with her, never sea bed or ground").
	 */
	static boolean cornerPart(net.minecraft.world.level.BlockGetter level, BlockPos at, BlockState there) {
		return part(there) && !seaBed(there) && !there.is(net.minecraft.tags.BlockTags.LEAVES) && there.getDestroySpeed(level, at) >= 0.0F;
	}

	/** Whether a block is the ground a wreck lies on, not part of her. */
	static boolean seaBed(BlockState state) {
		return state.is(net.minecraft.tags.BlockTags.SAND) || state.is(net.minecraft.tags.BlockTags.DIRT)
			|| state.is(net.minecraft.tags.BlockTags.BASE_STONE_OVERWORLD) || state.is(net.minecraft.tags.BlockTags.CORAL_BLOCKS)
			|| state.is(net.minecraft.tags.BlockTags.ICE) || state.is(net.minecraft.tags.BlockTags.SNOW) || state.is(Blocks.GRAVEL)
			|| state.is(Blocks.CLAY) || state.is(Blocks.SUSPICIOUS_SAND) || state.is(Blocks.SUSPICIOUS_GRAVEL) || state.is(Blocks.SANDSTONE)
			|| state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.BEDROCK);
	}

	private static void tell(@Nullable ServerPlayer player, Component message) {
		refused = message.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents t ? t.getKey() : message.getString();
		if (player != null) {
			player.sendOverlayMessage(message);
		}
	}

	/** Why the last ship to be refused couldn't cast off (a lang key). */
	private static String refused = "";

	/** Why the ship just refused couldn't cast off (a lang key), for the log of one with nobody at her helm to tell. */
	public static String refusal() {
		return refused;
	}

	/** Whether a block found joined to a helm is part of the ship: anything solid enough, not the sea and its weeds. */
	static boolean part(BlockState state) {
		if (state.isAir() || state.canBeReplaced()) {
			return false;
		}
		FluidState fluid = state.getFluidState();
		return fluid.isEmpty() || state.hasProperty(BlockStateProperties.WATERLOGGED);
	}

	// ---- under way ----

	@Override
	public void tick() {
		if (!this.registered) {
			Ships.add(this);
			this.registered = true;
		}
		super.tick();
		Hull h = this.hull();
		if (this.level().isClientSide()) {
			if (h != null) {
				clientTick.accept(this);
			}
			return;
		}
		if (!(this.level() instanceof ServerLevel level)) {
			return;
		}
		if (h == null) {
			this.discard();
			return;
		}
		if (this.sinking > 0) {
			this.star(0);
			this.goDown(level, h);
			return;
		}
		if (StarShips.deep(level)) {
			this.outInTheDark(level, h);
			return;
		}
		this.pierced(level, h);
		h = this.hull();
		if (h == null || this.isRemoved() || this.sinking > 0) {
			return;
		}
		Vec3 from = this.position();
		float yawFrom = this.getYRot();
		double sailWas = this.sail;
		ServerPlayer pilot = this.pilot();
		// (0.7.42) a crewed ship with nobody at her wheel is sailed by her captain, if she still has one
		Input steered = pilot == null && this.crew != null && captaincy != null ? captaincy.helm(level, this, this.crew) : null;
		if (steered == null && pilot == null && this.crew == null && helmsmanship != null) {
			// her owner's captain or companion, posted at her wheel
			steered = helmsmanship.helm(level, this);
		}
		if (steered == null && pilot == null && this.crew == null && skyfaring != null && this.flying()) {
			// one of the sky folk's ferries, flown by her own
			steered = skyfaring.helm(level, this);
		}
		Input input = pilot != null ? pilot.getLastClientInput() : steered != null ? steered : Input.EMPTY;
		boolean helmed = pilot != null || steered != null;
		if (this.jammed > 0) {
			this.jammed--;
			if (this.flying()) {
				// her engine jammed: the helm answers nothing, and she drifts on the wind, letting down
				input = Input.EMPTY;
				helmed = false;
			}
		}
		if (pilot != null) {
			this.lastPilot = pilot.getUUID();
		} else if (this.lastPilot != null) {
			// (her pilot gone from her wheel: fallen there, or only stepped off?)
			Player was = level.getPlayerByUUID(this.lastPilot);
			if (was != null && (!was.isAlive() || com.jaymoskingdoms.Downed.isDowned(was))) {
				this.letGo = true;
			}
			this.lastPilot = null;
		}
		if (helmed) {
			this.letGo = false;
		}
		// nobody steering a crewed ship (her captain fallen), or one whose helmsman fell: she drifts
		boolean drifting = !helmed && (this.crew != null || this.letGo || this.jammed > 0);
		boolean sails = h.sails > 0, oars = h.oars > 0;
		// a balloon: Space lets her up (off the water too, if she has no oars to row with it), Sprint brings her down
		if (this.airworthy(h) && helmed) {
			if (input.jump() && (this.flying() || !oars)) {
				this.aloft = Math.min((this.flying() ? this.aloft : from.y) + CLIMB, level.getMaxY() - SKY_HEADROOM - (h.maxY - h.minY));
			} else if (input.sprint() && this.flying()) {
				this.aloft = Math.max(this.aloft - CLIMB, level.getMinY() + SKY_HEADROOM);
			}
		}
		boolean flying = this.flying();
		if (flying && h.engine >= 0) {
			this.onStarEngine(level, h, pilot, input, helmed, drifting, from, yawFrom);
			return;
		}
		this.star(0);
		if (flying) {
			oars = false;
		}
		// the sails (W/S), the oars (W/S with no sails; Space with them, S astern once they're furled) and the rudder
		int row = 0;
		if (sails || !oars) {
			if (input.forward()) {
				this.sail = Math.min(1.0, this.sail + SAIL_RATE);
			} else if (input.backward()) {
				this.sail = Math.max(0.0, this.sail - SAIL_RATE);
			}
			if (oars && input.jump()) {
				row = 1;
			} else if (oars && input.backward() && this.sail <= 0.0) {
				row = -1;
			}
		} else {
			this.sail = 0.0;
			row = input.forward() ? 1 : input.backward() ? -1 : 0;
		}
		if (!helmed) {
			this.sail = Math.max(0.0, this.sail - SAIL_RATE);
			row = 0;
		}
		this.entityData.set(SET, (float)this.sail);
		this.entityData.set(ROWING, (byte)row);
		double top = flying ? this.airSpeed(h) : this.topSpeed(h), rowTop = flying ? 0.0 : this.rowSpeed(h);
		if (steered != null && oars) {
			// (0.7.285) a whole crew at her sweeps moves even a big ship
			rowTop = Math.max(rowTop, CREW_SWEEPS);
		}
		double wanted = this.sail * top;
		if (row > 0) {
			wanted = Math.max(wanted, rowTop);
		} else if (row < 0) {
			wanted = -rowTop * ROW_BACK;
		} else if (!oars && this.sail <= 0.0 && input.backward()) {
			// with the sails furled and no oars, backing water (S) takes it slowly astern
			wanted = -PADDLE;
		}
		if (row != 0 && pilot != null) {
			pilot.causeFoodExhaustion(ROW_TIRE);
			if (this.tickCount % STROKE == 0) {
				com.jaymoskingdoms.WorldSounds.oars(level, new Vec3(this.getX(), this.getY() + h.draft, this.getZ()), this.speed);
			}
		}
		// (0.7.18) a Wind user's gale or a Smoke user's jet in her sails
		double blown = Jets.blown(level, this, h, this.sail);
		if (blown != 0.0) {
			wanted = Mth.clamp(wanted + blown, -FASTEST, FASTEST);
		}
		this.fireVolley(level, h);
		this.runOut(h);
		double gather = GATHER;
		if (this.kedging > 0) {
			this.kedging--;
			if (pilot == null) {
				// her sails struck and her crew hauling her off astern on a kedge
				this.sail = 0.0;
				wanted = -KEDGE;
				gather = KEDGE_GATHER;
			}
		}
		if (this.riding > 0) {
			this.riding--;
			if (pilot == null) {
				// (0.7.307) at anchor: her sails struck, her way taken off her, and she holds her head
				this.sail = 0.0;
				wanted = 0.0;
				gather = RIDING_GATHER;
				this.towed = Vec3.ZERO;
				input = Input.EMPTY;
			}
		}
		if (this.heldFast > 0) {
			// something has her by the hull: her sails and oars do nothing, and she stops dead
			this.heldFast--;
			wanted = 0.0;
			gather = HELD_GATHER;
			this.towed = Vec3.ZERO;
		}
		if (flying && !drifting && this.riding <= 0 && this.heldFast <= 0 && (this.crew == null || !this.crew.steady)) {
			// under way in the air, she is still pushed by the wind of her height, gusts and all
			this.towed = this.towed.add(Winds.aloft(level, from.x, from.y, from.z).scale(LAYER_PUSH * Winds.strength(level, from.x, from.z)));
		}
		if (drifting && this.riding <= 0 && this.heldFast <= 0) {
			// nobody at her wheel: she drifts on the wind (a balloon, on the wind of her height), and lets down slowly till she lies on the ground
			Vec3 way = flying ? Winds.aloft(level, from.x, from.y, from.z) : Winds.way();
			this.towed = this.towed.add(way.scale((flying ? DRIFT_AIR : DRIFT_SEA) * Winds.strength(level, from.x, from.z)));
			if (flying) {
				this.aloft = Math.max(level.getMinY() + SKY_HEADROOM, this.aloft - LET_DOWN);
			}
		}
		this.speed += (wanted - this.speed) * gather;
		if (Math.abs(this.speed) < 1.0E-4) {
			this.speed = 0.0;
		}
		float steer = input.left() == input.right() ? 0.0F : input.left() ? -1.0F : 1.0F;
		// (0.7.285) under oars (or warped off) she's pulled round as hard as she'd turn under way, slow as she's going
		float best = TURN * Math.min(1.0F, NIMBLE_LENGTH / Math.max(NIMBLE_LENGTH, h.waterline))
			* (row != 0 || this.kedging > 0 && pilot == null ? 1.0F : 0.3F + 0.7F * (float)Math.min(1.0, Math.abs(this.speed) / 0.15));
		this.turn += (steer * best - this.turn) * 0.2F;
		float yaw = yawFrom + this.turn;
		double y = this.settle(level, h, from);
		Vec3 ahead = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0.0, Mth.cos(yaw * Mth.DEG_TO_RAD)).scale(this.speed);
		Vec3 to = new Vec3(from.x + ahead.x + this.towed.x, y, from.z + ahead.z + this.towed.z);
		this.towed = Vec3.ZERO;
		this.settled = false;
		if (this.strikes(level, h, to, yaw, 0)) {
			// (0.7.260) lying with some of her in the ground already, any move that drives her no further in is allowed:
			// before, a ship run up a beach (or wedged where the shore was built up round her) could never come off it
			int wedged = this.hits(level, h, from, yawFrom);
			// try it without the turn, then without the way, then hold still
			boolean struck = this.strikes(level, h, to, yaw, wedged);
			if (struck && this.speed > 0.15) {
				level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.ZOMBIE_ATTACK_WOODEN_DOOR, SoundSource.BLOCKS, 1.0F, 0.6F);
			}
			if (!struck) {
				// (she's coming off)
			} else if (!this.strikes(level, h, to, yawFrom, wedged)) {
				yaw = yawFrom;
				this.turn = 0.0F;
			} else if (!this.strikes(level, h, new Vec3(from.x, y, from.z), yaw, wedged)) {
				to = new Vec3(from.x, y, from.z);
				this.speed = 0.0;
			} else {
				to = from;
				yaw = yawFrom;
				this.speed = 0.0;
				this.turn = 0.0F;
				if (flying) {
					// set down on something (or under it): she holds the height she has
					this.aloft = from.y;
					this.settled = true;
				}
			}
		}
		this.setYRot(yaw);
		this.setPos(to);
		this.drift = to.subtract(from);
		this.carry(level, h, from, yawFrom);
		Berths.tick(level, this, h);
		this.shine(level, h);
		this.work(level, h);
		// the wake and the creak of her timbers
		if (!flying && this.speed > 0.1 && this.tickCount % 4 == 0) {
			Vec3 bow = this.toWorld(0.0, h.draft, h.maxZ + 0.5);
			level.sendParticles(this.onLava ? net.minecraft.core.particles.ParticleTypes.LAVA : net.minecraft.core.particles.ParticleTypes.SPLASH, bow.x, bow.y, bow.z, this.onLava ? 1 : 6, 0.6, 0.1, 0.6, 0.1);
		}
		if (this.speed > 0.05) {
			com.jaymoskingdoms.WorldSounds.hull(level, this, new Vec3(this.getX(), this.getY() + h.draft, this.getZ()), this.speed, this.sail > 0.0);
		}
		// her own recorded creaks, canvas and storm groans (ShipSounds)
		ShipSounds.tick(level, this, h, this.speed, this.sail, sailWas, flying);
		if (pilot != null && this.tickCount % 10 == 0) {
			pilot.sendOverlayMessage(this.readout(level, h, row, sails || flying ? top : oars ? rowTop : PADDLE));
		}
		// with no one aboard a while, it anchors itself (not a crewed ship under way: her captain keeps her at sea)
		boolean manned = helmed;
		for (Player p : level.players()) {
			manned |= this.aboard(this.toLocal(p.position()), 1.0);
		}
		// (a balloon let go comes down first, and only then lies where she is)
		this.adrift = manned || flying && drifting && !this.settled ? 0 : this.adrift + 1;
		if (this.adrift > ADRIFT && this.adrift % 40 == 1) {
			this.anchor(null);
		}
	}

	// ---- on a star engine ----

	/** Client and server: how her star engine burns (0: she isn't flying on one; 1 hanging still, 2 under way, 3 under boost). */
	public int star() {
		return this.entityData.get(STAR);
	}

	void star(int burn) {
		this.entityData.set(STAR, (byte)burn);
	}

	/** Which way she goes on her star engine from now (blocks a tick): just come out over a world. */
	void under(Vec3 way) {
		this.starWay = way;
		this.aloft = this.getY();
	}

	/** Out in deep space Powers flies her ({@link StarShips#put}): this is only what goes on aboard. */
	private void outInTheDark(ServerLevel level, Hull h) {
		if (!this.flying()) {
			this.aloft = this.getY();
		}
		this.fireVolley(level, h);
		this.runOut(h);
		Berths.tick(level, this, h);
		this.work(level, h);
		// (going fast, her lamps don't light what she passes: there's nothing there to light, and she'd leave a trail of work behind)
		if (this.drift.lengthSqr() < 1.0) {
			this.shine(level, h);
		} else if (!this.lit.isEmpty()) {
			this.unshine(level);
		}
		if (this.tickCount % 5 == 0) {
			this.decks(level, h);
		}
		if (this.tickCount % 40 == 0 && StarCrews.locked(this) == 0 && StarShips.people(this).isEmpty()) {
			this.star(1);
			this.drift = Vec3.ZERO;
		}
	}

	/** Moves her to {@code to}, turned to {@code yaw}, and everyone aboard with her. */
	void moved(ServerLevel level, Hull h, Vec3 to, float yaw) {
		Vec3 from = this.position();
		float yawFrom = this.getYRot();
		this.setYRot(yaw);
		this.setPos(to);
		this.drift = to.subtract(from);
		this.aloft = to.y;
		this.carry(level, h, from, yawFrom);
		this.decks(level, h);
		StarShips.carried(this);
	}

	/** Tells everyone near where on her deck each thing aboard stands ({@link #DECK}). */
	private void decks(ServerLevel level, Hull h) {
		java.util.Set<Entity> now = new java.util.HashSet<>();
		for (Entity e : level.getEntities(this, this.getBoundingBox().inflate(1.0), e -> !(e instanceof Ship) && !e.isPassenger() && !e.noPhysics)) {
			boolean held = e instanceof ServerPlayer player && StarShips.held(player) == this;
			Vec3 local = this.toLocal(e.position());
			if (!held && (e instanceof Player || !this.aboard(local, 0.3) || !resting(h, local, e instanceof LivingEntity))) {
				continue;
			}
			now.add(e);
			OnDeck was = e.getAttached(DECK);
			if (was == null || was.ship() != this.getId() || Math.abs(was.x() - local.x) + Math.abs(was.y() - local.y) + Math.abs(was.z() - local.z) > 0.01) {
				e.setAttached(DECK, new OnDeck(this.getId(), (float)local.x, (float)local.y, (float)local.z));
			}
		}
		for (Entity e : this.onDeck) {
			if (!now.contains(e)) {
				e.removeAttached(DECK);
			}
		}
		this.onDeck.clear();
		this.onDeck.addAll(now);
	}

	/**
	 * One tick of flying on her star engine in a world's air. W takes her the way her pilot looks, Sprint with it faster; with
	 * neither she slides on a while and hangs there. Space lifts her; S stops her and then lets her down. A and D turn her where
	 * she hangs. Only with W held does she turn to the look, so the one at the wheel can look about.
	 */
	private void onStarEngine(ServerLevel level, Hull h, @Nullable ServerPlayer pilot, Input input, boolean helmed, boolean drifting, Vec3 from, float yawFrom) {
		float nimble = Mth.clamp(STAR_LENGTH / Math.max(1, h.maxZ - h.minZ + 1), 0.4F, 1.0F), most = STAR_TURN * nimble, want = 0.0F;
		boolean ahead = helmed && input.forward(), boost = ahead && input.sprint();
		if (ahead && pilot != null) {
			want = Mth.clamp(Mth.wrapDegrees(pilot.getYRot() - yawFrom) * 0.12F, -most, most);
		}
		if (helmed && input.left() != input.right()) {
			want = input.left() ? -most : most;
		}
		this.turn += (want - this.turn) * 0.15F;
		float yaw = yawFrom + this.turn;
		if (ahead) {
			float pitch = pilot == null ? 0.0F : Mth.clamp(pilot.getXRot(), -STAR_STEEP, STAR_STEEP);
			Vec3 to = Vec3.directionFromRotation(pitch, yaw).scale(boost ? STAR_BOOST : STAR_CRUISE).subtract(this.starWay);
			double push = boost ? STAR_BOOST_PUSH : STAR_PUSH, off = to.length();
			this.starWay = this.starWay.add(off <= push ? to : to.scale(push / off));
		} else if (helmed && input.backward()) {
			this.starWay = this.starWay.scale(STAR_BRAKE);
			if (this.starWay.horizontalDistanceSqr() < STILL * STILL) {
				this.starWay = new Vec3(0.0, Math.max(-STAR_DOWN, this.starWay.y - 0.02), 0.0);
			}
		} else {
			this.starWay = this.starWay.multiply(STAR_KEEPS, 0.9, STAR_KEEPS);
			if (this.starWay.lengthSqr() < 1.0E-5) {
				this.starWay = Vec3.ZERO;
			}
		}
		if (helmed && input.jump()) {
			this.starWay = new Vec3(this.starWay.x, Math.min(STAR_RISE, Math.max(0.0, this.starWay.y) + 0.03), this.starWay.z);
		}
		if (drifting) {
			this.starWay = new Vec3(this.starWay.x, Math.max(-0.12, this.starWay.y - 0.01), this.starWay.z);
		}
		if (this.riding > 0 || this.heldFast > 0) {
			this.riding = Math.max(0, this.riding - 1);
			this.heldFast = Math.max(0, this.heldFast - 1);
			this.starWay = Vec3.ZERO;
			this.towed = Vec3.ZERO;
		}
		Vec3 step = this.starWay.add(this.towed);
		this.towed = Vec3.ZERO;
		Vec3 to = from.add(step);
		this.fireVolley(level, h);
		this.runOut(h);
		// down onto the water: a hull that floats lies on it as any ship, and lifts off it again on Space
		if (step.y < 0.0) {
			double water = surface(level, from.x, from.y + h.draft + 3.0, from.z, h.lavaProof);
			double lies = h.floats ? water - h.draft - h.minY : water - h.minY;
			if (water != Double.NEGATIVE_INFINITY && to.y <= lies) {
				to = new Vec3(to.x, lies, to.z);
				this.starWay = this.starWay.multiply(0.9, 0.0, 0.9);
				if (h.floats) {
					this.aloft = Double.NaN;
					this.speed = Math.min(FASTEST, this.starWay.horizontalDistance());
					this.starWay = Vec3.ZERO;
				}
			}
		}
		this.settled = false;
		if (this.meets(level, h, from, to, yaw, 0)) {
			int wedged = this.hits(level, h, from, yawFrom);
			Vec3 flat = new Vec3(to.x, from.y, to.z), up = new Vec3(from.x, to.y, from.z);
			if (!this.meets(level, h, from, to, yaw, wedged)) {
				// (she's coming off something she lay in)
			} else {
				if (this.starWay.length() > 0.5) {
					level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.ZOMBIE_ATTACK_IRON_DOOR, SoundSource.BLOCKS, 1.4F, 0.5F);
				}
				this.settled = to.y < from.y;
				if (!this.meets(level, h, from, to, yawFrom, wedged)) {
					yaw = yawFrom;
				} else if (!this.meets(level, h, from, flat, yaw, wedged)) {
					// along the ground
					to = flat;
					this.starWay = this.starWay.multiply(0.9, 0.0, 0.9);
				} else if (!this.meets(level, h, from, up, yaw, wedged)) {
					to = up;
					this.starWay = new Vec3(0.0, this.starWay.y, 0.0);
				} else {
					to = from;
					yaw = yawFrom;
					this.starWay = Vec3.ZERO;
				}
				this.turn = yaw == yawFrom ? 0.0F : this.turn;
			}
		}
		boolean still = Double.isNaN(this.aloft);
		this.moved(level, h, to, yaw);
		if (still) {
			this.aloft = Double.NaN;
		}
		this.speed = still ? this.speed : this.starWay.length();
		this.star(boost ? 3 : ahead || input.jump() ? 2 : 1);
		Berths.tick(level, this, h);
		this.shine(level, h);
		this.work(level, h);
		if (pilot != null && this.tickCount % 10 == 0) {
			pilot.sendOverlayMessage(this.tickCount / 80 % 2 == 1 && this.speed < STILL ? Component.translatable("ship.jaymoskingdoms.keys.star")
				: Component.translatable("ship.jaymoskingdoms.star.readout", String.format("%.0f", this.speed * 20.0), Mth.floor(this.getY()), StarShips.fuel(this),
					StarEngineBlock.TANK));
		}
		boolean manned = helmed || !StarShips.people(this).isEmpty();
		this.adrift = manned ? 0 : this.adrift + 1;
		if (this.adrift > ADRIFT && this.adrift % 40 == 1) {
			this.anchor(null);
		}
	}

	/** Whether she'd run into more than {@code wedged} blocks going from {@code from} to {@code to}, turned to {@code yaw}. */
	private boolean meets(ServerLevel level, Hull h, Vec3 from, Vec3 to, float yaw, int wedged) {
		return this.strikes(level, h, to, yaw, wedged) || from.distanceToSqr(to) > STAR_HALVES * STAR_HALVES && this.strikes(level, h, from.lerp(to, 0.5), yaw, wedged);
	}

	/** Her engine dies in the air: she comes down, and lies where she falls ({@link #wreck}). */
	void falls() {
		if (this.sinking == 0) {
			this.sinking = 1;
			this.entityData.set(FOUNDERING, true);
			if (!this.flying()) {
				this.aloft = this.getY();
			}
		}
	}

	/**
	 * Its top speed under sail (blocks/tick): its sails' push, as much as they catch of the wind on her heading and as
	 * hard as it blows ({@link Winds}), or its length, whichever is less (or paddling, with no sails).
	 */
	double topSpeed(Hull h) {
		if (h.sails == 0) {
			return PADDLE;
		}
		double push = PER_SAIL * Math.sqrt(h.sails) * Winds.catches(this.getYRot()) * Winds.strength(this.level(), this.getX(), this.getZ())
			* WindPush.exposure(this) * com.jaymoskingdoms.HeritagePaths.sail(this);
		return Math.min(FASTEST, Math.min(PER_LENGTH * h.waterline, push));
	}

	/** A balloon's top speed in the air: her cloth's push on the wind, or her length, whichever is less. */
	double airSpeed(Hull h) {
		// (she is never in irons: up there, there is always some wind going her way)
		double push = PER_SAIL * Math.sqrt(Math.max(1, h.sails)) * Math.max(AIR_CATCH, Winds.catches(this.getYRot()))
			* Winds.strength(this.level(), this.getX(), this.getZ());
		return Math.min(FASTEST, Math.min(AIR_PER_LENGTH * (h.maxZ - h.minZ + 1), push));
	}

	/** Her helmsman fell at her wheel (her fliers' captain downed or dead): she drifts on the wind, and a balloon sinks, till someone steers her. */
	public void letDrift() {
		this.letGo = true;
	}

	/**
	 * Whether her cloth carries her ({@link Hull#airworthy}), or she is one of the ships borne up anyway ({@link Crew#lifted},
	 * {@link #borne}) and her bag hasn't been shot away.
	 */
	private boolean airworthy(Hull h) {
		return h.airworthy || (this.borne || this.crew != null && this.crew.lifted()) && !this.deflated(h);
	}

	/**
	 * A ship borne up under a bag, with less than {@link #BAG_KEPT} of its cloth left: nothing holds her up any more. (The
	 * Solmeri's ships have no bag: they're carried on ki, and torn sails don't bring them down.)
	 */
	private boolean deflated(Hull h) {
		return this.bag >= Hull.BALLOON_LEAST && h.cloth < this.bag * BAG_KEPT && !(this.crew != null && Crew.KEPT.contains(this.crew.flag));
	}

	/** Whether there's a bag over her holding her in the air, to be torn. */
	private boolean underBag(Hull h) {
		return this.flying() && this.sinking == 0 && h.engine < 0 && h.cloth >= Hull.BALLOON_LEAST && !(this.crew != null && Crew.KEPT.contains(this.crew.flag));
	}

	/**
	 * Her bag torn at {@code world}: its cloth within {@code reach} blocks of there gone, by {@code by} (her timbers are left as
	 * they are). Too much of it gone and she comes down ({@link #goDown}). How many blocks of it tore; 0 on a ship with no bag, or on the ground.
	 */
	public int torn(Vec3 world, double reach, @Nullable Entity by) {
		Hull h = this.hull();
		if (h == null || this.isRemoved() || !(this.level() instanceof ServerLevel level) || !this.underBag(h)) {
			return 0;
		}
		Vec3 l = this.toLocal(world);
		java.util.Set<Integer> gone = new java.util.HashSet<>();
		for (int i = 0; i < h.pieces.size(); i++) {
			Piece p = h.pieces.get(i);
			if (l.distanceToSqr(p.x(), p.y() + 0.5, p.z()) <= reach * reach && h.hung(p)) {
				gone.add(i);
			}
		}
		if (gone.isEmpty()) {
			return 0;
		}
		if (by != null) {
			this.holedBy = by.getUUID();
		}
		this.smash(level, h, gone);
		level.playSound(null, world.x, world.y, world.z, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 2.0F, 0.6F);
		level.playSound(null, world.x, world.y, world.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.6F, 0.5F);
		return gone.size();
	}

	/** Arrows, bolts and the like flying through her bag: each one tears it once, one that burns wider. Her own hands' go clear of it. */
	private void pierced(ServerLevel level, Hull h) {
		if (!this.underBag(h)) {
			return;
		}
		for (net.minecraft.world.entity.projectile.Projectile p : level.getEntitiesOfClass(net.minecraft.world.entity.projectile.Projectile.class,
			this.getBoundingBox(), p -> !(p instanceof ShipShot) && p.getDeltaMovement().lengthSqr() > 0.09 && !TORE.contains(p))) {
			Entity by = p.getOwner();
			if (by != null && this.aboard(this.toLocal(by.position()), 1.0)) {
				continue;
			}
			Vec3 from = p.position(), way = p.getDeltaMovement();
			int steps = Math.max(1, Mth.ceil(way.length() * 2.0));
			for (int i = 0; i <= steps; i++) {
				Vec3 at = from.add(way.scale(i / (double)steps));
				BlockState cloth = this.pieceAt(at);
				if (cloth != null && cloth.is(net.minecraft.tags.BlockTags.WOOL)) {
					TORE.add(p);
					this.torn(at, p.isOnFire() ? TEAR_BURNING : TEAR, by);
					break;
				}
			}
			if (this.sinking > 0 || this.hull() == null) {
				return;
			}
		}
	}

	/** Jams her engine for {@code ticks} (a tuning key's): see {@link #jammed}. */
	public void jam(int ticks) {
		this.jammed = Math.max(this.jammed, ticks);
	}

	/** Whether her engine is jammed just now (her guns misfire). */
	public boolean jammed() {
		return this.jammed > 0;
	}

	/** Whether she's a balloon ship in the air (not afloat). */
	public boolean flying() {
		return !Double.isNaN(this.aloft);
	}

	/** The height a flying balloon ship's keel is making for (NaN: she isn't flying). */
	public double aloft() {
		return this.aloft;
	}

	/** A flying balloon ship makes for this height (her pilot's Space and Sprint do the same). */
	public void climbTo(double y) {
		if (this.flying()) {
			this.aloft = Mth.clamp(y, this.level().getMinY() + SKY_HEADROOM, this.level().getMaxY() - SKY_HEADROOM);
		}
	}

	/** Drops her where she lies (her blocks back in the world), as her own would. */
	public boolean moor() {
		return this.anchor(null);
	}

	/** (0.7.18) Its top speed under oars (blocks/tick): more oars row faster, a heavier ship slower (none: no oars). */
	double rowSpeed(Hull h) {
		if (h.oars == 0) {
			return 0.0;
		}
		double row = ROW_PER_OAR * Math.sqrt(h.oars) / Math.sqrt(Math.max(1.0, h.mass / ROW_MASS));
		return Math.min(ROW_FASTEST, Math.min(PER_LENGTH * Math.max(4, h.waterline), row));
	}

	/** (0.7.18) What the one at the helm sees: sails, oars, speed and the wind, or (lying still, every few seconds) the keys. */
	private Component readout(ServerLevel level, Hull h, int row, double top) {
		net.minecraft.network.chat.MutableComponent line = Component.empty();
		String dot = "  ·  ";
		// lying still, the keys take turns with the rest
		if (Math.abs(this.speed) < STILL && this.tickCount / 60 % 2 == 1) {
			String keys = h.airworthy && (this.flying() || h.oars == 0) ? "balloon" : h.sails > 0 ? h.oars > 0 ? "sails_oars" : "sails" : h.oars > 0 ? "oars" : "paddle";
			line.append(Component.translatable("ship.jaymoskingdoms.keys." + keys));
			if (h.cannons.length > 0) {
				line.append(dot).append(Component.translatable("ship.jaymoskingdoms.keys.broadside"));
			}
			return line;
		}
		if (h.sails > 0) {
			line.append(Component.translatable("ship.jaymoskingdoms.hud.sails", Mth.floor(this.sail * 100.0))).append(dot);
		}
		if (this.flying()) {
			line.append(Component.translatable("ship.jaymoskingdoms.hud.height", Mth.floor(this.getY()))).append(dot);
		}
		if (row != 0) {
			line.append(Component.translatable(row > 0 ? "ship.jaymoskingdoms.hud.rowing" : "ship.jaymoskingdoms.hud.backing")).append(dot);
		}
		if (this.flooded() > 0) {
			line.append(Component.translatable("ship.jaymoskingdoms.hud.flooded", this.flooded())).append(dot);
		}
		line.append(Component.translatable("ship.jaymoskingdoms.hud.speed", String.format("%.1f", this.speed * 20.0), String.format("%.1f", top * 20.0)));
		if (h.sails > 0) {
			float strength = Winds.strength(level, this.getX(), this.getZ());
			line.append(dot).append(Component.translatable("ship.jaymoskingdoms.hud.wind", Winds.word(strength), Winds.from(),
				Winds.point(this.getYRot()).label()));
		}
		return line;
	}

	/** Its keel's height next tick: easing toward its waterline on the water under it (where it is, if there's none). */
	private double settle(ServerLevel level, Hull h, Vec3 at) {
		double surface = Double.NEGATIVE_INFINITY;
		for (double z : new double[] {0.0, h.minZ + 0.5, h.maxZ - 0.5}) {
			Vec3 w = this.toWorld(0.0, 0.0, z);
			double here = surface(level, w.x, at.y + this.draft(h) + 3.0, w.z, h.lavaProof);
			if (here > surface) {
				surface = here;
				this.onLava = LavaSea.lava(level, BlockPos.containing(w.x, here - 0.2, w.z));
			}
		}
		if (this.flying()) {
			// a balloon: toward the height she's making for, and onto the water if that's under it
			if (surface != Double.NEGATIVE_INFINITY) {
				double afloat = h.floats ? surface - h.draft - h.minY : surface - h.minY;
				if (this.aloft <= afloat) {
					this.aloft = h.floats ? Double.NaN : afloat;
					return at.y + Mth.clamp((afloat - at.y) * SETTLE, -CLIMB, CLIMB);
				}
			}
			return at.y + Mth.clamp((this.aloft - at.y) * SETTLE, -CLIMB, CLIMB);
		}
		if (surface == Double.NEGATIVE_INFINITY) {
			return at.y;
		}
		double target = surface - this.draft(h) - h.minY;
		return at.y + Mth.clamp((target - at.y) * SETTLE, -SETTLE_MOST, SETTLE_MOST);
	}

	/** Whether the sea she lies on is lava (looked at as she settles on it). */
	private boolean onLava;

	/** The sea's surface under (x, z), water or, for a hull that's {@code proof} against it, lava, looking down from {@code fromY} a few blocks (-infinity: none). */
	static double surface(Level level, double x, double fromY, double z, boolean proof) {
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(fromY), Mth.floor(z));
		for (int i = 0; i < 10; i++, p.move(Direction.DOWN)) {
			if (!com.jaymoskingdoms.Loaded.made(level, p)) {
				return Double.NEGATIVE_INFINITY;
			}
			FluidState fluid = level.getFluidState(p);
			if (fluid.is(FluidTags.WATER) || proof && fluid.is(FluidTags.LAVA)) {
				return p.getY() + fluid.getHeight(level, p);
			}
			if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) {
				return Double.NEGATIVE_INFINITY;
			}
		}
		return Double.NEGATIVE_INFINITY;
	}

	/**
	 * Whether, at {@code at} turned {@code yaw}, more than {@code wedged} of its outside runs into something solid (or
	 * unloaded).
	 */
	private boolean strikes(ServerLevel level, Hull h, Vec3 at, float yaw, int wedged) {
		// (partly in unloaded ground she holds still, as ever)
		return wedged == Integer.MAX_VALUE || this.hits(level, h, at, yaw, wedged + 1) > wedged;
	}

	/** (0.7.260) How much of its outside, at {@code at} turned {@code yaw}, is in something solid (or unloaded). */
	private int hits(ServerLevel level, Hull h, Vec3 at, float yaw) {
		return this.hits(level, h, at, yaw, Integer.MAX_VALUE);
	}

	/** {@link #hits}, counting no further than {@code most}. */
	private int hits(ServerLevel level, Hull h, Vec3 at, float yaw, int most) {
		int n = 0;
		BlockPos.MutableBlockPos q = new BlockPos.MutableBlockPos();
		for (int i : h.skin) {
			Piece p = h.pieces.get(i);
			Vec3 w = toWorld(p.x(), p.y() + (h.lo[i] + Math.min(1.0F, h.hi[i])) * 0.5, p.z(), at, yaw);
			q.set(Mth.floor(w.x), Mth.floor(w.y), Mth.floor(w.z));
			if (!com.jaymoskingdoms.Loaded.made(level, q)) {
				// (never into the unloaded)
				return Integer.MAX_VALUE;
			}
			BlockState there = level.getBlockState(q);
			if (!there.isAir() && !there.getCollisionShape(level, q).isEmpty() && ++n >= most) {
				return n;
			}
		}
		return n;
	}

	/** Everything (but players, whose own games move them) standing on it or in it goes along with it. */
	private void carry(ServerLevel level, Hull h, Vec3 from, float yawFrom) {
		float yaw = this.getYRot();
		if (from.equals(this.position()) && yaw == yawFrom) {
			return;
		}
		AABB around = this.getBoundingBox().inflate(1.0);
		for (Entity e : level.getEntities(this, around, e -> !(e instanceof Player) && !(e instanceof Ship) && !e.isPassenger() && !e.noPhysics)) {
			Vec3 local = toLocal(e.getX(), e.getY(), e.getZ(), from, yawFrom);
			if (!this.aboard(local, 0.3) || !resting(h, local, e instanceof LivingEntity)) {
				continue;
			}
			Vec3 now = toWorld(local.x, local.y, local.z, this.position(), yaw);
			e.setPos(now);
			e.setYRot(e.getYRot() + yaw - yawFrom);
			if (e instanceof LivingEntity living) {
				living.setYHeadRot(living.getYHeadRot() + yaw - yawFrom);
				living.yBodyRot += yaw - yawFrom;
			}
		}
	}

	/**
	 * (0.7.307) Whether something at {@code local} (her frame) is on her or in her: in her dry hold, or on one of her pieces
	 * (in a part-block, or standing on one just below; a walker a little higher, mid-stride or jumping). Not what floats in
	 * the sea inside her outline (Andy: "alot of items were following the ship as it sailed instead of floating in the
	 * water outside"), nor what she's sailed into, inside a full block of hers.
	 */
	private static boolean resting(Hull h, Vec3 local, boolean walker) {
		int x = Mth.floor(local.x + 0.5), y = Mth.floor(local.y + 0.01), z = Mth.floor(local.z + 0.5);
		if (h.dry(x, y, z)) {
			return true;
		}
		int at = h.at(x, y, z);
		if (at >= 0) {
			return !h.solid(at);
		}
		for (int down = 1; down <= (walker ? 2 : 1); down++) {
			if (h.at(x, y - down, z) >= 0) {
				return true;
			}
		}
		return false;
	}

	// ---- the helm ----

	/** (0.7.42) The player at her wheel (null: none; a crewed ship's captain steers her without being one). */
	public @Nullable ServerPlayer pilot() {
		for (Entity e : this.getPassengers()) {
			if (e instanceof ServerPlayer p && !p.hasAttached(SEAT)) {
				return p;
			}
		}
		return null;
	}

	/** (0.7.42) The player at her wheel, on either side. */
	public @Nullable Player helmsman() {
		for (Entity e : this.getPassengers()) {
			if (e instanceof Player p && !p.hasAttached(SEAT)) {
				return p;
			}
		}
		return null;
	}

	/** (0.7.42) Her crew aboard (riding her at their stations). */
	public List<LivingEntity> crewAboard() {
		List<LivingEntity> out = new ArrayList<>();
		for (Entity e : this.getPassengers()) {
			if (!(e instanceof Player) && e instanceof LivingEntity living && living.isAlive()) {
				out.add(living);
			}
		}
		return out;
	}

	/** (0.7.42) Takes {@code crewman} aboard at {@code seat} (in her frame). */
	public boolean takeAboard(LivingEntity crewman, Vec3 seat) {
		crewman.setAttached(SEAT, seat);
		Vec3 at = this.toWorld(seat.x, seat.y, seat.z);
		crewman.snapTo(at.x, at.y, at.z, this.getYRot(), 0.0F);
		if (!crewman.startRiding(this, true, false)) {
			crewman.removeAttached(SEAT);
			return false;
		}
		return true;
	}

	/** Where the one at the wheel stands: behind the helm, on its deck. */
	public Vec3 helmStand() {
		Hull h = this.hull();
		if (h == null || h.helm < 0) {
			return this.position();
		}
		Piece p = h.pieces.get(h.helm);
		return this.toWorld(p.x(), p.y(), p.z() - 1.0);
	}

	@Override
	protected void positionRider(Entity passenger, Entity.MoveFunction moveFunction) {
		// (0.7.42) her crew at their stations
		Vec3 seat = passenger.getAttached(SEAT);
		Vec3 at = seat != null ? this.toWorld(seat.x, seat.y, seat.z) : this.helmStand();
		moveFunction.accept(passenger, at.x, at.y, at.z);
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		if (passenger instanceof Player && !passenger.hasAttached(SEAT)) {
			// one at her wheel, and (a crewed ship's) not while her captain still has it
			return this.helmsman() == null && (this.crew == null || !this.crew.captained(this)) && (skyfaring == null || !skyfaring.keepsWheel(this));
		}
		// (0.7.42) her crew, at their stations
		return passenger.hasAttached(SEAT) && this.getPassengers().size() < MOST_CREW;
	}

	@Override
	protected void removePassenger(Entity passenger) {
		super.removePassenger(passenger);
		if (StarShips.crossing) {
			return;
		}
		if (passenger instanceof Player) {
			// (a gunner steps off where they stood, not at her wheel)
			this.stepsOff = passenger.getAttached(SEAT);
			if (this.stepsOff != null) {
				if (!this.level().isClientSide()) {
					passenger.removeAttached(SEAT);
				}
				return;
			}
		} else {
			passenger.removeAttached(SEAT);
		}
		// leaving the wheel of a ship lying still drops anchor; under way, she drifts (sails furling) with you on deck
		if (this.level() instanceof ServerLevel && !this.isRemoved() && passenger instanceof ServerPlayer player && player.isShiftKeyDown()) {
			if (StarShips.deep(this.level())) {
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.star.left_helm"));
			} else if (Math.abs(this.speed) > STILL || this.crew == null && helmsmanship != null && helmsmanship.posted(this)) {
				player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.left_helm"));
			} else {
				this.anchor(player);
			}
		}
	}

	@Override
	public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
		Vec3 seat = passenger instanceof Player ? this.stepsOff : passenger.getAttached(SEAT);
		this.stepsOff = null;
		return (seat != null ? this.toWorld(seat.x, seat.y, seat.z) : this.helmStand()).add(0.0, 0.05, 0.0);
	}

	// ---- dropping anchor ----

	/**
	 * It swings to the nearest straight heading and its blocks go back into the world where it lies, everyone aboard
	 * with them. False (and {@code by} is told why) if something is in the way.
	 */
	boolean anchor(@Nullable ServerPlayer by) {
		if (!(this.level() instanceof ServerLevel level) || StarShips.deep(level)) {
			// (nothing to lie on out in the dark)
			return false;
		}
		this.unshine(level);
		Hull h = this.hull();
		if (h == null) {
			this.discard();
			return true;
		}
		// the nearest straight heading where it lies, else the other one beside it, else nudged a block or two off
		float quarters = this.getYRot() / 90.0F;
		int near = Math.round(quarters);
		int[] headings = {near, quarters > near ? near + 1 : near - 1};
		BlockPos lies = BlockPos.containing(this.getX(), Math.round(this.getY()), this.getZ());
		int quarter = 0;
		BlockPos origin = null;
		List<BlockPos> where = null;
		search:
		for (int r = 0; r <= NUDGE; r++) {
			for (int heading : headings) {
				for (int dx = -r; dx <= r; dx++) {
					for (int dz = -r; dz <= r; dz++) {
						if (Math.max(Math.abs(dx), Math.abs(dz)) != r) {
							continue;
						}
						quarter = Math.floorMod(heading, 4);
						origin = lies.offset(dx, 0, dz);
						where = this.room(level, h, origin, QUARTERS[quarter]);
						if (where != null) {
							break search;
						}
					}
				}
			}
		}
		if (where == null) {
			if (by != null) {
				by.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.no_room"));
			}
			return false;
		}
		Rotation turn = QUARTERS[quarter];
		// everyone aboard comes down with it, where they stood on it
		Vec3 snapped = new Vec3(origin.getX() + 0.5, origin.getY(), origin.getZ() + 0.5);
		float yaw = quarter * 90.0F;
		List<Entity> aboard = new ArrayList<>();
		List<Vec3> spots = new ArrayList<>();
		for (Entity e : level.getEntities(this, this.getBoundingBox().inflate(1.0), e -> !(e instanceof Ship))) {
			Vec3 local = this.toLocal(e.position());
			Vec3 seat = e.getVehicle() == this ? e.getAttached(SEAT) : null;
			if (seat != null) {
				// (0.7.179) her crew where they stood, not all heaped at her wheel
				local = seat;
			} else if (e.getVehicle() == this && h.helm >= 0) {
				Piece helm = h.pieces.get(h.helm);
				local = new Vec3(helm.x(), helm.y(), helm.z() - 1.0);
			} else if (!this.aboard(local, 0.5)) {
				continue;
			}
			aboard.add(e);
			spots.add(toWorld(local.x, local.y, local.z, snapped, yaw));
		}
		this.saveCargo(level);
		int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
		for (int i = 0; i < h.pieces.size(); i++) {
			BlockState state = h.pieces.get(i).blockState().rotate(turn);
			level.setBlock(where.get(i), state, quiet);
		}
		for (Map.Entry<Integer, CompoundTag> e : this.cargoTags.entrySet()) {
			BlockPos at = where.get(e.getKey());
			BlockEntity be = BlockEntity.loadStatic(at, level.getBlockState(at), e.getValue(), level.registryAccess());
			if (be != null) {
				level.setBlockEntity(be);
			}
		}
		// the dry hold is dry again (but for what water's still in her, lying in her lowest cells: Flooding)
		int water = this.flooded();
		for (long cell : h.enclosed) {
			BlockPos at = origin.offset(BlockPos.of(cell).rotate(turn));
			BlockPos c = BlockPos.of(cell);
			if (this.wetInHold(h, c.getX(), c.getY(), c.getZ())) {
				if (level.getBlockState(at).isAir() || level.getBlockState(at).canBeReplaced() && level.getFluidState(at).isEmpty()) {
					level.setBlock(at, (this.onLava ? Blocks.LAVA : Blocks.WATER).defaultBlockState(), quiet);
				}
				continue;
			}
			if (!level.getFluidState(at).isEmpty() && !level.getBlockState(at).hasProperty(BlockStateProperties.WATERLOGGED)) {
				level.setBlock(at, Blocks.AIR.defaultBlockState(), quiet);
			}
		}
		if (water > 0 && h.helm >= 0) {
			Flooding.remember(level, where.get(h.helm));
		}
		Float lines = this.getAttached(LINES);
		if (lines != null && h.helm >= 0) {
			laidOn(level, where.get(h.helm), lines);
		}
		// her berths are beds in the world again (Berths)
		Map<Long, BlockPos> beds = new HashMap<>();
		for (int i = 0; i < h.pieces.size(); i++) {
			Piece p = h.pieces.get(i);
			if (p.blockState().getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
				beds.put(BlockPos.asLong(p.x(), p.y(), p.z()), where.get(i));
			}
		}
		Berths.anchored(level, this, beds);
		this.cargo.clear();
		this.cargoTags.clear();
		this.ejectPassengers();
		this.discard();
		for (int i = 0; i < aboard.size(); i++) {
			Vec3 s = spots.get(i);
			Entity on = aboard.get(i);
			// (0.7.281) set down where they stood on deck, held or not
			com.jaymoskingdoms.Attention.carry(() -> on.teleportTo(s.x, s.y + 0.02, s.z));
		}
		level.playSound(null, origin, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.4F, 0.6F);
		level.playSound(null, origin, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0F, 0.7F);
		return true;
	}

	/** Her anchor let go by someone aboard who isn't a player (a helmsman told to): false if there's no room for her. */
	public boolean dropAnchor() {
		return this.anchor(null);
	}

	/** Where each of its blocks would go, put down at {@code origin} turned {@code turn}; null if anything's in the way. */
	@Nullable
	private List<BlockPos> room(ServerLevel level, Hull h, BlockPos origin, Rotation turn) {
		// everything must have room: water, air or loose plants
		List<BlockPos> where = new ArrayList<>(h.pieces.size());
		for (Piece p : h.pieces) {
			BlockPos at = origin.offset(new BlockPos(p.x(), p.y(), p.z()).rotate(turn));
			BlockState there = level.getBlockState(at);
			if (!com.jaymoskingdoms.Loaded.made(level, at) || !(there.isAir() || there.canBeReplaced() || !there.getFluidState().isEmpty() && !part(there))) {
				return null;
			}
			where.add(at);
		}
		return where;
	}

	// ---- its hold ----

	private void loadCargo(ServerLevel level) {
		Hull h = this.hull();
		if (h == null) {
			return;
		}
		for (Map.Entry<Integer, CompoundTag> e : this.cargoTags.entrySet()) {
			if (e.getKey() >= h.pieces.size()) {
				continue;
			}
			Piece p = h.pieces.get(e.getKey());
			BlockEntity be = BlockEntity.loadStatic(BlockPos.ZERO, p.blockState(), e.getValue(), level.registryAccess());
			if (be != null) {
				this.cargo.put(e.getKey(), be);
			}
		}
		this.refreshShown(level);
	}

	/** What her client is sent to draw the block entities aboard ({@link #SHOWN}). */
	private void refreshShown(Level level) {
		List<Shown> out = new ArrayList<>();
		for (Map.Entry<Integer, BlockEntity> e : this.cargo.entrySet()) {
			CompoundTag tag;
			try {
				tag = e.getValue().getUpdateTag(level.registryAccess());
			} catch (RuntimeException ex) {
				continue;
			}
			if (!tag.isEmpty()) {
				out.add(new Shown(e.getKey(), tag));
			}
		}
		if (out.isEmpty()) {
			if (this.hasAttached(SHOWN)) {
				this.removeAttached(SHOWN);
			}
		} else {
			this.setAttached(SHOWN, List.copyOf(out));
		}
	}

	/**
	 * Her furnaces, smokers, blast furnaces and brewing stands work on under way ({@link ShipWorks}); a furnace that lights
	 * up or goes out changes her piece to match.
	 */
	private void work(ServerLevel level, Hull h) {
		if (this.cargo.isEmpty()) {
			return;
		}
		for (Map.Entry<Integer, BlockEntity> e : List.copyOf(this.cargo.entrySet())) {
			BlockEntity be = e.getValue();
			int i = e.getKey();
			if (i >= h.pieces.size() || !ShipWorks.works(be)) {
				continue;
			}
			BlockState state = h.pieces.get(i).blockState();
			if (state.getBlock() != be.getBlockState().getBlock()) {
				continue;
			}
			BlockState next = ShipWorks.tick(level, this, i, be.getBlockState(), be);
			if (next != null && next != state) {
				this.setPiece(i, next);
			}
		}
	}

	/**
	 * (0.7.490) Everything in her chests and barrels, up to {@code most} stacks, taken out of them: a sea rover's prize
	 * when she is sunk by one. Empty if she carries nothing.
	 */
	public List<ItemStack> takeCargo(int most) {
		List<ItemStack> out = new ArrayList<>();
		for (BlockEntity be : this.cargo.values()) {
			if (!(be instanceof Container chest)) {
				continue;
			}
			for (int slot = 0; slot < chest.getContainerSize() && out.size() < most; slot++) {
				ItemStack stack = chest.removeItemNoUpdate(slot);
				if (!stack.isEmpty()) {
					out.add(stack);
				}
			}
		}
		return out;
	}

	/** How many of what {@code what} matches lie in her chests and barrels. */
	public int inHold(java.util.function.Predicate<ItemStack> what) {
		int n = 0;
		for (BlockEntity be : this.cargo.values()) {
			if (be instanceof Container chest) {
				for (int slot = 0; slot < chest.getContainerSize(); slot++) {
					ItemStack stack = chest.getItem(slot);
					if (!stack.isEmpty() && what.test(stack)) {
						n += stack.getCount();
					}
				}
			}
		}
		return n;
	}

	/** Up to {@code most} of what {@code what} matches taken out of her chests and barrels (the first found): what was taken. */
	public ItemStack fromHold(java.util.function.Predicate<ItemStack> what, int most) {
		ItemStack out = ItemStack.EMPTY;
		for (BlockEntity be : this.cargo.values()) {
			if (!(be instanceof Container chest)) {
				continue;
			}
			for (int slot = 0; slot < chest.getContainerSize() && out.getCount() < most; slot++) {
				ItemStack stack = chest.getItem(slot);
				if (stack.isEmpty() || !what.test(stack) || !out.isEmpty() && !ItemStack.isSameItemSameComponents(out, stack)) {
					continue;
				}
				ItemStack taken = stack.split(most - out.getCount());
				if (out.isEmpty()) {
					out = taken;
				} else {
					out.grow(taken.getCount());
				}
				chest.setChanged();
			}
		}
		return out;
	}

	/** {@code stack} stowed in her chests and barrels, as much as they take: what wouldn't go in. */
	public ItemStack intoHold(ItemStack stack) {
		for (BlockEntity be : this.cargo.values()) {
			if (be instanceof Container chest && !stack.isEmpty()) {
				for (int slot = 0; slot < chest.getContainerSize() && !stack.isEmpty(); slot++) {
					ItemStack there = chest.getItem(slot);
					if (there.isEmpty()) {
						chest.setItem(slot, stack.copy());
						stack = ItemStack.EMPTY;
					} else if (ItemStack.isSameItemSameComponents(there, stack) && there.getCount() < there.getMaxStackSize()) {
						int n = Math.min(stack.getCount(), there.getMaxStackSize() - there.getCount());
						there.grow(n);
						stack.shrink(n);
					}
				}
				chest.setChanged();
			}
		}
		return stack;
	}

	private void saveCargo(Level level) {
		for (Map.Entry<Integer, BlockEntity> e : this.cargo.entrySet()) {
			this.cargoTags.put(e.getKey(), e.getValue().saveWithFullMetadata(level.registryAccess()));
		}
	}

	/** {@code player} uses the block of it at (x, y, z) in its frame: the helm takes the wheel, a chest opens. */
	void use(ServerPlayer player, int x, int y, int z) {
		Hull h = this.hull();
		if (h == null || this.isRemoved()) {
			return;
		}
		int i = h.at(x, y, z);
		if (i < 0 && !h.dry(x, y, z) || player.position().distanceTo(this.toWorld(x, y + 0.5, z)) > REACH) {
			return;
		}
		// (salvage) bailing her hold with a bucket, or soaking it up with a sponge
		if (this.flooded() > 0 && this.pump(player)) {
			return;
		}
		if (i < 0) {
			return;
		}
		BlockState state = h.pieces.get(i).blockState();
		if (state.getBlock() instanceof net.minecraft.world.level.block.BedBlock) {
			// a berth: your spawn is kept here, wherever she sails, and at night you can sleep in it
			Berths.use(player, this, x, y, z);
			return;
		}
		if (state.getBlock() instanceof HelmBlock) {
			if (i == h.helm && !player.isPassenger() && StarCrews.turnsKey(this, player)) {
				if (this.crew != null && this.crew.captained(this)) {
					// (a raft trader keeps his own helm, but he'd sell her: TraderRafts)
					player.sendOverlayMessage(Component.translatable(com.jaymoskingdoms.ShipRounds.WANDER.equals(this.crew.flag)
						? "ship.jaymoskingdoms.raft.helm_held" : "ship.jaymoskingdoms.crew.helm_held"));
				} else if (this.helmsman() == null) {
					player.startRiding(this);
				}
			}
			return;
		}
		if (state.getBlock() instanceof ShipCannonBlock && this.level() instanceof ServerLevel level) {
			InteractionHand hand = player.getMainHandItem().isEmpty() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
			ShipCannonBlock.Handled done = ShipCannonBlock.handle(state, player.getItemInHand(hand), player, hand);
			if (done != null) {
				if (done.fires()) {
					// (0.7.490) run back, and queued to run out again after its recoil
					this.recoil(i, done.next());
					this.fireGun(level, i, state, player);
				} else {
					this.setPiece(i, done.next());
					Vec3 at = this.toWorld(x, y + 0.5, z);
					level.playSound(null, at.x, at.y, at.z, SoundEvents.SAND_PLACE, SoundSource.BLOCKS, 0.8F, 0.7F);
				}
			}
			return;
		}
		if (state.getBlock() instanceof BombHatchBlock && this.flying() && this.level() instanceof ServerLevel level) {
			// a bomb hatch in a balloon's deck: a powder keg from her hold let fall through it on what's below
			com.jaymoskingdoms.SkyShips.hatch(level, this, x, y, z, player);
			return;
		}
		if (state.getBlock() instanceof DeckUse used) {
			used.usedAboard(this, i, state, player);
			return;
		}
		BlockEntity be = this.cargo.get(i);
		// (0.7.42) a crewed ship's hold: each player's own share, once the crew can't keep them out of it
		if (this.crew != null && this.crew.hold == BlockPos.asLong(x, y, z) && captaincy != null && this.level() instanceof ServerLevel level) {
			Container share = captaincy.hold(level, this, this.crew, player);
			if (share != null) {
				Container held = new Held(share, this, i);
				this.level().playSound(null, player.blockPosition(), SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 0.8F);
				player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new ChestMenu(MenuType.GENERIC_9x3, id, inventory, held, 3),
					Component.translatable("ship.jaymoskingdoms.crew.hold", this.crew.name)));
			}
			return;
		}
		if (be != null && ShipLoot.is(be)) {
			// a Lootr chest or barrel she sailed off with (a boat the world made): each player their own share, as ashore
			if (be.getLevel() == null) {
				be.setLevel(this.level());
			}
			Container share = ShipLoot.share(be, player);
			if (share != null && share.getContainerSize() % 9 == 0 && share.getContainerSize() <= 54) {
				int rows = share.getContainerSize() / 9;
				Container held = new Held(share, this, i);
				MenuType<?>[] types = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3, MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};
				this.level().playSound(null, player.blockPosition(), SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);
				player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new ChestMenu(types[rows - 1], id, inventory, held, rows), state.getBlock().getName()));
				return;
			}
		}
		if (be instanceof Container chest && chest.getContainerSize() % 9 == 0 && chest.getContainerSize() <= 54) {
			if (be.getLevel() == null) {
				be.setLevel(this.level());
			}
			int rows = chest.getContainerSize() / 9;
			Container held = new Held(chest, this, i);
			MenuType<?>[] types = {MenuType.GENERIC_9x1, MenuType.GENERIC_9x2, MenuType.GENERIC_9x3, MenuType.GENERIC_9x4, MenuType.GENERIC_9x5, MenuType.GENERIC_9x6};
			this.level().playSound(null, player.blockPosition(), SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);
			player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new ChestMenu(types[rows - 1], id, inventory, held, rows), state.getBlock().getName()));
		} else if (be != null && ShipWorks.works(be)) {
			// a furnace or brewing stand: it works on under way, and opens from the deck
			if (be.getLevel() == null) {
				be.setLevel(this.level());
			}
			Container held = new Held(be instanceof Container c ? c : new net.minecraft.world.SimpleContainer(0), this, i);
			this.level().playSound(null, player.blockPosition(), SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.4F, 1.0F);
			player.openMenu(new SimpleMenuProvider((id, inventory, p) -> ShipWorks.menu(be, id, inventory, held), state.getBlock().getName()));
		} else if (be != null) {
			player.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.anchor_to_use"));
		}
	}

	/**
	 * (salvage) {@code player} bails her hold with the empty bucket in their hand (a bucket of water comes up), or soaks it up
	 * with a dry sponge. True if they did.
	 */
	private boolean pump(ServerPlayer player) {
		for (InteractionHand hand : InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);
			int water = this.flooded();
			if (held.is(net.minecraft.world.item.Items.BUCKET)) {
				this.setFlooded(water - Flooding.BUCKET);
				player.setItemInHand(hand, net.minecraft.world.item.ItemUtils.createFilledResult(held, player,
					new ItemStack(net.minecraft.world.item.Items.WATER_BUCKET)));
				this.level().playSound(null, player.blockPosition(), SoundEvents.BUCKET_FILL, SoundSource.PLAYERS, 1.0F, 1.0F);
			} else if (held.is(net.minecraft.world.item.Items.SPONGE)) {
				this.setFlooded(water - Flooding.SPONGE);
				player.setItemInHand(hand, net.minecraft.world.item.ItemUtils.createFilledResult(held, player,
					new ItemStack(net.minecraft.world.item.Items.WET_SPONGE)));
				this.level().playSound(null, player.blockPosition(), SoundEvents.SPONGE_ABSORB, SoundSource.PLAYERS, 1.0F, 1.0F);
			} else {
				continue;
			}
			player.swing(hand, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			int left = this.flooded();
			player.sendOverlayMessage(left > 0 ? Component.translatable("ship.jaymoskingdoms.salvage.pumping", left)
				: Component.translatable("ship.jaymoskingdoms.salvage.pumped"));
			return true;
		}
		return false;
	}

	/** A chest of its hold, open: it closes if the ship sails off or anchors. */
	private record Held(Container chest, Ship ship, int piece) implements Container {
		@Override
		public int getContainerSize() {
			return this.chest.getContainerSize();
		}

		@Override
		public boolean isEmpty() {
			return this.chest.isEmpty();
		}

		@Override
		public ItemStack getItem(int slot) {
			return this.chest.getItem(slot);
		}

		@Override
		public ItemStack removeItem(int slot, int count) {
			return this.chest.removeItem(slot, count);
		}

		@Override
		public ItemStack removeItemNoUpdate(int slot) {
			return this.chest.removeItemNoUpdate(slot);
		}

		@Override
		public void setItem(int slot, ItemStack stack) {
			this.chest.setItem(slot, stack);
		}

		@Override
		public void setChanged() {
			// a chest of hers is out of the world (its own setChanged would stir the blocks where it once stood); a player's
			// share of a Lootr chest is kept by Lootr, which saves it on this
			if (!(this.chest instanceof BlockEntity)) {
				this.chest.setChanged();
			}
		}

		@Override
		public boolean stillValid(Player player) {
			Hull h = this.ship.hull();
			if (this.ship.isRemoved() || h == null || this.piece >= h.pieces.size()) {
				return false;
			}
			Ship.Piece p = h.pieces.get(this.piece);
			return player.position().distanceTo(this.ship.toWorld(p.x(), p.y() + 0.5, p.z())) <= REACH;
		}

		@Override
		public void clearContent() {
			this.chest.clearContent();
		}
	}

	// ---- her guns ----

	/** One of her blocks becomes {@code state} (a gun loaded or fired). */
	void setPiece(int i, BlockState state) {
		Hull h = this.hull();
		if (h == null || i < 0 || i >= h.pieces.size()) {
			return;
		}
		List<Piece> pieces = new ArrayList<>(h.pieces);
		Piece p = pieces.get(i);
		pieces.set(i, new Piece(Block.getId(state), p.x(), p.y(), p.z()));
		this.setAttached(PIECES, List.copyOf(pieces));
	}

	/**
	 * (0.7.490) Gun {@code i} has just fired and is now {@code state} (emptied): it's run back on its carriage (its model slid
	 * back, {@link ShipCannonBlock#RECOILED}) and run out again {@link ShipCannonBlock#RECOIL_TICKS} later ({@link #runOut}).
	 */
	private void recoil(int i, BlockState state) {
		Hull h = this.hull();
		if (h == null || i < 0 || i >= h.pieces.size()) {
			return;
		}
		// (0.7.490) kept by where the gun sits, not its piece number: pieces smashed out before she runs out shift the numbers
		Piece p = h.pieces.get(i);
		this.setPiece(i, state.setValue(ShipCannonBlock.RECOILED, true));
		this.recoiled.add(new long[] {BlockPos.asLong(p.x(), p.y(), p.z()), this.tickCount + ShipCannonBlock.RECOIL_TICKS});
	}

	/** (0.7.490) The guns whose recoil is over are run out again. */
	private void runOut(Hull h) {
		if (this.recoiled.isEmpty()) {
			if (this.tickCount % 100 == 0) {
				// one saved still run back (she was unloaded just after firing) is run out too
				for (int i : h.cannons) {
					BlockState state = h.pieces.get(i).blockState();
					if (state.getBlock() instanceof ShipCannonBlock && state.getValue(ShipCannonBlock.RECOILED)) {
						this.setPiece(i, state.setValue(ShipCannonBlock.RECOILED, false));
					}
				}
			}
			return;
		}
		for (java.util.Iterator<long[]> it = this.recoiled.iterator(); it.hasNext(); ) {
			long[] r = it.next();
			if (r[1] > this.tickCount) {
				continue;
			}
			it.remove();
			Hull now = this.hull();
			int i = now == null ? -1 : now.index.get(r[0]);
			if (i < 0 || i >= now.pieces.size()) {
				continue;
			}
			BlockState state = now.pieces.get(i).blockState();
			if (state.getBlock() instanceof ShipCannonBlock && state.getValue(ShipCannonBlock.RECOILED)) {
				this.setPiece(i, state.setValue(ShipCannonBlock.RECOILED, false));
			}
		}
	}

	/** The way a gun aboard points, in the world (x, z), its muzzle facing {@code facing} in her frame. */
	private double[] worldWay(Direction facing) {
		float c = Mth.cos(this.getYRot() * Mth.DEG_TO_RAD), s = Mth.sin(this.getYRot() * Mth.DEG_TO_RAD);
		return new double[] {facing.getStepX() * c - facing.getStepZ() * s, facing.getStepX() * s + facing.getStepZ() * c};
	}

	// ---- (0.7.42) her guns, for her crew ----

	/** Her guns' keys (each one's place in her frame, packed as a block position), bow to stern. */
	public List<Long> guns() {
		Hull h = this.hull();
		List<Long> out = new ArrayList<>();
		if (h != null) {
			for (int i : h.cannons) {
				Piece p = h.pieces.get(i);
				out.add(BlockPos.asLong(p.x(), p.y(), p.z()));
			}
		}
		return out;
	}

	private @Nullable BlockState gunState(long key) {
		Hull h = this.hull();
		int i = h == null ? -1 : h.index.get(key);
		if (i < 0) {
			return null;
		}
		BlockState state = h.pieces.get(i).blockState();
		return state.getBlock() instanceof ShipCannonBlock ? state : null;
	}

	/** Whether the gun at {@code key} is still aboard, and loaded with powder and shot. */
	public boolean gunLoaded(long key) {
		BlockState state = this.gunState(key);
		return state != null && state.getValue(ShipCannonBlock.LOAD).loaded();
	}

	/** (0.7.490) What the gun at {@code key} is loaded with, or null if it's empty (or gone). */
	public @Nullable ShotKind gunKind(long key) {
		BlockState state = this.gunState(key);
		return state == null ? null : ShotKind.of(state.getValue(ShipCannonBlock.LOAD));
	}

	/** Whether the gun at {@code key} is still aboard. */
	public boolean hasGun(long key) {
		return this.gunState(key) != null;
	}

	/** Her crew load the gun at {@code key} with {@code kind} (powder and shot at once). */
	public void loadGun(long key, ShotKind kind) {
		BlockState state = this.gunState(key);
		if (state != null && !state.getValue(ShipCannonBlock.LOAD).loaded()) {
			this.setPiece(this.hull().index.get(key), state.setValue(ShipCannonBlock.LOAD, kind.load()));
		}
	}

	/** The middle of the gun at {@code key}, in the world. */
	public Vec3 gunAt(long key) {
		BlockPos p = BlockPos.of(key);
		return this.toWorld(p.getX(), p.getY() + 0.5, p.getZ());
	}

	/** The way the gun at {@code key} points, in the world (x, z), or null if it's gone. */
	public double @Nullable [] gunWay(long key) {
		BlockState state = this.gunState(key);
		return state == null ? null : this.worldWay(state.getValue(ShipCannonBlock.FACING));
	}

	/** Her crew fire the (loaded) gun at {@code key} along {@code dir}, laid by {@code gunner}. False if it couldn't. */
	public boolean fireGunAlong(ServerLevel level, long key, Vec3 dir, @Nullable Entity gunner) {
		BlockState state = this.gunState(key);
		ShotKind kind = state == null ? null : ShotKind.of(state.getValue(ShipCannonBlock.LOAD));
		if (state == null || kind == null) {
			return false;
		}
		this.recoil(this.hull().index.get(key), state.setValue(ShipCannonBlock.LOAD, ShipCannonBlock.Load.EMPTY));
		ShipCannonBlock.fireAlong(level, this.gunAt(key), dir, gunner, this, kind);
		return true;
	}

	/** The sea's winds tear one of her sails away (a waterspout's core). False if she has none left. */
	boolean tearSail(ServerLevel level) {
		Hull h = this.hull();
		if (h == null) {
			return false;
		}
		List<Integer> sails = new ArrayList<>();
		for (int i = 0; i < h.pieces.size(); i++) {
			if (h.pieces.get(i).blockState().getBlock() instanceof SailBlock) {
				sails.add(i);
			}
		}
		if (sails.isEmpty()) {
			return false;
		}
		java.util.Set<Integer> gone = new java.util.HashSet<>();
		gone.add(sails.get(level.getRandom().nextInt(sails.size())));
		this.smash(level, h, gone);
		return true;
	}

	/** The sea comes aboard: {@code water} more blocks of it in her hold (no more than her hold holds). */
	public void shipWater(int water) {
		Hull h = this.hull();
		if (h != null && water > 0) {
			this.setFlooded(Math.min(h.holdSize(), this.flooded() + water));
		}
	}

	/** (0.7.206) Pulls her (a whale on a harpoon line made fast aboard, or a whale's charge), taken up at her next move. */
	public void tow(Vec3 pull) {
		this.towed = this.towed.add(pull);
	}

	/** How far she moved last tick (blocks, in the world). */
	public Vec3 drift() {
		return this.drift;
	}

	/**
	 * (0.7.260) Her captain, lying stuck, has her warped off: her sails struck and her crew hauling her astern for
	 * {@code ticks} (as fast as {@link #KEDGE}), whatever her helm says.
	 */
	public void kedge(int ticks) {
		this.kedging = Math.max(this.kedging, ticks);
	}

	/** Something under her takes her by the hull for {@code ticks}: no way on her whatever her helm, sails or oars say (she still turns). */
	public void holdFast(int ticks) {
		this.heldFast = Math.max(this.heldFast, ticks);
	}

	public boolean heldFast() {
		return this.heldFast > 0;
	}

	/**
	 * (0.7.307) She rides at anchor where she lies for {@code ticks} (her anchor let go: no way on her, no turn, nothing
	 * tows her off), her blocks staying hers. A whaler cutting in a whale lashed alongside (Andy: "the boat should weigh
	 * anchor when the whale is attached").
	 */
	public void rideAtAnchor(int ticks) {
		this.riding = Math.max(this.riding, ticks);
	}

	/** (0.7.307) Whether she's riding at anchor at sea ({@link #rideAtAnchor}). */
	public boolean ridingAtAnchor() {
		return this.riding > 0;
	}

	/**
	 * (0.7.307) Her piece at (x, y, z) in her frame becomes {@code state}, or (none there) she's given a new one. False if
	 * that would leave her without a hull.
	 */
	public boolean setPieceAt(int x, int y, int z, BlockState state) {
		Hull h = this.hull();
		if (h == null) {
			return false;
		}
		int i = h.at(x, y, z);
		if (i >= 0) {
			this.setPiece(i, state);
			return true;
		}
		List<Piece> pieces = new ArrayList<>(h.pieces);
		pieces.add(new Piece(Block.getId(state), x, y, z));
		this.setAttached(PIECES, List.copyOf(pieces));
		return true;
	}

	/** Whether she's being warped off ({@link #kedge}). */
	public boolean kedging() {
		return this.kedging > 0;
	}

	/** Her way (blocks a tick; astern below 0), and how far her sails are set (0 to 1). */
	public double way() {
		return this.speed;
	}

	public double sailsSet() {
		return this.sail;
	}

	/** Her top speed under sail on her heading, and under oars (blocks a tick; 0 with none). */
	public double sailSpeed() {
		Hull h = this.hull();
		return h == null ? 0.0 : this.topSpeed(h);
	}

	public double oarSpeed() {
		Hull h = this.hull();
		return h == null ? 0.0 : this.rowSpeed(h);
	}

	/** Gun {@code i} (as it was, loaded, in {@code state}) fires. */
	private void fireGun(ServerLevel level, int i, BlockState state, @Nullable Player gunner) {
		Hull h = this.hull();
		if (h == null) {
			return;
		}
		Piece p = h.pieces.get(i);
		double[] way = this.worldWay(state.getValue(ShipCannonBlock.FACING));
		ShotKind kind = ShotKind.of(state.getValue(ShipCannonBlock.LOAD));
		ShipCannonBlock.fire(level, this.toWorld(p.x(), p.y() + 0.5, p.z()), way[0], way[1], gunner, this, kind == null ? ShotKind.ROUND : kind);
	}

	/**
	 * {@code by}, at her helm, fires a broadside: every loaded gun on the side they look to, one after another. Tells them
	 * if none are.
	 */
	void broadside(ServerPlayer by) {
		Hull h = this.hull();
		if (h == null || this.getFirstPassenger() != by || !(this.level() instanceof ServerLevel)) {
			return;
		}
		double lx = -Mth.sin(by.getYRot() * Mth.DEG_TO_RAD), lz = Mth.cos(by.getYRot() * Mth.DEG_TO_RAD);
		int when = this.tickCount + 1;
		boolean any = false;
		for (int i : h.cannons) {
			BlockState state = h.pieces.get(i).blockState();
			if (!state.getValue(ShipCannonBlock.LOAD).loaded()) {
				continue;
			}
			double[] way = this.worldWay(state.getValue(ShipCannonBlock.FACING));
			if (way[0] * lx + way[1] * lz < BROADSIDE_ARC) {
				continue;
			}
			boolean queued = false;
			for (int[] v : this.volley) {
				queued |= v[0] == i;
			}
			if (!queued) {
				this.volley.add(new int[] {i, when});
				when += BROADSIDE_GAP;
				any = true;
			}
		}
		if (!any) {
			by.sendOverlayMessage(Component.translatable("ship.jaymoskingdoms.no_guns_that_way"));
		}
	}

	/** The guns of a broadside whose turn it is fire (if they're still there and loaded). */
	private void fireVolley(ServerLevel level, Hull h) {
		if (this.volley.isEmpty()) {
			return;
		}
		for (java.util.Iterator<int[]> it = this.volley.iterator(); it.hasNext(); ) {
			int[] v = it.next();
			if (v[1] > this.tickCount) {
				continue;
			}
			it.remove();
			Hull now = this.hull();
			if (now == null || v[0] >= now.pieces.size()) {
				continue;
			}
			BlockState state = now.pieces.get(v[0]).blockState();
			if (state.getBlock() instanceof ShipCannonBlock && state.getValue(ShipCannonBlock.LOAD).loaded()) {
				BlockState empty = state.setValue(ShipCannonBlock.LOAD, ShipCannonBlock.Load.EMPTY);
				this.recoil(v[0], empty);
				this.fireGun(level, v[0], state, this.pilot());
			}
		}
	}

	// ---- holed and sinking ----

	/** The block of hers at {@code world} (what a shot there strikes), or null: none of her there. */
	public @Nullable BlockState pieceAt(Vec3 world) {
		Hull h = this.hull();
		if (h == null) {
			return null;
		}
		Vec3 l = this.toLocal(world);
		int i = h.at(Mth.floor(l.x + 0.5), Mth.floor(l.y), Mth.floor(l.z + 0.5));
		return i < 0 ? null : h.pieces.get(i).blockState();
	}

	/**
	 * Round shot at {@code world}: if it's in one of her blocks, the blocks round it are smashed out (sailcloth is only
	 * torn, and the ball flies on) and true. She goes down if she's holed at the waterline (half her hold there flooded)
	 * or can no longer float. Her helm is too stout to smash.
	 */
	public boolean struck(Vec3 world, @Nullable Entity by) {
		Hull h = this.hull();
		if (h == null || this.isRemoved() || !(this.level() instanceof ServerLevel level)) {
			return false;
		}
		Vec3 l = this.toLocal(world);
		int x = Mth.floor(l.x + 0.5), y = Mth.floor(l.y), z = Mth.floor(l.z + 0.5);
		int i = h.at(x, y, z);
		if (i < 0) {
			return false;
		}
		if (by != null) {
			this.holedBy = by.getUUID();
		}
		BlockState state = h.pieces.get(i).blockState();
		boolean in = false;
		for (AABB box : state.getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO).toAabbs()) {
			in |= box.inflate(0.05).contains(l.x - x + 0.5, l.y - y, l.z - z + 0.5);
		}
		if (!in) {
			return false;
		}
		java.util.Set<Integer> gone = new java.util.HashSet<>();
		if (state.getBlock() instanceof SailBlock) {
			gone.add(i);
			this.smash(level, h, gone);
			return false;
		}
		for (int j = 0; j < h.pieces.size(); j++) {
			Piece p = h.pieces.get(j);
			if (j != h.helm && j != h.engine && l.distanceTo(new Vec3(p.x(), p.y() + 0.5, p.z())) <= HOLE) {
				gone.add(j);
			}
		}
		this.smash(level, h, gone);
		return true;
	}

	/**
	 * (0.7.490) Chain shot at {@code world}: her sails, and a balloon's bag, within reach of it are torn away (her timbers untouched). 1 if it tore
	 * any, 2 if it met her hull (where it stops), 0 if it's not in her.
	 */
	public int rigged(Vec3 world, @Nullable Entity by) {
		Hull h = this.hull();
		if (h == null || this.isRemoved() || !(this.level() instanceof ServerLevel level)) {
			return 0;
		}
		Vec3 l = this.toLocal(world);
		int i = h.at(Mth.floor(l.x + 0.5), Mth.floor(l.y), Mth.floor(l.z + 0.5));
		boolean balloon = this.underBag(h);
		java.util.Set<Integer> gone = new java.util.HashSet<>();
		for (int j = 0; j < h.pieces.size(); j++) {
			Piece p = h.pieces.get(j);
			if ((p.blockState().getBlock() instanceof SailBlock || balloon && h.hung(p)) && l.distanceTo(new Vec3(p.x(), p.y() + 0.5, p.z())) <= CHAIN_REACH) {
				gone.add(j);
			}
		}
		if (!gone.isEmpty()) {
			if (by != null) {
				this.holedBy = by.getUUID();
			}
			this.smash(level, h, gone);
			return 1;
		}
		return i >= 0 && !(h.pieces.get(i).blockState().getBlock() instanceof SailBlock) ? 2 : 0;
	}

	/** Her pieces {@code gone} are smashed out: splinters, some wash up, her chests spill. */
	void broken(ServerLevel level, java.util.Set<Integer> gone) {
		Hull h = this.hull();
		if (h != null) {
			this.smash(level, h, gone);
		}
	}

	/** Her chests and barrels, to put things in. */
	List<Container> holds() {
		List<Container> out = new ArrayList<>();
		for (BlockEntity be : this.cargo.values()) {
			if (be instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity box) {
				out.add(box);
			}
		}
		return out;
	}

	/** She as {@code pieces} have her, new, hanging at {@code at} with nobody aboard. */
	static Ship drawn(ServerLevel level, List<Piece> pieces, Vec3 at, float yaw) {
		Ship ship = new Ship(TYPE, level);
		ship.setAttached(PIECES, List.copyOf(pieces));
		ship.whole = pieces.size();
		ship.aloft = at.y;
		Hull drawn = ship.hull();
		ship.bag = drawn == null ? 0 : drawn.cloth;
		for (int i = 0; i < pieces.size(); i++) {
			BlockState state = pieces.get(i).blockState();
			if (state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock block) {
				BlockEntity be = block.newBlockEntity(BlockPos.ZERO, state);
				if (be != null) {
					ship.cargo.put(i, be);
				}
			}
		}
		ship.refreshShown(level);
		ship.snapTo(at.x, at.y, at.z, yaw, 0.0F);
		level.addFreshEntity(ship);
		return ship;
	}

	private void smash(ServerLevel level, Hull h, java.util.Set<Integer> gone) {
		if (gone.isEmpty()) {
			return;
		}
		List<Piece> left = new ArrayList<>(h.pieces.size() - gone.size());
		Map<Integer, BlockEntity> cargo = new HashMap<>();
		Map<Integer, CompoundTag> tags = new HashMap<>();
		for (int i = 0; i < h.pieces.size(); i++) {
			Piece p = h.pieces.get(i);
			if (!gone.contains(i)) {
				int k = left.size();
				left.add(p);
				if (this.cargo.containsKey(i)) {
					cargo.put(k, this.cargo.get(i));
				}
				if (this.cargoTags.containsKey(i)) {
					tags.put(k, this.cargoTags.get(i));
				}
				continue;
			}
			BlockState state = p.blockState();
			Vec3 at = this.toWorld(p.x(), p.y() + 0.5, p.z());
			level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, state),
				at.x, at.y, at.z, 12, 0.3, 0.3, 0.3, 0.1);
			BlockEntity be = this.cargo.get(i);
			if (be instanceof Container chest) {
				for (int slot = 0; slot < chest.getContainerSize(); slot++) {
					net.minecraft.world.Containers.dropItemStack(level, at.x, at.y, at.z, chest.removeItemNoUpdate(slot));
				}
			}
			if (be != null || this.random.nextFloat() < SALVAGE) {
				net.minecraft.world.Containers.dropItemStack(level, at.x, at.y, at.z, new ItemStack(state.getBlock().asItem()));
			}
		}
		this.cargo.clear();
		this.cargo.putAll(cargo);
		this.cargoTags.clear();
		this.cargoTags.putAll(tags);
		this.refreshShown(level);
		this.volley.clear();
		if (left.isEmpty()) {
			Berths.lost(level, this);
			this.ejectPassengers();
			this.discard();
			return;
		}
		int dryBefore = dryBelowWaterline(h);
		this.setAttached(PIECES, List.copyOf(left));
		Hull now = this.hull();
		// holed at the waterline, her hold floods and she founders (and so does one too heavy to float at all)
		// (a balloon in the air comes down once too much of her cloth is shot away to carry her)
		boolean lost = now != null && (this.flying() ? !this.airworthy(now) || now.engine >= 0 && now.pieces.size() < this.whole * (1.0 - STAR_BROKEN) : !now.floats || dryBefore > 0 && dryBelowWaterline(now) * 2 < dryBefore);
		if (lost && this.sinking == 0) {
			this.sinking = 1;
			this.entityData.set(FOUNDERING, true);
			// (0.7.42) her crew go down with her
			if (this.crew != null && captaincy != null) {
				captaincy.foundering(level, this, this.crew, this.holedBy == null ? null : level.getEntity(this.holedBy));
			}
			for (Player p : level.players()) {
				if (p.getVehicle() == this || this.aboard(this.toLocal(p.position()), 1.0)) {
					p.sendOverlayMessage(Component.translatable(this.flying() ? "ship.jaymoskingdoms.falling" : "ship.jaymoskingdoms.sinking"));
				}
			}
			this.ejectPassengers();
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0F, 0.4F);
		}
	}

	/** The dry cells of her hold at or below her waterline (what keeps a laden ship up). */
	private static int dryBelowWaterline(Hull h) {
		int n = 0;
		for (long cell : h.enclosed) {
			if (BlockPos.getY(cell) - h.minY < h.draft + 1.0F) {
				n++;
			}
		}
		return n;
	}

	/** Going down: she slows, settles under, and once she reaches the bottom (or has sunk a while) lies there as a wreck. */
	private void goDown(ServerLevel level, Hull h) {
		this.sinking++;
		this.speed *= 0.95;
		Vec3 from = this.position();
		float yaw = this.getYRot();
		Vec3 ahead = new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0.0, Mth.cos(yaw * Mth.DEG_TO_RAD)).scale(this.speed);
		boolean air = this.flying();
		Vec3 to = from.add(ahead.x, air ? -Math.min(FALL, this.sinking * FALL_GATHER) : -SINK, ahead.z);
		if (air && to.y < level.getMinY()) {
			// out of the bottom of the sky
			this.discard();
			return;
		}
		if (!air && this.sinking > SINKING_MOST || this.strikes(level, h, to, yaw, 0)) {
			this.wreck(level, h);
			return;
		}
		this.setPos(to);
		this.carry(level, h, from, yaw);
		this.shine(level, h);
		if (!air && this.sinking % 3 == 0) {
			Vec3 at = this.toWorld((this.random.nextFloat() - 0.5) * (h.maxX - h.minX), h.draft, (this.random.nextFloat() - 0.5) * (h.maxZ - h.minZ));
			level.sendParticles(this.onLava ? net.minecraft.core.particles.ParticleTypes.LAVA : net.minecraft.core.particles.ParticleTypes.BUBBLE_COLUMN_UP, at.x, at.y, at.z, 6, 0.4, 0.2, 0.4, 0.05);
		}
		com.jaymoskingdoms.WorldSounds.sinking(level, this);
	}

	/** She comes down hard: a boom heard far off, dust and splinters thrown up along her keel. */
	private void crash(ServerLevel level, Hull h) {
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 5.0F, 0.6F);
		int along = Math.max(2, (h.maxZ - h.minZ) / 3);
		for (int i = 0; i <= along; i++) {
			Vec3 at = this.toWorld((this.random.nextDouble() - 0.5) * (h.maxX - h.minX), h.minY + 0.5, h.minZ + (h.maxZ - h.minZ) * (i / (double)along));
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.EXPLOSION, at.x, at.y, at.z, 1, 1.0, 0.5, 1.0, 0.0);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.CAMPFIRE_COSY_SMOKE, at.x, at.y + 1.0, at.z, 6, 2.0, 0.6, 2.0, 0.03);
			level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, at.x, at.y, at.z, 12, 2.5, 0.4, 2.5, 0.12);
		}
	}

	/** She's laid on the bottom where she sank, block for block where there's room, her holds full of what they held. */
	private void wreck(ServerLevel level, Hull h) {
		if (this.flying()) {
			this.crash(level, h);
		}
		this.unshine(level);
		Berths.lost(level, this);
		int quarter = Math.floorMod(Math.round(this.getYRot() / 90.0F), 4);
		Rotation turn = QUARTERS[quarter];
		BlockPos origin = BlockPos.containing(this.getX(), Math.round(this.getY()), this.getZ());
		this.saveCargo(level);
		Map<Integer, BlockPos> laid = new HashMap<>();
		// (0.7.28) her solid timbers first, so the torches and lanterns hung on them don't pop off as they're put down
		List<Integer> order = new ArrayList<>(h.pieces.size());
		for (int i = 0; i < h.pieces.size(); i++) {
			order.add(i);
		}
		order.sort((a, b) -> Boolean.compare(!h.pieces.get(a).blockState().isCollisionShapeFullBlock(level, BlockPos.ZERO),
			!h.pieces.get(b).blockState().isCollisionShapeFullBlock(level, BlockPos.ZERO)));
		for (int i : order) {
			Piece p = h.pieces.get(i);
			BlockPos at = origin.offset(new BlockPos(p.x(), p.y(), p.z()).rotate(turn));
			BlockState there = level.getBlockState(at);
			if (!com.jaymoskingdoms.Loaded.made(level, at) || !(there.isAir() || there.canBeReplaced() || !there.getFluidState().isEmpty() && !part(there))) {
				continue;
			}
			BlockState state = p.blockState().rotate(turn);
			if (state.hasProperty(BlockStateProperties.WATERLOGGED)) {
				state = state.setValue(BlockStateProperties.WATERLOGGED, level.getFluidState(at).is(FluidTags.WATER));
			}
			level.setBlock(at, state, Block.UPDATE_ALL);
			laid.put(i, at);
		}
		for (Map.Entry<Integer, CompoundTag> e : this.cargoTags.entrySet()) {
			BlockPos at = laid.get(e.getKey());
			if (at == null) {
				continue;
			}
			BlockEntity be = BlockEntity.loadStatic(at, level.getBlockState(at), e.getValue(), level.registryAccess());
			if (be != null) {
				level.setBlockEntity(be);
			}
		}
		this.cargo.clear();
		this.cargoTags.clear();
		level.playSound(null, origin, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0F, 0.5F);
		this.ejectPassengers();
		this.discard();
	}

	// ---- the rest ----

	@Override
	public void onRemoval(Entity.RemovalReason reason) {
		super.onRemoval(reason);
		if (this.level() instanceof ServerLevel level) {
			this.unshine(level);
		}
		Ships.remove(this);
	}

	/** (0.7.28) Its light sources light the world cells they're in now (see {@link #lit}). */
	private void shine(ServerLevel level, Hull h) {
		if (h.lights.length == 0 && this.lit.isEmpty() || this.tickCount % LIGHT_EVERY != 0) {
			return;
		}
		it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap want = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
		for (int i : h.lights) {
			Piece p = h.pieces.get(i);
			long at = BlockPos.containing(this.toWorld(p.x(), p.y() + 0.5, p.z())).asLong();
			want.put(at, Math.max(want.get(at), p.blockState().getLightEmission()));
		}
		for (it.unimi.dsi.fastutil.longs.Long2IntMap.Entry e : this.lit.long2IntEntrySet()) {
			if (want.get(e.getLongKey()) != e.getIntValue()) {
				douse(level, BlockPos.of(e.getLongKey()));
			}
		}
		// what no longer matches is taken up; what something else took up (a bucket, a fill) is put back below
		this.lit.long2IntEntrySet().removeIf(e -> want.get(e.getLongKey()) != e.getIntValue()
			|| com.jaymoskingdoms.Loaded.made(level, BlockPos.of(e.getLongKey())) && !level.getBlockState(BlockPos.of(e.getLongKey())).is(Blocks.LIGHT));
		for (it.unimi.dsi.fastutil.longs.Long2IntMap.Entry e : want.long2IntEntrySet()) {
			long key = e.getLongKey();
			if (this.lit.containsKey(key)) {
				continue;
			}
			BlockPos at = BlockPos.of(key);
			if (!com.jaymoskingdoms.Loaded.made(level, at)) {
				continue;
			}
			BlockState there = level.getBlockState(at);
			boolean water = there.is(Blocks.WATER) && there.getFluidState().isSource();
			if (!there.isAir() && !water) {
				continue;
			}
			level.setBlock(at, Blocks.LIGHT.defaultBlockState().setValue(LightBlock.LEVEL, e.getIntValue())
				.setValue(LightBlock.WATERLOGGED, water), Block.UPDATE_CLIENTS);
			this.lit.put(key, e.getIntValue());
		}
	}

	/** (0.7.28) Every light it left in the world taken up again. */
	private void unshine(ServerLevel level) {
		for (long key : this.lit.keySet()) {
			douse(level, BlockPos.of(key));
		}
		this.lit.clear();
	}

	private static void douse(ServerLevel level, BlockPos at) {
		if (!com.jaymoskingdoms.Loaded.made(level, at)) {
			return;
		}
		BlockState there = level.getBlockState(at);
		if (there.is(Blocks.LIGHT)) {
			level.setBlock(at, there.getValue(LightBlock.WATERLOGGED) ? Blocks.WATER.defaultBlockState() : Blocks.AIR.defaultBlockState(),
				Block.UPDATE_CLIENTS);
		}
	}

	@Override
	public void onClientRemoval() {
		super.onClientRemoval();
		Ships.remove(this);
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean shouldBeSaved() {
		return !this.isRemoved();
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		entityData.define(SET, 0.0F);
		entityData.define(ROWING, (byte)0);
		entityData.define(FOUNDERING, false);
		entityData.define(FLOODED, 0);
		entityData.define(STAR, (byte)0);
	}

	/** Client: how far its sails are set (0 furled to 1 full). */
	public float sailSet() {
		return this.entityData.get(SET);
	}

	/** How many blocks of water lie in her hold, to be pumped out ({@link Flooding}). */
	public int flooded() {
		return this.entityData.get(FLOODED);
	}

	void setFlooded(int water) {
		this.entityData.set(FLOODED, Math.max(0, water));
	}

	/** How deep she sits with the water in her hold (blocks below the waterline, from her bottom). */
	public float draft(Hull h) {
		int water = this.flooded();
		if (water <= 0) {
			return h.draft;
		}
		float d = h.floodedDraft(water);
		return Float.isNaN(d) ? h.maxY - h.minY + 1.0F : d;
	}

	/** Whether the dry cell (x, y, z) of her hold (her frame) lies under the water in it. */
	public boolean wetInHold(Hull h, int x, int y, int z) {
		int water = this.flooded();
		return water > 0 && y + 0.5F < h.floodLine(water);
	}

	/** She goes down where she lies, however whole her hull is ({@code ShellWreck}: her hold has filled). */
	public void founder() {
		if (this.sinking == 0 && this.level() instanceof ServerLevel level) {
			this.sinking = 1;
			this.entityData.set(FOUNDERING, true);
			this.ejectPassengers();
			level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 2.0F, 0.4F);
		}
	}

	/** Whether she's going down, her hold flooded. */
	public boolean foundering() {
		return this.entityData.get(FOUNDERING);
	}

	/** Client: whether she's rowing (1 ahead, -1 astern, 0 not). */
	public int rowing() {
		return this.entityData.get(ROWING);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		List<BlockState> palette = input.read("Palette", BlockState.CODEC.listOf()).orElse(List.of());
		int[] cells = input.getIntArray("Blocks").orElse(new int[0]);
		List<Piece> pieces = new ArrayList<>(cells.length / 4);
		for (int i = 0; i + 3 < cells.length; i += 4) {
			BlockState state = cells[i] < palette.size() ? palette.get(cells[i]) : Blocks.AIR.defaultBlockState();
			if (!state.isAir()) {
				pieces.add(new Piece(Block.getId(state), cells[i + 1], cells[i + 2], cells[i + 3]));
			}
		}
		this.setAttached(PIECES, List.copyOf(pieces));
		this.hull = null;
		this.hull();
		this.cargoTags.clear();
		this.cargo.clear();
		for (CompoundTag tag : input.read("Hold", CompoundTag.CODEC.listOf()).orElse(List.of())) {
			int piece = tag.getIntOr("ShipPiece", -1);
			if (piece >= 0) {
				CompoundTag copy = tag.copy();
				copy.remove("ShipPiece");
				this.cargoTags.put(piece, copy);
			}
		}
		this.sail = input.getDoubleOr("Sail", 0.0);
		this.crew = input.read("Crew", Crew.CODEC).orElse(null);
		this.sinking = input.getIntOr("Sinking", 0);
		this.setFlooded(input.getIntOr("Flooded", 0));
		this.whole = input.getIntOr("Whole", pieces.size());
		Hull kept = this.hull();
		this.bag = input.getIntOr("Bag", kept == null ? 0 : kept.cloth);
		this.borne = input.getBooleanOr("Borne", false);
		this.aloft = input.getDoubleOr("Aloft", Double.NaN);
		this.lit.clear();
		for (long key : input.read("Lit", com.mojang.serialization.Codec.LONG.listOf()).orElse(List.of())) {
			// level 0 matches no light it has: the first shine takes it up
			this.lit.put(key, 0);
		}
		this.entityData.set(FOUNDERING, this.sinking > 0);
		this.entityData.set(SET, (float)this.sail);
		if (this.level() instanceof ServerLevel level) {
			this.loadCargo(level);
		}
		this.setBoundingBox(this.makeBoundingBox(this.position()));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		Hull h = this.hull();
		List<BlockState> palette = new ArrayList<>();
		Map<Integer, Integer> paletteOf = new HashMap<>();
		List<Piece> pieces = h == null ? List.of() : h.pieces;
		int[] cells = new int[pieces.size() * 4];
		for (int i = 0; i < pieces.size(); i++) {
			Piece p = pieces.get(i);
			int k = paletteOf.computeIfAbsent(p.state(), s -> {
				palette.add(Block.stateById(s));
				return palette.size() - 1;
			});
			cells[i * 4] = k;
			cells[i * 4 + 1] = p.x();
			cells[i * 4 + 2] = p.y();
			cells[i * 4 + 3] = p.z();
		}
		output.store("Palette", BlockState.CODEC.listOf(), palette);
		output.putIntArray("Blocks", cells);
		this.saveCargo(this.level());
		List<CompoundTag> hold = new ArrayList<>();
		for (Map.Entry<Integer, CompoundTag> e : this.cargoTags.entrySet()) {
			CompoundTag tag = e.getValue().copy();
			tag.putInt("ShipPiece", e.getKey());
			hold.add(tag);
		}
		output.store("Hold", CompoundTag.CODEC.listOf(), hold);
		output.putDouble("Sail", this.sail);
		if (this.crew != null) {
			output.store("Crew", Crew.CODEC, this.crew);
		}
		output.putInt("Sinking", this.sinking);
		output.putInt("Flooded", this.flooded());
		output.putInt("Whole", this.whole);
		output.putInt("Bag", this.bag);
		output.putBoolean("Borne", this.borne);
		if (this.flying()) {
			output.putDouble("Aloft", this.aloft);
		}
		// (0.7.28) where its lights are, so a reload takes up any the save caught in the world
		output.store("Lit", com.mojang.serialization.Codec.LONG.listOf(), List.copyOf(this.lit.keySet()));
	}
}
