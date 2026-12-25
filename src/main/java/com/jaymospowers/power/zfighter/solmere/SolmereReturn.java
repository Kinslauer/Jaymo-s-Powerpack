package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.PathfinderMob;
import org.jspecify.annotations.Nullable;

/**
 * One of the blood who was raised on light ground, back on Solmere (Andy's story picks, 2026-12-25: "for ... returned lost
 * solmeri, there should be some kind of immersive integration").
 * <ul>
 * <li><b>They know what you are</b> ({@link #words}): as one of theirs who grew up elsewhere, by who raised you and which of the
 * blood you are, and never as someone who won a duel unless you did.</li>
 * <li><b>The first day home</b> ({@link Day}): the first time you stand among them the street stops, and one of them comes over
 * and turns your hands to the light.</li>
 * <li><b>Someone who lost a child</b> ({@link Family}): half a day later one of them comes to you. A child of theirs went down to
 * light ground, about your age. They ask, and come back for the answer another day. Whether they're right is never said. Say
 * you are theirs, and what's in their house is yours to use.</li>
 * </ul>
 */
final class SolmereReturn {
	// ---- tuning ----
	/** The street stops this far round (blocks), with at least this many of them in it; how near the one who comes over stands. */
	static final double STREET = 24.0, FACES = 3.0;
	static final int CROWD = 3;
	/** Between their lines (ticks), and how long before it's let be if they can't get to you. */
	static final int BEAT = 80, GIVES_UP = 20 * 60;
	/** Lines the one who comes over says, before what goes by your blood. */
	static final int SAYS = 3;
	/** After the first day, before someone comes about their child; before they come for the answer (ticks); how far off they set out. */
	static final long LOST_AFTER = 12000L, ANSWER_AFTER = 20000L;
	static final double COMES = 48.0;
	/** Turned away from, they don't come again for this long (ticks). */
	static final int LET_BE = 6000;
	/** This near their door is their house (blocks). */
	static final double HOUSE = 12.0;

	/** What became of whoever thinks you're theirs. */
	static final int ASKED = 1, YES = 2, NO = 3, UNSURE = 4;
	/** Who raised you, that they have something to say of ({@code talk.jaymospowers.solmeri.kin.raised.<who>.N}). */
	private static final Set<String> RAISED = Set.of("farmers", "smiths", "soldiers", "foundling", "carrier", "sleeves");

	/** On a player: when their first day home was (game time). */
	static final AttachmentType<Long> HOME_DAY = AttachmentRegistry.create(JaymosPowers.id("solmere_home_day"),
		builder -> builder.persistent(Codec.LONG).copyOnDeath());

	/** The one who thinks a player is their child: who, their home (an index into {@link Solmeri#HOMES}), how it stands, and since when. */
	record Family(UUID who, int home, int stands, long at) {
		static final Codec<Family> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.STRING_CODEC.fieldOf("who").forGetter(Family::who),
			Codec.INT.fieldOf("home").forGetter(Family::home),
			Codec.INT.fieldOf("stands").forGetter(Family::stands),
			Codec.LONG.fieldOf("at").forGetter(Family::at)).apply(i, Family::new));
	}

	static final AttachmentType<Family> FAMILY = AttachmentRegistry.create(JaymosPowers.id("solmere_family"),
		builder -> builder.persistent(Family.CODEC).copyOnDeath());

	/** A first day home, going on: who comes over, how many lines they've said, when the next is due and when it began. */
	private static final class Day {
		final UUID by;
		final long began;
		int said;
		long next;

		Day(UUID by, long began) {
			this.by = by;
			this.began = began;
		}
	}

	private static final Map<UUID, Day> DAYS = new HashMap<>();
	/** Player → whoever is on their way to them about a child, and when they were last turned away from. */
	private static final Map<UUID, UUID> COMING = new HashMap<>();
	private static final Map<UUID, Long> LEFT = new HashMap<>();
	private static @Nullable Method blood, raised;

	static {
		if (FabricLoader.getInstance().isModLoaded("jaymoskingdoms")) {
			try {
				Class<?> kin = Class.forName("com.jaymoskingdoms.SolmeriKin");
				blood = kin.getMethod("blood", ServerPlayer.class);
				raised = kin.getMethod("raisedBy", ServerPlayer.class);
			} catch (ReflectiveOperationException | LinkageError e) {
				JaymosPowers.LOGGER.debug("Kingdoms doesn't say who raised a Solmeri (older Kingdoms?)", e);
			}
		}
	}

	private SolmereReturn() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereReturn::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.player.getUUID();
			DAYS.remove(id);
			COMING.remove(id);
			LEFT.remove(id);
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DAYS.clear();
			COMING.clear();
			LEFT.clear();
		});
	}

	// ---- what they are to them ---------------------------------------------------------------------------------------------

	/** Whether {@code player} was born to the blood. */
	static boolean born(ServerPlayer player) {
		return player.entityTags().contains(SolmereVisitors.BLOOD_TAG);
	}

	private static String said(@Nullable Method of, ServerPlayer player) {
		try {
			return of != null && of.invoke(null, player) instanceof String s ? s : "";
		} catch (ReflectiveOperationException | RuntimeException e) {
			return "";
		}
	}

	/** Something to say, and how many ways there are to say it. */
	record Words(String key, int ways) {
	}

	/** What {@code mob} says as {@code player}, of the blood, talks to them; null for what they'd say to anyone who beat a warrior. */
	static @Nullable Words words(ServerPlayer player, PathfinderMob mob) {
		if (!born(player)) {
			return null;
		}
		if (Solmeri.child(mob)) {
			return new Words("kin.child", 4);
		}
		Family family = player.getAttached(FAMILY);
		if (family != null && family.who().equals(mob.getUUID())) {
			return new Words(family.stands() == YES ? "kin.ours" : "kin.not_ours", 3);
		}
		if (Solmeri.standing(mob) == Solmeri.RULER) {
			return new Words("kin.ruler", 3);
		}
		RandomSource random = mob.getRandom();
		String by = said(raised, player);
		if (RAISED.contains(by) && random.nextInt(4) == 0) {
			return new Words("kin.raised." + by, 2);
		}
		if (random.nextBoolean()) {
			if (said(blood, player).equals("stayedblood")) {
				return new Words("kin.stayed", 3);
			}
			if (SolmereArms.ringward(player)) {
				return new Words("talk.ringward", 4);
			}
			if (SolmereVisitors.of(player).earned()) {
				return null;
			}
		}
		return Solmeri.standing(mob) == Solmeri.WARRIOR ? new Words("kin.warrior", 3) : new Words("kin.city", 5);
	}

	// ---- the first day home -----------------------------------------------------------------------------------------------

	/** Whether {@code mob} is one of the city's own, with nothing else to do, who could come over. */
	private static boolean free(PathfinderMob mob) {
		return Solmeri.home(mob) != null && !Solmeri.child(mob) && Solmeri.standing(mob) != Solmeri.RULER && !mob.isSleeping() && !mob.isPassenger()
			&& !SolmereDuel.dueling(mob) && mob.getTarget() == null && !Solmeri.sails(mob);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 11) {
			return;
		}
		ServerLevel level = server.getLevel(Solmere.LEVEL);
		if (level == null) {
			return;
		}
		long now = level.getGameTime();
		for (ServerPlayer player : level.players()) {
			UUID id = player.getUUID();
			if (!born(player) || !player.isAlive() || player.isSpectator() || SolmereVisitors.crossed(player) || SolmereChild.carries(player)
				|| SolmereHearing.carries(player)) {
				DAYS.remove(id);
				COMING.remove(id);
				continue;
			}
			Day day = DAYS.get(id);
			if (day != null) {
				if (now - day.began > GIVES_UP) {
					DAYS.remove(id);
				}
				continue;
			}
			Long home = player.getAttached(HOME_DAY);
			if (home == null) {
				arrives(level, player, now);
			} else if (!COMING.containsKey(id) && now - LEFT.getOrDefault(id, -(long)LET_BE) >= LET_BE) {
				lost(level, player, now, home);
			}
		}
	}

	private static void arrives(ServerLevel level, ServerPlayer player, long now) {
		if (!player.onGround() || SolmereThrone.holds(player)) {
			return;
		}
		PathfinderMob by = null;
		double best = STREET * STREET;
		int about = 0;
		for (PathfinderMob mob : Solmeri.in(level)) {
			double d = mob.distanceToSqr(player);
			if (d > STREET * STREET || !free(mob)) {
				continue;
			}
			about++;
			if (d < best && mob.hasLineOfSight(player)) {
				best = d;
				by = mob;
			}
		}
		if (by != null && about >= CROWD) {
			DAYS.put(player.getUUID(), new Day(by.getUUID(), now));
		}
	}

	/** Whether {@code mob} has stopped for someone's first day home, is the one coming over, or is on their way about a child. */
	static boolean leads(ServerLevel level, PathfinderMob mob, long now) {
		if (DAYS.isEmpty() && COMING.isEmpty() || level.dimension() != Solmere.LEVEL) {
			return false;
		}
		for (Map.Entry<UUID, Day> e : DAYS.entrySet()) {
			if (!(level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer player) || mob.distanceTo(player) > STREET * 1.5) {
				continue;
			}
			Day day = e.getValue();
			if (!day.by.equals(mob.getUUID())) {
				if (!free(mob) || mob.distanceTo(player) > STREET || Brawl.flying(mob)) {
					continue;
				}
				mob.getNavigation().stop();
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				return true;
			}
			if (comes(mob, player)) {
				return true;
			}
			if (now >= day.next) {
				day.next = now + BEAT;
				turnsHands(level, mob, player, day, now);
			}
			return true;
		}
		for (Map.Entry<UUID, UUID> e : COMING.entrySet()) {
			if (!e.getValue().equals(mob.getUUID())) {
				continue;
			}
			if (!(level.getPlayerByUUID(e.getKey()) instanceof ServerPlayer player) || !player.isAlive() || mob.distanceTo(player) > COMES * 1.5) {
				COMING.remove(e.getKey());
				return false;
			}
			if (!comes(mob, player)) {
				COMING.remove(e.getKey());
				LEFT.put(e.getKey(), now);
				talk(player, mob);
			}
			return true;
		}
		return false;
	}

	/** {@code mob} makes their way to {@code player}: on foot close by, else over the roofs. False once they stand before them. */
	private static boolean comes(PathfinderMob mob, ServerPlayer player) {
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		double off = mob.distanceTo(player);
		if (off <= FACES) {
			mob.getNavigation().stop();
			return false;
		}
		if (off > 12.0 || Brawl.flying(mob) || !mob.getNavigation().moveTo(player, 0.8)) {
			Brawl.flyTo(mob, player);
		}
		return true;
	}

	private static void turnsHands(ServerLevel level, PathfinderMob mob, ServerPlayer player, Day day, long now) {
		if (day.said < SAYS) {
			Solmeri.say(mob, Component.translatable("talk.jaymospowers.solmeri.home.first." + day.said));
			if (day.said == 1) {
				// (turned to the light)
				SolmereArms.glint(player);
				SolmereArms.glint(mob);
			}
			day.said++;
			return;
		}
		if (day.said == SAYS) {
			String of = said(blood, player);
			Solmeri.say(mob, Component.translatable("talk.jaymospowers.solmeri.home." + (of.equals("islandborn") || of.equals("stayedblood") ? of : "city")));
			day.said++;
			return;
		}
		// (and the street finds its voice again)
		DAYS.remove(player.getUUID());
		player.setAttached(HOME_DAY, now);
		PathfinderMob other = null;
		for (PathfinderMob m : Solmeri.in(level)) {
			if (m != mob && free(m) && m.distanceTo(player) < STREET && (other == null || m.distanceTo(player) < other.distanceTo(player))) {
				other = m;
			}
		}
		if (other != null) {
			Solmeri.say(other, Solmeri.line(other, "home.street", 4));
		}
	}

	// ---- someone who lost a child -----------------------------------------------------------------------------------------

	private static void lost(ServerLevel level, ServerPlayer player, long now, long home) {
		Family family = player.getAttached(FAMILY);
		if (family == null ? now - home < LOST_AFTER : family.stands() != ASKED || now - family.at() < ANSWER_AFTER) {
			return;
		}
		PathfinderMob best = null;
		for (PathfinderMob mob : Solmeri.in(level)) {
			if (free(mob) && mob.distanceTo(player) < COMES && (family == null ? Solmeri.standing(mob) != Solmeri.WARRIOR : family.who().equals(mob.getUUID()))
				&& (best == null || mob.distanceTo(player) < best.distanceTo(player))) {
				best = mob;
			}
		}
		if (best != null) {
			COMING.put(player.getUUID(), best.getUUID());
		}
	}

	/** {@code mob}, who lost a child, speaks to {@code player} of it, if it's them and there's anything to say. True if so. */
	static boolean talk(ServerPlayer player, PathfinderMob mob) {
		if (!born(player) || SolmereVisitors.crossed(player)) {
			return false;
		}
		long now = player.level().getGameTime();
		Family family = player.getAttached(FAMILY);
		if (family == null) {
			Integer home = mob.getAttached(Solmeri.HOME);
			if (home == null || !LEFT.containsKey(player.getUUID()) || player.getAttached(HOME_DAY) == null || !free(mob) || Solmeri.standing(mob) == Solmeri.WARRIOR
				|| now - player.getAttached(HOME_DAY) < LOST_AFTER) {
				return false;
			}
			player.setAttached(FAMILY, new Family(mob.getUUID(), home, ASKED, now));
			ZFighterNpcs.ask(player, mob, Component.translatable("talk.jaymospowers.solmeri.family.ask"), List.of());
			return true;
		}
		if (family.stands() != ASKED || !family.who().equals(mob.getUUID())) {
			return false;
		}
		if (now - family.at() < ANSWER_AFTER) {
			ZFighterNpcs.ask(player, mob, Solmeri.line(mob, "family.today", 2), List.of());
			return true;
		}
		ZFighterNpcs.ask(player, mob, Component.translatable("talk.jaymospowers.solmeri.family.now"), List.of(
			answer(player, mob, family, "yes", YES), answer(player, mob, family, "unsure", UNSURE), answer(player, mob, family, "no", NO)));
		return true;
	}

	private static ZFighterNpcs.Option answer(ServerPlayer player, PathfinderMob mob, Family family, String key, int stands) {
		return ZFighterNpcs.Option.of("talk.jaymospowers.solmeri.family.say." + key, true, () -> {
			player.setAttached(FAMILY, new Family(family.who(), family.home(), stands, player.level().getGameTime()));
			SolmereArms.kindWord(player, mob);
			ZFighterNpcs.ask(player, mob, Component.translatable("talk.jaymospowers.solmeri.family." + key), List.of());
		});
	}

	/** Whether {@code at} is in the house of whoever took {@code player} for their own, and was told yes: nothing there is stolen. */
	static boolean ours(ServerPlayer player, BlockPos at) {
		Family family = player.getAttached(FAMILY);
		return family != null && family.stands() == YES && family.home() >= 0 && family.home() < Solmeri.HOMES.size()
			&& Solmeri.HOMES.get(family.home()).at().closerThan(at, HOUSE);
	}
}
