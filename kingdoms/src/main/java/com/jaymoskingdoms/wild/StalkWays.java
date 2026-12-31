package com.jaymoskingdoms.wild;

import com.jaymoskingdoms.monsters.MonsterWays;
import com.jaymoskingdoms.creatures.Shadow;
import com.jaymoskingdoms.creatures.Troll;
import com.jaymoskingdoms.monsters.corpse.GraveGnawer;
import java.util.HashMap;
import java.util.Iterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.LightLayer;

/**
 * Andy's monster picks s1 and s3 (2026-12-17, from the Assassin's Creed AI video: "stalking like mobs like the wolves and
 * big cats"). Our own night things join the stalkers ({@link WolfStalkers}, the {@code jaymoskingdoms:stalkers} tag), each
 * its own way:
 * <ul>
 * <li><b>Grave-gnawer packs</b> circle at the edge of your light, in the dark ({@link #spot}, {@link #ringFloor}), test you
 * with one ({@link #feint}: it runs in, snaps, and breaks off), then rush together.</li>
 * <li><b>Shadows</b> follow just past your light, never stepping into it, and strike when it gutters ({@link #mayRush},
 * {@link #guttered}): while you carry a light or stand in a lamp's, they wait.</li>
 * <li><b>Trolls</b> shadow you through the trees from cover (trunks and leaves count most), and only one that has a quarrel
 * with you ({@code Troll#quarrelsWith}) stalks you at all.</li>
 * </ul>
 * They stalk at any hour (they are the night's own: no full belly holds them back), and like the beasts they stay off the
 * stealth eye unless you can feel them (s2). (s3) You can tell you're stalked by sound only, never text, for every stalker:
 * a twig snapping as one shifts its cover ({@link #SNAP}), breathing close by when you can't see it ({@link #BREATH}), and,
 * with more than one on you, a far-off call answered closer ({@link #CALLS}).
 */
public final class StalkWays {
	/** A light counts as on when it is this bright (a torch, a lantern); a shadow keeps this far past its edge. */
	static final int LIGHT_ON = Shadow.LAMP_LIGHT;
	static final double PAST_LIGHT = 1.5;
	/** A shadow whose quarry's light goes out within this many blocks strikes at once. */
	static final double GUTTER_STRIKE = 16.0;
	/** A gnawer's spot at most this lit (block light) is dark enough to circle in. */
	static final int DARK = 4;
	/** The feint: how long the tester runs in (ticks), how long the pack waits after it before the rush, how long it counts. */
	static final int FEINT_TICKS = 30, AFTER_FEINT = 100, TESTED_FOR = 1200;
	/** Sounds: breathing within this many blocks when it isn't seen, twigs within this many, and how often each may come. */
	static final double BREATH = 8.0, SNAP = 20.0;
	static final int BREATH_AGAIN = 160, SNAP_AGAIN = 300, CALLS_MIN = 900, CALLS_MAX = 1800, ANSWER_MIN = 30, ANSWER_MAX = 60;
	/** A pack's far-off call is from at least this far. */
	static final double CALLS = 16.0;

	private static final Map<Mob, Long> FEINTS = new WeakHashMap<>();
	private static final Map<UUID, Long> TESTED = new HashMap<>();
	private static final Map<Mob, Boolean> LIT = new WeakHashMap<>();
	private static final Map<Mob, Long> TOLD = new WeakHashMap<>();
	/** Per quarry: when the next call may come, and the one that answers it and when. */
	private static final Map<UUID, Long> NEXT_CALL = new HashMap<>();
	private static final Map<UUID, Answer> ANSWERS = new HashMap<>();

	private record Answer(Mob by, long at) {
	}

	private StalkWays() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StalkWays::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FEINTS.clear();
			TESTED.clear();
			NEXT_CALL.clear();
			ANSWERS.clear();
		});
	}

	/** One of our own night things that stalks its own way. */
	public static boolean ours(Mob mob) {
		return mob instanceof GraveGnawer || mob instanceof Shadow || mob instanceof Troll;
	}

	/** For {@link WolfStalkers#quarry}: whether one of ours would stalk {@code player} (a troll only one it quarrels with). */
	static boolean quarry(Mob mob, Player player) {
		return !(mob instanceof Troll troll) || troll.quarrelsWith(player);
	}

	/** Whether {@code player}'s light is on: a light carried, or a lamp's where they stand. */
	static boolean lightOn(Player player) {
		if (player instanceof ServerPlayer sp && MonsterWays.held(sp) >= LIGHT_ON) {
			return true;
		}
		return player.level().getBrightness(LightLayer.BLOCK, player.blockPosition().above()) >= LIGHT_ON;
	}

	/** How far out its light reaches from {@code player} (blocks it lights to {@link #LIGHT_ON}), 0 with none carried. */
	static double reach(Player player) {
		return player instanceof ServerPlayer sp ? Math.max(0, MonsterWays.held(sp) - LIGHT_ON + 1) : 0.0;
	}

	/** The nearest a gnawer or a shadow keeps to {@code quarry}: just past the edge of their light. */
	static double ringFloor(Mob mob, Player quarry) {
		if (!(mob instanceof GraveGnawer) && !(mob instanceof Shadow)) {
			return 0.0;
		}
		double r = reach(quarry);
		return r <= 0.0 ? 0.0 : r + PAST_LIGHT;
	}

	/**
	 * What a spot at {@code feet} is worth to {@code mob} stalking {@code quarry}, on top of the wolves' own weighing; negative
	 * infinity for a spot it won't take (a shadow in light).
	 */
	static double spot(ServerLevel level, Mob mob, Player quarry, BlockPos feet) {
		if (mob instanceof Shadow) {
			if (MonsterWays.lit(level, feet) || net.minecraft.world.phys.Vec3.atBottomCenterOf(feet).distanceTo(quarry.position()) <= reach(quarry) + PAST_LIGHT) {
				return Double.NEGATIVE_INFINITY;
			}
			return 0.0;
		}
		if (mob instanceof GraveGnawer) {
			return level.getBrightness(LightLayer.BLOCK, feet) <= DARK ? 2.0 : -1.0;
		}
		if (mob instanceof Troll) {
			double s = 0.0;
			for (Direction d : Direction.Plane.HORIZONTAL) {
				if (level.getBlockState(feet.relative(d)).is(BlockTags.LOGS) || level.getBlockState(feet.relative(d).above()).is(BlockTags.LOGS)) {
					s = 2.5;
					break;
				}
			}
			for (int up = 2; up <= 4; up++) {
				if (level.getBlockState(feet.above(up)).is(BlockTags.LEAVES)) {
					return s + 1.0;
				}
			}
			return s;
		}
		return 0.0;
	}

	/** Whether {@code s}'s stalker may break cover now: a shadow only while its quarry's light is out. */
	static boolean mayRush(WolfStalkers.Stalk s, Player quarry) {
		return !(s.wolf instanceof Shadow) || !lightOn(quarry);
	}

	/** (A shadow) Whether its quarry's light has just gone out with it near enough to strike. */
	static boolean guttered(WolfStalkers.Stalk s, Player quarry, double d) {
		if (!(s.wolf instanceof Shadow)) {
			return false;
		}
		boolean on = lightOn(quarry);
		Boolean was = LIT.put(s.wolf, on);
		return was != null && was && !on && d <= GUTTER_STRIKE;
	}

	/**
	 * (A grave-gnawer) Instead of the rush: the first time a pack would rush {@code quarry}, one tests them, running in and
	 * breaking off; the rest wait. True if the rush is put off (the test is on, or only just over).
	 */
	static boolean feint(ServerLevel level, WolfStalkers.Stalk s, Player quarry) {
		if (!(s.wolf instanceof GraveGnawer)) {
			return false;
		}
		long now = level.getGameTime();
		Long tested = TESTED.get(quarry.getUUID());
		if (tested != null && now - tested < TESTED_FOR) {
			// tested already: the pack comes, once the tester is back
			return now - tested < AFTER_FEINT;
		}
		TESTED.put(quarry.getUUID(), now);
		s.rushed = true;
		WolfStalkers.unhush(s.wolf);
		s.wolf.setTarget(quarry);
		s.wolf.addEffect(new MobEffectInstance(MobEffects.SPEED, FEINT_TICKS, 1, false, false));
		s.wolf.getNavigation().moveTo(quarry, WolfStalkers.RUSH_SPEED);
		s.wolf.playAmbientSound();
		FEINTS.put(s.wolf, now + FEINT_TICKS);
		return true;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		TESTED.values().removeIf(t -> now - t > TESTED_FOR);
		for (Iterator<Map.Entry<Mob, Long>> it = FEINTS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Long> e = it.next();
			Mob gnawer = e.getKey();
			long t = gnawer.level().getGameTime();
			if (!gnawer.isAlive()) {
				it.remove();
				continue;
			}
			WolfStalkers.Stalk s = WolfStalkers.stalk(gnawer);
			Player quarry = s == null ? null : gnawer.level().getPlayerByUUID(s.quarry);
			if (s != null && quarry != null && gnawer.getLastHurtByMob() == quarry && gnawer.level() instanceof ServerLevel level) {
				// struck while it tested: no more testing, the pack comes now
				it.remove();
				TESTED.put(quarry.getUUID(), t - AFTER_FEINT);
				WolfStalkers.rush(level, s, quarry);
				continue;
			}
			if (t >= e.getValue()) {
				// the test is done: it breaks off back to the ring, and stalks on (WolfStalkers.sniff)
				it.remove();
				gnawer.setTarget(null);
				gnawer.removeEffect(MobEffects.SPEED);
				gnawer.getNavigation().stop();
				if (s != null) {
					s.rushed = false;
					s.ring = WolfStalkers.RING_FAR;
					s.since = t;
					WolfStalkers.hush(gnawer);
				}
			}
		}
		calls(server, now);
	}

	// ---- the sounds of being stalked -----------------------------------------------------------------------------------

	/** (s3) Each stalk's own tells: breathing close when unseen, a twig as it shifts its cover. */
	static void tell(ServerLevel level, WolfStalkers.Stalk s, Player quarry, double d, boolean seen, long now) {
		Long next = TOLD.get(s.wolf);
		if (next != null && now < next) {
			return;
		}
		Mob m = s.wolf;
		if (d <= BREATH && !seen && level.getRandom().nextInt(8) == 0) {
			float pitch = (m instanceof Shadow ? 0.4F : m instanceof Troll ? 0.45F : 0.6F) + level.getRandom().nextFloat() * 0.1F;
			level.playSound(null, m.getX(), m.getEyeY(), m.getZ(), SoundEvents.HORSE_BREATHE, SoundSource.HOSTILE, 0.35F, pitch);
			TOLD.put(m, now + BREATH_AGAIN + level.getRandom().nextInt(BREATH_AGAIN));
		} else if (d <= SNAP && !m.getNavigation().isDone() && !(m instanceof Shadow) && level.getRandom().nextInt(30) == 0) {
			level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.BAMBOO_SAPLING_BREAK, SoundSource.HOSTILE, 0.6F,
				1.6F + level.getRandom().nextFloat() * 0.3F);
			TOLD.put(m, now + SNAP_AGAIN + level.getRandom().nextInt(SNAP_AGAIN));
		}
	}

	/** (s3) With two or more on a player: now and then the farthest calls, and a little after the nearest answers. */
	private static void calls(MinecraftServer server, long now) {
		for (Iterator<Map.Entry<UUID, Answer>> it = ANSWERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Answer> e = it.next();
			if (now >= e.getValue().at) {
				it.remove();
				Mob by = e.getValue().by;
				if (by.isAlive() && WolfStalkers.stalking(by)) {
					voice(by);
				}
			}
		}
		Map<UUID, List<WolfStalkers.Stalk>> by = new HashMap<>();
		for (WolfStalkers.Stalk s : WolfStalkers.stalks()) {
			if (!s.rushed && s.wolf.isAlive()) {
				by.computeIfAbsent(s.quarry, q -> new ArrayList<>()).add(s);
			}
		}
		NEXT_CALL.keySet().retainAll(by.keySet());
		for (Map.Entry<UUID, List<WolfStalkers.Stalk>> e : by.entrySet()) {
			List<WolfStalkers.Stalk> pack = e.getValue();
			if (pack.size() < 2 || ANSWERS.containsKey(e.getKey())) {
				continue;
			}
			Long next = NEXT_CALL.get(e.getKey());
			if (next == null) {
				NEXT_CALL.put(e.getKey(), now + CALLS_MIN / 2);
				continue;
			}
			if (now < next) {
				continue;
			}
			Player quarry = server.getPlayerList().getPlayer(e.getKey());
			if (quarry == null) {
				continue;
			}
			WolfStalkers.Stalk far = null, near = null;
			for (WolfStalkers.Stalk s : pack) {
				if (s.wolf.level() != quarry.level()) {
					continue;
				}
				double d = s.wolf.distanceToSqr(quarry);
				if (far == null || d > far.wolf.distanceToSqr(quarry)) {
					far = s;
				}
				if (near == null || d < near.wolf.distanceToSqr(quarry)) {
					near = s;
				}
			}
			var random = quarry.getRandom();
			NEXT_CALL.put(e.getKey(), now + CALLS_MIN + random.nextInt(CALLS_MAX - CALLS_MIN));
			if (far == null || near == null || far == near || far.wolf.distanceTo(quarry) < CALLS) {
				continue;
			}
			voice(far.wolf);
			ANSWERS.put(e.getKey(), new Answer(near.wolf, now + ANSWER_MIN + random.nextInt(ANSWER_MAX - ANSWER_MIN)));
		}
	}

	/** {@code mob}'s own call, even while it's hushed for the stalk. */
	private static void voice(Mob mob) {
		boolean hushed = mob.isSilent();
		mob.setSilent(false);
		mob.playAmbientSound();
		mob.setSilent(hushed);
	}
}
