package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * (Andy's pick c2, 2026-12-09) At the busy times (lunch and supper) each realm eatery with a cook at work takes on a kitchen
 * hand from its idle townsfolk (no trade, or a nitwit): they go back and forth fetching from the stores (a chest or barrel
 * in the building, food in hand back to the counter), washing up (at a cauldron or water near, a bowl in hand, splashes),
 * and carrying plates out to the tables. They eat in the kitchen ({@link Meals#fedInKitchen}) and go back to their day
 * when mealtime's over.
 */
final class KitchenHands {
	static final int EVERY = 20;
	/** How far round the counter a hand is found, and where they work (blocks). */
	static final double HIRE_REACH = 48.0;
	static final int WORK_REACH = 10;
	/** How long each piece of work is at its place (ticks); the longest a walk to it is given. */
	static final int AT_IT = 60, WALK_MOST = 400;
	static final float WALK = 0.55F;
	static final int LINES = 4;

	private enum Task { FETCH, WASH, CARRY }

	private static final class Hand {
		final Villager who;
		final BlockPos counter;
		final long slotKey;
		Task task = Task.FETCH;
		@Nullable BlockPos target;
		/** 0 off to the place, 1 at it, 2 back to the counter. */
		int phase;
		long since;
		@Nullable Item held;

		Hand(Villager who, BlockPos counter, long slotKey, long now) {
			this.who = who;
			this.counter = counter;
			this.slotKey = slotKey;
			this.since = now;
		}
	}

	/** Each eatery's hand, by its counter. */
	private static final Map<Long, Hand> HANDS = new HashMap<>();

	private KitchenHands() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(KitchenHands::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HANDS.clear());
	}

	/** {@code v} is helping in a kitchen just now. */
	static boolean busy(Villager v) {
		for (Hand h : HANDS.values()) {
			if (h.who == v) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long t = Royals.timeOfDay(level);
		int slot = Meals.slot(t);
		long slotKey = slot < 0 ? -1L : Festivals.day(level) * 2 + slot;
		// (mealtime over, or the hand can't go on: fed, and back to their day)
		for (Hand h : new ArrayList<>(HANDS.values())) {
			if (h.slotKey != slotKey || !h.who.isAlive() || h.who.isRemoved() || unfit(h.who)) {
				release(h);
			}
		}
		if (slot < 0) {
			return;
		}
		RandomSource random = level.getRandom();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !f.type().isRealm() || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			for (Meals.Eatery e : Meals.eateries(level, f)) {
				Hand h = HANDS.get(e.counter().asLong());
				if (h == null) {
					h = hire(level, e, slotKey, t, now);
					if (h == null) {
						continue;
					}
				}
				work(level, e, h, random, now);
			}
		}
	}

	/** An idle townsperson near {@code e} taken on for this mealtime, if the eatery has its cook at work. */
	private static @Nullable Hand hire(ServerLevel level, Meals.Eatery e, long slotKey, long t, long now) {
		AABB near = new AABB(e.counter()).inflate(HIRE_REACH);
		boolean cooking = !level.getEntitiesOfClass(Villager.class, new AABB(e.counter()).inflate(WORK_REACH), v -> v.isAlive() && Meals.cook(v)).isEmpty();
		if (!cooking) {
			return null;
		}
		Villager best = null;
		double bestD = Double.MAX_VALUE;
		for (Villager v : level.getEntitiesOfClass(Villager.class, near, v -> v.isAlive() && !v.isBaby())) {
			boolean idleTrade = v.getVillagerData().profession().is(VillagerProfession.NONE) || v.getVillagerData().profession().is(VillagerProfession.NITWIT);
			if (!idleTrade || Meals.cook(v) || Meals.eating(v) || Routines.busy(v) || Visitors.is(v) || v instanceof Worker w && w.role() >= 0
				|| !Routines.free(v, t) || busy(v)) {
				continue;
			}
			double d = v.distanceToSqr(e.counter().getX(), e.counter().getY(), e.counter().getZ());
			if (d < bestD) {
				best = v;
				bestD = d;
			}
		}
		if (best == null) {
			return null;
		}
		Hand h = new Hand(best, e.counter(), slotKey, now);
		HANDS.put(e.counter().asLong(), h);
		say(level, best, "hired");
		return h;
	}

	/** Can't help just now: frightened, hurt, set on, downed, asleep, talking. */
	private static boolean unfit(Villager v) {
		return v.isSleeping() || v.hurtTime > 0 || Downed.isDowned(v) || McaCompat.panicking(v) || Frights.afraid(v.getUUID()) || Comrades.target(v) != null
			|| Approaches.talking(v) || McaCompat.busy(v);
	}

	private static void release(Hand h) {
		HANDS.values().remove(h);
		hold(h, null);
		if (h.slotKey >= 0 && h.who.isAlive()) {
			Meals.fedInKitchen(h.who, h.slotKey);
		}
	}

	/** One think of the hand's work. */
	private static void work(ServerLevel level, Meals.Eatery e, Hand h, RandomSource random, long now) {
		Villager v = h.who;
		if (h.target == null) {
			// (the next piece of work: whatever the kitchen has the place for)
			Task[] order = {Task.FETCH, Task.WASH, Task.CARRY};
			for (int i = 0; i < order.length && h.target == null; i++) {
				h.task = order[(h.task.ordinal() + 1 + i) % order.length];
				h.target = place(level, e, h.task);
			}
			if (h.target == null) {
				h.target = e.counter();
				h.task = Task.WASH;
			}
			h.phase = 0;
			h.since = now;
			hold(h, switch (h.task) {
				case FETCH -> null;
				case WASH -> Items.BOWL;
				case CARRY -> random.nextInt(3) == 0 ? Items.MUSHROOM_STEW : random.nextBoolean() ? Items.BREAD : Items.COOKED_BEEF;
			});
			Courses.fresh(v);
		}
		BlockPos go = h.phase == 2 ? h.counter : h.target;
		if (h.phase != 1) {
			if (!Courses.there(v, go, go, 2) && now - h.since < WALK_MOST) {
				Courses.keep(v, Construction.standable(level, go, 2), WALK, 1);
				return;
			}
			v.getNavigation().stop();
			if (h.phase == 2) {
				// (back at the counter: what they brought set down, and on to the next)
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, h.counter, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 0.4F, 1.2F);
				hold(h, null);
				h.target = null;
				return;
			}
			h.phase = 1;
			h.since = now;
		}
		v.getLookControl().setLookAt(go.getX() + 0.5, go.getY() + 0.8, go.getZ() + 0.5);
		if (random.nextInt(3) == 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		}
		switch (h.task) {
			case FETCH -> {
				if (now == h.since) {
					level.playSound(null, go, SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.4F, 1.1F);
				}
			}
			case WASH -> {
				if (random.nextBoolean()) {
					level.sendParticles(ParticleTypes.SPLASH, go.getX() + 0.5, go.getY() + 1.0, go.getZ() + 0.5, 6, 0.25, 0.05, 0.25, 0.0);
					level.playSound(null, go, SoundEvents.GENERIC_SPLASH, SoundSource.BLOCKS, 0.3F, 1.4F);
				}
			}
			case CARRY -> {
			}
		}
		if (now - h.since >= AT_IT) {
			switch (h.task) {
				case FETCH -> {
					// (food from the stores, back to the cook)
					level.playSound(null, go, SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.4F, 1.1F);
					hold(h, random.nextBoolean() ? Items.POTATO : random.nextBoolean() ? Items.WHEAT : Items.BEEF);
					h.phase = 2;
				}
				case WASH -> {
					hold(h, null);
					h.phase = 2;
				}
				case CARRY -> {
					// (set down on the table)
					level.playSound(null, go, SoundEvents.DECORATED_POT_INSERT, SoundSource.BLOCKS, 0.5F, 1.2F);
					hold(h, null);
					h.phase = 2;
				}
			}
			h.since = now;
			Courses.fresh(v);
		}
	}

	/** Where {@code task} is done in {@code e}: a chest or barrel of its stores, a cauldron or water to wash up in, a table to carry to. */
	private static @Nullable BlockPos place(ServerLevel level, Meals.Eatery e, Task task) {
		if (task == Task.CARRY) {
			return Meals.table(level, e.counter());
		}
		BlockPos c = e.counter();
		if (!Loaded.made(level, c.offset(-WORK_REACH, 0, -WORK_REACH), c.offset(WORK_REACH, 0, WORK_REACH))) {
			return null;
		}
		BlockPos best = null;
		double bestD = Double.MAX_VALUE;
		for (BlockPos p : BlockPos.betweenClosed(c.offset(-WORK_REACH, -2, -WORK_REACH), c.offset(WORK_REACH, 2, WORK_REACH))) {
			boolean fits;
			if (task == Task.FETCH) {
				BlockEntity be = level.getBlockEntity(p);
				fits = be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity;
			} else {
				BlockState st = level.getBlockState(p);
				fits = st.is(Blocks.WATER_CAULDRON) || st.is(Blocks.CAULDRON) || st.is(Blocks.WATER) && level.getBlockState(p.above()).isAir();
			}
			double d = p.distSqr(c);
			if (fits && d > 1 && d < bestD) {
				best = p.immutable();
				bestD = d;
			}
		}
		return best;
	}

	/** {@code item} in the hand's hand for the work (null puts it away); only into an empty hand, only the work's taken back. */
	private static void hold(Hand h, @Nullable Item item) {
		Villager v = h.who;
		ItemStack in = v.getMainHandItem();
		if (h.held != null && in.is(h.held) && WorkScenes.isMarked(in)) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
		h.held = null;
		if (item != null && v.getMainHandItem().isEmpty()) {
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(item));
			v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
			h.held = item;
		}
	}

	private static void say(ServerLevel level, Villager v, String kind) {
		Speech.say(level, v, Component.translatable("meals.jaymoskingdoms.hand." + kind + "." + level.getRandom().nextInt(LINES)), Speech.WHITE,
			Routines.SPEECH_RANGE);
	}
}
