package com.jaymoskingdoms;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;

/**
 * Andy's pick m4 (2026-12-16: "they should also use any of the various moves so you can learn them for your moveset"):
 * unarmed fighters and brawlers box in a style and teach it. A fighting person with an empty main hand ({@link
 * FightStances#person}) throws its plain blows ({@link MobCombat#plainBlow}) as a boxer of its style, the one a pit
 * fighter of its people boxes ({@link Watching#pitStyle}: the Emberborn inside, the Stoneborn at range, Earthlings on the
 * counter), down that style's string as the pit's fighters throw it ({@link #punchOf}). Watchers see it through Powers'
 * boxing poses, as a pit fighter's ({@link FightPit#BOXER}, drawn by {@code PitBoxerPose}). Each punch is told to Powers'
 * ledger as it starts and as it lands ({@code box:} keys, {@link Watching#sawBoxing}), so seeing, blocking and stopping a
 * brawler's punches teaches the style. The pose comes off {@link #STALE} ticks after its last punch. Only with Powers'
 * boxing; pit fighters on the card keep the pit's own.
 */
public final class StreetBoxers {
	/** Marks a boxer this class put the pose on (the pit's own fighters carry none). */
	static final String TAG = "jaymoskingdoms.street_boxer";
	/** Ticks after its last punch that a boxer's pose comes off; how often (ticks) they're looked at. */
	static final int STALE = 100, LOOK_EVERY = 20;

	/** A boxer: its last punch's blow (game time), its place in its style's string, and the punch to show at {@code showAt} (-1 none). */
	private static final class Boxing {
		long last;
		int step;
		long showAt = -1;
		int punch;
	}

	private static final Map<Mob, Boxing> BOXERS = new WeakHashMap<>();

	private StreetBoxers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(StreetBoxers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> BOXERS.clear());
	}

	/** Whether {@code mob}'s plain blow is a boxer's: a fighting person bare-handed, with Powers' boxing here, not on a pit's card. */
	static boolean boxes(Mob mob) {
		if (!PowersCompat.boxing() || !FightStances.person(mob) && !WithinOpponents.figure(mob) || !mob.getMainHandItem().isEmpty()) {
			return false;
		}
		return !mob.hasAttached(FightPit.BOXER) || mob.entityTags().contains(TAG);
	}

	/** Whether {@code mob} is boxing just now ({@link #punch} put it in its pose). */
	static boolean boxing(Mob mob) {
		return mob.entityTags().contains(TAG) && mob.getMainHandItem().isEmpty();
	}

	/**
	 * {@code mob} throws its style's next punch, landing in {@code ticks}: it stands in its style's guard now, the punch shows
	 * so it lands with the blow (the pose's own wind-up, {@link FightPit#PIT_WINDUP}, before it), and Powers' ledger is told.
	 */
	static void punch(Mob mob, int ticks) {
		long now = mob.level().getGameTime();
		// (the Within's opponent boxing a string you set: its style and its punches, WithinOpponents)
		String scripted = WithinOpponents.boxStyle(mob);
		String style = scripted != null ? scripted : Watching.pitStyle(mob);
		int index = styleIndex(style);
		Boxing boxer = BOXERS.computeIfAbsent(mob, m -> new Boxing());
		int set = scripted != null ? WithinOpponents.nextPunch(mob) : -1;
		boxer.punch = set >= 0 ? set : punchOf(index, boxer.step++);
		boxer.last = now + Math.max(0, ticks);
		boxer.showAt = now + Math.max(0, ticks - FightPit.PIT_WINDUP);
		FightPit.Boxer shown = mob.getAttached(FightPit.BOXER);
		if (shown == null || shown.style() != index) {
			mob.setAttached(FightPit.BOXER, new FightPit.Boxer(index, -1, 0L, -1, 0L, 0L));
		}
		mob.addTag(TAG);
		PowersCompat.learnThrown(mob, "box:" + style, ticks);
		if (boxer.showAt <= now) {
			show(mob, boxer, now);
		}
	}

	private static void show(Mob mob, Boxing boxer, long now) {
		boxer.showAt = -1;
		FightPit.Boxer shown = mob.getAttached(FightPit.BOXER);
		if (shown != null) {
			mob.setAttached(FightPit.BOXER, shown.punched(boxer.punch, now));
		}
	}

	/** {@code mob}'s punch landed on {@code on}: everyone who saw it counts the style. */
	static void landed(ServerLevel level, Mob mob, LivingEntity on) {
		Watching.sawBoxing(level, mob, on);
	}

	/** The pit's number for a style ({@link FightPit#ARROW_SLIT} and the rest). */
	static int styleIndex(String style) {
		return switch (style) {
			case "arrow_slit" -> FightPit.ARROW_SLIT;
			case "long_guard" -> FightPit.LONG_GUARD;
			case "bastion" -> FightPit.BASTION;
			default -> FightPit.NO_STYLE;
		};
	}

	/** The {@code step}th punch of a style's string, as the pit's fighters throw it ({@code FightPit.punchOf}). */
	static int punchOf(int style, int step) {
		return switch (style) {
			case FightPit.ARROW_SLIT -> new int[] {FightPit.JAB, FightPit.LEAD_HOOK, FightPit.CROSS, FightPit.UPPERCUT}[step % 4];
			case FightPit.LONG_GUARD -> new int[] {FightPit.JAB, FightPit.JAB, FightPit.CROSS, FightPit.STRAIGHT}[step % 4];
			case FightPit.BASTION -> FightPit.JAB;
			default -> step % 2 == 0 ? FightPit.JAB : FightPit.CROSS;
		};
	}

	private static void tick(MinecraftServer server) {
		if (BOXERS.isEmpty()) {
			return;
		}
		boolean look = server.getTickCount() % LOOK_EVERY == 0;
		for (Iterator<Map.Entry<Mob, Boxing>> it = BOXERS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<Mob, Boxing> e = it.next();
			Mob mob = e.getKey();
			if (mob == null) {
				it.remove();
				continue;
			}
			long now = mob.level().getGameTime();
			Boxing boxer = e.getValue();
			if (boxer.showAt >= 0 && now >= boxer.showAt && mob.isAlive()) {
				show(mob, boxer, now);
			}
			if (look && (!mob.isAlive() || mob.isRemoved() || !mob.getMainHandItem().isEmpty() || now - boxer.last > STALE)) {
				if (mob.entityTags().contains(TAG)) {
					mob.removeAttached(FightPit.BOXER);
					mob.removeTag(TAG);
				}
				it.remove();
			}
		}
	}
}
