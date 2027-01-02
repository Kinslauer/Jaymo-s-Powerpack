package com.jaymoskingdoms;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

/**
 * Leaning on walls, as people do in Red Dead (Andy's Hind's men film picks w1 to w3, all on the suggestion): you and everyone
 * in town. Not {@code fight.stealth.Lean}, which is looking round a corner.
 * <ul>
 * <li><b>You</b> (w2): stood still {@link #STILL} ticks with your back close to a wall, a post or a fence, you settle against it.
 * Moving, fighting or using anything ends it at once. It's a gesture too (Andy's note: "it should also be within gestures, and
 * make you do the animation on whatever wall is nearest"): the client walks you there (client/WallLeanPose) and asks.</li>
 * <li><b>Townsfolk</b> (w1): done with a walk or a pastime, some find a wall near by and stand against it a while instead of
 * stopping to think ({@link Pondering}).</li>
 * <li><b>How</b> (w3, {@link Style}): a foot up on the wall, arms folded, a shoulder on it, elbows back on a rail, sat on a ledge.
 * Each person has one way for a wall and one for something low, kept for good ({@link #style}).</li>
 * </ul>
 * The feet never leave the spot: {@link #STANCE} says how someone leans, which way, and how far off and how high the thing is,
 * and the client draws the body against it.
 */
public final class WallLean {
	/** Stood still this long (ticks) you lean by yourself. */
	static final int STILL = 80;
	/** How far the middle of a body may be from what it leans on (blocks): by itself, and at all. */
	static final double NEAR = 0.8, REACH = 0.95;
	/** How far off the middle of a body ends up when it's walked up to the wall. */
	public static final double AGAINST = 0.32;
	/** Shoulder and seat heights looked at: a wall is solid at both of the first two; something low has its top between the last two. */
	static final double SHOULDER_UP = 1.35, HIP_UP = 0.7, LOW_MIN = 0.4, LOW_MAX = 1.25;
	/** The highest thing sat on, and the lowest that elbows rest on. */
	static final double SIT_MAX = 1.05, RAIL_MIN = 0.8;
	/** Townsfolk: one in this many stops is a lean, if there's a wall within this many blocks; for how long (ticks). */
	static final int ONE_IN = 3, LOOK = 5, STAY_MIN = 500, STAY_MORE = 900, WALK_MAX = 200;
	/** Townsfolk: near enough to where they mean to stand, and where the path's let go for the last step (blocks). */
	static final double CLOSE = 0.12, LAST_STEP = 2.0;
	/** How much further off (blocks, squared) a wall may be and still be picked over the nearest. */
	static final double SPREAD = 9.0;
	/** A leaner who has been moved this far isn't leaning (blocks, squared). */
	static final double STRAY = 0.05 * 0.05, NPC_STRAY = 0.5 * 0.5;
	/** How often the wall is looked at again (ticks). */
	static final int CHECK = 10;

	public enum Style {
		/** Back to the wall, one foot up on it. */
		FOOT,
		/** Back to the wall, ankles crossed, arms folded. */
		FOLD,
		/** Side on, a shoulder against it, arms folded, one foot over the other. */
		SHOULDER,
		/** Elbows hooked back over a rail. */
		ELBOWS,
		/** Sat on a ledge, legs hanging. */
		SIT
	}

	/**
	 * How someone leans: the way they face (straight off the wall), how far its face is behind the middle of them, how high its top
	 * is above their feet (0 for a wall) and how deep it is.
	 */
	public record Stance(int style, float yaw, float gap, float top, float deep) {
		public static final StreamCodec<RegistryFriendlyByteBuf, Stance> CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, Stance::style, ByteBufCodecs.FLOAT, Stance::yaw, ByteBufCodecs.FLOAT, Stance::gap,
			ByteBufCodecs.FLOAT, Stance::top, ByteBufCodecs.FLOAT, Stance::deep, Stance::new);

		public Style how() {
			Style[] all = Style.values();
			return all[Math.floorMod(this.style, all.length)];
		}
	}

	/** Something to lean on: which way it lies, how far its face is, the height of its top (0: a wall) and its depth. */
	public record Spot(Direction back, double gap, double top, double deep) {
	}

	/** On everyone leaning just now, seen by all. Not saved. */
	public static final AttachmentType<Stance> STANCE = AttachmentRegistry.create(JaymosKingdoms.id("wall_lean"),
		builder -> builder.syncWith(Stance.CODEC, AttachmentSyncPredicate.all()));

	/** Player to server: lean on what's {@code back} of me (a {@link Direction#get2DDataValue}), or straighten up if leaning. */
	public record Now(int back) implements CustomPacketPayload {
		public static final Type<Now> TYPE = new Type<>(JaymosKingdoms.id("wall_lean_now"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Now> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeByte(p.back), buf -> new Now(buf.readByte()));

		@Override
		public Type<Now> type() {
			return TYPE;
		}
	}

	/** A player's standing still. */
	private static final class Still {
		Vec3 at = Vec3.ZERO;
		int ticks;
		@Nullable Direction back;
	}

	/** A townsperson's stop at a wall. */
	private static final class Stop {
		BlockPos stand = BlockPos.ZERO;
		/** Up against it. */
		Vec3 goal = Vec3.ZERO;
		Direction back = Direction.NORTH;
		/** Ticks at the wall without getting any closer. */
		int close;
		boolean there;
		long until;
		Vec3 at = Vec3.ZERO;
	}

	private static final Map<Player, Still> PLAYERS = new WeakHashMap<>();
	private static final Map<Mob, Stop> STOPS = new WeakHashMap<>();

	private WallLean() {
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Now.TYPE, Now.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Now.TYPE, (payload, context) -> ask(context.player(), Direction.from2DDataValue(payload.back())));
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PLAYERS.clear();
			STOPS.clear();
		});
	}

	public static boolean leaning(LivingEntity body) {
		return body.hasAttached(STANCE);
	}

	// ---- what there is to lean on ------------------------------------------------------------------------------------

	/** What someone standing at {@code feet} could lean on {@code back} of them, no further than {@code reach}; null for nothing. */
	public static @Nullable Spot spot(Level level, LivingEntity body, Vec3 feet, Direction back, double reach) {
		double size = Math.max(0.1, body.getScale());
		BlockHitResult shoulder = hit(level, body, feet, back, SHOULDER_UP * size, reach);
		if (shoulder != null) {
			BlockHitResult hip = hit(level, body, feet, back, HIP_UP * size, reach);
			double gap = gap(feet, shoulder);
			return hip == null || Math.abs(gap(feet, hip) - gap) > 0.15 ? null : new Spot(back, gap, 0.0, deep(level, body, shoulder, back));
		}
		for (double up = LOW_MAX - 0.05; up >= LOW_MIN - 0.05; up -= 0.1) {
			BlockHitResult low = hit(level, body, feet, back, up * size, reach);
			if (low == null) {
				continue;
			}
			double top = low.getBlockPos().getY() + outline(level, body, low.getBlockPos()).max(Direction.Axis.Y) - feet.y;
			double gap = gap(feet, low);
			if (top < LOW_MIN * size || top > LOW_MAX * size) {
				return null;
			}
			// room over it for whoever sits or leans back there
			for (double over : new double[] {0.2, 0.6, 1.0}) {
				if (hit(level, body, feet, back, top + over * size, gap + 0.3) != null) {
					return null;
				}
			}
			return new Spot(back, gap, top, deep(level, body, low, back));
		}
		return null;
	}

	private static double gap(Vec3 feet, BlockHitResult hit) {
		return Math.max(Math.abs(hit.getLocation().x - feet.x), Math.abs(hit.getLocation().z - feet.z));
	}

	private static VoxelShape outline(Level level, LivingEntity body, BlockPos pos) {
		return level.getBlockState(pos).getShape(level, pos, CollisionContext.of(body));
	}

	private static double deep(Level level, LivingEntity body, BlockHitResult hit, Direction back) {
		VoxelShape shape = outline(level, body, hit.getBlockPos());
		return shape.isEmpty() ? 1.0 : shape.max(back.getAxis()) - shape.min(back.getAxis());
	}

	/** The solid face straight {@code back} of {@code feet} at this height, or null: nothing that opens, burns, is slept in or can't be seen. */
	private static @Nullable BlockHitResult hit(Level level, LivingEntity body, Vec3 feet, Direction back, double up, double reach) {
		Vec3 from = feet.add(0.0, up, 0.0);
		BlockHitResult hit = level.clip(new ClipContext(from, from.add(back.getStepX() * reach, 0.0, back.getStepZ() * reach),
			ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, body));
		if (hit.getType() != HitResult.Type.BLOCK || hit.isInside() || hit.getDirection() != back.getOpposite()) {
			return null;
		}
		BlockState state = level.getBlockState(hit.getBlockPos());
		if (state.getBlock() instanceof DoorBlock || state.getBlock() instanceof FenceGateBlock || state.getBlock() instanceof TrapDoorBlock
			|| state.getBlock() instanceof BedBlock || state.getBlock() instanceof CampfireBlock
			|| state.getRenderShape() == RenderShape.INVISIBLE || state.getCollisionShape(level, hit.getBlockPos()).isEmpty()) {
			return null;
		}
		return hit;
	}

	/** The nearest thing round {@code body} where it stands, whichever way it faces; null for nothing in {@link #REACH}. */
	public static @Nullable Spot around(Level level, LivingEntity body, Vec3 feet) {
		Spot best = null;
		for (Direction way : Direction.Plane.HORIZONTAL) {
			Spot spot = spot(level, body, feet, way, REACH);
			if (spot != null && (best == null || spot.gap < best.gap)) {
				best = spot;
			}
		}
		return best;
	}

	/** (w3) How this person leans there: their own way with a wall, and their own way with something low where it suits its height. */
	public static Style style(UUID who, Spot spot) {
		int own = Math.floorMod(who.hashCode() * 31 ^ who.hashCode() >>> 13, 6);
		if (spot.top <= 0.0) {
			return own % 3 == 0 ? Style.FOOT : own % 3 == 1 ? Style.FOLD : Style.SHOULDER;
		}
		if (spot.top < RAIL_MIN) {
			return Style.SIT;
		}
		return spot.top > SIT_MAX || own < 3 ? Style.ELBOWS : Style.SIT;
	}

	private static void settle(LivingEntity body, Spot spot) {
		body.setAttached(STANCE, new Stance(style(body.getUUID(), spot).ordinal(), spot.back.getOpposite().toYRot(),
			(float) spot.gap, (float) spot.top, (float) spot.deep));
	}

	static void rise(LivingEntity body) {
		if (body.hasAttached(STANCE)) {
			body.removeAttached(STANCE);
		}
	}

	// ---- you ---------------------------------------------------------------------------------------------------------

	/** Whether {@code player} could be leaning: on their feet, hands idle, out of a fight, nothing open. */
	static boolean free(Player player) {
		return player.isAlive() && !player.isSpectator() && player.onGround() && !player.isPassenger() && !player.isVehicle() && !player.isSleeping()
			&& !player.isSwimming() && !player.isInWater() && !player.isShiftKeyDown() && !player.isSprinting() && !player.getAbilities().flying
			&& !player.isUsingItem() && !player.isSwinging() && player.hurtTime == 0 && player.fishing == null
			&& player.containerMenu == player.inventoryMenu && !Downed.isDowned(player) && !Captives.bound(player)
			&& !PowersCompat.fightingStance(player) && !player.isScoping();
	}

	/** Each tick for a player: still long enough with something at their back, they lean; anything else and they're up. */
	static void tick(ServerPlayer player) {
		Still s = PLAYERS.computeIfAbsent(player, p -> new Still());
		boolean moved = player.position().distanceToSqr(s.at) > (leaning(player) ? STRAY : 1.0E-6);
		if (moved || !free(player)) {
			s.at = player.position();
			s.ticks = 0;
			s.back = null;
			rise(player);
			return;
		}
		s.ticks++;
		if (leaning(player)) {
			if (s.ticks % CHECK == 0 && (s.back == null || spot(player.level(), player, player.position(), s.back, REACH) == null)) {
				s.back = null;
				s.ticks = 0;
				rise(player);
			}
			return;
		}
		if (s.ticks >= STILL && s.ticks % CHECK == 0) {
			Direction back = Direction.fromYRot(player.getYRot() + 180.0F);
			Spot spot = spot(player.level(), player, player.position(), back, NEAR);
			if (spot != null) {
				s.back = back;
				settle(player, spot);
			}
		}
	}

	/** (w2's note) The gesture: up if leaning, else against what's {@code back} of them now. */
	static void ask(ServerPlayer player, Direction back) {
		Still s = PLAYERS.computeIfAbsent(player, p -> new Still());
		s.at = player.position();
		s.ticks = 0;
		if (leaning(player)) {
			s.back = null;
			rise(player);
			return;
		}
		Spot spot = free(player) ? spot(player.level(), player, player.position(), back, REACH) : null;
		if (spot != null) {
			s.back = back;
			settle(player, spot);
		}
	}

	// ---- townsfolk ---------------------------------------------------------------------------------------------------

	/** Whether {@code mob} is at a wall, or on its way to one. */
	static boolean busy(Mob mob) {
		return STOPS.containsKey(mob);
	}

	/** (w1) Come to a stop with nothing to do ({@link Pondering}): now and then, off to a wall near by. True if it goes. */
	static boolean seek(ServerLevel level, Mob mob) {
		return mob.getRandom().nextInt(ONE_IN) == 0 && go(level, mob);
	}

	static boolean go(ServerLevel level, Mob mob) {
		RandomSource random = mob.getRandom();
		BlockPos here = mob.blockPosition();
		Stop best = null;
		double nearest = Double.MAX_VALUE;
		for (BlockPos near : BlockPos.betweenClosed(here.offset(-LOOK, -1, -LOOK), here.offset(LOOK, 1, LOOK))) {
			// (the nearest, give or take, so a street's leaners spread along it)
			double far = near.distSqr(here) + random.nextDouble() * SPREAD;
			if (far >= nearest || !beside(level, near) || !standable(level, mob, near)) {
				continue;
			}
			BlockPos at = near.immutable();
			Spot spot = around(level, mob, Vec3.atBottomCenterOf(at));
			// (not with its nose to another wall, and not where someone already is)
			if (spot == null || hit(level, mob, Vec3.atBottomCenterOf(at), spot.back.getOpposite(), SHOULDER_UP, 1.4) != null
				|| !level.getEntitiesOfClass(LivingEntity.class, new AABB(at).inflate(0.2), e -> e != mob).isEmpty()) {
				continue;
			}
			// (and not the far side of the house)
			Path path = mob.getNavigation().createPath(at, 0);
			if (path == null || !path.canReach() || path.getNodeCount() > LOOK * 2) {
				continue;
			}
			nearest = far;
			best = new Stop();
			best.stand = at;
			best.back = spot.back;
			double in = Math.max(0.0, spot.gap - AGAINST);
			best.goal = Vec3.atBottomCenterOf(at).add(spot.back.getStepX() * in, 0.0, spot.back.getStepZ() * in);
		}
		if (best == null) {
			return false;
		}
		best.until = level.getGameTime() + WALK_MAX;
		STOPS.put(mob, best);
		return true;
	}

	/** Whether there's a block next to {@code at} at all: a cheap look before the closer ones. */
	private static boolean beside(ServerLevel level, BlockPos at) {
		for (Direction way : Direction.Plane.HORIZONTAL) {
			if (!level.getBlockState(at.relative(way)).isAir()) {
				return true;
			}
		}
		return false;
	}

	private static boolean standable(ServerLevel level, Mob mob, BlockPos at) {
		return level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP) && level.getFluidState(at).isEmpty()
			&& !(level.getBlockState(at).getBlock() instanceof DoorBlock)
			&& level.noCollision(mob, mob.getDimensions(mob.getPose()).makeBoundingBox(Vec3.atBottomCenterOf(at)).deflate(1.0E-3));
	}

	/** Each tick of a mob that has a stop: the walk there, then stood against it till it's had enough. False once that's over. */
	static boolean step(ServerLevel level, Mob mob) {
		Stop stop = STOPS.get(mob);
		if (stop == null) {
			return false;
		}
		long now = level.getGameTime();
		if (now >= stop.until || !Pondering.calm(mob) || Pondering.about(mob) || stop.there && mob.position().distanceToSqr(stop.at) > NPC_STRAY
			|| (now + mob.getId()) % CHECK == 0 && (Frights.dangerNear(mob, Frights.THREAT)
				|| stop.there && spot(level, mob, mob.position(), stop.back, REACH) == null)) {
			leave(mob);
			return false;
		}
		Pondering.forgetWalk(mob);
		if (!stop.there) {
			double dx = stop.goal.x - mob.getX(), dz = stop.goal.z - mob.getZ(), far = dx * dx + dz * dz;
			if (far > CLOSE * CLOSE && stop.close < 30) {
				if (far < LAST_STEP * LAST_STEP && Math.abs(stop.goal.y - mob.getY()) < 0.6) {
					// (the last step by foot: a path ends anywhere about its block)
					stop.close++;
					mob.getNavigation().stop();
					mob.getMoveControl().setWantedPosition(stop.goal.x, stop.goal.y, stop.goal.z, 0.6);
				} else if (mob.getNavigation().isDone() && !mob.getNavigation().moveTo(stop.goal.x, stop.goal.y, stop.goal.z, 0.6)) {
					leave(mob);
					return false;
				}
				return true;
			}
			mob.getNavigation().stop();
			Spot spot = spot(level, mob, mob.position(), stop.back, REACH);
			if (spot == null) {
				leave(mob);
				return false;
			}
			stop.there = true;
			stop.at = mob.position();
			stop.until = now + STAY_MIN + mob.getRandom().nextInt(STAY_MORE);
			settle(mob, spot);
		}
		mob.getNavigation().stop();
		float yaw = stop.back.getOpposite().toYRot();
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		return true;
	}

	/** Something of their own to do has {@code mob} ({@code Workers}): off the wall, and the way is the job's now. */
	static void called(Mob mob) {
		if (STOPS.remove(mob) != null) {
			rise(mob);
		}
	}

	/** What a stop's about, for the tests. */
	static String told(Mob mob) {
		Stop s = STOPS.get(mob);
		return s == null ? "none" : s.stand + " back " + s.back + " there " + s.there + " until " + (s.until - mob.level().getGameTime());
	}

	private static void leave(Mob mob) {
		STOPS.remove(mob);
		mob.getNavigation().stop();
		rise(mob);
	}
}
