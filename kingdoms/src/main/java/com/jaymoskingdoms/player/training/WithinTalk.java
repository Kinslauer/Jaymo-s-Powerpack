package com.jaymoskingdoms.player.training;

import com.jaymoskingdoms.Hails;
import com.jaymoskingdoms.IllagerSites;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Worker;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's Within picks, 2026-12-14) Who teaches the Within, Jaymo's Powers' white place you go into from meditation
 * ({@code core.within.Within}, which decides everything about it; this class only knows the people).
 * <ul>
 * <li><b>Teachers</b>: those who have gone within themselves. The monastery's monks, its prior and the recluses
 * ({@link IllagerSites}), and the fist teachers ({@link BoxingTeachers}: the Fist school's master, the elders and veteran
 * guards of the boxing peoples, and a pit fighter just after his bout). To one of them a hail offers "What is the Within?"
 * ({@link Hails.Act#ASK_WITHIN}); asked, they tell you how, and after that that you know it. Since 2026-12-15 nobody has to
 * ask first: Powers shows Go within on the ] wheel for anyone who meditates.</li>
 * <li><b>Everyone else</b> doesn't hold with it. Someone nearby who sees you sit down and go still for it mutters that
 * it's nonsense ({@link #mutter}), at most once a day each.</li>
 * </ul>
 * Without Jaymo's Powers nobody offers it.
 */
public final class WithinTalk {
	/** How far a teacher may be when asked (blocks). */
	static final double TALK_RANGE = 8.0;
	/** How far off someone sees you go within, and how near you must be to make out the mutter (blocks). */
	static final double MUTTER_RANGE = 12.0, MUTTER_READ = 6.0, MUTTER_SNEAK_READ = 9.0;
	/** Each mutters at most this often (ticks: a day). */
	static final long MUTTER_EVERY = 24000L;
	/** How many lines each answer has. */
	static final int LINES = 3;

	private static final Map<UUID, Long> MUTTERED = new HashMap<>();
	private static @Nullable MethodHandle taught, teach;
	private static boolean looked;

	private WithinTalk() {
	}

	public static void register() {
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> MUTTERED.clear());
	}

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> within = Class.forName("com.jaymospowers.core.within.Within");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			taught = lookup.findStatic(within, "taught", MethodType.methodType(boolean.class, Player.class));
			teach = lookup.findStatic(within, "teach", MethodType.methodType(String.class, ServerPlayer.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' Within", e);
			taught = null;
			teach = null;
		}
	}

	/** Whether Powers' Within is there to be taught. */
	static boolean present() {
		look();
		return taught != null && teach != null;
	}

	/** Whether {@code player} already knows the Within (Powers' {@code Within.taught}); false without Powers. */
	static boolean knows(Player player) {
		if (!present()) {
			return false;
		}
		try {
			return (boolean)taught.invoke(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether {@code who} has gone within and can teach it: a monk, prior or recluse of a monastery, or a fist teacher. */
	static boolean teacher(LivingEntity who) {
		if (!who.isAlive() || who.isBaby()) {
			return false;
		}
		if (who instanceof Worker worker) {
			int role = worker.role();
			if (role == IllagerSites.MONK || role == IllagerSites.PRIOR || role == IllagerSites.RECLUSE) {
				return true;
			}
		}
		return BoxingTeachers.teaches(who) != null;
	}

	/**
	 * Whether a hail to {@code who} offers "What is the Within?": any teacher who isn't against you (Andy, 2026-12-15: you
	 * can still ask, though everyone may go within). The first time they tell you how; after that, that you know it.
	 */
	public static boolean offered(ServerPlayer player, LivingEntity who) {
		return who instanceof Mob mob && present() && teacher(who) && !Hails.foe(mob, player);
	}

	/** {@code player} asked {@code mob} about the Within: a teacher tells them how; anyone else calls it nonsense. */
	public static void ask(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!present() || mob.distanceTo(player) > TALK_RANGE) {
			return;
		}
		String outcome;
		if (!teacher(mob)) {
			outcome = "nonsense";
		} else {
			String said;
			try {
				said = (String)teach.invoke(player);
			} catch (Throwable e) {
				return;
			}
			outcome = "known".equals(said) ? "known" : "teach";
		}
		Speech.tell(level, mob, player, Component.translatable("within.jaymoskingdoms." + outcome + "." + level.getRandom().nextInt(LINES)),
			Speech.GOLD);
	}

	/**
	 * (From Powers' {@code Within}) {@code player} just went within: someone near who sees it and doesn't hold with it (any
	 * grown townsperson who isn't a teacher, and isn't against them) mutters about it, once a day at most each.
	 */
	public static void mutter(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Villager speaker = null;
		double best = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(MUTTER_RANGE),
			v -> v.isAlive() && !v.isBaby() && !teacher(v) && v.hasLineOfSight(player))) {
			Long last = MUTTERED.get(v.getUUID());
			double d = v.distanceToSqr(player);
			if ((last == null || now - last >= MUTTER_EVERY) && !Hails.foe(v, player) && d < best) {
				speaker = v;
				best = d;
			}
		}
		if (speaker == null) {
			return;
		}
		MUTTERED.put(speaker.getUUID(), now);
		speaker.getLookControl().setLookAt(player);
		Speech.quietly(level, speaker, Component.translatable("within.jaymoskingdoms.mutter." + level.getRandom().nextInt(LINES + 2)),
			Speech.NO_TINT, MUTTER_RANGE, MUTTER_READ, MUTTER_SNEAK_READ);
	}
}
