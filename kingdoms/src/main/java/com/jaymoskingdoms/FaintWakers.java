package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.594) Andy (2026-11-05): "Villagers near you can wake you and either hint at what happened, outright tell you and
 * give you a drink from theirs, or just steal from you".
 * <p>
 * A player passed out from hunger or thirst (Jaymo's Powers' {@code Fainting}) who lies within {@link #RANGE} of one of a
 * settlement's people in sight of them ({@link Recollections#rememberer}: villagers, guards, workers) draws the nearest
 * over. What they do there goes by their temperament ({@link Temperaments}; {@link #choose}):
 * <ul>
 * <li><b>Hint:</b> they shake you awake and, as the black lifts, say something that only hints at it ("you're white as a
 * sheet, when did you last eat?"), softly, plainly or gruffly by temperament.</li>
 * <li><b>Tell and help:</b> they shake you awake and tell you straight that you fainted from thirst (or hunger), and hand
 * you something from what they carry ({@link #hand}). Andy (2026-11-23): "MCA should give you the item instead of using it
 * on you. for example if they say drink this water you're thirsty, if they give a canteen they'll ask for it back." For
 * thirst a bottle of water from their pack, else their waterskin, lent ({@link Loan}): a little later
 * ({@link #ASK_AFTER}), or as soon as you walk off ({@link #WALK_OFF}), they ask for it back, and using it on them hands it
 * back. A villager with no waterskin in their pack has their own on them (a leather one, clean water). For hunger the first
 * plain food in their pack; with none, they only tell you, and say they've nothing on them. A bottle or food is yours to
 * keep. One who drinks fire (an Emberborn) is handed food.</li>
 * <li><b>Steal:</b> they don't wake you. They go through your pack while you're out and walk off with something
 * ({@link #steal}): you come round with it gone. A villager keeps it in their own inventory, so picking their pocket
 * (Pickpocket) can win it back. Guards and other settlement folk never steal.</li>
 * </ul>
 * Andy (2026-11-20): "players and npcs should be able to wake players who faint". Your own companions ({@link Bonds#companions})
 * come first, from as far as {@link #COMPANION_RANGE} and without needing to see you: they always wake you (hint or tell by
 * temperament), never rob you. Nobody who'd carry you off wakes you first: a camp's raiders and the like
 * ({@link Captors#sentient}), or a guard of a realm that wants you in its cells ({@link HeldBack#wants}).
 * <p>
 * Speech bubbles only, no chat. One waker per faint; nobody comes while you're downed, carried or otherwise out of play.
 */
public final class FaintWakers {
	/** How far a waker may be (blocks), how close they come to act, and how long they may take to get there (ticks). */
	static final double RANGE = 16.0, REACH = 2.2;
	/** How far your own companions come from to wake you (blocks), and their pace getting there (a villager's, others'). */
	static final double COMPANION_RANGE = 32.0, COMPANION_FOLK_SPEED = 1.2;
	static final float COMPANION_VILLAGER_SPEED = 0.8F;
	static final int GIVE_UP_TICKS = 300;
	/** Walking over: a villager's speed, and settlement folk's. */
	static final float VILLAGER_SPEED = 0.6F;
	static final double FOLK_SPEED = 1.0;
	/** After shaking them, how long before they speak (ticks): the letterbox is opening. */
	static final int SPEAK_AFTER = 30;
	/**
	 * A lent waterskin: how long before they ask for it back and before they give it up for lost (ticks); how far you walk
	 * off before they call after you, and how far they're heard from (blocks).
	 */
	static final int ASK_AFTER = 400, FORGET_LOAN = 12000;
	static final double WALK_OFF = 10.0, HEARD = 24.0;
	/** At or under this much food, a waker hands you a bite to eat (Andy's pick, 2026-12-09); lines for a greedy one selling it. */
	static final int HUNGRY = 10, BITE_LINES = 2;
	/** Lines per tone for a helper with nothing on them to give. */
	static final int EMPTY_LINES = 2;
	/** A thief takes a whole stack of at most this many, else half of it. */
	static final int STEAL_WHOLE = 8;
	/** Lines per moment per tone. */
	static final int LINES = 3;

	enum Deed {
		HINT, TELL, STEAL
	}

	private static final class Waker {
		final Mob mob;
		final Deed deed;
		final long since;
		/** One of the fainted player's own companions (hurries, never steals). */
		final boolean companion;
		/** When they shook the player awake (game time), or -1 while walking over. */
		long woke = -1;

		Waker(Mob mob, Deed deed, long since, boolean companion) {
			this.mob = mob;
			this.deed = deed;
			this.since = since;
			this.companion = companion;
		}
	}

	/** Fainted player → whoever is on their way to them (or about to speak). */
	private static final Map<UUID, Waker> WAKERS = new HashMap<>();
	/** Fainted players already seen to this faint (no second waker). */
	private static final Map<UUID, Long> SEEN = new HashMap<>();
	/** Player → the waterskin lent them, while it's out. Not saved: after a restart it's theirs. */
	private static final Map<UUID, Loan> LOANS = new HashMap<>();

	/** A waterskin lent: by whom, of what kind, when, and whether they've asked for it yet (in time, and as you left). */
	private static final class Loan {
		final Mob lender;
		final Item item;
		final long since;
		boolean asked, called;

		Loan(Mob lender, Item item, long since) {
			this.lender = lender;
			this.item = item;
			this.since = since;
		}
	}

	private FaintWakers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(FaintWakers::tick);
		ServerTickEvents.END_SERVER_TICK.register(FaintWakers::loans);
		// the lent waterskin used on its owner: handed back
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (world.isClientSide() || !(player instanceof ServerPlayer sp)) {
				return InteractionResult.PASS;
			}
			Loan loan = LOANS.get(sp.getUUID());
			if (loan == null || loan.lender != entity || !sp.getItemInHand(hand).is(loan.item)) {
				return InteractionResult.PASS;
			}
			giveBack(sp, hand, loan);
			return InteractionResult.SUCCESS;
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WAKERS.clear();
			SEEN.clear();
			LOANS.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			Waker w = WAKERS.get(id);
			if (w != null) {
				if (!follow(player, w)) {
					release(w.mob);
					WAKERS.remove(id);
				}
				continue;
			}
			if (!PowersCompat.fainted(player)) {
				SEEN.remove(id);
				continue;
			}
			if (player.tickCount % 10 != 0 || SEEN.containsKey(id) || Downed.isDowned(player)) {
				continue;
			}
			long now = player.level().getGameTime();
			Mob companion = companion(player);
			if (companion != null) {
				SEEN.put(id, now);
				WAKERS.put(id, new Waker(companion, choose(companion, false), now, true));
				continue;
			}
			Mob mob = nearest(player);
			if (mob != null) {
				SEEN.put(id, now);
				WAKERS.put(id, new Waker(mob, choose(mob, mob instanceof Villager), now, false));
			}
		}
	}

	/** The nearest of {@code player}'s own companions free to come over, seen or not. */
	private static @Nullable Mob companion(ServerPlayer player) {
		Mob best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob m : Bonds.companions(player, COMPANION_RANGE)) {
			if (!(m instanceof PathfinderMob) || m.isSleeping() || m.isPassenger() || m.getTarget() != null || PowersCompat.outOfPlay(m) || waking(m)) {
				continue;
			}
			double d = m.distanceToSqr(player);
			if (d < bestD) {
				best = m;
				bestD = d;
			}
		}
		return best;
	}

	/** Whether {@code m} is already on its way to wake someone. */
	private static boolean waking(Mob m) {
		for (Waker w : WAKERS.values()) {
			if (w.mob == m) {
				return true;
			}
		}
		return false;
	}

	/** The nearest of a settlement's people free to come over, in sight of {@code player}. */
	private static @Nullable Mob nearest(ServerPlayer player) {
		List<Mob> near = player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE), m -> free(m, player));
		Mob best = null;
		double bestD = Double.MAX_VALUE;
		for (Mob m : near) {
			double d = m.distanceToSqr(player);
			if (d < bestD) {
				best = m;
				bestD = d;
			}
		}
		return best;
	}

	private static boolean free(Mob m, ServerPlayer player) {
		if (!(m instanceof PathfinderMob) || !Recollections.rememberer(m) || !m.isAlive() || m.isBaby() || m.isSleeping() || m.isPassenger()
			|| m.getTarget() != null || Downed.isDowned(m) || PowersCompat.outOfPlay(m) || Approaches.talking(m) || !m.hasLineOfSight(player)) {
			return false;
		}
		// (those who'd carry them off don't rouse them first: TakenOut has them taken)
		return !waking(m) && !Captors.sentient(m) && !HeldBack.wants(player, m);
	}

	/** What {@code mob} does for (or to) someone passed out, by temperament; {@code canSteal} false, it never robs them. */
	static Deed choose(Mob mob, boolean canSteal) {
		float r = mob.getRandom().nextFloat();
		Temperaments.Temperament t = Temperaments.of(mob);
		// hint below the first share, tell below the second, steal past it
		float hint, tell;
		if (t == null) {
			hint = 0.5F;
			tell = 0.8F;
		} else {
			switch (t) {
				case GREEDY -> {
					hint = 0.15F;
					tell = 0.15F;
				}
				case SPITEFUL -> {
					hint = 0.4F;
					tell = 0.4F;
				}
				case KINDHEARTED, DEVOUT -> {
					hint = 0.15F;
					tell = 1.0F;
				}
				case CHEERFUL, TIMID, DUTIFUL -> {
					hint = 0.45F;
					tell = 0.95F;
				}
				case PROUD, HOTHEADED -> {
					hint = 0.7F;
					tell = 0.8F;
				}
				default -> {
					hint = 0.5F;
					tell = 0.8F;
				}
			}
		}
		if (r < hint) {
			return Deed.HINT;
		}
		if (r < tell) {
			return Deed.TELL;
		}
		// guards and settlement folk don't rob the fallen: they just rouse them
		return canSteal ? Deed.STEAL : Deed.HINT;
	}

	/** One tick of a waker's errand; false once it's over. */
	private static boolean follow(ServerPlayer player, Waker w) {
		Mob mob = w.mob;
		long now = player.level().getGameTime();
		if (!mob.isAlive() || mob.isRemoved() || mob.level() != player.level() || Downed.isDowned(mob) || !player.isAlive()
			|| Downed.isDowned(player)) {
			return false;
		}
		if (w.woke >= 0) {
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
			if (now - w.woke >= SPEAK_AFTER) {
				speak(player, w);
				return false;
			}
			return true;
		}
		if (!PowersCompat.fainted(player) || now - w.since > GIVE_UP_TICKS || mob.distanceTo(player) > (w.companion ? COMPANION_RANGE : RANGE) * 1.5) {
			return false;
		}
		if (mob.distanceTo(player) > REACH) {
			walk(mob, player, w.companion);
			return true;
		}
		hold(mob, player);
		if (w.deed == Deed.STEAL) {
			steal(player, mob);
			return false;
		}
		if (PowersCompat.bringRound(player)) {
			w.woke = now;
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(),
				SoundSource.PLAYERS, 0.6F, 0.8F);
			return true;
		}
		return false;
	}

	private static void speak(ServerPlayer player, Waker w) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		// (Overcome) a faint at something they saw: the wakers speak of that, and a drink steadies them all the same
		boolean overcome = PowersCompat.faintedOfOvercome(player);
		boolean thirst = overcome || PowersCompat.faintedOfThirst(player);
		String tone = SharedHistory.toneNoGreed(w.mob).key();
		String moment = w.deed == Deed.TELL ? "tell" : "hint";
		Component line = Component.translatable("faint.jaymoskingdoms." + moment + "." + (overcome ? "overcome" : thirst ? "thirst" : "hunger") + "." + tone + "."
			+ w.mob.getRandom().nextInt(LINES), Recollections.nameTo(player, w.mob));
		// (Andy: "MCA should give you the item instead of using it on you") what they carry, handed over with the line
		boolean drink = thirst && !KitchenCompat.fireDrinker(player);
		boolean gave = w.deed == Deed.TELL && hand(level, player, w.mob, drink);
		if (w.deed == Deed.TELL && !gave) {
			// nothing on them to give: they say so
			line = Component.translatable("faint.jaymoskingdoms.empty." + tone + "." + w.mob.getRandom().nextInt(EMPTY_LINES),
				Recollections.nameTo(player, w.mob));
		}
		Speech.tell(level, w.mob, player, line, Speech.WHITE);
		// (Andy, 2026-12-09: Frigyes woke him from a faint and gave him nothing to eat; his pick) anyone who wakes you hungry
		// gives you a bite from what they carry, unless already handed food just now
		boolean fed = gave;
		if (player.getFoodData().getFoodLevel() <= HUNGRY && !(gave && !drink)) {
			fed |= bite(level, player, w.mob);
		}
		// (Andy, 2026-12-09) a waking is a favour, thanked for as being got up from downed is; the more so with food or drink
		SharedHistory.woke(w.mob, player, fed);
	}

	/**
	 * {@code mob}, who woke hungry {@code player}, hands them a bite to eat from its pack ({@link Rescue#bite}: a villager
	 * with none has a crust of bread on them). The greedy sell it ({@link Temperaments#GREEDY_FEE}; no coin, no bite); the
	 * spiteful keep theirs. True if it was given free (a favour to thank them for).
	 */
	private static boolean bite(ServerLevel level, ServerPlayer player, Mob mob) {
		if (!(mob instanceof net.minecraft.world.entity.PathfinderMob helper) || Temperaments.is(mob, Temperaments.Temperament.SPITEFUL)) {
			return false;
		}
		ItemStack food = Rescue.bite(helper);
		if (food.isEmpty()) {
			return false;
		}
		boolean free = true;
		if (Temperaments.is(mob, Temperaments.Temperament.GREEDY)) {
			long took = com.jaymoskingdoms.money.Money.chargeUpTo(player, com.jaymoskingdoms.money.Money.worth(Temperaments.GREEDY_FEE));
			if (took <= 0L) {
				if (mob instanceof InventoryCarrier carrier && !food.is(Items.BREAD)) {
					carrier.getInventory().addItem(food);
				}
				Speech.tell(level, mob, player, Dialects.trShared(mob, "faint.jaymoskingdoms.bite.greedy_none." + mob.getRandom().nextInt(BITE_LINES)), Speech.GOLD);
				return false;
			}
			// sold, not given: no favour for it
			free = false;
			Speech.tell(level, mob, player, Dialects.trShared(mob, "faint.jaymoskingdoms.bite.greedy." + mob.getRandom().nextInt(BITE_LINES),
				com.jaymoskingdoms.money.Money.textPaid(player, took)), Speech.GOLD);
		}
		give(level, player, food);
		return free;
	}

	/**
	 * {@code mob} hands {@code player} something from what it carries: for {@code thirst} a bottle of water (Kitchen's clean
	 * water first), else its waterskin, lent ({@link Loan}); otherwise (or with no water) the first plain food. False if it
	 * had nothing to give.
	 */
	static boolean hand(ServerLevel level, ServerPlayer player, Mob mob, boolean thirst) {
		SimpleContainer pack = mob instanceof InventoryCarrier carrier ? carrier.getInventory() : null;
		if (thirst) {
			int bottle = find(pack, KitchenCompat::cleanWater);
			if (bottle < 0) {
				bottle = find(pack, FaintWakers::waterBottle);
			}
			if (bottle >= 0) {
				give(level, player, pack.removeItem(bottle, 1));
				return true;
			}
			int skin = find(pack, stack -> KitchenCompat.waterskinSips(stack) > 0);
			ItemStack lent = skin >= 0 ? pack.removeItem(skin, 1) : mob instanceof Villager ? KitchenCompat.filledWaterskin() : ItemStack.EMPTY;
			if (!lent.isEmpty()) {
				LOANS.put(player.getUUID(), new Loan(mob, lent.getItem(), level.getGameTime()));
				give(level, player, lent);
				return true;
			}
		}
		int food = find(pack, stack -> stack.has(DataComponents.FOOD) && !Approaches.NOT_FOOD.contains(stack.getItem()));
		if (food >= 0) {
			give(level, player, pack.removeItem(food, 1));
			return true;
		}
		return false;
	}

	/** A vanilla bottle of water. */
	private static boolean waterBottle(ItemStack stack) {
		if (!stack.is(Items.POTION)) {
			return false;
		}
		PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
		return contents != null && contents.is(Potions.WATER);
	}

	/** The first slot of {@code pack} holding what {@code wanted} takes; -1 if none, or no pack. */
	private static int find(@Nullable SimpleContainer pack, Predicate<ItemStack> wanted) {
		for (int i = 0; pack != null && i < pack.getContainerSize(); i++) {
			ItemStack stack = pack.getItem(i);
			if (!stack.isEmpty() && wanted.test(stack)) {
				return i;
			}
		}
		return -1;
	}

	/** Into {@code player}'s pack, or at their feet if it's full. */
	private static void give(ServerLevel level, ServerPlayer player, ItemStack stack) {
		if (stack.isEmpty()) {
			return;
		}
		if (!player.getInventory().add(stack)) {
			player.spawnAtLocation(level, stack);
		}
		player.getInventory().setChanged();
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5F, 1.2F);
	}

	// ---- a waterskin lent ------------------------------------------------------------------------------------------------

	/** Every second: lenders ask for their waterskins back, in time or as you walk off; a lost one is forgotten. */
	private static void loans(MinecraftServer server) {
		if (LOANS.isEmpty() || server.getTickCount() % 20 != 0) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Loan>> it = LOANS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Loan> e = it.next();
			Loan loan = e.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(e.getKey());
			Mob mob = loan.lender;
			if (player == null || !mob.isAlive() || mob.isRemoved() || !(mob.level() instanceof ServerLevel level) || player.level() != level
				|| level.getGameTime() - loan.since > FORGET_LOAN) {
				it.remove();
				continue;
			}
			if (Downed.isDowned(mob) || PowersCompat.outOfPlay(mob) || mob.distanceTo(player) > HEARD) {
				continue;
			}
			String tone = SharedHistory.toneNoGreed(mob).key();
			if (!loan.called && mob.distanceTo(player) > WALK_OFF) {
				loan.called = true;
				loan.asked = true;
				Speech.tell(level, mob, player, Component.translatable("faint.jaymoskingdoms.lent.walk_off." + tone, Recollections.nameTo(player, mob)),
					Speech.WHITE);
			} else if (!loan.asked && level.getGameTime() - loan.since >= ASK_AFTER) {
				loan.asked = true;
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				Speech.tell(level, mob, player, Component.translatable("faint.jaymoskingdoms.lent.ask." + tone, Recollections.nameTo(player, mob)),
					Speech.WHITE);
			}
		}
	}

	/** {@code player} uses the lent waterskin on its owner: it goes back into their pack, with thanks. */
	private static void giveBack(ServerPlayer player, InteractionHand hand, Loan loan) {
		if (!(player.level() instanceof ServerLevel level)) {
			return;
		}
		ItemStack skin = player.getItemInHand(hand).split(1);
		player.getInventory().setChanged();
		LOANS.remove(player.getUUID());
		if (loan.lender instanceof InventoryCarrier carrier) {
			// (pockets full: it goes on their belt, which nobody can pick)
			carrier.getInventory().addItem(skin);
		}
		level.playSound(null, loan.lender.getX(), loan.lender.getY(), loan.lender.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.5F, 1.0F);
		Speech.tell(level, loan.lender, player, Component.translatable("faint.jaymoskingdoms.lent.thanks." + SharedHistory.toneNoGreed(loan.lender).key(),
			Recollections.nameTo(player, loan.lender)), Speech.WHITE);
	}

	/**
	 * Goes through {@code player}'s pack while they're out and takes something: one stack from their inventory (not what's
	 * worn), all of it if it's {@link #STEAL_WHOLE} or fewer, else half. It goes into the thief's own inventory.
	 */
	static void steal(ServerPlayer player, Mob thief) {
		if (!(thief instanceof Villager v)) {
			return;
		}
		var inv = player.getInventory();
		List<Integer> slots = new ArrayList<>();
		for (int i = 0; i < 36; i++) {
			if (!inv.getItem(i).isEmpty()) {
				slots.add(i);
			}
		}
		if (slots.isEmpty()) {
			return;
		}
		int slot = slots.get(thief.getRandom().nextInt(slots.size()));
		ItemStack stack = inv.getItem(slot);
		int take = stack.getCount() <= STEAL_WHOLE ? stack.getCount() : stack.getCount() / 2;
		ItemStack taken = stack.split(take);
		ItemStack left = v.getInventory().addItem(taken);
		if (!left.isEmpty()) {
			// their pockets are full: they leave what wouldn't fit
			stack.grow(left.getCount());
		}
		inv.setChanged();
	}

	private static void walk(Mob mob, ServerPlayer player, boolean hurry) {
		if (mob instanceof Villager v) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, new EntityTracker(player, true), hurry ? COMPANION_VILLAGER_SPEED : VILLAGER_SPEED, 1);
		} else {
			mob.getNavigation().moveTo(player, hurry ? COMPANION_FOLK_SPEED : FOLK_SPEED);
		}
	}

	private static void hold(Mob mob, ServerPlayer player) {
		if (mob instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		if (!mob.isPassenger()) {
			mob.getNavigation().stop();
		}
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
	}

	private static void release(LivingEntity mob) {
		if (mob instanceof Villager v && v.isAlive()) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
	}
}
