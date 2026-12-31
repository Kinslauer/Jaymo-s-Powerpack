package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;

/**
 * Who a downed player fought, so their foes don't get them up. Andy (2026-12-18): "These npcs, and many others are
 * hostile, but they get me back up after downing. why is that?" (a settlement's folk tended any downed player their
 * temperament let them, foes or not: {@link Downed}'s helpers only had to have let go of them as a target). His picks:
 * <ul>
 * <li>r1: nobody from the side that downed you comes to get you up while that side is still hostile: not anyone who hit you
 * or whom you hit in this fight, not anyone who fought beside them (the same {@link Comrades#side}: a squad, a camp, a
 * realm's guards), and not anyone who just robbed you ({@link Muggings}). Others still come by temperament.</li>
 * <li>r2: a kindhearted one from that side never comes while the fight is on; once it's been calm for {@link #CALM} with
 * none of theirs fighting near, they may come back and patch you up, with a line that shows it costs them, and their side
 * scolds them for it.</li>
 * <li>r3: foes get a foe's line by temperament as you go down, not the worried ones ({@link TemperamentWays}).</li>
 * </ul>
 * A fight is forgotten {@link #FORGET} after the last blow either way.
 */
final class DownedFoes {
	/** Calm this long (ticks) with none of theirs fighting near, a kindhearted foe may come; forgotten this long after. */
	static final long CALM = 20L * 60, FORGET = 20L * 60 * 5;
	/** A blow this recent counts toward the fight when it's looked at (ticks). */
	static final int BLOW_TICKS = 200;
	/** Their side's fighters this near the downed one keep the fight on (blocks); a nameless "town" guard counts this near. */
	static final double SIDE_NEAR = 32.0;
	/** One of their side this near the one who came scolds them (blocks). */
	static final double SCOLD_NEAR = 16.0;
	static final int LINES = 3;

	/** Player → who they fought → when last; player → whose side → when last. */
	private static final Map<UUID, Map<UUID, Long>> FOES = new HashMap<>();
	private static final Map<UUID, Map<String, Long>> SIDES = new HashMap<>();

	private DownedFoes() {
	}

	static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((victim, source, base, taken, blocked) -> {
			if (!(victim.level() instanceof ServerLevel level)) {
				return;
			}
			if (victim instanceof ServerPlayer p && source.getEntity() instanceof LivingEntity by && !(by instanceof Player)) {
				note(p, by, level.getGameTime());
			} else if (source.getEntity() instanceof ServerPlayer p && !(victim instanceof Player) && victim instanceof Mob) {
				note(p, victim, level.getGameTime());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(DownedFoes::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FOES.clear();
			SIDES.clear();
		});
	}

	/** {@code player} and {@code foe} traded a blow (or {@code foe} robbed them) at {@code now}. */
	static void note(ServerPlayer player, LivingEntity foe, long now) {
		String side = Comrades.side(foe);
		if (side.equals("p:" + player.getUUID())) {
			// (their own companion, struck by mistake, is no foe)
			return;
		}
		FOES.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).put(foe.getUUID(), now);
		SIDES.computeIfAbsent(player.getUUID(), k -> new HashMap<>()).put(side, now);
	}

	/** {@code mugger} went through downed {@code player}'s things. */
	static void robbed(ServerPlayer player, LivingEntity mugger) {
		note(player, mugger, mugger.level().getGameTime());
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 200 != 0) {
			return;
		}
		long now = Factions.level(server).getGameTime();
		for (Iterator<Map<UUID, Long>> it = FOES.values().iterator(); it.hasNext();) {
			Map<UUID, Long> m = it.next();
			m.values().removeIf(at -> now - at > FORGET);
			if (m.isEmpty()) {
				it.remove();
			}
		}
		for (Iterator<Map<String, Long>> it = SIDES.values().iterator(); it.hasNext();) {
			Map<String, Long> m = it.next();
			m.values().removeIf(at -> now - at > FORGET);
			if (m.isEmpty()) {
				it.remove();
			}
		}
	}

	/** When {@code who} (or their side) last fought {@code player}, or -1 if they haven't, within {@link #FORGET}. */
	private static long last(LivingEntity who, ServerPlayer player, long now) {
		long last = -1L;
		Long mine = FOES.getOrDefault(player.getUUID(), Map.of()).get(who.getUUID());
		if (mine != null) {
			last = mine;
		}
		if (player.getLastHurtByMob() == who && player.tickCount - player.getLastHurtByMobTimestamp() <= BLOW_TICKS) {
			// (the blow that put them down, should it not have landed as damage)
			last = now;
		}
		String side = Comrades.side(who);
		Long theirs = SIDES.getOrDefault(player.getUUID(), Map.of()).get(side);
		if (theirs != null && sideCounts(who, player, side)) {
			last = Math.max(last, theirs);
		}
		return last >= 0L && now - last <= FORGET ? last : -1L;
	}

	/**
	 * Whether {@code who} counts as one of {@code side} in a fight with {@code player}: a realm's, a camp's or a band's
	 * people always; of the nameless "town" (guards and folk of no realm), only a guard near the fight.
	 */
	private static boolean sideCounts(LivingEntity who, ServerPlayer player, String side) {
		if (side.equals("town")) {
			return Downed.isGuard(who) && who.distanceTo(player) <= SIDE_NEAR;
		}
		// (a kind of creature, not a band: only those near the fight)
		return !side.startsWith("t:") && !side.equals("illager") || who.distanceTo(player) <= SIDE_NEAR;
	}

	/** {@code who} is on the side that fought {@code player} (they, or one of theirs, traded blows with them lately). */
	static boolean foe(LivingEntity who, ServerPlayer player) {
		return last(who, player, who.level().getGameTime()) >= 0L;
	}

	/**
	 * Whether {@code who}'s side's fight with {@code player} is still on: a blow within {@link #CALM}, or one of theirs near
	 * still fighting.
	 */
	static boolean fightOn(ServerLevel level, LivingEntity who, ServerPlayer player) {
		long now = level.getGameTime();
		long last = last(who, player, now);
		if (last < 0L) {
			return false;
		}
		if (now - last < CALM) {
			return true;
		}
		String side = Comrades.side(who);
		return !level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(SIDE_NEAR),
			m -> m != who && Comrades.fighter(m) && side.equals(Comrades.side(m))).isEmpty();
	}

	/**
	 * Whether {@code who} keeps away from downed {@code player} (Downed's helpers): one of the side that downed them, unless
	 * kindhearted and the fight has been over a while (r2).
	 */
	static boolean keepsAway(ServerLevel level, LivingEntity who, ServerPlayer player) {
		if (!foe(who, player)) {
			return false;
		}
		return !Temperaments.is(who, Temperaments.Temperament.KINDHEARTED) || fightOn(level, who, player);
	}

	/**
	 * A kindhearted foe ({@code helper}) comes to get {@code player} up after all: they say it costs them, and the nearest of
	 * their side scolds them for it.
	 */
	static void comesAnyway(ServerLevel level, LivingEntity helper, ServerPlayer player) {
		Speech.sayTo(level, helper, player, Dialects.trShared(helper, "downed.jaymoskingdoms.foe_helps." + level.getRandom().nextInt(LINES)),
			Speech.WHITE);
		String side = Comrades.side(helper);
		Mob scold = null;
		double best = Double.MAX_VALUE;
		for (Mob m : level.getEntitiesOfClass(Mob.class, helper.getBoundingBox().inflate(SCOLD_NEAR),
			m -> m != helper && m.isAlive() && !m.isBaby() && Temperaments.humanoid(m) && !Downed.isDowned(m) && side.equals(Comrades.side(m)))) {
			double d = m.distanceToSqr(helper);
			if (d < best) {
				best = d;
				scold = m;
			}
		}
		if (scold != null) {
			scold.getLookControl().setLookAt(helper);
			Speech.say(level, scold, Dialects.trShared(scold, "downed.jaymoskingdoms.foe_scold." + level.getRandom().nextInt(LINES), name(helper)),
				Speech.RED, SCOLD_NEAR);
		}
	}

	private static Component name(LivingEntity who) {
		return Component.literal(CharacterNames.nameOf(who).getString());
	}

	/** (r3) The key set a foe of downed {@code player} says as they go down, for temperament {@code t}. */
	static String downedLine(Temperaments.Temperament t) {
		return "downed_foe." + t.key();
	}
}
