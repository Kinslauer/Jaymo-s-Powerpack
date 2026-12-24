package com.jaymospowers.core;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.api.Power;
import com.jaymospowers.power.web.KitchenCompat;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Ledge grab and climb-over, for every player (no power needed). Jump at a wall about two blocks high while holding
 * forward (and Jump): once your eyes come level with its top edge you catch it and hang there, arms up, body against the
 * wall. Press Jump again to pull yourself up and over (a short mantle: pull up, knee on the edge, stand); Sneak, Back or
 * looking away from the wall lets go.
 *
 * <p>(0.15.108) Under a gap only one block high (no room to stand on the top), going prone (the Crawl key) while you hang
 * pulls you up and in onto your belly instead, and you end the climb crawling. Jump does the same there, since standing
 * isn't possible. The catch is more forgiving too: an edge a little above your eyes, a wall a little further off, or the
 * top of a jump already falling are all caught, and Jump needn't be held (forward still is).
 *
 * <p>(0.19.40) The crouch grab: standing in front of a single block with a gap only one block high over it (no room to
 * stand up there), the crouch stance (the wheel's low crouch, (0.19.51) never plain Sneak) takes hold of its edge and pulls you up and in onto your belly the same way, with no jump
 * and no hang ({@link #crouchSpot}).
 *
 * <p>(0.20.63) Andy: "shift scrolling infront of a ledge or single block opening will grab onto it when you get to crouch
 * height, this should prevent the other checks and issues trying to use this feature. this should also let you climb
 * fences, or other blocks that arent quite 2 blocks tall." The crouch grab now comes only from Sneak + a scroll down
 * (the notch that takes you down to the crouch, or on from it), never from walking into the block or settling into the
 * crouch. Facing anything 0.7 to just under 2 blocks over your feet it climbs: up onto the top if the crouched body fits
 * there, in on the belly under a one-high gap, and over a fence, wall or gate (landing on the far side).
 *
 * <p>(ParCool track A, Andy's picks from ParCool's moves, our own code) Hanging, A or D shimmies you along the edge hand
 * over hand ({@link #shimmySpot}, {@link #SHIMMY_SPEED}), stopping where it ends or something is in the way; Jump + Back
 * is the castaway, a kick off backwards, out and up ({@link #CASTAWAY_OUT}, {@link #CASTAWAY_UP}).
 *
 * <p>The moves are the client's (player movement is client-authoritative; see {@code client/LedgeClient}): it finds the
 * ledge with {@link #find}, holds the body still and walks it up the mantle's path. The server checks the rules
 * ({@link #canHang}), resets the fall, charges the climb's hunger, plays the sounds, syncs {@link #HOLD} so everyone
 * sees the pose, and keeps the player from being kicked for floating while they hang ({@link #relaxesMovement}).
 */
public final class Ledge {
	// ===== feel: the knobs to tweak after playtesting ===============================================================
	/** The edge may be at most this far above your eyes to be caught (blocks): "if you can see over it with a jump". */
	public static final double EDGE_ABOVE_EYES = 0.45;
	/** The edge must be at least this far above your feet when you catch it, so one-block steps are just jumped. */
	public static final double EDGE_ABOVE_FEET = 1.1;
	/** Rising, or no faster than this falling (blocks/tick: the top of the jump), to catch an edge. */
	public static final double GRAB_MIN_VY = -0.6;
	/** The wall's face may be at most this far ahead of your body to reach it (blocks). */
	public static final double REACH = 0.5;
	/** Facing within this many degrees of straight at the wall to grab it (a glancing jump goes past). */
	public static final float GRAB_FACING_DEGREES = 45.0F;
	/** The top of the edge needs at least this much area (square blocks) to hang from: no fence posts or panes. */
	public static final double MIN_TOP_AREA = 0.45;
	/** Blocks never grabbed (fences, walls, gates, cactus, and anything a datapack adds). */
	public static final TagKey<Block> NO_GRAB = TagKey.create(Registries.BLOCK, JaymosPowers.id("ledge_no_grab"));

	/** Hanging: your feet this far below the edge (your eyes about a quarter block under it, hands on top). */
	public static final double HANG_FEET_BELOW_EDGE = 1.85;
	/** Hanging: the gap between your body and the wall (blocks). */
	public static final double HANG_GAP = 0.02;
	/** Catching the edge: ticks to settle from where you caught it into the hang (the weight coming onto the arms). */
	public static final int GRAB_SETTLE_TICKS = 4;
	/** The grip gives out after this long hanging (ticks: 20 s), and you drop. */
	public static final int HANG_MAX_TICKS = 400;
	/** Looking more than this many degrees away from the wall lets go. */
	public static final float LOOK_AWAY_DEGREES = 100.0F;
	/** Letting go: pushed off the wall this fast (blocks/tick). */
	public static final double LET_GO_PUSH = 0.06;
	/** Ticks after letting go before another edge can be caught (none after landing a climb: the next one goes at once). */
	public static final int REGRAB_COOLDOWN_TICKS = 10;

	/** The climb (pull up, knee on the edge, stand) takes this long (ticks). */
	public static final int CLIMB_TICKS = 16;
	/** Of the climb, the share spent pulling straight up; the rest goes forward onto the top. */
	public static final float CLIMB_RISE_SHARE = 0.6F;
	/** Where the climb ends: your middle this far past the edge (blocks), standing this far above the top. */
	public static final double CLIMB_IN = 0.4, CLIMB_LIFT = 0.01;
	/** Hunger each climb costs (exhaustion: 4 is one hunger point; a sprint jump is 0.2). */
	public static final float CLIMB_EXHAUSTION = 0.6F;

	/** (0.15.108) The prone climb into a 1-high gap (pull up, tip forward, slide in on your belly) takes this long (ticks). */
	public static final int PRONE_CLIMB_TICKS = 20;
	/** Of the prone climb, the share spent rising to the top; the rest slides in across it. */
	public static final float PRONE_RISE_SHARE = 0.45F;
	/** Going prone, the body (now 0.6 high) is lifted this far so the eyes stay where they were (standing eyes 1.62, prone 0.4). */
	public static final double PRONE_EYE_KEEP = 1.22;
	/** Where the prone climb ends: your middle this far past the edge (blocks), or {@link #CLIMB_IN} when the gap is shallower. */
	public static final double PRONE_IN = 0.9;
	/**
	 * (0.19.40) The crouch grab, (0.20.63) the shift-scroll grab: facing a block whose top edge is this far over your feet
	 * (blocks: over a slab's step, short of two blocks), a Sneak + scroll down to the crouch catches its edge and climbs it
	 * (up onto it, in on your belly under a one-high gap, or over a fence or wall).
	 */
	public static final double CROUCH_EDGE_MIN = 0.7, CROUCH_EDGE_MAX = 1.95;
	/** (0.20.63) A vault over a fence or wall lands only where there's ground at most this far under the feet you left (blocks). */
	public static final double VAULT_DROP_MAX = 3.0;
	/** (0.20.63) Blocks never climbed or vaulted from the shift-scroll grab (cactus, magma, barriers, and anything a datapack adds). */
	public static final TagKey<Block> NO_VAULT = TagKey.create(Registries.BLOCK, JaymosPowers.id("ledge_no_vault"));

	/** (ParCool track A) Ledge shimmy: A or D while hanging moves you along the edge this fast (blocks/tick). */
	public static final double SHIMMY_SPEED = 0.05;
	/** (ParCool track A) Ledge shimmy: the leading hand is this far in from the body's side (blocks), and the edge may differ by this much (blocks) and still be the same one. */
	public static final double SHIMMY_HAND_IN = 0.05, SHIMMY_EDGE_SLACK = 0.07;
	/** (ParCool track A) Castaway: Jump + Back while hanging kicks you off backwards, out and up (blocks/tick). */
	public static final double CASTAWAY_OUT = 0.6, CASTAWAY_UP = 0.5;
	/** (ParCool track A) Castaway: Back alone waits this long (ticks) for Jump before it just lets go. */
	public static final int CASTAWAY_WAIT_TICKS = 3;
	/** (ParCool track A) Castaway: hunger it costs (exhaustion: 4 is one hunger point). */
	public static final float CASTAWAY_EXHAUSTION = 0.3F;

	/** Ticks the local client waits for the server to confirm a grab before giving up on it (a refused grab drops). */
	public static final int CONFIRM_TICKS = 20;
	/** After a hang or climb ends, the server goes easy on the player's movement this long (ticks). */
	public static final int RELEASE_GRACE_TICKS = 20;
	/** Server: a climb that hasn't been reported finished is ended this long after it should have (ticks). */
	public static final int CLIMB_SLACK_TICKS = 10;
	/** A hit while hanging or climbing knocks you off: you ragdoll ({@link Carry#THROWN}) and fall, pushed this far off the wall (b/t) and up. */
	public static final double KNOCKED_PUSH = 0.35, KNOCKED_LIFT = 0.12;
	// ================================================================================================================

	/**
	 * A player on a ledge, for everyone's client: the wall's side ({@code face}, a horizontal direction's 2D value),
	 * when the hang (or the climb, once {@code climbing}) began (game time).
	 */
	public record Hold(int face, long start, boolean climbing, boolean prone, int ticks) {
		public static final StreamCodec<ByteBuf, Hold> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Hold::face,
			ByteBufCodecs.VAR_LONG, Hold::start,
			ByteBufCodecs.BOOL, Hold::climbing,
			ByteBufCodecs.BOOL, Hold::prone,
			ByteBufCodecs.VAR_INT, Hold::ticks,
			Hold::new);

		public Hold(int face, long start, boolean climbing) {
			this(face, start, climbing, false, 0);
		}

		/** How long this climb takes (ticks): {@code ticks}, the climber's own ({@link Ledge#climbTicks}), if it was set. */
		public int climbTicks() {
			return this.ticks > 0 ? this.ticks : this.prone ? PRONE_CLIMB_TICKS : CLIMB_TICKS;
		}

		public Direction direction() {
			return Direction.from2DDataValue(this.face);
		}
	}

	/** How long {@code player}'s climb over a ledge takes (ticks): quicker by their Agility. */
	public static int climbTicks(Player player, boolean prone) {
		return Math.max(1, (int) Math.round((prone ? PRONE_CLIMB_TICKS : CLIMB_TICKS) / Agility.factor(player)));
	}

	/** On a player hanging from a ledge or climbing over it (synced to everyone, for the pose). */
	public static final AttachmentType<Hold> HOLD = AttachmentRegistry.create(JaymosPowers.id("ledge_hold"),
		builder -> builder.syncWith(Hold.STREAM_CODEC, AttachmentSyncPredicate.all()));

	/**
	 * A ledge found ahead: the block whose top is the edge ({@code pos}), the wall's side from the player
	 * ({@code face}), the edge's height ({@code top}), where the body hangs ({@code hang}) and where the climb ends
	 * ({@code onTop}). (0.15.108) {@code stand}: there's room to stand on the top (else only {@code onBelly}, where a prone
	 * climb ends, null when there's no room to lie there either). (0.20.63) {@code vault}: over a fence or wall from the
	 * ground, {@code onTop} being on the far side, over the ground the body drops to.
	 */
	public record Spot(BlockPos pos, Direction face, double top, Vec3 hang, Vec3 onTop, boolean stand, @Nullable Vec3 onBelly, boolean vault,
		boolean moving) {
		public Spot(BlockPos pos, Direction face, double top, Vec3 hang, Vec3 onTop, boolean stand, @Nullable Vec3 onBelly, boolean vault) {
			this(pos, face, top, hang, onTop, stand, onBelly, vault, false);
		}

		public Spot(BlockPos pos, Direction face, double top, Vec3 hang, Vec3 onTop, boolean stand, @Nullable Vec3 onBelly) {
			this(pos, face, top, hang, onTop, stand, onBelly, false);
		}

		/**
		 * (Andy, 2026-12-12) This spot on something that moves, not on blocks in the world: a ship's rail under sail
		 * ({@code FreerunWalls#elsewhere}). Its points are where they were when it was found; the hold carries them with
		 * her ({@code FreerunWalls#carrier}). {@code pos} is only near it.
		 */
		public Spot asMoving() {
			return new Spot(this.pos, this.face, this.top, this.hang, this.onTop, this.stand, this.onBelly, this.vault, true);
		}
	}

	/**
	 * Client → server: caught the edge of the block at {@code pos}, on the wall at side {@code face} (2D value);
	 * (0.20.63) {@code vault}: to go over it (a fence or wall, {@link #vaultable}), not hang from it.
	 */
	public record Grab(BlockPos pos, int face, boolean vault, boolean moving) implements CustomPacketPayload {
		public static final Type<Grab> TYPE = new Type<>(JaymosPowers.id("ledge_grab"));
		public static final StreamCodec<ByteBuf, Grab> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Grab::pos, ByteBufCodecs.VAR_INT, Grab::face, ByteBufCodecs.BOOL, Grab::vault, ByteBufCodecs.BOOL, Grab::moving,
			Grab::new);

		public Grab(BlockPos pos, int face, boolean vault) {
			this(pos, face, vault, false);
		}

		public Grab(BlockPos pos, int face) {
			this(pos, face, false);
		}

		@Override
		public Type<Grab> type() {
			return TYPE;
		}
	}

	/** Client → server: the hanging player pulls up and over ({@code climb}; (0.15.108) onto their belly, {@code prone}), or lets go. */
	public record Act(boolean climb, boolean prone) implements CustomPacketPayload {
		public static final Type<Act> TYPE = new Type<>(JaymosPowers.id("ledge_act"));
		public static final StreamCodec<ByteBuf, Act> CODEC = StreamCodec.composite(
			ByteBufCodecs.BOOL, Act::climb, ByteBufCodecs.BOOL, Act::prone, Act::new);

		public Act(boolean climb) {
			this(climb, false);
		}

		@Override
		public Type<Act> type() {
			return TYPE;
		}
	}

	/**
	 * (ParCool track A) Client → server: the hanging player shimmied along the edge onto the block at {@code pos}, or,
	 * with {@code castaway}, kicked off it backwards.
	 */
	public record Shimmy(BlockPos pos, boolean castaway) implements CustomPacketPayload {
		public static final Type<Shimmy> TYPE = new Type<>(JaymosPowers.id("ledge_shimmy"));
		public static final StreamCodec<ByteBuf, Shimmy> CODEC = StreamCodec.composite(
			BlockPos.STREAM_CODEC, Shimmy::pos, ByteBufCodecs.BOOL, Shimmy::castaway, Shimmy::new);

		@Override
		public Type<Shimmy> type() {
			return TYPE;
		}
	}

	/** Server: who's on a ledge, and the block they hold. */
	private static final Map<UUID, BlockPos> HOLDING = new HashMap<>();
	/** Server: until when (game time) a player who just left a ledge isn't kicked for how they move. */
	private static final Map<UUID, Long> GRACE = new HashMap<>();
	/** (0.20.63) Server: who's vaulting over a fence or wall (it's held by {@link #vaultable}, not {@link #holdable}). */
	private static final java.util.Set<UUID> VAULTING = new java.util.HashSet<>();
	/** (Andy, 2026-12-12) Server: who hangs from a ship's rail under sail ({@link Spot#moving}): held while she's there, not a block. */
	private static final java.util.Set<UUID> MOVING = new java.util.HashSet<>();

	/** Client only: the local player's hold, ahead of the server's copy, so their own pose shows at once. */
	public static volatile @Nullable Hold localHold;
	/** Client only: the local player's entity id while {@link #localHold} is theirs. */
	public static volatile int localId = -1;

	private Ledge() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Grab.TYPE, Grab.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Act.TYPE, Act.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Shimmy.TYPE, Shimmy.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Shimmy.TYPE, (payload, ctx) -> shimmy(ctx.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Grab.TYPE, (payload, ctx) -> grab(ctx.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(Act.TYPE, (payload, ctx) -> act(ctx.player(), payload.climb(), payload.prone()));
		ServerTickEvents.END_SERVER_TICK.register(Ledge::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			if (entity instanceof ServerPlayer player && damageTaken > 0.0F && !blocked && HOLDING.containsKey(player.getUUID())
				&& (source.getEntity() != null || source.getDirectEntity() != null || source.is(DamageTypeTags.IS_EXPLOSION))) {
				knockedOff(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> clear());
	}

	private static void clear() {
		HOLDING.clear();
		GRACE.clear();
		VAULTING.clear();
		MOVING.clear();
	}

	// ---- queries (both sides)

	/** The player's hold on a ledge (the local player's own copy on their client), or null. */
	public static @Nullable Hold hold(Player player) {
		if (player.level().isClientSide() && player.getId() == localId) {
			return localHold;
		}
		return player.getAttached(HOLD);
	}

	/** (0.15.108) Climbing onto their belly into a low gap (the crawl that begins with it doesn't end the hold). */
	public static boolean proneClimbing(Player player) {
		Hold hold = hold(player);
		return hold != null && hold.prone();
	}

	/** Hanging from a ledge or climbing over one. */
	public static boolean onLedge(Player player) {
		return hold(player) != null;
	}

	/**
	 * Whether this player may hang from a ledge at all right now: alive, on their own feet (not riding, carried or
	 * carrying anything), not in creative flight, an elytra, water, lava, a ladder or bed, and not in the middle of a
	 * power's own movement (a flight, a web, a wall walk...). Both sides; the server also asks the power
	 * ({@link #powerMoving}).
	 */
	public static boolean canHang(Player player) {
		return canHang(player, false);
	}

	/**
	 * {@link #canHang}, with water allowed when {@code fromWater}: Andy: "i also tried to climb onto shore from the water
	 * and couldnt right click the ground to pull up like normal". A right-click grab may be made from the water, and a
	 * hold already taken isn't lost to it (the hang under a shore's edge is in the water). A jump-catch still isn't.
	 */
	public static boolean canHang(Player player, boolean fromWater) {
		if (!player.isAlive() || player.isSpectator() || player.isPassenger() || player.isVehicle() || player.getAbilities().flying
			|| player.isFallFlying() || !fromWater && (player.isInWater() || player.isSwimming()) || player.isInLava() || player.onClimbable()
			|| player.isSleeping() || player.isAutoSpinAttack()) {
			return false;
		}
		if (Carry.isCarried(player) || Carry.isCarrying(player) || Carry.isThrown(player) || KitchenCompat.isCarryingCorpse(player) || CarryOnCompat.isCarrying(player)
			|| Crawl.crawling(player) && !proneClimbing(player) || player.getAttached(Meditate.STATE) != null || KitchenCompat.isLimp(player)) {
			return false;
		}
		return !FlightRoll.powerFlying(player)
			&& player.getAttached(com.jaymospowers.power.web.WebPower.WINGS) == null
			&& player.getAttached(com.jaymospowers.power.web.WebPower.LINE) == null
			&& player.getAttached(com.jaymospowers.power.web.WebPower.LINE_OFF) == null
			&& player.getAttached(com.jaymospowers.power.web.WebPower.HELD) == null
			&& player.getAttached(com.jaymospowers.power.web.WebPower.HITCH) == null
			&& player.getAttached(com.jaymospowers.power.web.WebParkour.MOVE) == null
			&& player.getAttached(com.jaymospowers.power.web.WebWallRun.WALL) == null
			&& player.getAttached(com.jaymospowers.power.darktide.DarktideState.MOVE) == null
			&& !com.jaymospowers.power.darktide.DarktideStatus.stunned(player)
			&& !com.jaymospowers.power.darktide.DarktideStatus.crippled(player)
			&& !com.jaymospowers.power.chrono.ChronoFlow.stunned(player)
			&& !com.jaymospowers.power.web.WebSymbiote.crawlTendrils(player)
			&& !com.jaymospowers.power.web.WebPower.ragdolled(player)
			&& player.getAttached(com.jaymospowers.power.gravity.GravityPower.ROCK_FLIGHT) == null
			&& player.getAttached(com.jaymospowers.power.gravity.GravityPower.WEIGHTLESS_ON) == null
			&& player.getAttached(com.jaymospowers.power.gravity.GravityPower.LIFTED) == null
			&& player.getAttached(com.jaymospowers.power.gravity.GravityPower.HELD) == null
			&& player.getAttached(com.jaymospowers.power.gravity.GravityForward.FALLING) == null
			&& player.getAttached(com.jaymospowers.power.gravity.GravityWalk.SURFACE) == null
			&& player.getAttached(com.jaymospowers.power.chrono.ChronoSpeed.WALL_RUN) == null;
	}

	/** Server: the player's power is moving them itself (it keeps them up or lets them move faster than walking). */
	public static boolean powerMoving(ServerPlayer player) {
		Power power = Powers.of(player);
		return power != null && (power.allowsFloating(player) || power.skipsMovementCheck(player))
			|| FlightRoll.flying(player) || com.jaymospowers.power.web.WebPower.hostMoving(player);
	}

	/**
	 * The ledge on the wall straight ahead of this player that they could catch right now, or null. The wall must be
	 * within {@link #REACH} of the body, its top edge no higher than {@link #EDGE_ABOVE_EYES} over the eyes and at least
	 * {@link #EDGE_ABOVE_FEET} over the feet, with a solid enough top ({@link #MIN_TOP_AREA}, not {@link #NO_GRAB}), room
	 * to stand on it and nothing in the way of the climb (the space straight above the player up to standing height on
	 * the top, and the way across onto it).
	 */
	public static @Nullable Spot find(Player player) {
		Direction face = Direction.fromYRot(player.getYRot());
		if (Math.abs(Mth.wrapDegrees(player.getYRot() - face.toYRot())) > GRAB_FACING_DEGREES) {
			return null;
		}
		Level level = player.level();
		double half = player.getBbWidth() * 0.5;
		double eyes = player.getEyeY();
		double feet = player.getY();
		// the column of blocks just ahead of the body
		double aheadX = player.getX() + face.getStepX() * (half + REACH + 0.01);
		double aheadZ = player.getZ() + face.getStepZ() * (half + REACH + 0.01);
		int fromY = Mth.floor(eyes + EDGE_ABOVE_EYES);
		int toY = Mth.floor(feet + EDGE_ABOVE_FEET) - 1;
		CollisionContext context = CollisionContext.of(player);
		for (int y = fromY; y >= toY; y--) {
			BlockPos pos = BlockPos.containing(aheadX, y, aheadZ);
			BlockState state = level.getBlockState(pos);
			VoxelShape shape = state.getCollisionShape(level, pos, context);
			if (shape.isEmpty()) {
				continue;
			}
			// the highest solid block in reach: its top is the edge, or the wall goes on up past it and there's none
			double top = pos.getY() + shape.max(Direction.Axis.Y);
			if (top > eyes + EDGE_ABOVE_EYES || top < feet + EDGE_ABOVE_FEET || state.is(NO_GRAB) || topArea(shape) < MIN_TOP_AREA) {
				return null;
			}
			return spot(player, level, pos, shape, face, top);
		}
		// (Andy, 2026-12-12: "can you make this possible?", the ledge hang on a ship's rail under sail) no block in reach:
		// the edge may be a ship's side, which isn't blocks in the world while she sails
		return afloat(player, level, face, aheadX, aheadZ, eyes, feet, toY, fromY);
	}

	/**
	 * (Andy, 2026-12-12) {@link #find} on a ship's side under sail ({@code FreerunWalls#elsewhere}): the highest box of
	 * hers in the column ahead, its top the edge, under the same rules as a block's (but any of her blocks holds, a rail
	 * included: each is a whole cell of her). A {@link Spot#moving} spot, or null.
	 */
	private static @Nullable Spot afloat(Player player, Level level, Direction face, double aheadX, double aheadZ, double eyes, double feet, int toY,
		int fromY) {
		AABB column = new AABB(aheadX - 0.01, toY, aheadZ - 0.01, aheadX + 0.01, fromY + 1.0, aheadZ + 0.01);
		AABB best = null;
		for (VoxelShape shape : com.jaymospowers.freerun.FreerunWalls.elsewhere.apply(player, column)) {
			for (AABB box : shape.toAabbs()) {
				if (box.intersects(column) && (best == null || box.maxY > best.maxY)) {
					best = box;
				}
			}
		}
		if (best == null) {
			return null;
		}
		double top = best.maxY;
		if (top > eyes + EDGE_ABOVE_EYES || top < feet + EDGE_ABOVE_FEET) {
			return null;
		}
		int sign = face.getAxisDirection().getStep();
		double wall = face.getAxis() == Direction.Axis.X ? (sign > 0 ? best.minX : best.maxX) : (sign > 0 ? best.minZ : best.maxZ);
		double along = face.getAxis() == Direction.Axis.X ? player.getX() : player.getZ();
		double gap = (wall - along) * sign - player.getBbWidth() * 0.5;
		if (gap < -0.05 || gap > REACH) {
			return null;
		}
		Spot spot = finish(player, level, BlockPos.containing(best.getCenter()), face, top, wall, sign, lateral(player, face));
		return spot == null ? null : spot.asMoving();
	}

	/** (Andy, 2026-12-12) A ship's side (under sail) still within the hands' reach of a player on her rail. */
	public static boolean heldAfloat(Player player) {
		for (VoxelShape shape : com.jaymospowers.freerun.FreerunWalls.elsewhere.apply(player, player.getBoundingBox().inflate(0.8))) {
			if (!shape.isEmpty()) {
				return true;
			}
		}
		return false;
	}

	private static @Nullable Spot spot(Player player, Level level, BlockPos pos, VoxelShape shape, Direction face, double top) {
		double half = player.getBbWidth() * 0.5;
		// the wall's face toward the player, from the part of the block at the top
		int sign = face.getAxisDirection().getStep();
		double wall = face.getAxis() == Direction.Axis.X
			? pos.getX() + (sign > 0 ? shape.min(Direction.Axis.X) : shape.max(Direction.Axis.X))
			: pos.getZ() + (sign > 0 ? shape.min(Direction.Axis.Z) : shape.max(Direction.Axis.Z));
		double along = face.getAxis() == Direction.Axis.X ? player.getX() : player.getZ();
		double gap = (wall - along) * sign - half;
		if (gap < -0.05 || gap > REACH) {
			return null;
		}
		return finish(player, level, pos, face, top, wall, sign, lateral(player, face));
		}

		/**
		 * (0.15.12) The ledge hang under the edge of the block at {@code pos} the player is standing on, the way they were
		 * walking ({@code walk}): they turn round and hang from its far edge, facing the wall. Null when the block won't do or
		 * there's no room to hang. Used by the freerunner's sneak off an edge (Climber).
		 */
		public static @Nullable Spot edgeSpot(Player player, BlockPos pos, Direction walk) {
			Level level = player.level();
			BlockState state = level.getBlockState(pos);
			VoxelShape shape = state.getCollisionShape(level, pos, CollisionContext.of(player));
			if (shape.isEmpty() || state.is(NO_GRAB) || topArea(shape) < MIN_TOP_AREA) {
				return null;
			}
			double top = pos.getY() + shape.max(Direction.Axis.Y);
			if (Math.abs(top - player.getY()) > 0.1) {
				return null;
			}
			int sign = walk.getAxisDirection().getStep();
			double wall = walk.getAxis() == Direction.Axis.X
				? pos.getX() + (sign > 0 ? shape.max(Direction.Axis.X) : shape.min(Direction.Axis.X))
				: pos.getZ() + (sign > 0 ? shape.max(Direction.Axis.Z) : shape.min(Direction.Axis.Z));
			return finish(player, level, pos, walk.getOpposite(), top, wall, -sign, lateral(player, walk));
		}

		/**
		 * (0.19.40) The crouch grab's spot, (0.20.63) the shift-scroll grab's: the block straight ahead whose top is
		 * {@link #CROUCH_EDGE_MIN} to {@link #CROUCH_EDGE_MAX} over the feet, within {@link #REACH}. The "hang" is where the
		 * player stands, against the block. In order: room on its top for the body as it is (crouched) is a climb up onto
		 * it; a gap over it too low for that but with room to lie flat is the prone climb in; a thin top (a fence, a wall,
		 * a gate, bars: {@link #NO_GRAB} or under {@link #MIN_TOP_AREA}) is a vault over it, landing on the far side
		 * ({@link Spot#vault}). Null when there's none, or the block is {@link #NO_VAULT}.
		 */
		public static @Nullable Spot crouchSpot(Player player) {
			Direction face = Direction.fromYRot(player.getYRot());
			if (Math.abs(Mth.wrapDegrees(player.getYRot() - face.toYRot())) > GRAB_FACING_DEGREES) {
				return null;
			}
			Level level = player.level();
			double half = player.getBbWidth() * 0.5;
			double feet = player.getY();
			double aheadX = player.getX() + face.getStepX() * (half + REACH + 0.01);
			double aheadZ = player.getZ() + face.getStepZ() * (half + REACH + 0.01);
			CollisionContext context = CollisionContext.of(player);
			for (int y = Mth.floor(feet + CROUCH_EDGE_MAX); y >= Mth.floor(feet + CROUCH_EDGE_MIN) - 1; y--) {
				BlockPos pos = BlockPos.containing(aheadX, y, aheadZ);
				BlockState state = level.getBlockState(pos);
				VoxelShape shape = state.getCollisionShape(level, pos, context);
				if (shape.isEmpty()) {
					continue;
				}
				double top = pos.getY() + shape.max(Direction.Axis.Y);
				if (top > feet + CROUCH_EDGE_MAX || top < feet + CROUCH_EDGE_MIN || state.is(NO_VAULT)) {
					return null;
				}
				boolean thin = state.is(NO_GRAB) || topArea(shape) < MIN_TOP_AREA;
				int sign = face.getAxisDirection().getStep();
				Direction.Axis axis = face.getAxis();
				int base = axis == Direction.Axis.X ? pos.getX() : pos.getZ();
				double wall = base + (sign > 0 ? shape.min(axis) : shape.max(axis));
				double at = axis == Direction.Axis.X ? player.getX() : player.getZ();
				double gap = (wall - at) * sign - half;
				if (gap < -0.05 || gap > REACH) {
					return null;
				}
				// stand where you are, up against the block
				Vec3 hang = along(face, player.position(), wall - sign * (half + HANG_GAP), feet);
				AABB box = player.getBoundingBox().move(hang.subtract(player.position())).deflate(1.0E-7);
				if (!level.noCollision(player, box)) {
					return null;
				}
				// the body as it is (crouched) straight up beside the block to over its top
				AABB rise = box.expandTowards(0.0, top + CLIMB_LIFT - feet, 0.0);
				AABB raised = box.move(0.0, top + CLIMB_LIFT - feet, 0.0);
				if (thin) {
					// (0.20.63) over it and down the far side
					double far = base + (sign > 0 ? shape.max(axis) : shape.min(axis));
					Vec3 land = along(face, hang, far + sign * (half + HANG_GAP + 0.05), top + CLIMB_LIFT);
					AABB across = raised.expandTowards(land.x - hang.x, 0.0, land.z - hang.z);
					AABB drop = raised.move(land.x - hang.x, 0.0, land.z - hang.z).expandTowards(0.0, -(top - feet) - VAULT_DROP_MAX, 0.0);
					if (level.noCollision(player, rise) && level.noCollision(player, across) && !level.noCollision(player, drop)) {
						return new Spot(pos, face, top, hang, land, true, null, true);
					}
					return null;
				}
				// (0.20.63) room up there for the crouched body: climb onto it
				Vec3 onTop = along(face, hang, wall + sign * CLIMB_IN, top + CLIMB_LIFT);
				AABB onto = raised.expandTowards(onTop.x - hang.x, 0.0, onTop.z - hang.z);
				if (level.noCollision(player, rise) && level.noCollision(player, onto) && solidUnder(level, onTop, top)) {
					return new Spot(pos, face, top, hang, onTop, true, null);
				}
				// the flat body (lifted so the eyes keep their place, as from a hang) up to the top, then in on the belly
				AABB flat = player.getDimensions(net.minecraft.world.entity.Pose.SWIMMING).makeBoundingBox(hang).deflate(1.0E-7);
				double from = Math.min(hang.y + PRONE_EYE_KEEP, top + CLIMB_LIFT);
				AABB flatRise = flat.move(0.0, from - hang.y, 0.0).expandTowards(0.0, top + CLIMB_LIFT - from, 0.0);
				if (!level.noCollision(player, flatRise)) {
					return null;
				}
				for (double in : new double[] {PRONE_IN, CLIMB_IN}) {
					Vec3 belly = along(face, hang, wall + sign * in, top + CLIMB_LIFT);
					AABB flatAcross = flat.move(0.0, top + CLIMB_LIFT - hang.y, 0.0).expandTowards(belly.x - hang.x, 0.0, belly.z - hang.z);
					if (level.noCollision(player, flatAcross) && solidUnder(level, belly, top)) {
						return new Spot(pos, face, top, hang, belly, false, belly);
					}
				}
				return null;
			}
			return null;
		}

		/** (0.20.63) Whether a vault may go over the block at {@code pos}: something solid there, not {@link #NO_VAULT}. */
		public static boolean vaultable(Level level, BlockPos pos) {
			BlockState state = level.getBlockState(pos);
			return !state.getCollisionShape(level, pos).isEmpty() && !state.is(NO_VAULT);
		}

		/** Where the player is along a wall on side {@code face} (the coordinate across it: z for an east or west wall). */
		private static double lateral(Player player, Direction face) {
			return face.getAxis() == Direction.Axis.X ? player.getZ() : player.getX();
		}

		/**
		 * (ParCool track A) The ledge shimmy: the spot {@code step} blocks along the edge held at {@code from}, toward
		 * {@code side} (the hanger's left or right), or null where the edge ends, rises, drops or something blocks the body.
		 * The edge has to go on under the middle of the body and under the leading hand, at the same height and in the same
		 * plane as the one held, and be one a hang may hold ({@link #NO_GRAB}, {@link #MIN_TOP_AREA}).
		 */
		public static @Nullable Spot shimmySpot(Player player, Spot from, Direction side, double step) {
			Level level = player.level();
			Direction face = from.face();
			Direction.Axis axis = face.getAxis();
			if (side.getAxis() == axis || !side.getAxis().isHorizontal()) {
				return null;
			}
			int sign = face.getAxisDirection().getStep();
			double half = player.getBbWidth() * 0.5;
			Vec3 hang = from.hang();
			double wall = (axis == Direction.Axis.X ? hang.x : hang.z) + sign * (half + HANG_GAP);
			double across = side.getAxisDirection().getStep();
			double lateral = (axis == Direction.Axis.X ? hang.z : hang.x) + across * step;
			BlockPos held = edgeAt(player, level, face, wall, from.top(), lateral);
			if (held == null || edgeAt(player, level, face, wall, from.top(), lateral + across * (half - SHIMMY_HAND_IN)) == null) {
				return null;
			}
			Spot next = finish(player, level, held, face, from.top(), wall, sign, lateral);
			// (the hang mustn't creep up or down a step as it goes: that's no longer the same edge)
			return next == null || Math.abs(next.hang().y - hang.y) > 0.11 ? null : next;
		}

		/** (ParCool track A) The block whose top is an edge at height {@code top} on the wall plane {@code wall}, at {@code lateral} along it, or null. */
		private static @Nullable BlockPos edgeAt(Player player, Level level, Direction face, double wall, double top, double lateral) {
			int sign = face.getAxisDirection().getStep();
			Direction.Axis axis = face.getAxis();
			double in = wall + sign * 0.01;
			CollisionContext context = CollisionContext.of(player);
			for (int y = Mth.floor(top + 0.5); y >= Mth.floor(top - 1.0); y--) {
				BlockPos pos = axis == Direction.Axis.X ? BlockPos.containing(in, y, lateral) : BlockPos.containing(lateral, y, in);
				BlockState state = level.getBlockState(pos);
				VoxelShape shape = state.getCollisionShape(level, pos, context);
				if (shape.isEmpty()) {
					continue;
				}
				double at = pos.getY() + shape.max(Direction.Axis.Y);
				int base = axis == Direction.Axis.X ? pos.getX() : pos.getZ();
				double plane = base + (sign > 0 ? shape.min(axis) : shape.max(axis));
				if (Math.abs(at - top) > SHIMMY_EDGE_SLACK || Math.abs(plane - wall) > SHIMMY_EDGE_SLACK || state.is(NO_GRAB) || topArea(shape) < MIN_TOP_AREA) {
					return null;
				}
				return pos.immutable();
			}
			return null;
		}

		private static @Nullable Spot finish(Player player, Level level, BlockPos pos, Direction face, double top, double wall, int sign, double lateral) {
			double half = player.getBbWidth() * 0.5;
			double hangAlong = wall - sign * (half + HANG_GAP);
		double onAlong = wall + sign * CLIMB_IN;
		Vec3 hang = face.getAxis() == Direction.Axis.X ? new Vec3(hangAlong, top - HANG_FEET_BELOW_EDGE, lateral)
			: new Vec3(lateral, top - HANG_FEET_BELOW_EDGE, hangAlong);
		// short of a full hang over low ground: as low as the body fits, never lower than the ground
		AABB box = player.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(hang).deflate(1.0E-7);
		for (int i = 0; i < 12 && !com.jaymospowers.freerun.FreerunWalls.free(level, player, box); i++) {
			hang = hang.add(0.0, 0.05, 0.0);
			box = box.move(0.0, 0.05, 0.0);
		}
		if (!com.jaymospowers.freerun.FreerunWalls.free(level, player, box) || hang.y > player.getY() + 0.6) {
			return null;
		}
		Vec3 onTop = along(face, hang, onAlong, top + CLIMB_LIFT);
		// straight up from the hang to standing height over the edge, then across onto the top
		AABB rise = box.expandTowards(0.0, top + CLIMB_LIFT - hang.y, 0.0);
		AABB across = box.move(0.0, top + CLIMB_LIFT - hang.y, 0.0).expandTowards(onTop.x - hang.x, 0.0, onTop.z - hang.z);
		boolean stand = com.jaymospowers.freerun.FreerunWalls.free(level, player, rise) && com.jaymospowers.freerun.FreerunWalls.free(level, player, across) && solidUnder(player, level, onTop, top);
		// (0.15.108) lying flat: up from where the prone body starts (eyes kept level) to the top, then in on the belly
		Vec3 onBelly = null;
		AABB flat = player.getDimensions(net.minecraft.world.entity.Pose.SWIMMING).makeBoundingBox(hang).deflate(1.0E-7);
		double from = Math.min(hang.y + PRONE_EYE_KEEP, top + CLIMB_LIFT);
		AABB flatRise = flat.move(0.0, from - hang.y, 0.0).expandTowards(0.0, top + CLIMB_LIFT - from, 0.0);
		if (com.jaymospowers.freerun.FreerunWalls.free(level, player, flatRise)) {
			for (double in : new double[] {PRONE_IN, CLIMB_IN}) {
				Vec3 belly = along(face, hang, wall + sign * in, top + CLIMB_LIFT);
				AABB flatAcross = flat.move(0.0, top + CLIMB_LIFT - hang.y, 0.0).expandTowards(belly.x - hang.x, 0.0, belly.z - hang.z);
				if (com.jaymospowers.freerun.FreerunWalls.free(level, player, flatAcross) && solidUnder(player, level, belly, top)) {
					onBelly = belly;
					break;
				}
			}
		}
		if (!stand && onBelly == null) {
			return null;
		}
		return new Spot(pos, face, top, hang, onTop, stand, onBelly);
	}

	/** {@code hang} moved to {@code at} along the wall's axis, at height {@code y}. */
	private static Vec3 along(Direction face, Vec3 hang, double at, double y) {
		return face.getAxis() == Direction.Axis.X ? new Vec3(at, y, hang.z) : new Vec3(hang.x, y, at);
	}

	/** {@link #solidUnder}, or a ship's deck or rail under sail (Andy, 2026-12-12). */
	private static boolean solidUnder(Player player, Level level, Vec3 at, double top) {
		return solidUnder(level, at, top) || com.jaymospowers.freerun.FreerunWalls.solidElsewhere(player, new Vec3(at.x, top - 0.05, at.z));
	}

	/** The top really holds you up at {@code at} (not a sliver of a block under the middle). */
	private static boolean solidUnder(Level level, Vec3 at, double top) {
		BlockPos under = BlockPos.containing(at.x, top - 0.01, at.z);
		return !level.getBlockState(under).getCollisionShape(level, under).isEmpty();
	}

	/** The area of a shape's highest face (square blocks): a full block is 1, a fence post about 0.06. */
	private static double topArea(VoxelShape shape) {
		double top = shape.max(Direction.Axis.Y);
		double area = 0.0;
		for (AABB box : shape.toAabbs()) {
			if (box.maxY > top - 1.0E-4) {
				area += box.getXsize() * box.getZsize();
			}
		}
		return area;
	}

	/** Whether the block at {@code pos} still has something there to hold on to (both sides). */
	public static boolean holdable(Level level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		return !state.getCollisionShape(level, pos).isEmpty() && !state.is(NO_GRAB);
	}

	/** Server: a player on a ledge (or just off one) moves however the hang and climb put them, without being kicked. */
	public static boolean relaxesMovement(ServerPlayer player) {
		// (0.14.3) and a freerunner clinging to a wall, hanging from a bar or running along a wall (Freerun), and a player
		// hauling themselves up a block while prone (ProneHaul)
		if (HOLDING.containsKey(player.getUUID()) || com.jaymospowers.freerun.Freerun.relaxesMovement(player) || ProneHaul.relaxesMovement(player)) {
			return true;
		}
		Long until = GRACE.get(player.getUUID());
		return until != null && player.level().getGameTime() < until;
	}

	// ---- server

	private static void grab(ServerPlayer player, Grab grab) {
		ServerLevel level = player.level();
		BlockPos pos = grab.pos();
		if (grab.face() < 0 || grab.face() > 3 || !canHang(player, true) || powerMoving(player)
			|| player.position().distanceToSqr(Vec3.atCenterOf(pos)) > 9.0
			|| !(grab.moving() ? !grab.vault() && heldAfloat(player) : grab.vault() ? vaultable(level, pos) : holdable(level, pos))) {
			end(player);
			return;
		}
		HOLDING.put(player.getUUID(), pos.immutable());
		if (grab.moving()) {
			MOVING.add(player.getUUID());
		} else {
			MOVING.remove(player.getUUID());
		}
		if (grab.vault()) {
			VAULTING.add(player.getUUID());
		} else {
			VAULTING.remove(player.getUUID());
		}
		player.setAttached(HOLD, new Hold(grab.face(), level.getGameTime(), false));
		player.resetFallDistance();
		sound(level, player, pos, 0.7F, 0.8F);
	}

	private static void act(ServerPlayer player, boolean climb, boolean prone) {
		BlockPos pos = HOLDING.get(player.getUUID());
		Hold hold = player.getAttached(HOLD);
		if (pos == null || hold == null) {
			return;
		}
		if (!climb) {
			end(player);
			return;
		}
		if (hold.climbing()) {
			return;
		}
		ServerLevel level = player.level();
		if (prone) {
			// (0.15.108) onto the belly into a low gap: the crawl begins with the climb and holds after it
			if (!Crawl.canCrawl(player)) {
				return;
			}
			player.setAttached(Crawl.CRAWLING, true);
		}
		player.setAttached(HOLD, new Hold(hold.face(), level.getGameTime(), true, prone, climbTicks(player, prone)));
		player.causeFoodExhaustion(CLIMB_EXHAUSTION);
		player.resetFallDistance();
		sound(level, player, pos, 0.8F, 0.7F);
	}

	/**
	 * (ParCool track A) The hand-over-hand along the edge reached another block ({@code castaway} false), checked as a
	 * grab is: still hanging, the new block next to the old and holdable, the body near it. Or the castaway: off the
	 * ledge backwards, which costs a little hunger and makes the hands' sound.
	 */
	private static void shimmy(ServerPlayer player, Shimmy shimmy) {
		BlockPos pos = HOLDING.get(player.getUUID());
		Hold hold = player.getAttached(HOLD);
		if (pos == null || hold == null || hold.climbing() || VAULTING.contains(player.getUUID())) {
			return;
		}
		ServerLevel level = player.level();
		if (!shimmy.castaway() && MOVING.contains(player.getUUID())) {
			return;
		}
		if (shimmy.castaway()) {
			player.causeFoodExhaustion(CASTAWAY_EXHAUSTION);
			sound(level, player, pos, 0.8F, 1.1F);
			end(player);
			return;
		}
		BlockPos next = shimmy.pos();
		if (next.distManhattan(pos) > 2 || player.position().distanceToSqr(Vec3.atCenterOf(next)) > 9.0 || !holdable(level, next)) {
			return;
		}
		HOLDING.put(player.getUUID(), next.immutable());
		player.resetFallDistance();
		sound(level, player, next, 0.35F, 1.2F);
	}

	/** A hit takes you off the ledge: the grip goes and you ragdoll as you fall (the hold drops on its next tick, see canHang). */
	private static void knockedOff(ServerPlayer player) {
		player.setAttached(Carry.THROWN, player.level().getGameTime());
		BlockPos pos = HOLDING.get(player.getUUID());
		if (pos != null) {
			sound(player.level(), player, pos, 0.7F, 0.6F);
		}
	}

	private static void end(ServerPlayer player) {
		VAULTING.remove(player.getUUID());
		MOVING.remove(player.getUUID());
		if (HOLDING.remove(player.getUUID()) != null || player.hasAttached(HOLD)) {
			GRACE.put(player.getUUID(), player.level().getGameTime() + RELEASE_GRACE_TICKS);
		}
		player.removeAttached(HOLD);
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, BlockPos>> it = HOLDING.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, BlockPos> entry = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			Hold hold = player == null ? null : player.getAttached(HOLD);
			if (player == null || hold == null) {
				VAULTING.remove(entry.getKey());
				MOVING.remove(entry.getKey());
				it.remove();
				continue;
			}
			ServerLevel level = player.level();
			long age = level.getGameTime() - hold.start();
			boolean over = hold.climbing() ? age > hold.climbTicks() + CLIMB_SLACK_TICKS : age > HANG_MAX_TICKS + CONFIRM_TICKS;
			boolean held = MOVING.contains(entry.getKey()) ? heldAfloat(player) : Loaded.made(level, entry.getValue())
				&& (VAULTING.contains(entry.getKey()) ? vaultable(level, entry.getValue()) : holdable(level, entry.getValue()));
			if (over || !canHang(player, true) || !hold.climbing() && !held) {
				VAULTING.remove(entry.getKey());
				MOVING.remove(entry.getKey());
				it.remove();
				GRACE.put(player.getUUID(), level.getGameTime() + RELEASE_GRACE_TICKS);
				player.removeAttached(HOLD);
				continue;
			}
			player.resetFallDistance();
			if (hold.climbing() && age == Math.round(hold.climbTicks() * (hold.prone() ? PRONE_RISE_SHARE : CLIMB_RISE_SHARE))) {
				// the knee goes onto the edge
				sound(level, player, entry.getValue(), 0.5F, 1.0F);
			}
		}
		if (!GRACE.isEmpty() && server.getTickCount() % 100 == 0) {
			long now = server.overworld().getGameTime();
			GRACE.values().removeIf(until -> until < now);
		}
	}

	/** The held block's own sound, as the hands take it or the knee goes on. */
	private static void sound(ServerLevel level, ServerPlayer player, BlockPos pos, float volume, float pitch) {
		// (a ship's rail under sail isn't a block in the world: her planks' sound)
		SoundType sound = MOVING.contains(player.getUUID()) ? SoundType.WOOD : level.getBlockState(pos).getSoundType();
		level.playSound(null, player.getX(), player.getY() + 1.6, player.getZ(), sound.getHitSound(), SoundSource.PLAYERS,
			sound.getVolume() * volume, sound.getPitch() * pitch);
	}
}
