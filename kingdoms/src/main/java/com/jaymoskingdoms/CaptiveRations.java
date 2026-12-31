package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Callouts;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * A captive's rations. Andy (2026-12-06), held in a goblin camp's chains: "make them feed you and give you water". The
 * camp's fire ({@link Firesides}) fed a captive only when they happened to be sat close by it, and nobody brought water at
 * all, so a player on a stake went hungry and parched however well they kept their place.
 * <p>
 * Now a player in a camp's shackle ({@link StoryHard#shackled}) who keeps their place ({@link CaptiveConduct#behaving}) and
 * is getting hungry ({@link #HUNGRY}) or thirsty ({@link #THIRSTY}, Jaymo's Kitchen's thirst) is seen to by the nearest of
 * their captors who is free ({@link #free}): he walks over and hands them something to eat out of the camp's stores
 * ({@link CampLarder}; a heel of bread when the stores have nothing ready to eat), and holds a waterskin to their lips
 * ({@link #WATER}). One kept from food for stealing ({@link CaptiveConduct#starved}) still gets water. A captor who can't
 * reach them gives up after {@link #GIVE_UP}; either way nobody comes again for {@link #GAP}.
 */
final class CaptiveRations {
	// ================================================================================================================
	// Tuning
	/** How often captives are looked at (ticks). */
	static final int EVERY = 20;
	/** Fed at or below this food (of 20): where health stops coming back on its own and lower. */
	static final int HUNGRY = 14;
	/** Given water at or below this (of Kitchen's 20); a drink gives this much. */
	static final int THIRSTY = 12, WATER = 8;
	/** How far a captor comes from (blocks); how near he has to be to hand it over (blocks). */
	static final double RANGE = 32.0, HAND = 2.2;
	/** A captor who hasn't reached them by now gives up (ticks); after a visit, or a give-up, none for this long (ticks). */
	static final int GIVE_UP = 400, GAP = 1200;
	/** Lines each kind of callout has. */
	static final int LINES = 3;
	// ================================================================================================================

	private static final class Visit {
		final Mob captor;
		final boolean food, water;
		final long since;

		Visit(Mob captor, boolean food, boolean water, long since) {
			this.captor = captor;
			this.food = food;
			this.water = water;
			this.since = since;
		}
	}

	private static final Map<UUID, Visit> VISITS = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private CaptiveRations() {
	}

	static void register() {
		for (String kind : new String[] {"captive.feed", "captive.water", "captive.both"}) {
			Callouts.LINES.put(kind, LINES);
		}
		ServerTickEvents.END_SERVER_TICK.register(CaptiveRations::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			VISITS.clear();
			NEXT.clear();
		});
	}

	/** {@code m} is on their way to a captive with food or water. */
	static boolean bringing(Mob m) {
		for (Visit v : VISITS.values()) {
			if (v.captor == m) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			Visit visit = VISITS.get(id);
			if (!StoryHard.shackled(player) || !player.isAlive() || player.isSpectator()) {
				if (visit != null) {
					done(player, visit);
				}
				NEXT.remove(id);
				continue;
			}
			long now = player.level().getGameTime();
			if (visit != null) {
				step(player, visit, now);
				continue;
			}
			if (now % EVERY != 0L || NEXT.getOrDefault(id, Long.MIN_VALUE) > now || !waiting(player)) {
				continue;
			}
			boolean food = hungry(player);
			boolean water = thirsty(player);
			if (!food && !water) {
				continue;
			}
			Mob captor = nearestFree(player);
			if (captor != null) {
				VISITS.put(id, new Visit(captor, food, water, now));
			}
		}
	}

	/** {@code player} is a captive keeping their place and quietly on their stake: not being dealt with, out, or led. */
	private static boolean waiting(ServerPlayer player) {
		return CaptiveConduct.behaving(player) && CaptiveConduct.settled(player) && !CaptiveOutings.out(player)
			&& com.jaymoskingdoms.forms.Lasso.holderOf(player) == null && !Downed.isDowned(player);
	}

	/** Hungry enough to be fed, and not kept from food for stealing. */
	private static boolean hungry(ServerPlayer player) {
		return player.getFoodData().getFoodLevel() <= HUNGRY && !CaptiveConduct.starved(player);
	}

	/** Thirsty enough to be given water (Kitchen's thirst; never without Kitchen, nor for one who drinks fire). */
	private static boolean thirsty(ServerPlayer player) {
		return !KitchenCompat.fireDrinker(player) && KitchenCompat.water(player) <= THIRSTY;
	}

	/** The nearest of {@code player}'s captors free to see to them, or null. */
	private static @Nullable Mob nearestFree(ServerPlayer player) {
		int camp = StoryHard.shackleCamp(player);
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob m : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE), m -> free(m, camp))) {
			double d = m.distanceToSqr(player);
			if (d < bestDistance) {
				best = m;
				bestDistance = d;
			}
		}
		return best;
	}

	/** {@code m} is one of camp {@code camp}'s captors, on its feet, awake, fighting nobody and not busy at something else. */
	private static boolean free(Mob m, int camp) {
		return m.isAlive() && !m.isNoAi() && !m.isBaby() && !m.isPassenger() && !Downed.isDowned(m) && m.getTarget() == null
			&& Comrades.target(m) == null && !m.isSleeping() && !CampNights.asleep(m) && !CaptorRounds.away(m) && !CaptorRounds.busy(m) && !CampPosts.away(m)
			&& !CaptiveOutings.busy(m) && !CaptiveConduct.dealing(m) && !CampSuppers.eating(m) && !bringing(m)
			&& Temperaments.humanoid(m) && CaptiveConduct.captor(m, camp);
	}

	private static void step(ServerPlayer player, Visit visit, long now) {
		Mob captor = visit.captor;
		if (!waiting(player) || captor.isRemoved() || !captor.isAlive() || Downed.isDowned(captor) || captor.getTarget() != null
			|| captor.level() != player.level() || now - visit.since > GIVE_UP) {
			done(player, visit);
			return;
		}
		if (captor.distanceToSqr(player) > HAND * HAND) {
			if (now % 10L == 0L || captor.getNavigation().isDone()) {
				captor.getNavigation().moveTo(player, 0.8);
			}
			return;
		}
		captor.getNavigation().stop();
		captor.getLookControl().setLookAt(player, 30.0F, 30.0F);
		captor.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ServerLevel level = player.level();
		// asked again at the stake: they may have eaten or drunk on their own while he walked over
		boolean fed = visit.food && hungry(player);
		boolean watered = visit.water && thirsty(player) && KitchenCompat.drink(player, WATER);
		if (fed) {
			ItemStack meal = meal(level, player);
			if (!player.getInventory().add(meal)) {
				player.drop(meal, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
			player.sendOverlayMessage(Component.translatable(watered ? "message.jaymoskingdoms.rations.both" : "message.jaymoskingdoms.rations.food", meal.getHoverName())
				.withStyle(ChatFormatting.GRAY));
		}
		if (watered) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 0.7F, 1.0F);
			if (!fed) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.rations.water").withStyle(ChatFormatting.GRAY));
			}
		}
		if (fed || watered) {
			Callouts.say(captor, fed && watered ? "captive.both" : fed ? "captive.feed" : "captive.water", player, true);
		}
		done(player, visit);
	}

	/** Something to eat out of the camp's stores round {@code player}'s stake, ready to eat; else a heel of bread. */
	private static ItemStack meal(ServerLevel level, ServerPlayer player) {
		StoryHard.Shackle shackle = player.getAttached(StoryHard.SHACKLE);
		if (shackle != null) {
			ItemStack stored = CampLarder.take(level, shackle.at(), s -> CampLarder.food(s) && !s.is(KitchenSpits.ROASTABLE));
			if (!stored.isEmpty()) {
				return stored;
			}
		}
		return new ItemStack(Items.BREAD);
	}

	/** The visit is over, whether he got there or gave up: he goes back to his day, and nobody comes for a while. */
	private static void done(ServerPlayer player, Visit visit) {
		VISITS.remove(player.getUUID());
		if (!visit.captor.isRemoved() && visit.captor.getTarget() == null) {
			visit.captor.getNavigation().stop();
		}
		NEXT.put(player.getUUID(), player.level().getGameTime() + GAP);
	}
}
