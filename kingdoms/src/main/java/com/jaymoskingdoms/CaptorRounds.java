package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.BandLeaders;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03), held in a camp's chains: "right now you just wait around till night, doing literally nothing ... maybe
 * the camp coordinates away from the captives, so you have better opportunity to sneak away?"
 * <p>
 * A camp holding a player in chains ({@link StoryHard#shackled}) keeps a day of its own round them. Every few minutes of
 * daylight ({@link #GAP_LEAST} and up to {@link #GAP_MORE} more) the band is called away together, to a spot
 * {@link #GATHER_FROM} blocks from the captive on the far side of the camp ({@link #spot}), for {@link #LAST_LEAST} to
 * {@link #LAST_LEAST} + {@link #LAST_MORE} ticks: one of four rounds ({@link Kind}).
 * <ul>
 * <li><b>Drill</b>: they pair off and spar, blades ringing. A big enough band leaves one on watch ({@link #WATCH_BAND}),
 * who stays by the captives but turns to watch the sparring.</li>
 * <li><b>Knucklebones</b>: they crouch in a ring and dice, shouting over every throw.</li>
 * <li><b>Sharing out</b>: the plunder is split up, and argued over.</li>
 * <li><b>A brawl</b>: two of them square off and the rest crowd round to cheer.</li>
 * </ul>
 * The plan is said aloud {@link #WARN_TICKS} before the call, in the camp's tongue ({@link Speech#say}, {@link Languages}):
 * a captive who speaks it knows what's coming and when; one who doesn't only hears words they don't know, and finds out
 * when the camp walks off. While a round is on:
 * <ul>
 * <li>Those called away don't watch the captives ({@link #away}: {@link CaptiveConduct#watched} passes them over) and,
 * in the din of a drill, a brawl or the dice, a chain beaten on with a rock is hardly heard ({@link #loud},
 * {@link Shackles}).</li>
 * <li>The one on watch sees only what's in front of him ({@link #turned}: {@link Exposure#sees}), and he's turned to the
 * sport.</li>
 * <li>The shackle can be slipped by day, out of sight of anyone ({@link StoryHard}), as it always could by night.</li>
 * </ul>
 * Anyone called away who gets a foe (an alarm, a captive acting up) drops out at once, and a round where blows are struck
 * in earnest is over.
 * <p>
 * A fellow captive can raise a <b>stir</b> for you ({@link PrisonTalk}): they wail and rattle their chain, and the camp's
 * folk near them go over to shout them down for {@link #STIR_TICKS}, facing them ({@link #turned}).
 */
public final class CaptorRounds {
	/** Looked over this often (ticks). */
	static final int EVERY = 10;
	/** Ticks between two rounds: the least, and how much more at most; and before the first, once a captive is held. */
	static final int GAP_LEAST = 20 * 60 * 2, GAP_MORE = 20 * 60 * 3, FIRST_LEAST = 20 * 45, FIRST_MORE = 20 * 60;
	/** How long before the call the plan is said aloud (ticks). */
	static final int WARN_TICKS = 20 * 25;
	/** How long a round lasts (ticks): the least, and how much more at most. */
	static final int LAST_LEAST = 20 * 40, LAST_MORE = 20 * 35;
	/** Rounds start only between these times of day (morning to afternoon), so they're done before supper. */
	static final long DAY_FROM = 1000L, DAY_TO = 10500L;
	/** How far from the captive they gather (blocks), and how far off that they may end up. */
	static final double GATHER_FROM = 22.0;
	/** The camp's folk this near the captive (blocks) are called. */
	static final double BAND = 48.0;
	/** The fewest called that make a round, and the size from which one is left on watch. */
	static final int BAND_LEAST = 2, WATCH_BAND = 4;
	/** Close enough to their place in the ring (blocks). */
	static final double ARRIVE = 1.6;
	/** How big the ring is (blocks): sitting about (dice, sharing out), sparring, round a brawl. */
	static final double RING_CLOSE = 2.2, RING_DRILL = 3.2, RING_BRAWL = 3.8;
	/** Lines: a plan and a call per kind, chatter per kind, and the end. */
	static final int PLAN_LINES = 2, CALL_LINES = 2, CHATTER_LINES = 3, END_LINES = 3, SCOLD_LINES = 3;
	/** How far their words carry (blocks). */
	static final double SPEECH = 28.0;
	/** The chance each look that one of a round says something, and that one swings (drill, brawl) or throws (dice). */
	static final float CHATTER = 0.05F, SWING = 0.25F;
	/** A stir: how long they're at the stirring captive (ticks), how far off they come from (blocks), how close they stand. */
	static final int STIR_TICKS = 20 * 20;
	static final double STIR_FROM = 32.0, STIR_CLOSE = 2.0;

	/** What a round is. */
	enum Kind {
		DRILL, DICE, SHARE, BRAWL;

		String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}

		/** Noisy enough to cover a chain being beaten on. */
		boolean loud() {
			return this != SHARE;
		}
	}

	/** A camp's round: what, where, when, and who's in it. */
	private static final class Round {
		final int camp;
		final Kind kind;
		final Vec3 spot;
		final long startAt, endAt;
		final List<Mob> band = new ArrayList<>();
		@Nullable Mob watch;
		Mob caller;
		boolean called;

		Round(int camp, Kind kind, Vec3 spot, long startAt, long endAt) {
			this.camp = camp;
			this.kind = kind;
			this.spot = spot;
			this.startAt = startAt;
			this.endAt = endAt;
		}

		boolean on(long now) {
			return this.called && now < this.endAt;
		}
	}

	/** A stir a captive raised: who they draw, and till when. */
	private record Stir(Villager captive, List<Mob> crowd, long until) {
	}

	/** Camp → its round (planned or on). */
	private static final Map<Integer, Round> ROUNDS = new HashMap<>();
	/** Camp → the game time its next round is planned for. */
	private static final Map<Integer, Long> NEXT = new HashMap<>();
	/** One called away → their round. */
	private static final Map<Mob, Round> IN = new IdentityHashMap<>();
	/** Stirs going on, and who each drew. */
	private static final List<Stir> STIRS = new ArrayList<>();
	private static final Map<Mob, Stir> STIRRED = new IdentityHashMap<>();

	private CaptorRounds() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CaptorRounds::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ROUNDS.clear();
			NEXT.clear();
			IN.clear();
			STIRS.clear();
			STIRRED.clear();
		});
	}

	// ---- asked by the rest -------------------------------------------------------------------------------------------

	/** {@code m} is off at a round, not watching the captives. */
	static boolean away(Mob m) {
		Round r = IN.get(m);
		return r != null && r.watch != m && r.on(m.level().getGameTime());
	}

	/** {@code m} is busy with a round or a stir (Firesides leaves them be). */
	static boolean busy(Mob m) {
		return IN.containsKey(m) || STIRRED.containsKey(m);
	}

	/** {@code m} is turned to something else (the watch at a round, one at a stir): they see only what's in front of them. */
	static boolean turned(Mob m) {
		Round r = IN.get(m);
		return r != null && r.watch == m && r.on(m.level().getGameTime()) || STIRRED.containsKey(m);
	}

	/** A round is on at {@code player}'s camp. */
	static boolean open(ServerPlayer player) {
		Round r = ROUNDS.get(StoryHard.shackleCamp(player));
		return r != null && r.on(player.level().getGameTime());
	}

	/** A round is on at {@code player}'s camp, and it's a noisy one. */
	static boolean loud(ServerPlayer player) {
		Round r = ROUNDS.get(StoryHard.shackleCamp(player));
		return r != null && r.on(player.level().getGameTime()) && r.kind.loud();
	}

	/** Game ticks till camp {@code camp}'s next round starts (0 while one is on, or about to be), or -1 if none is planned. */
	static long untilNext(int camp, long now) {
		Round r = ROUNDS.get(camp);
		if (r != null) {
			return Math.max(0L, r.startAt - now);
		}
		Long next = NEXT.get(camp);
		return next == null ? -1L : Math.max(0L, next - now);
	}

	/** The kind of camp {@code camp}'s round now or next, if it's already planned. */
	static @Nullable Kind kind(int camp) {
		Round r = ROUNDS.get(camp);
		return r == null ? null : r.kind;
	}

	/** Where camp {@code camp}'s round gathers, if one is planned. */
	static @Nullable Vec3 spot(int camp) {
		Round r = ROUNDS.get(camp);
		return r == null ? null : r.spot;
	}

	/** The one left on watch at camp {@code camp}'s round, if any. */
	static @Nullable Mob watch(int camp) {
		Round r = ROUNDS.get(camp);
		return r == null ? null : r.watch;
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long dayTime = level.getOverworldClockTime() % 24000L;
		java.util.Set<Integer> held = new java.util.HashSet<>();
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (!player.isAlive() || player.isSpectator() || player.level() != level || !StoryHard.shackled(player)) {
				continue;
			}
			int camp = StoryHard.shackleCamp(player);
			if (camp < 0 || !held.add(camp) || ROUNDS.containsKey(camp)) {
				continue;
			}
			long next = NEXT.computeIfAbsent(camp, k -> now + FIRST_LEAST + level.getRandom().nextInt(FIRST_MORE));
			if (now < next - WARN_TICKS || dayTime < DAY_FROM || dayTime > DAY_TO || !CaptiveConduct.behaving(player)) {
				continue;
			}
			plan(level, player, camp, now);
		}
		for (Round r : new ArrayList<>(ROUNDS.values())) {
			step(level, r, now);
		}
		stirs(level, now);
	}

	/** Plans camp {@code camp}'s next round round {@code player}'s shackle, and says it aloud. */
	private static void plan(ServerLevel level, ServerPlayer player, int camp, long now) {
		RandomSource random = level.getRandom();
		Faction f = Factions.get(level.getServer(), camp);
		StoryHard.Shackle shackle = player.getAttached(StoryHard.SHACKLE);
		if (f == null || shackle == null) {
			NEXT.put(camp, now + GAP_LEAST);
			return;
		}
		BlockPos at = shackle.at();
		Camps.CampData data = Camps.all(level.getServer()).get(Integer.toString(camp));
		BlockPos center = data != null ? data.center() : f.seat();
		Vec3 spot = spot(level, at, center, random);
		List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(at).inflate(BAND), m -> fit(m, f));
		if (spot == null || band.size() < BAND_LEAST) {
			NEXT.put(camp, now + GAP_LEAST + random.nextInt(GAP_MORE));
			return;
		}
		Kind kind = Kind.values()[random.nextInt(Kind.values().length)];
		long start = now + WARN_TICKS;
		Round r = new Round(camp, kind, spot, start, start + LAST_LEAST + random.nextInt(LAST_MORE));
		r.band.addAll(band);
		if (kind == Kind.DRILL && band.size() >= WATCH_BAND) {
			// (one stays on watch: whoever's nearest the captives)
			Mob nearest = null;
			for (Mob m : band) {
				if (nearest == null || m.distanceToSqr(Vec3.atCenterOf(at)) < nearest.distanceToSqr(Vec3.atCenterOf(at))) {
					nearest = m;
				}
			}
			r.watch = nearest;
		}
		Mob caller = band.get(random.nextInt(band.size()));
		for (Mob m : band) {
			if (BandLeaders.isLeader(m)) {
				caller = m;
				break;
			}
		}
		r.caller = caller;
		for (Mob m : band) {
			IN.put(m, r);
		}
		ROUNDS.put(camp, r);
		// (the plan, said aloud: a captive who speaks the camp's tongue knows what's coming)
		say(level, caller, "plan." + kind.key() + "." + random.nextInt(PLAN_LINES), Speech.WHITE);
	}

	/** One look at a round: the call, everyone to their place, and what they do there; then it's over. */
	private static void step(ServerLevel level, Round r, long now) {
		RandomSource random = level.getRandom();
		Faction f = Factions.get(level.getServer(), r.camp);
		boolean fight = false;
		for (Mob m : new ArrayList<>(r.band)) {
			if (f == null || !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || m.level() != level) {
				drop(r, m);
			} else if (m.getTarget() != null || Comrades.target(m) != null) {
				fight = true;
				drop(r, m);
			}
		}
		if (f == null || r.band.isEmpty() || now >= r.endAt || fight && r.called) {
			end(level, r, now, fight);
			return;
		}
		if (now < r.startAt) {
			return;
		}
		if (!r.called) {
			r.called = true;
			Mob caller = r.band.contains(r.caller) ? r.caller : r.band.getFirst();
			say(level, caller, "call." + r.kind.key() + "." + random.nextInt(CALL_LINES), Speech.YELLOW);
			level.playSound(null, caller.getX(), caller.getY(), caller.getZ(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.6F, 0.7F);
		}
		List<Mob> ring = new ArrayList<>(r.band);
		ring.remove(r.watch);
		for (int i = 0; i < ring.size(); i++) {
			Mob m = ring.get(i);
			Vec3 place = place(r, i, ring.size());
			if (!walk(m, place, now)) {
				continue;
			}
			act(level, r, m, i, ring, random);
		}
		if (r.watch != null) {
			// the one on watch keeps his post, but he's turned to the sport
			r.watch.getNavigation().stop();
			r.watch.getLookControl().setLookAt(r.spot.x, r.spot.y + 1.0, r.spot.z, 30.0F, 30.0F);
		}
		if (!ring.isEmpty() && random.nextFloat() < CHATTER) {
			Mob m = ring.get(random.nextInt(ring.size()));
			if (m.position().distanceToSqr(r.spot) < 49.0) {
				say(level, m, "chatter." + r.kind.key() + "." + random.nextInt(CHATTER_LINES), Speech.WHITE);
			}
		}
	}

	/** Where the {@code i}th of {@code n} in the ring stands. */
	private static Vec3 place(Round r, int i, int n) {
		if (r.kind == Kind.BRAWL && i < 2) {
			// the two squaring off, in the middle
			return r.spot.add(i == 0 ? 1.0 : -1.0, 0.0, 0.0);
		}
		int k = r.kind == Kind.BRAWL ? i - 2 : i, of = r.kind == Kind.BRAWL ? Math.max(1, n - 2) : n;
		double radius = r.kind == Kind.DRILL ? RING_DRILL : r.kind == Kind.BRAWL ? RING_BRAWL : RING_CLOSE;
		double a = Mth.TWO_PI * k / Math.max(1, of);
		return r.spot.add(Math.cos(a) * radius, 0.0, Math.sin(a) * radius);
	}

	/** Walks {@code m} toward {@code to}; true once they're there. */
	private static boolean walk(Mob m, Vec3 to, long now) {
		if (m.position().distanceToSqr(to) <= ARRIVE * ARRIVE) {
			m.getNavigation().stop();
			return true;
		}
		m.setShiftKeyDown(false);
		if (m.getNavigation().isDone() || m.level().getServer().getTickCount() % 40L == 0L) {
			m.getNavigation().moveTo(to.x, to.y, to.z, 0.7);
		}
		return false;
	}

	/** What {@code m} does at the round, in their place. */
	private static void act(ServerLevel level, Round r, Mob m, int i, List<Mob> ring, RandomSource random) {
		switch (r.kind) {
			case DRILL -> {
				// sparring partners face each other (pairs round the ring); an odd one out watches
				Mob partner = i % 2 == 0 ? i + 1 < ring.size() ? ring.get(i + 1) : null : ring.get(i - 1);
				if (partner == null) {
					m.getLookControl().setLookAt(r.spot.x, r.spot.y + 1.0, r.spot.z);
					return;
				}
				m.getLookControl().setLookAt(partner);
				if (random.nextFloat() < SWING) {
					m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, m.getX(), m.getY(), m.getZ(), random.nextBoolean() ? SoundEvents.PLAYER_ATTACK_SWEEP : SoundEvents.SHIELD_BLOCK.value(),
						SoundSource.NEUTRAL, 0.6F, 0.9F + random.nextFloat() * 0.3F);
				}
			}
			case DICE, SHARE -> {
				m.setShiftKeyDown(true);
				m.getLookControl().setLookAt(r.spot.x, r.spot.y, r.spot.z);
				if (r.kind == Kind.DICE && random.nextFloat() < SWING * 0.4F) {
					m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, r.spot.x, r.spot.y, r.spot.z, SoundEvents.BONE_BLOCK_HIT, SoundSource.NEUTRAL, 0.7F, 1.4F + random.nextFloat() * 0.3F);
				}
			}
			case BRAWL -> {
				if (i < 2 && ring.size() > 1) {
					Mob other = ring.get(1 - i);
					m.getLookControl().setLookAt(other);
					if (random.nextFloat() < SWING) {
						// fists, for show: nobody is hurt
						m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
						level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.PLAYER_ATTACK_WEAK, SoundSource.NEUTRAL, 0.8F, 0.8F);
					}
				} else {
					m.getLookControl().setLookAt(r.spot.x, r.spot.y + 1.0, r.spot.z);
				}
			}
		}
	}

	/** The round's over (or broken up by a fight): everyone up and back to the day; the next is planned. */
	private static void end(ServerLevel level, Round r, long now, boolean fight) {
		ROUNDS.remove(r.camp);
		for (Mob m : new ArrayList<>(r.band)) {
			drop(r, m);
		}
		NEXT.put(r.camp, now + GAP_LEAST + level.getRandom().nextInt(GAP_MORE));
		if (!fight && r.called && r.caller != null && r.caller.isAlive() && !Downed.isDowned(r.caller)) {
			say(level, r.caller, "end." + level.getRandom().nextInt(END_LINES), Speech.WHITE);
		}
		if (!fight && r.called && r.kind == Kind.SHARE) {
			// ((Andy, 2026-12-03) after a share-out, a drinking night: CampNights)
			CampNights.sharedOut(level, r.camp);
		}
	}

	private static void drop(Round r, Mob m) {
		r.band.remove(m);
		IN.remove(m);
		m.setShiftKeyDown(false);
		if (r.watch == m) {
			r.watch = null;
		}
	}

	/** One of camp {@code f}'s folk who can be called away: up, about, not fighting nor wanted elsewhere. */
	private static boolean fit(Mob m, Faction f) {
		return m.isAlive() && !m.isRemoved() && !m.isBaby() && !m.isNoAi() && !m.isSleeping() && !Downed.isDowned(m) && !Captives.bound(m)
			&& Temperaments.humanoid(m) && m.getTarget() == null && Comrades.target(m) == null && !Comrades.busy(m) && !CampSuppers.eating(m)
			&& !IN.containsKey(m) && !STIRRED.containsKey(m) && !HuntingParties.out(m) && !CampPosts.away(m) && (Captors.ofCamp(m, f) || ("f:" + f.id()).equals(Comrades.side(m)));
	}

	/**
	 * Where a round gathers: {@link #GATHER_FROM} blocks from the captive at {@code at}, away across the camp from them
	 * (from the captive through {@code center}, or any way if they're held at its middle), on open standing ground no
	 * higher or lower than a few blocks. Null if there's nowhere.
	 */
	static @Nullable Vec3 spot(ServerLevel level, BlockPos at, BlockPos center, RandomSource random) {
		double dx = center.getX() - at.getX(), dz = center.getZ() - at.getZ();
		double len = Math.sqrt(dx * dx + dz * dz);
		double base = len < 4.0 ? random.nextDouble() * Mth.TWO_PI : Math.atan2(dz, dx);
		double[] dists = {GATHER_FROM, GATHER_FROM - 4.0, GATHER_FROM + 4.0, GATHER_FROM - 8.0};
		double[] turns = {0.0, 0.5, -0.5, 1.0, -1.0};
		for (double dist : dists) {
			for (double turn : turns) {
				double a = base + turn;
				int x = Mth.floor(at.getX() + 0.5 + Math.cos(a) * dist), z = Mth.floor(at.getZ() + 0.5 + Math.sin(a) * dist);
				if (!Loaded.made(level, new BlockPos(x, at.getY(), z))) {
					continue;
				}
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
				BlockPos p = new BlockPos(x, y, z);
				if (Math.abs(y - at.getY()) > 6) {
					continue;
				}
				BlockState here = level.getBlockState(p), below = level.getBlockState(p.below());
				if ((here.isAir() || here.canBeReplaced()) && here.getFluidState().isEmpty() && below.getFluidState().isEmpty()
					&& below.isFaceSturdy(level, p.below(), Direction.UP)) {
					return Vec3.atBottomCenterOf(p);
				}
			}
		}
		return null;
	}

	// ---- a stir ------------------------------------------------------------------------------------------------------

	/**
	 * A fellow captive raises a stir ({@link PrisonTalk}): {@code captive} wails and rattles their chain, and camp {@code camp}'s
	 * folk within {@link #STIR_FROM} who aren't off at a round go to shout them down. True if anyone came.
	 */
	static boolean stir(ServerLevel level, Villager captive, int camp) {
		return stir(level, captive, camp, STIR_TICKS);
	}

	/** As above, for {@code ticks} (a breakout's scene, all the captives at once, goes on longer: {@link PrisonTalk}). */
	static boolean stir(ServerLevel level, Villager captive, int camp, int ticks) {
		Faction f = Factions.get(level.getServer(), camp);
		if (f == null) {
			return false;
		}
		List<Mob> crowd = level.getEntitiesOfClass(Mob.class, captive.getBoundingBox().inflate(STIR_FROM), m -> fit(m, f));
		Speech.say(level, captive, net.minecraft.network.chat.Component.translatable("hail.jaymoskingdoms.prison.wail." + level.getRandom().nextInt(PrisonTalk.LINES)),
			Speech.YELLOW, SPEECH);
		level.playSound(null, captive.getX(), captive.getY(), captive.getZ(), SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 1.2F, 0.8F);
		level.playSound(null, captive.getX(), captive.getY(), captive.getZ(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 0.9F);
		if (crowd.isEmpty()) {
			return false;
		}
		Stir s = new Stir(captive, crowd, level.getGameTime() + ticks);
		STIRS.add(s);
		for (Mob m : crowd) {
			STIRRED.put(m, s);
		}
		return true;
	}

	private static void stirs(ServerLevel level, long now) {
		RandomSource random = level.getRandom();
		for (var it = STIRS.iterator(); it.hasNext();) {
			Stir s = it.next();
			s.crowd.removeIf(m -> {
				boolean gone = !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || m.getTarget() != null || Comrades.target(m) != null;
				if (gone) {
					STIRRED.remove(m);
				}
				return gone;
			});
			if (now >= s.until || s.crowd.isEmpty() || !s.captive.isAlive() || !Captives.bound(s.captive)) {
				for (Mob m : s.crowd) {
					STIRRED.remove(m);
				}
				it.remove();
				continue;
			}
			for (int i = 0; i < s.crowd.size(); i++) {
				Mob m = s.crowd.get(i);
				double a = Mth.TWO_PI * i / s.crowd.size();
				Vec3 by = s.captive.position().add(Math.cos(a) * STIR_CLOSE, 0.0, Math.sin(a) * STIR_CLOSE);
				if (walk(m, by, now)) {
					m.getLookControl().setLookAt(s.captive);
					if (random.nextFloat() < 0.04F) {
						say(level, m, "scold." + random.nextInt(SCOLD_LINES), Speech.RED);
						m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					}
				} else {
					m.getLookControl().setLookAt(s.captive);
				}
			}
		}
	}

	private static void say(ServerLevel level, Mob speaker, String key, int color) {
		// (in the camp's tongue: words they don't know for a captive who doesn't speak it; an orc's and a goblin's in their own way)
		Speech.say(level, speaker, Dialects.trShared(speaker, "speech.jaymoskingdoms.rounds." + key), color, SPEECH);
	}
}
