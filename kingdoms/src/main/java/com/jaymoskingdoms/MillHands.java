package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * People on the horse mill's bar (Andy's village mill picks m3, h2 and h3, on the suggestion): when the town's horse mill has
 * grain in it in working hours and no horse on its bar (the town has none yet, or it's tired, or went unfed), the miller calls
 * for hands and two to four townsfolk push (those with nothing else to do first, then anyone idle a moment from their
 * trade; never guards) the sweep bar round, walking the worn track in a ring,
 * leaning into it. Each on the bar turns it about a quarter as fast as a horse would; with fewer than two it doesn't turn. They
 * stop for the midday break as the horse does, when the stone runs empty, when the horse comes back, and at the end of the day.
 */
public final class MillHands {
	static final int EVERY = 20;
	/** Two to four on the bar. */
	static final int LEAST = 2, MOST = 4;
	/** The bar's reach: they walk round this far from the stone (blocks), and count as on it within this of their place. */
	static final double RADIUS = 3.0, ON_RING = 1.8;
	/** Hands are called from this far (blocks). */
	static final double CALL = 40.0;
	/** Each on the bar turns it at this share of a windmill shaft's full pace (four of them: about four fifths of a horse). */
	static final float PUSH_EACH = 0.27F;
	/** The ring they walk turns at most this far every {@link #EVERY} ticks (radians): a steady walk. */
	static final float WALK_TURN = 0.45F;
	/** Their places are aimed this far ahead round the ring (radians). */
	static final float AHEAD = 0.7F;
	/** Kitchen's horse lap (ticks), and a shaft's share of a horse's pace: the stone's turning, measured as Kitchen does. */
	static final int HORSE_LAP = 100;
	static final double SPEECH_RANGE = 12.0;
	static final int LINES = 3;

	private static final class Gang {
		final List<UUID> hands = new ArrayList<>();
		float turn;
		boolean going, called;
	}

	/** Gangs by their stone. */
	private static final Map<BlockPos, Gang> GANGS = new HashMap<>();
	private static final Map<UUID, BlockPos> ON = new HashMap<>();

	private MillHands() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(MillHands::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			GANGS.clear();
			ON.clear();
		});
	}

	/** {@code v} is pushing a mill's bar. */
	public static boolean busy(Villager v) {
		return ON.containsKey(v.getUUID());
	}

	/** People are turning {@code site}'s stone just now. */
	static boolean pushing(Mills.Site site) {
		Gang g = GANGS.get(site.stone());
		return g != null && g.going;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long t = Royals.timeOfDay(level);
		boolean hours = t >= Jobs.WORK_FROM && t < Jobs.WORK_TO && !(t >= MillHorses.REST_FROM && t < MillHorses.REST_TO);
		List<BlockPos> seen = new ArrayList<>();
		for (Faction f : Factions.all(server)) {
			if (!Mills.farming(level, f) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			for (Mills.Site site : Mills.of(level, f)) {
				if (site.powered()) {
					continue;
				}
				seen.add(site.stone());
				BlockEntity stone = KitchenMills.at(level, site.stone());
				boolean need = hours && stone != null && !Mills.input(level, site).isEmpty() && KitchenMills.worker(stone) == null
					&& !MillHorses.coming(level, site);
				if (!need) {
					release(level, site.stone());
					continue;
				}
				work(level, f, site, stone, t);
			}
		}
		// (a gang at a stone no longer looked at: let go)
		for (BlockPos p : new ArrayList<>(GANGS.keySet())) {
			if (!seen.contains(p)) {
				release(level, p);
			}
		}
	}

	private static void work(ServerLevel level, Faction f, Mills.Site site, BlockEntity stone, long t) {
		Gang g = GANGS.computeIfAbsent(site.stone(), p -> new Gang());
		Vec3 centre = Vec3.atBottomCenterOf(site.stone());
		g.hands.removeIf(id -> {
			boolean gone = !(level.getEntity(id) instanceof Villager v) || !able(v);
			if (gone) {
				ON.remove(id);
			}
			return gone;
		});
		if (g.hands.size() < MOST) {
			// (those with nothing to do first, nearest first; then anyone idle a moment from their trade)
			List<Villager> folk = new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(site.stone()).inflate(CALL),
				v -> !v.isBaby() && v.isAlive() && !ON.containsKey(v.getUUID()) && !Millers.is(v) && !MillHorses.leading(v) && able(v)
					&& !Routines.busy(v) && Routines.idle(v) && !Meals.eating(v) && !Visitors.is(v) && !(v instanceof Worker w && w.role() >= 0)
					&& !armed(v)));
			folk.sort(Comparator.<Villager>comparingInt(v -> Routines.free(v, t) ? 0 : 1).thenComparingDouble(v -> v.distanceToSqr(centre)));
			if (g.hands.size() + folk.size() < LEAST) {
				release(level, site.stone());
				return;
			}
			for (Villager v : folk) {
				if (g.hands.size() >= MOST) {
					break;
				}
				g.hands.add(v.getUUID());
				ON.put(v.getUUID(), site.stone());
			}
			if (!g.called) {
				g.called = true;
				Villager miller = Millers.miller(level, f);
				Villager caller = miller != null && miller.distanceToSqr(centre) < CALL * CALL ? miller
					: level.getEntity(g.hands.getFirst()) instanceof Villager first ? first : null;
				if (caller != null) {
					say(level, caller, "call");
				}
			}
		}
		int n = g.hands.size();
		int onRing = 0;
		for (int i = 0; i < n; i++) {
			if (!(level.getEntity(g.hands.get(i)) instanceof Villager v)) {
				continue;
			}
			float place = g.turn + i * Mth.TWO_PI / n;
			Vec3 spot = centre.add(Mth.cos(place) * RADIUS, 0.0, Mth.sin(place) * RADIUS);
			boolean on = v.distanceToSqr(spot.x, v.getY(), spot.z) <= ON_RING * ON_RING && Math.abs(v.getY() - centre.y) <= 2.0;
			float aim = on ? place + AHEAD : place;
			BlockPos to = BlockPos.containing(centre.x + Mth.cos(aim) * RADIUS, centre.y, centre.z + Mth.sin(aim) * RADIUS);
			Courses.keep(v, to, on ? 0.45F : 0.55F, 0);
			if (on) {
				onRing++;
				v.getLookControl().setLookAt(centre.x, centre.y + 1.0, centre.z);
				if (level.getRandom().nextInt(3) == 0) {
					// (leaning into the bar)
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				}
			}
		}
		g.going = onRing >= LEAST;
		if (g.going) {
			KitchenMills.push(stone, PUSH_EACH * onRing, EVERY + 5);
			// (the ring turns at their walking pace)
			g.turn += Math.min(WALK_TURN, Mth.TWO_PI / HORSE_LAP * 0.75F * PUSH_EACH * onRing * EVERY);
			if (level.getRandom().nextInt(30) == 0 && level.getEntity(g.hands.get(level.getRandom().nextInt(n))) instanceof Villager v) {
				say(level, v, "heave");
			}
		}
	}

	/** Fit to keep on the bar: awake, up, unhurt, unafraid, not fighting or held. */
	private static boolean able(Villager v) {
		return v.isAlive() && !v.isSleeping() && !Downed.isDowned(v) && v.hurtTime == 0 && Comrades.target(v) == null && !Frights.afraid(v.getUUID())
			&& !Attention.held(v) && !v.isPassenger();
	}

	/** A guard or an archer: they keep to their posts. */
	private static boolean armed(Villager v) {
		String job = net.minecraft.core.registries.BuiltInRegistries.VILLAGER_PROFESSION.getKey(v.getVillagerData().profession().value()).getPath();
		return job.equals("guard") || job.equals("archer");
	}

	/** Everyone off {@code stone}'s bar. */
	private static void release(ServerLevel level, BlockPos stone) {
		Gang g = GANGS.remove(stone);
		if (g == null) {
			return;
		}
		for (UUID id : g.hands) {
			ON.remove(id);
			if (level.getEntity(id) instanceof Villager v) {
				v.getNavigation().stop();
				v.getBrain().eraseMemory(net.minecraft.world.entity.ai.memory.MemoryModuleType.WALK_TARGET);
			}
		}
	}

	private static void say(ServerLevel level, Villager v, String kind) {
		Speech.say(level, v, Component.translatable("millers.jaymoskingdoms.push." + kind + "." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}
}
