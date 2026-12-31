package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.Courses;
import com.jaymoskingdoms.fight.pathing.Grounded;
import com.mojang.math.Transformation;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The shared pot (Andy's picks, 2026-12-21): twice a day, mid-morning and mid-afternoon, one of a town's free folk cooks at
 * the fire in its common area ({@link TownFiresides#nearestFire}) for whoever is sitting there. All of it is seen, and all
 * of it is the town's own food: they walk to the store and take the raw food out, carry it back in hand, cut it up, hang
 * their pot over the fire and stir it, then take a dish of what they cooked to each who's sitting round, who eats it there.
 * What's left over goes back to the store. A town with no more food than it wants put by ({@link Meals#want}) doesn't cook.
 * <p>
 * While it cooks, a few with nothing to do come and sit by the fire, and they and the cook pass a word or two.
 */
public final class SharedPot {
	// ---- tuning ----
	static final int EVERY = 10;
	/** When the pot is put on (time of day): mid-morning, mid-afternoon; each once a day. */
	static final long MORNING_FROM = 3000L, MORNING_TO = 4000L, AFTERNOON_FROM = 7600L, AFTERNOON_TO = 8700L;
	/** The chance, each think in those hours, that someone sets about it. */
	static final float START_CHANCE = 0.04F;
	/** A player this near the fire for it to be cooked; the cook comes from this near it. */
	static final double WATCHED = 64.0, COOK_FROM = 40.0;
	/** Dishes cooked at once, at most and at least. */
	static final int MOST = 4, LEAST = 2;
	/** Cutting up, stirring (ticks); each dish eaten in this long; the whole thing given up after this long. */
	static final int CHOP_TICKS = 140, STIR_TICKS = 400, EAT_TICKS = 260, GIVE_UP = 4800;
	/** Those sitting this near the fire are fed; the cook hands a dish over from this near. */
	static final double ROUND = 6.0, HAND = 2.3;
	/** Fed and still about, the cook waits this long for someone else to sit down before clearing up (ticks). */
	static final int SERVE_WAIT = 200;
	static final double SPEECH = 14.0;
	static final float WALK = 0.5F;
	/** Lines of each kind (lang {@code sharedpot.jaymoskingdoms.<kind>.N}). */
	static final int LINES = 4;
	/** The pot over the fire: a display that goes when the cooking's done. */
	private static final String POT_TAG = "jaymoskingdoms.shared_pot";

	/** What's cooked in it: so many of {@code raw} (and one of {@code with}, a bowl) to a {@code dish}. */
	private record Recipe(Item raw, int each, @Nullable Item with, boolean bowl, Item dish) {
	}

	/** Stews and soups first, being pot food; then what can be boiled or roasted over it. */
	private static final List<Recipe> RECIPES = List.of(
		new Recipe(Items.BROWN_MUSHROOM, 1, Items.RED_MUSHROOM, true, Items.MUSHROOM_STEW),
		new Recipe(Items.BEETROOT, 6, null, true, Items.BEETROOT_SOUP),
		new Recipe(Items.POTATO, 1, null, false, Items.BAKED_POTATO),
		new Recipe(Items.COD, 1, null, false, Items.COOKED_COD),
		new Recipe(Items.SALMON, 1, null, false, Items.COOKED_SALMON),
		new Recipe(Items.CHICKEN, 1, null, false, Items.COOKED_CHICKEN),
		new Recipe(Items.RABBIT, 1, null, false, Items.COOKED_RABBIT),
		new Recipe(Items.MUTTON, 1, null, false, Items.COOKED_MUTTON),
		new Recipe(Items.PORKCHOP, 1, null, false, Items.COOKED_PORKCHOP),
		new Recipe(Items.BEEF, 1, null, false, Items.COOKED_BEEF));

	private enum Step { FETCH, CARRY, CHOP, STIR, SERVE, RETURN }

	private static final class Pot {
		final Villager cook;
		final int faction;
		final BlockPos fire;
		final BlockPos stand;
		final BlockPos store;
		final Recipe recipe;
		final long started;
		Step step = Step.FETCH;
		long since;
		/** What was taken out of the store and isn't cooked yet; then the dishes not handed out yet. Real goods, both. */
		final List<ItemStack> raw = new ArrayList<>();
		ItemStack dishes = ItemStack.EMPTY;
		@Nullable Item held;
		Display.@Nullable BlockDisplay display;
		final Set<UUID> fed = new HashSet<>();

		Pot(Villager cook, int faction, BlockPos fire, BlockPos stand, BlockPos store, Recipe recipe, long now) {
			this.cook = cook;
			this.faction = faction;
			this.fire = fire;
			this.stand = stand;
			this.store = store;
			this.recipe = recipe;
			this.started = now;
			this.since = now;
		}
	}

	private record Eater(Villager v, Item dish, long until) {
	}

	private static final Map<Integer, Pot> POTS = new HashMap<>();
	/** The last pot each town put on: {@code day * 2}, and one more in the afternoon. */
	private static final Map<Integer, Long> COOKED = new HashMap<>();
	private static final Map<UUID, Eater> EATERS = new HashMap<>();
	private static final Set<UUID> LIVE = new HashSet<>();

	private SharedPot() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SharedPot::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			// (a pot left over the fire when the world was last shut is cleared away)
			if (entity instanceof Display.BlockDisplay && entity.entityTags().contains(POT_TAG) && !LIVE.contains(entity.getUUID())) {
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			ServerLevel level = Factions.level(server);
			for (Pot p : new ArrayList<>(POTS.values())) {
				end(level, Factions.get(server, p.faction), p, true);
			}
			for (Eater e : EATERS.values()) {
				empty(e.v(), e.dish());
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			POTS.clear();
			COOKED.clear();
			EATERS.clear();
			LIVE.clear();
		});
	}

	/** {@code v} is cooking the shared pot, or eating from it. */
	public static boolean busy(Villager v) {
		if (EATERS.containsKey(v.getUUID())) {
			return true;
		}
		for (Pot p : POTS.values()) {
			if (p.cook == v) {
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
		for (Pot p : new ArrayList<>(POTS.values())) {
			Faction f = Factions.get(server, p.faction);
			if (f == null || f.fallen() || !p.cook.isAlive() || p.cook.isRemoved() || SitDownTalks.unfit(p.cook) || p.cook.getTradingPlayer() != null
				|| now - p.started > GIVE_UP || !Loaded.made(level, p.fire) || !lit(level, p.fire) || Festivals.going(p.cook)) {
				end(level, f, p, false);
			} else if (!step(level, f, p, now)) {
				end(level, f, p, false);
			}
		}
		if (now / EVERY % 2 == 0) {
			eat(level, now);
		}
		boolean morning = t >= MORNING_FROM && t < MORNING_TO, afternoon = t >= AFTERNOON_FROM && t < AFTERNOON_TO;
		if (!morning && !afternoon || level.isRaining()) {
			return;
		}
		long which = Festivals.day(level) * 2 + (afternoon ? 1 : 0);
		RandomSource random = level.getRandom();
		for (Faction f : Factions.all(server)) {
			if (f.fallen() || !f.type().isRealm() || f.type() == FactionType.BARBARIAN || POTS.containsKey(f.id()) || COOKED.getOrDefault(f.id(), -1L) == which
				|| random.nextFloat() >= START_CHANCE || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			begin(level, f, which, t, now);
		}
	}

	// ---- starting -----------------------------------------------------------------------------------------------------

	private static void begin(ServerLevel level, Faction f, long which, long t, long now) {
		BlockPos fire = TownFiresides.nearestFire(level, f);
		if (fire == null || !level.hasNearbyAlivePlayer(fire.getX() + 0.5, fire.getY() + 0.5, fire.getZ() + 0.5, WATCHED) || !Storage.loaded(level, f)) {
			return;
		}
		Recipe recipe = choose(level, f);
		if (recipe == null) {
			return;
		}
		List<Villager> free = new ArrayList<>(Steadings.folk(level, f, Routines.WATCHED));
		free.removeIf(v -> v.isBaby() || Meals.cook(v) || !Routines.free(v, t) || Routines.busy(v) || Meals.due(v, t) || !v.getMainHandItem().isEmpty()
			|| v instanceof Worker w && w.role() >= 0 || Rulers.is(v) || !v.blockPosition().closerThan(fire, COOK_FROM));
		if (free.isEmpty()) {
			return;
		}
		free.sort(Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(fire))));
		Villager cook = free.getFirst();
		BlockPos stand = beside(level, fire, cook);
		if (stand == null) {
			return;
		}
		COOKED.put(f.id(), which);
		POTS.put(f.id(), new Pot(cook, f.id(), fire, stand, Meals.store(level, f, cook), recipe, now));
		Courses.fresh(cook);
		say(level, cook, "start");
	}

	/** Something the town has the makings of {@link #LEAST} dishes of, and still as much food as it wants after: one of the first few it could make. */
	private static @Nullable Recipe choose(ServerLevel level, Faction f) {
		int spare = Storage.food(level, f) - Meals.want(f);
		if (spare <= 0) {
			return null;
		}
		List<Recipe> can = new ArrayList<>();
		for (Recipe r : RECIPES) {
			if (portions(level, f, r, spare) >= LEAST) {
				can.add(r);
			}
		}
		return can.isEmpty() ? null : can.get(level.getRandom().nextInt(can.size()));
	}

	/** The dishes of {@code r} that can be made, up to {@link #MOST}, using no more than {@code spare} of the town's food. */
	private static int portions(ServerLevel level, Faction f, Recipe r, int spare) {
		int n = Math.min(MOST, Storage.count(level, f, r.raw()) / r.each());
		if (Storage.isFood(new ItemStack(r.raw()))) {
			n = Math.min(n, spare / r.each());
		}
		if (r.with() != null) {
			n = Math.min(n, Storage.count(level, f, r.with()));
		}
		if (r.bowl() && n > 0) {
			// (bowls carved from one of its logs, if there are none: Meals)
			Meals.bowl(level, f);
			n = Math.min(n, Storage.count(level, f, Items.BOWL));
		}
		return n;
	}

	/** Room to stand by {@code fire}, the side nearest {@code v}; null if it's hemmed in. */
	private static @Nullable BlockPos beside(ServerLevel level, BlockPos fire, Villager v) {
		BlockPos best = null;
		for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
			BlockPos p = fire.relative(d);
			if (Grounded.standsOnGround(level, p) && (best == null || p.distSqr(v.blockPosition()) < best.distSqr(v.blockPosition()))) {
				best = p;
			}
		}
		return best;
	}

	// ---- cooking ------------------------------------------------------------------------------------------------------

	/** One think of the cook's; false once it's done, or can't be. */
	private static boolean step(ServerLevel level, Faction f, Pot p, long now) {
		Villager v = p.cook;
		RandomSource random = level.getRandom();
		switch (p.step) {
			case FETCH -> {
				if (!Courses.there(v, p.store, p.store, Meals.ARRIVE)) {
					return walk(v, p.store);
				}
				return take(level, f, p, now);
			}
			case CARRY -> {
				if (!Courses.there(v, p.stand, p.fire, 1.5)) {
					return walk(v, p.stand);
				}
				next(p, Step.CHOP, now);
				gather(level, f, p);
			}
			case CHOP -> {
				still(v, p.fire);
				if (random.nextInt(2) == 0) {
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, p.fire, SoundEvents.WOOD_HIT, SoundSource.BLOCKS, 0.4F, 1.3F + random.nextFloat() * 0.3F);
					Vec3 at = v.getEyePosition().add(v.getLookAngle().scale(0.6)).subtract(0.0, 0.5, 0.0);
					level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, p.recipe.raw()), at.x, at.y, at.z, 4, 0.1, 0.05, 0.1, 0.03);
				}
				if (now - p.since >= CHOP_TICKS) {
					hang(level, p);
					hold(p, WorkScenes.spoon());
					next(p, Step.STIR, now);
				}
			}
			case STIR -> {
				still(v, p.fire);
				stir(level, p, now, random);
				if (now - p.since >= STIR_TICKS) {
					cooked(p);
					say(level, v, "ready");
					next(p, Step.SERVE, now);
				}
			}
			case SERVE -> {
				return serve(level, p, now);
			}
			case RETURN -> {
				if (!Courses.there(v, p.store, p.store, Meals.ARRIVE)) {
					return walk(v, p.store);
				}
				return false;
			}
		}
		return true;
	}

	/** The food out of the store and into their arms: what's really there now, never what was there when they set out. */
	private static boolean take(ServerLevel level, Faction f, Pot p, long now) {
		Recipe r = p.recipe;
		int n = portions(level, f, r, Storage.food(level, f) - Meals.want(f));
		if (n < 1) {
			return false;
		}
		p.raw.add(Storage.take(level, f, r.raw(), n * r.each()));
		if (r.with() != null) {
			p.raw.add(Storage.take(level, f, r.with(), n));
		}
		if (r.bowl()) {
			p.raw.add(Storage.take(level, f, Items.BOWL, n));
		}
		p.cook.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, p.store, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);
		hold(p, r.raw());
		next(p, Step.CARRY, now);
		return true;
	}

	/** The raw food is the dishes now: as many as every part of it stretches to, with whatever is over kept. */
	private static void cooked(Pot p) {
		Recipe r = p.recipe;
		int n = count(p, r.raw()) / r.each();
		if (r.with() != null) {
			n = Math.min(n, count(p, r.with()));
		}
		if (r.bowl()) {
			n = Math.min(n, count(p, Items.BOWL));
		}
		if (n <= 0) {
			return;
		}
		use(p, r.raw(), n * r.each());
		if (r.with() != null) {
			use(p, r.with(), n);
		}
		if (r.bowl()) {
			use(p, Items.BOWL, n);
		}
		p.raw.removeIf(ItemStack::isEmpty);
		p.dishes = new ItemStack(r.dish());
		// (a stew doesn't stack in a chest; here it's only how many bowls are still to hand out)
		p.dishes.setCount(n);
	}

	private static int count(Pot p, Item item) {
		int n = 0;
		for (ItemStack s : p.raw) {
			n += s.is(item) ? s.getCount() : 0;
		}
		return n;
	}

	private static void use(Pot p, Item item, int count) {
		for (ItemStack s : p.raw) {
			if (s.is(item)) {
				int n = Math.min(count, s.getCount());
				s.shrink(n);
				count -= n;
			}
		}
	}

	/** Steam and smoke, the spoon going round, the odd bubble; and a word between the cook and someone sitting there. */
	private static void stir(ServerLevel level, Pot p, long now, RandomSource random) {
		Villager v = p.cook;
		double x = p.fire.getX() + 0.5, y = p.fire.getY() + 1.7, z = p.fire.getZ() + 0.5;
		if (random.nextInt(3) == 0) {
			level.sendParticles(ParticleTypes.CLOUD, x, y, z, 1, 0.12, 0.05, 0.12, 0.01);
		}
		if (random.nextInt(3) == 0) {
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.playSound(null, p.fire, random.nextBoolean() ? SoundEvents.CAMPFIRE_CRACKLE : SoundEvents.BUBBLE_COLUMN_UPWARDS_AMBIENT, SoundSource.BLOCKS, 0.5F,
				1.0F);
		}
		if (random.nextInt(12) != 0) {
			return;
		}
		List<Villager> about = round(level, p);
		about.removeIf(SitDownTalks::busy);
		if (about.isEmpty()) {
			return;
		}
		Villager o = about.get(random.nextInt(about.size()));
		int colour = Chats.colour(random), line = random.nextInt(LINES);
		o.getLookControl().setLookAt(v, 30.0F, 30.0F);
		v.getLookControl().setLookAt(o, 30.0F, 30.0F);
		Chats.say(level, o, Component.translatable("sharedpot.jaymoskingdoms.ask." + line), colour, Chats.Emote.GESTURE);
		Chats.later(level, v, Component.translatable("sharedpot.jaymoskingdoms.answer." + line), colour, 50, Chats.Emote.NOD);
	}

	/** A dish to each who's sitting round, one at a time; then the cook's own; what's over goes back to the store. */
	private static boolean serve(ServerLevel level, Pot p, long now) {
		Villager v = p.cook;
		if (p.dishes.isEmpty()) {
			return !p.raw.isEmpty() && back(p, now);
		}
		hold(p, p.recipe.dish());
		Villager to = null;
		for (Villager o : round(level, p)) {
			if (!p.fed.contains(o.getUUID()) && !EATERS.containsKey(o.getUUID()) && o.getMainHandItem().isEmpty()
				&& (to == null || o.distanceToSqr(v) < to.distanceToSqr(v))) {
				to = o;
			}
		}
		if (to == null) {
			if (now - p.since < SERVE_WAIT) {
				still(v, p.fire);
				return true;
			}
			// (nobody else to feed: a dish for the cook, and the rest put by)
			if (p.fed.add(v.getUUID())) {
				hold(p, null);
				give(level, p, v, now);
			}
			return !(p.dishes.isEmpty() && p.raw.isEmpty()) && back(p, now);
		}
		if (v.distanceToSqr(to) > HAND * HAND) {
			if (Courses.noWay(v, to.blockPosition(), to.blockPosition(), HAND)) {
				// (sat where they can't be got to)
				p.fed.add(to.getUUID());
				return true;
			}
			Courses.keep(v, to.blockPosition(), WALK, 1);
			return true;
		}
		v.getNavigation().stop();
		v.getLookControl().setLookAt(to, 30.0F, 30.0F);
		to.getLookControl().setLookAt(v, 30.0F, 30.0F);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, to.getX(), to.getY(), to.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4F, 0.9F);
		p.fed.add(to.getUUID());
		give(level, p, to, now);
		Neighbours.shift(to, v, 1);
		say(level, level.getRandom().nextBoolean() ? to : v, level.getRandom().nextBoolean() ? "thanks" : "smell");
		// (the next is looked for afresh, with as long to come)
		p.since = now;
		Courses.fresh(v);
		return true;
	}

	/** One of the dishes to {@code v}, who eats it. */
	private static void give(ServerLevel level, Pot p, Villager v, long now) {
		if (p.dishes.isEmpty() || !v.getMainHandItem().isEmpty()) {
			return;
		}
		Item dish = p.dishes.getItem();
		p.dishes.shrink(1);
		v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(dish));
		EATERS.put(v.getUUID(), new Eater(v, dish, now + EAT_TICKS));
		TownHunger.ate(v);
		FoodVariety.ate(level, v, dish, false);
		McaCompat.cheer(v, 1);
		if (p.recipe.bowl()) {
			// (the bowl goes back on the shelf)
			ItemStack bowl = new ItemStack(Items.BOWL);
			p.raw.add(bowl);
		}
	}

	/** Bites and spoonfuls till it's gone. */
	private static void eat(ServerLevel level, long now) {
		EATERS.values().removeIf(e -> {
			Villager v = e.v();
			if (!v.isAlive() || v.isRemoved() || now >= e.until() || SitDownTalks.unfit(v) || !v.getMainHandItem().is(e.dish())) {
				empty(v, e.dish());
				return true;
			}
			if (level.getRandom().nextInt(3) == 0) {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, e.dish()), v.getX(), v.getEyeY() - 0.2, v.getZ(), 4, 0.1, 0.1, 0.1, 0.04);
				level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 0.4F, 1.0F);
			}
			return false;
		});
	}

	// ---- bits ---------------------------------------------------------------------------------------------------------

	/** Those sitting round the fire. */
	private static List<Villager> round(ServerLevel level, Pot p) {
		return new ArrayList<>(level.getEntitiesOfClass(Villager.class, new AABB(p.fire).inflate(ROUND),
			o -> o != p.cook && o.isAlive() && !o.isBaby() && GroundSeats.sitting(o) && !Meals.eating(o)));
	}

	/** A few with nothing to do come and sit by the fire: on a bench drawn up to it, else on the ground. */
	private static void gather(ServerLevel level, Faction f, Pot p) {
		long t = Royals.timeOfDay(level);
		int want = p.recipe.each() > 0 ? count(p, p.recipe.raw()) / p.recipe.each() : MOST;
		want -= round(level, p).size();
		List<Villager> free = new ArrayList<>(Steadings.folk(level, f, Routines.WATCHED));
		free.removeIf(v -> v.isBaby() || !Routines.free(v, t) || Routines.busy(v) || Meals.due(v, t) || !v.blockPosition().closerThan(p.fire, COOK_FROM));
		free.sort(Comparator.comparingDouble(v -> v.distanceToSqr(Vec3.atCenterOf(p.fire))));
		for (Villager v : free) {
			if (want <= 0 || SeatLife.full(v)) {
				return;
			}
			if (SeatLife.sitNear(level, f, v, p.fire, 4) || TownFiresides.join(level, v, p.fire)) {
				want--;
			}
		}
	}

	/** Their pot over the fire (Kitchen's cooking pot on its tray; without it, a small cauldron), unless one hangs there already. */
	private static void hang(ServerLevel level, Pot p) {
		if (!level.getBlockState(p.fire.above()).isAir()) {
			return;
		}
		Block pot = KitchenCompat.block("cooking_pot");
		Display.BlockDisplay d = new Display.BlockDisplay(EntityTypes.BLOCK_DISPLAY, level);
		BlockState state = pot == null ? Blocks.CAULDRON.defaultBlockState() : pot.defaultBlockState();
		if (state.getBlock().getStateDefinition().getProperty("heated") instanceof net.minecraft.world.level.block.state.properties.BooleanProperty heated) {
			state = state.setValue(heated, true);
		}
		d.setBlockState(state);
		d.addTag(POT_TAG);
		d.snapTo(p.fire.getX(), p.fire.getY() + (pot == null ? 0.6 : 1.0), p.fire.getZ(), 0.0F, 0.0F);
		if (pot == null) {
			d.setTransformation(new Transformation(new Vector3f(0.2F, 0.0F, 0.2F), new Quaternionf(), new Vector3f(0.6F, 0.6F, 0.6F), new Quaternionf()));
		}
		LIVE.add(d.getUUID());
		if (level.addFreshEntity(d)) {
			p.display = d;
			level.playSound(null, p.fire, SoundEvents.LANTERN_PLACE, SoundSource.BLOCKS, 0.7F, 0.8F);
		} else {
			LIVE.remove(d.getUUID());
		}
	}

	private static void unhang(Pot p) {
		if (p.display != null) {
			p.display.discard();
			LIVE.remove(p.display.getUUID());
			p.display = null;
		}
	}

	/** Off to the store with what's over. */
	private static boolean back(Pot p, long now) {
		unhang(p);
		if (!EATERS.containsKey(p.cook.getUUID())) {
			hold(p, p.dishes.isEmpty() ? p.raw.getFirst().getItem() : p.dishes.getItem());
		}
		next(p, Step.RETURN, now);
		Courses.fresh(p.cook);
		return true;
	}

	/**
	 * It's over: the pot off the fire, their hands empty, and whatever food they still had back in the store if they're at it
	 * (or the world's shutting), else in their pockets or on the ground: none of it is lost, none made.
	 */
	private static void end(ServerLevel level, @Nullable Faction f, Pot p, boolean shut) {
		POTS.remove(p.faction);
		unhang(p);
		hold(p, null);
		List<ItemStack> over = new ArrayList<>(p.raw);
		for (int i = p.dishes.getCount(); i > 0; i--) {
			over.add(p.dishes.copyWithCount(1));
		}
		p.raw.clear();
		p.dishes = ItemStack.EMPTY;
		boolean home = shut || p.step == Step.RETURN && Courses.there(p.cook, p.store, p.store, Meals.ARRIVE + 1.0);
		for (ItemStack s : over) {
			ItemStack left = s;
			if (home && f != null) {
				left = Storage.put(level, f, s);
			}
			if (!left.isEmpty() && (!p.cook.isAlive() || !NpcPockets.give(level, p.cook, left))) {
				Block.popResource(level, p.cook.blockPosition(), left);
			}
		}
		if (p.cook.isAlive()) {
			Routines.soon(p.cook);
		}
	}

	private static void next(Pot p, Step step, long now) {
		p.step = step;
		p.since = now;
		Courses.fresh(p.cook);
	}

	/** On the way to {@code to}; false if there's no way there. */
	private static boolean walk(Villager v, BlockPos to) {
		if (Courses.noWay(v, to, to, Meals.ARRIVE)) {
			return false;
		}
		Courses.keep(v, to, WALK, 0);
		return true;
	}

	private static void still(Villager v, BlockPos fire) {
		v.getNavigation().stop();
		v.getLookControl().setLookAt(fire.getX() + 0.5, fire.getY() + 1.0, fire.getZ() + 0.5);
	}

	private static boolean lit(ServerLevel level, BlockPos fire) {
		return CampfireBlock.isLitCampfire(level.getBlockState(fire));
	}

	/** {@code item} in the cook's hand (null: nothing); only into an empty hand, and only what was put there comes back out. */
	private static void hold(Pot p, @Nullable Item item) {
		if (p.held == item) {
			return;
		}
		if (p.held != null) {
			empty(p.cook, p.held);
			p.held = null;
		}
		if (item != null && p.cook.getMainHandItem().isEmpty()) {
			p.cook.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(item));
			p.held = item;
		}
	}

	private static void empty(Villager v, Item item) {
		if (v.getMainHandItem().is(item) && WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	private static void say(ServerLevel level, Villager v, String kind) {
		Speech.say(level, v, Component.translatable("sharedpot.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH);
	}
}
