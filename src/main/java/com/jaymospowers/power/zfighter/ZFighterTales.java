package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.Powers;
import com.jaymospowers.power.zfighter.solmere.SolmereBell;
import com.jaymospowers.power.zfighter.solmere.SolmereCameDown;
import com.jaymospowers.power.zfighter.solmere.SolmereChild;
import com.jaymospowers.power.zfighter.solmere.SolmereHearing;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.IntConsumer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * The Z Fighter's sagas told as Jaymo's Kingdoms tales (Andy's Z Fighter beat sheet, Z1). Kingdoms' tale engine has the
 * words, the journal, the places and the endings ({@code data/jaymoskingdoms/tales/zf_*.json}); what only a fighter's
 * story has, it asks of this, by reflection ({@code PowersCompat}):
 * <ul>
 * <li>{@link #holds}: the conditions {@code zfighter} and {@code zf:<key>} (a saga told or under way, a form, the band
 * carried, a foe's fate, the Keeper's answer...).</li>
 * <li>{@link #place}: the places {@code zf:shrine}, {@code zf:tower}, {@code zf:lookout}.</li>
 * <li>{@link #begin} and {@link #check}: a {@code "do": "zfighter"} step, {@code op} with {@code arg}. It's begun once,
 * then checked every second until it says how it came out:
 * <ul>
 * <li>{@code saga} ({@code arg} the saga's key): he asks how hard to be on them, and the saga begins, told by the tale
 * ("begun").</li>
 * <li>{@code pass} ({@code <saga>:<step>}): that talking step is done (the tale said it).</li>
 * <li>{@code wait} ({@code <saga>:<step>}): until the fighter's own step is past ("done"; "lost" if the saga was set
 * down).</li>
 * <li>{@code fate} ({@code arg} a story foe): until the fight with him ends ("spared", "killed", "left", "home").</li>
 * <li>{@code palm}, {@code lesson} (the first saga), {@code pillars}, {@code chamber_door}, {@code show_form},
 * {@code pulse} (the second), {@code scar}, {@code band}, {@code home} (the third): the beats themselves, played by
 * {@link ZFighterAshes}, {@link ZFighterSkyBeats} and {@link ZFighterCrown}.</li>
 * <li>{@code rival_trains}, {@code rival_challenge}, {@code rival_duel}, {@code rival_tourney}, {@code rival_camp}: the
 * Rival's Road, played by {@link ZFighterRival} (and the condition {@code zf:rival:<saved|lost|dead>}).</li>
 * <li>{@code fm_trail}, {@code fm_rebuild}, {@code fm_elder}, {@code fm_fire}, {@code fm_night}, {@code fm_walk}: Under the Full Moon,
 * played by {@link ZFighterFullMoon} (and the condition {@code zf:moon_seen}).</li>
 * <li>{@code tc_spot}, {@code tc_follow}, {@code tc_meet}, {@code tc_bring}, {@code tc_leave}: The Tinkerer's Children,
 * played by {@link ZFighterChildren} (its runaway unit lives by Kingdoms' {@code BioFarmhand}).</li>
 * </ul></li>
 * </ul>
 */
public final class ZFighterTales {
	/** A beat begun for a tale that hasn't said how it went in this long is begun again (a restart, a scene broken off). */
	static final long AGAIN = 2400L;
	/** The difficulty question is put again this often while the asker is near (ticks), and how near (blocks). */
	static final long ASK_AGAIN = 600L;
	static final double ASK_NEAR = 16.0;
	/** How far a saga's spoken words carry, and their colour. */
	static final double HEARD = 20.0;
	static final int SAID = 0xFFFFFF;

	/** A beat a tale is waiting on: what it is, when it began, and how it came out (null while it runs). */
	private static final class Op {
		final String op, arg;
		long since;
		@Nullable String result;

		Op(String op, String arg, long since) {
			this.op = op;
			this.arg = arg;
			this.since = since;
		}
	}

	private static final Map<UUID, Op> OPS = new HashMap<>();

	private ZFighterTales() {
	}

	static void init() {
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> OPS.clear());
	}

	// ---- conditions and places ----------------------------------------------------------------------------------------

	/** Whether the condition {@code key} holds for {@code player} ({@code zfighter}, or the part after {@code zf:}). */
	public static boolean holds(ServerPlayer player, String key) {
		ZFighterSagas.Data data = ZFighterSagas.of(player);
		if (key.equals("zfighter")) {
			return Powers.has(player, ZFighterPower.INSTANCE);
		}
		if (key.equals("active")) {
			return data.active();
		}
		if (key.equals("form")) {
			return ZFighterTraining.formsOpen(player) >= 1;
		}
		if (key.equals("band")) {
			return ZFighterCrown.hasBand(player);
		}
		if (key.equals("ward")) {
			return !ZFighterMemory.note(player, "ward").isEmpty();
		}
		if (key.startsWith("done:")) {
			int saga = ZFighterSagas.index(key.substring(5));
			return saga >= 0 && data.finished(saga);
		}
		if (key.startsWith("saga:")) {
			int saga = ZFighterSagas.index(key.substring(5));
			return saga >= 0 && data.active() && data.saga() == saga;
		}
		if (key.startsWith("fate:")) {
			String[] parts = key.split(":");
			return parts.length == 3 && parts[2].equals(ZFighterMemory.fate(player, parts[1]));
		}
		if (key.startsWith("chamber:")) {
			// (The Chamber-Worn's Years: trips into the Time Chamber, at least)
			try {
				return ZFighterMemory.count(player, ZFighterChamberWorn.VISITS) >= Integer.parseInt(key.substring(8));
			} catch (NumberFormatException e) {
				return false;
			}
		}
		if (key.equals("moon_seen")) {
			// (Under the Full Moon: a villager saw the ape the night it took you)
			return !ZFighterMemory.note(player, ZFighterFullMoon.SEEN).isEmpty();
		}
		if (key.equals("letter:ended")) {
			// (The Unanswered Letter: whether it has come to its end for you)
			return SolmereHearing.of(player) != null;
		}
		if (key.equals("letter:read")) {
			// (The One Who Came Down: whether the Solmeri know what was in it)
			return SolmereHearing.known(player.level().getServer());
		}
		if (key.equals("child:sky")) {
			// (The Child Who Fell: whether you could take her up past the sky)
			return SolmereChild.reaches(player);
		}
		if (key.startsWith("rival:")) {
			// (the Rival's Road: how it ended, saved, lost or dead)
			return key.substring(6).equals(ZFighterRival.road(player));
		}
		if (key.startsWith("why:")) {
			return key.substring(4).equals(ZFighterMemory.note(player, "why"));
		}
		if (key.startsWith("step>=")) {
			try {
				return data.active() && data.step() >= Integer.parseInt(key.substring(6));
			} catch (NumberFormatException e) {
				return false;
			}
		}
		return false;
	}

	/** Where the fighter's place {@code key} is nearest {@code from} ({@code shrine}, {@code tower}, {@code lookout}), or null. */
	public static @Nullable BlockPos place(ServerLevel level, String key, BlockPos from) {
		ZFighterSites.Data sites = ZFighterSites.data(level.getServer());
		return switch (key) {
			case "shrine" -> {
				BlockPos best = null;
				double bestD = Double.MAX_VALUE;
				for (BlockPos spot : sites.shrines()) {
					double d = spot.distSqr(from);
					if (d < bestD) {
						best = spot;
						bestD = d;
					}
				}
				yield best;
			}
			case "tower" -> sites.tower().orElse(null);
			case "lookout" -> sites.tower().map(t -> new BlockPos(t.getX(), ZFighterSites.LOOKOUT_Y, t.getZ())).orElse(null);
			default -> null;
		};
	}

	/** The tale {@code tale}, told by finding {@code giver}, starts for {@code player}. False if it can't. */
	public static boolean found(ServerPlayer player, String tale, LivingEntity giver) {
		return ZFighterKingdoms.foundTale(player, tale, giver);
	}

	// ---- a tale's "zfighter" steps --------------------------------------------------------------------------------------

	/** A tale's {@code "do": "zfighter"} step opens: its beat begins ({@code giver}: the tale's asker, a master or the Keeper). */
	public static void begin(ServerPlayer player, @Nullable LivingEntity giver, String op, String arg) {
		if (ZFighterRival.op(op)) {
			// (the Rival's Road keeps its own beats)
			ZFighterRival.begin(player, op, arg);
			return;
		}
		if (ZFighterChamberWorn.op(op)) {
			// (as does The Chamber-Worn's Years)
			ZFighterChamberWorn.begin(player, op);
			return;
		}
		if (SolmereHearing.op(op)) {
			// (and The Unanswered Letter, which only has to be looked at)
			return;
		}
		if (SolmereChild.op(op)) {
			// (and The Child Who Fell, the same)
			return;
		}
		if (SolmereBell.op(op)) {
			// (and The Ones Who Carved the Sea, the same)
			return;
		}
		if (SolmereCameDown.op(op)) {
			// (and The One Who Came Down, whose fight begins once they are all there)
			return;
		}
		if (ZFighterFullMoon.op(op)) {
			// (and Under the Full Moon)
			ZFighterFullMoon.begin(player, op, arg);
			return;
		}
		if (ZFighterChildren.op(op)) {
			// (and The Tinkerer's Children)
			ZFighterChildren.begin(player, op, arg);
			return;
		}
		Op o = new Op(op, arg, player.level().getGameTime());
		OPS.put(player.getUUID(), o);
		start(player, giver, o);
	}

	/** How the step's beat came out, or null while it runs. */
	public static @Nullable String check(ServerPlayer player, @Nullable LivingEntity giver, String op, String arg) {
		if (ZFighterRival.op(op)) {
			return ZFighterRival.check(player, op, arg);
		}
		if (ZFighterChamberWorn.op(op)) {
			return ZFighterChamberWorn.check(player, op);
		}
		if (SolmereHearing.op(op)) {
			return SolmereHearing.check(player, op);
		}
		if (SolmereChild.op(op)) {
			return SolmereChild.check(player, op, arg);
		}
		if (SolmereBell.op(op)) {
			return SolmereBell.check(player, op);
		}
		if (SolmereCameDown.op(op)) {
			return SolmereCameDown.check(player, op, arg);
		}
		if (ZFighterFullMoon.op(op)) {
			return ZFighterFullMoon.check(player, op, arg);
		}
		if (ZFighterChildren.op(op)) {
			return ZFighterChildren.check(player, op, arg);
		}
		long now = player.level().getGameTime();
		Op o = OPS.get(player.getUUID());
		if (o == null || !o.op.equals(op) || !o.arg.equals(arg)) {
			// (begun before a restart, or another step's: begun again)
			begin(player, giver, op, arg);
			o = OPS.get(player.getUUID());
		}
		ZFighterSagas.Data data = ZFighterSagas.of(player);
		String out = switch (op) {
			case "saga" -> {
				int saga = ZFighterSagas.index(arg);
				if (saga < 0) {
					yield "none";
				}
				if (data.active() && data.saga() == saga || data.finished(saga)) {
					yield data.finished(saga) ? "done" : "begun";
				}
				if (!ZFighterSagas.canStart(player, saga)) {
					yield "none";
				}
				if (now - o.since >= ASK_AGAIN && giver != null && giver.distanceTo(player) <= ASK_NEAR) {
					o.since = now;
					start(player, giver, o);
				}
				yield null;
			}
			case "wait" -> {
				int[] at = sagaStep(arg);
				if (at == null) {
					yield "none";
				}
				if (data.active() && data.saga() == at[0]) {
					yield data.step() > at[1] ? "done" : null;
				}
				yield data.finished(at[0]) ? "done" : "lost";
			}
			case "fate" -> ZFighterMemory.fresh(player, arg);
			case "lesson" -> data.finished(ZFighterSagas.index("ashes")) ? "done" : o.result;
			default -> o.result;
		};
		if (out == null && o.result == null && now - o.since > AGAIN && again(op)) {
			o.since = now;
			start(player, giver, o);
		}
		if (out != null) {
			OPS.remove(player.getUUID());
		}
		return out;
	}

	/** The beats that are scenes, begun again if they've gone quiet (a restart, the fighter walked off). */
	private static boolean again(String op) {
		return switch (op) {
			case "palm", "lesson", "pillars", "chamber_door", "show_form", "scar", "home" -> true;
			default -> false;
		};
	}

	private static void start(ServerPlayer player, @Nullable LivingEntity giver, Op o) {
		switch (o.op) {
			case "saga" -> {
				int saga = ZFighterSagas.index(o.arg);
				if (saga >= 0 && ZFighterSagas.canStart(player, saga)) {
					IntConsumer go = difficulty -> ZFighterSagas.start(player, saga, difficulty, true);
					if (giver == null) {
						go.accept(ZFighterSagas.NORMAL);
					} else {
						askDifficulty(player, giver, go);
					}
				}
			}
			case "pass" -> {
				int[] at = sagaStep(o.arg);
				ZFighterSagas.Data data = ZFighterSagas.of(player);
				if (at != null && data.active() && data.saga() == at[0] && data.step() == at[1]) {
					ZFighterSagas.advance(player, giver);
				}
				o.result = "done";
			}
			case "wait" -> {
			}
			case "fate" -> ZFighterMemory.unfresh(player, o.arg);
			case "palm" -> {
				if (giver == null) {
					o.result = "struck";
				} else {
					ZFighterAshes.palm(player, giver, () -> o.result = "struck");
				}
			}
			case "lesson" -> {
				if (giver == null) {
					o.result = "done";
				} else {
					ZFighterAshes.lesson(player, giver, () -> {
						ZFighterSagas.Data data = ZFighterSagas.of(player);
						if (data.active() && ZFighterSagas.key(data.saga()).equals("ashes") && data.step() == ZFighterSagas.stepCount(data.saga()) - 1) {
							ZFighterSagas.advance(player, giver);
						}
						o.result = "done";
					});
				}
			}
			case "pillars" -> {
				if (giver == null) {
					o.result = "curious";
				} else {
					ZFighterSkyBeats.pillars(player, giver, why -> o.result = why);
				}
			}
			case "chamber_door" -> {
				if (giver == null) {
					o.result = "done";
				} else {
					ZFighterSkyBeats.toDoor(player, giver, () -> o.result = "done");
				}
			}
			case "show_form" -> {
				if (giver == null) {
					o.result = "done";
				} else {
					ZFighterSkyBeats.showForm(player, giver, () -> o.result = "done");
				}
			}
			case "pulse" -> {
				ZFighterSkyBeats.pulse(player);
				o.result = "done";
			}
			case "scar" -> {
				if (giver == null) {
					o.result = "done";
				} else {
					ZFighterCrown.scar(player, giver, () -> o.result = "done");
				}
			}
			case "band" -> {
				ZFighterCrown.giveBand(player);
				o.result = "done";
			}
			case "home" -> {
				if (giver == null) {
					o.result = "done";
				} else {
					ZFighterCrown.home(player, giver, () -> o.result = "done");
				}
			}
			default -> o.result = "none";
		}
	}

	/** {saga index, step} from "key:step", or null. */
	private static int @Nullable [] sagaStep(String arg) {
		int colon = arg.indexOf(':');
		if (colon < 0) {
			return null;
		}
		int saga = ZFighterSagas.index(arg.substring(0, colon));
		try {
			return saga < 0 ? null : new int[] {saga, Integer.parseInt(arg.substring(colon + 1))};
		} catch (NumberFormatException e) {
			return null;
		}
	}

	// ---- shared bits of the sagas' scenes ------------------------------------------------------------------------------

	/**
	 * (S1) A master looks the fighter over and asks how hard he should be on them: on the hails wheel with Kingdoms (a
	 * bubble, answered by right click or the wheel), and {@code then} hears the difficulty picked. Without a way to answer,
	 * it's as hard as it takes.
	 */
	static void askDifficulty(ServerPlayer player, LivingEntity master, IntConsumer then) {
		if (!ZFighterNpcs.canAsk()) {
			then.accept(ZFighterSagas.NORMAL);
			return;
		}
		ZFighterNpcs.ask(player, master, Component.translatable("talk.jaymospowers.zfighter.saga.difficulty"), List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.saga.easy", true, () -> then.accept(ZFighterSagas.EASY)),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.saga.normal", true, () -> then.accept(ZFighterSagas.NORMAL)),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.saga.hard", true, () -> then.accept(ZFighterSagas.HARD))));
	}

	/** {@code who} says {@code words} to {@code player}: in a bubble with Kingdoms, else as their words in chat. */
	static void tell(ServerPlayer player, Entity who, Component words) {
		if (!ZFighterKingdoms.say(who, words, SAID, HEARD)) {
			player.sendSystemMessage(Component.translatable("talk.jaymospowers.zfighter.says", who.getDisplayName(), words));
		}
	}

	/** A pupil of {@code master}'s: a grown villager near him, not him. */
	static @Nullable Villager pupil(ServerLevel level, LivingEntity master) {
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, master.getBoundingBox().inflate(10.0),
			v -> v != master && v.isAlive() && !v.isBaby() && !v.isSleeping() && !v.entityTags().contains(ZFighterMasters.TAG))) {
			double d = v.distanceToSqr(master);
			if (d < bestD) {
				best = v;
				bestD = d;
			}
		}
		return best;
	}

	/** Whether it's the low sun of evening (or the first of the dark) where {@code level} is. */
	static boolean dusk(ServerLevel level) {
		long time = Math.floorMod(level.getOverworldClockTime(), 24000L);
		return time >= 11000L && time <= 14000L;
	}
}
