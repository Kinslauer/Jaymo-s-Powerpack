package com.jaymoskingdoms;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.ProblemReporter;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-03, the captive-escape picks): a camp's hunting parties. About one morning in three, half a camp's band (not
 * its chief, nor the one who keeps its chains) goes out on foot for a few hours: out to hunting ground well beyond the camp,
 * a while there after what game it finds, and home. Where no player is near they go on unseen ({@link #GONE}: taken out of
 * the world and kept, as a road keeps its travellers) and come back at the time they would have, with game for the larder
 * and now and then a villager taken in chains. Near a player they're really there, walking and hunting; and a lone player
 * they come on, they set on all together, to take them back to the camp ({@link TakenAlive}).
 */
final class HuntingParties {
	/** Looked over this often (ticks). */
	static final int EVERY = 20;
	/** The morning they may set out (time of day), and the chance a camp's band does on any one morning. */
	static final long SET_OUT_FROM = 1000L, SET_OUT_TO = 3000L;
	static final float CHANCE = 1.0F / 3.0F;
	/** A camp is only thought about with a player this near its middle (blocks). */
	static final double PLAYER_NEAR = 160.0;
	/** The band: those this near the camp's middle (blocks); it must be this many, and this many go at least. */
	static final double BAND = 48.0;
	static final int BAND_LEAST = 3, PARTY_LEAST = 2;
	/** How far out the hunting ground is (blocks), and how far it walks at a time. */
	static final int GROUND_MIN = 48, GROUND_MORE = 40, HOP = 24;
	/** Close enough to a spot (blocks); those further than this from their lead walk after them. */
	static final double ARRIVE = 6.0, FOLLOW = 6.0;
	/** How long they hunt there (ticks), and the longest a party is out in all before it comes home where it stands. */
	static final int HUNT_LEAST = 1800, HUNT_MORE = 1800, LONGEST = 12000;
	/** How long the way out, and the way home, are reckoned to take (ticks) when gone unseen. */
	static final int WALK_TICKS = 1200;
	/** Unseen: no player this near any of them (blocks), and the lead this far out from the camp. */
	static final double UNSEEN = 48.0, OUT_FAR = 40.0;
	/** A lone player: seen this near (blocks), with no other player this near them. */
	static final double SPOT = 32.0, LONE = 24.0;
	/** Game they hunt, this near (blocks). */
	static final double GAME = 16.0;
	/** Brought home: game (stacks), and the chance of a villager in chains. */
	static final int GAME_LEAST = 2, GAME_MORE = 4;
	static final float CAPTIVE_CHANCE = 0.3F;
	/** Lines per kind (lang part {@code camp-loot-hunts.json}), heard this far (blocks). */
	static final int LINES = 3;
	static final double SPEECH = 20.0;

	private enum Leg {
		OUT, HUNT, BACK
	}

	private static final class Party {
		final int camp;
		final List<Mob> members = new ArrayList<>();
		BlockPos ground;
		Leg leg;
		long legUntil;
		final long started;
		long nextWander;
		boolean spotted;
		/** Sent out of turn after a captive's tip of a rich caravan ({@link #lookFor}): {@link #TIP_TRUE} or {@link #TIP_FALSE}, else 0. */
		int tip;
		/** Who told them of it, and the one they told. */
		@Nullable UUID liar, told;

		Party(int camp, BlockPos ground, Leg leg, long now) {
			this.camp = camp;
			this.ground = ground;
			this.leg = leg;
			this.started = now;
		}

		@Nullable Mob lead() {
			return this.members.isEmpty() ? null : this.members.getFirst();
		}
	}

	/** A party gone on unseen: which camp, when they're back, where they left the world, themselves, and any tip they went after. */
	record Gone(int camp, long back, BlockPos at, List<CompoundTag> bodies, int tip, String liar, String told) {
		static final Codec<Gone> CODEC = RecordCodecBuilder.create(i -> i.group(
				Codec.INT.fieldOf("camp").forGetter(Gone::camp),
				Codec.LONG.fieldOf("back").forGetter(Gone::back),
				BlockPos.CODEC.fieldOf("at").forGetter(Gone::at),
				CompoundTag.CODEC.listOf().fieldOf("bodies").forGetter(Gone::bodies),
				Codec.INT.optionalFieldOf("tip", 0).forGetter(Gone::tip),
				Codec.STRING.optionalFieldOf("liar", "").forGetter(Gone::liar),
				Codec.STRING.optionalFieldOf("told", "").forGetter(Gone::told))
			.apply(i, Gone::new));
	}

	/** A tip of a caravan that's really on the road, or one made up. */
	static final int TIP_TRUE = 1, TIP_FALSE = 2;
	/** Coins (worth) the camp takes off a real caravan found from a tip. */
	static final int TIP_TAKINGS = 8;

	/** On the overworld: camp id → its party gone on unseen. */
	static final AttachmentType<Map<String, Gone>> GONE = AttachmentRegistry.create(JaymosKingdoms.id("hunting_parties_gone"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Gone.CODEC)));

	/** Camp id → its party out in the world. */
	private static final Map<Integer, Party> OUT = new HashMap<>();
	/** Each one out, to its party. */
	private static final Map<Mob, Party> MEMBERS = new WeakHashMap<>();
	/** Camp id → the day it was last thought about going out. */
	private static final Map<Integer, Long> DECIDED = new HashMap<>();

	private HuntingParties() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(HuntingParties::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			OUT.clear();
			MEMBERS.clear();
			DECIDED.clear();
		});
	}

	/** {@code m} is out with a hunting party (and not to be called on at camp). */
	static boolean out(Mob m) {
		return MEMBERS.containsKey(m);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		long clock = level.getOverworldClockTime();
		long dayTime = clock % 24000L;
		comeBack(level, now);
		for (Party p : new ArrayList<>(OUT.values())) {
			step(level, p, now);
		}
		if (dayTime < SET_OUT_FROM || dayTime >= SET_OUT_TO) {
			return;
		}
		long day = clock / 24000L;
		Map<String, Gone> gone = level.getAttachedOrElse(GONE, Map.of());
		for (Map.Entry<String, Camps.CampData> e : Camps.all(server).entrySet()) {
			int camp;
			try {
				camp = Integer.parseInt(e.getKey());
			} catch (NumberFormatException ex) {
				continue;
			}
			Long decided = DECIDED.get(camp);
			if (decided != null && decided == day || OUT.containsKey(camp) || gone.containsKey(e.getKey())) {
				continue;
			}
			BlockPos center = e.getValue().center();
			if (!level.isPositionEntityTicking(center) || level.getNearestPlayer(center.getX() + 0.5, center.getY(), center.getZ() + 0.5, PLAYER_NEAR, false) == null) {
				continue;
			}
			DECIDED.put(camp, day);
			if (level.getRandom().nextFloat() < CHANCE) {
				setOut(level, camp, center, now);
			}
		}
	}

	// ---- setting out -------------------------------------------------------------------------------------------------

	/**
	 * Andy (2026-12-03): a captive's tip of a rich caravan on the road, true or made up ({@link CaptorTalk}). Some of the band go
	 * to look, now, out of turn, toward {@code toward}; {@code liar} told {@code told}. False if none could go.
	 */
	static boolean lookFor(ServerLevel level, int camp, BlockPos toward, int tip, UUID liar, UUID told) {
		Camps.CampData data = Camps.data(level.getServer(), camp);
		if (data == null || OUT.containsKey(camp) || level.getAttachedOrElse(GONE, Map.of()).containsKey(Integer.toString(camp))) {
			return false;
		}
		Party p = setOut(level, camp, data.center(), level.getGameTime(), toward);
		if (p == null) {
			return false;
		}
		p.tip = tip;
		p.liar = liar;
		p.told = told;
		return true;
	}

	private static @Nullable Party setOut(ServerLevel level, int camp, BlockPos center, long now) {
		return setOut(level, camp, center, now, null);
	}

	private static @Nullable Party setOut(ServerLevel level, int camp, BlockPos center, long now, @Nullable BlockPos toward) {
		Faction f = Factions.get(level.getServer(), camp);
		if (f == null || f.fallen()) {
			return null;
		}
		List<Mob> band = level.getEntitiesOfClass(Mob.class, new AABB(center).inflate(BAND), m -> member(m, f));
		if (band.size() < BAND_LEAST) {
			return null;
		}
		RandomSource random = level.getRandom();
		Collections.shuffle(band, new java.util.Random(random.nextLong()));
		int going = Math.max(PARTY_LEAST, band.size() / 2);
		double angle = toward != null && !toward.equals(center) ? Math.atan2(toward.getZ() - center.getZ(), toward.getX() - center.getX())
			: random.nextDouble() * Math.PI * 2.0;
		double r = GROUND_MIN + random.nextInt(GROUND_MORE + 1);
		BlockPos ground = center.offset((int)Math.round(Math.cos(angle) * r), 0, (int)Math.round(Math.sin(angle) * r));
		Party p = new Party(camp, ground, Leg.OUT, now);
		p.legUntil = now + LONGEST;
		for (int i = 0; i < going && i < band.size(); i++) {
			p.members.add(band.get(i));
			MEMBERS.put(band.get(i), p);
		}
		OUT.put(camp, p);
		say(level, p.lead(), toward != null ? "tip" : "out");
		JaymosKingdoms.LOGGER.debug("a hunting party of {} sets out from {} for {}", p.members.size(), f.name(), ground);
		return p;
	}

	/**
	 * One of camp {@code f}'s band who can go: up, about, not its chief nor its keeper, nor wanted elsewhere (out hunting, or
	 * on an escaped captive's trail: {@link CampChase}).
	 */
	static boolean member(Mob m, Faction f) {
		if (!m.isAlive() || m.isRemoved() || m.isBaby() || m.isNoAi() || m.isPassenger() || Downed.isDowned(m) || Captives.bound(m)
			|| !Temperaments.humanoid(m) || m.getTarget() != null || Comrades.target(m) != null || MEMBERS.containsKey(m) || CampChase.tracking(m)
			|| CampPosts.away(m)) {
			return false;
		}
		if (f.leader().isPresent() && f.leader().get().equals(m.getUUID()) || m.hasAttached(CampNights.KEEPER) || CampNights.claimed(m)
			|| CaptorRounds.busy(m) || CampSuppers.eating(m)) {
			return false;
		}
		return Captors.ofCamp(m, f) || ("f:" + f.id()).equals(Comrades.side(m));
	}

	// ---- out in the world ------------------------------------------------------------------------------------------

	private static void step(ServerLevel level, Party p, long now) {
		p.members.removeIf(m -> {
			boolean lost = !m.isAlive() || m.isRemoved() || Downed.isDowned(m) || Captives.bound(m) || m.level() != level;
			if (lost) {
				MEMBERS.remove(m);
			}
			return lost;
		});
		Mob lead = p.lead();
		if (lead == null) {
			OUT.remove(p.camp);
			return;
		}
		Camps.CampData data = Camps.data(level.getServer(), p.camp);
		Faction f = Factions.get(level.getServer(), p.camp);
		if (data == null || f == null || f.fallen() || now - p.started > LONGEST) {
			// (no camp to come home to, or out far too long: they're back where they stand)
			end(p);
			return;
		}
		BlockPos center = data.center();
		boolean fighting = false;
		for (Mob m : p.members) {
			if (m.getTarget() != null || Comrades.target(m) != null) {
				fighting = true;
				break;
			}
		}
		if (!fighting && lone(level, p) instanceof ServerPlayer mark) {
			// a lone one out here: all of them at once, to take back to the camp
			for (Mob m : p.members) {
				Comrades.aim(m, mark);
			}
			if (!p.spotted) {
				p.spotted = true;
				say(level, lead, "spotted");
			}
			return;
		}
		if (fighting) {
			return;
		}
		if (unseen(level, p, center)) {
			goUnseen(level, p, now);
			return;
		}
		switch (p.leg) {
			case OUT -> {
				if (lead.position().distanceTo(Vec3.atBottomCenterOf(p.ground)) <= ARRIVE || lead.getNavigation().isDone() && now - p.started > WALK_TICKS * 2L) {
					p.leg = Leg.HUNT;
					p.legUntil = now + HUNT_LEAST + level.getRandom().nextInt(HUNT_MORE + 1);
				} else {
					walk(level, p, p.ground);
				}
			}
			case HUNT -> {
				if (now >= p.legUntil) {
					p.leg = Leg.BACK;
					say(level, lead, "home");
				} else {
					hunt(level, p, now);
				}
			}
			case BACK -> {
				if (lead.position().distanceTo(Vec3.atBottomCenterOf(center)) <= BAND * 0.25) {
					home(level, p, f, center);
				} else {
					walk(level, p, center);
				}
			}
		}
	}

	/** The lead hops toward {@code to}; the others after the lead. */
	private static void walk(ServerLevel level, Party p, BlockPos to) {
		Mob lead = p.lead();
		if (lead == null) {
			return;
		}
		if (lead.getNavigation().isDone()) {
			hop(level, lead, to);
		}
		for (Mob m : p.members) {
			if (m != lead && m.distanceTo(lead) > FOLLOW && m.getNavigation().isDone()) {
				m.getNavigation().moveTo(lead, 1.0);
			}
		}
	}

	/** At the hunting ground: after game in sight, else about the ground. */
	private static void hunt(ServerLevel level, Party p, long now) {
		Mob lead = p.lead();
		if (lead == null) {
			return;
		}
		Animal game = null;
		for (Animal a : level.getEntitiesOfClass(Animal.class, lead.getBoundingBox().inflate(GAME), HuntingParties::game)) {
			if (lead.hasLineOfSight(a) && (game == null || a.distanceToSqr(lead) < game.distanceToSqr(lead))) {
				game = a;
			}
		}
		if (game != null) {
			for (Mob m : p.members) {
				Comrades.aim(m, game);
			}
			return;
		}
		if (now >= p.nextWander || lead.getNavigation().isDone()) {
			RandomSource random = level.getRandom();
			p.nextWander = now + 200 + random.nextInt(200);
			hop(level, lead, p.ground.offset(random.nextInt(25) - 12, 0, random.nextInt(25) - 12));
		}
		for (Mob m : p.members) {
			if (m != lead && m.distanceTo(lead) > FOLLOW * 1.5 && m.getNavigation().isDone()) {
				m.getNavigation().moveTo(lead, 1.0);
			}
		}
	}

	/** Wild game: no one's pet or herd, not in a settlement nor a player's pen. */
	private static boolean game(Animal a) {
		if (!a.isAlive() || a.isBaby() || a instanceof TamableAnimal t && t.isTame() || a.isLeashed() || a.hasCustomName()
			|| !(a.level() instanceof ServerLevel level)) {
			return false;
		}
		return Theft.lawAt(level, a.blockPosition()) == null && !ShutIn.playerBuilt(level, a.blockPosition());
	}

	/** A player out here on their own, seen by one of them: not in chains, nor down, nor with another player near. */
	private static @Nullable ServerPlayer lone(ServerLevel level, Party p) {
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator() || player.isCreative() || Downed.isDowned(player) || StoryHard.shackled(player)) {
				continue;
			}
			Mob sees = null;
			for (Mob m : p.members) {
				if (m.distanceTo(player) <= SPOT && m.hasLineOfSight(player)) {
					sees = m;
					break;
				}
			}
			if (sees == null) {
				continue;
			}
			boolean alone = true;
			for (ServerPlayer other : level.players()) {
				if (other != player && other.isAlive() && !other.isSpectator() && other.distanceTo(player) <= LONE) {
					alone = false;
					break;
				}
			}
			if (alone) {
				return player;
			}
		}
		return null;
	}

	/** No player near any of them, and they're well out from the camp. */
	private static boolean unseen(ServerLevel level, Party p, BlockPos center) {
		Mob lead = p.lead();
		if (lead == null || lead.position().distanceTo(Vec3.atBottomCenterOf(center)) < OUT_FAR) {
			return false;
		}
		for (Mob m : p.members) {
			if (level.getNearestPlayer(m, UNSEEN) != null) {
				return false;
			}
		}
		return true;
	}

	/** Taken out of the world where they are, to come back at the time they would have walked home. */
	private static void goUnseen(ServerLevel level, Party p, long now) {
		Mob lead = p.lead();
		if (lead == null) {
			return;
		}
		long left = switch (p.leg) {
			case OUT -> WALK_TICKS + HUNT_LEAST + level.getRandom().nextInt(HUNT_MORE + 1) + WALK_TICKS;
			case HUNT -> Math.max(0L, p.legUntil - now) + WALK_TICKS;
			case BACK -> WALK_TICKS / 2;
		};
		List<CompoundTag> bodies = new ArrayList<>();
		List<Mob> kept = new ArrayList<>();
		for (Mob m : p.members) {
			TagValueOutput out = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
			if (m.saveAsPassenger(out)) {
				bodies.add(out.buildResult());
				kept.add(m);
			}
		}
		BlockPos at = lead.blockPosition();
		end(p);
		if (bodies.isEmpty()) {
			return;
		}
		for (Mob m : kept) {
			m.discard();
		}
		Map<String, Gone> gone = new HashMap<>(level.getAttachedOrElse(GONE, Map.of()));
		gone.put(Integer.toString(p.camp), new Gone(p.camp, now + left, at, List.copyOf(bodies), p.tip, p.liar == null ? "" : p.liar.toString(),
			p.told == null ? "" : p.told.toString()));
		level.setAttached(GONE, Map.copyOf(gone));
	}

	/** Parties gone unseen whose time is up come back into the world where they left it, and walk the rest of the way home. */
	private static void comeBack(ServerLevel level, long now) {
		Map<String, Gone> all = level.getAttachedOrElse(GONE, Map.of());
		if (all.isEmpty()) {
			return;
		}
		Map<String, Gone> left = new HashMap<>(all);
		boolean changed = false;
		for (Map.Entry<String, Gone> e : all.entrySet()) {
			Gone g = e.getValue();
			if (now < g.back()) {
				continue;
			}
			Camps.CampData data = Camps.data(level.getServer(), g.camp());
			Faction f = Factions.get(level.getServer(), g.camp());
			if (data == null || f == null || f.fallen()) {
				// (nothing to come home to: they're gone for good)
				left.remove(e.getKey());
				changed = true;
				continue;
			}
			BlockPos center = data.center();
			// back where they left the world, out of a player's sight; or, long overdue with the camp in play, at its edge
			BlockPos at = g.at();
			boolean overdue = now - g.back() > WALK_TICKS * 2L;
			if (!level.isPositionEntityTicking(at) || level.getNearestPlayer(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, LONE, false) != null) {
				if (!overdue || !level.isPositionEntityTicking(center)) {
					continue;
				}
				at = Construction.standable(level, center, 4);
			}
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
			Party p = new Party(g.camp(), ground, Leg.BACK, now);
			p.tip = g.tip();
			p.liar = uuid(g.liar());
			p.told = uuid(g.told());
			for (CompoundTag body : g.bodies()) {
				Entity loaded = EntityType.loadEntityRecursive(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), body), level,
					EntitySpawnReason.LOAD, x -> {
						x.snapTo(ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5, x.getYRot(), x.getXRot());
						return x;
					});
				if (loaded instanceof Mob m && level.getEntity(m.getUUID()) == null && level.addFreshEntity(m)) {
					p.members.add(m);
					MEMBERS.put(m, p);
				}
			}
			left.remove(e.getKey());
			changed = true;
			if (!p.members.isEmpty()) {
				OUT.put(g.camp(), p);
				if (overdue && at.closerThan(center, BAND * 0.25)) {
					home(level, p, f, center);
				}
			}
		}
		if (changed) {
			level.setAttached(GONE, Map.copyOf(left));
		}
	}

	// ---- home ------------------------------------------------------------------------------------------------------

	/** Home: the game into the camp's stores, now and then a villager in chains, and they're back to the camp's ways. */
	private static void home(ServerLevel level, Party p, Faction f, BlockPos center) {
		RandomSource random = level.getRandom();
		if (p.tip == TIP_FALSE) {
			// (Andy, 2026-12-03) nothing there: back empty-handed and angry, and the one who was told deals with the liar as
			// for a blow struck at him
			say(level, p.lead(), "empty");
			ServerPlayer liar = p.liar == null ? null : level.getServer().getPlayerList().getPlayer(p.liar);
			if (liar != null && StoryHard.shackled(liar) && StoryHard.shackleCamp(liar) == p.camp
				&& p.told != null && level.getEntity(p.told) instanceof Mob told && told.isAlive()) {
				CaptiveConduct.actUp(liar, "tip", told);
			}
			end(p);
			return;
		}
		if (p.tip == TIP_TRUE) {
			// the caravan was there: its takings into the camp's stores
			for (ItemStack coins : com.jaymoskingdoms.money.Money.stacks(level, center, com.jaymoskingdoms.money.Money.worth(TIP_TAKINGS))) {
				Camps.deposit(level, f, coins);
			}
		}
		int stacks = GAME_LEAST + random.nextInt(GAME_MORE - GAME_LEAST + 1);
		Item[] game = {Items.BEEF, Items.PORKCHOP, Items.MUTTON, Items.CHICKEN, Items.RABBIT, Items.LEATHER, Items.RABBIT_HIDE, Items.FEATHER};
		for (int i = 0; i < stacks; i++) {
			CampLarder.put(level, center, new ItemStack(game[random.nextInt(game.length)], 1 + random.nextInt(3)));
		}
		if (random.nextFloat() < CAPTIVE_CHANCE) {
			Mob lead = p.lead();
			BlockPos at = Construction.standable(level, lead != null ? lead.blockPosition() : center, 3);
			if (Captives.take(level, at) != null) {
				JaymosKingdoms.LOGGER.debug("{}'s hunting party brought home a captive", f.name());
			}
		}
		say(level, p.lead(), "back");
		end(p);
	}

	private static @Nullable UUID uuid(String s) {
		try {
			return s.isEmpty() ? null : UUID.fromString(s);
		} catch (IllegalArgumentException e) {
			return null;
		}
	}

	private static void end(Party p) {
		for (Mob m : p.members) {
			MEMBERS.remove(m);
			m.getNavigation().stop();
		}
		OUT.remove(p.camp);
	}

	// ---- helpers ---------------------------------------------------------------------------------------------------

	private static void hop(ServerLevel level, Mob m, BlockPos to) {
		Vec3 way = Vec3.atBottomCenterOf(to).subtract(m.position());
		Vec3 next = way.horizontalDistance() <= HOP ? Vec3.atBottomCenterOf(to) : m.position().add(way.normalize().scale(HOP));
		BlockPos at = BlockPos.containing(next);
		if (!Loaded.made(level, at)) {
			return;
		}
		BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at);
		m.getNavigation().moveTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5, 1.0);
	}

	private static void say(ServerLevel level, @Nullable Mob m, String kind) {
		if (m != null) {
			Speech.say(level, m, Dialects.trShared(m, "speech.jaymoskingdoms.hunting." + kind + "." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SPEECH);
		}
	}
}
