package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.BladeClash;
import com.jaymoskingdoms.fight.stealth.BodyFound;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-19, a jail clip): "i didnt speak the language, but they didnt seem to react to the dead bodies, that i
 * obviously caused". His picks b1 and b3 on the jail and guards page:
 * <ul>
 * <li><b>A suspect</b> (b1): a realm's guard who finds one of its own dead ({@link BodyFound}) and sees a player within
 * {@link #NEAR_BODY} of the body, or anyone in sight with fresh blood on them or a bloody weapon in hand, takes them for the
 * killer: he points them out and comes to arrest them on a murder charge. Stand still with nothing drawn for
 * {@link #HOLD_TICKS} once he's up to you and you're taken in to the cells for a hearing ({@link Hearings#takeIn}). Run, draw
 * a weapon or strike him, and the realm's guards are set on you ({@link Theft#arrest}) with the murder charge standing
 * ({@link Busts#charge}).</li>
 * <li><b>Seen, not only heard</b> (b3): what the guard does is in {@code *stars*}, so it's plain whatever tongue he speaks
 * ({@link TongueWords}): he points at the body, then at you, and draws steel when you run. Those searching for the killer
 * say so in Jade ("Searching for a killer", {@link #seeking}).</li>
 * </ul>
 * Not saved: a restart lets a suspect go (the charge already noted at the hearing stays).
 */
public final class BodySuspects {
	/** A player this near the body is the suspect (blocks); one with blood on them is, this near the guard who sees them. */
	static final double NEAR_BODY = 8.0, BLOOD_SEEN = 24.0;
	/** He calls the halt from this close; from where they stood, this far is running; this far from him, they got away. */
	static final double HALT = 3.0, STAND = 4.0, AWAY = 40.0;
	/** How long he has to reach them, how long they stand still to be taken, how long the searchers search (ticks). */
	static final long COME_TICKS = 20L * 45, HOLD_TICKS = 20L * 3, SEEK_TICKS = 20L * 60 * 2;
	/** Checked this often (ticks). */
	static final int EVERY = 5;
	/** His pace to them. */
	static final float PACE = 0.75F;
	/** Lines each (lang {@code wary.jaymoskingdoms.suspect.<accuse|halt|taken|draws>.<n>}). */
	static final int LINES = 4;
	/** Powers' blood on an item (its data component), read without Powers on the classpath. */
	private static final Identifier BLOOD = Identifier.fromNamespaceAndPath("jaymospowers", "blood");

	/** One accused: who's arresting them, for which realm, since when; where they stood once he was up to them (or null). */
	private static final class Case {
		final PathfinderMob guard;
		final int realm;
		final long since;
		@Nullable Vec3 stood;
		long holdFrom = -1L;

		Case(PathfinderMob guard, int realm, long since) {
			this.guard = guard;
			this.realm = realm;
			this.since = since;
		}
	}

	/** The accused, by player. */
	private static final Map<UUID, Case> CASES = new HashMap<>();
	/** Those searching for a killer, till when. */
	private static final Map<UUID, Long> SEEKING = new HashMap<>();

	private BodySuspects() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BodySuspects::tick);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(BodySuspects::struck);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			CASES.clear();
			SEEKING.clear();
		});
	}

	/** (b3) Whether {@code mob} is out looking for whoever killed one of its own (Jade's "Searching for a killer"). */
	public static boolean seeking(Entity mob) {
		Long until = SEEKING.get(mob.getUUID());
		return until != null && until > mob.level().getGameTime();
	}

	/** Whether {@code player} stands accused just now (a guard coming to take them). */
	static boolean accused(ServerPlayer player) {
		return CASES.containsKey(player.getUUID());
	}

	/** (b3) {@code searchers} are out looking for the killer of the body found at {@code at}. */
	public static void searching(List<? extends Mob> searchers, long now) {
		for (Mob m : searchers) {
			SEEKING.put(m.getUUID(), now + SEEK_TICKS);
		}
	}

	/**
	 * (b1) {@code finder}, {@code f}'s guard, has found {@code body}, one of its own dead: if he sees someone who'd have done it,
	 * he points them out and comes to take them. Whether he did (then the pointing is his cry).
	 */
	public static boolean accuse(ServerLevel level, Mob finder, Entity body, Faction f) {
		if (!(finder instanceof PathfinderMob guard) || !(finder instanceof Worker w) || w.role() != Folk.GUARD && w.role() != Folk.ARCHER
			|| Arrests.busy(finder) || Hearings.busy(finder)) {
			return false;
		}
		ServerPlayer suspect = suspect(level, finder, body, f);
		if (suspect == null) {
			return false;
		}
		long now = level.getGameTime();
		CASES.put(suspect.getUUID(), new Case(guard, f.id(), now));
		SEEKING.put(guard.getUUID(), now + SEEK_TICKS);
		Hearings.note(suspect, f, "murder", Hearings.HEAVY, List.of(finder), false);
		face(guard, suspect);
		say(level, guard, "accuse", Speech.RED);
		JaymosKingdoms.LOGGER.info("[arrest] {} of {} takes {} for the killer of {} at {}", finder.getName().getString(), f.name(),
			suspect.getName().getString(), body.getName().getString(), body.blockPosition().toShortString());
		return true;
	}

	/** The one {@code finder} takes for the killer: the nearest to the body he sees within {@link #NEAR_BODY}, or with blood on them. */
	private static @Nullable ServerPlayer suspect(ServerLevel level, Mob finder, Entity body, Faction f) {
		ServerPlayer best = null;
		double bestD = Double.MAX_VALUE;
		for (ServerPlayer p : level.players()) {
			if (!p.isAlive() || p.isSpectator() || CASES.containsKey(p.getUUID()) || Theft.exempt(p, f) || Wars.enemy(p, f)
				|| Busts.jailed(p) || Hearings.held(p) || Downed.isDowned(p)) {
				continue;
			}
			double toBody = p.distanceTo(body);
			boolean near = toBody <= NEAR_BODY;
			boolean bloody = !near && p.distanceTo(finder) <= BLOOD_SEEN && (PowersCompat.bloodSeen(p) == 0 || bloodyBlade(p));
			if ((near || bloody) && toBody < bestD && finder.hasLineOfSight(p)) {
				best = p;
				bestD = toBody;
			}
		}
		return best;
	}

	/** A weapon drawn with blood on it (Powers' blood on items). */
	static boolean bloodyBlade(LivingEntity who) {
		DataComponentType<?> blood = BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(BLOOD);
		return blood != null && who.getMainHandItem().has(DataComponents.WEAPON) && who.getMainHandItem().has(blood);
	}

	// ---- the arrest -------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		long now = server.overworld().getGameTime();
		SEEKING.values().removeIf(until -> until <= now);
		for (Iterator<Map.Entry<UUID, Case>> it = CASES.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Case> e = it.next();
			Case c = e.getValue();
			ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
			Faction f = Factions.get(server, c.realm);
			if (p == null || f == null || !step(p, c, f, now)) {
				it.remove();
			}
		}
	}

	/** One step of {@code c}: false once it's over. */
	private static boolean step(ServerPlayer p, Case c, Faction f, long now) {
		PathfinderMob guard = c.guard;
		if (!guard.isAlive() || guard.isRemoved() || Downed.isDowned(guard) || guard.level() != p.level() || !p.isAlive()
			|| Busts.jailed(p) || Hearings.held(p)) {
			return false;
		}
		ServerLevel level = (ServerLevel) p.level();
		if (guard.distanceTo(p) > AWAY) {
			// (out of his sight and gone: the charge stands, and the realm's guards look out for them)
			ran(level, p, c, f, false);
			return false;
		}
		if (guard.getTarget() == p) {
			// (a fight already: Theft and the guards have it)
			return false;
		}
		if (BladeClash.armed(p) && guard.hasLineOfSight(p)) {
			ran(level, p, c, f, true);
			return false;
		}
		face(guard, p);
		if (c.stood == null) {
			if (guard.distanceTo(p) <= HALT) {
				c.stood = p.position();
				c.holdFrom = now;
				guard.getNavigation().stop();
				Levelled.level(guard, (int) HOLD_TICKS + 20);
				say(level, guard, "halt", Speech.YELLOW);
				return true;
			}
			if (now - c.since > COME_TICKS) {
				// (kept away from him all this while)
				ran(level, p, c, f, false);
				return false;
			}
			walk(guard, p);
			return true;
		}
		if (p.position().distanceTo(c.stood) > STAND) {
			ran(level, p, c, f, true);
			return false;
		}
		if (now - c.holdFrom >= HOLD_TICKS) {
			say(level, guard, "taken", Speech.YELLOW);
			Hearings.takeIn(level, p, f, guard, "murder", true);
			JaymosKingdoms.LOGGER.info("[arrest] {} came quietly to {} on the murder charge", p.getName().getString(), guard.getName().getString());
			return false;
		}
		return true;
	}

	/** (b1) {@code p} ran, drew or struck: the realm's guards are set on them, the murder charge standing; he draws steel. */
	private static void ran(ServerLevel level, ServerPlayer p, Case c, Faction f, boolean seen) {
		Theft.arrest(p, level, f, Theft.HUNT_TICKS * 3);
		Busts.charge(p, f, "murder");
		if (seen) {
			say(level, c.guard, "draws", Speech.RED);
			c.guard.setTarget(p);
		}
		JaymosKingdoms.LOGGER.info("[arrest] {} resisted {} on the murder charge", p.getName().getString(), c.guard.getName().getString());
	}

	/** A suspect who strikes the guard come to take them resists. */
	private static void struck(LivingEntity victim, DamageSource source, float baseDamage, float damage, boolean blocked) {
		if (!(source.getEntity() instanceof ServerPlayer p) || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		Case c = CASES.get(p.getUUID());
		if (c == null || c.guard != victim) {
			return;
		}
		CASES.remove(p.getUUID());
		Faction f = Factions.get(level.getServer(), c.realm);
		if (f != null) {
			ran(level, p, c, f, true);
		}
	}

	private static void walk(PathfinderMob guard, ServerPlayer p) {
		if (guard instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, p, PACE, 1);
		} else {
			guard.getNavigation().moveTo(p, PACE);
		}
	}

	private static void face(Mob guard, Entity at) {
		guard.getLookControl().setLookAt(at, 30.0F, 30.0F);
	}

	private static void say(ServerLevel level, Mob guard, String key, int color) {
		Speech.say(level, guard, Component.translatable("wary.jaymoskingdoms.suspect." + key + "." + level.getRandom().nextInt(LINES)), color,
			BodyFound.WITH * 2.0);
	}
}
