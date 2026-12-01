package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.conczin.mca.entity.VillagerEntityMCA;
import net.conczin.mca.entity.ai.relationship.Gender;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.behavior.BehaviorUtils;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;
import com.jaymoskingdoms.money.Money;

/**
 * Andy (2026-12-01): "places like the dungeons and taverns taverns should have various adventurers of all heritages and a
 * temporary alliance forms, so you can find them eating and speaking and you can find companions to recruit from them".
 * <p>
 * A Dungeons and Taverns tavern ({@link #TAVERNS}) a player comes near has a company of adventurers in it, no two of one
 * blood, goblins and orcs among them; a realm's tavern and a wayside inn a few ({@link #FEW}). They sit together, eat and
 * talk. While they're under that roof none of them, nor anyone else there, lifts a hand against another ({@link #spares}),
 * whatever their peoples make of each other; what attacks one has all of them to deal with, and so has a player who does.
 * They are {@link Drifters}: an empty hand has a word with one, and they come along for their price, or for nothing once
 * you've come to know each other ({@link #KNOWN}). Those taken on or killed are made up for in time ({@link #REFILL}).
 */
public final class Adventurers {
	static final TagKey<Structure> TAVERNS = TagKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath("nova_structures", "taverns"));
	/** How many: a great tavern's company, a realm's tavern's or an inn's. How long till lost ones are made up for (ticks). */
	static final int MANY = 5, MANY_MORE = 2, FEW = 2;
	static final long REFILL = 72000L;
	/** How often taverns near players are looked for (ticks), and how near (chunks; blocks for a realm's). */
	static final int LOOK_EVERY = 100, CHUNKS = 3, NEAR = 64;
	/** At a table: so many, this far round it. How long they sit, and stretch their legs (ticks). */
	static final int TABLE = 3, TABLE_REACH = 2;
	static final int SIT = 1200, STROLL = 300;
	/** The truce holds this far from where they sit; a fight is joined from this far; a blow is remembered this long (ticks). */
	static final double TRUCE = 24.0, FIGHT = 16.0, REACH = 2.4;
	static final int STRUCK = 300, BLOW_EVERY = 20;
	static final double RUN = 1.0;
	/** They talk this often (ticks, and up to so much more), heard this far; the answer comes this long after. */
	static final int TALK = 160, TALK_MORE = 200, ANSWER = 70, LINES = 16, ANSWERS = 8;
	static final double HEARD = 12.0;
	/** One in so many looks, one of them eats something. */
	static final int EAT_ONE_IN = 40;
	/** Talks (one a day) after which one comes along for nothing. */
	static final int KNOWN = 3;
	private static final List<Item> FOOD = List.of(Items.BREAD, Items.COOKED_BEEF, Items.COOKED_MUTTON, Items.COOKED_CHICKEN, Items.BAKED_POTATO, Items.PUMPKIN_PIE);
	private static final String[] CLOTHES = {"archer", "fletcher", "leatherworker", "cartographer", "guard", "miner", "weaponsmith", "fisherman"};

	/** On an adventurer: the middle of the table they sit at, and their place by it. */
	public record Place(BlockPos table, BlockPos seat) {
		static final Codec<Place> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("table").forGetter(Place::table), BlockPos.CODEC.fieldOf("seat").forGetter(Place::seat)).apply(i, Place::new));
	}

	public static final AttachmentType<Place> PLACE = AttachmentRegistry.create(JaymosKingdoms.id("adventurer"), builder -> builder.persistent(Place.CODEC));
	/** On an adventurer: "player: talks * 100000 + the day of the last". */
	static final AttachmentType<Map<String, Long>> TALKED = AttachmentRegistry.create(JaymosKingdoms.id("adventurer_talks"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));
	/** On a level: each tavern that has had its company, and when it's next made up. */
	static final AttachmentType<Map<String, Long>> SEEN = AttachmentRegistry.create(JaymosKingdoms.id("adventurer_taverns"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.LONG)));

	private static final Set<Villager> LOADED = Collections.newSetFromMap(new IdentityHashMap<>());
	/** Who is fighting whom (the foe's id); when each may strike next; when each gets up or sits down again; when each table talks next. */
	private static final Map<UUID, UUID> FOES = new HashMap<>();
	private static final Map<UUID, Long> BLOWS = new HashMap<>(), MOVES = new HashMap<>();
	private static final Map<BlockPos, Long> TALKS = new HashMap<>();
	/** The answer due at a table: from whom, when. */
	private record Due(UUID who, long at) {
	}

	private static final Map<BlockPos, Due> ANSWERS_DUE = new HashMap<>();

	private Adventurers() {
	}

	/** From {@link McaCompat}: only with MCA. */
	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Villager v && v.hasAttached(PLACE)) {
				LOADED.add(v);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Villager v) {
				LOADED.remove(v);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Adventurers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			LOADED.clear();
			FOES.clear();
			BLOWS.clear();
			MOVES.clear();
			TALKS.clear();
			ANSWERS_DUE.clear();
			SAT.clear();
		});
		Identifier first = JaymosKingdoms.id("adventurer_talk");
		UseEntityCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(first, (player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND || sp.isSpectator() || sp.isShiftKeyDown() || !sp.getMainHandItem().isEmpty()
				|| !(entity instanceof VillagerEntityMCA v) || !is(v) || Downed.isDowned(v) || PowersCompat.outOfPlay(sp) || FOES.containsKey(v.getUUID())) {
				return InteractionResult.PASS;
			}
			greet(sp, v);
			return InteractionResult.SUCCESS;
		});
	}

	/** {@code e} is an adventurer at a tavern, not yet taken on. */
	static boolean is(LivingEntity e) {
		return e.hasAttached(PLACE) && e.hasAttached(Drifters.DRIFTER);
	}

	// ---- the truce -----------------------------------------------------------------------------------------------

	/**
	 * Under a tavern's roof (from {@code ThrallTargetMixin}): {@code attacker} leaves {@code target} be, one of them an adventurer
	 * at their place. Not one that has just been struck by the other, nor a monster, nor anyone the company is fighting.
	 */
	public static boolean spares(LivingEntity attacker, LivingEntity target) {
		if (!(attacker instanceof Mob mob) || !is(attacker) && !is(target)) {
			return false;
		}
		Place place = is(target) ? target.getAttached(PLACE) : attacker.getAttached(PLACE);
		if (place == null || !place.table().closerToCenterThan(attacker.position(), TRUCE) || !place.table().closerToCenterThan(target.position(), TRUCE)
			|| mob.getLastHurtByMob() == target && mob.tickCount - mob.getLastHurtByMobTimestamp() < STRUCK || FOES.containsValue(target.getUUID())
			|| FOES.containsValue(attacker.getUUID())) {
			return false;
		}
		// (one of theirs counts whatever they are: a goblin or an orc is a monster to most)
		return (is(attacker) || person(attacker)) && (is(target) || person(target));
	}

	/** Someone who could keep a truce: a villager, a settlement's or a camp's folk, a golem, an illager, a player. */
	private static boolean person(LivingEntity e) {
		return e instanceof Villager || e instanceof Folk || e instanceof net.minecraft.world.entity.animal.golem.IronGolem || e instanceof ServerPlayer
			|| e instanceof net.minecraft.world.entity.monster.illager.AbstractIllager;
	}

	/** {@code mob} is in a fight of the company's: {@link #tick} moves it, and its brain waits ({@link Workers#step}). */
	static boolean brainStep(Mob mob) {
		return FOES.containsKey(mob.getUUID());
	}

	/** Whoever is at one of {@code v}'s company, or about to be: a monster after someone under their roof, or anyone who has struck one of them. */
	private static @Nullable LivingEntity foe(ServerLevel level, Villager v) {
		LivingEntity best = null;
		double bestD = FIGHT * FIGHT;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(FIGHT), x -> x.isAlive() && x != v && !is(x) && !Downed.isDowned(x))) {
			boolean struck = v.getLastHurtByMob() == e && v.tickCount - v.getLastHurtByMobTimestamp() < STRUCK
				|| e.getLastHurtMob() instanceof LivingEntity hurt && is(hurt) && e.tickCount - e.getLastHurtMobTimestamp() < STRUCK;
			boolean after = e instanceof Enemy && !(e instanceof Villager) && e instanceof Mob m && m.getTarget() instanceof LivingEntity t && (is(t) || t instanceof ServerPlayer);
			double d = e.distanceToSqr(v);
			if ((struck || after) && d < bestD && !(e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator()))) {
				bestD = d;
				best = e;
			}
		}
		return best;
	}

	private static void fight(ServerLevel level, Villager v, LivingEntity foe, long now) {
		GroundSeats.standUp(v);
		v.getLookControl().setLookAt(foe, 30.0F, 30.0F);
		double reach = REACH + foe.getBbWidth() / 2.0;
		if (v.distanceToSqr(foe) > reach * reach) {
			v.getNavigation().moveTo(foe, RUN);
			return;
		}
		if (now >= BLOWS.getOrDefault(v.getUUID(), 0L)) {
			BLOWS.put(v.getUUID(), now + BLOW_EVERY);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			foe.hurtServer(level, level.damageSources().mobAttack(v), Math.max(2.0F, (float)v.getAttributeValue(Attributes.ATTACK_DAMAGE)));
		}
	}

	// ---- at the table --------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		int tick = server.getTickCount();
		if (tick % LOOK_EVERY == 11) {
			for (ServerLevel level : server.getAllLevels()) {
				look(level);
			}
		}
		if (tick % 5 != 0) {
			return;
		}
		for (Villager v : List.copyOf(LOADED)) {
			if (!v.isAlive() || v.isRemoved() || !(v.level() instanceof ServerLevel level)) {
				LOADED.remove(v);
				FOES.remove(v.getUUID());
				continue;
			}
			if (!is(v)) {
				// (taken on: their own from here)
				GroundSeats.standUp(v);
				v.removeAttached(PLACE);
				LOADED.remove(v);
				FOES.remove(v.getUUID());
				continue;
			}
			if (Downed.isDowned(v) || PowersCompat.carried(v)) {
				FOES.remove(v.getUUID());
				continue;
			}
			long now = level.getGameTime();
			LivingEntity foe = tick % 10 == 0 || FOES.containsKey(v.getUUID()) ? foe(level, v) : null;
			if (foe != null) {
				FOES.put(v.getUUID(), foe.getUUID());
				fight(level, v, foe, now);
				continue;
			}
			if (FOES.remove(v.getUUID()) != null) {
				v.getNavigation().stop();
			}
			if (tick % 20 == 0 && !v.isSleeping() && !McaCompat.busy(v)) {
				table(level, v, now);
			}
		}
	}

	private static void table(ServerLevel level, Villager v, long now) {
		Place place = v.getAttached(PLACE);
		long move = MOVES.computeIfAbsent(v.getUUID(), id -> now + SIT + v.getRandom().nextInt(SIT));
		Vec3 table = Vec3.atBottomCenterOf(place.table());
		if (GroundSeats.sitting(v)) {
			if (now > move) {
				GroundSeats.standUp(v);
				MOVES.put(v.getUUID(), now + STROLL + v.getRandom().nextInt(STROLL));
				return;
			}
			v.getLookControl().setLookAt(table.x, table.y + 1.0, table.z);
			if (v.getRandom().nextInt(EAT_ONE_IN) == 0 && !HandedFood.eating(v)) {
				HandedFood.eat(v, new ItemStack(FOOD.get(v.getRandom().nextInt(FOOD.size()))));
			}
			talk(level, place.table(), now);
			return;
		}
		if (now < move && MOVES.getOrDefault(v.getUUID(), 0L) - now <= STROLL * 2L && v.position().distanceToSqr(table) < TRUCE * TRUCE && sat(v)) {
			// stretching their legs
			return;
		}
		Vec3 seat = Vec3.atBottomCenterOf(place.seat());
		if (v.position().distanceToSqr(seat) > 1.5 * 1.5) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, place.seat(), 0.5F, 0);
			return;
		}
		if (GroundSeats.sitDown(v, table)) {
			SAT.add(v.getUUID());
			MOVES.put(v.getUUID(), now + SIT + v.getRandom().nextInt(SIT));
		}
	}

	/** Who has sat down at all yet (a newcomer goes straight to their place). */
	private static final Set<UUID> SAT = new HashSet<>();

	private static boolean sat(Villager v) {
		return SAT.contains(v.getUUID());
	}

	/** Those at {@code table} talk among themselves: one speaks, and another has something to say to it. */
	private static void talk(ServerLevel level, BlockPos table, long now) {
		List<Villager> there = new ArrayList<>();
		for (Villager v : LOADED) {
			if (v.level() == level && GroundSeats.sitting(v) && v.getAttached(PLACE) instanceof Place p && p.table().equals(table)) {
				there.add(v);
			}
		}
		Due due = ANSWERS_DUE.get(table);
		if (due != null && now >= due.at()) {
			ANSWERS_DUE.remove(table);
			for (Villager v : there) {
				if (v.getUUID().equals(due.who())) {
					say(level, v, "answer." + v.getRandom().nextInt(ANSWERS));
				}
			}
		}
		RandomSource random = level.getRandom();
		if (there.size() < 2 || now < TALKS.computeIfAbsent(table, t -> now + random.nextInt(TALK))
			|| !level.hasNearbyAlivePlayer(table.getX(), table.getY(), table.getZ(), HEARD * 2.0)) {
			return;
		}
		TALKS.put(table, now + TALK + random.nextInt(TALK_MORE));
		Collections.shuffle(there, new java.util.Random(random.nextLong()));
		Villager a = there.get(0), b = there.get(1);
		// (often of where the other hails from)
		Heritage.Kind other = VillagerHeritage.of(b);
		if (other != null && random.nextInt(3) == 0) {
			Speech.say(level, a, Component.translatable("adventurer.jaymoskingdoms.blood." + random.nextInt(4), heritage(other)), Speech.WHITE, HEARD);
		} else {
			say(level, a, "talk." + random.nextInt(LINES));
		}
		ANSWERS_DUE.put(table, new Due(b.getUUID(), now + ANSWER));
	}

	private static void say(ServerLevel level, Villager v, String key) {
		Speech.say(level, v, Component.translatable("adventurer.jaymoskingdoms." + key), Speech.WHITE, HEARD);
	}

	private static Component heritage(Heritage.Kind kind) {
		return Component.translatable("heritage.jaymoskingdoms." + kind.key());
	}

	// ---- who is there --------------------------------------------------------------------------------------------

	private static void look(ServerLevel level) {
		Registry<Structure> structures = level.registryAccess().lookupOrThrow(Registries.STRUCTURE);
		Set<String> done = new HashSet<>();
		for (ServerPlayer player : level.players()) {
			int cx = player.getBlockX() >> 4, cz = player.getBlockZ() >> 4;
			for (int x = cx - CHUNKS; x <= cx + CHUNKS; x++) {
				for (int z = cz - CHUNKS; z <= cz + CHUNKS; z++) {
					if (!level.hasChunk(x, z)) {
						continue;
					}
					for (StructureStart start : level.structureManager().startsForStructure(x, z, s -> structures.wrapAsHolder(s).is(TAVERNS))) {
						String key = "s" + start.getChunkPos().x() + "," + start.getChunkPos().z();
						if (start.isValid() && done.add(key) && !start.getPieces().isEmpty()) {
							// (the tavern itself, its first pieces: not the pens and the trees about it)
							fill(level, key, house(start), MANY + Math.floorMod(key.hashCode(), MANY_MORE + 1));
						}
					}
				}
			}
			if (level == Factions.level(level.getServer())) {
				Faction f = Factions.around(level.getServer(), level, player.blockPosition(), NEAR);
				if (f != null && !f.fallen() && f.type() != FactionType.BARBARIAN) {
					for (Meals.Eatery e : Meals.eateries(level, f)) {
						if (e.tavern() && e.counter().closerThan(player.blockPosition(), NEAR) && done.add("t" + e.counter().asLong())) {
							fill(level, "t" + e.counter().asLong(), BoundingBox.fromCorners(e.built().min(), e.built().top()), FEW);
						}
					}
				}
				for (WaysideInns.Inn inn : level.getAttachedOrElse(WaysideInns.INNS, Map.<String, WaysideInns.Inn>of()).values()) {
					if (inn.at() != Roads.NONE && BlockPos.of(inn.at()).closerThan(player.blockPosition(), NEAR) && done.add("i" + inn.at())) {
						fill(level, "i" + inn.at(), BoundingBox.fromCorners(BlockPos.of(inn.at()).offset(-6, -1, -6), BlockPos.of(inn.at()).offset(6, 4, 6)), FEW);
					}
				}
			}
		}
	}

	/** The box of the biggest of {@code start}'s pieces: the house. */
	private static BoundingBox house(StructureStart start) {
		BoundingBox best = null;
		for (var piece : start.getPieces()) {
			BoundingBox b = piece.getBoundingBox();
			if (best == null || (long)b.getXSpan() * b.getZSpan() * b.getYSpan() > (long)best.getXSpan() * best.getZSpan() * best.getYSpan()) {
				best = b;
			}
		}
		return best;
	}

	/** Tavern {@code key}'s company, if it's due: as many of {@code most} as are missing, each of a blood not there yet. */
	private static void fill(ServerLevel level, String key, BoundingBox house, int most) {
		long now = level.getGameTime();
		if (now < level.getAttachedOrElse(SEEN, Map.<String, Long>of()).getOrDefault(key, 0L)
			|| !Loaded.made(level, house.minX(), house.minZ(), house.maxX(), house.maxZ()) || !level.isPositionEntityTicking(house.getCenter())) {
			return;
		}
		Set<Heritage.Kind> there = EnumSet.noneOf(Heritage.Kind.class);
		int count = 0;
		for (Villager v : level.getEntitiesOfClass(Villager.class, net.minecraft.world.phys.AABB.of(house).inflate(TRUCE), Adventurers::is)) {
			count++;
			Heritage.Kind k = VillagerHeritage.of(v);
			if (k != null) {
				there.add(k);
			}
		}
		List<Heritage.Kind> kinds = new ArrayList<>(List.of(Heritage.Kind.values()));
		kinds.removeAll(there);
		RandomSource random = level.getRandom();
		Collections.shuffle(kinds, new java.util.Random(random.nextLong()));
		List<BlockPos> floor = floor(level, house);
		int made = 0;
		while (count < most && !kinds.isEmpty() && !floor.isEmpty()) {
			// a table: an open spot of the floor, and places round it
			BlockPos table = floor.get(random.nextInt(floor.size()));
			List<BlockPos> seats = new ArrayList<>(floor.stream().filter(p -> !p.equals(table) && p.getY() == table.getY()
				&& Math.abs(p.getX() - table.getX()) <= TABLE_REACH && Math.abs(p.getZ() - table.getZ()) <= TABLE_REACH).toList());
			Collections.shuffle(seats, new java.util.Random(random.nextLong()));
			floor.remove(table);
			for (int i = 0; i < Math.min(TABLE, seats.size()) && count < most && !kinds.isEmpty(); i++) {
				floor.remove(seats.get(i));
				if (make(level, table, seats.get(i), kinds.removeLast(), now)) {
					count++;
					made++;
				}
			}
		}
		if (made == 0 && count < most) {
			// (nowhere to sit in it as it is now: looked at again after a while)
			JaymosKingdoms.LOGGER.debug("No room for adventurers in the tavern at {}", house.getCenter());
		}
		Map<String, Long> seen = new HashMap<>(level.getAttachedOrElse(SEEN, Map.of()));
		seen.put(key, now + (made == 0 && count < most ? REFILL / 12L : REFILL));
		level.setAttached(SEEN, Map.copyOf(seen));
	}

	/** Where one could sit in {@code house}: standing room under a roof. */
	private static List<BlockPos> floor(ServerLevel level, BoundingBox house) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(house.minX() + 1, house.minY() + 1, house.minZ() + 1, house.maxX() - 1, house.maxY() - 2, house.maxZ() - 1)) {
			BlockPos under = p.below();
			if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && !level.canSeeSky(p)
				&& level.getBlockState(under).isFaceSturdy(level, under, net.minecraft.core.Direction.UP) && level.getMaxLocalRawBrightness(p) > 4) {
				out.add(p.immutable());
			}
		}
		return out;
	}

	private static boolean make(ServerLevel level, BlockPos table, BlockPos seat, Heritage.Kind kind, long now) {
		RandomSource random = level.getRandom();
		float r = random.nextFloat();
		VillagerEntityMCA v = Drifters.make(level, Vec3.atBottomCenterOf(seat), null, r < 0.15F ? Veterans.KNIGHT : r < 0.7F ? Veterans.VETERAN : Veterans.GREEN, now);
		if (v == null) {
			return false;
		}
		v.setClothes("mca:skins/clothing/normal/" + (v.getGenetics().getGender() == Gender.FEMALE ? "female" : "male") + "/" + CLOTHES[random.nextInt(CLOTHES.length)]
			+ "/0.png");
		VillagerHeritage.born(v, kind, null);
		v.setAttached(PLACE, new Place(table, seat));
		// (they stay for whoever comes: they don't move along as a drifter on the road does)
		v.setAttached(Drifters.DRIFTER, Long.MAX_VALUE / 2);
		v.setPersistenceRequired();
		v.setHomeTo(table, 12);
		LOADED.add(v);
		return true;
	}

	// ---- a word with one -------------------------------------------------------------------------------------------

	private static int talks(Villager v, ServerPlayer player) {
		return (int)(v.getAttachedOrElse(TALKED, Map.<String, Long>of()).getOrDefault(player.getStringUUID(), 0L) / 100000L);
	}

	private static void greet(ServerPlayer player, VillagerEntityMCA v) {
		v.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Heritage.Kind kind = VillagerHeritage.of(v);
		int talks = talks(v, player);
		Component words = Component.translatable("adventurer.jaymoskingdoms.greet." + (talks >= KNOWN ? "friend" : talks > 0 ? "known" : "new." + v.getRandom().nextInt(4)),
			kind == null ? Component.empty() : heritage(kind));
		long today = v.level().getOverworldClockTime() / 24000L;
		Map<String, Long> all = v.getAttachedOrElse(TALKED, Map.of());
		long had = all.getOrDefault(player.getStringUUID(), 0L);
		boolean fresh = had == 0L || had % 100000L != today % 100000L;
		int price = Veterans.price(v);
		List<Menus.Choice> choices = new ArrayList<>();
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.story"), fresh, p -> story(p, v, today)));
		if (talks >= KNOWN) {
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.friend"), p -> join(p, v, 0)));
		} else {
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.hire", Money.text(player, Money.worth(price))),
				Money.canPay(player, Money.worth(price)), p -> join(p, v, price)));
		}
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.leave"), p -> {
		}));
		Menus.ask(player, v, words, choices);
	}

	private static void story(ServerPlayer player, VillagerEntityMCA v, long today) {
		if (!is(v) || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		Map<String, Long> all = new HashMap<>(v.getAttachedOrElse(TALKED, Map.of()));
		long n = all.getOrDefault(player.getStringUUID(), 0L) / 100000L + 1L;
		all.put(player.getStringUUID(), n * 100000L + today % 100000L);
		v.setAttached(TALKED, Map.copyOf(all));
		McaCompat.hearts(v, player, 3);
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.story." + Veterans.grade(v) + "." + (n - 1L) % 3L), Speech.WHITE);
	}

	private static void join(ServerPlayer player, VillagerEntityMCA v, int price) {
		if (!is(v) || !v.isAlive() || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		if (price > 0) {
			if (!Money.canPay(player, Money.worth(price))) {
				return;
			}
			Money.charge(player, Money.worth(price));
		}
		GroundSeats.standUp(v);
		v.clearHome();
		Drifters.takeOn(level, player, v, price);
		v.removeAttached(PLACE);
		LOADED.remove(v);
		McaCompat.follow(v, player);
		// the company sees one of its own off
		for (Villager other : List.copyOf(LOADED)) {
			if (other.level() == level && is(other) && other.distanceToSqr(v) < HEARD * HEARD) {
				say(level, other, "farewell." + level.getRandom().nextInt(4));
				break;
			}
		}
	}
}
