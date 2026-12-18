package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Andy's pick b4 (2026-12-17): "The camp captive talk works in the cells too: chat, rumours, plot an escape together, toss
 * things to a cellmate, make a scene to draw the jailer. Some help, some inform the jailer, by temperament as your camp
 * ruling said."
 * <p>
 * Held in a realm's cells yourself, a crook held there ({@link Hearings#heldCrook}) is talked to as a fellow captive is in
 * a camp ({@link PrisonTalk}): the friendly, funny and mean acts win or lose their trust (kept with them, the same trust
 * as in the camps), and the Plot topic opens:
 * <ul>
 * <li><b>When do they look away?</b> When the jailer next walks the cells, and when the bread comes.</li>
 * <li><b>How do I get loose?</b> A tip each time: the soft mortar low in the back wall, his key and how close he leans at
 * mealtimes, whether he takes coin, a pick at the lock, a friend outside to pay your fine, lying down to be heard sooner.</li>
 * <li><b>What have you heard?</b> Rumours of the cells: who else is held and for what, the fixer who buys his men out,
 * the ruler's pardons.</li>
 * <li><b>Make a scene for me</b>: they shout and rattle the bars, and the jailer leaves his desk for their cell.</li>
 * <li><b>Tonight: we all run</b>: a cellmate who agrees comes out with you when you go ({@link #comes}).</li>
 * <li><b>Got anything sharp?</b> One who has been in a while may have a bent pin or a sliver of flint hidden, and slides
 * it across to you, if the jailer isn't watching.</li>
 * <li><b>Here, take this</b>: food or coin from your hand.</li>
 * </ul>
 * Who goes along with it is by temperament ({@link PrisonTalk#plotting}); one sour on you (the greedy, the spiteful)
 * calls the jailer instead, who comes and goes through your cell for picks and keys, and they're the lighter for it at
 * their hearing.
 */
final class CellTalk {
	/** How near a fellow prisoner must be to talk (blocks): across the corridor, a cell or two along. */
	static final double NEAR = 10.0;
	/** A scene again from the same prisoner only after this long; it starts this long after they agree (ticks). */
	static final long STIR_GAP = 20L * 60 * 4;
	/** A plan to run together holds this long (ticks). */
	static final long RUN_TICKS = 24000L;
	/** Something slipped across: once per prisoner per player; the chance, more for each day held, and that it's a pick (a crook of note). */
	static final float PASS_CHANCE = 0.3F, PASS_PER_DAY = 0.15F, PASS_PICK = 0.6F;
	/** They inform only if the jailer is this near (blocks), and not again for this long. */
	static final double INFORM_HEARD = 24.0;
	static final long INFORM_GAP = 20L * 60 * 5;
	static final int LINES = 3, TIPS = 6, RUMOURS = 4;

	private static final Map<UUID, Long> STIRRED = new HashMap<>(), INFORMED = new HashMap<>();
	/** Prisoner → player they'll run with → until when. */
	private static final Map<UUID, Map<UUID, Long>> RUNS = new HashMap<>();
	/** Prisoner → players they've passed something to. */
	private static final Map<UUID, java.util.Set<UUID>> PASSED = new HashMap<>();
	/** Prisoner → player → the next tip / rumour. */
	private static final Map<UUID, Map<UUID, int[]>> NEXT = new HashMap<>();
	/** Scenes about to start: prisoner → when. */
	private static final Map<Villager, Long> SCENES = new HashMap<>();

	private CellTalk() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(CellTalk::tick);
		// (Andy 2026-12-18: "right clicking or greeting a prisoner should start the talk"; his pick p5) a plain right-click on a
		// fellow prisoner, held here yourself, gets their low talk as a fellow captive's in a camp does, not their everyday
		// menu: they turn to you and talk quietly, and the hail wheel's Plot topic is where the rest is said
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sp) || sp.isShiftKeyDown()
				|| !(world instanceof ServerLevel level) || !(entity instanceof Villager v) || !talks(sp, v)) {
				return InteractionResult.PASS;
			}
			clicked(level, sp, v);
			return InteractionResult.SUCCESS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			STIRRED.clear();
			INFORMED.clear();
			RUNS.clear();
			PASSED.clear();
			NEXT.clear();
			SCENES.clear();
		});
	}

	/** Whether {@code player}, held in a realm's cells, talks to {@code mob} as a fellow prisoner there. */
	static boolean talks(ServerPlayer player, LivingEntity mob) {
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		if (jail == null || Hearings.outOfCell(player) || !(mob instanceof Villager) || mob.distanceTo(player) > NEAR
			|| !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Hearings.Crook c = Hearings.crook(level.getServer(), mob.getUUID());
		return c != null && c.realm() == jail.realm();
	}

	/** Whether {@code act} is one a fellow prisoner answers here (the rest go on to the hail wheel's own answers). */
	static boolean answers(Hails.Act act) {
		return act.topic == Hails.Topic.FRIENDLY || act.topic == Hails.Topic.FUNNY || act.topic == Hails.Topic.MEAN && act != Hails.Act.LIFT_KEYS
			&& act != Hails.Act.PRESS_CULPRIT && act != Hails.Act.CALL_GUARD || act.topic == Hails.Topic.PRISON || act == Hails.Act.ASK_HEARD;
	}

	/** What {@code player} can say to {@code mob}, a fellow prisoner ({@link Hails.Act#bit}s). */
	static long acts(ServerPlayer player, Mob mob) {
		long acts = Hails.FRIENDLY | Hails.FUNNY | Hails.MEAN | Hails.Act.ASK_WATCH.bit() | Hails.Act.ASK_WAY.bit() | Hails.Act.ASK_HEARD.bit()
			| Hails.Act.STIR.bit() | Hails.Act.ASK_PASS.bit();
		if (sameCell(player, mob)) {
			acts |= Hails.Act.TOGETHER_RUN.bit();
		}
		if (PrisonTalk.giveable(player.getMainHandItem())) {
			acts |= Hails.Act.GIVE.bit();
		}
		return acts;
	}

	private static boolean sameCell(ServerPlayer player, Mob mob) {
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		if (jail == null || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		Gaols.Gaol g = Gaols.known(level.getServer(), jail.realm());
		Hearings.Crook c = Hearings.crook(level.getServer(), mob.getUUID());
		return g != null && c != null && (g.pit() || g.cellOf(jail.cell()) == g.cellOf(c.cell()));
	}

	/** (From {@link Breakouts#slipped}) Whether {@code v}, {@code player}'s cellmate, agreed to come out with them. */
	static boolean comes(Villager v, ServerPlayer player) {
		Long until = RUNS.getOrDefault(v.getUUID(), Map.of()).get(player.getUUID());
		return until != null && until >= v.level().getGameTime() || PrisonTalk.together(v, player);
	}

	/** A plain right-click on {@code v}, a fellow prisoner: they turn to {@code player} and talk low (gagged, they only mumble). */
	static void clicked(ServerLevel level, ServerPlayer player, Villager v) {
		Captives.face(v, player);
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (Gags.gagged(v)) {
			Speech.sayTo(level, v, player, Component.translatable("speech.jaymoskingdoms.gagged"), Speech.WHITE);
			return;
		}
		say(level, player, v, (PrisonTalk.trust(v, player, 0) < 0 ? "hush.sour." : "hush.") + level.getRandom().nextInt(LINES), Speech.WHITE);
	}

	// ---- their answers -------------------------------------------------------------------------------------------------

	/** {@code v}, held in the cells, answers {@code act} from {@code player}, held there too. */
	static void answer(ServerLevel level, ServerPlayer player, Villager v, Hails.Act act) {
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		RandomSource random = level.getRandom();
		switch (act) {
			case GIVE -> give(level, player, v);
			case ASK_WATCH -> {
				if (willing(level, player, v, false)) {
					watch(level, player, v);
				}
			}
			case ASK_WAY -> {
				if (willing(level, player, v, false)) {
					say(level, player, v, "tip." + next(v, player, 0, TIPS), Speech.WHITE);
				}
			}
			case ASK_HEARD -> rumour(level, player, v);
			case STIR -> stir(level, player, v);
			case TOGETHER_RUN -> {
				if (willing(level, player, v, true)) {
					RUNS.computeIfAbsent(v.getUUID(), k -> new HashMap<>()).put(player.getUUID(), level.getGameTime() + RUN_TICKS);
					say(level, player, v, "run.yes." + random.nextInt(LINES), Speech.WHITE);
				}
			}
			case ASK_PASS -> {
				if (willing(level, player, v, false)) {
					pass(level, player, v);
				}
			}
			case ANTAGONIZE, MOCK, RUDE_GESTURE, LAUGH -> {
				PrisonTalk.trust(v, player, -PrisonTalk.MEAN_COST);
				say(level, player, v, "mean." + random.nextInt(LINES), Speech.YELLOW);
			}
			default -> {
				int liking = act == Hails.Act.GREET ? 1 : Hails.liking(act, Temperaments.of(v));
				if (PrisonTalk.trust(v, player, 0) < 0 && liking > 0) {
					liking = 0;
				}
				say(level, player, v, (liking > 0 ? "warm." : "flat.") + random.nextInt(LINES), Speech.WHITE);
				if (liking != 0) {
					PrisonTalk.trust(v, player, liking > 0 ? 1 : -1);
				}
			}
		}
	}

	/** Whether {@code v} goes along with a plot ({@code stir}: a scene or a run; else what they know); or they say why not, or tell the jailer. */
	private static boolean willing(ServerLevel level, ServerPlayer player, Villager v, boolean stir) {
		if (PrisonTalk.together(v, player)) {
			return true;
		}
		PrisonTalk.Plotting p = PrisonTalk.plotting(Temperaments.of(v));
		int trust = PrisonTalk.trust(v, player, 0);
		if (trust <= p.informs() && inform(level, player, v)) {
			return false;
		}
		if (p.scared() && jailerWatching(level, player)) {
			say(level, player, v, "scared." + level.getRandom().nextInt(LINES), Speech.YELLOW);
			return false;
		}
		if (trust < (stir ? p.stir() : p.share())) {
			say(level, player, v, "no." + (p.no() != null ? p.no() : "wary") + "." + level.getRandom().nextInt(LINES), Speech.YELLOW);
			return false;
		}
		return true;
	}

	private static @Nullable Faction realm(ServerLevel level, ServerPlayer player) {
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		return jail == null ? null : Factions.get(level.getServer(), jail.realm());
	}

	private static boolean jailerWatching(ServerLevel level, ServerPlayer player) {
		Faction f = realm(level, player);
		PathfinderMob jailer = f == null ? null : Gaols.jailerOf(level, f);
		return jailer != null && jailer.distanceTo(player) <= NEAR && jailer.hasLineOfSight(player);
	}

	/** {@code v} calls the jailer on {@code player}'s plotting: he comes and goes through their cell, and it's remembered at their own hearing. */
	private static boolean inform(ServerLevel level, ServerPlayer player, Villager v) {
		long now = level.getGameTime();
		Long last = INFORMED.get(v.getUUID());
		Faction f = realm(level, player);
		PathfinderMob jailer = f == null ? null : Gaols.jailerOf(level, f);
		Busts.Jail jail = player.getAttached(Busts.JAILED);
		Gaols.Gaol g = f == null ? null : Gaols.known(level.getServer(), f.id());
		if (last != null && now - last < INFORM_GAP || jailer == null || jail == null || g == null || jailer.distanceTo(v) > INFORM_HEARD) {
			return false;
		}
		INFORMED.put(v.getUUID(), now);
		Speech.say(level, v, Component.translatable("hail.jaymoskingdoms.cell.inform." + level.getRandom().nextInt(LINES)), Speech.RED, INFORM_HEARD);
		Gaols.call(level, f, g.pit() ? 0 : g.cellOf(jail.cell()), "inform");
		Hearings.lighten(level.getServer(), v.getUUID(), 1);
		return true;
	}

	/** When the jailer next walks the cells, and the bread. */
	private static void watch(ServerLevel level, ServerPlayer player, Villager v) {
		Faction f = realm(level, player);
		long next = f == null ? -1L : Gaols.nextRounds(level, f);
		String key = next < 0L ? "watch.none" : next < 20L * 60 ? "watch.soon" : "watch.later";
		say(level, player, v, key + "." + level.getRandom().nextInt(LINES), Speech.WHITE);
		say(level, player, v, "watch.meals", Speech.WHITE);
	}

	/** The next of {@code count} things {@code v} has to tell {@code player} ({@code which}: 0 tips, 1 rumours). */
	private static int next(Villager v, ServerPlayer player, int which, int count) {
		int[] at = NEXT.computeIfAbsent(v.getUUID(), k -> new HashMap<>()).computeIfAbsent(player.getUUID(),
			k -> new int[] {Math.floorMod(v.getUUID().hashCode(), TIPS), Math.floorMod(v.getUUID().hashCode() >> 4, RUMOURS)});
		int n = at[which];
		at[which] = (n + 1) % count;
		return n;
	}

	/** What they've heard in here: another prisoner and what for, the fixer, the ruler's pardons, a fine paid from outside. */
	private static void rumour(ServerLevel level, ServerPlayer player, Villager v) {
		int n = next(v, player, 1, RUMOURS);
		if (n == 0) {
			for (Map.Entry<String, Hearings.Crook> e : Hearings.crooks(level.getServer()).entrySet()) {
				if (!e.getKey().equals(v.getStringUUID()) && level.getEntity(UUID.fromString(e.getKey())) instanceof LivingEntity other) {
					Speech.sayTo(level, v, player, Component.translatable("hail.jaymoskingdoms.cell.rumour.prisoner", other.getDisplayName(),
						Component.translatable("crime.jaymoskingdoms." + e.getValue().crime())), Speech.WHITE);
					return;
				}
			}
			n = 1;
		}
		say(level, player, v, "rumour." + n, Speech.WHITE);
	}

	/** A scene: they shout and rattle, and the jailer leaves his desk for their cell. */
	private static void stir(ServerLevel level, ServerPlayer player, Villager v) {
		long now = level.getGameTime();
		Long last = STIRRED.get(v.getUUID());
		if (last != null && now - last < STIR_GAP) {
			say(level, player, v, "stir.again." + level.getRandom().nextInt(LINES), Speech.YELLOW);
			return;
		}
		if (!willing(level, player, v, true)) {
			return;
		}
		STIRRED.put(v.getUUID(), now);
		say(level, player, v, "stir.yes." + level.getRandom().nextInt(LINES), Speech.WHITE);
		SCENES.put(v, now + PrisonTalk.STIR_DELAY);
	}

	private static void tick(MinecraftServer server) {
		if (SCENES.isEmpty()) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		SCENES.entrySet().removeIf(e -> {
			if (now < e.getValue()) {
				return false;
			}
			Villager v = e.getKey();
			Hearings.Crook c = Hearings.crook(server, v.getUUID());
			Faction f = c == null ? null : Factions.get(server, c.realm());
			Gaols.Gaol g = f == null ? null : Gaols.known(server, f.id());
			if (v.isAlive() && g != null) {
				Speech.say(level, v, Component.translatable("hail.jaymoskingdoms.cell.scene." + level.getRandom().nextInt(LINES)), Speech.RED, 24.0);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.CHAIN_HIT, SoundSource.NEUTRAL, 1.2F, 0.8F);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 1.2F, 0.8F);
				Gaols.call(level, f, g.pit() ? 0 : g.cellOf(c.cell()), "stir");
			}
			return true;
		});
	}

	/** Got anything sharp? Once, one who's been in a while slides something across: a bent pin, or a sliver of flint. */
	private static void pass(ServerLevel level, ServerPlayer player, Villager v) {
		java.util.Set<UUID> passed = PASSED.computeIfAbsent(v.getUUID(), k -> new java.util.HashSet<>());
		Hearings.Crook c = Hearings.crook(level.getServer(), v.getUUID());
		if (passed.contains(player.getUUID()) || c == null) {
			say(level, player, v, "pass.none." + level.getRandom().nextInt(LINES), Speech.WHITE);
			return;
		}
		if (jailerWatching(level, player)) {
			say(level, player, v, "pass.watched." + level.getRandom().nextInt(LINES), Speech.YELLOW);
			return;
		}
		passed.add(player.getUUID());
		long days = Math.max(0L, (level.getGameTime() - (c.until() > 0L ? c.until() - Hearings.CROOK_DAYS * 24000L : level.getGameTime())) / 24000L);
		if (level.getRandom().nextFloat() >= PASS_CHANCE + PASS_PER_DAY * days + 0.1F * c.notoriety()) {
			say(level, player, v, "pass.none." + level.getRandom().nextInt(LINES), Speech.WHITE);
			return;
		}
		ItemStack thing = c.notoriety() >= 2 && level.getRandom().nextFloat() < PASS_PICK ? new ItemStack(Lockpicking.CRUDE_LOCKPICK) : new ItemStack(Items.FLINT);
		say(level, player, v, "pass.yes." + level.getRandom().nextInt(LINES), Speech.WHITE);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.4F, 1.4F);
		if (!player.getInventory().add(thing)) {
			player.spawnAtLocation(level, thing);
		}
	}

	/** Here, take this: one bite of food, or a little coin, from your hand; it buys their trust (the greedy's more). */
	private static void give(ServerLevel level, ServerPlayer player, Villager v) {
		ItemStack hand = player.getMainHandItem();
		if (!PrisonTalk.giveable(hand)) {
			return;
		}
		// (one coin, or one bite)
		hand.shrink(1);
		int trust = Temperaments.is(v, Temperaments.Temperament.GREEDY) ? PrisonTalk.GIFT_GREEDY : Temperaments.is(v, Temperaments.Temperament.SPITEFUL) ? 0 : 1;
		PrisonTalk.trust(v, player, trust);
		say(level, player, v, "gift." + level.getRandom().nextInt(LINES), Speech.WHITE);
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.5F, 1.0F);
	}

	private static void say(ServerLevel level, ServerPlayer player, Villager v, String key, int color) {
		// (in their tongue: words a player who doesn't speak it doesn't know, Speech.sayTo)
		Speech.sayTo(level, v, player, Component.translatable("hail.jaymoskingdoms.cell." + key), color);
	}
}
