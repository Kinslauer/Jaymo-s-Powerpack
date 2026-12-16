package com.jaymoskingdoms.demontrials;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.PackAdvancements;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.bomd.BomdBoss;
import com.jaymoskingdoms.graveyard.entities.LichEntity;
import com.jaymoskingdoms.soulslike.SoulsBoss;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The demon master's ladder, fought (Andy's picks): his champions one at a time, easiest first ({@link TrialChampions}).
 * <ul>
 * <li><b>A fight</b> starts when a student steps into the arena of their next rung: its gate shuts behind them and the
 * champion comes up at the far end after {@link #RISE_TICKS}. Each champion keeps its own moves; the world tier scales it
 * as it does any monster.</li>
 * <li><b>Won</b> (no champion of his left standing in the arena): the champion's own drops, the arena's gates open and
 * the next unit is dug, a toast, and a ring of souls in the arena's middle that takes them up to his hall for a while
 * ({@link #WAY_TICKS}). In his hall he gives them his lesson for it (Powers' {@code ZFighterDemonHome.trial}).</li>
 * <li><b>Falling</b> (dying or going down) costs only the fight, as in the proving grounds: they wake in his hall with
 * everything, and his champion won't rise for them again till the next night ({@link #retry}).</li>
 * <li><b>Leaving</b> the arena (a pearl, a power, the Nether, logging out) calls the fight off, no harm done; the trials
 * wait (Andy: they're free to leave the Nether any time).</li>
 * <li>Coming down the stair in his hall a second time, the dark carries them to the door of their next trial
 * ({@link #carry}), so the chain never has to be walked again.</li>
 * </ul>
 */
public final class TrialFights {
	private TrialFights() {
	}

	/** How often fights and students are looked at (ticks). */
	static final int CHECK = 10;
	/** From the gate shutting to the champion rising (ticks). */
	static final int RISE_TICKS = 60;
	/** Looks in a row with no champion standing that make it won. */
	static final int WIN_CHECKS = 3;
	/** How long the ring of souls stays after a win (ticks), and how near it takes them up (blocks). */
	static final int WAY_TICKS = 20 * 120;
	static final double WAY_REACH = 1.6;
	/** The share of their health a fallen student wakes with. */
	static final float WAKE_HEALTH = 0.5F;
	/** How often the arena tells a student who fell that it's still too early (ticks). */
	static final int REST_EVERY = 200;
	/** A day, and when night falls in it (Overworld clock). */
	static final long DAY = 24000L, NIGHT = 13000L;

	private static final class Fight {
		final UUID player;
		final ServerLevel level;
		final NetherTrials.Chain chain;
		final int rung;
		final long riseAt;
		boolean risen;
		int clear;

		Fight(UUID player, ServerLevel level, NetherTrials.Chain chain, int rung, long riseAt) {
			this.player = player;
			this.level = level;
			this.chain = chain;
			this.rung = rung;
			this.riseAt = riseAt;
		}

		AABB arena() {
			return TrialHalls.arena(this.chain, this.rung);
		}
	}

	/** The ring of souls a win leaves: where, and till when. */
	private record Way(ServerLevel level, Vec3 at, long until) {
	}

	private static final Map<UUID, Fight> FIGHTS = new HashMap<>();
	private static final Map<UUID, Way> WAYS = new HashMap<>();
	private static final Set<UUID> DESCENDING = new HashSet<>();
	private static final Map<UUID, Long> RESTED = new HashMap<>();
	private static long ticks;

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TrialFights::tick);
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer player && FIGHTS.containsKey(player.getUUID())) {
				fall(player, FIGHTS.get(player.getUUID()));
				return false;
			}
			return true;
		});
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			Fight f = FIGHTS.get(handler.getPlayer().getUUID());
			if (f != null) {
				callOff(f);
			}
			WAYS.remove(handler.getPlayer().getUUID());
			DESCENDING.remove(handler.getPlayer().getUUID());
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// a champion left over from a fight the server stopped in
			if (entity.entityTags().contains(NetherTrials.TRIAL_TAG) && !inFight(level, entity.position())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FIGHTS.clear();
			WAYS.clear();
			DESCENDING.clear();
			RESTED.clear();
		});
	}

	private static boolean inFight(ServerLevel level, Vec3 at) {
		for (Fight f : FIGHTS.values()) {
			if (f.level == level && f.arena().inflate(4.0).contains(at)) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ticks++;
		if (ticks % CHECK != 0) {
			return;
		}
		for (Fight f : new ArrayList<>(FIGHTS.values())) {
			step(server, f);
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			watch(player);
		}
	}

	// ---- a student, out of a fight ----

	private static void watch(ServerPlayer player) {
		NetherTrials.Trials t = player.getAttached(NetherTrials.TRIALS);
		if (t == null || !(player.level() instanceof ServerLevel level) || player.isSpectator() || !player.isAlive()) {
			return;
		}
		NetherTrials.Chain chain = NetherTrials.chain(level, t.hall());
		if (chain == null) {
			return;
		}
		UUID id = player.getUUID();
		Way way = WAYS.get(id);
		if (way != null) {
			if (way.level() != level || ticks > way.until()) {
				WAYS.remove(id);
			} else {
				level.sendParticles(ParticleTypes.SOUL, way.at().x, way.at().y + 0.4, way.at().z, 6, 0.5, 0.4, 0.5, 0.02);
				level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, way.at().x, way.at().y + 0.1, way.at().z, 4, 0.6, 0.05, 0.6, 0.01);
				if (player.position().distanceTo(way.at()) <= WAY_REACH) {
					WAYS.remove(id);
					home(player, level, chain);
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_trials.called_up").withStyle(ChatFormatting.DARK_PURPLE));
					return;
				}
			}
		}
		if (FIGHTS.containsKey(id)) {
			return;
		}
		Vec3 at = player.position();
		for (int k = 0; k < chain.built(); k++) {
			if (!TrialHalls.arena(chain, k).contains(at)) {
				continue;
			}
			if (k == t.beaten() && k < TrialMobs.RUNGS && !taken(chain, k)) {
				if (ready(level, t)) {
					start(player, level, chain, k);
				} else {
					Long told = RESTED.get(id);
					if (told == null || ticks - told >= REST_EVERY) {
						RESTED.put(id, ticks);
						player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_trials.rest").withStyle(ChatFormatting.DARK_PURPLE));
					}
				}
			}
			break;
		}
		// a gate left shut (a fight the server stopped in): open again as they come to it
		for (int k = 0; k < chain.built(); k++) {
			if (!taken(chain, k) && Vec3.atCenterOf(TrialHalls.gateInside(chain, k)).distanceTo(at) < 12.0
				&& TrialHalls.shut(level, chain, k, TrialHalls.ENTRY_GATE)) {
				TrialHalls.gate(level, chain, k, TrialHalls.ENTRY_GATE, false);
			}
		}
		carry(player, level, chain, t);
	}

	/** Whether someone is fighting in unit {@code k}'s arena of {@code chain}. */
	private static boolean taken(NetherTrials.Chain chain, int k) {
		for (Fight f : FIGHTS.values()) {
			if (f.rung == k && f.chain.hall().equals(chain.hall())) {
				return true;
			}
		}
		return false;
	}

	/** Whether the night after their fall has come (or a whole day has passed, for a world whose days don't turn). */
	private static boolean ready(ServerLevel level, NetherTrials.Trials t) {
		return t.retryDay() <= 0L || level.getOverworldClockTime() >= t.retryDay() || level.getGameTime() >= t.retryTick();
	}

	/**
	 * Down the stair a second time: at its foot the dark takes them to the door of their next trial (once they've won
	 * one; the first is at the stair's foot anyway). Coming up it, nothing.
	 */
	private static void carry(ServerPlayer player, ServerLevel level, NetherTrials.Chain chain, NetherTrials.Trials t) {
		UUID id = player.getUUID();
		Vec3 at = player.position();
		for (int i = 1; i <= 4; i++) {
			if (near(at, stairStep(chain, i))) {
				DESCENDING.add(id);
				return;
			}
		}
		for (int i = chain.depth() - 1; i <= chain.depth() + 1; i++) {
			if (near(at, stairStep(chain, i))) {
				if (DESCENDING.remove(id) && t.beaten() >= 1) {
					int to = Math.min(t.beaten(), chain.built() - 1);
					Vec3 door = Vec3.atBottomCenterOf(TrialHalls.wayIn(chain, to));
					level.sendParticles(ParticleTypes.SOUL, at.x, at.y + 1.0, at.z, 24, 0.4, 0.8, 0.4, 0.03);
					player.teleportTo(level, door.x, door.y, door.z, Set.<Relative>of(), chain.way().toYRot(), 0.0F, false);
					player.resetFallDistance();
					level.sendParticles(ParticleTypes.SOUL, door.x, door.y + 1.0, door.z, 24, 0.4, 0.8, 0.4, 0.03);
					level.playSound(null, door.x, door.y, door.z, SoundEvents.SOUL_ESCAPE.value(), SoundSource.PLAYERS, 1.0F, 0.8F);
					player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_trials.carried").withStyle(ChatFormatting.DARK_PURPLE));
				}
				return;
			}
		}
	}

	private static Vec3 stairStep(NetherTrials.Chain chain, int i) {
		return Vec3.atBottomCenterOf(TrialHalls.at(chain.entrance(), chain.way(), i, -Math.min(i, chain.depth()), 0));
	}

	private static boolean near(Vec3 at, Vec3 step) {
		double dx = at.x - step.x, dz = at.z - step.z;
		return dx * dx + dz * dz <= 2.5 * 2.5 && Math.abs(at.y - step.y) <= 2.0;
	}

	// ---- a fight ----

	private static void start(ServerPlayer player, ServerLevel level, NetherTrials.Chain chain, int k) {
		clearArena(level, TrialHalls.arena(chain, k));
		TrialHalls.gate(level, chain, k, TrialHalls.ENTRY_GATE, true);
		Vec3 rise = TrialHalls.riseSpot(chain, k);
		level.playSound(null, rise.x, rise.y, rise.z, SoundEvents.TRIAL_SPAWNER_OMINOUS_ACTIVATE, SoundSource.HOSTILE, 2.0F, 0.7F);
		level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, rise.x, rise.y + 0.5, rise.z, 60, 1.5, 0.3, 1.5, 0.02);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_trials.rung." + k).withStyle(ChatFormatting.DARK_RED));
		FIGHTS.put(player.getUUID(), new Fight(player.getUUID(), level, chain, k, ticks + RISE_TICKS));
	}

	private static void step(MinecraftServer server, Fight f) {
		ServerPlayer player = server.getPlayerList().getPlayer(f.player);
		if (player == null || player.level() != f.level || player.isRemoved()) {
			callOff(f);
			return;
		}
		if (!player.isAlive()) {
			// (died some way the death hook didn't see)
			callOff(f);
			return;
		}
		if (Downed.isDowned(player)) {
			fall(player, f);
			return;
		}
		AABB arena = f.arena();
		if (!arena.inflate(1.0).contains(player.position())) {
			callOff(f);
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_trials.left").withStyle(ChatFormatting.DARK_PURPLE));
			return;
		}
		if (!f.risen) {
			if (ticks >= f.riseAt) {
				f.risen = true;
				List<Entity> risen = TrialChampions.rise(f.level, f.rung, TrialHalls.riseSpot(f.chain, f.rung), f.chain.way().getOpposite(), player);
				if (risen.isEmpty()) {
					callOff(f);
				}
			}
			return;
		}
		int standing = 0;
		for (Entity e : f.level.getEntities((Entity)null, arena.inflate(2.0), TrialFights::champion)) {
			// (one that comes of another, as the Frenzied Shade of the Old Champion: his too)
			if (!e.entityTags().contains(NetherTrials.TRIAL_TAG)) {
				e.addTag(NetherTrials.TRIAL_TAG);
			}
			if (e.isAlive()) {
				standing++;
			}
		}
		f.clear = standing == 0 ? f.clear + 1 : 0;
		if (f.clear >= WIN_CHECKS) {
			win(player, f);
		}
	}

	/** One of the bosses his trials raise (or one of theirs). */
	static boolean champion(Entity e) {
		return e instanceof SoulsBoss || e instanceof LichEntity || e instanceof BomdBoss;
	}

	private static void win(ServerPlayer player, Fight f) {
		FIGHTS.remove(f.player);
		ServerLevel level = f.level;
		NetherTrials.Chain chain = NetherTrials.chain(level, f.chain.hall());
		if (chain == null) {
			chain = f.chain;
		}
		NetherTrials.Trials t = player.getAttached(NetherTrials.TRIALS);
		if (t != null) {
			player.setAttached(NetherTrials.TRIALS, new NetherTrials.Trials(t.hall(), Math.max(t.beaten(), f.rung + 1), 0L, 0L));
		}
		TrialHalls.gate(level, chain, f.rung, TrialHalls.ENTRY_GATE, false);
		if (f.rung + 1 < TrialMobs.RUNGS) {
			if (chain.built() <= f.rung + 1) {
				NetherTrials.dig(level, chain);
			} else {
				TrialHalls.gate(level, chain, f.rung, TrialHalls.EXIT_GATE, false);
			}
		}
		Vec3 middle = TrialHalls.arenaMiddle(chain, f.rung);
		WAYS.put(player.getUUID(), new Way(level, middle, ticks + WAY_TICKS));
		level.playSound(null, middle.x, middle.y, middle.z, SoundEvents.TRIAL_SPAWNER_OPEN_SHUTTER, SoundSource.BLOCKS, 2.0F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_trials.won").withStyle(ChatFormatting.GOLD));
		PackAdvancements.awardOwn(player, "demon_trials/first_trial", "done");
		if (f.rung + 1 >= TrialMobs.RUNGS) {
			PackAdvancements.awardOwn(player, "demon_trials/all_trials", "done");
		}
		PowersCompat.demonTrial(player, f.rung, true);
	}

	/** They fell: only the fight is lost. Up in his hall with everything, till the next night. */
	private static void fall(ServerPlayer player, Fight f) {
		FIGHTS.remove(f.player);
		ServerLevel level = f.level;
		if (Downed.isDowned(player)) {
			PowersCompat.getUp(level, player);
		}
		player.setHealth(Math.max(1.0F, player.getMaxHealth() * WAKE_HEALTH));
		player.clearFire();
		player.resetFallDistance();
		for (MobEffectInstance effect : new ArrayList<>(player.getActiveEffects())) {
			if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
				player.removeEffect(effect.getEffect());
			}
		}
		clearArena(level, f.arena());
		TrialHalls.gate(level, f.chain, f.rung, TrialHalls.ENTRY_GATE, false);
		NetherTrials.Trials t = player.getAttached(NetherTrials.TRIALS);
		if (t != null) {
			long[] when = retry(level);
			player.setAttached(NetherTrials.TRIALS, new NetherTrials.Trials(t.hall(), t.beaten(), when[0], when[1]));
		}
		home(player, level, f.chain);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.demon_trials.fell").withStyle(ChatFormatting.DARK_PURPLE));
		PowersCompat.demonTrial(player, f.rung, false);
	}

	/** When a fallen student may try again: nightfall after this (Overworld clock), or a day of game time on. */
	static long[] retry(ServerLevel level) {
		long clock = level.getOverworldClockTime();
		long into = Math.floorMod(clock, DAY);
		long night = clock - into + (into < NIGHT ? NIGHT : DAY + NIGHT);
		return new long[] {night, level.getGameTime() + DAY};
	}

	private static void callOff(Fight f) {
		FIGHTS.remove(f.player);
		clearArena(f.level, f.arena());
		TrialHalls.gate(f.level, f.chain, f.rung, TrialHalls.ENTRY_GATE, false);
	}

	private static void clearArena(ServerLevel level, AABB arena) {
		for (Entity e : level.getEntities((Entity)null, arena.inflate(4.0), e -> e.entityTags().contains(NetherTrials.TRIAL_TAG))) {
			e.discard();
		}
	}

	/** Up to his hall, beside him. */
	private static void home(ServerPlayer player, ServerLevel level, NetherTrials.Chain chain) {
		BlockPos hall = chain.hall();
		player.teleportTo(level, hall.getX() + 0.5, hall.getY(), hall.getZ() + 0.5, Set.<Relative>of(), -90.0F, 0.0F, false);
		player.resetFallDistance();
		level.sendParticles(ParticleTypes.SOUL, hall.getX() + 0.5, hall.getY() + 1.0, hall.getZ() + 0.5, 24, 0.4, 0.8, 0.4, 0.03);
	}

	/** (For a look from outside) whether {@code player} is fighting one of his trials. */
	public static boolean fighting(ServerPlayer player) {
		return FIGHTS.containsKey(player.getUUID());
	}
}
