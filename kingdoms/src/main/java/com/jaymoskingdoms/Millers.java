package com.jaymoskingdoms;

import com.google.common.collect.ImmutableSet;
import com.jaymoskingdoms.fight.pathing.Courses;
import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A town's miller (Andy's village mill picks, w1 to w5, all on the suggestion). Once a town has a mill ({@link Mills}) it takes
 * one on ({@link TownTrades}): someone idle, then a nitwit, then a spare of a common trade, else a newcomer moves in. In
 * dusty work clothes and an apron ({@link ClothingLibrary}).
 * <ul>
 * <li><b>The day's grinding</b> (w2): through the working day the miller fetches a sack of wheat from the storehouse (it's in
 * their hands), carries it to the mill and loads the stone (at a windmill, up the sack hoist from the tower's foot), stays by it
 * while it grinds (sweeping, looking it over), and once there's a sack's worth bags the flour and carries it back to the
 * storehouse, where it thumps down. With no wheat to spare there's nothing to do, and nothing is shown. The town keeps
 * {@link #WHEAT_KEEP} wheat back.</li>
 * <li><b>The sails</b> (w3): the miller sets a windmill's sails turning at dawn and furls them at dusk, and furls them at
 * once in a thunderstorm or a gale so they don't tear (Kitchen's {@code RotorEntity.furl}). At the mill they mend the sails: a
 * worn one patched with hemp cloth or wool from the stores, a torn or missing one replaced with a new sail sewn from four of
 * them and two sticks. A town with no miller leaves its sails as they were.</li>
 * <li><b>No wind</b> (w4): with the windmill's sails still, the day's grain goes to the horse mill instead.</li>
 * <li><b>The waterwheel</b> (Andy's watermill picks, w5): at a watermill ({@link Watermills}) the miller lets the wheel turn at
 * dawn and puts the brake on at dusk (Kitchen's {@code RotorEntity.furl}, the same switch as the sails), and holds it in a
 * flood or while the river is frozen round it. (w4) A town with more than one mill grinds at its watermill while its wheel
 * turns, else at a windmill whose sails turn, else at its horse mill.</li>
 * <li><b>Spare grinding</b> (w3: "they want to make gunpowder not paths"): after wheat, spare bones go to the stone first,
 * for the bone meal the town's powder is made of ({@link PowderMakers}), before sugar cane, cocoa and flowers.</li>
 * <li><b>Your own grain</b> (w5): hand the miller wheat (use on them with it in hand) and come back later for the flour, less
 * the miller's toll of one in {@link #TOLL}. Ground flour taken out of a town's stone is a theft ({@link Mills}).</li>
 * </ul>
 * Kitchen's windmill is reached by reflection, so Kingdoms needs no Kitchen jar to build or run; without Kitchen there are no
 * mills to work.
 */
public final class Millers {
	/** How often a miller is looked at (ticks). */
	static final int EVERY = 20;
	/** Working hours (time of day), as {@link Jobs}'. */
	static final long WORK_FROM = Jobs.WORK_FROM, WORK_TO = Jobs.WORK_TO;
	/** The sails are set from dawn and furled from dusk (time of day). */
	static final long SAILS_UP = 23000L, SAILS_DOWN = 12000L;
	/** Above this wind (Kingdoms' wind strength) it's a gale: the sails come down (Kitchen's sails tear above 1.15). */
	static final float GALE = 1.1F;
	/** The town keeps this much wheat back; a sack is at most this much; a stone running low (below this) is topped up. */
	static final int WHEAT_KEEP = 8, SACK = 16, LOW = 4;
	/** A sack's worth of flour, bagged and carried home. */
	static final int BAG = 8;
	/** At the mill within this far of its foot (blocks); at the storehouse within this far. */
	static final double AT_MILL = 3.0, AT_STORE = 3.0;
	static final float WALK = 0.5F, HURRY = 0.65F;
	/** While minding the stone, a sweep or a look over it this often (ticks). */
	static final int MIND_EVERY = 160;
	/** A walk given up on, nothing tried again for this long (ticks). */
	static final long GIVE_UP_WAIT = 1200L;
	/** The miller's toll: one wheat in this many is kept (w5). */
	static final int TOLL = 8;
	/** Your grain is ground in this long a wheat (ticks), at least {@link #GRIND_LEAST}, at most {@link #GRIND_MOST}. */
	static final long GRIND_EACH = 100L, GRIND_LEAST = 1200L, GRIND_MOST = 12000L;
	/** Sail making: cloth (or wool) and sticks for a new sail. */
	static final int SAIL_CLOTH = 4, SAIL_STICKS = 2;
	static final int LINES = 3;
	static final double SPEECH_RANGE = 12.0;

	/** (w5) Players' grain left with a miller: player's UUID to {flour owed, game time it's ready}. */
	static final AttachmentType<Map<String, List<Long>>> ORDERS = AttachmentRegistry.create(JaymosKingdoms.id("miller_orders"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG.listOf())));

	private enum Phase {
		IDLE, FETCH, LOAD, MIND, COLLECT, DELIVER, SAILS
	}

	private static final class Job {
		Phase phase = Phase.IDLE;
		Mills.@Nullable Site site;
		ItemStack carried = ItemStack.EMPTY;
		long since, nextMind, restUntil;
		/** For the sails: furl (true) or set (false). */
		boolean furl;
		/** (b6) What's fetched for the stone this time: wheat, or another of what it grinds. */
		Item grain = Items.WHEAT;
	}

	private static final Map<UUID, Job> JOBS = new HashMap<>();

	private Millers() {
	}

	static void register() {
		java.util.Objects.requireNonNull(ORDERS);
		ServerTickEvents.END_SERVER_TICK.register(Millers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> JOBS.clear());
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand == InteractionHand.MAIN_HAND && player instanceof ServerPlayer sp && world instanceof ServerLevel level && entity instanceof Villager v
				&& is(v) && !player.isSecondaryUseActive() && !player.isSpectator() && !Downed.isDowned(v) && v.getTradingPlayer() == null) {
				return order(level, sp, v);
			}
			return InteractionResult.PASS;
		});
	}

	/** The profession: no job-site block (the town's mills are where they work), and the data pack's trades. */
	static VillagerProfession profession() {
		Int2ObjectOpenHashMap<ResourceKey<TradeSet>> trades = new Int2ObjectOpenHashMap<>();
		for (int level = 1; level <= 2; level++) {
			trades.put(level, ResourceKey.create(Registries.TRADE_SET, JaymosKingdoms.id("miller/level_" + level)));
		}
		return new VillagerProfession(Component.translatable("entity.minecraft.villager.jaymoskingdoms.miller"), PoiType.NONE, PoiType.NONE,
			ImmutableSet.of(), ImmutableSet.of(), SoundEvents.GRINDSTONE_USE, trades);
	}

	/** Whether {@code v} is a miller. */
	static boolean is(Villager v) {
		return !v.isBaby() && Professions.MILLER != null && v.getVillagerData().profession().value() == Professions.MILLER;
	}

	/** {@code f}'s miller (about, loaded), or null. */
	static @Nullable Villager miller(ServerLevel level, Faction f) {
		if (Professions.MILLER == null) {
			return null;
		}
		List<Villager> millers = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
			v -> v.isAlive() && is(v) && !Visitors.is(v));
		return millers.isEmpty() ? null : millers.getFirst();
	}

	/** (h4) {@code flour} owed to {@code player} by {@code f}'s miller, ready now: theirs when they next see the miller. */
	static void owe(ServerLevel level, Faction f, UUID player, int flour) {
		Villager v = miller(level, f);
		if (v == null || flour <= 0) {
			return;
		}
		Map<String, List<Long>> orders = new HashMap<>(v.getAttachedOrElse(ORDERS, Map.of()));
		List<Long> owed = orders.get(player.toString());
		long now = level.getGameTime();
		orders.put(player.toString(), List.of((owed == null ? 0L : owed.get(0)) + flour, owed == null ? now : Math.min(owed.get(1), now)));
		v.setAttached(ORDERS, Map.copyOf(orders));
	}

	// ---- the day -----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || Professions.MILLER == null) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long t = Royals.timeOfDay(level);
		JOBS.keySet().removeIf(id -> level.getEntity(id) == null);
		for (Faction f : Factions.all(server)) {
			if (!Mills.working(level, f) || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			List<Mills.Site> sites = Mills.of(level, f);
			if (sites.isEmpty()) {
				continue;
			}
			List<Villager> millers = level.getEntitiesOfClass(Villager.class, new AABB(f.seat()).inflate(Economy.POPULATION_RANGE),
				v -> v.isAlive() && is(v) && !Visitors.is(v));
			if (millers.isEmpty()) {
				continue;
			}
			Villager miller = millers.get(0);
			Job job = JOBS.computeIfAbsent(miller.getUUID(), id -> new Job());
			if (miller.isSleeping() || Downed.isDowned(miller) || Attention.held(miller) || MillHorses.leading(miller)) {
				continue;
			}
			step(level, f, miller, job, sites, now, t);
		}
	}

	private static void step(ServerLevel level, Faction f, Villager v, Job job, List<Mills.Site> sites, long now, long t) {
		// (w3) a windmill whose sails want setting or furling comes first, whatever else is going on
		if (job.phase != Phase.SAILS) {
			for (Mills.Site site : sites) {
				Boolean want = sailsWanted(level, site, t);
				Object rotor = rotor(level, site);
				if (want != null && rotor != null && furled(rotor) != want) {
					putDown(v, job, level, f);
					job.phase = Phase.SAILS;
					job.site = site;
					job.furl = want;
					job.since = now;
					break;
				}
			}
		}
		boolean hours = t >= WORK_FROM && t < WORK_TO;
		switch (job.phase) {
			case SAILS -> sails(level, f, v, job, now);
			case IDLE -> {
				if (hours && now >= job.restUntil) {
					decide(level, f, v, job, sites, now);
				}
			}
			case FETCH -> fetch(level, f, v, job, now);
			case LOAD -> load(level, f, v, job, now);
			case MIND -> mind(level, f, v, job, now, hours);
			case COLLECT -> collect(level, f, v, job, now);
			case DELIVER -> deliver(level, f, v, job, now);
		}
	}

	/** What to do next: bag a stone's flour, take wheat to one running low, or stay by one at work. */
	private static void decide(ServerLevel level, Faction f, Villager v, Job job, List<Mills.Site> sites, long now) {
		for (Mills.Site site : sites) {
			ItemStack out = Mills.output(level, site);
			if (out.getCount() >= BAG || !out.isEmpty() && Mills.input(level, site).isEmpty()) {
				start(job, Phase.COLLECT, site, now);
				return;
			}
		}
		Mills.Site grind = grindAt(level, sites);
		Item grain = grind == null || !Storage.loaded(level, f) || Mills.input(level, grind).getCount() >= LOW ? null : grain(level, f, grind);
		if (grind != null && grain != null) {
			job.grain = grain;
			start(job, Phase.FETCH, grind, now);
			return;
		}
		if (grind != null && !Mills.input(level, grind).isEmpty() && working(level, grind)) {
			start(job, Phase.MIND, grind, now);
		}
		// (nothing to grind: nothing to do, and nothing shown)
	}

	/**
	 * (b6) What to take to {@code site}'s stone: what it's already grinding, else wheat, else another of what a grindstone
	 * grinds (sugar cane to sugar, bones to bone meal, cocoa beans and flowers to dye), each over what the town keeps back.
	 * Null if there's nothing to spare.
	 */
	private static @Nullable Item grain(ServerLevel level, Faction f, Mills.Site site) {
		ItemStack in = Mills.input(level, site);
		if (!in.isEmpty()) {
			return Storage.count(level, f, in.getItem()) > keep(in.getItem()) ? in.getItem() : null;
		}
		for (Item item : GRAINS) {
			if (Storage.count(level, f, item) > keep(item)) {
				return item;
			}
		}
		for (Item flower : FLOWERS) {
			if (Storage.count(level, f, flower) > keep(flower)) {
				return flower;
			}
		}
		return null;
	}

	/**
	 * (b6) The grindstone's other grist, in the order it's taken (Kitchen's grinding table). (Andy's watermill picks, w3) Bones
	 * come straight after wheat: their bone meal makes the town's gunpowder ({@link PowderMakers}).
	 */
	static final List<Item> GRAINS = List.of(Items.WHEAT, Items.BONE, Items.SUGAR_CANE, Items.COCOA_BEANS);
	static final List<Item> FLOWERS = List.of(Items.POPPY, Items.DANDELION, Items.CORNFLOWER, Items.BLUE_ORCHID, Items.ALLIUM, Items.AZURE_BLUET,
		Items.RED_TULIP, Items.ORANGE_TULIP, Items.WHITE_TULIP, Items.PINK_TULIP, Items.OXEYE_DAISY, Items.LILY_OF_THE_VALLEY);

	/** What the town keeps back of {@code item} from the mill. */
	static int keep(Item item) {
		return item == Items.WHEAT ? WHEAT_KEEP : item == Items.SUGAR_CANE ? 16 : item == Items.BONE || item == Items.COCOA_BEANS ? 8 : 4;
	}

	/**
	 * (w4) Where today's grain goes: a watermill whose wheel is turning, else a windmill whose sails are turning, else a horse
	 * mill, else any (a watermill first among those).
	 */
	private static Mills.@Nullable Site grindAt(ServerLevel level, List<Mills.Site> sites) {
		Mills.Site wind = null, horse = null, water = null, any = null;
		for (Mills.Site site : sites) {
			if (site.powered()) {
				Object rotor = rotor(level, site);
				boolean turning = rotor != null && !furled(rotor) && speed(rotor) > 0.0F;
				if (site.water()) {
					water = water == null ? site : water;
					if (turning) {
						return site;
					}
				} else if (turning && wind == null) {
					wind = site;
				}
			} else if (horse == null) {
				horse = site;
			}
			any = any == null ? site : any;
		}
		return wind != null ? wind : horse != null ? horse : water != null ? water : any;
	}

	private static void start(Job job, Phase phase, Mills.Site site, long now) {
		job.phase = phase;
		job.site = site;
		job.since = now;
	}

	/** To the storehouse for a sack of wheat. */
	private static void fetch(ServerLevel level, Faction f, Villager v, Job job, long now) {
		BlockPos depot = Builders.depot(f);
		if (!walk(level, v, job, depot, AT_STORE, WALK, now)) {
			return;
		}
		int spare = Storage.count(level, f, job.grain) - keep(job.grain);
		ItemStack sack = spare > 0 ? Storage.take(level, f, job.grain, Math.min(SACK, spare)) : ItemStack.EMPTY;
		if (sack.isEmpty()) {
			idle(v, job);
			return;
		}
		job.carried = sack;
		hold(v, job.grain);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, depot, SoundEvents.BARREL_OPEN, SoundSource.NEUTRAL, 0.5F, 1.0F);
		job.phase = Phase.LOAD;
		job.since = now;
	}

	/** To the mill with it, and into the stone. */
	private static void load(ServerLevel level, Faction f, Villager v, Job job, long now) {
		Mills.Site site = job.site;
		if (site == null || !walk(level, v, job, foot(level, site), AT_MILL, WALK, now)) {
			return;
		}
		ItemStack left = Mills.load(level, site, job.carried);
		hoist(level, v, site);
		job.carried = left;
		if (!left.isEmpty()) {
			// (the stone was full: what's left goes back)
			Storage.put(level, f, left);
			job.carried = ItemStack.EMPTY;
		}
		letGo(v);
		tend(level, f, v, site);
		job.phase = Phase.MIND;
		job.since = now;
		job.nextMind = now + MIND_EVERY;
	}

	/** By the stone while it grinds: a sweep, a look it over, the sails seen to; done when it's done. */
	private static void mind(ServerLevel level, Faction f, Villager v, Job job, long now, boolean hours) {
		Mills.Site site = job.site;
		if (site == null) {
			idle(v, job);
			return;
		}
		ItemStack out = Mills.output(level, site), in = Mills.input(level, site);
		if (out.getCount() >= BAG || in.isEmpty() && !out.isEmpty()) {
			start(job, Phase.COLLECT, site, now);
			return;
		}
		if (in.isEmpty() || !hours || !working(level, site)) {
			idle(v, job);
			return;
		}
		if (!walk(level, v, job, foot(level, site), AT_MILL + 1.5, WALK, now)) {
			return;
		}
		// (there: a walk back after being called away is timed from here)
		job.since = now;
		v.getLookControl().setLookAt(Vec3.atCenterOf(site.stone()));
		if (now >= job.nextMind) {
			job.nextMind = now + MIND_EVERY + level.getRandom().nextInt(MIND_EVERY);
			// a sweep of the floor (flour dust off the broom), or a look at the stone and the sails
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(0xF1ECDD, 1.0F), v.getX(), v.getY() + 0.2, v.getZ(), 6, 0.4, 0.05, 0.4, 0.0);
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BRUSH_GENERIC, SoundSource.NEUTRAL, 0.4F, 0.8F);
			tend(level, f, v, site);
		}
	}

	/** To the stone for the flour, bagged. */
	private static void collect(ServerLevel level, Faction f, Villager v, Job job, long now) {
		Mills.Site site = job.site;
		if (site == null || !walk(level, v, job, foot(level, site), AT_MILL, WALK, now)) {
			return;
		}
		ItemStack flour = Mills.takeOutput(level, site);
		if (flour.isEmpty()) {
			idle(v, job);
			return;
		}
		hoist(level, v, site);
		job.carried = flour;
		hold(v, flour.getItem());
		job.phase = Phase.DELIVER;
		job.since = now;
	}

	/** Home to the storehouse with the flour; the sack thumps down. */
	private static void deliver(ServerLevel level, Faction f, Villager v, Job job, long now) {
		BlockPos depot = Builders.depot(f);
		if (!walk(level, v, job, depot, AT_STORE, WALK, now)) {
			return;
		}
		ItemStack left = Storage.put(level, f, job.carried);
		if (!left.isEmpty()) {
			net.minecraft.world.level.block.Block.popResource(level, depot.above(), left);
		}
		Item flour = KitchenCompat.item("flour");
		if (flour != null && job.carried.is(flour)) {
			// ((b5) the worth the grinding added, flour over the wheat it was, taxed like any work: TownWork)
			TownWork.added(level, f, depot, (Economy.worth(level.getServer(), flour) - Economy.worth(level.getServer(), Items.WHEAT)) * job.carried.getCount());
		}
		job.carried = ItemStack.EMPTY;
		letGo(v);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		// (s1) the sack thumps down
		level.playSound(null, depot, SoundEvents.WOOL_FALL, SoundSource.NEUTRAL, 1.0F, 0.6F);
		level.playSound(null, depot, SoundEvents.BARREL_CLOSE, SoundSource.NEUTRAL, 0.5F, 1.0F);
		idle(v, job);
	}

	/** (w3) To the windmill, and the sails set or furled. */
	private static void sails(ServerLevel level, Faction f, Villager v, Job job, long now) {
		Mills.Site site = job.site;
		Object rotor = site == null ? null : rotor(level, site);
		if (site == null || rotor == null || furled(rotor) == job.furl) {
			idle(v, job);
			return;
		}
		boolean storm = site.wind() && storm(level, site);
		boolean furl = job.furl;
		// (a storm's a hurry; and with no way there it's done all the same once they give up the walk, so it isn't tried all night)
		if (!walk(level, v, job, foot(level, site), AT_MILL, storm ? HURRY : WALK, now)) {
			if (job.phase == Phase.IDLE) {
				invoke(FURL, rotor, furl);
			}
			return;
		}
		invoke(FURL, rotor, furl);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (site.water()) {
			say(level, v, !job.furl ? "wheel_go" : Watermills.flooded(level, site.hub()) ? "wheel_flood"
				: Watermills.frozen(level, site.hub()) ? "wheel_ice" : "wheel_hold");
		} else {
			say(level, v, job.furl ? storm ? "storm" : "furl" : "set");
		}
		if (job.furl && site.wind()) {
			// (with the sails in, the miller looks them over and mends them)
			tend(level, f, v, site);
		}
		idle(v, job);
	}

	/**
	 * The sails as they should be just now: true furled, false set; a waterwheel's brake the same (w5: on at dusk, in a flood or
	 * with the river frozen round it); null if it's a horse mill.
	 */
	private static @Nullable Boolean sailsWanted(ServerLevel level, Mills.Site site, long t) {
		if (!site.powered() || !Loaded.made(level, site.hub())) {
			return null;
		}
		boolean day = t >= SAILS_UP || t < SAILS_DOWN;
		if (site.water()) {
			return !day || Watermills.flooded(level, site.hub()) || Watermills.frozen(level, site.hub());
		}
		return !day || storm(level, site);
	}

	/** A thunderstorm or a gale over the windmill. */
	private static boolean storm(ServerLevel level, Mills.Site site) {
		BlockPos at = site.hub() != null ? site.hub() : site.stone();
		return level.isThundering() && level.isRainingAt(at.above())
			|| com.jaymoskingdoms.disasters.Storms.thunder(level, at.getX(), at.getZ()) > 0.0F
			|| com.jaymoskingdoms.sailing.Winds.strength(level, at.getX(), at.getZ()) > GALE;
	}

	/**
	 * (w3) The windmill's sails seen to from the stores: a torn or missing sail replaced with a new one sewn from cloth (or wool)
	 * and sticks, else the most worn patched.
	 */
	private static void tend(ServerLevel level, Faction f, Villager v, Mills.Site site) {
		Object rotor = rotor(level, site);
		if (rotor == null || !site.wind() || !Storage.loaded(level, f)) {
			return;
		}
		if (Boolean.TRUE.equals(invoke(WANTS_SAIL, rotor))) {
			for (String[] sail : new String[][] {{"cloth_sail", "hemp_cloth"}, {"wool_sail", null}}) {
				Item made = KitchenCompat.item(sail[0]);
				Item cloth = sail[1] == null ? null : KitchenCompat.item(sail[1]);
				java.util.function.Predicate<ItemStack> stuff = cloth != null ? s -> s.is(cloth) : s -> s.is(ItemTags.WOOL);
				if (made == null || sail[1] != null && cloth == null || Storage.count(level, f, stuff) < SAIL_CLOTH
					|| Storage.count(level, f, Items.STICK) < SAIL_STICKS) {
					continue;
				}
				if (Boolean.TRUE.equals(invoke(FIT, rotor, new ItemStack(made)))) {
					Storage.take(level, f, stuff, SAIL_CLOTH);
					Storage.take(level, f, Items.STICK, SAIL_STICKS);
					v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
					level.playSound(null, site.hub(), SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
					say(level, v, "new_sail");
					return;
				}
			}
		}
		for (java.util.function.Predicate<ItemStack> stuff : List.<java.util.function.Predicate<ItemStack>>of(
			s -> KitchenCompat.item("hemp_cloth") != null && s.is(KitchenCompat.item("hemp_cloth")), s -> s.is(ItemTags.WOOL),
			s -> s.is(Items.LEATHER), s -> s.is(Items.PAPER))) {
			ItemStack one = Storage.take(level, f, stuff, 1);
			if (one.isEmpty()) {
				continue;
			}
			if (Boolean.TRUE.equals(invoke(PATCH, rotor, one.copy()))) {
				v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
				level.playSound(null, site.hub(), SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 0.8F, 1.1F);
				say(level, v, "patch");
				return;
			}
			Storage.put(level, f, one);
		}
	}

	/** The sack hoist at a windmill's foot, or the sack tipped in at a horse mill. */
	private static void hoist(ServerLevel level, Villager v, Mills.Site site) {
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		if (site.wind()) {
			level.playSound(null, site.stone(), SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 0.7F, 0.7F);
		}
		level.playSound(null, site.stone(), SoundEvents.WOOL_FALL, SoundSource.BLOCKS, 0.8F, 0.7F);
		level.sendParticles(new net.minecraft.core.particles.DustParticleOptions(0xF1ECDD, 1.0F), site.stone().getX() + 0.5, site.stone().getY() + 1.0,
			site.stone().getZ() + 0.5, 6, 0.3, 0.2, 0.3, 0.0);
	}

	/** Where the miller stands to work a stone: beside a horse mill, at the foot of a windmill's tower (by the sack hoist). */
	private static BlockPos foot(ServerLevel level, Mills.Site site) {
		return site.foot();
	}

	/**
	 * Walks {@code v} toward {@code to}: true once within {@code reach}. A walk that takes longer than it should is given up
	 * (what's carried goes back, and nothing is tried for a while).
	 */
	private static boolean walk(ServerLevel level, Villager v, Job job, BlockPos to, double reach, float speed, long now) {
		Vec3 at = Vec3.atBottomCenterOf(to);
		double dx = v.getX() - at.x, dz = v.getZ() - at.z;
		if (dx * dx + dz * dz <= reach * reach && Math.abs(v.getY() - at.y) <= 3.0) {
			return true;
		}
		if (now - job.since > Courses.travel(v, to)) {
			Courses.gaveUp(level, v, "place");
			Faction f = Factions.around(level.getServer(), level, v.blockPosition(), Economy.POPULATION_RANGE);
			putDown(v, job, level, f);
			idle(v, job);
			job.restUntil = now + GIVE_UP_WAIT;
			return false;
		}
		Courses.keep(v, to, speed, 1);
		return false;
	}

	private static void idle(Villager v, Job job) {
		letGo(v);
		job.phase = Phase.IDLE;
		job.site = null;
	}

	/** What's carried goes back to the stores (a walk broken off). */
	private static void putDown(Villager v, Job job, ServerLevel level, @Nullable Faction f) {
		if (!job.carried.isEmpty() && f != null) {
			ItemStack left = Storage.put(level, f, job.carried);
			if (!left.isEmpty()) {
				v.spawnAtLocation(level, left);
			}
		}
		job.carried = ItemStack.EMPTY;
		letGo(v);
	}

	/** The sack in their hands (marked as the work's, never loot); never over what's already there. */
	private static void hold(Villager v, Item item) {
		if (v.getMainHandItem().isEmpty() || WorkScenes.isMarked(v.getMainHandItem())) {
			v.setItemSlot(EquipmentSlot.MAINHAND, WorkScenes.marked(item));
			v.setDropChance(EquipmentSlot.MAINHAND, 0.0F);
		}
	}

	private static void letGo(Villager v) {
		ItemStack held = v.getMainHandItem();
		// (only the sacks of their own work: grain going to the stone, or what came off it)
		if (WorkScenes.isMarked(held)) {
			v.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		}
	}

	// ---- (w5) your own grain ---------------------------------------------------------------------------------------------------

	/** A player's use on a miller: wheat left to be ground, or flour that's ready handed over. */
	private static InteractionResult order(ServerLevel level, ServerPlayer player, Villager v) {
		Item flour = KitchenCompat.item("flour");
		if (flour == null) {
			return InteractionResult.PASS;
		}
		Map<String, List<Long>> orders = new HashMap<>(v.getAttachedOrElse(ORDERS, Map.of()));
		String key = player.getUUID().toString();
		long now = level.getGameTime();
		List<Long> owed = orders.get(key);
		ItemStack held = player.getMainHandItem();
		if (held.is(Items.WHEAT)) {
			int wheat = held.getCount();
			int toll = wheat / TOLL;
			long ready = now + Math.min(GRIND_MOST, Math.max(GRIND_LEAST, wheat * GRIND_EACH));
			long had = owed == null ? 0L : owed.get(0);
			orders.put(key, List.of(had + wheat - toll, owed == null ? ready : Math.max(owed.get(1), ready)));
			v.setAttached(ORDERS, Map.copyOf(orders));
			held.shrink(wheat);
			level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.WOOL_FALL, SoundSource.NEUTRAL, 0.8F, 0.8F);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			Speech.say(level, v, Component.translatable("millers.jaymoskingdoms.order." + level.getRandom().nextInt(LINES), wheat - toll, toll),
				Speech.WHITE, SPEECH_RANGE);
			return InteractionResult.SUCCESS;
		}
		if (owed == null) {
			return InteractionResult.PASS;
		}
		if (now < owed.get(1)) {
			// (not yet: they say so, and the talk goes on as ever)
			Speech.say(level, v, Component.translatable("millers.jaymoskingdoms.not_yet." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
			return InteractionResult.PASS;
		}
		int n = (int) Math.min(Integer.MAX_VALUE, owed.get(0));
		orders.remove(key);
		v.setAttached(ORDERS, Map.copyOf(orders));
		while (n > 0) {
			int stack = Math.min(n, flour.getDefaultMaxStackSize());
			ItemStack give = new ItemStack(flour, stack);
			if (!player.getInventory().add(give)) {
				player.spawnAtLocation(level, give);
			}
			n -= stack;
		}
		level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.WOOL_FALL, SoundSource.NEUTRAL, 0.8F, 1.0F);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Speech.say(level, v, Component.translatable("millers.jaymoskingdoms.ready." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
		return InteractionResult.SUCCESS;
	}

	private static void say(ServerLevel level, Villager v, String kind) {
		Speech.say(level, v, Component.translatable("millers.jaymoskingdoms." + kind + "." + level.getRandom().nextInt(LINES)), Speech.WHITE, SPEECH_RANGE);
	}

	// ---- Kitchen's windmill, by reflection ------------------------------------------------------------------------------------

	private static final String ROTOR = "com.jaymoskitchen.mill.power.RotorEntity", MACHINE = "com.jaymoskitchen.mill.MachineEntity";
	private static final @Nullable Method FURLED, FURL, WANTS_SAIL, FIT, PATCH, SPEED;
	/** The horse mill's horse (its entity id, -1 none). */
	private static final @Nullable Method WORKER_ID;

	static {
		Method furled = null, furl = null, wantsSail = null, fit = null, patch = null, speed = null;
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			try {
				Class<?> rotor = Class.forName(ROTOR);
				furled = rotor.getMethod("furled");
				furl = rotor.getMethod("furl", boolean.class);
				wantsSail = rotor.getMethod("wantsSail");
				fit = rotor.getMethod("fit", ItemStack.class);
				patch = rotor.getMethod("patch", ItemStack.class);
				speed = rotor.getMethod("speed");
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for millers to furl and mend sails: {}", e.toString());
				furled = null;
				furl = null;
			}
		}
		Method workerId = null;
		if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(KitchenCompat.MOD)) {
			try {
				workerId = Class.forName(MACHINE).getMethod("workerId");
			} catch (ReflectiveOperationException e) {
				JaymosKingdoms.LOGGER.warn("Jaymo's Kitchen is too old for millers to see a horse at the mill: {}", e.toString());
			}
		}
		WORKER_ID = workerId;
		FURLED = furled;
		FURL = furl;
		WANTS_SAIL = wantsSail;
		FIT = fit;
		PATCH = patch;
		SPEED = speed;
	}

	/** The windmill's (or waterwheel's) workings at {@code site}'s hub, or null (a horse mill, not loaded, or no Kitchen). */
	private static @Nullable Object rotor(ServerLevel level, Mills.Site site) {
		if (!site.powered() || FURLED == null || !Loaded.made(level, site.hub())) {
			return null;
		}
		BlockEntity be = level.getBlockEntity(site.hub());
		return be != null && be.getClass().getName().equals(ROTOR) ? be : null;
	}

	/** Whether the stone at {@code site} is being turned just now: its wheel or sails going round, or a horse on its bar. */
	private static boolean working(ServerLevel level, Mills.Site site) {
		if (site.powered()) {
			Object rotor = rotor(level, site);
			return rotor != null && !furled(rotor) && speed(rotor) > 0.0F;
		}
		if (MillHands.pushing(site)) {
			// (people on the bar: MillHands)
			return true;
		}
		BlockEntity stone = Loaded.made(level, site.stone()) ? level.getBlockEntity(site.stone()) : null;
		return WORKER_ID != null && stone != null && stone.getClass().getName().equals(MACHINE) && invoke(WORKER_ID, stone) instanceof Integer id && id >= 0;
	}

	private static boolean furled(Object rotor) {
		return Boolean.TRUE.equals(invoke(FURLED, rotor));
	}

	private static float speed(Object rotor) {
		return invoke(SPEED, rotor) instanceof Float f ? Math.abs(f) : 0.0F;
	}

	private static @Nullable Object invoke(@Nullable Method method, Object target, Object... args) {
		if (method == null) {
			return null;
		}
		try {
			return method.invoke(target, args);
		} catch (ReflectiveOperationException | RuntimeException e) {
			return null;
		}
	}
}
