package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.pathing.OffRoofs;
import com.jaymoskingdoms.player.skills.Classes;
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
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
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
 * blood, goblins and orcs among them; an adventurers' lodge a bigger one ({@link #LODGE}, {@link TavernLodges}); a realm's
 * tavern and a wayside inn a few ({@link #FEW}). They sit together, eat and
 * talk. While they're under that roof none of them, nor anyone else there, lifts a hand against another ({@link #spares}),
 * whatever their peoples make of each other; what attacks one has all of them to deal with, and so has a player who does.
 * They are {@link Drifters}: an empty hand has a word with one, and they come along for their price, or for nothing once
 * you've come to know each other ({@link #KNOWN}). Those taken on or killed are made up for in time ({@link #REFILL}).
 * <p>
 * Andy (2026-12-01): they "leave to go back to their adventures, cycling new characters through constantly". Each stays a
 * while ({@link #STAY}), takes their leave and walks off, and another comes in off the road in their place. Their classes and
 * levels are {@link AdventurerClasses}', what they eat and hunt {@link Taverns}'.
 */
public final class Adventurers {
	static final TagKey<Structure> TAVERNS = TagKey.create(Registries.STRUCTURE, Identifier.fromNamespaceAndPath("nova_structures", "taverns"));
	/** How many: a great tavern's company, a realm's tavern's or an inn's. How long till lost ones are made up for (ticks). */
	static final int MANY = 5, MANY_MORE = 2, FEW = 2;
	/** An adventurers' lodge's company ({@link TavernLodges}: the bigger companies), and up to so many more. */
	static final int LODGE = 8, LODGE_MORE = 2;
	/**
	 * Andy's Taverns &amp; Adventurers pick h2: a realm's tavern and a lodge hold about one for every {@link #PER_SEAT} chairs,
	 * up to {@link #BIGGEST} (their few, or the lodge's number, at least). D&amp;T taverns and inns keep theirs.
	 */
	static final int PER_SEAT = 2, BIGGEST = 12;
	/** Those inside come to the door for a newcomer within this far of their table, and this many of them; more for a homecoming. */
	static final double WELCOME_AT = 7.0, WELCOMED_BY = 24.0;
	static final int WELCOMERS = 2, WELCOMERS_HOME = 4;
	/** A rumour's price (emeralds' worth); from the rumour-teller in a map room ({@link TavernRooms}). */
	static final int RUMOUR = 4, RUMOUR_TOLD = 2;
	static final long REFILL = 4800L;
	/** How long one stays before going back to their adventures (ticks: half a day, and up to a day and a half more); one you've talked to, this much longer. */
	static final int STAY = 12000, STAY_MORE = 36000, STAY_TALKED = 24000;
	/** A newcomer sets out this far from the house; one leaving is gone this far off and out of sight, or after this long (ticks). */
	static final int FROM = 26;
	static final double GONE = 40.0;
	static final int LEAVING = 1200;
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
	/** Talks (one a day) after which one comes along for nothing. */
	static final int KNOWN = 2;
	private static final String[] CLOTHES = {"archer", "fletcher", "leatherworker", "cartographer", "guard", "miner", "weaponsmith", "fisherman"};

	/** On an adventurer: the middle of the table they sit at, and their place by it. */
	public record Place(BlockPos table, BlockPos seat) {
		static final Codec<Place> CODEC = RecordCodecBuilder.create(i -> i.group(
			BlockPos.CODEC.fieldOf("table").forGetter(Place::table), BlockPos.CODEC.fieldOf("seat").forGetter(Place::seat)).apply(i, Place::new));
	}

	public static final AttachmentType<Place> PLACE = AttachmentRegistry.create(JaymosKingdoms.id("adventurer"), builder -> builder.persistent(Place.CODEC));
	/** On an adventurer: when they go back to their adventures (game time). */
	static final AttachmentType<Long> LEAVES = AttachmentRegistry.create(JaymosKingdoms.id("adventurer_leaves"), builder -> builder.persistent(Codec.LONG));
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
			GOING.clear();
			NEW.clear();
		});
		Identifier first = JaymosKingdoms.id("adventurer_talk");
		UseEntityCallback.EVENT.addPhaseOrdering(first, Event.DEFAULT_PHASE);
		UseEntityCallback.EVENT.register(first, (player, level, hand, entity, hit) -> {
			if (!(player instanceof ServerPlayer sp) || hand != InteractionHand.MAIN_HAND || sp.isSpectator() || sp.isShiftKeyDown() || !sp.getMainHandItem().isEmpty() && !sp.getMainHandItem().is(GuildRank.MARK)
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
		return FOES.containsKey(mob.getUUID()) || GOING.containsKey(mob.getUUID()) || Taverns.busy(mob) || mob instanceof Villager v && TavernTrips.out(v);
	}

	/** Whoever is at one of {@code v}'s company, or about to be: a monster after someone under their roof, or anyone who has struck one of them. */
	private static @Nullable LivingEntity foe(ServerLevel level, Villager v) {
		LivingEntity best = null;
		double bestD = FIGHT * FIGHT;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, v.getBoundingBox().inflate(FIGHT), x -> x.isAlive() && x != v && !is(x) && !Downed.isDowned(x))) {
			boolean struck = (v.getLastHurtByMob() == e && v.tickCount - v.getLastHurtByMobTimestamp() < STRUCK
				|| e.getLastHurtMob() instanceof LivingEntity hurt && is(hurt) && e.tickCount - e.getLastHurtMobTimestamp() < STRUCK
					&& !TavernLife.brawlingBarehanded(e, hurt))
				&& !TavernLife.brawlingBarehanded(e, v);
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
		AdventurerClasses.act(level, v, foe);
		double reach = REACH + foe.getBbWidth() / 2.0;
		if (v.distanceToSqr(foe) > reach * reach) {
			v.getNavigation().moveTo(foe, RUN);
			return;
		}
		if (BetterCombatBridge.fight(v, foe, true)) {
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
				Taverns.forget(v);
				GOING.remove(v.getUUID());
				v.removeAttached(PLACE);
				LOADED.remove(v);
				FOES.remove(v.getUUID());
				continue;
			}
			if (Downed.isDowned(v) || PowersCompat.carried(v) || TavernTrips.out(v) || TavernTrips.led(v)) {
				// (or a member of a player's guild setting out on a trip, or following them: TavernTrips)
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
			if (Hunters.busy(v) || Taverns.busy(v) || TavernRooms.resting(v) || tick % 20 == 0 && TavernMembers.bedtime(level, v) || v.isSleeping() && TavernMembers.is(v)) {
				continue;
			}
			if (tick % 20 == 0 && leave(level, v, now)) {
				continue;
			}
			if (tick % 20 == 0 && !v.isSleeping() && !McaCompat.busy(v)) {
				table(level, v, now);
			}
		}
	}

	private static void table(ServerLevel level, Villager v, long now) {
		Place place = v.getAttached(PLACE);
		if (NEW.contains(v.getUUID()) && v.position().distanceToSqr(Vec3.atCenterOf(place.table())) < WELCOME_AT * WELCOME_AT) {
			NEW.remove(v.getUUID());
			welcome(level, v, false);
		}
		// the rumour-teller keeps the map room by day (TavernRooms)
		Vec3 post = TavernRooms.post(level, v);
		if (post != null) {
			GroundSeats.standUp(v);
			if (v.position().distanceToSqr(post) > 1.5 * 1.5) {
				BehaviorUtils.setWalkAndLookTargetMemories(v, BlockPos.containing(post), 0.5F, 0);
				return;
			}
			BlockPos lectern = TavernRooms.lectern(level, v);
			if (lectern != null) {
				v.getLookControl().setLookAt(lectern.getX() + 0.5, lectern.getY() + 1.0, lectern.getZ() + 0.5);
			}
			return;
		}
		long move = MOVES.computeIfAbsent(v.getUUID(), id -> now + SIT + v.getRandom().nextInt(SIT));
		Vec3 table = Vec3.atBottomCenterOf(place.table());
		if (GroundSeats.sitting(v)) {
			if (now > move) {
				GroundSeats.standUp(v);
				MOVES.put(v.getUUID(), now + STROLL + v.getRandom().nextInt(STROLL));
				return;
			}
			v.getLookControl().setLookAt(table.x, table.y + 1.0, table.z);
			talk(level, place.table(), now);
			return;
		}
		if (now < move && MOVES.getOrDefault(v.getUUID(), 0L) - now <= STROLL * 2L && v.position().distanceToSqr(table) < TRUCE * TRUCE && sat(v)) {
			// stretching their legs
			return;
		}
		Vec3 seat = Vec3.atBottomCenterOf(place.seat());
		if (v.position().distanceToSqr(seat) > 1.9 * 1.9) {
			BehaviorUtils.setWalkAndLookTargetMemories(v, place.seat(), 0.5F, 0);
			return;
		}
		BlockState chair = level.getBlockState(place.seat());
		boolean stair = chair.getBlock() instanceof StairBlock;
		if (stair ? !OffRoofs.onRoof(level, place.seat()) && GroundSeats.sitOn(v, place.seat(), 0.5, chair.getValue(StairBlock.FACING).getOpposite().toYRot()) : GroundSeats.sitDown(v, table)) {
			SAT.add(v.getUUID());
			MOVES.put(v.getUUID(), now + SIT + v.getRandom().nextInt(SIT));
		}
	}

	/** Newcomers off the road who haven't come in yet. */
	private static final Set<UUID> NEW = new HashSet<>();

	/** {@code v} comes in to their seat now (the supper bell: {@link Taverns}). */
	static void toTable(Villager v, long now) {
		if (is(v) && !Hunters.busy(v) && !leaving(v) && !fighting(v)) {
			MOVES.put(v.getUUID(), now + SIT + v.getRandom().nextInt(SIT));
		}
	}

	/**
	 * Andy's Taverns &amp; Adventurers pick h3: those of the company nearest {@code comer} get up, go to meet them and call out
	 * (speech bubbles), then go back to their seats; a newcomer off the road says hello. {@code home}: one of their own back
	 * from the hunt (or, later, a party back from a trip), and more of them come out for it.
	 */
	static void welcome(ServerLevel level, Villager comer, boolean home) {
		long now = level.getGameTime();
		List<Villager> by = new ArrayList<>();
		for (Villager v : LOADED) {
			if (v != comer && v.level() == level && v.isAlive() && is(v) && !v.isSleeping() && !Downed.isDowned(v) && !fighting(v) && !leaving(v)
				&& !Hunters.busy(v) && !Taverns.busy(v) && !McaCompat.busy(v) && v.distanceToSqr(comer) < WELCOMED_BY * WELCOMED_BY) {
				by.add(v);
			}
		}
		by.sort(java.util.Comparator.comparingDouble(v -> v.distanceToSqr(comer)));
		RandomSource random = level.getRandom();
		int most = home ? WELCOMERS_HOME : WELCOMERS;
		for (int i = 0; i < Math.min(most, by.size()); i++) {
			Villager v = by.get(i);
			GroundSeats.standUp(v);
			// (a stretch of the legs: back to their seat after it)
			MOVES.put(v.getUUID(), now + STROLL);
			SAT.add(v.getUUID());
			BehaviorUtils.setWalkAndLookTargetMemories(v, comer, 0.55F, 2);
			v.getLookControl().setLookAt(comer, 30.0F, 30.0F);
			v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			if (i < 2) {
				say(level, v, "welcome." + (home ? "home." : "new.") + random.nextInt(4));
			}
		}
		if (!home && !by.isEmpty()) {
			say(level, comer, "arrive." + random.nextInt(4));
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
		talkRound(level, table, there, now);
	}

	/** As {@link #talk}, those {@code there} round {@code table} (or the yard's fire: {@link Taverns}). */
	static void talkRound(ServerLevel level, BlockPos table, List<Villager> all, long now) {
		List<Villager> there = new ArrayList<>(all);
		there.removeIf(v -> !GroundSeats.sitting(v));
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
					// (only chunks made and loaded, start chunks too: hasChunk is also true of a chunk still being made, and
					// the vanilla startsForStructure loads or makes each tavern's start chunk on the server thread)
					for (StructureStart start : Loaded.startsForStructure(level, x, z,
						s -> structures.wrapAsHolder(s).is(TAVERNS) || structures.wrapAsHolder(s).is(TavernLodges.TAG))) {
						// (an adventurers' lodge, one piece, holds a bigger company: TavernLodges)
						boolean lodge = structures.wrapAsHolder(start.getStructure()).is(TavernLodges.TAG);
						String key = (lodge ? "g" : "s") + start.getChunkPos().x() + "," + start.getChunkPos().z();
						if (start.isValid() && done.add(key) && !start.getPieces().isEmpty()) {
							if (lodge) {
								GuildHouses.hangLodge(level, start);
							}
							// (the tavern itself, its first pieces: not the pens and the trees about it)
							fill(level, key, house(start), lodge ? LODGE + Math.floorMod(key.hashCode(), LODGE_MORE + 1)
								: MANY + Math.floorMod(key.hashCode(), MANY_MORE + 1), lodge);
						}
					}
				}
			}
			if (level == Factions.level(level.getServer())) {
				Faction f = Factions.around(level.getServer(), level, player.blockPosition(), NEAR);
				if (f != null && !f.fallen() && f.type() != FactionType.BARBARIAN) {
					for (Meals.Eatery e : Meals.eateries(level, f)) {
						if (e.tavern() && e.counter().closerThan(player.blockPosition(), NEAR) && done.add("t" + e.counter().asLong())) {
							GuildHouses.hang(level, f, e.built());
							fill(level, "t" + e.counter().asLong(), BoundingBox.fromCorners(e.built().min(), e.built().top()), FEW, true);
						}
					}
				}
				for (WaysideInns.Inn inn : level.getAttachedOrElse(WaysideInns.INNS, Map.<String, WaysideInns.Inn>of()).values()) {
					if (inn.at() != Roads.NONE && BlockPos.of(inn.at()).closerThan(player.blockPosition(), NEAR) && done.add("i" + inn.at())) {
						fill(level, "i" + inn.at(), BoundingBox.fromCorners(BlockPos.of(inn.at()).offset(-6, -1, -6), BlockPos.of(inn.at()).offset(6, 4, 6)), FEW, false);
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

	/**
	 * Tavern {@code key}'s company, if it's due: as many of {@code most} as are missing, each of a blood not there yet; with
	 * {@code bySeats}, as many as the house's chairs hold ({@link #PER_SEAT}) if that's more. A bigger company's door sees
	 * more comings and goings: one comes in off the road that much sooner.
	 */
	private static void fill(ServerLevel level, String key, BoundingBox house, int most, boolean bySeats) {
		long now = level.getGameTime();
		Taverns.known(level, key, house);
		if (now < level.getAttachedOrElse(SEEN, Map.<String, Long>of()).getOrDefault(key, 0L)
			|| !Loaded.made(level, house.minX(), house.minZ(), house.maxX(), house.maxZ()) || !level.isPositionEntityTicking(house.getCenter())) {
			return;
		}
		Set<Heritage.Kind> there = EnumSet.noneOf(Heritage.Kind.class);
		List<Classes.PlayerClass> classes = new ArrayList<>(List.of(Classes.PlayerClass.values()));
		int count = 0;
		Set<BlockPos> taken = new HashSet<>();
		// (wherever they are: one may be off hunting for the chef)
		for (Villager v : LOADED) {
			if (v.level() != level || !v.isAlive() || !is(v) || !(v.getAttached(PLACE) instanceof Place at) || !house.isInside(at.seat())) {
				continue;
			}
			count++;
			Heritage.Kind k = VillagerHeritage.of(v);
			if (k != null) {
				there.add(k);
			}
			classes.remove(AdventurerClasses.of(v));
			if (v.getAttached(PLACE) instanceof Place p) {
				taken.add(p.seat());
			}
		}
		List<Heritage.Kind> kinds = new ArrayList<>(List.of(Heritage.Kind.values()));
		kinds.removeAll(there);
		RandomSource random = level.getRandom();
		Collections.shuffle(kinds, new java.util.Random(random.nextLong()));
		// the first time they're all there; after that each comes in off the road
		boolean first = !level.getAttachedOrElse(SEEN, Map.<String, Long>of()).containsKey(key);
		Collections.shuffle(classes, new java.util.Random(random.nextLong()));
		int made = 0;
		List<BlockPos> chairs = chairs(level, house);
		if (bySeats) {
			most = Math.max(most, Math.min(BIGGEST, chairs.size() / PER_SEAT));
		}
		chairs.removeAll(taken);
		while (count < most && !kinds.isEmpty() && !classes.isEmpty() && !chairs.isEmpty() && (first || made == 0)) {
			// a table: a chair, and those near it
			BlockPos one = chairs.get(random.nextInt(chairs.size()));
			List<BlockPos> set = new ArrayList<>(chairs.stream().filter(p -> p.closerThan(one, 3.6)).toList());
			BlockPos table = table(level, one);
			for (int i = 0; i < Math.min(TABLE, set.size()) && count < most && !kinds.isEmpty() && !classes.isEmpty() && (first || made == 0); i++) {
				chairs.remove(set.get(i));
				if (make(level, house, table, set.get(i), kinds.removeLast(), classes.removeLast(), first, now)) {
					count++;
					made++;
				}
			}
		}
		List<BlockPos> floor = floor(level, house);
		floor.removeAll(taken);
		while (count < most && !kinds.isEmpty() && !classes.isEmpty() && !floor.isEmpty() && (first || made == 0)) {
			// a table: an open spot of the floor, and places round it
			BlockPos table = floor.get(random.nextInt(floor.size()));
			List<BlockPos> seats = new ArrayList<>(floor.stream().filter(p -> !p.equals(table) && p.getY() == table.getY()
				&& Math.abs(p.getX() - table.getX()) <= TABLE_REACH && Math.abs(p.getZ() - table.getZ()) <= TABLE_REACH).toList());
			Collections.shuffle(seats, new java.util.Random(random.nextLong()));
			floor.remove(table);
			for (int i = 0; i < Math.min(TABLE, seats.size()) && count < most && !kinds.isEmpty() && !classes.isEmpty() && (first || made == 0); i++) {
				floor.remove(seats.get(i));
				if (make(level, house, table, seats.get(i), kinds.removeLast(), classes.removeLast(), first, now)) {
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
		seen.put(key, now + (made == 0 && count < most ? 6000L : REFILL * MANY / Math.max(MANY, most)));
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

	/**
	 * The house's chairs: bottom stairs under its roof with room over them, no step of a staircase, drawn up to a table (its
	 * front, or a side, is something to set a plate on: a fence or a block with nothing over it but a plate, a candle or a carpet).
	 */
	private static List<BlockPos> chairs(ServerLevel level, BoundingBox house) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos p : BlockPos.betweenClosed(house.minX(), house.minY(), house.minZ(), house.maxX(), house.maxY() - 1, house.maxZ())) {
			BlockState s = level.getBlockState(p);
			if (!(s.getBlock() instanceof StairBlock) || s.getValue(StairBlock.HALF) != Half.BOTTOM || !level.getBlockState(p.above()).isAir()
				|| !level.getBlockState(p.above(2)).getCollisionShape(level, p.above(2)).isEmpty() || level.canSeeSky(p.above())) {
				continue;
			}
			Direction back = s.getValue(StairBlock.FACING);
			if (level.getBlockState(p.relative(back).above()).getBlock() instanceof StairBlock
				|| level.getBlockState(p.relative(back.getOpposite()).below()).getBlock() instanceof StairBlock) {
				continue;
			}
			if (!table(level, p).equals(p)) {
				out.add(p.immutable());
			}
		}
		return out;
	}

	/** The table drawn up to chair {@code p}; itself if there's none. */
	private static BlockPos table(ServerLevel level, BlockPos p) {
		Direction back = level.getBlockState(p).getValue(StairBlock.FACING);
		for (Direction side : new Direction[] {back.getOpposite(), back.getClockWise(), back.getCounterClockWise()}) {
			BlockPos at = p.relative(side);
			BlockState s = level.getBlockState(at), over = level.getBlockState(at.above());
			boolean top = s.getBlock() instanceof FenceBlock && !over.isAir() && over.getCollisionShape(level, at.above()).max(Direction.Axis.Y) < 0.3
				|| !(s.getBlock() instanceof StairBlock) && s.isFaceSturdy(level, at, Direction.UP) && over.getCollisionShape(level, at.above()).max(Direction.Axis.Y) < 0.5
				|| s.getBlock() instanceof com.jaymoskingdoms.carpentry.FurnitureBlock;
			if (top) {
				return at.immutable();
			}
		}
		return p.immutable();
	}

	/** {@code v}'s time is up: they take their leave and walk off. True while they're at it. */
	private static boolean leave(ServerLevel level, Villager v, long now) {
		if (TavernMembers.is(v)) {
			// (a member of a player's guild lives here: TavernMembers)
			return false;
		}
		long due = v.getAttachedOrElse(LEAVES, 0L);
		if (due == 0L) {
			v.setAttached(LEAVES, now + STAY);
			return false;
		}
		if (now < due || McaCompat.busy(v)) {
			return false;
		}
		Place place = v.getAttached(PLACE);
		Long since = GOING.get(v.getUUID());
		if (since == null) {
			GOING.put(v.getUUID(), now);
			GroundSeats.standUp(v);
			say(level, v, "leaving." + v.getRandom().nextInt(4));
			return true;
		}
		double far = place == null ? GONE : Math.sqrt(v.position().distanceToSqr(Vec3.atCenterOf(place.table())));
		ServerPlayer near = level.getNearestPlayer(v, GONE) instanceof ServerPlayer p ? p : null;
		if ((far > GONE * 0.7 || now - since > LEAVING) && (near == null || !near.hasLineOfSight(v) || now - since > LEAVING * 2L)) {
			GOING.remove(v.getUUID());
			NEW.remove(v.getUUID());
			LOADED.remove(v);
			McaCompat.vanish(v);
			return true;
		}
		if (v.getNavigation().isDone() && place != null) {
			double a = Math.floorMod(v.getUUID().hashCode(), 628) / 100.0;
			BlockPos out = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
				place.table().offset((int)(Math.cos(a) * GONE), 0, (int)(Math.sin(a) * GONE)));
			if (!v.getNavigation().moveTo(out.getX() + 0.5, out.getY(), out.getZ() + 0.5, 0.6)) {
				Vec3 to = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(v, 16, 6, Vec3.atCenterOf(place.table()));
				if (to != null) {
					v.getNavigation().moveTo(to.x, to.y, to.z, 0.6);
				}
			}
		}
		return true;
	}

	/** Those on their way out, and since when. */
	private static final Map<UUID, Long> GOING = new HashMap<>();

	/** {@code v} is in a fight of the company's. */
	static boolean fighting(Villager v) {
		return FOES.containsKey(v.getUUID());
	}

	/** {@code v} isn't on their way out after all (signed on to a guild: {@link TavernMembers}). */
	static void stays(Villager v) {
		GOING.remove(v.getUUID());
	}

	static boolean leaving(Villager v) {
		return GOING.containsKey(v.getUUID());
	}

	/** Where one comes in off the road: open ground a way from the house; the seat itself if there's none. */
	private static BlockPos road(ServerLevel level, BoundingBox house, BlockPos seat) {
		for (int i = 0; i < 12; i++) {
			double a = level.getRandom().nextDouble() * Math.PI * 2.0;
			BlockPos p = house.getCenter().offset((int)(Math.cos(a) * FROM), 0, (int)(Math.sin(a) * FROM));
			if (!Loaded.made(level, p) || !level.isPositionEntityTicking(p)) {
				continue;
			}
			BlockPos top = level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, p);
			if (Math.abs(top.getY() - house.minY()) < 8 && level.getFluidState(top.below()).isEmpty() && level.getNearestPlayer(top.getX(), top.getY(), top.getZ(), 10.0, false) == null) {
				return top;
			}
		}
		return seat;
	}

	private static boolean make(ServerLevel level, BoundingBox house, BlockPos table, BlockPos seat, Heritage.Kind kind, Classes.PlayerClass cls, boolean first, long now) {
		RandomSource random = level.getRandom();
		BlockPos at = first ? Construction.standable(level, seat, 1) : road(level, house, seat);
		VillagerEntityMCA v = Drifters.make(level, Vec3.atBottomCenterOf(at), null, Veterans.GREEN, now);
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
		// (a guild with a name draws better ones: TavernGuild)
		// (and so does a player with one, if they're about: GuildRank)
		ServerPlayer near = level.getNearestPlayer(table.getX(), table.getY(), table.getZ(), 128.0, false) instanceof ServerPlayer p ? p : null;
		AdventurerClasses.make(v, cls, AdventurerClasses.roll(near, random) + TavernGuild.RECRUIT_LEVELS * TavernGuild.tierAt(level.getServer(), seat)
			+ GuildRank.hireLevels(near));
		v.setAttached(LEAVES, now + STAY + random.nextInt(STAY_MORE));
		LOADED.add(v);
		if (!first) {
			NEW.add(v.getUUID());
		}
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
		// (the tavern's house, and what it makes of them: GuildHouses; one of their own guild greets them for themselves)
		boolean own = TavernMembers.of(v, player);
		GuildHouses.House house = v.level() instanceof ServerLevel at && v.getAttached(PLACE) instanceof Place place ? GuildHouses.here(at, place.seat()) : null;
		// (a friend comes for nothing, but one sitting in a house that's cold to you has to ask the usual, and says why)
		boolean cold = !own && house != null && GuildHouses.step(player, house) == GuildHouses.COLD;
		Component forHouse = own ? null : talks < KNOWN ? GuildHouses.greeting(player, v, house)
			: cold ? Component.translatable("adventurer.jaymoskingdoms.house.cold.friend", house.title()) : null;
		if (forHouse != null) {
			words = forHouse;
		}
		if (house != null && !cold) {
			// (their own mark, seen on them: GuildRank)
			words = GuildRank.greeting(player, v, words, forHouse == null && !own && talks < KNOWN);
		}
		Classes.PlayerClass cls = AdventurerClasses.of(v);
		if (cls != null) {
			words = TavernMembers.card(v, Component.translatable("adventurer.jaymoskingdoms.card", words, AdventurerClasses.level(v),
				Component.translatable("class.jaymoskingdoms." + cls.key())));
		}
		if (own && v.getAttached(TavernMembers.MEMBER) instanceof TavernMembers.Member m) {
			// (the guild's name, as it stands: TavernGuild)
			words = Component.translatable("adventurer.jaymoskingdoms.guild.card", words, TavernGuild.title(player.level().getServer(), m.order()));
		}
		if (house != null) {
			words = Component.translatable("adventurer.jaymoskingdoms.house.card", words, house.title(), GuildHouses.word(GuildHouses.step(player, house)));
		}
		long today = v.level().getOverworldClockTime() / 24000L;
		Map<String, Long> all = v.getAttachedOrElse(TALKED, Map.of());
		long had = all.getOrDefault(player.getStringUUID(), 0L);
		boolean fresh = had == 0L || had % 100000L != today % 100000L;
		int usual = AdventurerClasses.price(v), price = GuildHouses.price(player, house, usual);
		List<Menus.Choice> choices = new ArrayList<>();
		Quest done = Quests.doneFor(player, v);
		if (done != null) {
			// (the guild's harder work, back with whoever gave it: GuildRank)
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.done", Quests.title(done)), p -> Quests.bringBack(p, v, done)));
		}
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.story"), fresh, p -> story(p, v, today)));
		if (own) {
			// (one of your guild's: they live here; what you lent them, and letting them go: TavernMembers)
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.member.ask.back"),
				!v.getAttachedOrElse(TavernMembers.LENT, Map.<String, net.minecraft.world.item.ItemStack>of()).isEmpty(), p -> TavernMembers.giveBack(p, v)));
			// (Andy's Taverns & Adventurers picks g4 and g6: a trip, or come along with you: TavernTrips)
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.member.ask.trip"), !TavernTrips.led(v), p -> TavernTrips.ask(p, v)));
			if (TavernTrips.led(v)) {
				choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.member.ask.home"), p -> TavernTrips.home(p, v)));
			} else {
				choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.member.ask.follow"), TavernTrips.following(player) < TavernTrips.FOLLOWERS,
					p -> TavernTrips.follow(p, v)));
			}
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.member.ask.dismiss"), p -> TavernMembers.dismiss(p, v)));
		} else if (!TavernMembers.is(v)) {
			int hire = talks < KNOWN ? price : cold ? usual : 0;
			if (hire == 0) {
				choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.friend"), p -> join(p, v, 0)));
			} else {
				choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.hire", Money.text(player, Money.worth(hire))),
					Money.canPay(player, Money.worth(hire)), p -> join(p, v, hire)));
			}
			// (Andy's Taverns & Adventurers pick g3: in your own guild tavern, sign them on to live here)
			HouseOrders.Order mine = TavernMembers.tavernFor(player, v);
			if (mine != null) {
				int sign = hire;
				int members = TavernMembers.members(player.level().getServer(), mine), places = TavernMembers.places(mine);
				choices.add(Menus.Choice.of(sign == 0 ? Component.translatable("adventurer.jaymoskingdoms.member.ask.sign_free", members, places)
					: Component.translatable("adventurer.jaymoskingdoms.member.ask.sign", Money.text(player, Money.worth(sign)), members, places),
					members < places && (sign == 0 || Money.canPay(player, Money.worth(sign))), p -> TavernMembers.signOn(p, v, mine, sign)));
			}
		}
		if (house != null && !cold && !Introductions.wary(player, v)) {
			// (Andy's RPG ports picks ga-rank, ga-mark, ga-horn and rg-seal: their own name in the guild, and what it can have)
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.rank"), p -> GuildRank.ask(p, v, house)));
		}
		if (v.level() instanceof ServerLevel level) {
			// (Andy's Taverns & Adventurers picks r4 and h4: a rumour, cheaper from the map room's teller; what they'd want here)
			int rumour = TavernRooms.teller(level, v) ? RUMOUR_TOLD : RUMOUR;
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.rumour", Money.text(player, Money.worth(rumour))),
				Money.canPay(player, Money.worth(rumour)), p -> rumour(p, v, rumour)));
			choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.wish"),
				p -> Speech.sayTo(level, v, p, TavernRooms.wishWords(level, v), Speech.WHITE)));
		}
		choices.add(Menus.Choice.of(Component.translatable("adventurer.jaymoskingdoms.ask.leave"), p -> {
		}));
		Menus.ask(player, v, words, choices);
	}

	/** A rumour of a real place near the tavern, for {@code price}; nothing asked if they've heard of nothing. */
	private static void rumour(ServerPlayer player, VillagerEntityMCA v, int price) {
		if (!is(v) || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		BlockPos at = Rumours.place(level, v.blockPosition());
		if (at == null) {
			Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.rumour.none"), Speech.WHITE);
			return;
		}
		if (!Money.charge(player, Money.worth(price))) {
			return;
		}
		TavernRooms.take(level, v.blockPosition(), Money.worth(price));
		Speech.tell(level, v, player, Component.translatable("adventurer.jaymoskingdoms.rumour.told." + level.getRandom().nextInt(3), Rumours.words(v.position(), at)),
			Speech.GOLD);
		// (pointed there by someone: if they go, the place's film may say its name)
		com.jaymoskingdoms.films.PlaceIntros.toldOf(player, at);
	}

	/** {@code v} stays on a while yet, for someone with business with them (a guild member lives here, and isn't leaving). */
	static void stayOn(ServerLevel level, Villager v) {
		if (is(v) && !TavernMembers.is(v)) {
			v.setAttached(LEAVES, Math.max(v.getAttachedOrElse(LEAVES, 0L), level.getGameTime() + STAY_TALKED));
			GOING.remove(v.getUUID());
		}
	}

	private static void story(ServerPlayer player, VillagerEntityMCA v, long today) {
		if (!is(v) || !(v.level() instanceof ServerLevel level)) {
			return;
		}
		Map<String, Long> all = new HashMap<>(v.getAttachedOrElse(TALKED, Map.of()));
		long n = all.getOrDefault(player.getStringUUID(), 0L) / 100000L + 1L;
		all.put(player.getStringUUID(), n * 100000L + today % 100000L);
		v.setAttached(TALKED, Map.copyOf(all));
		// (they stay on a while for someone who's taken an interest)
		v.setAttached(LEAVES, Math.max(v.getAttachedOrElse(LEAVES, 0L), level.getGameTime() + STAY_TALKED));
		GOING.remove(v.getUUID());
		McaCompat.hearts(v, player, 3);
		Speech.sayTo(level, v, player, Component.translatable("adventurer.jaymoskingdoms.story." + Math.min(2, AdventurerClasses.level(v) / 8) + "." + (n - 1L) % 3L), Speech.WHITE);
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
			// (the fee is the guild's: it goes on the tavern's hoard, TavernRooms)
			TavernRooms.take(level, v.blockPosition(), Money.worth(price));
		}
		GroundSeats.standUp(v);
		v.clearHome();
		Taverns.forget(v);
		GOING.remove(v.getUUID());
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
