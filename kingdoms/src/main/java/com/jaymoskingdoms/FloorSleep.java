package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.sleep.PlayerSleepAccessor;
import com.mojang.serialization.Codec;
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
import net.fabricmc.loader.api.FabricLoader;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-09): "there should also be a gesture to lay and sleep on the floor. no benefits for a nights sleep unless
 * near a fire." Lie down (the ] wheel's Gestures, Jaymo's Powers) on any solid block with room above, not in water or on a
 * ladder:
 * <ul>
 * <li>at night you sleep there on your side, if no monster is near (as a bed); by day you only lie down to rest
 * ({@link BedRest}). Sneak or Leave Bed to get up. No spawn point is set.</li>
 * <li>near a fire (a lit campfire, fire, or a burning hearth within {@link #FIRE_RANGE} blocks) you count toward the night
 * running by ({@link Timelapse}) and the night gives everything a bed's does at half strength ({@link #strength}): healing
 * halved, what a bed night clears outright cleared every second such night ({@link #clears}), stamina and class pools in
 * full; lifestyle counts it as a stable floor ({@link Lifestyle}). Your own home's rewards need a bed.</li>
 * <li>away from a fire you don't count, a night gives nothing of a sleep's good, and you wake {@link #GROGGY} (slow for a
 * minute).</li>
 * <li>what comes of sleeping that isn't a reward (dreams, nightmares, a bite remembered) comes as in a bed.</li>
 * <li>right-click someone lying there to lie down beside them: they're asked, as with a shared bed ({@link SharedBeds}).</li>
 * </ul>
 * The sleeping is vanilla's own, without the bed: {@code mixin.sleep.FloorSleepMixin} keeps it from looking for one, and the
 * way you lie ({@link #FLOOR}, synced) stands in for the bed's.
 */
public final class FloorSleep {
	/** How near (blocks) a fire must be. */
	static final int FIRE_RANGE = 6;
	/** A night's strength by a fire, and away from one. */
	static final float BY_FIRE = 0.5F, AWAY = 0.0F;
	/** How long (ticks) a floor night's strength is still known after waking, for what is counted just after. */
	static final int WAKE_MEMORY = 200;
	/** How long (ticks) between looks for a fire while asleep. */
	static final int FIRE_LOOK = 20;
	/** The time of day (ticks) from which the clock no longer says day ({@link #morning}). */
	static final long DAY_ENDS = 12000L;
	/** Waking groggy: this long (ticks), this slow. */
	static final int GROGGY_TICKS = 20 * 60;
	static final double GROGGY_SLOW = -0.15;

	/** The way a player lies on the floor (a horizontal direction's 2D value): there while they lie there. Synced to all. */
	public static final AttachmentType<Integer> FLOOR = AttachmentRegistry.create(JaymosKingdoms.id("floor_sleep"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT.cast(), AttachmentSyncPredicate.all()));
	/** Floor nights by a fire banked toward the next that clears what a bed night clears (0 or 1). Saved. */
	static final AttachmentType<Integer> BANKED = AttachmentRegistry.create(JaymosKingdoms.id("floor_nights_banked"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	public static Holder<MobEffect> GROGGY;

	/** A night just ended on the floor: its strength, and the tick they woke. */
	private record Woke(float strength, boolean clears, long tick) {
	}

	private static final Map<UUID, Woke> WOKE = new HashMap<>();
	/** Player → {last tick looked, whether a fire was near}. */
	private static final Map<UUID, long[]> FIRE = new HashMap<>();
	/** Players whose banked night is to move on next tick (after every wake hook has read it). */
	private static final Map<UUID, Boolean> BANK_NEXT = new HashMap<>();

	/** Client to server: lie down here (the Lie down gesture). */
	public record LieDown() implements CustomPacketPayload {
		public static final Type<LieDown> TYPE = new Type<>(JaymosKingdoms.id("floor_lie_down"));
		public static final StreamCodec<RegistryFriendlyByteBuf, LieDown> CODEC = StreamCodec.unit(new LieDown());

		@Override
		public Type<LieDown> type() {
			return TYPE;
		}
	}

	private FloorSleep() {
	}

	static void register() {
		GROGGY = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT, JaymosKingdoms.id("groggy"), new Groggy()
			.addAttributeModifier(Attributes.MOVEMENT_SPEED, JaymosKingdoms.id("groggy"), GROGGY_SLOW, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		PayloadTypeRegistry.serverboundPlay().register(LieDown.TYPE, LieDown.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(LieDown.TYPE, (payload, context) -> lieDown(context.player()));
		EntitySleepEvents.STOP_SLEEPING.register(FloorSleep::getUp);
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer joiner && entity instanceof ServerPlayer sleeper
				&& sleeper.isSleeping() && sleeper.hasAttached(FLOOR) && SharedBeds.useFloor(joiner, sleeper)) {
				return InteractionResult.SUCCESS;
			}
			return InteractionResult.PASS;
		});
		ServerTickEvents.END_SERVER_TICK.register(FloorSleep::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			WOKE.remove(id);
			FIRE.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WOKE.clear();
			FIRE.clear();
			BANK_NEXT.clear();
		});
		// (Jaymo's Powers reads a night's strength from here: its healing, stamina, refills and cures)
		var share = FabricLoader.getInstance().getObjectShare();
		share.put("jaymoskingdoms:night_strength", (java.util.function.ToDoubleFunction<Player>) FloorSleep::strength);
		share.put("jaymoskingdoms:night_clears", (java.util.function.Predicate<Player>) FloorSleep::clears);
	}

	private static final class Groggy extends MobEffect {
		Groggy() {
			super(MobEffectCategory.HARMFUL, 0x8A8F9C);
		}
	}

	// ---- what a night is worth -----------------------------------------------------------------------------------------

	/** {@code e} lies asleep (or resting) on the floor. Either side. */
	public static boolean onFloor(LivingEntity e) {
		return e.isSleeping() && e.hasAttached(FLOOR);
	}

	/**
	 * What the night {@code player} is sleeping (or just woke from) is worth: 1 in a bed, {@link #BY_FIRE} on the floor by a
	 * fire, {@link #AWAY} on the floor away from one. Server side; 1 on the client.
	 */
	public static float strength(Player player) {
		if (player.level().isClientSide()) {
			return 1.0F;
		}
		if (onFloor(player)) {
			return fireNear(player) ? BY_FIRE : AWAY;
		}
		Woke w = WOKE.get(player.getUUID());
		return w != null && player.level().getGameTime() - w.tick <= WAKE_MEMORY ? w.strength : 1.0F;
	}

	/**
	 * Whether this night clears what a bed night clears outright (a beating, a toll, a cure): any bed night; a floor night
	 * by a fire every second time (Andy: "two floor nights by a fire do what one bed night does"); never away from a fire.
	 */
	public static boolean clears(Player player) {
		if (player.level().isClientSide()) {
			return true;
		}
		if (onFloor(player)) {
			return fireNear(player) && player.getAttachedOrElse(BANKED, 0) >= 1;
		}
		Woke w = WOKE.get(player.getUUID());
		return w == null || player.level().getGameTime() - w.tick > WAKE_MEMORY || w.clears;
	}

	/** Whether {@code player} lies (or just lay) on the floor rather than in a bed. */
	public static boolean floorNight(Player player) {
		if (onFloor(player)) {
			return true;
		}
		Woke w = WOKE.get(player.getUUID());
		return w != null && player.level().getGameTime() - w.tick <= WAKE_MEMORY;
	}

	/** Whether {@code player} counts toward the night running by: anyone in a bed, on the floor only by a fire. */
	public static boolean counts(Player player) {
		return !onFloor(player) || fireNear(player);
	}

	private static boolean fireNear(Player player) {
		long now = player.level().getGameTime();
		long[] seen = FIRE.get(player.getUUID());
		if (seen == null || now - seen[0] >= FIRE_LOOK || now < seen[0]) {
			seen = new long[] {now, fire(player.level(), player.blockPosition()) || HeritagePhysiology.naturalRest(player) ? 1L : 0L};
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
		if (SnowBridge.lieInSnow(player)) {
			return;
		}
		BlockPos at = ground(player);
		if (at == null) {
			player.sendOverlayMessage(Component.translatable("floor.jaymoskingdoms.cant"));
			return;
		}
		lie(player, at, player.getDirection());
	}

	/** {@code player} lies down at {@code at} facing {@code way}: asleep at night (no monsters near), at rest by day. True if they lay down. */
	static boolean lie(ServerPlayer player, BlockPos at, Direction way) {
		ServerLevel level = player.level();
		boolean night = level.isDarkOutside();
		if (night && BedRest.monstersNear(player, at)) {
			player.sendOverlayMessage(Player.BedSleepingProblem.NOT_SAFE.message());
			return false;
		}
		player.setAttached(FLOOR, way.get2DDataValue());
		if (!night) {
			BedRest.restOn(player);
		}
		if (player.isPassenger()) {
			player.stopRiding();
		}
		player.setPos(at.getX() + 0.5, at.getY(), at.getZ() + 0.5);
		player.setPose(Pose.SLEEPING);
		player.setSleepingPos(at);
		player.setDeltaMovement(Vec3.ZERO);
		player.connection.teleport(player.getX(), player.getY(), player.getZ(), player.getYRot(), player.getXRot());
		((PlayerSleepAccessor) player).jaymoskingdoms$setSleepCounter(0);
		EntitySleepEvents.START_SLEEPING.invoker().onStartSleeping(player, at);
		level.updateSleepingPlayerList();
		if (night) {
			boolean warm = fire(level, at) || HeritagePhysiology.naturalRest(player);
			player.sendOverlayMessage(Component.translatable(warm ? "floor.jaymoskingdoms.fire" : "floor.jaymoskingdoms.cold"));
		}
		return true;
	}

	/**
	 * Whether waking now is waking to the day: it's light out, or the clock says day. When a night's sleep wakes everyone the
	 * clock has moved on to morning, but the level still reads as dark until later that tick; at first light it's the other way
	 * round, light with the clock still on the old day.
	 */
	static boolean morning(ServerLevel level) {
		return !level.isDarkOutside() || Royals.timeOfDay(level) < DAY_ENDS;
	}

	/** Someone got up: off the floor, and a night away from a fire leaves them groggy. */
	private static void getUp(LivingEntity entity, BlockPos pos) {
		if (!(entity instanceof ServerPlayer player) || !player.hasAttached(FLOOR)) {
			return;
		}
		ServerLevel level = player.level();
		boolean night = player.isSleepingLongEnough() && !BedRest.resting(player) && morning(level);
		float strength = fireNear(player) ? BY_FIRE : AWAY;
		boolean clears = strength > 0.0F && player.getAttachedOrElse(BANKED, 0) >= 1;
		WOKE.put(player.getUUID(), new Woke(strength, clears, level.getGameTime()));
		player.removeAttached(FLOOR);
		FIRE.remove(player.getUUID());
		if (night) {
			if (strength > 0.0F) {
				BANK_NEXT.put(player.getUUID(), clears);
			} else {
				player.addEffect(new MobEffectInstance(GROGGY, GROGGY_TICKS, 0));
				player.sendOverlayMessage(Component.translatable("floor.jaymoskingdoms.groggy"));
			}
		}
	}

	private static void tick(MinecraftServer server) {
		if (!BANK_NEXT.isEmpty()) {
			for (Map.Entry<UUID, Boolean> e : BANK_NEXT.entrySet()) {
				ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
				if (p != null) {
					// (the second night by a fire cleared what a bed night clears: the count starts again)
					p.setAttached(BANKED, e.getValue() ? 0 : 1);
				}
			}
			BANK_NEXT.clear();
		}
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			if (!onFloor(p)) {
				continue;
			}
			ServerLevel level = p.level();
			// (no bed to say the night is over: the morning, or a sneak, gets you up)
			if (p.isShiftKeyDown() || !BedRest.resting(p) && !level.isDarkOutside() || !p.isAlive()) {
				p.stopSleepInBed(false, true);
			}
		}
		WOKE.values().removeIf(w -> server.overworld().getGameTime() - w.tick > WAKE_MEMORY * 4L);
	}

	/** Whether {@code pos} holds a bed: a night slept there is a bed's, not the floor's. */
	public static boolean bedAt(Level level, BlockPos pos) {
		return level.getBlockState(pos).getBlock() instanceof AbstractBedBlock;
	}
}
