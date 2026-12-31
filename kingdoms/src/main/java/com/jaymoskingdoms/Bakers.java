package com.jaymoskingdoms;

import com.google.common.collect.ImmutableSet;
import com.jaymoskingdoms.fight.pathing.Courses;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A town's baker (Andy's village mill picks b1 to b5, all on the suggestion). A town with a mill ({@link Mills}) takes one on
 * ({@link TownTrades}), in the flour-dusted baker's apron. Through the working day, while the stores hold flour and aren't
 * already full of bread:
 * <ul>
 * <li>(b3) the baker fetches flour from the storehouse (in hand), kneads it with water into dough at the counter by the oven,
 * puts the loaves into the oven, which is lit and smokes while they bake, takes them out onto the counter (they sit there,
 * to be seen) and carries them to the storehouse (b4). Three flour and water make two dough; a dough bakes into a loaf.</li>
 * <li>(b4) in the late afternoon the baker stands at the market with a basket of loaves, calling them, and sells them (their
 * trades) till the day's end; what's left goes back to the stores. Bread in the stores feeds the town's meals as all its food
 * does, and counts toward newcomers settling.</li>
 * <li>(b5) each step adds worth (flour over wheat, bread over flour, {@link Economy}), so a town that mills and bakes grows
 * richer, and the realm takes its tax on it ({@link TownWork#added}), as on any work.</li>
 * </ul>
 * The oven is the town's: Hearthstead's bread oven, Cooking for Blockheads' oven, else a smoker or a furnace near the
 * storehouse that nobody's player set down. With no oven the baker has nothing to bake in, and the cook bakes as before
 * ({@link Meals}). Without Jaymo's Kitchen there's no flour, and no baker.
 */
public final class Bakers {
	static final int EVERY = 20;
	/** The stores are full enough of bread above this; flour is fetched three at a time, up to this much. */
	static final int BREAD_ENOUGH = 48, FLOUR_EACH = 3, FLOUR_MOST = 9;
	/** Three flour (and water) knead into two dough; a dough bakes into one loaf. */
	static final int DOUGH_PER = 2;
	/** Kneading takes this long; the oven this long (ticks). */
	static final long KNEAD_TICKS = 200L, BAKE_TICKS = 400L, COOL_TICKS = 100L;
	/** The loaves on the counter are shown this long at most (ticks). */
	static final long SHOWN_TICKS = 1200L;
	/** The market stall: from this time of day; a basket of this many loaves; a call this often (ticks). */
	static final long STALL_FROM = 6500L;
	static final int BASKET = 6, CALL_EVERY = 600;
	/** The oven is looked for this far round the storehouse (blocks), and again after this long (ticks). */
	static final int OVEN_REACH = 32, OVEN_RISE = 8;
	static final long LOOK_AGAIN = 6000L;
	static final double AT = 2.5, AT_STORE = 3.0;
	static final float WALK = 0.5F;
	/** A walk given up on: nothing tried for this long (ticks). */
	static final long GIVE_UP_WAIT = 1200L;
	static final int LINES = 3;
	static final double SPEECH_RANGE = 12.0;

	private enum Phase {
		IDLE, FETCH, KNEAD, OVEN, BAKING, RACK, CARRY, STALL
	}

	private static final class Job {
		Phase phase = Phase.IDLE;
		ItemStack carried = ItemStack.EMPTY;
		long since, restUntil, nextCall, stallDay = -1L;
		int flour;
		@Nullable Oven oven;
		Display.@Nullable ItemDisplay shown;
		long shownUntil;
	}

	/** A town's oven: the oven block, the counter beside it (or the oven itself), and where the baker stands at each. */
	record Oven(BlockPos oven, BlockPos counter, BlockPos atOven, BlockPos atCounter) {
	}

	private record Found(@Nullable Oven oven, long at) {
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();
	private static final Map<Integer, Found> OVENS = new HashMap<>();

	private Bakers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Bakers::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			for (Job job : JOBS.values()) {
				unshow(job);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			OVENS.clear();
		});
	}

	/** The profession: no job-site block (the town's oven is where they work), and the data pack's trades. */
	static VillagerProfession profession() {
		Int2ObjectOpenHashMap<ResourceKey<TradeSet>> trades = new Int2ObjectOpenHashMap<>();
		for (int level = 1; level <= 2; level++) {
			trades.put(level, ResourceKey.create(Registries.TRADE_SET, JaymosKingdoms.id("baker/level_" + level)));
		}
		return new VillagerProfession(Component.translatable("entity.minecraft.villager.jaymoskingdoms.baker"), PoiType.NONE, PoiType.NONE,
			ImmutableSet.of(), ImmutableSet.of(), SoundEvents.VILLAGER_WORK_BUTCHER, trades);
	}

	/** Whether {@code v} is a baker. */
	static boolean is(Villager v) {
		return !v.isBaby() && Professions.BAKER != null && v.getVillagerData().profession().value() == Professions.BAKER;
	}

	/** {@code v} is about the baking just now (its walk is its own). */
	public static boolean busy(Villager v) {
		Job job = JOBS.get(v.getUUID());
		return job != null && job.phase != Phase.IDLE;
	}

	/** Whether {@code f} has a baker who can bake (an oven to bake in, and Kitchen's flour): its cook leaves the bread to them. */
	static boolean baking(ServerLevel level, Faction f) {
		return KitchenCompat.item("flour") != null && baker(level, f) != null && oven(level, f) != null;
	}

	/** Whether {@code f} would take on a baker: it has a mill, and Kitchen's flour. */
	static boolean wanted(ServerLevel level, Faction f) {
		return KitchenCompat.item("flour") != null && Mills.working(level, f) && Mills.any(level, f);
	}

	static @Nullable Villager baker(ServerLevel level, Faction f) {
		if (Professions.BAKER == null) {
			return null;
		}
		List<Villager> bakers = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && is(v) && !Visitors.is(v));
		return bakers.isEmpty() ? null : bakers.getFirst();
	}

	// ---- the day -----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || Professions.BAKER == null) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long t = Royals.timeOfDay(level);
		JOBS.entrySet().removeIf(e -> {
			if (level.getEntity(e.getKey()) != null) {
				return false;
			}
			unshow(e.getValue());
			return true;
		});
		Item flour = KitchenCompat.item("flour");
		if (flour == null) {
			return;
		}
		for (Faction f : Factions.all(server)) {
			if (!Mills.working(level, f) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			Villager v = baker(level, f);
			if (v == null) {
				continue;
			}
			Job job = JOBS.computeIfAbsent(v.getUUID(), id -> new Job());
			if (job.shown != null && now >= job.shownUntil) {
				unshow(job);
			}
			if (v.isSleeping() || Downed.isDowned(v) || Attention.held(v)) {
				continue;
			}
			step(level, f, v, job, flour, now, t);
		}
	}

	private static void step(ServerLevel level, Faction f, Villager v, Job job, Item flour, long now, long t) {
		boolean hours = t >= Jobs.WORK_FROM && t < Jobs.WORK_TO;
		switch (job.phase) {
			case IDLE -> {
				if (!hours || now < job.restUntil || !Storage.loaded(level, f)) {
					return;
				}
				Oven oven = oven(level, f);
				if (oven != null && Storage.count(level, f, flour) >= FLOUR_EACH && Storage.count(level, f, Items.BREAD) < BREAD_ENOUGH) {
					job.oven = oven;
					start(job, Phase.FETCH, now);
				} else if (t >= STALL_FROM && job.stallDay != now / 24000L && Storage.count(level, f, Items.BREAD) > 0) {
					// (b4) the basket of loaves to the market
					job.carried = Storage.take(level, f, Items.BREAD, BASKET);
					if (!job.carried.isEmpty()) {
						job.stallDay = now / 24000L;
						hold(v, Items.BREAD);
						start(job, Phase.STALL, now);
					}
				}
			}
			case FETCH -> {
				BlockPos depot = Builders.depot(f);
				if (!walk(level, f, v, job, depot, AT_STORE, now)) {
					return;
				}
				int n = Math.min(FLOUR_MOST, Storage.count(level, f, flour)) / FLOUR_EACH * FLOUR_EACH;
				ItemStack got = n > 0 ? Storage.take(level, f, flour, n) : ItemStack.EMPTY;
				if (got.isEmpty() || job.oven == null) {
					idle(v, job);
					return;
				}
				job.flour = got.getCount();
				job.carried = got;
				hold(v, flour);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, depot, SoundEvents.BARREL_OPEN, SoundSource.NEUTRAL, 0.5F, 1.0F);
				start(job, Phase.KNEAD, now);
			}
			case KNEAD -> {
				Oven oven = job.oven;
				if (oven == null || !walk(level, f, v, job, oven.atCounter(), AT, now)) {
					return;
				}
				if (job.since >= 0L) {
					// (there: water in, and the kneading begins)
					job.since = -now;
					level.playSound(null, oven.counter(), SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.5F, 1.2F);
				}
				v.getNavigation().stop();
				v.getLookControl().setLookAt(Vec3.atCenterOf(oven.counter()));
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, oven.counter(), SoundEvents.HONEY_BLOCK_STEP, SoundSource.NEUTRAL, 0.6F, 0.7F + level.getRandom().nextFloat() * 0.2F);
				level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(0xF1ECDD, 1.0F), oven.counter().getX() + 0.5,
					oven.counter().getY() + 1.05, oven.counter().getZ() + 0.5, 3, 0.2, 0.05, 0.2, 0.0);
				if (now + job.since >= KNEAD_TICKS) {
					Item dough = KitchenCompat.item("dough");
					int made = job.flour / FLOUR_EACH * DOUGH_PER;
					job.carried = dough != null ? new ItemStack(dough, made) : ItemStack.EMPTY;
					job.flour = made;
					hold(v, dough != null ? dough : Items.BREAD);
					start(job, Phase.OVEN, now);
				}
			}
			case OVEN -> {
				Oven oven = job.oven;
				if (oven == null || !walk(level, f, v, job, oven.atOven(), AT, now)) {
					return;
				}
				letGo(v);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				light(level, oven.oven(), true);
				level.playSound(null, oven.oven(), SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 1.0F, 1.0F);
				job.carried = ItemStack.EMPTY;
				start(job, Phase.BAKING, now);
			}
			case BAKING -> {
				Oven oven = job.oven;
				if (oven == null) {
					idle(v, job);
					return;
				}
				v.getLookControl().setLookAt(Vec3.atCenterOf(oven.oven()));
				if (v.distanceToSqr(Vec3.atBottomCenterOf(oven.atOven())) > (AT + 2.0) * (AT + 2.0)) {
					Courses.keep(v, oven.atOven(), WALK, 1);
				}
				if (level.getRandom().nextInt(3) == 0) {
					level.sendParticles(ParticleTypes.SMOKE, oven.oven().getX() + 0.5, oven.oven().getY() + 1.1, oven.oven().getZ() + 0.5, 2, 0.15, 0.05, 0.15, 0.01);
					level.playSound(null, oven.oven(), SoundEvents.FURNACE_FIRE_CRACKLE, SoundSource.BLOCKS, 0.6F, 1.0F);
				}
				if (now - job.since >= BAKE_TICKS) {
					light(level, oven.oven(), false);
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					job.carried = new ItemStack(Items.BREAD, job.flour);
					// (out onto the counter, to be seen)
					show(level, job, oven.counter(), now);
					say(level, v, "baked");
					start(job, Phase.RACK, now);
				}
			}
			case RACK -> {
				Oven oven = job.oven;
				if (oven != null) {
					v.getLookControl().setLookAt(Vec3.atCenterOf(oven.counter()));
				}
				if (now - job.since >= COOL_TICKS) {
					// (a basket of them to the storehouse; the counter's loaves stay a while)
					hold(v, Items.BREAD);
					start(job, Phase.CARRY, now);
				}
			}
			case CARRY -> {
				BlockPos depot = Builders.depot(f);
				if (!walk(level, f, v, job, depot, AT_STORE, now)) {
					return;
				}
				ItemStack bread = job.carried;
				Item flourItem = KitchenCompat.item("flour");
				ItemStack left = Storage.put(level, f, bread);
				if (!left.isEmpty()) {
					Block.popResource(level, depot.above(), left);
				}
				// (b5) the worth it added: loaves over the flour they took
				if (flourItem != null) {
					long added = Economy.worth(level.getServer(), Items.BREAD) * bread.getCount()
						- Economy.worth(level.getServer(), flourItem) * (bread.getCount() / DOUGH_PER * FLOUR_EACH);
					TownWork.added(level, f, depot, added);
				}
				job.carried = ItemStack.EMPTY;
				letGo(v);
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, depot, SoundEvents.BARREL_CLOSE, SoundSource.NEUTRAL, 0.5F, 1.0F);
				idle(v, job);
			}
			case STALL -> {
				BlockPos stall = stallSpot(level, f);
				if (!hours || job.carried.isEmpty()) {
					// (the day's done: what's left goes back to the stores)
					if (!job.carried.isEmpty() && Storage.loaded(level, f)) {
						ItemStack left = Storage.put(level, f, job.carried);
						if (!left.isEmpty()) {
							v.spawnAtLocation(level, left);
						}
					}
					job.carried = ItemStack.EMPTY;
					idle(v, job);
					return;
				}
				if (v.distanceToSqr(Vec3.atBottomCenterOf(stall)) > 3.0 * 3.0) {
					if (now - job.since > Courses.travel(v, stall)) {
						Courses.gaveUp(level, v, "place");
						job.since = now;
						return;
					}
					Courses.keep(v, stall, WALK, 1);
					return;
				}
				job.since = now;
				if (now >= job.nextCall) {
					job.nextCall = now + CALL_EVERY + level.getRandom().nextInt(CALL_EVERY);
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					say(level, v, "call");
				}
			}
		}
	}

	private static void start(Job job, Phase phase, long now) {
		job.phase = phase;
		job.since = now;
	}

	/** Walks {@code v} to {@code to}: true once within {@code reach}. A walk that takes too long is given up, the flour put back. */
	private static boolean walk(ServerLevel level, Faction f, Villager v, Job job, BlockPos to, double reach, long now) {
		Vec3 at = Vec3.atBottomCenterOf(to);
		double dx = v.getX() - at.x, dz = v.getZ() - at.z;
		if (dx * dx + dz * dz <= reach * reach && Math.abs(v.getY() - at.y) <= 3.0) {
			return true;
		}
		long since = job.since < 0L ? -job.since : job.since;
		if (now - since > Courses.travel(v, to)) {
			Courses.gaveUp(level, v, "place");
			if (!job.carried.isEmpty() && Storage.loaded(level, f)) {
				ItemStack left = Storage.put(level, f, job.carried);
				if (!left.isEmpty()) {
					v.spawnAtLocation(level, left);
				}
			}
			job.carried = ItemStack.EMPTY;
			if (job.oven != null) {
				light(level, job.oven.oven(), false);
			}
			idle(v, job);
			job.restUntil = now + GIVE_UP_WAIT;
			// (the oven may be shut in: looked for afresh)
			OVENS.remove(f.id());
			return false;
		}
		Courses.keep(v, to, WALK, 1);
		return false;
	}

	private static void idle(Villager v, Job job) {
		letGo(v);
		job.phase = Phase.IDLE;
		job.flour = 0;
	}

	/** What's worked in their hands (marked as the work's, never loot); never over what's already there. */
	private static void hold(Villager v, Item item) {
		if (v.getMainHandItem().isEmpty() || WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(item));
			v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		}
	}

	private static void letGo(Villager v) {
		if (WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	private static void say(ServerLevel level, Villager v, String kind) {
		Speech.say(level, v, Component.translatable("bakers.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}

	// ---- the loaves on the counter ------------------------------------------------------------------------------------------

	/** (b3) The fresh loaves set out on the counter, to be seen (not to be taken: a display). */
	private static void show(ServerLevel level, Job job, BlockPos counter, long now) {
		unshow(job);
		Display.ItemDisplay loaves = new Display.ItemDisplay(EntityTypes.ITEM_DISPLAY, level);
		loaves.setItemStack(new ItemStack(Items.BREAD));
		loaves.setItemTransform(ItemDisplayContext.GROUND);
		loaves.setPos(counter.getX() + 0.5, counter.getY() + 1.05, counter.getZ() + 0.5);
		loaves.addTag("jaymoskingdoms.baker_loaves");
		level.addFreshEntity(loaves);
		job.shown = loaves;
		job.shownUntil = now + SHOWN_TICKS;
	}

	private static void unshow(Job job) {
		if (job.shown != null) {
			job.shown.discard();
		}
		job.shown = null;
	}

	// ---- the oven -------------------------------------------------------------------------------------------------------------

	/** {@code f}'s oven, looked for round its storehouse now and then; null if it has none. */
	static @Nullable Oven oven(ServerLevel level, Faction f) {
		long now = level.getGameTime();
		Found found = OVENS.get(f.id());
		if (found != null && now - found.at() < LOOK_AGAIN) {
			return found.oven();
		}
		Oven oven = look(level, f);
		OVENS.put(f.id(), new Found(oven, now));
		return oven;
	}

	/** Ovens by how fitting they are: a bread oven first, a smoker, then a furnace. */
	private static int rank(BlockState state) {
		Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
		String path = id.getPath();
		if (path.equals("bread_oven") || id.toString().equals("cookingforblockheads:oven")) {
			return 3;
		}
		if (state.is(Blocks.SMOKER)) {
			return 2;
		}
		return state.is(Blocks.FURNACE) ? 1 : 0;
	}

	private static @Nullable Oven look(ServerLevel level, Faction f) {
		BlockPos depot = Builders.depot(f);
		if (!Loaded.made(level, depot.getX() - OVEN_REACH, depot.getZ() - OVEN_REACH, depot.getX() + OVEN_REACH, depot.getZ() + OVEN_REACH)) {
			return null;
		}
		BlockPos best = null;
		int bestRank = 0;
		for (BlockPos p : BlockPos.betweenClosed(depot.offset(-OVEN_REACH, -OVEN_RISE, -OVEN_REACH), depot.offset(OVEN_REACH, OVEN_RISE, OVEN_REACH))) {
			BlockState state = level.getBlockState(p);
			int r = rank(state);
			if (r == 0 || r < bestRank || r == bestRank && best != null && p.distSqr(depot) >= best.distSqr(depot) || Placed.any(level, p)) {
				continue;
			}
			best = p.immutable();
			bestRank = r;
		}
		if (best == null) {
			return null;
		}
		BlockPos counter = counter(level, best);
		BlockPos atOven = Construction.standable(level, best, 3);
		BlockPos atCounter = counter.equals(best) ? atOven : Construction.standable(level, counter, 3);
		return new Oven(best, counter, atOven, atCounter);
	}

	/** The counter by the oven to knead at: Hearthstead's kitchen counter, a crafting table, a barrel or a table top; else the oven. */
	private static BlockPos counter(ServerLevel level, BlockPos oven) {
		BlockPos best = null;
		int bestRank = 0;
		for (BlockPos p : BlockPos.betweenClosed(oven.offset(-4, -1, -4), oven.offset(4, 1, 4))) {
			BlockState state = level.getBlockState(p);
			String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
			int r = path.equals("kitchen_counter") || path.contains("counter") ? 3 : state.is(Blocks.CRAFTING_TABLE) ? 2
				: state.is(Blocks.BARREL) ? 1 : 0;
			if (r > 0 && level.getBlockState(p.above()).isAir() && (r > bestRank || r == bestRank && best != null && p.distSqr(oven) < best.distSqr(oven))) {
				best = p.immutable();
				bestRank = r;
			}
		}
		return best != null ? best : oven;
	}

	/** The oven lit while the loaves bake (a furnace or smoker shows its fire), out after. */
	private static void light(ServerLevel level, BlockPos oven, boolean lit) {
		BlockState state = level.getBlockState(oven);
		if (state.hasProperty(BlockStateProperties.LIT) && state.getValue(BlockStateProperties.LIT) != lit) {
			level.setBlock(oven, state.setValue(BlockStateProperties.LIT, lit), Block.UPDATE_ALL);
		}
	}

	/** (b4) Where the baker's stall is: by the market bell (the town's seat), a little to one side. */
	private static BlockPos stallSpot(ServerLevel level, Faction f) {
		BlockPos seat = f.seat();
		return Construction.standable(level, seat.relative(Direction.from2DDataValue(f.id() & 3), 3), 4);
	}
}
