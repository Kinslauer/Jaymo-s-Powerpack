package com.jaymoskitchen.rest;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.Loaded;
import com.jaymoskitchen.rest.mixin.PlayerSleepAccessor;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Lying down on the floor, the ] wheel's Lie down gesture, brought over from Jaymo's Kingdoms' floor sleep for Vanilla+ (Andy's
 * pick u2; his ruling for the floor, 2026-12-09: "a gesture to lay and sleep on the floor. no benefits for a nights sleep
 * unless near a fire"). Lie down on any solid block with room above, not in water or on a ladder:
 * <ul>
 * <li>at night you sleep there, if no monster is near (as a bed); by day you only lie down to rest, awake, and drop off on
 * your own once night falls. Sneak to get up. No spawn point is set.</li>
 * <li>near a fire (a lit campfire, fire, or a burning hearth within {@link #FIRE_RANGE} blocks) you count toward skipping the
 * night and the night keeps phantoms off as a bed's does.</li>
 * <li>away from a fire you don't count toward skipping the night, the phantoms aren't put off, and you wake {@link #GROGGY}
 * (slow for a minute).</li>
 * <li>right-click someone lying there to lie down beside them, by a fire: they're asked, as for a shared bed
 * ({@link SharedBeds#useFloor}).</li>
 * </ul>
 * The sleeping is vanilla's own, without the bed: {@code rest.mixin.FloorBedMixin} keeps it from looking for one, and the way you
 * lie ({@link #FLOOR}, synced) stands in for the bed's. Kingdoms' half-strength nights, banked nights and lifestyle count are
 * left out: Vanilla+ has nothing they feed.
 */
public final class LieDown {
	/** How near (blocks) a fire must be. */
	static final int FIRE_RANGE = 6;
	/** How long (ticks) between looks for a fire while lying there. */
	static final int FIRE_LOOK = 20;
	/** Waking groggy: this long (ticks), this slow. */
	static final int GROGGY_TICKS = 20 * 60;
	static final double GROGGY_SLOW = -0.15;
	/** Monsters this near (blocks across, up and down) keep you from sleeping, as in a bed. */
	static final double MONSTER_RANGE = 8.0, MONSTER_HEIGHT = 5.0;
	/** Added to {@link #FLOOR}'s way while one lies there awake, resting. */
	static final int RESTING = 4;

	/**
	 * The way a player lies on the floor (a horizontal direction's 2D value, plus {@link #RESTING} while awake): there while
	 * they lie there. Synced to all.
	 */
	public static final AttachmentType<Integer> FLOOR = AttachmentRegistry.create(JaymosKitchen.id("floor_lie"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.all()));

	public static Holder<MobEffect> GROGGY;

	/** Player → {last tick looked, whether a fire was near}. */
	private static final Map<UUID, long[]> FIRE = new HashMap<>();

	/** Client to server: lie down here (the Lie down gesture). */
	public record Lie() implements CustomPacketPayload {
		public static final Type<Lie> TYPE = new Type<>(JaymosKitchen.id("floor_lie_down"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Lie> CODEC = StreamCodec.unit(new Lie());

		@Override
		public Type<Lie> type() {
			return TYPE;
		}
	}

	private LieDown() {
	}

	static void init() {
		GROGGY = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, JaymosKitchen.id("groggy"), new Groggy()
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKitchen.id("groggy"), GROGGY_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		PayloadTypeRegistry.serverboundPlay().register(Lie.TYPE, Lie.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Lie.TYPE, (payload, context) -> lieDown(context.player()));
		EntitySleepEvents.STOP_SLEEPING.register(LieDown::getUp);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer joiner && entity instanceof ServerPlayer sleeper
				&& onFloor(sleeper) && SharedBeds.useFloor(joiner, sleeper)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(LieDown::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> FIRE.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> FIRE.clear());
	}

	private static final class Groggy extends MobEffect {
		Groggy() {
			super(MobEffectCategory.HARMFUL, 0x8A8F9C);
		}
	}

	// ---- who lies there ------------------------------------------------------------------------------------------------

	/** {@code e} lies asleep (or resting) on the floor. Either side. */
	public static boolean onFloor(LivingEntity e) {
		return e.isSleeping() && e.hasAttached(FLOOR);
	}

	/** {@code e} lies on the floor awake, resting. Either side. */
	public static boolean resting(LivingEntity e) {
		Integer way = e.getAttached(FLOOR);
		return way != null && way >= RESTING && e.isSleeping();
	}

	/** The way {@code e} lies on the floor, or null if they don't. */
	public static @Nullable Direction way(LivingEntity e) {
		Integer way = e.getAttached(FLOOR);
		return way == null ? null : Direction.from2DDataValue(way % RESTING);
	}

	/** Whether {@code player} counts toward skipping the night: anyone in a bed; on the floor, only asleep by a fire. */
	public static boolean counts(Player player) {
		return !player.hasAttached(FLOOR) || !resting(player) && fireNear(player);
	}

	/** Whether a night on the floor here is a good one: there's a fire near (server side; true on the client). */
	public static boolean fireNear(Player player) {
		if (player.level().isClientSide()) {
			return true;
		}
		long now = player.level().getGameTime();
		long[] seen = FIRE.get(player.getUUID());
		if (seen == null || now - seen[0] >= FIRE_LOOK || now < seen[0]) {
			seen = new long[] {now, fire(player.level(), player.blockPosition()) ? 1L : 0L};
			FIRE.put(player.getUUID(), seen);
		}
		return seen[1] == 1L;
	}

	/** A lit campfire, fire, or a burning hearth within {@link #FIRE_RANGE} blocks of {@code pos}. */
	public static boolean fire(Level level, BlockPos pos) {
		int r = FIRE_RANGE;
		for (BlockPos at : BlockPos.betweenClosed(pos.offset(-r, -r, -r), pos.offset(r, r, r))) {
			if (at.distSqr(pos) <= r * r && burning(level.getBlockState(at))) {
				return true;
			}
		}
		return false;
	}

	private static boolean burning(BlockState state) {
		if (state.isAir()) {
			return false;
		}
		if (state.is(BlockTags.FIRE) || CampfireBlock.isLitCampfire(state)) {
			return true;
		}
		return state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT)
			&& BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("hearth");
	}

	// ---- lying down ----------------------------------------------------------------------------------------------------

	/** Where {@code player} can lie: on a solid block, room above, not in water or on a ladder. Null if they can't. */
	static @Nullable BlockPos ground(ServerPlayer player) {
		if (!player.onGround() || player.isInWater() || player.onClimbable() || player.isPassenger() || player.isFallFlying()) {
			return null;
		}
		ServerLevel level = player.level();
		BlockPos at = player.blockPosition();
		BlockPos under = at.below();
		if (!level.getBlockState(under).isFaceSturdy(level, under, Direction.UP) || !level.getBlockState(at).getCollisionShape(level, at).isEmpty()
			|| !level.getBlockState(at.above()).getCollisionShape(level, at.above()).isEmpty() || !level.getFluidState(at).isEmpty()) {
			return null;
		}
		return at;
	}

	/** The Lie down gesture: asleep on the floor at night, resting by day. */
	static void lieDown(ServerPlayer player) {
		if (player.isSleeping() || !player.isAlive() || player.isSpectator()) {
			return;
		}
		if (com.jaymoskitchen.snow.SnowHooks.lieInSnow(player)) {
			return;
		}
		BlockPos at = ground(player);
		if (at == null) {
			player.sendOverlayMessage(Component.translatable("floor.jaymoskitchen.cant"));
			return;
		}
		lie(player, at, player.getDirection());
	}

	static boolean monstersNear(ServerPlayer player, BlockPos pos) {
		if (player.isCreative()) {
			return false;
		}
		ServerLevel level = player.level();
		Vec3 c = Vec3.atBottomCenterOf(pos);
		return !level.getEntitiesOfClass(Monster.class, new AABB(c.x - MONSTER_RANGE, c.y - MONSTER_HEIGHT, c.z - MONSTER_RANGE,
			c.x + MONSTER_RANGE, c.y + MONSTER_HEIGHT, c.z + MONSTER_RANGE), m -> m.isPreventingPlayerRest(level, player)).isEmpty();
	}

	/** {@code player} lies down at {@code at} facing {@code way}: asleep at night (no monsters near), at rest by day. True if they lay down. */
	static boolean lie(ServerPlayer player, BlockPos at, Direction way) {
		ServerLevel level = player.level();
		boolean night = level.isDarkOutside();
		if (night && monstersNear(player, at)) {
			player.sendOverlayMessage(Player.BedSleepingProblem.NOT_SAFE.message());
			return false;
		}
		player.setAttached(FLOOR, way.get2DDataValue() + (night ? 0 : RESTING));
		if (player.isPassenger()) {
			player.stopRiding();
		}
		player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		player.setPose(Pose.SLEEPING);
		player.setSleepingPos(at);
		player.setDeltaMovement(Vec3.ZERO);
		player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
		((PlayerSleepAccessor) player).jaymoskitchen$setSleepCounter(0);
		EntitySleepEvents.START_SLEEPING.invoker().onStartSleeping(player, at);
		level.updateSleepingPlayerList();
		if (night) {
			fellAsleep(player, at);
		} else {
			player.sendOverlayMessage(Component.translatable("floor.jaymoskitchen.rest"));
		}
		return true;
	}

	/** Asleep on the floor now: by a fire, the phantoms are put off as by a bed. */
	private static void fellAsleep(ServerPlayer player, BlockPos at) {
		boolean warm = fire(player.level(), at);
		if (warm) {
			player.resetStat(Stats.CUSTOM.get(Stats.TIME_SINCE_REST));
		}
		player.sendOverlayMessage(Component.translatable(warm ? "floor.jaymoskitchen.fire" : "floor.jaymoskitchen.cold"));
	}

	/** Someone got up: off the floor, and a night away from a fire leaves them groggy. */
	private static void getUp(LivingEntity entity, BlockPos pos) {
		if (!(entity instanceof ServerPlayer player) || !player.hasAttached(FLOOR)) {
			return;
		}
		ServerLevel level = player.level();
		boolean night = player.isSleepingLongEnough() && !resting(player) && !level.isDarkOutside();
		boolean warm = fireNear(player);
		player.removeAttached(FLOOR);
		FIRE.remove(player.getUUID());
		if (night && !warm) {
			player.addEffect(new MobEffectInstance(GROGGY, GROGGY_TICKS, 0));
			player.sendOverlayMessage(Component.translatable("floor.jaymoskitchen.groggy"));
		}
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!Loaded.under(p)) {
				continue;
			}
			if (!onFloor(p)) {
				continue;
			}
			ServerLevel level = p.level();
			if (p.isShiftKeyDown() || !p.isAlive()) {
				p.stopSleepInBed(false, true);
			} else if (resting(p) && level.isDarkOutside() && level.getGameTime() % 20L == 0L) {
				// night has fallen on one resting there: they drop off, if no monster is near
				BlockPos at = p.getSleepingPos().orElse(p.blockPosition());
				if (!monstersNear(p, at)) {
					p.setAttached(FLOOR, p.getAttachedOrElse(FLOOR, 0) % RESTING);
					((PlayerSleepAccessor) p).jaymoskitchen$setSleepCounter(0);
					level.updateSleepingPlayerList();
					fellAsleep(p, at);
				}
			}
		}
	}
}
