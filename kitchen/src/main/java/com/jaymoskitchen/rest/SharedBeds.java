package com.jaymoskitchen.rest;

import com.jaymoskitchen.JaymosKitchen;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Two players in one bed, brought over from Jaymo's Kingdoms for Vanilla+ (Andy's pick u1: "cuddling for two players". Kingdoms'
 * take on Cuddle Together, which is MIT: its numbers borrowed, notice in licenses/cuddle-together-MIT.txt).
 * <ul>
 * <li>Using a bed another player sleeps in lies you down beside them, if they let you: the sleeper gets "Let them in" and
 * "Not tonight" over Leave Bed ({@link Ask}, {@link Answer}). One they've said yes to before ({@link #YES}) climbs in without
 * asking. A third doesn't fit. The same goes for one lying on the floor by a fire ({@link LieDown}): right-click them.</li>
 * <li>The two lie together ({@link PairSync}, sent to everyone who sees either: {@code client.rest.CuddleClient}), the bed
 * stays taken while either still sleeps, and on waking they stand up apart, not in each other ({@link #APART}).</li>
 * <li>A night shared (begun in the dark, ended in the light) gives both Regeneration I for a minute (half that on the floor),
 * and two in a bed cool at half the rate ({@link #huddled}, Kitchen's body heat).</li>
 * </ul>
 * Kingdoms' MCA spouses (coming to bed, hearts, the marriage and lifestyle counts) and Emberborn heat are left out: Vanilla+
 * has neither.
 */
public final class SharedBeds {
	/** How near (blocks) one lying on the floor must be to be joined. */
	static final double FLOOR_REACH = 3.0;
	/** Ticks a sleeper has to answer someone asking to lie down beside them. */
	static final int ASK_TICKS = 20 * 20;
	/** Two standing up from one bed this near each other (blocks) within this many ticks are stood apart. */
	static final double APART = 0.7;
	static final int APART_TICKS = 100;
	/** The morning lift: Regeneration I for this many ticks (half on the floor). */
	static final int LIFT_TICKS = 20 * 60;

	/** Two in one bed: the head of the bed, who lay down first and who joined them, and whether it began at night. */
	record Pair(GlobalPos bed, UUID first, UUID second, boolean night) {
	}

	/** Someone asking a sleeper to let them in: the sleeper, the bed's head, the tick it runs out. */
	private record Asking(UUID sleeper, GlobalPos bed, long until) {
	}

	/** Where someone last stood up from a bed, and when. */
	private record Stood(UUID who, Vec3 at, long tick) {
	}

	/** Server to client: {@code first} and {@code second} (entity ids) lie together in the bed whose head is {@code bed} ({@code on}), or no longer. */
	public record PairSync(int first, int second, BlockPos bed, boolean on) implements CustomPacketPayload {
		public static final Type<PairSync> TYPE = new Type<>(JaymosKitchen.id("shared_bed"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PairSync> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.first);
				buf.writeVarInt(p.second);
				buf.writeBlockPos(p.bed);
				buf.writeBoolean(p.on);
			},
			buf -> new PairSync(buf.readVarInt(), buf.readVarInt(), buf.readBlockPos(), buf.readBoolean()));

		@Override
		public Type<PairSync> type() {
			return TYPE;
		}
	}

	/** Server to the sleeper: {@code asker} (entity id, called {@code name}) asks to lie down beside you ({@code open}), or no longer. */
	public record Ask(int asker, String name, boolean open) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKitchen.id("shared_bed_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.asker);
				buf.writeUtf(p.name, 128);
				buf.writeBoolean(p.open);
			},
			buf -> new Ask(buf.readVarInt(), buf.readUtf(128), buf.readBoolean()));

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** The sleeper to the server: let {@code asker} in, or not. */
	public record Answer(int asker, boolean yes) implements CustomPacketPayload {
		public static final Type<Answer> TYPE = new Type<>(JaymosKitchen.id("shared_bed_answer"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.asker);
				buf.writeBoolean(p.yes);
			},
			buf -> new Answer(buf.readVarInt(), buf.readBoolean()));

		@Override
		public Type<Answer> type() {
			return TYPE;
		}
	}

	/** Those a player has let into their bed: they climb in without asking from then on. Saved. */
	static final AttachmentType<List<UUID>> YES = AttachmentRegistry.create(JaymosKitchen.id("shared_bed_yes"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()).copyOnDeath());

	/** Each of the two in a bed → their pair. */
	private static final Map<UUID, Pair> PAIRS = new HashMap<>();
	/** Asker → their ask. */
	private static final Map<UUID, Asking> ASKS = new HashMap<>();
	/** A bed → who last stood up from it. */
	private static final Map<GlobalPos, Stood> STOOD = new HashMap<>();

	private SharedBeds() {
	}

	static void init() {
		PayloadTypeRegistry.clientboundPlay().register(PairSync.TYPE, PairSync.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Answer.TYPE, Answer.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Answer.TYPE, (payload, context) -> answer(context.player(), payload.asker(), payload.yes()));
		EntitySleepEvents.STOP_SLEEPING.register(SharedBeds::getUp);
		EntitySleepEvents.SET_BED_OCCUPATION_STATE.register((entity, pos, state, occupied) ->
			// (the bed stays taken while the other still sleeps in it)
			!occupied && !entity.level().isClientSide() && someoneElseIn(entity.level(), pos, entity));
		EntitySleepEvents.MODIFY_WAKE_UP_POSITION.register(SharedBeds::standApart);
		EntityTrackingEvents.START_TRACKING.register((entity, player) -> {
			Pair p = PAIRS.get(entity.getUUID());
			if (p != null) {
				sync(player, p, true);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(SharedBeds::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			ASKS.remove(id);
			Pair p = PAIRS.get(id);
			if (p != null) {
				end(server, p, false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PAIRS.clear();
			ASKS.clear();
			STOOD.clear();
		});
		com.jaymoskitchen.climate.BodyHeat.addHuddled(SharedBeds::huddled);
	}

	// ---- who may lie down with whom ----------------------------------------------------------------------------------

	/** {@code sleeper} has let {@code joiner} into their bed before. */
	static boolean saidYes(Player sleeper, Entity joiner) {
		List<UUID> yes = sleeper.getAttached(YES);
		return yes != null && yes.contains(joiner.getUUID());
	}

	/** {@code player} lies in a bed with someone now (server side). Kitchen's body heat: two in a bed keep each other warm. */
	public static boolean huddled(Player player) {
		return !player.level().isClientSide() && PAIRS.containsKey(player.getUUID());
	}

	// ---- climbing in ---------------------------------------------------------------------------------------------------

	/**
	 * {@code joiner} used the bed whose head is at {@code head}, taken: the player sleeping there lets them in, or is asked to.
	 * True if that's handled here; false leaves it to vanilla (a villager is turned out, as ever).
	 */
	public static boolean useTaken(ServerLevel level, BlockPos head, BlockState state, AbstractBedBlock bed, ServerPlayer joiner) {
		if (joiner.isSleeping() || !joiner.isAlive()) {
			return false;
		}
		List<LivingEntity> in = sleepersIn(level, head, null);
		if (in.isEmpty()) {
			return false;
		}
		if (in.size() >= 2) {
			joiner.sendOverlayMessage(Component.translatable("bed.jaymoskitchen.shared.full"));
			return true;
		}
		if (in.get(0) instanceof ServerPlayer sp) {
			if (saidYes(sp, joiner)) {
				join(level, head, state, bed, joiner, sp);
			} else {
				ask(level, head, joiner, sp);
			}
			return true;
		}
		return false;
	}

	/**
	 * {@code joiner} right-clicked {@code sleeper} lying on the floor ({@link LieDown}): by a fire, they lie down beside them,
	 * asked first as for a bed. True if that's handled here.
	 */
	static boolean useFloor(ServerPlayer joiner, ServerPlayer sleeper) {
		if (joiner.isSleeping() || !joiner.isAlive() || PAIRS.containsKey(sleeper.getUUID())) {
			return false;
		}
		ServerLevel level = sleeper.level();
		BlockPos at = sleeper.getSleepingPos().orElse(null);
		if (at == null || joiner.distanceToSqr(sleeper) > FLOOR_REACH * FLOOR_REACH) {
			return false;
		}
		if (!LieDown.fire(level, at)) {
			joiner.sendOverlayMessage(Component.translatable("floor.jaymoskitchen.pair_cold"));
			return true;
		}
		if (saidYes(sleeper, joiner)) {
			joinFloor(level, at, joiner, sleeper);
		} else {
			ask(level, at, joiner, sleeper);
		}
		return true;
	}

	private static void joinFloor(ServerLevel level, BlockPos at, ServerPlayer joiner, ServerPlayer sleeper) {
		Direction way = LieDown.way(sleeper);
		if (way != null && LieDown.lie(joiner, at, way) && sleeper.isSleeping()) {
			form(level, at, sleeper, joiner);
		}
	}

	/** {@code joiner} lies down beside {@code sleeper}, vanilla's checks first (reach, room, monsters, the time). */
	private static void join(ServerLevel level, BlockPos head, BlockState state, AbstractBedBlock bed, ServerPlayer joiner, LivingEntity sleeper) {
		joiner.startSleepInBed(bed, state, bed.getBedRule(level, head), head).ifLeft(problem -> {
			if (problem.message() != null) {
				joiner.sendOverlayMessage(problem.message());
			}
		});
		if (joiner.isSleeping() && sleeper.isSleeping()) {
			form(level, head, sleeper, joiner);
		}
	}

	private static void ask(ServerLevel level, BlockPos head, ServerPlayer joiner, ServerPlayer sleeper) {
		GlobalPos bed = GlobalPos.of(level.dimension(), head);
		Asking had = ASKS.get(joiner.getUUID());
		if (had != null && had.sleeper.equals(sleeper.getUUID()) && had.until > level.getGameTime()) {
			joiner.sendOverlayMessage(Component.translatable("bed.jaymoskitchen.shared.waiting", sleeper.getDisplayName()));
			return;
		}
		ASKS.put(joiner.getUUID(), new Asking(sleeper.getUUID(), bed, level.getGameTime() + ASK_TICKS));
		joiner.sendOverlayMessage(Component.translatable("bed.jaymoskitchen.shared.asked", sleeper.getDisplayName()));
		if (ServerPlayNetworking.canSend(sleeper, Ask.TYPE)) {
			ServerPlayNetworking.send(sleeper, new Ask(joiner.getId(), joiner.getDisplayName().getString(), true));
		}
		sleeper.sendOverlayMessage(Component.translatable("bed.jaymoskitchen.shared.asks", joiner.getDisplayName()));
	}

	/** The sleeper's answer to whoever asked. */
	private static void answer(ServerPlayer sleeper, int askerId, boolean yes) {
		if (!(sleeper.level().getEntity(askerId) instanceof ServerPlayer joiner)) {
			return;
		}
		Asking a = ASKS.remove(joiner.getUUID());
		ServerLevel level = sleeper.level();
		if (a == null || !a.sleeper.equals(sleeper.getUUID()) || a.until < level.getGameTime()) {
			return;
		}
		if (!yes) {
			joiner.sendOverlayMessage(Component.translatable("bed.jaymoskitchen.shared.no", sleeper.getDisplayName()));
			return;
		}
		BlockPos head = a.bed.pos();
		BlockState state = level.getBlockState(head);
		if (!sleeper.isSleeping() || !head.equals(sleeper.getSleepingPos().orElse(null)) || joiner.level() != level || sleepersIn(level, head, null).size() >= 2) {
			return;
		}
		boolean floor = LieDown.onFloor(sleeper);
		if (!floor && !(state.getBlock() instanceof AbstractBedBlock)) {
			return;
		}
		List<UUID> said = new ArrayList<>(sleeper.getAttachedOrElse(YES, List.of()));
		if (!said.contains(joiner.getUUID())) {
			said.add(joiner.getUUID());
			sleeper.setAttached(YES, said);
		}
		if (floor) {
			if (joiner.distanceToSqr(sleeper) <= FLOOR_REACH * FLOOR_REACH) {
				joinFloor(level, head, joiner, sleeper);
			}
		} else {
			join(level, head, state, (AbstractBedBlock) state.getBlock(), joiner, sleeper);
		}
	}

	// ---- the pair ------------------------------------------------------------------------------------------------------

	private static void form(ServerLevel level, BlockPos head, LivingEntity first, LivingEntity second) {
		Pair p = new Pair(GlobalPos.of(level.dimension(), head), first.getUUID(), second.getUUID(), level.isDarkOutside());
		PAIRS.put(first.getUUID(), p);
		PAIRS.put(second.getUUID(), p);
		syncAll(level, p, true);
	}

	/** Someone got up: the pair they were in ends, and a night shared to the morning is rewarded. */
	private static void getUp(LivingEntity entity, BlockPos head) {
		if (entity.level() instanceof ServerLevel level) {
			Pair p = PAIRS.get(entity.getUUID());
			if (p != null) {
				end(level.getServer(), p, p.night && !level.isDarkOutside());
			}
		}
	}

	private static void end(MinecraftServer server, Pair p, boolean morning) {
		PAIRS.remove(p.first);
		PAIRS.remove(p.second);
		ServerLevel level = server.getLevel(p.bed.dimension());
		if (level == null) {
			return;
		}
		syncAll(level, p, false);
		if (!morning) {
			return;
		}
		for (UUID id : new UUID[] {p.first, p.second}) {
			if (level.getEntity(id) instanceof ServerPlayer player) {
				// (on the floor, by a fire, at half strength)
				int ticks = player.hasAttached(LieDown.FLOOR) ? LIFT_TICKS / 2 : LIFT_TICKS;
				player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, ticks, 0));
			}
		}
	}

	private static void syncAll(ServerLevel level, Pair p, boolean on) {
		java.util.Set<ServerPlayer> to = new java.util.HashSet<>();
		for (UUID id : new UUID[] {p.first, p.second}) {
			Entity e = level.getEntity(id);
			if (e != null) {
				to.addAll(PlayerLookup.tracking(e));
				if (e instanceof ServerPlayer sp) {
					to.add(sp);
				}
			}
		}
		for (ServerPlayer player : to) {
			sync(player, p, on);
		}
	}

	private static void sync(ServerPlayer player, Pair p, boolean on) {
		ServerLevel level = player.level();
		if (level.dimension() != p.bed.dimension() || !ServerPlayNetworking.canSend(player, PairSync.TYPE)) {
			return;
		}
		Entity a = level.getEntity(p.first), b = level.getEntity(p.second);
		if (a != null && b != null) {
			ServerPlayNetworking.send(player, new PairSync(a.getId(), b.getId(), p.bed.pos(), on));
		}
	}

	// ---- the bed -------------------------------------------------------------------------------------------------------

	/** Those asleep in the bed whose head is at {@code head}, but for {@code but}. */
	private static List<LivingEntity> sleepersIn(net.minecraft.world.level.Level level, BlockPos head, @Nullable Entity but) {
		return level.getEntitiesOfClass(LivingEntity.class, new AABB(head).inflate(1.0),
			e -> e != but && e.isSleeping() && head.equals(e.getSleepingPos().orElse(null)));
	}

	private static boolean someoneElseIn(net.minecraft.world.level.Level level, BlockPos head, LivingEntity entity) {
		return !sleepersIn(level, head, entity).isEmpty();
	}

	/** Getting up from a bed the other just got up from: stand up on its other side, not in them. */
	private static Vec3 standApart(LivingEntity entity, BlockPos head, BlockState state, Vec3 wake) {
		if (wake == null || !(entity.level() instanceof ServerLevel level)) {
			return wake;
		}
		GlobalPos key = GlobalPos.of(level.dimension(), head);
		long now = level.getGameTime();
		Stood last = STOOD.get(key);
		Vec3 at = wake;
		if (last != null && !last.who.equals(entity.getUUID()) && now - last.tick <= APART_TICKS && last.at.distanceTo(wake) < APART
			&& state.hasProperty(HorizontalDirectionalBlock.FACING)) {
			Vec3 other = AbstractBedBlock.findStandUpPosition(entity.getType(), level, head, state.getValue(HorizontalDirectionalBlock.FACING),
				entity.getYRot() + 180.0F).orElse(null);
			if (other != null && other.distanceTo(last.at) >= APART) {
				at = other;
			}
		}
		STOOD.put(key, new Stood(entity.getUUID(), at, now));
		return at;
	}

	// ---- each tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		if (now % 10L != 0L) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Asking>> it = ASKS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Asking> e = it.next();
			ServerLevel level = server.getLevel(e.getValue().bed.dimension());
			if (level == null || e.getValue().until < level.getGameTime()) {
				it.remove();
				ServerPlayer sleeper = server.getPlayerList().getPlayer(e.getValue().sleeper);
				ServerPlayer joiner = server.getPlayerList().getPlayer(e.getKey());
				if (sleeper != null && joiner != null && ServerPlayNetworking.canSend(sleeper, Ask.TYPE)) {
					ServerPlayNetworking.send(sleeper, new Ask(joiner.getId(), "", false));
				}
			}
		}
		// (a pair whose bed went, or who were moved apart, is over: no morning for them)
		List<Pair> over = new ArrayList<>();
		for (Pair p : PAIRS.values()) {
			ServerLevel level = server.getLevel(p.bed.dimension());
			if (level == null || !inBed(level, p.first, p.bed.pos()) || !inBed(level, p.second, p.bed.pos())) {
				over.add(p);
			}
		}
		for (Pair p : over) {
			if (PAIRS.get(p.first) == p) {
				end(server, p, false);
			}
		}
		STOOD.values().removeIf(s -> now - s.tick > APART_TICKS * 4L);
	}

	private static boolean inBed(ServerLevel level, UUID id, BlockPos head) {
		return level.getEntity(id) instanceof LivingEntity e && e.isAlive() && e.isSleeping() && head.equals(e.getSleepingPos().orElse(null));
	}
}
