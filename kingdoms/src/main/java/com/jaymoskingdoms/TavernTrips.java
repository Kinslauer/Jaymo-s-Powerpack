package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy's Taverns &amp; Adventurers picks g4, g5, g6 and g8 (2026-12-18): a guild's trips, the fallen, leading them yourself,
 * and their tempers and bonds.
 * <ul>
 * <li>Trips (g4): ask a member of your guild to take a party out, to a real place near the tavern: the place the talk is
 * of ({@link Rumours#place}, a buried treasure or a ruin) or a camp of barbarians, orcs or goblins ({@link Camps}). Up to
 * {@link #PARTY} who are fit go, each eating from the tavern's own stores on the way (a bite of food from its barrels and
 * chests each, or they won't go). They walk out; once nobody can see them they leave the world, as a camp's errands do
 * ({@link CampOutings}), and the trip is reckoned against the place as it stands (a camp's size, how far it is) and
 * those who went; on time they come walking home up the road, hurt as the trip left them. What they bring goes in a
 * barrel of the house, with a written report of it; a share of it goes on the tavern's takings ({@link TavernRooms}).
 * Survivors learn from it ({@link TavernMembers}).</li>
 * <li>The fallen (g5): a trip can kill. Their body is carried home and set down by the tavern, where the town's
 * gravediggers bury it ({@link Gravediggers}); their name is kept on the tavern's roll of the fallen and written on a
 * sign of the house headed "Fallen" or "Memorial", where there's room. What they were lent drops by their body.</li>
 * <li>Leading them (g6): "Come with me", and up to {@link #FOLLOWERS} members follow you, still members, against
 * whatever real place you take them to; "Go back to the tavern" sends them home. Nothing is spawned for it.</li>
 * <li>Tempers and bonds (g8), from what they already are: their MCA personality and their fighting leanings
 * ({@link Comrades#leanings}). The bold go in first (a stronger party, but likelier to fall); the careful keep the
 * party from the worst of it; the greedy bring back more. Those who come home together grow closer ({@link Bonds}, a
 * member's bond kept by the other's id), and a close pair on a trip watch each other's backs.</li>
 * </ul>
 */
final class TavernTrips {
	/** Most on one trip; most following you at once. */
	static final int PARTY = 4, FOLLOWERS = 6;
	/** Trips set out between these times of day. */
	static final long SET_OUT_FROM = 1000L, SET_OUT_TO = 9000L;
	/** Fit to go: this share of their health at least. */
	static final float FIT = 0.6F;
	/** Camps this far from the tavern can be raided (blocks). */
	static final double CAMP_RANGE = 640.0;
	/** Unseen: no player this near any of them, the first this far from the house. Given up walking in sight after this long. */
	static final double UNSEEN = 48.0, OUT_FAR = 24.0;
	static final float PACE = 0.6F;
	/** Ticks away: a least, at most, and so many for each block there and back. */
	static final long AWAY_LEAST = 2400L, AWAY_MOST = 24000L, AWAY_PER_BLOCK = 10L, AT_PLACE = 2400L;
	/** How hard a place is: talk of treasure (and a bit more for each so many blocks out), a camp (and more as it's grown). */
	static final int RUMOUR_DANGER = 20, RUMOUR_DANGER_PER = 40, CAMP_DANGER = 40, CAMP_DANGER_GROWN = 8;
	/** Chance each goes down for good: on a won trip, on a lost one. */
	static final float DIES_WON = 0.04F, DIES_LOST = 0.2F;
	/** Tempers on the odds: the bold's strength and risk, the careful's cover for the party, a loyal member's risk. */
	static final float BOLD_STRENGTH = 1.15F, BOLD_RISK = 1.3F, CAREFUL_COVER = 0.6F, LOYAL_RISK = 0.75F, PAIR_STRENGTH = 0.08F;
	/** Bond grown between those who come home together. */
	static final int HOME_TOGETHER = 10;
	/** What goes on the takings for a won trip: a least, and so much each who went (milli). */
	static final long SHARE = 2000L, SHARE_EACH = 1000L;
	static final int EVERY = 20;

	enum Kind {
		RUMOUR, CAMP
	}

	/** Where a trip can go: what kind of place, where, how hard, and the camp's faction (or -1). */
	record Dest(Kind kind, BlockPos at, int danger, int camp) {
	}

	/** Tempers, read from who they are. */
	enum Temper {
		BOLD, CAREFUL, GREEDY, STEADY
	}

	/** A party on its way out, while it can still be seen. */
	private static final class Walk {
		final String order;
		final UUID owner;
		final Dest dest;
		final BlockPos home;
		final List<Villager> party;
		final long started;

		Walk(String order, UUID owner, Dest dest, BlockPos home, List<Villager> party, long started) {
			this.order = order;
			this.owner = owner;
			this.dest = dest;
			this.home = home;
			this.party = party;
			this.started = started;
		}
	}

	/** A party out of the world: its tavern, whose guild, where, how hard, when they're back, and themselves. */
	record Away(String order, UUID owner, String kind, BlockPos at, int danger, BlockPos home, long back, List<CompoundTag> bodies) {
		static final Codec<Away> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.STRING.fieldOf("order").forGetter(Away::order),
				UUIDUtil.CODEC.fieldOf("owner").forGetter(Away::owner),
				Codec.STRING.fieldOf("kind").forGetter(Away::kind),
				BlockPos.CODEC.fieldOf("at").forGetter(Away::at),
				Codec.INT.fieldOf("danger").forGetter(Away::danger),
				BlockPos.CODEC.fieldOf("home").forGetter(Away::home),
				Codec.LONG.fieldOf("back").forGetter(Away::back),
				CompoundTag.CODEC.listOf().fieldOf("bodies").forGetter(Away::bodies))
			.apply(i, Away::new));
	}

	static final AttachmentType<Map<String, Away>> AWAY = AttachmentRegistry.create(JaymosKingdoms.id("guild_trips_away"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Away.CODEC)));
	/** On the Overworld: each guild tavern's fallen, by its order. */
	static final AttachmentType<Map<String, List<String>>> FALLEN = AttachmentRegistry.create(JaymosKingdoms.id("guild_fallen"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Codec.STRING.listOf())));
	/** On the Overworld: each guild tavern's chronicle of trips, oldest first, the last {@link #CHRONICLED} (the ledger stand's). */
	static final AttachmentType<Map<String, List<Component>>> CHRONICLE = AttachmentRegistry.create(JaymosKingdoms.id("guild_chronicle"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, ComponentSerialization.CODEC.listOf())));
	static final int CHRONICLED = 24;

	private static final List<Walk> WALKING = new ArrayList<>();
	private static final Set<UUID> OUT = new HashSet<>();
	private static long nextId;

	private TavernTrips() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(TavernTrips::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			WALKING.clear();
			OUT.clear();
		});
	}

	/** {@code v} is setting out on a trip (their seat waits). */
	static boolean out(Villager v) {
		return OUT.contains(v.getUUID());
	}

	/** {@code v} follows a player (one of a guild led out: {@link #follow}). */
	static boolean led(Villager v) {
		return TavernMembers.is(v) && McaCompat.following(v) != null;
	}

	// ---- tempers -------------------------------------------------------------------------------------------------------

	static Temper temper(Villager v) {
		Comrades.Leaning lean = Comrades.leanings(v).main();
		String p = McaCompat.personality(v).toLowerCase(Locale.ROOT);
		if (lean == Comrades.Leaning.SPOILS || p.equals("greedy")) {
			return Temper.GREEDY;
		}
		if (lean == Comrades.Leaning.BIGGEST || lean == Comrades.Leaning.FIRST || p.equals("extroverted") || p.equals("upbeat") || p.equals("playful")) {
			return Temper.BOLD;
		}
		if (lean == Comrades.Leaning.MEDIC || lean == Comrades.Leaning.GUARD || lean == Comrades.Leaning.BACKUP || p.equals("anxious")
			|| p.equals("introverted") || p.equals("peaceful") || p.equals("sensitive")) {
			return Temper.CAREFUL;
		}
		return Temper.STEADY;
	}

	// ---- leading them yourself -----------------------------------------------------------------------------------------

	static int following(ServerPlayer player) {
		return player.level().getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(64.0),
			v -> TavernMembers.of(v, player) && player.getUUID().equals(McaCompat.following(v))).size();
	}

	static void follow(ServerPlayer player, Villager v) {
		if (!TavernMembers.of(v, player) || following(player) >= FOLLOWERS || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		GroundSeats.standUp(v);
		if (McaCompat.follow(v, player)) {
			Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.trip.follow." + level.getRandom().nextInt(2)), Speech.WHITE);
		}
	}

	static void home(ServerPlayer player, Villager v) {
		if (!TavernMembers.of(v, player) || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		McaCompat.stopFollowing(v);
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.trip.home." + level.getRandom().nextInt(2)), Speech.WHITE);
	}

	// ---- sending a party -----------------------------------------------------------------------------------------------

	/** Those of {@code v}'s tavern fit to go with them, {@code v} first, up to {@link #PARTY}. */
	private static List<Villager> party(ServerLevel level, ServerPlayer player, Villager v, BoundingBox house) {
		List<Villager> out = new ArrayList<>();
		out.add(v);
		List<Villager> others = level.getEntitiesOfClass(Villager.class, net.minecraft.world.phys.AABB.of(house).inflate(8.0),
			o -> o != v && fit(o) && TavernMembers.of(o, player));
		others.sort(java.util.Comparator.comparingDouble(o -> o.distanceToSqr(v)));
		for (Villager o : others) {
			if (out.size() >= PARTY) {
				break;
			}
			out.add(o);
		}
		return out;
	}

	private static boolean fit(Villager v) {
		return v.isAlive() && !Downed.isDowned(v) && !v.isSleeping() && v.getHealth() >= v.getMaxHealth() * FIT && !out(v) && !led(v)
			&& !TavernRooms.resting(v) && !Hunters.busy(v) && Adventurers.is(v);
	}

	/** Where a trip from {@code from} could go: the place the talk is of, and the nearest camps. */
	static List<Dest> places(ServerLevel level, BlockPos from) {
		List<Dest> out = new ArrayList<>();
		BlockPos rumour = Rumours.place(level, from);
		if (rumour != null) {
			out.add(new Dest(Kind.RUMOUR, rumour, RUMOUR_DANGER + (int)(Math.sqrt(rumour.distSqr(from)) / RUMOUR_DANGER_PER), -1));
		}
		MinecraftServer server = level.getServer();
		List<Dest> camps = new ArrayList<>();
		for (Faction f : Factions.all(server, FactionType.BARBARIAN)) {
			Camps.CampData data = Camps.data(server, f.id());
			if (f.fallen() || data == null || data.center().distSqr(from) > CAMP_RANGE * CAMP_RANGE) {
				continue;
			}
			camps.add(new Dest(Kind.CAMP, data.center(), CAMP_DANGER + CAMP_DANGER_GROWN * Math.min(10, data.grown()), f.id()));
		}
		camps.sort(java.util.Comparator.comparingDouble(d -> d.at().distSqr(from)));
		out.addAll(camps.subList(0, Math.min(2, camps.size())));
		return out;
	}

	/** {@code player} asks member {@code v} to take a party out: where to. */
	static void ask(ServerPlayer player, Villager v) {
		if (!TavernMembers.of(v, player) || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		HouseOrders.Order o = TavernMembers.orderOf(level.getServer(), v);
		if (o == null) {
			return;
		}
		BoundingBox house = BoundingBox.fromCorners(o.min, o.max);
		long t = Math.floorMod(level.getOverworldClockTime(), 24000L);
		if (t < SET_OUT_FROM || t >= SET_OUT_TO) {
			Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.trip.night"), Speech.WHITE);
			return;
		}
		List<Villager> party = party(level, player, v, house);
		List<Menus.Choice> choices = new ArrayList<>();
		for (Dest d : places(level, house.getCenter())) {
			Component where = Rumours.words(Vec3.atCenterOf(house.getCenter()), d.at());
			Component label = d.kind() == Kind.RUMOUR ? Component.translatable("adventurer.jaymoskingdoms.trip.rumour", where)
				: Component.translatable("adventurer.jaymoskingdoms.trip.camp", campName(level.getServer(), d.camp()), where);
			choices.add(Menus.Choice.of(label, p -> go(p, v, d)));
		}
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.trip.back"), p -> {
		}));
		Menus.ask(player, v, Component.translatable(choices.size() > 1 ? "adventurer.jaymoskingdoms.trip.words" : "adventurer.jaymoskingdoms.trip.nowhere",
			party.size()), choices);
	}

	private static Component campName(MinecraftServer server, int id) {
		Faction f = Factions.get(server, id);
		return f == null ? Component.translatable("adventurer.jaymoskingdoms.trip.a_camp") : Component.literal(f.name());
	}

	private static void go(ServerPlayer player, Villager v, Dest d) {
		if (!TavernMembers.of(v, player) || !(v.level() instanceof ServerLevel level) || !fit(v)) {
			return;
		}
		HouseOrders.Order o = TavernMembers.orderOf(level.getServer(), v);
		if (o == null) {
			return;
		}
		BoundingBox house = BoundingBox.fromCorners(o.min, o.max);
		List<Villager> party = party(level, player, v, house);
		// (a bite each for the road, from the house's own stores)
		if (!provision(level, house, party.size(), true)) {
			Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.trip.no_food", party.size()), Speech.WHITE);
			return;
		}
		provision(level, house, party.size(), false);
		for (Villager m : party) {
			GroundSeats.standUp(m);
			OUT.add(m.getUUID());
		}
		WALKING.add(new Walk(o.id, player.getUUID(), d, house.getCenter(), new ArrayList<>(party), level.getGameTime()));
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.trip.set_out." + level.getRandom().nextInt(3)), Speech.GOLD);
		level.playSound(null, v.blockPosition(), SoundEvents.VILLAGER_CELEBRATE, SoundSource.NEUTRAL, 0.8F, 1.0F);
	}

	/** Whether the house's barrels and chests hold {@code n} bites of food; and, unless {@code look}, takes them. */
	private static boolean provision(ServerLevel level, BoundingBox house, int n, boolean look) {
		int found = 0;
		// (the supply crates first: GuildStores)
		List<Container> crates = new ArrayList<>(), boxes = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
			BlockState state = level.getBlockState(p);
			if (!(level.getBlockEntity(p) instanceof Container box)) {
				continue;
			}
			if (GuildStores.supply(state)) {
				crates.add(box);
			} else if (state.getBlock() instanceof BarrelBlock || state.getBlock() instanceof net.minecraft.world.level.block.ChestBlock
				|| GuildStores.spoilsRows(state) > 0) {
				boxes.add(box);
			}
		}
		crates.addAll(boxes);
		for (Container box : crates) {
			for (int i = 0; i < box.getContainerSize() && found < n; i++) {
				ItemStack s = box.getItem(i);
				if (s.has(DataComponents.FOOD)) {
					int take = Math.min(s.getCount(), n - found);
					found += take;
					if (!look) {
						s.shrink(take);
						box.setChanged();
					}
				}
			}
			if (found >= n) {
				return true;
			}
		}
		return found >= n;
	}

	// ---- out and back --------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		for (Walk w : List.copyOf(WALKING)) {
			w.party.removeIf(m -> !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || m.level() != level);
			if (w.party.isEmpty()) {
				WALKING.remove(w);
				continue;
			}
			if (unseen(level, w)) {
				leave(level, w, now);
				continue;
			}
			Villager lead = w.party.getFirst();
			for (Villager m : w.party) {
				if (m.getNavigation().isDone()) {
					BlockPos to = m == lead ? toward(level, lead, w.dest.at()) : lead.blockPosition();
					if (m == lead || m.distanceToSqr(lead) > 25.0) {
						m.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, PACE);
					}
				}
			}
		}
		comeBack(level, now);
	}

	/** A step toward {@code at}, no further than the land that's loaded round {@code m}. */
	private static BlockPos toward(ServerLevel level, Villager m, BlockPos at) {
		Vec3 d = Vec3.atCenterOf(at).subtract(m.position()).multiply(1.0, 0.0, 1.0);
		double far = Math.min(24.0, d.length());
		Vec3 step = far < 1.0 ? Vec3.ZERO : d.normalize().scale(far);
		BlockPos column = BlockPos.containing(m.getX() + step.x, m.getY(), m.getZ() + step.z);
		return Loaded.made(level, column) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column) : m.blockPosition();
	}

	private static boolean unseen(ServerLevel level, Walk w) {
		if (Math.sqrt(w.party.getFirst().blockPosition().distSqr(w.home)) < OUT_FAR) {
			return false;
		}
		for (Villager m : w.party) {
			if (level.getNearestPlayer(m, UNSEEN) != null) {
				return false;
			}
		}
		return true;
	}

	private static void leave(ServerLevel level, Walk w, long now) {
		List<CompoundTag> bodies = new ArrayList<>();
		List<Villager> kept = new ArrayList<>();
		for (Villager m : w.party) {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			if (m.saveAsPassenger(out)) {
				bodies.add(out.buildResult());
				kept.add(m);
			}
		}
		WALKING.remove(w);
		for (Villager m : w.party) {
			OUT.remove(m.getUUID());
			m.getNavigation().stop();
			m.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		if (bodies.isEmpty()) {
			return;
		}
		for (Villager m : kept) {
			m.discard();
		}
		long there = (long)Math.sqrt(w.dest.at().distSqr(w.home)) * 2L * AWAY_PER_BLOCK;
		long back = now + Math.clamp(there + AT_PLACE - (now - w.started), AWAY_LEAST, AWAY_MOST);
		Map<String, Away> all = new HashMap<>(level.getAttachedOrElse(AWAY, Map.of()));
		all.put(w.order + "#" + now + "#" + nextId++, new Away(w.order, w.owner, w.dest.kind().name(), w.dest.at(), w.dest.danger(), w.home, back, List.copyOf(bodies)));
		level.setAttached(AWAY, Map.copyOf(all));
	}

	/** Trips whose time is up: home up the road, out of sight, with what befell them. */
	private static void comeBack(ServerLevel level, long now) {
		Map<String, Away> all = level.getAttachedOrElse(AWAY, Map.of());
		if (all.isEmpty()) {
			return;
		}
		Map<String, Away> left = new HashMap<>(all);
		boolean changed = false;
		for (Map.Entry<String, Away> e : all.entrySet()) {
			Away a = e.getValue();
			if (now < a.back() || !level.isPositionEntityTicking(a.home())) {
				continue;
			}
			BlockPos road = road(level, a.home());
			if (road == null) {
				continue;
			}
			back(level, a, road);
			left.remove(e.getKey());
			changed = true;
		}
		if (changed) {
			level.setAttached(AWAY, Map.copyOf(left));
		}
	}

	/** Open ground a way out from the house, loaded and out of any player's sight; null if there's none just now. */
	private static @Nullable BlockPos road(ServerLevel level, BlockPos home) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 12; i++) {
			double a = random.nextDouble() * Math.PI * 2.0;
			BlockPos column = home.offset((int)(Math.cos(a) * 28), 0, (int)(Math.sin(a) * 28));
			if (!Loaded.made(level, column) || !level.isPositionEntityTicking(column)
				|| level.getNearestPlayer(column.getX() + 0.5, column.getY(), column.getZ() + 0.5, 20.0, false) != null) {
				continue;
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column);
			if (!level.getBlockState(ground.below()).getFluidState().isEmpty()) {
				continue;
			}
			return ground;
		}
		return null;
	}

	/** {@code a}'s party walks home from {@code road}: the trip reckoned, the spoils and the report in the house, the fallen carried in. */
	private static void back(ServerLevel level, Away a, BlockPos road) {
		MinecraftServer server = level.getServer();
		RandomSource random = level.getRandom();
		List<Villager> party = new ArrayList<>();
		for (CompoundTag body : a.bodies()) {
			Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
				EntitySpawnReason.LOAD, x -> {
					x.snapTo(road.getX() + 0.5, road.getY(), road.getZ() + 0.5, x.getYRot(), x.getXRot());
					return x;
				});
			if (loaded instanceof Villager v && level.getEntity(v.getUUID()) == null) {
				party.add(v);
			}
		}
		if (party.isEmpty()) {
			return;
		}
		Kind kind = "CAMP".equals(a.kind()) ? Kind.CAMP : Kind.RUMOUR;
		// ---- the reckoning
		float strength = 0.0F;
		boolean careful = false, greedy = false;
		Map<Villager, Temper> tempers = new HashMap<>();
		for (Villager v : party) {
			Temper t = temper(v);
			tempers.put(v, t);
			float s = (4.0F + AdventurerClasses.level(v) + 3.0F * TavernMembers.branches(v).size()) * Math.max(0.2F, v.getHealth() / v.getMaxHealth());
			strength += t == Temper.BOLD ? s * BOLD_STRENGTH : s;
			careful |= t == Temper.CAREFUL;
			greedy |= t == Temper.GREEDY;
		}
		List<String> pairs = new ArrayList<>();
		for (int i = 0; i < party.size(); i++) {
			for (int j = i + 1; j < party.size(); j++) {
				if (Bonds.of(party.get(i), party.get(j).getUUID()) >= Bonds.CLOSE && Bonds.of(party.get(j), party.get(i).getUUID()) >= Bonds.CLOSE) {
					strength *= 1.0F + PAIR_STRENGTH;
					pairs.add(party.get(i).getName().getString() + "|" + party.get(j).getName().getString());
				}
			}
		}
		boolean won = random.nextFloat() < strength / (strength + a.danger());
		List<Villager> fallen = new ArrayList<>(), hurt = new ArrayList<>();
		for (Villager v : party) {
			float risk = won ? DIES_WON : DIES_LOST;
			if (tempers.get(v) == Temper.BOLD) {
				risk *= BOLD_RISK;
			}
			if (careful) {
				risk *= CAREFUL_COVER;
			}
			if (Bonds.of(v, a.owner()) >= Bonds.CLOSE) {
				risk *= LOYAL_RISK;
			}
			if (random.nextFloat() < risk && fallen.size() < party.size() - 1) {
				fallen.add(v);
				continue;
			}
			float keep = won ? 0.4F + random.nextFloat() * 0.6F : 0.2F + random.nextFloat() * 0.4F;
			v.setHealth(Math.max(2.0F, Math.min(v.getHealth(), v.getMaxHealth() * keep)));
			if (keep < 0.6F) {
				hurt.add(v);
			}
		}
		party.removeAll(fallen);
		// ---- the spoils
		List<ItemStack> spoils = new ArrayList<>();
		int rolls = won ? 1 + party.size() / 2 + (greedy ? 1 : 0) : random.nextFloat() < 0.3F ? 1 : 0;
		ResourceKey<LootTable> table = kind == Kind.CAMP ? BuiltInLootTables.PILLAGER_OUTPOST : BuiltInLootTables.BURIED_TREASURE;
		LootTable loot = server.reloadableRegistries().getLootTable(table);
		for (int i = 0; i < rolls; i++) {
			LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(a.at())).create(LootContextParamSets.CHEST);
			spoils.addAll(loot.getRandomItems(params));
		}
		HouseOrders.Order o = HouseOrders.get(server, a.order());
		BoundingBox house = o == null ? BoundingBox.fromCorners(a.home(), a.home()) : BoundingBox.fromCorners(o.min, o.max);
		BlockPos door = door(level, house, road);
		if (won) {
			// (more for a guild with a name: TavernGuild)
			float named = 1.0F + TavernGuild.PAY_SHARE * TavernGuild.tier(server, a.order());
			TavernRooms.take(level, a.home(), (long)((SHARE + SHARE_EACH * (party.size() + fallen.size())) * named));
			TavernGuild.done(server, a.order(), kind == Kind.CAMP ? TavernGuild.RAID : TavernGuild.TRIP);
			// (a raid is the Watch's sort of work, a trip the Compass's: GuildHouses)
			GuildHouses.worked(server, a.owner(), kind == Kind.CAMP ? GuildHouses.House.WATCH : GuildHouses.House.COMPASS,
				kind == Kind.CAMP ? TavernGuild.RAID : TavernGuild.TRIP);
		}
		// ---- the fallen, carried home
		List<String> names = new ArrayList<>();
		for (Villager v : fallen) {
			names.add(v.getName().getString());
			v.snapTo(door.getX() + 0.5, door.getY(), door.getZ() + 0.5, v.getYRot(), v.getXRot());
			level.addFreshEntity(v);
			TavernMembers.fell(level, v);
			KitchenCompat.corpseOf(v);
			McaCompat.vanish(v);
		}
		if (!names.isEmpty()) {
			remember(level, a.order(), house, names);
		}
		// ---- the living walk home
		for (Villager v : party) {
			level.addFreshEntity(v);
			if (won) {
				TavernMembers.won(level, v);
				TavernMembers.won(level, v);
			}
		}
		for (int i = 0; i < party.size(); i++) {
			for (int j = 0; j < party.size(); j++) {
				if (i != j) {
					Bonds.add(party.get(i), party.get(j).getUUID(), HOME_TOGETHER);
				}
			}
		}
		if (!party.isEmpty()) {
			Adventurers.welcome(level, party.getFirst(), true);
		}
		spoils.add(report(server, a, kind, won, party, fallen, hurt, tempers, pairs, spoils));
		stow(level, house, door, spoils);
		chronicle(level, a.order(), kind, a.at(), won, names);
	}

	/** A line in {@code order}'s chronicle: the day, where they went, how it went, who fell. */
	private static void chronicle(ServerLevel level, String order, Kind kind, BlockPos at, boolean won, List<String> fell) {
		MutableComponent line = Component.translatable("guild.jaymoskingdoms.chronicle.entry", level.getOverworldClockTime() / 24000L + 1L,
			Component.translatable("guild.jaymoskingdoms.chronicle." + (kind == Kind.CAMP ? "camp" : "rumour")), at.getX(), at.getZ(),
			Component.translatable("guild.jaymoskingdoms.chronicle." + (won ? "won" : "lost")));
		if (!fell.isEmpty()) {
			line.append(" ").append(Component.translatable("guild.jaymoskingdoms.chronicle.fell", String.join(", ", fell)));
		}
		Map<String, List<Component>> all = new HashMap<>(level.getAttachedOrElse(CHRONICLE, Map.of()));
		List<Component> list = new ArrayList<>(all.getOrDefault(order, List.of()));
		list.add(line);
		while (list.size() > CHRONICLED) {
			list.removeFirst();
		}
		all.put(order, List.copyOf(list));
		level.setAttached(CHRONICLE, Map.copyOf(all));
	}

	/** {@code order}'s chronicle, oldest first. */
	static List<Component> chronicle(MinecraftServer server, String order) {
		return Factions.level(server).getAttachedOrElse(CHRONICLE, Map.<String, List<Component>>of()).getOrDefault(order, List.of());
	}

	/** Where {@code order}'s parties are bound now: those walking out, and those gone out of sight. */
	static List<BlockPos> outTo(ServerLevel level, String order) {
		List<BlockPos> at = new ArrayList<>();
		for (Walk w : WALKING) {
			if (w.order.equals(order)) {
				at.add(w.dest.at());
			}
		}
		for (Away a : Factions.level(level.getServer()).getAttachedOrElse(AWAY, Map.<String, Away>of()).values()) {
			if (a.order().equals(order)) {
				at.add(a.at());
			}
		}
		return at;
	}

	/** Those of {@code order}'s house who are out of sight on a trip. */
	static Set<UUID> awayFrom(MinecraftServer server, String order) {
		Set<UUID> ids = new HashSet<>();
		for (Away a : Factions.level(server).getAttachedOrElse(AWAY, Map.<String, Away>of()).values()) {
			if (a.order().equals(order)) {
				for (CompoundTag body : a.bodies()) {
					body.read("UUID", UUIDUtil.CODEC).ifPresent(ids::add);
				}
			}
		}
		return ids;
	}

	/** Where the house meets the road: its edge nearest {@code road}, on the ground. */
	private static BlockPos door(ServerLevel level, BoundingBox house, BlockPos road) {
		int x = Math.clamp(road.getX(), house.minX() - 1, house.maxX() + 1), z = Math.clamp(road.getZ(), house.minZ() - 1, house.maxZ() + 1);
		BlockPos column = new BlockPos(x, house.minY(), z);
		return Loaded.made(level, column) ? level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, column) : road;
	}

	/** The spoils go in the house's barrels (the one with most room first); what won't fit is left by the door. */
	private static void stow(ServerLevel level, BoundingBox house, BlockPos door, List<ItemStack> spoils) {
		List<Container> barrels = new ArrayList<>();
		if (Loaded.made(level, house.minX(), house.minZ(), house.maxX(), house.maxZ())) {
			for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
				BlockState state = level.getBlockState(p);
				if ((state.getBlock() instanceof BarrelBlock || GuildStores.spoilsRows(state) > 0) && level.getBlockEntity(p) instanceof Container box) {
					barrels.add(box);
				}
			}
		}
		// (the banded spoils barrels first, the biggest band first: GuildStores; then the emptiest)
		barrels.sort(java.util.Comparator.<Container>comparingInt(b -> b instanceof net.minecraft.world.level.block.entity.BlockEntity e
			? GuildStores.spoilsRows(e.getBlockState()) : 0).thenComparingInt(TavernTrips::free).reversed());
		for (ItemStack s : spoils) {
			ItemStack rest = s.copy();
			for (Container box : barrels) {
				for (int i = 0; i < box.getContainerSize() && !rest.isEmpty(); i++) {
					ItemStack in = box.getItem(i);
					if (in.isEmpty()) {
						box.setItem(i, rest.copy());
						rest = ItemStack.EMPTY;
					} else if (ItemStack.isSameItemSameComponents(in, rest) && in.getCount() < in.getMaxStackSize()) {
						int move = Math.min(rest.getCount(), in.getMaxStackSize() - in.getCount());
						in.grow(move);
						rest.shrink(move);
					}
				}
				box.setChanged();
				if (rest.isEmpty()) {
					break;
				}
			}
			if (!rest.isEmpty()) {
				net.minecraft.world.entity.item.ItemEntity dropped = new net.minecraft.world.entity.item.ItemEntity(level, door.getX() + 0.5, door.getY() + 0.5,
					door.getZ() + 0.5, rest);
				dropped.setUnlimitedLifetime();
				level.addFreshEntity(dropped);
			}
		}
	}

	private static int free(Container box) {
		int n = 0;
		for (int i = 0; i < box.getContainerSize(); i++) {
			if (box.getItem(i).isEmpty()) {
				n++;
			}
		}
		return n;
	}

	/** The written report of a trip, by one who came home (or the guild's clerk, if none did). */
	private static ItemStack report(MinecraftServer server, Away a, Kind kind, boolean won, List<Villager> party, List<Villager> fallen, List<Villager> hurt,
		Map<Villager, Temper> tempers, List<String> pairs, List<ItemStack> spoils) {
		List<Filterable<Component>> pages = new ArrayList<>();
		MutableComponent first = Component.empty();
		first.append(Component.translatable(kind == Kind.CAMP ? "adventurer.jaymoskingdoms.trip.book.to_camp" : "adventurer.jaymoskingdoms.trip.book.to_rumour",
			Rumours.words(Vec3.atCenterOf(a.home()), a.at())).withStyle(ChatFormatting.BOLD));
		List<String> went = new ArrayList<>();
		for (Villager v : party) {
			went.add(v.getName().getString());
		}
		for (Villager v : fallen) {
			went.add(v.getName().getString());
		}
		first.append("\n\n").append(Component.translatable("adventurer.jaymoskingdoms.trip.book.went", String.join(", ", went)));
		first.append("\n\n").append(Component.translatable(won ? "adventurer.jaymoskingdoms.trip.book.won" : "adventurer.jaymoskingdoms.trip.book.lost"));
		pages.add(Filterable.passThrough(first));
		MutableComponent second = Component.empty();
		for (Map.Entry<Villager, Temper> e : tempers.entrySet()) {
			if (e.getValue() != Temper.STEADY) {
				second.append(Component.translatable("adventurer.jaymoskingdoms.trip.book." + e.getValue().name().toLowerCase(Locale.ROOT), e.getKey().getName())).append("\n");
			}
		}
		for (String pair : pairs) {
			String[] two = pair.split("\\|");
			second.append(Component.translatable("adventurer.jaymoskingdoms.trip.book.pair", two[0], two[1])).append("\n");
		}
		if (!hurt.isEmpty()) {
			List<String> h = new ArrayList<>();
			for (Villager v : hurt) {
				h.add(v.getName().getString());
			}
			second.append(Component.translatable("adventurer.jaymoskingdoms.trip.book.hurt", String.join(", ", h))).append("\n");
		}
		if (fallen.isEmpty()) {
			second.append(Component.translatable("adventurer.jaymoskingdoms.trip.book.all_home"));
		} else {
			List<String> f = new ArrayList<>();
			for (Villager v : fallen) {
				f.add(v.getName().getString());
			}
			second.append(Component.translatable("adventurer.jaymoskingdoms.trip.book.fallen", String.join(", ", f)).withStyle(ChatFormatting.DARK_RED));
		}
		pages.add(Filterable.passThrough(second));
		MutableComponent third = Component.translatable(spoils.isEmpty() ? "adventurer.jaymoskingdoms.trip.book.nothing" : "adventurer.jaymoskingdoms.trip.book.brought");
		for (ItemStack s : spoils) {
			third.append("\n").append(Component.literal(s.getCount() + " ")).append(s.getHoverName());
		}
		pages.add(Filterable.passThrough(third));
		ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
		String author = party.isEmpty() ? Component.translatable("adventurer.jaymoskingdoms.trip.book.clerk").getString() : party.getFirst().getName().getString();
		book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(
			Component.translatable("adventurer.jaymoskingdoms.trip.book.title").getString()), author, 0, pages, true));
		return book;
	}

	/** The fallen's names on the tavern's roll, and on a sign of the house headed "Fallen" or "Memorial" with a line free. */
	private static void remember(ServerLevel level, String order, BoundingBox house, List<String> names) {
		Map<String, List<String>> all = new HashMap<>(level.getAttachedOrElse(FALLEN, Map.of()));
		List<String> list = new ArrayList<>(all.getOrDefault(order, List.of()));
		list.addAll(names);
		all.put(order, List.copyOf(list));
		level.setAttached(FALLEN, Map.copyOf(all));
		if (!Loaded.made(level, house.minX(), house.minZ(), house.maxX(), house.maxZ())) {
			return;
		}
		List<String> toWrite = new ArrayList<>(names);
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY(), house.maxZ())) {
			if (toWrite.isEmpty()) {
				return;
			}
			if (!(level.getBlockEntity(p) instanceof SignBlockEntity sign)) {
				continue;
			}
			SignText text = sign.getText(SignTextSlot.FRONT);
			List<Component> lines = text.getMessages(false);
			String head = lines.getFirst().getString().toLowerCase(Locale.ROOT);
			if (!head.contains("fallen") && !head.contains("memorial") && !head.contains("in memory")) {
				continue;
			}
			List<Component> out = new ArrayList<>(lines);
			boolean wrote = false;
			for (int i = 1; i < out.size() && !toWrite.isEmpty(); i++) {
				if (out.get(i).getString().isBlank()) {
					out.set(i, Component.literal(toWrite.removeFirst()));
					wrote = true;
				}
			}
			if (wrote) {
				sign.setText(new SignText(out, out, text.getColor() == null ? DyeColor.BLACK : text.getColor(), text.hasGlowingText()), SignTextSlot.FRONT);
				level.sendBlockUpdated(p, level.getBlockState(p), level.getBlockState(p), 3);
			}
		}
	}

	/** The fallen of {@code order}'s tavern. */
	static List<String> fallen(MinecraftServer server, String order) {
		return Factions.level(server).getAttachedOrElse(FALLEN, Map.<String, List<String>>of()).getOrDefault(order, List.of());
	}
}
