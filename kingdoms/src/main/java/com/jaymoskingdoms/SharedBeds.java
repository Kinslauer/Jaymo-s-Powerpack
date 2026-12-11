package com.jaymoskingdoms;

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
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Cuddle Together picks (2026-12-09; the mod is MIT, its numbers borrowed, notice in licenses/cuddle-together-MIT.txt): two
 * in one bed.
 * <ul>
 * <li>Using a bed someone already sleeps in lies you down beside them, if they let you: the sleeper gets "Let them in" and
 * "Not tonight" over Leave Bed ({@link Ask}, {@link Answer}). One they've said yes to before ({@link #YES}) and a spouse climb
 * in without asking. Your MCA spouse asleep in a bed takes you in too, where vanilla would turn them out. A third doesn't
 * fit.</li>
 * <li>Your MCA spouse comes to bed on their own when you lie down at home ({@link Household#atHome}, within
 * {@link #SPOUSE_HOME} blocks), or from further ({@link #SPOUSE_CALLED}) once you've asked them to come to bed
 * ({@link Hails.Act#COME_TO_BED}).</li>
 * <li>The two lie together ({@link Pair}, sent to everyone who sees either: {@code client.CuddleClient}), the bed stays
 * taken while either still sleeps, and on waking they stand up apart, not in each other ({@link #APART}).</li>
 * <li>A night shared (begun in the dark, ended in the light) gives both Regeneration I for a minute; beside a spouse it
 * counts for the marriage ({@link Household#sharedNight}) and your lifestyle ({@link Lifestyle#besideSpouse}), and an MCA
 * spouse warms to you by {@link #HEARTS} hearts. Two in a bed cool at half the rate ({@link #huddled}, Jaymo's
 * Kitchen's body heat).</li>
 * </ul>
 */
public final class SharedBeds {
	/** How near (blocks) one lying on the floor must be to be joined. */
	static final double FLOOR_REACH = 3.0;
	/** Ticks a sleeper has to answer someone asking to lie down beside them. */
	static final int ASK_TICKS = 20 * 20;
	/** Two standing up from one bed this near each other (blocks) within this many ticks are stood apart. */
	static final double APART = 0.7;
	static final int APART_TICKS = 100;
	/** How near (blocks) your spouse comes to bed from on their own when you're at home, and once asked to. */
	static final double SPOUSE_HOME = 48.0, SPOUSE_CALLED = 64.0;
	/** How near the bed (blocks) a spouse on the way lies down, how fast they walk, and how long (ticks) they're waited for. */
	static final double SPOUSE_LIE = 2.0;
	static final float SPOUSE_WALK = 0.6F;
	static final int SPOUSE_WAIT = 20 * 60;
	/** How long (ticks) an ask to come to bed holds: the rest of a night at most. */
	static final int CALL_TICKS = 13000;
	/** The morning lift: Regeneration I for this many ticks. */
	static final int LIFT_TICKS = 20 * 60;
	/** MCA hearts an MCA spouse gains for a night beside you. */
	static final int HEARTS = 2;
	/** (heritage faces) How long the warmth of a bed shared with an Emberborn keeps the cold off after (ticks). */
	static final int EMBER_WARMTH_TICKS = 2 * 60 * 20;

	/** Two in one bed: the head of the bed, who lay down first and who joined them, back to back (once for Emberborn heat; now never, it warms), and whether it began at night. */
	record Pair(GlobalPos bed, UUID first, UUID second, boolean apart, boolean night) {
		UUID other(UUID one) {
			return one.equals(this.first) ? this.second : this.first;
		}
	}

	/** Someone asking a sleeper to let them in: the sleeper, the bed's head, the tick it runs out. */
	private record Asking(UUID sleeper, GlobalPos bed, long until) {
	}

	/** A spouse on the way to bed: whose, the bed's head, the tick they're given up on. */
	private record Coming(UUID player, GlobalPos bed, long until) {
	}

	/** Where someone last stood up from a bed, and when. */
	private record Stood(UUID who, Vec3 at, long tick) {
	}

	/** Server to client: {@code first} and {@code second} (entity ids) lie together in the bed whose head is {@code bed} ({@code on}), or no longer. */
	public record PairSync(int first, int second, BlockPos bed, boolean apart, boolean on) implements CustomPacketPayload {
		public static final Type<PairSync> TYPE = new Type<>(JaymosKingdoms.id("shared_bed"));
		public static final StreamCodec<RegistryFriendlyByteBuf, PairSync> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.first);
				buf.writeVarInt(p.second);
				buf.writeBlockPos(p.bed);
				buf.writeBoolean(p.apart);
				buf.writeBoolean(p.on);
			},
			buf -> new PairSync(buf.readVarInt(), buf.readVarInt(), buf.readBlockPos(), buf.readBoolean(), buf.readBoolean()));

		@Override
		public Type<PairSync> type() {
			return TYPE;
		}
	}

	/** Server to the sleeper: {@code asker} (entity id, called {@code name}) asks to lie down beside you ({@code open}), or no longer. */
	public record Ask(int asker, String name, boolean open) implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("shared_bed_ask"));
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
		public static final Type<Answer> TYPE = new Type<>(JaymosKingdoms.id("shared_bed_answer"));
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
	static final AttachmentType<List<UUID>> YES = AttachmentRegistry.create(JaymosKingdoms.id("shared_bed_yes"),
		builder -> builder.persistent(UUIDUtil.CODEC.listOf()).copyOnDeath());

	/** Each of the two in a bed → their pair. */
	private static final Map<UUID, Pair> PAIRS = new HashMap<>();
	/** Asker → their ask. */
	private static final Map<UUID, Asking> ASKS = new HashMap<>();
	/** Spouse villager → their way to bed. */
	private static final Map<UUID, Coming> COMING = new HashMap<>();
	/** Player → the tick their ask to their spouse to come to bed runs out. */
	private static final Map<UUID, Long> CALLED = new HashMap<>();
	/** A bed → who last stood up from it. */
	private static final Map<GlobalPos, Stood> STOOD = new HashMap<>();

	private SharedBeds() {
	}

	static void register() {
		PayloadTypeRegistry.clientboundPlay().register(PairSync.TYPE, PairSync.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Answer.TYPE, Answer.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Answer.TYPE, (payload, context) -> answer(context.player(), payload.asker(), payload.yes()));
		EntitySleepEvents.START_SLEEPING.register(SharedBeds::lieDown);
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
			CALLED.remove(id);
			Pair p = PAIRS.get(id);
			if (p != null) {
				end(server, p, false);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PAIRS.clear();
			ASKS.clear();
			COMING.clear();
			CALLED.clear();
			STOOD.clear();
		});
	}

	// ---- who may lie down with whom ----------------------------------------------------------------------------------

	/** {@code a} and {@code b} are married to each other (MCA). */
	static boolean married(ServerPlayer a, Entity b) {
		UUID spouse = McaCompat.spouse(a);
		if (spouse != null && spouse.equals(b.getUUID())) {
			return true;
		}
		return b instanceof ServerPlayer pb && a.getUUID().equals(McaCompat.spouse(pb));
	}

	/** {@code sleeper} has let {@code joiner} into their bed before. */
	static boolean saidYes(Player sleeper, Entity joiner) {
		List<UUID> yes = sleeper.getAttached(YES);
		return yes != null && yes.contains(joiner.getUUID());
	}

	/** {@code a} and {@code b} share beds: married, or either has let the other in before. */
	static boolean partners(ServerPlayer a, ServerPlayer b) {
		return married(a, b) || saidYes(a, b) || saidYes(b, a);
	}

	/** The player {@code player} shares beds with standing within {@code range} blocks of them (the nearest), or null. */
	static @Nullable ServerPlayer companion(ServerPlayer player, double range) {
		ServerPlayer best = null;
		double bestD = range * range;
		for (ServerPlayer other : player.level().players()) {
			double d = other.distanceToSqr(player);
			if (other != player && other.isAlive() && !other.isSpectator() && d <= bestD && partners(player, other)) {
				best = other;
				bestD = d;
			}
		}
		return best;
	}

	/** {@code player} lies in a bed with someone now (server side). Kitchen's body heat: two in a bed keep each other warm. */
	public static boolean huddled(Player player) {
		return !player.level().isClientSide() && PAIRS.containsKey(player.getUUID());
	}

	// ---- climbing in ---------------------------------------------------------------------------------------------------

	/**
	 * {@code joiner} used the bed whose head is at {@code head}, taken: whoever sleeps there lets them in, or is asked to. True
	 * if that's handled here; false leaves it to vanilla (a villager who isn't your spouse is turned out).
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
			joiner.sendOverlayMessage(Component.translatable("bed.jaymoskingdoms.shared.full"));
			return true;
		}
		LivingEntity sleeper = in.get(0);
		if (sleeper instanceof ServerPlayer sp) {
			if (married(joiner, sp) || saidYes(sp, joiner)) {
				join(level, head, state, bed, joiner, sp);
			} else {
				ask(level, head, joiner, sp);
			}
			return true;
		}
		if (sleeper instanceof Villager v && married(joiner, v)) {
			join(level, head, state, bed, joiner, v);
			return true;
		}
		return false;
	}

	/**
	 * {@code joiner} right-clicked {@code sleeper} lying on the floor ({@link FloorSleep}): by a fire, they lie down beside
	 * them, asked first as for a bed. True if that's handled here.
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
		if (!FloorSleep.fire(level, at)) {
			joiner.sendOverlayMessage(Component.translatable("floor.jaymoskingdoms.pair_cold"));
			return true;
		}
		if (married(joiner, sleeper) || saidYes(sleeper, joiner)) {
			joinFloor(level, at, joiner, sleeper);
		} else {
			ask(level, at, joiner, sleeper);
		}
		return true;
	}

	private static void joinFloor(ServerLevel level, BlockPos at, ServerPlayer joiner, ServerPlayer sleeper) {
		Integer way = sleeper.getAttached(FloorSleep.FLOOR);
		if (way != null && FloorSleep.lie(joiner, at, net.minecraft.core.Direction.from2DDataValue(way)) && sleeper.isSleeping()) {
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
			joiner.sendOverlayMessage(Component.translatable("bed.jaymoskingdoms.shared.waiting", sleeper.getDisplayName()));
			return;
		}
		ASKS.put(joiner.getUUID(), new Asking(sleeper.getUUID(), bed, level.getGameTime() + ASK_TICKS));
		joiner.sendOverlayMessage(Component.translatable("bed.jaymoskingdoms.shared.asked", sleeper.getDisplayName()));
		if (ServerPlayNetworking.canSend(sleeper, Ask.TYPE)) {
			ServerPlayNetworking.send(sleeper, new Ask(joiner.getId(), joiner.getDisplayName().getString(), true));
		}
		sleeper.sendOverlayMessage(Component.translatable("bed.jaymoskingdoms.shared.asks", joiner.getDisplayName()));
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
			joiner.sendOverlayMessage(Component.translatable("bed.jaymoskingdoms.shared.no", sleeper.getDisplayName()));
			return;
		}
		BlockPos head = a.bed.pos();
		BlockState state = level.getBlockState(head);
		if (!sleeper.isSleeping() || !head.equals(sleeper.getSleepingPos().orElse(null)) || joiner.level() != level || sleepersIn(level, head, null).size() >= 2) {
			return;
		}
		boolean floor = FloorSleep.onFloor(sleeper);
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

	// ---- your spouse comes to bed --------------------------------------------------------------------------------------

	/** {@code player} can ask {@code who} to come to bed: their MCA spouse, up and about, of an evening, not asked yet. */
	static boolean bedCallOffered(ServerPlayer player, LivingEntity who) {
		if (!(who instanceof Villager v) || !v.isAlive() || v.isSleeping() || !player.level().isDarkOutside() || !married(player, v)) {
			return false;
		}
		Long until = CALLED.get(player.getUUID());
		return until == null || until < player.level().getGameTime();
	}

	/** {@code player} asked their spouse {@code mob} to come to bed: they'll follow when the player lies down. */
	static void callToBed(ServerLevel level, ServerPlayer player, LivingEntity mob) {
		if (!(mob instanceof Villager v) || !married(player, v)) {
			return;
		}
		CALLED.put(player.getUUID(), level.getGameTime() + CALL_TICKS);
		Speech.sayTo(level, v, player, Component.translatable("bed.jaymoskingdoms.shared.called." + level.getRandom().nextInt(3)), Speech.WHITE);
		if (player.isSleeping() && !BedRest.resting(player)) {
			player.getSleepingPos().ifPresent(head -> send(level, player, v, head, SPOUSE_CALLED));
		}
	}

	/** Someone lay down: a player at night brings their spouse to bed, if they're near enough. */
	private static void lieDown(LivingEntity entity, BlockPos head) {
		if (!(entity instanceof ServerPlayer player) || !(player.level() instanceof ServerLevel level) || BedRest.resting(player) || !level.isDarkOutside()
			|| !FloorSleep.bedAt(level, head)) {
			return;
		}
		UUID spouseId = McaCompat.spouse(player);
		if (spouseId == null || PAIRS.containsKey(player.getUUID()) || !(level.getEntity(spouseId) instanceof Villager v)) {
			return;
		}
		Long called = CALLED.get(player.getUUID());
		if (called != null && called >= level.getGameTime()) {
			send(level, player, v, head, SPOUSE_CALLED);
		} else if (Household.atHome(player)) {
			send(level, player, v, head, SPOUSE_HOME);
		}
	}

	/** {@code v} sets off for {@code player}'s bed, if they're within {@code range} blocks of it and free to. */
	private static void send(ServerLevel level, ServerPlayer player, Villager v, BlockPos head, double range) {
		if (!v.isAlive() || v.isBaby() || PAIRS.containsKey(v.getUUID()) || v.distanceToSqr(Vec3.atCenterOf(head)) > range * range
			|| sleepersIn(level, head, null).size() >= 2) {
			return;
		}
		if (v.isSleeping()) {
			// (asleep in a bed of their own: they get up and come over)
			if (head.equals(v.getSleepingPos().orElse(null))) {
				return;
			}
			v.stopSleeping();
		}
		COMING.put(v.getUUID(), new Coming(player.getUUID(), GlobalPos.of(level.dimension(), head), level.getGameTime() + SPOUSE_WAIT));
		CALLED.remove(player.getUUID());
		walk(v, head);
	}

	private static void walk(Villager v, BlockPos head) {
		v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(Vec3.atBottomCenterOf(head), SPOUSE_WALK, 1));
	}

	// ---- the pair ------------------------------------------------------------------------------------------------------

	private static void form(ServerLevel level, BlockPos head, LivingEntity first, LivingEntity second) {
		Pair p = new Pair(GlobalPos.of(level.dimension(), head), first.getUUID(), second.getUUID(), EmberHugs.burned(first, second) != null,
			level.isDarkOutside());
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
			COMING.values().removeIf(c -> c.player.equals(entity.getUUID()));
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
		Entity a = level.getEntity(p.first), b = level.getEntity(p.second);
		if (a instanceof LivingEntity la && b instanceof LivingEntity lb) {
			morning(la, lb);
			morning(lb, la);
		}
	}

	/** {@code one} woke from a night beside {@code other}: on the floor by a fire, at half strength ({@link FloorSleep#strength}). */
	private static void morning(LivingEntity one, LivingEntity other) {
		if (!(one instanceof ServerPlayer player)) {
			return;
		}
		float strength = FloorSleep.strength(player);
		if (strength <= 0.0F) {
			return;
		}
		player.addEffect(new MobEffectInstance(MobEffects.REGENERATION, Math.round(LIFT_TICKS * strength), 0));
		if (married(player, other)) {
			if (strength >= 1.0F) {
				// (lifestyle and the marriage count a night in a bed together)
				Lifestyle.besideSpouse(player);
				if (other instanceof Villager) {
					Household.sharedNight(player);
				}
			}
			if (other instanceof Villager v) {
				McaCompat.hearts(v, player, Math.max(1, Math.round(HEARTS * strength)));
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
			ServerPlayNetworking.send(player, new PairSync(a.getId(), b.getId(), p.bed.pos(), p.apart, on));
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
		for (Iterator<Map.Entry<UUID, Coming>> it = COMING.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Coming> e = it.next();
			Coming c = e.getValue();
			ServerLevel level = server.getLevel(c.bed.dimension());
			ServerPlayer player = server.getPlayerList().getPlayer(c.player);
			if (level == null || player == null || !(level.getEntity(e.getKey()) instanceof Villager v) || !v.isAlive() || c.until < level.getGameTime()
				|| !player.isSleeping() || !c.bed.pos().equals(player.getSleepingPos().orElse(null)) || PAIRS.containsKey(c.player)) {
				it.remove();
				continue;
			}
			BlockPos head = c.bed.pos();
			if (v.distanceToSqr(Vec3.atBottomCenterOf(head)) <= SPOUSE_LIE * SPOUSE_LIE) {
				it.remove();
				if (sleepersIn(level, head, null).size() < 2 && v.startSleeping(head)) {
					form(level, head, player, v);
				}
			} else {
				walk(v, head);
			}
		}
		// (heritage faces, Andy: "can cuddle as they are warm to the touch") the one lying beside an Emberborn is thawed and
		// warmed, and stays warm a while after
		for (Pair p : PAIRS.values()) {
			ServerLevel level = server.getLevel(p.bed.dimension());
			if (level != null && level.getEntity(p.first) instanceof LivingEntity a && level.getEntity(p.second) instanceof LivingEntity b
				&& EmberHugs.warms(a, b)) {
				LivingEntity cold = EmberHugs.hot(a) ? b : a;
				cold.setTicksFrozen(0);
				if (cold instanceof ServerPlayer player) {
					Cantrips.warm(player, EMBER_WARMTH_TICKS);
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
