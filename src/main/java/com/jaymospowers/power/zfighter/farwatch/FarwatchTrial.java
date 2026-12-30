package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.past.Cases;
import com.jaymospowers.past.PastVisits;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.wroth.WrothHunted;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * How one of the Patrol gets a chair with the {@link Farwatch} (Andy's pick, 2026-12-29: "From Sergeant on, one of the sixteen takes you on a
 * case and watches"). They come by, and if you'll go, the two of you go after somebody together: on a day gone by where there is one ({@link
 * Cases#trial}). They keep at your side and don't lift a hand.
 * <ul>
 * <li>Close it, and they'll ask the table for you that night: they've spoken for you ({@link FarwatchJoining#SPOKEN}), and come back to say so.</li>
 * <li>Fall, leave, or let it lie, and one of them looks again after {@link #MORE} more arrests.</li>
 * </ul>
 */
public final class FarwatchTrial {
	// ---- tuning ----
	/** The rank it starts at (Sergeant), the arrests between one try and the next, and how long after there's cause they come, and come again (ticks). */
	private static final int LEAST = 2, MORE = 3, AFTER = 4800, AGAIN = 24000;
	/** How long they'll give you for it, how long they stay to see you off, and how long till they've asked the table (ticks). */
	private static final int LASTS = 24000, LINGERS = 160, ASKS = 6000;
	private static final double KEEPS = 7.0, LOST = 40.0;
	private static final int HAILS = 3, COLOR = 0xFFEEDCFF;
	private static final String ANY = "talk.jaymospowers.farwatch.trial.";

	/** On a player: how many arrests it takes till they're looked at (again), when somebody next comes, and whether they were spoken for this way. */
	record Trial(int from, long comes, boolean passed) {
		static final Codec<Trial> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.fieldOf("from").forGetter(Trial::from),
			Codec.LONG.fieldOf("comes").forGetter(Trial::comes),
			Codec.BOOL.optionalFieldOf("passed", false).forGetter(Trial::passed)).apply(i, Trial::new));
	}

	static final AttachmentType<Trial> TRIAL = AttachmentRegistry.create(JaymosPowers.id("farwatch_trial"), b -> b.persistent(Trial.CODEC).copyOnDeath());

	/** A case somebody's watched on: who watches, what it is (null: not found yet), and till when. */
	private static final class Watch {
		final Farwatch.Who who;
		int until;
		Cases.@Nullable Case about;
		boolean over;

		Watch(Farwatch.Who who, int until) {
			this.who = who;
			this.until = until;
		}
	}

	private static final Map<UUID, Watch> WATCHED = new HashMap<>();
	/** Who has come to ask each player along. */
	private static final Map<UUID, Farwatch.Who> ASKING = new HashMap<>();

	private FarwatchTrial() {
	}

	static void init() {
		// (so its attachment is known as the first player loads)
	}

	static void forget() {
		WATCHED.clear();
		ASKING.clear();
	}

	/** Whether {@code player} was spoken for after a case, not after a world. */
	static boolean passed(ServerPlayer player) {
		Trial trial = player.getAttached(TRIAL);
		return trial != null && trial.passed();
	}

	/** (An operator's) somebody comes for {@code player} now, whatever they've done. */
	static boolean now(ServerPlayer player) {
		return comes(player, player.level().getServer().overworld().getGameTime());
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 40 == 0) {
			long time = server.overworld().getGameTime();
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!may(player) || WATCHED.containsKey(player.getUUID())) {
					continue;
				}
				Trial trial = player.getAttached(TRIAL);
				if (trial == null) {
					player.setAttached(TRIAL, new Trial(0, time + AFTER, false));
				} else if (time >= trial.comes() && ZFighterPatrol.arrests(player) >= trial.from() && !Incursion.falling(server) && !PastVisits.in(player)) {
					comes(player, time);
				}
			}
		}
		if (now % 5 == 0 && !WATCHED.isEmpty()) {
			watches(server, now);
		}
	}

	private static boolean may(ServerPlayer player) {
		return ZFighterPatrol.standing(player) >= LEAST && !ZFighterPatrol.wanted(player) && !FarwatchJoining.joined(player) && !player.hasAttached(FarwatchJoining.SPOKEN)
			&& !WrothHunted.shunned(player);
	}

	private static boolean comes(ServerPlayer player, long time) {
		MinecraftServer server = player.level().getServer();
		List<Farwatch.Who> free = Farwatch.free(server).stream().filter(Farwatch.Who::fights).filter(who -> PassTheBread.comes(server, who)).toList();
		if (free.isEmpty()) {
			return false;
		}
		Farwatch.Who who = free.get(player.getRandom().nextInt(free.size()));
		if (!FarwatchJoining.visit(player, who, false, Component.translatable(ANY + "hail." + player.getRandom().nextInt(HAILS)))) {
			return false;
		}
		ASKING.put(player.getUUID(), who);
		Trial trial = player.getAttachedOrElse(TRIAL, new Trial(0, 0L, false));
		player.setAttached(TRIAL, new Trial(trial.from(), time + AGAIN, false));
		return true;
	}

	/** Whether {@code who} has come to take {@code player} along. */
	static boolean asks(ServerPlayer player, Farwatch.Who who) {
		return ASKING.get(player.getUUID()) == who && !FarwatchJoining.joined(player) && !WATCHED.containsKey(player.getUUID());
	}

	/** Whether {@code who} is watching {@code player} on a case now. */
	static boolean watches(ServerPlayer player, Farwatch.Who who) {
		Watch watch = on(player);
		return watch != null && watch.who == who && watch.about != null;
	}

	static void talk(ServerPlayer player, LivingEntity npc, Farwatch.Who who) {
		if (watches(player, who)) {
			// (the gate shut before they were through it, say)
			ZFighterNpcs.ask(player, npc, Component.translatable(ANY + "with"), List.of(ZFighterNpcs.Option.of(ANY + "opt.way", !PastVisits.in(player), () -> Cases.way(player))));
			return;
		}
		ZFighterNpcs.ask(player, npc, Component.translatable(ANY + "asks"), List.of(
			ZFighterNpcs.Option.of(ANY + "opt.go", true, () -> {
				if (asks(player, who) && npc instanceof PathfinderMob mob && mob.isAlive()) {
					starts(player, mob, who);
				}
			}),
			ZFighterNpcs.Option.of(ANY + "opt.later", true, () -> {
				ASKING.remove(player.getUUID());
				ZFighterKingdoms.say(npc, Component.translatable(ANY + "later"), COLOR, 24.0);
			})));
	}

	private static void starts(ServerPlayer player, PathfinderMob mob, Farwatch.Who who) {
		ASKING.remove(player.getUUID());
		FarwatchJoining.leaves(who);
		Watch watch = new Watch(who, player.level().getServer().getTickCount() + LASTS);
		WATCHED.put(player.getUUID(), watch);
		Cases.trial(player).thenAccept(one -> {
			watch.about = one;
			ZFighterKingdoms.say(mob, Component.translatable(ANY + (one.kind().today() ? "starts.today" : "starts.day"), Cases.title(one)), COLOR, 32.0);
		});
	}

	/** Whether {@code player} is being watched on the case they're on. */
	private static @Nullable Watch on(ServerPlayer player) {
		Watch watch = WATCHED.get(player.getUUID());
		return watch == null || watch.over ? null : watch;
	}

	/** {@code player} has closed the case they were on. */
	public static void closed(ServerPlayer player) {
		Watch watch = on(player);
		if (watch == null || watch.about == null) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		long time = server.overworld().getGameTime();
		player.setAttached(TRIAL, new Trial(0, time + AGAIN, true));
		FarwatchJoining.speaks(player, watch.who, ASKS);
		ends(server, watch, "well");
	}

	/** {@code player} has fallen on the case they were on, or walked away from it. */
	public static void left(ServerPlayer player) {
		Watch watch = on(player);
		if (watch != null && watch.about != null) {
			fails(player, watch);
		}
	}

	private static void fails(ServerPlayer player, Watch watch) {
		MinecraftServer server = player.level().getServer();
		player.setAttached(TRIAL, new Trial(ZFighterPatrol.arrests(player) + MORE, server.overworld().getGameTime(), false));
		ends(server, watch, "badly");
	}

	private static void ends(MinecraftServer server, Watch watch, String how) {
		watch.over = true;
		watch.until = server.getTickCount() + LINGERS;
		PathfinderMob mob = Farwatch.ABOUT.get(watch.who);
		if (mob != null && mob.isAlive()) {
			ZFighterKingdoms.say(mob, Component.translatable(ANY + how), COLOR, 48.0);
		}
	}

	/** Whoever's watching keeps by the one they watch, through whatever gate they take, and goes once it's over. */
	private static void watches(MinecraftServer server, int now) {
		for (Map.Entry<UUID, Watch> one : List.copyOf(WATCHED.entrySet())) {
			Watch watch = one.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(one.getKey());
			PathfinderMob mob = Farwatch.ABOUT.get(watch.who);
			boolean dead = Farwatch.roll(server).gone(watch.who);
			if (!watch.over && player != null && watch.about != null && (now > watch.until || !Cases.on(player, watch.about))) {
				// (they let it lie, or put it back)
				fails(player, watch);
			}
			if (player == null || dead || watch.over && now > watch.until) {
				WATCHED.remove(one.getKey());
				goes(mob);
				continue;
			}
			if (watch.over || !player.isAlive()) {
				continue;
			}
			if (mob == null || mob.isRemoved() || mob.level() != player.level()) {
				if (mob != null) {
					mob.discard();
					Farwatch.ABOUT.remove(watch.who);
				}
				if (!player.onGround()) {
					continue;
				}
				mob = Farwatch.come(player.level(), watch.who, player.position(), player.getYRot());
			}
			if (mob != null) {
				FarwatchJoining.beside(player.level(), player, watch.who, mob, null, KEEPS, LOST);
			}
		}
	}

	private static void goes(@Nullable PathfinderMob mob) {
		if (mob != null && !mob.isRemoved()) {
			if (mob.level() instanceof ServerLevel level) {
				level.sendParticles(ParticleTypes.END_ROD, true, false, mob.getX(), mob.getY() + 2.0, mob.getZ(), 40, 0.2, 2.0, 0.2, 0.05);
			}
			mob.discard();
		}
	}
}
