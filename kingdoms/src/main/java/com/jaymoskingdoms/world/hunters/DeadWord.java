package com.jaymoskingdoms.world.hunters;

import com.jaymoskingdoms.Bearers;
import com.jaymoskingdoms.fight.stealth.BodySight;
import com.jaymoskingdoms.Crooks;
import com.jaymoskingdoms.DenWays;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.FactionType;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.FireAlarm;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.Loaded;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.Theft;
import com.jaymoskingdoms.TownAlert;
import com.jaymoskingdoms.Underworld;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Hunter's Road 3 (row B1): the villages know the grave-gnawers of old. Andy: "the npcs know these old things and will pass the
 * knowledge and rush to bury bodies."
 * <ul>
 * <li><b>Found.</b> One of the townsfolk (a villager, MCA's too, or the settlement's own folk) who sees one of the dead lying
 * in the settlement's land within {@link #SPOT} cries it out.</li>
 * <li><b>Passed on.</b> Everyone within {@link #SHOUT} of the cry hears it and a moment later ({@link #PASS_MIN} to
 * {@link #PASS_MAX}) cries it on in turn, so the word runs from door to door the way a fire's does ({@link FireAlarm}).</li>
 * <li><b>The hurry.</b> While the word is out in a settlement, and in every settlement as dusk comes on, the bearers
 * ({@link Bearers}) don't wait to see the field quiet for long: the dead are fetched sooner (their own and the enemy's alike),
 * more at once, and carried at a run, so nothing is left out for the gnawers after dark ({@link #hurrying}).</li>
 * </ul>
 * What the gnawers fear a player learns from the town herbalist, as for every kind met ({@link HerbalistWares}, the
 * bestiary's talk hook). Nothing here is saved: a restart ends the word (the bodies are still found again).
 */
public final class DeadWord {
	/** How far the townsfolk see a body (blocks, with a clear line); how far a cry is heard. */
	static final double SPOT = 24.0, SHOUT = 20.0;
	/** How often bodies are looked for and the word passed (ticks); bodies looked at by the seat, this far round. */
	static final int EVERY = 20;
	static final double SWEEP = 64.0;
	/** How long before one who heard it cries it on (ticks, at least and at most); how long the word stands without a body found. */
	static final int PASS_MIN = 15, PASS_MAX = 40;
	static final long STANDS = 20L * 60 * 3;
	/** The most given the word each round. */
	static final int MOST_RAISED = 32;
	/** The hurry: the dead are fetched after this long lying (ticks), this many a round, and carried this much faster. */
	public static final long HURRY_WAIT = 100L;
	public static final int MOST_HURRIED = 4;
	public static final float HURRY_PACE = 1.5F;
	/** Dusk, by the day's clock (ticks into the day): from this, everyone hurries their dead in, until full dark. */
	static final long DUSK_FROM = 10500L, DUSK_TO = 13500L;
	/** Lines each (lang {@code talk.jaymoskingdoms.dead_word.<key>.<n>}). */
	static final int FOUND_LINES = 5, PASS_LINES = 6;

	/** A body found: its settlement, where it lay, the body, and when the word was last given out for it. */
	private static final class Front {
		final int realm;
		final UUID body;
		final BlockPos at;
		long until;

		Front(int realm, UUID body, BlockPos at, long until) {
			this.realm = realm;
			this.body = body;
			this.at = at;
			this.until = until;
		}
	}

	private record Word(Front front, long passAt) {
	}

	private static final List<Front> FRONTS = new ArrayList<>();
	private static final Map<UUID, Word> WORD = new HashMap<>();

	private DeadWord() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(DeadWord::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			FRONTS.clear();
			WORD.clear();
		});
	}

	/**
	 * Whether settlement {@code realm} is hurrying its dead in: the word of a body is out there, or dusk is coming on. Only
	 * while it lies with Kitchen's bodies at all.
	 */
	public static boolean hurrying(ServerLevel level, int realm) {
		long day = level.getOverworldClockTime() % 24000L;
		if (day >= DUSK_FROM && day < DUSK_TO) {
			return true;
		}
		for (Front f : FRONTS) {
			if (f.realm == realm) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code who} has had word of a body lying. */
	public static boolean heard(Entity who) {
		return WORD.containsKey(who.getUUID());
	}

	private static void tick(MinecraftServer server) {
		if (!KitchenCompat.corpsesExist()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (now % EVERY != 0) {
			return;
		}
		// the word stands while the body is still lying where it was
		for (Iterator<Front> it = FRONTS.iterator(); it.hasNext(); ) {
			Front f = it.next();
			Entity body = level.getEntity(f.body);
			if (now > f.until || body == null || !body.isAlive() || !KitchenCompat.isFreeCorpse(body)) {
				it.remove();
			}
		}
		WORD.values().removeIf(w -> !FRONTS.contains(w.front()));
		for (Faction f : Factions.all(server)) {
			if (!f.fallen() && f.type() != FactionType.BARBARIAN && Loaded.made(level, f.seat())) {
				look(level, f, now);
			}
		}
		spread(level, now);
	}

	/** The townsfolk look about them: whoever sees one of the dead lying that nobody has cried yet, cries it. */
	private static void look(ServerLevel level, Faction f, long now) {
		for (Entity body : level.getEntities((Entity) null, new AABB(f.seat()).inflate(SWEEP, 24.0, SWEEP), KitchenCompat::isFreeCorpse)) {
			if (KitchenCompat.isPlayerCorpse(body) || cried(body.getUUID()) || !Bearers.who(level, body).person()) {
				continue;
			}
			Faction law = Theft.lawAt(level, body.blockPosition());
			if (law == null || law.id() != f.id()) {
				continue;
			}
			// (Andy's c2) one down in a speakeasy: its own people see to it quietly, and only an honest townsman cries it
			boolean inDen = Underworld.denAt(level, body.position()) != null;
			LivingEntity spotter = spotter(level, body, inDen);
			if (spotter != null) {
				Front front = new Front(f.id(), body.getUUID(), body.blockPosition(), now + STANDS);
				FRONTS.add(front);
				raise(level, spotter, front, now, "found");
				// (Andy's stealth pick b2) a body found in a town: the bell, and its guards on alert
				if (f.type().isRealm()) {
					TownAlert.raise(level, f, body.position(), body.getUUID());
				}
				if (inDen) {
					DenWays.seen(level, f, spotter, now);
				}
			}
		}
	}

	public static boolean cried(UUID body) {
		for (Front f : FRONTS) {
			if (f.body.equals(body)) {
				return true;
			}
		}
		return false;
	}

	/** The nearest of the townsfolk awake who sees {@code body} ({@code honest}: no crook, nor a den's own); null if nobody does. */
	private static @Nullable LivingEntity spotter(ServerLevel level, Entity body, boolean honest) {
		LivingEntity best = null;
		double bestD = SPOT * SPOT;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, body.getBoundingBox().inflate(SPOT),
			e -> e.isAlive() && !e.isSleeping() && !e.isBaby() && FireAlarm.townsfolk(e)
				&& (!honest || !Crooks.isCrook(e) && !(e instanceof net.minecraft.world.entity.npc.villager.Villager v && Underworld.hand(v) != null)))) {
			double d = e.distanceToSqr(body);
			if (d < bestD && sees(level, e, body)) {
				best = e;
				bestD = d;
			}
		}
		return best;
	}

	/** (Andy's stealth pick b3) by the same sight rules as you: the dark, cover, water and closed doors hide it ({@link BodySight}). */
	private static boolean sees(ServerLevel level, LivingEntity e, Entity body) {
		return BodySight.sees(level, e, body, SPOT);
	}

	/** {@code who} has the word: it cries it ({@code key}: "found" or "pass") and passes it on in a moment. */
	private static void raise(ServerLevel level, LivingEntity who, Front front, long now, String key) {
		WORD.put(who.getUUID(), new Word(front, now + PASS_MIN + level.getRandom().nextInt(PASS_MAX - PASS_MIN + 1)));
		int lines = "found".equals(key) ? FOUND_LINES : PASS_LINES;
		Speech.say(level, who, Component.translatable("talk.jaymoskingdoms.dead_word." + key + "." + level.getRandom().nextInt(lines)), Speech.GOLD,
			SHOUT * 2.0);
		if (who instanceof Villager) {
			level.playSound(null, who.blockPosition(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.0F, 0.9F);
		}
	}

	/** Each one whose moment has come cries the word on to everyone in earshot who hasn't had it. */
	private static void spread(ServerLevel level, long now) {
		List<Map.Entry<UUID, Word>> due = new ArrayList<>();
		for (Map.Entry<UUID, Word> e : WORD.entrySet()) {
			if (e.getValue().passAt() <= now) {
				due.add(e);
			}
		}
		int raised = 0;
		for (Map.Entry<UUID, Word> e : due) {
			Word word = e.getValue();
			e.setValue(new Word(word.front(), Long.MAX_VALUE));
			Entity crier = level.getEntity(e.getKey());
			if (!(crier instanceof LivingEntity living) || !living.isAlive()) {
				continue;
			}
			for (LivingEntity heard : level.getEntitiesOfClass(LivingEntity.class, living.getBoundingBox().inflate(SHOUT),
				h -> h.isAlive() && !h.isBaby() && !WORD.containsKey(h.getUUID()) && h.distanceToSqr(living) <= SHOUT * SHOUT && FireAlarm.townsfolk(h))) {
				if (raised >= MOST_RAISED) {
					return;
				}
				raise(level, heard, word.front(), now, "pass");
				raised++;
			}
		}
	}
}
