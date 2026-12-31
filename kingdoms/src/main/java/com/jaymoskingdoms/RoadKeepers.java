package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.jaymoskingdoms.spirits.FolkSpirits;
import com.jaymoskingdoms.spirits.SpiritBarrage;
import com.jaymoskingdoms.spirits.SpiritStance;
import com.jaymoskingdoms.spirits.SpiritState;
import com.jaymoskingdoms.spirits.Spirits;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Keepers met on the road (Andy, 2026-12-08, spirit-stands pick f6: "Rarely, a wandering keeper with a spirit of their own
 * comes up: some want a friendly bout (the barrage clash, nobody downed), some want your spirit gone"). Spirits draw spirits.
 * <ul>
 * <li>Now and then ({@link #CHANCE} each {@link #CHECK_TICKS} ticks, no sooner than {@link #GAP_DAYS} days after the last) a
 * player with a spirit, on a road between settlements and out of town, is walked up to by a stranger whose own spirit (Grimsby
 * or Varro, near the player's in level) stands at their back.</li>
 * <li>A <b>sparring keeper</b> ({@link #BOUT_SHARE} of them) says what they want and waits up to {@link #OFFER_TICKS}: strike
 * at them with your spirit out and the bout begins, a barrage clash nobody is downed by ({@link SpiritBarrage#start} with an
 * ending). Win and your bond grows {@link #WIN_BOND}. Either way they say their piece and walk on. Walk off and they shrug and
 * go.</li>
 * <li>A <b>hostile keeper</b> means to cut your spirit out of you: they say so and fight, their spirit by the folk's rules
 * ({@link FolkSpirits}). If they down you, your spirit is cut away: put away, {@link #CUT_BOND} bond, and it can't be called
 * for {@link #CUT_LOCK} ticks. Down them and they keep down until they come to, then leave.</li>
 * </ul>
 * Only one at a time per player; the stranger is not kept in the world once gone.
 */
public final class RoadKeepers {
	static final int CHECK_TICKS = 200;
	static final float CHANCE = 1.0F / 40.0F, BOUT_SHARE = 0.6F;
	static final long GAP_DAYS = 2L;
	/** How near they come to speak (blocks), the ticks between lines, how many pitch lines, the whole meeting's longest. */
	static final double SPEAK = 5.0, WALK_OFF = 28.0;
	static final int LINE_TICKS = 60, LINES = 3, ARRIVE_TICKS = 20 * 60, OFFER_TICKS = 20 * 40, FIGHT_TICKS = 20 * 60 * 3, LEAVE_TICKS = 20 * 20;
	/** How well they keep the beat in a bout (0 to 1): this, plus per level of their spirit. */
	static final float BOUT_SKILL = 0.35F, BOUT_SKILL_PER_LEVEL = 0.025F, BOUT_SKILL_MAX = 0.85F;
	static final int WIN_BOND = 3;
	static final int CUT_BOND = -5, CUT_LOCK = 20 * 120;
	public static final String TAG = "jaymoskingdoms_road_keeper";

	/** Game time a player may next meet a road keeper; saved. */
	static final AttachmentType<Long> NEXT = AttachmentRegistry.create(JaymosKingdoms.id("road_keeper_next"),
		builder -> builder.persistent(Codec.LONG));

	/** Stages of a meeting. */
	static final int COMING = 0, OFFERING = 1, BOUT = 2, FIGHTING = 3, LEAVING = 4;

	/** A meeting under way: the stranger, sparring or hostile, how far along, lines said, until when this stage lasts. */
	private static final class Meeting {
		final UUID who;
		final boolean bout;
		int stage = COMING, said;
		boolean wasDowned;
		long until;

		Meeting(UUID who, boolean bout, long until) {
			this.who = who;
			this.bout = bout;
			this.until = until;
		}
	}

	private static final Map<UUID, Meeting> MEETINGS = new HashMap<>();
	/** The stranger's id to the player they came for. */
	private static final Map<UUID, UUID> FOR = new HashMap<>();

	private RoadKeepers() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("road keepers: {}", NEXT);
		ServerTickEvents.END_SERVER_TICK.register(RoadKeepers::tick);
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !accepted(entity, source.getEntity()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (ServerLevel level : server.getAllLevels()) {
				for (UUID id : FOR.keySet()) {
					discard(level, id);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MEETINGS.clear();
			FOR.clear();
		});
	}

	/** Whether {@code e} is a sparring keeper waiting for its bout (its spirit takes no ordinary barrage then). */
	public static boolean offering(@Nullable Entity e) {
		if (e == null) {
			return false;
		}
		UUID player = FOR.get(e.getUUID());
		Meeting m = player == null ? null : MEETINGS.get(player);
		return m != null && m.bout && m.stage <= BOUT;
	}

	// ---- the bout begins ------------------------------------------------------------------------------------------------

	/** A blow on {@code keeper} by {@code by}: if it's their sparring partner striking with a spirit out, the bout begins. */
	private static boolean accepted(LivingEntity keeper, @Nullable Entity by) {
		UUID playerId = FOR.get(keeper.getUUID());
		Meeting m = playerId == null ? null : MEETINGS.get(playerId);
		if (m == null || !m.bout || !(by instanceof ServerPlayer player) || !player.getUUID().equals(playerId)) {
			return false;
		}
		if (m.stage == BOUT) {
			// (the bout's own blows: it never takes either below a heart)
			return false;
		}
		if (m.stage != OFFERING && m.stage != COMING || !SpiritStance.fights(player)) {
			return false;
		}
		SpiritState theirs = Spirits.state(keeper);
		float skill = Math.min(BOUT_SKILL_MAX, BOUT_SKILL + BOUT_SKILL_PER_LEVEL * (theirs == null ? 1 : theirs.level()));
		ServerLevel level = (ServerLevel)keeper.level();
		boolean began = SpiritBarrage.start(player, keeper, skill, result -> boutOver(level, playerId, keeper, result));
		if (began) {
			m.stage = BOUT;
			m.until = level.getGameTime() + FIGHT_TICKS;
		}
		return true;
	}

	private static void boutOver(ServerLevel level, UUID playerId, LivingEntity keeper, SpiritBarrage.Result result) {
		Meeting m = MEETINGS.get(playerId);
		ServerPlayer player = level.getServer().getPlayerList().getPlayer(playerId);
		if (m == null || player == null) {
			return;
		}
		String how = switch (result) {
			case WON -> "won";
			case LOST -> "lost";
			case DRAW -> "draw";
			default -> "broken";
		};
		if (result == SpiritBarrage.Result.WON) {
			Spirits.addBond(player, WIN_BOND);
		}
		if (keeper.isAlive()) {
			Speech.sayTo(level, keeper, player, Component.translatable("speech.jaymoskingdoms.road_keeper.bout." + how + "." + level.getRandom().nextInt(LINES)),
				Speech.GOLD);
		}
		leave(level, player, m, keeper);
	}

	// ---- every tick -----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 10 != 0) {
			return;
		}
		boolean check = server.getTickCount() % CHECK_TICKS == 0;
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSpectator() || !player.isAlive()) {
				continue;
			}
			ServerLevel level = player.level();
			Meeting m = MEETINGS.get(player.getUUID());
			if (m != null) {
				meeting(level, player, m);
			} else if (check) {
				maybeCome(level, player);
			}
		}
	}

	private static boolean busy(ServerPlayer player) {
		return StoryScenes.playing(player) || Crowd.fighting(player) || Downed.isDowned(player) || player.isSleeping();
	}

	private static boolean inTown(ServerLevel level, ServerPlayer player) {
		return level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(32.0), v -> v.isAlive() && !v.isBaby()).size() >= 3;
	}

	private static void maybeCome(ServerLevel level, ServerPlayer player) {
		SpiritState mine = Spirits.state(player);
		long now = level.getGameTime();
		if (mine == null || now < player.getAttachedOrElse(NEXT, 0L) || level.getRandom().nextFloat() >= CHANCE
			|| busy(player) || inTown(level, player) || !Wayfinding.onRoad(level, player.blockPosition())) {
			return;
		}
		RandomSource random = level.getRandom();
		player.setAttached(NEXT, now + GAP_DAYS * 24000L + random.nextInt(24000));
		BlockPos at = Moments.open(level, player.blockPosition(), 18, 28, 0);
		if (at == null) {
			return;
		}
		boolean woman = random.nextBoolean();
		String name = (woman ? BoardWork.WOMEN : BoardWork.MEN).get(random.nextInt((woman ? BoardWork.WOMEN : BoardWork.MEN).size()));
		Villager v = McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), null, woman, name, true);
		if (v == null) {
			return;
		}
		v.setPersistenceRequired();
		v.addTag(TAG);
		int kind = random.nextBoolean() ? Spirits.GRIMSBY : Spirits.VARRO;
		int lvl = Math.clamp(mine.level() - 2 + random.nextInt(5), 1, Spirits.MAX_LEVEL);
		v.setAttached(Spirits.SPIRIT, SpiritState.fresh(kind, 50).withLevel(lvl, 0).withOut(false));
		v.setAttached(Mana.ATTUNED, true);
		v.setAttached(Mana.POWER, Math.clamp(lvl / 2, 1, Mana.MAX_POWER));
		boolean bout = random.nextFloat() < BOUT_SHARE;
		MEETINGS.put(player.getUUID(), new Meeting(v.getUUID(), bout, now + ARRIVE_TICKS));
		FOR.put(v.getUUID(), player.getUUID());
		JaymosKingdoms.LOGGER.info("A road keeper ({}) comes up to {}", bout ? "sparring" : "hostile", player.getName().getString());
	}

	/** A meeting, every half second. */
	private static void meeting(ServerLevel level, ServerPlayer player, Meeting m) {
		long now = level.getGameTime();
		Entity e = level.getEntity(m.who);
		if (!(e instanceof Villager v) || !v.isAlive()) {
			end(level, player.getUUID(), m);
			return;
		}
		boolean downed = Downed.isDowned(v);
		if (now > m.until && m.stage != BOUT) {
			if (m.stage == LEAVING) {
				end(level, player.getUUID(), m);
			} else {
				leave(level, player, m, v);
			}
			return;
		}
		switch (m.stage) {
			case COMING -> {
				if (v.distanceTo(player) > SPEAK) {
					TaleScenes.walkTo(v, player.position(), 0.6F);
					return;
				}
				v.getNavigation().stop();
				look(v, player);
				FolkSpirits.standOut(v, true);
				if (now % LINE_TICKS >= 10) {
					return;
				}
				String side = m.bout ? "bout" : "hostile";
				Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.road_keeper." + side + ".pitch." + m.said, CharacterNames.nameOf(player)),
					m.bout ? Speech.GOLD : Speech.RED);
				m.said++;
				if (m.said >= LINES) {
					if (m.bout) {
						m.stage = OFFERING;
						m.until = now + OFFER_TICKS;
					} else {
						m.stage = FIGHTING;
						m.until = now + FIGHT_TICKS;
						Comrades.aim(v, player);
					}
				}
			}
			case OFFERING -> {
				look(v, player);
				FolkSpirits.standOut(v, true);
				if (v.distanceTo(player) > WALK_OFF) {
					Speech.say(level, v, Component.translatable("speech.jaymoskingdoms.road_keeper.bout.shrug." + level.getRandom().nextInt(LINES)), Speech.WHITE, 32.0);
					leave(level, player, m, v);
				} else if (v.distanceTo(player) > SPEAK + 2.0) {
					TaleScenes.walkTo(v, player.position(), 0.6F);
				} else {
					v.getNavigation().stop();
				}
			}
			case BOUT -> {
				if (!SpiritBarrage.busy(v) && now > m.until) {
					leave(level, player, m, v);
				}
			}
			case FIGHTING -> fighting(level, player, m, v, downed);
			default -> {
			}
		}
	}

	/** A hostile keeper's fight: their spirit at you; if you go down, they cut your spirit away. */
	private static void fighting(ServerLevel level, ServerPlayer player, Meeting m, Villager v, boolean downed) {
		if (!downed && m.wasDowned) {
			// (come to: they've had enough)
			Speech.say(level, v, Component.translatable("speech.jaymoskingdoms.road_keeper.hostile.beaten." + level.getRandom().nextInt(LINES)), Speech.WHITE, 16.0);
			leave(level, player, m, v);
			return;
		}
		m.wasDowned = downed;
		if (downed) {
			FolkSpirits.standOut(v, false);
			return;
		}
		if (Downed.isDowned(player)) {
			cut(level, player, v);
			leave(level, player, m, v);
			return;
		}
		if (v.distanceTo(player) > 48.0F) {
			leave(level, player, m, v);
			return;
		}
		if (Comrades.target(v) != player) {
			Comrades.aim(v, player);
		}
		if (v.distanceTo(player) > 8.0F) {
			TaleScenes.walkTo(v, player.position(), 0.8F);
		}
		FolkSpirits.tick(level, v, player);
	}

	/** {@code player} went down to a hostile keeper: their spirit is cut away for a while. */
	private static void cut(ServerLevel level, ServerPlayer player, Villager v) {
		Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.road_keeper.hostile.cut." + level.getRandom().nextInt(LINES)), Speech.RED);
		SpiritState mine = Spirits.state(player);
		if (mine == null) {
			return;
		}
		if (mine.out()) {
			Spirits.putAway(player, null);
		}
		Spirits.addBond(player, CUT_BOND);
		SpiritStance.lockRecall(player, CUT_LOCK);
		Fx.blast(level, player.position().add(0.0, 1.0, 0.0), 0.9F, Spirits.of(mine.kind()).color() & 0xFFFFFF);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.AMETHYST_CLUSTER_BREAK,
			net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.5F);
	}

	private static void look(Villager v, ServerPlayer player) {
		v.getBrain().setMemoryWithExpiry(net.minecraft.world.entity.ai.memory.MemoryModuleType.LOOK_TARGET,
			new net.minecraft.world.entity.ai.behavior.EntityTracker(player, true), 40L);
	}

	/** They walk on, and are gone a little later. */
	private static void leave(ServerLevel level, ServerPlayer player, Meeting m, LivingEntity keeper) {
		m.stage = LEAVING;
		m.until = level.getGameTime() + LEAVE_TICKS;
		FolkSpirits.standOut(keeper, false);
		if (keeper instanceof Villager v) {
			Comrades.stand(v);
			Vec3 away = v.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			TaleScenes.walkTo(v, v.position().add(away.scale(30.0)), 0.6F);
		}
	}

	private static void end(ServerLevel level, UUID player, Meeting m) {
		MEETINGS.remove(player);
		FOR.remove(m.who);
		discard(level, m.who);
	}

	private static void discard(ServerLevel level, UUID id) {
		Entity e = level.getEntity(id);
		if (e != null && e.entityTags().contains(TAG)) {
			e.discard();
		}
	}
}
