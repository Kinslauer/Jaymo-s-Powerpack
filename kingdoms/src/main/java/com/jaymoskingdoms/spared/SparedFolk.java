package com.jaymoskingdoms.spared;

import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.SparedPeople;
import com.jaymoskingdoms.Speech;
import com.jaymoskingdoms.spared.Spared.Side;
import com.jaymoskingdoms.spared.SparedPlan.Country;
import com.jaymoskingdoms.spared.SparedPlan.Place;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Everybody who lives in the {@link Spared} ({@link #POSTS}): who they are, where they're to be found, and what they do. Only those at a
 * place with a player near are out in the world, {@link #MOST} at once between them all, put out again with the same name and face each
 * time; they're never saved as they stand. One who's killed is gone for good if they had a name worth knowing, and otherwise somebody
 * else has their place in a few days.
 */
public final class SparedFolk {
	// ---- tuning ----
	/** Put out with a player this near their place, and taken in again with none this near (blocks). */
	private static final double WAKES = 130.0, SLEEPS = 175.0;
	/** The most of them awake at once (Andy's Deck: "battles stop at about 40 people awake"). */
	static final int MOST = 40;
	/** How often each has a think, and how often who's out is gone over (ticks). */
	private static final int THINKS = 5, ROLLCALL = 20;
	/** How far they see a foe, and how far from their place they'll go after one (blocks). */
	private static final double SEES = 18.0, CHASES = 44.0;
	/** Somebody's taken in, or put out somewhere else, only with nobody this near them (blocks). */
	private static final double UNSEEN = 40.0;
	/** Another takes a dead one's place after so long (ticks). */
	private static final long REPLACED = 48000L;
	/** Whoever strikes one of them is their side's foe for this long (ticks). */
	private static final int ANGRY = 1200;
	/** How long somebody who's come for you keeps at it, and how long one who's robbed you can be caught (ticks). */
	private static final int HUNT = 3600, RUNS = 320;
	/** How long the free town's band goes along with you (ticks). */
	private static final int ALONG = 12000;

	/** The two in charge, and the other you's prefix. */
	static final String LORD = "lord", HEAD = "head", OTHER = "other_";
	/** On each of them: which one they are. */
	private static final String ID = "jaymoskingdoms_spared:";

	/** What somebody is there. */
	public enum Role {
		GUARD(Side.EAST, "guard", 2, Items.IRON_SWORD, 30.0, 5.0F, 1), CAPTAIN(Side.EAST, "guard", 2, Items.IRON_AXE, 44.0, 7.0F, 3),
		CLERK(Side.EAST, "clerk", 0, null, 20.0, 0.0F, 0), LORD(Side.EAST, "lord", 0, Items.IRON_SWORD, 60.0, 7.0F, 3), EAST(Side.EAST, "east", 4, null, 20.0, 0.0F, 0),
		HAND(Side.EAST, "hand", 2, null, 24.0, 0.0F, 0), FOREMAN(Side.EAST, "hand", 2, null, 28.0, 0.0F, 0),
		HEAD(Side.WEST, "head", 0, Items.IRON_AXE, 60.0, 7.0F, 3), GREETER(Side.WEST, "west", 4, null, 20.0, 0.0F, 0), HEALER(Side.WEST, "west", 4, null, 24.0, 0.0F, 0),
		HUNTER(Side.WEST, "hunter", 2, Items.IRON_AXE, 38.0, 6.0F, 3), WEST(Side.WEST, "west", 4, null, 20.0, 0.0F, 0), OTHER(null, "", 0, Items.IRON_SWORD, 40.0, 6.0F, 3),
		BOSS(Side.EAST, "boss", 0, null, 50.0, 0.0F, 0), SEER(Side.EAST, "seer", 0, null, 20.0, 0.0F, 0), BUYER(Side.EAST, "east", 4, null, 20.0, 0.0F, 0), SELLER(Side.WEST, "west", 4, null, 20.0, 0.0F, 0),
		ROBBER(null, "robber", 2, Items.IRON_SWORD, 56.0, 6.0F, 4), BANDIT(null, "robber", 2, Items.STONE_SWORD, 24.0, 4.0F, 1),
		MOURNER(null, "west", 4, null, 20.0, 0.0F, 0), SHOOTER(null, "robber", 2, Items.CROSSBOW, 50.0, 5.0F, 3),
		FACE(null, "east", 4, Items.STONE_AXE, 34.0, 5.0F, 3), ELDER(null, "seer", 0, null, 130.0, 8.0F, 5),
		CHAMPION(Side.EAST, "guard", 2, Items.IRON_AXE, 170.0, 13.0F, 5), PLANTER(null, "face", 0, null, 30.0, 0.0F, 0);

		final @Nullable Side side;
		final String clothes;
		final int looks, rank;
		final @Nullable Item holds;
		final double health;
		final float blow;

		Role(@Nullable Side side, String clothes, int looks, @Nullable Item holds, double health, float blow, int rank) {
			this.side = side;
			this.clothes = clothes;
			this.looks = looks;
			this.holds = holds;
			this.health = health;
			this.blow = blow;
			this.rank = rank;
		}

		/** Whether they go for a foe, rather than keep out of it. */
		boolean fights() {
			return this.blow > 0.0F;
		}

		/** Killed, nobody else is ever in their place. */
		boolean one() {
			return this == LORD || this == HEAD || this == OTHER || this == BOSS || this == MOURNER || this == SHOOTER || this == ELDER || this == CHAMPION;
		}

		/** On nobody's side. */
		boolean outlaw() {
			return this == ROBBER || this == BANDIT || this.lone();
		}

		/** Goes for anybody who finds them. */
		boolean lone() {
			return this == SHOOTER || this == FACE || this == ELDER;
		}
	}

	/** One of them: where they belong (from the middle of their place) and how far from there they go about. */
	record Post(String id, Role role, Place place, int x, int z, int roams) {
		Side side() {
			return this.role.side != null ? this.role.side : this.place.dx > 0 ? Side.EAST : Side.WEST;
		}

		/** The middle of where they belong, on {@code level}'s ground: their place's, or the crossroads for the robber there. */
		BlockPos middle(ServerLevel level, Country land) {
			if (this.role == Role.ROBBER) {
				BlockPos cross = land.cross();
				return cross.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, cross.getX(), cross.getZ()) - 1);
			}
			if (this.role == Role.SHOOTER) {
				BlockPos camp = SparedParley.camp(level, land);
				return (camp == null ? land.at(this.place) : camp).below();
			}
			int down = this.role == Role.FACE || this.role == Role.ELDER ? SparedDraw.HALL_DOWN : 0;
			return land.at(this.place).atY(ground(level, land, this.place) - down);
		}
	}

	static final List<Post> POSTS = posts();
	/** Those out in the world. */
	private static final Map<String, PathfinderMob> ABOUT = new HashMap<>();
	private static final Map<String, Post> WHO = new HashMap<>();
	/** Who each side is angry with, by "side:player", and until when (that level's time). */
	private static final Map<String, Long> ANGER = new HashMap<>();
	private static final Map<Place, Integer> GROUND = new HashMap<>();
	private static final List<Entity> STALE = new ArrayList<>();
	/** Those who've come for somebody ({@link #loose}): who, and until when; and when any of them ran with what they took. */
	private static final Map<String, After> AFTER = new HashMap<>();
	private static final Map<String, Long> FLED = new HashMap<>();

	/** Come for {@code prey}, or with them ({@code friend}), until then. */
	private record After(java.util.UUID prey, long until, boolean friend) {
	}

	private SparedFolk() {
	}

	private static List<Post> posts() {
		List<Post> all = new ArrayList<>();
		int gx = -SparedDraw.WALL_X, gz = SparedDraw.GATE_Z;
		all.add(new Post("clerk", Role.CLERK, Place.CITY, gx + 7, gz - 7, 0));
		all.add(new Post("captain", Role.CAPTAIN, Place.CITY, gx + 12, gz + 3, 3));
		all.add(new Post("gate_0", Role.GUARD, Place.CITY, gx - 5, gz - 5, 0));
		all.add(new Post("gate_1", Role.GUARD, Place.CITY, gx - 5, gz + 5, 0));
		all.add(new Post("gate_2", Role.GUARD, Place.CITY, gx + 7, gz + 4, 1));
		all.add(new Post("seer", Role.SEER, Place.CITY, gx + 6, gz, 1));
		all.add(new Post("buyer", Role.BUYER, Place.CITY, gx + 20, gz + 8, 2));
		all.add(new Post(SparedRoad.ROBBER, Role.ROBBER, Place.FIELD, 9, 6, 7));
		all.add(new Post(LORD, Role.LORD, Place.CITY, -60, -76, 3));
		for (int i = 0; i < 4; i++) {
			all.add(new Post("city_guard_" + i, Role.GUARD, Place.CITY, -56 + i % 2 * 16, -66 + i / 2 * 16, 22));
		}
		for (int i = 0; i < 8; i++) {
			all.add(new Post("city_" + i, Role.EAST, Place.CITY, -58 + i % 4 * 9, -74 + i / 4 * 22, 16));
		}
		for (int i = 0; i < 4; i++) {
			all.add(new Post("foundry_guard_" + i, Role.GUARD, Place.FOUNDRY, i < 2 ? -43 : -6, i % 2 == 0 ? -7 : 8, i < 2 ? 0 : 9));
			all.add(new Post("hand_" + i, Role.HAND, Place.FOUNDRY, -34 + i * 5, -18, 7));
		}
		all.add(new Post(SparedFoundry.BOSS, Role.BOSS, Place.FOUNDRY, -20, -9, 1));
		all.add(new Post("foreman", Role.FOREMAN, Place.FOUNDRY, -22, -10, 4));
		all.add(new Post(HEAD, Role.HEAD, Place.TOWN, 0, -33, 2));
		all.add(new Post("greeter", Role.GREETER, Place.TOWN, 46, -4, 2));
		all.add(new Post("seller", Role.SELLER, Place.TOWN, 13, 9, 3));
		all.add(new Post("healer", Role.HEALER, Place.TOWN, -13, 12, 5));
		for (int i = 0; i < 3; i++) {
			all.add(new Post("hunter_" + i, Role.HUNTER, Place.TOWN, i * 14 - 14, 18, 24));
		}
		for (int i = 0; i < 8; i++) {
			all.add(new Post("town_" + i, Role.WEST, Place.TOWN, i % 4 * 9 - 13, i / 4 * 22 - 12, 18));
		}
		return List.copyOf(all);
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (level.dimension() == Spared.LEVEL && SparedPeople.is(entity) && !(entity instanceof PathfinderMob mob && ABOUT.containsValue(mob))) {
				// (one left standing when the world was last saved: they're put out again the same way)
				STALE.add(entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((hurt, source, dealt, taken, blocked) -> struck(hurt, source));
		ServerLivingEntityEvents.AFTER_DEATH.register(SparedFolk::died);
	}

	static void clear() {
		ABOUT.clear();
		WHO.clear();
		ANGER.clear();
		GROUND.clear();
		STALE.clear();
		AFTER.clear();
		FLED.clear();
	}

	// ---------------------------------------------------------------- who's out

	/** Which of them {@code e} is, or null. */
	static @Nullable Post post(@Nullable Entity e) {
		if (e != null) {
			for (String tag : e.entityTags()) {
				if (tag.startsWith(ID)) {
					return WHO.get(tag.substring(ID.length()));
				}
			}
		}
		return null;
	}

	static @Nullable PathfinderMob about(String id) {
		PathfinderMob mob = ABOUT.get(id);
		return mob != null && mob.isAlive() && !mob.isRemoved() ? mob : null;
	}

	/** Whether {@code id} is dead for good. */
	static boolean dead(ServerLevel level, String id) {
		return SparedBook.person(level, id).getBooleanOr("dead", false);
	}

	static void tick(ServerLevel level, Country land) {
		for (Entity stale : List.copyOf(STALE)) {
			if (!(stale instanceof PathfinderMob mob && ABOUT.containsValue(mob))) {
				stale.discard();
			}
		}
		STALE.clear();
		long time = level.getGameTime();
		if (time % ROLLCALL == 0L) {
			rollcall(level, land, time);
		}
		int i = 0;
		for (Map.Entry<String, PathfinderMob> e : List.copyOf(ABOUT.entrySet())) {
			PathfinderMob mob = e.getValue();
			if (mob.isAlive() && (time + i++) % THINKS == 0L && !SparedPeople.held(mob)) {
				think(level, land, WHO.get(e.getKey()), mob, time);
			}
		}
	}

	/** The nobody-there half of it: everybody's taken in. */
	static void home() {
		ABOUT.values().forEach(Entity::discard);
		ABOUT.clear();
		AFTER.clear();
		FLED.clear();
	}

	private static void rollcall(ServerLevel level, Country land, long time) {
		ABOUT.values().removeIf(mob -> mob.isRemoved() || !mob.isAlive());
		List<Post> all = new ArrayList<>(POSTS.size() + 12);
		for (Post post : POSTS) {
			Post now = SparedEnd.now(level, SparedParley.now(level, post));
			if (now != null) {
				all.add(now);
			}
		}
		all.addAll(SparedParley.posts(level));
		SparedFaces.posts(level, all);
		SparedEnd.posts(level, all);
		SparedPrison.posts(level, all);
		for (ServerPlayer player : level.players()) {
			// (the other you: on the side you didn't join)
			Side side = SparedBook.of(player).side;
			if (side != null) {
				all.add(new Post(OTHER + player.getStringUUID(), Role.OTHER, side == Side.WEST ? Place.CITY : Place.TOWN, side == Side.WEST ? -52 : 12, side == Side.WEST ? -58 : 8, 10));
			}
		}
		java.util.Set<String> ids = new java.util.HashSet<>();
		all.forEach(p -> ids.add(p.id()));
		for (Map.Entry<String, PathfinderMob> e : List.copyOf(ABOUT.entrySet())) {
			// (somebody who's no business being anywhere any more goes once nobody's near enough to see it)
			if (!ids.contains(e.getKey()) && !AFTER.containsKey(e.getKey()) && nearest(level, e.getValue().blockPosition()) > UNSEEN) {
				e.getValue().discard();
				ABOUT.remove(e.getKey());
			}
		}
		for (Post post : all) {
			PathfinderMob mob = ABOUT.get(post.id());
			Post was = WHO.get(post.id());
			if (mob != null && was != null && was.place() != post.place()) {
				// (they've somewhere else to be: they walk, or are simply there if nobody saw them go)
				WHO.put(post.id(), post);
				if (nearest(level, mob.blockPosition()) > UNSEEN) {
					mob.discard();
					ABOUT.remove(post.id());
					mob = null;
				}
			}
			boolean abed = post.role() == Role.SEER && !SparedGate.seerUp(level);
			double near = abed ? Double.MAX_VALUE : nearest(level, post.role() == Role.ROBBER ? land.cross() : land.at(post.place()));
			if (mob != null) {
				if (abed || near > SLEEPS && nearest(level, mob.blockPosition()) > SLEEPS) {
					mob.discard();
					ABOUT.remove(post.id());
				}
			} else if (near < WAKES && ABOUT.size() < MOST) {
				put(level, land, post, time);
			}
		}
	}

	private static double nearest(ServerLevel level, BlockPos at) {
		double least = Double.MAX_VALUE;
		for (ServerPlayer player : level.players()) {
			if (!player.isSpectator()) {
				least = Math.min(least, Math.hypot(player.getX() - at.getX(), player.getZ() - at.getZ()));
			}
		}
		return least;
	}

	private static void put(ServerLevel level, Country land, Post post, long time) {
		CompoundTag kept = SparedBook.person(level, post.id());
		if (kept.getBooleanOr("dead", false) || kept.getLongOr("back", 0L) > time) {
			return;
		}
		boolean fresh = kept.isEmpty() || kept.contains("back");
		CompoundTag from = fresh ? SparedKnown.from(level, post.id()) : kept;
		String wears = SparedFaces.wears(post);
		if (wears != null && !SparedBook.person(level, wears).isEmpty()) {
			// (somebody else's face, and their name with it)
			from = SparedBook.person(level, wears);
			fresh = false;
		}
		RandomSource random = RandomSource.create(level.getSeed() ^ post.id().hashCode() * 31L ^ time * (fresh ? 1L : 0L));
		BlockPos at = stand(level, land, post, random);
		if (at != null) {
			put(level, post, at, from, fresh, random);
		}
	}

	/** {@code post} at {@code at}, as {@code from} has them, or somebody new for an empty one. Whether they're there. */
	private static boolean put(ServerLevel level, Post post, BlockPos at, CompoundTag from, boolean fresh, RandomSource random) {
		PathfinderMob mob;
		boolean female = from.isEmpty() ? random.nextBoolean() : from.getBooleanOr("female", false);
		if (post.role() == Role.OTHER) {
			ServerPlayer you = level.getServer().getPlayerList().getPlayer(java.util.UUID.fromString(post.id().substring(OTHER.length())));
			mob = you == null ? null : SparedPeople.other(you, level, Vec3.atBottomCenterOf(at));
		} else {
			String worn = SparedFaces.wears(post);
			Post as = worn == null ? null : POSTS.stream().filter(p -> p.id().equals(worn)).findFirst().orElse(null);
			String clothes = as != null ? as.role().looks == 0 ? as.role().clothes : as.role().clothes + "_" + Math.floorMod(as.id().hashCode() >> 3, as.role().looks) : post.role().looks == 0 ? post.role().clothes : post.role().clothes + "_" + Math.floorMod(post.id().hashCode() >> 3, post.role().looks);
			mob = SparedPeople.spawn(level, Vec3.atBottomCenterOf(at), random.nextFloat() * 360.0F, female, clothes, from.getStringOr("name", ""), from.getCompoundOrEmpty("look"));
		}
		if (mob == null) {
			return false;
		}
		mob.addTag(ID + post.id());
		AttributeInstance health = mob.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.setBaseValue(post.role().health);
			mob.setHealth(mob.getMaxHealth());
		}
		if (post.role().holds != null) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(post.role().holds));
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.05F);
		}
		if (post.role() == Role.GUARD || post.role() == Role.CAPTAIN) {
			mob.setItemSlot(EquipmentSlot.HEAD, new ItemStack(post.role() == Role.CAPTAIN ? Items.IRON_HELMET : Items.CHAINMAIL_HELMET));
			mob.setItemSlot(EquipmentSlot.CHEST, new ItemStack(post.role() == Role.CAPTAIN ? Items.IRON_CHESTPLATE : Items.CHAINMAIL_CHESTPLATE));
			mob.setDropChance(EquipmentSlot.HEAD, 0.05F);
			mob.setDropChance(EquipmentSlot.CHEST, 0.05F);
		}
		if (post.role() == Role.CHAMPION) {
			SparedEnd.champion(mob);
		}
		if (post.role() == Role.HUNTER || post.role() == Role.ROBBER) {
			PowersCompat.give(mob, post.role() == Role.ROBBER ? "wind" : HUNTS[Math.floorMod(post.id().hashCode(), HUNTS.length)], 0);
		}
		ABOUT.put(post.id(), mob);
		WHO.put(post.id(), post);
		if (fresh && post.role() != Role.OTHER && !AFTER.containsKey(post.id())) {
			CompoundTag who = new CompoundTag();
			who.putString("name", mob.getName().getString());
			who.putBoolean("female", female);
			who.put("look", SparedPeople.look(mob));
			who.putBoolean("known", !from.isEmpty());
			SparedBook.person(level, post.id(), who);
		}
		return true;
	}

	// ---------------------------------------------------------------- those who come for you

	/** Somebody of {@code role} comes for {@code prey} from {@code at}, for a few minutes. False with no room for more of them. */
	static boolean loose(ServerLevel level, String id, Role role, BlockPos at, ServerPlayer prey) {
		return loose(level, id, role, at, prey, false);
	}

	/** Somebody of {@code role} goes along with {@code leader} for a while, and fights what they'd fight. */
	static boolean friend(ServerLevel level, String id, Role role, BlockPos at, ServerPlayer leader) {
		return loose(level, id, role, at, leader, true);
	}

	private static boolean loose(ServerLevel level, String id, Role role, BlockPos at, ServerPlayer prey, boolean friend) {
		if (ABOUT.size() >= MOST || about(id) != null) {
			return false;
		}
		AFTER.put(id, new After(prey.getUUID(), level.getGameTime() + (friend ? ALONG : HUNT), friend));
		FLED.remove(id);
		if (!put(level, new Post(id, role, Place.TOWN, 0, 0, 0), at, new CompoundTag(), true, level.getRandom())) {
			AFTER.remove(id);
			return false;
		}
		return true;
	}

	/** {@code id} has what they came for, and runs. */
	static void flee(String id, long time) {
		FLED.putIfAbsent(id, time);
	}

	/** Nobody has {@code id}'s place until {@code time}. */
	static void away(ServerLevel level, String id, long time) {
		CompoundTag who = SparedBook.person(level, id).copy();
		who.putLong("back", time);
		SparedBook.person(level, id, who);
	}

	/** The ground at (x, z), to stand on; null where it isn't loaded or is under water. */
	static @Nullable BlockPos top(ServerLevel level, double x, double z) {
		BlockPos at = BlockPos.containing(x, 0.0, z);
		if (!level.isLoaded(at)) {
			return null;
		}
		return floor(level, at.atY(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ())), 2);
	}

	/** One who's come for somebody goes after them, or runs with what they took, and is gone when it's over. */
	private static void chase(ServerLevel level, Post post, PathfinderMob mob, After after, long time) {
		ServerPlayer prey = level.getServer().getPlayerList().getPlayer(after.prey());
		Long fled = FLED.get(post.id());
		boolean over = prey == null || prey.level() != level || !prey.isAlive() || time > after.until() || mob.distanceToSqr(prey) > 90.0 * 90.0 || !after.friend() && post.role() == Role.HUNTER && !SparedBook.of(prey).hunted
			|| fled != null && time - fled > RUNS;
		if (over) {
			mob.discard();
			ABOUT.remove(post.id());
			AFTER.remove(post.id());
			FLED.remove(post.id());
		} else if (fled != null) {
			if (mob.getNavigation().isDone()) {
				Vec3 to = mob.position().subtract(prey.position()).multiply(1.0, 0.0, 1.0).normalize().scale(16.0).add(mob.position());
				mob.getNavigation().moveTo(to.x, to.y, to.z, 1.15);
			}
		} else if (after.friend()) {
			LivingEntity foe = null;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES), e -> e != mob && e != prey && e.isAlive() && !(e instanceof ServerPlayer))) {
				if ((hates(level, post.side(), e, time) || e instanceof SparedArms) && (foe == null || e.distanceToSqr(mob) < foe.distanceToSqr(mob)) && mob.hasLineOfSight(e)) {
					foe = e;
				}
			}
			if (foe != null) {
				PowersCompat.brawl(level, mob, foe, post.role().blow, post.role().rank);
			} else {
				mob.setTarget(null);
				if (mob.distanceToSqr(prey) > 25.0) {
					mob.getNavigation().moveTo(prey, 1.15);
				}
			}
		} else {
			PowersCompat.brawl(level, mob, prey, post.role().blow, post.role().rank);
		}
	}

	/** What the west's hunters can do. */
	private static final String[] HUNTS = {"wind", "earth", "cryo"};

	/** The ground of {@code place}, as it was made. */
	static int ground(ServerLevel level, Country land, Place place) {
		return GROUND.computeIfAbsent(place, p -> SparedSites.ground(level, land, p));
	}

	/** Somewhere to stand at {@code post}'s own spot, or near it for those who go about; null while its land isn't there. */
	private static @Nullable BlockPos stand(ServerLevel level, Country land, Post post, RandomSource random) {
		BlockPos middle = post.middle(level, land);
		if (post.id().startsWith("feint_")) {
			return top(level, middle.getX() + post.x(), middle.getZ() + post.z());
		}
		for (int i = 0; i < 12; i++) {
			int wide = post.roams() == 0 ? i / 4 : Math.max(1, post.roams());
			BlockPos feet = floor(level, middle.offset(post.x() + (wide == 0 ? 0 : random.nextInt(wide * 2 + 1) - wide), 1, post.z() + (wide == 0 ? 0 : random.nextInt(wide * 2 + 1) - wide)), 3);
			if (feet != null) {
				return feet;
			}
		}
		return null;
	}

	/** The nearest place to stand over or under {@code at}, within {@code far}. */
	static @Nullable BlockPos floor(ServerLevel level, BlockPos at, int far) {
		if (!level.isLoaded(at)) {
			return null;
		}
		for (int d = 0; d <= far; d++) {
			for (int way = 1; way >= -1; way -= 2) {
				BlockPos feet = at.offset(0, d * way, 0), under = feet.below();
				if (level.getBlockState(under).isFaceSturdy(level, under, Direction.UP) && clear(level, feet) && clear(level, feet.above())) {
					return feet;
				}
			}
		}
		return null;
	}

	private static boolean clear(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && level.getFluidState(pos).isEmpty();
	}

	// ---------------------------------------------------------------- what they do

	private static void think(ServerLevel level, Country land, @Nullable Post post, PathfinderMob mob, long time) {
		if (post == null) {
			return;
		}
		if (post.role() == Role.BOSS && SparedFoundry.carried()) {
			return;
		}
		After after = AFTER.get(post.id());
		if (after != null) {
			chase(level, post, mob, after, time);
			return;
		}
		if (SparedFaces.think(level, post, mob, time)) {
			return;
		}
		if (post.role() == Role.CHAMPION) {
			SparedEnd.mend(level, mob, time);
		}
		if (post.role() == Role.SHOOTER && SparedParley.yielded(level)) {
			mob.setTarget(null);
			mob.getNavigation().stop();
			return;
		}
		if (post.role() == Role.ROBBER && SparedRoad.caught()) {
			mob.setTarget(null);
			ServerPlayer leader = SparedRoad.leader(level);
			if (leader != null && mob.distanceToSqr(leader) > 16.0) {
				mob.getNavigation().moveTo(leader, 1.0);
			} else {
				mob.getNavigation().stop();
			}
			return;
		}
		if (post.role().fights()) {
			LivingEntity foe = foe(level, land, post, mob, time);
			if (foe != null) {
				if (mob.getTarget() == null && foe instanceof ServerPlayer player) {
					Speech.say(level, mob, Component.translatable("speech.jaymoskingdoms.spared." + (post.role() == Role.SHOOTER ? "found" : post.role().lone() ? "under" : post.role().outlaw() ? "rob" : post.side() == Side.EAST ? "halt" : "hunt") + "." + mob.getRandom().nextInt(3)), Speech.RED, 24.0);
				}
				if (post.role() == Role.SHOOTER && SparedParley.aims(level, mob, foe, time)) {
					return;
				}
				PowersCompat.brawl(level, mob, foe, post.role() == Role.CHAMPION ? SparedEnd.blow(mob) : post.role().blow, post.role().rank);
				return;
			}
			mob.setTarget(null);
		} else if (mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() < 100) {
			// (off, away from whoever it was)
			Vec3 away = mob.position().subtract(mob.getLastHurtByMob().position()).multiply(1.0, 0.0, 1.0).normalize().scale(10.0).add(mob.position());
			mob.getNavigation().moveTo(away.x, away.y, away.z, 1.1);
			return;
		}
		if (!mob.getNavigation().isDone()) {
			return;
		}
		BlockPos middle = post.middle(level, land), home = middle.offset(post.x(), 1, post.z());
		double off = Math.hypot(mob.getX() - home.getX() - 0.5, mob.getZ() - home.getZ() - 0.5);
		if (off > post.roams() + 1.5) {
			mob.getNavigation().moveTo(home.getX() + 0.5, home.getY(), home.getZ() + 0.5, 0.7);
		} else if (post.roams() > 0 && mob.getRandom().nextInt(level.isDarkOutside() ? 90 : 26) == 0) {
			int r = post.roams();
			BlockPos to = floor(level, home.offset(mob.getRandom().nextInt(r * 2 + 1) - r, 0, mob.getRandom().nextInt(r * 2 + 1) - r), 5);
			if (to != null) {
				mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.55);
			}
		} else if (level.getNearestPlayer(mob, 7.0) instanceof ServerPlayer near) {
			mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
		}
	}

	/** Whoever {@code mob} should be going for, or null: those its side's angry with or wants, whatever would hurt anybody, and the other side's fighters. */
	private static @Nullable LivingEntity foe(ServerLevel level, Country land, Post post, PathfinderMob mob, long time) {
		BlockPos home = post.middle(level, land);
		LivingEntity best = null;
		double least = SEES * SEES;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES), e -> e != mob && e.isAlive())) {
			double d = e.distanceToSqr(mob);
			if (d >= least || !(post.role().lone() ? e instanceof ServerPlayer p && !p.isCreative() && !p.isSpectator() : post.role().outlaw() ? robs(e, time) : hates(level, post.side(), e, time)) || Math.hypot(e.getX() - home.getX(), e.getZ() - home.getZ()) > post.place().clear + CHASES || !mob.hasLineOfSight(e)) {
				continue;
			}
			best = e;
			least = d;
		}
		return best;
	}

	/** Whether {@code side} goes for {@code e} on sight. */
	static boolean hates(ServerLevel level, Side side, LivingEntity e, long time) {
		if (!(e instanceof Enemy) && SparedParley.truce(level, e)) {
			return e instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator() && angry(side, player, time);
		}
		if (e instanceof ServerPlayer player) {
			return !player.isCreative() && !player.isSpectator() && (angry(side, player, time) || !SparedEnd.forgives(level, side) && SparedLaw.wants(side, player));
		}
		Post post = post(e);
		if (post != null) {
			return post.role().outlaw() ? !(post.role() == Role.ROBBER && SparedRoad.caught() || post.role().lone()) : post.side() != side && post.role().fights() && !SparedEnd.over(level) && !SparedEnd.waiting(level);
		}
		return e instanceof Enemy && e instanceof Mob mob && !(mob instanceof net.minecraft.world.entity.monster.Creeper);
	}

	/** Whether the robber on the road goes for {@code e}: whoever has a crate, or has struck them. */
	private static boolean robs(LivingEntity e, long time) {
		return e instanceof ServerPlayer player && !player.isCreative() && !player.isSpectator()
			&& (SparedRoad.carries(player) || ANGER.getOrDefault(SparedRoad.ROBBER + ":" + player.getUUID(), 0L) > time);
	}

	/** The robber's been asked nicely. */
	static void provoke(ServerPlayer player) {
		ANGER.put(SparedRoad.ROBBER + ":" + player.getUUID(), player.level().getGameTime() + ANGRY);
	}

	static boolean angry(Side side, ServerPlayer player, long time) {
		return ANGER.getOrDefault(side + ":" + player.getUUID(), 0L) > time;
	}

	static void anger(Side side, ServerPlayer player, long until) {
		if (until <= 0L) {
			ANGER.remove(side + ":" + player.getUUID());
		} else {
			ANGER.merge(side + ":" + player.getUUID(), until, Math::max);
		}
	}

	private static void struck(LivingEntity hurt, DamageSource source) {
		Post post = post(hurt);
		if (hurt instanceof ServerPlayer robbed && source.getEntity() instanceof PathfinderMob robber && robbed.level() instanceof ServerLevel level) {
			Post by = post(robber);
			if (by != null && by.role().outlaw()) {
				SparedRoad.snatch(level, robbed, robber, by.id());
			}
		}
		if (post != null && post.role().outlaw()) {
			if (source.getEntity() instanceof ServerPlayer player) {
				if (post.role() == Role.FACE || post.role() == Role.ELDER) {
					if (hurt.level() instanceof ServerLevel level) {
						SparedFaces.struck(level, post, hurt);
					}
					return;
				}
				if (post.role() == Role.SHOOTER) {
					if (hurt.isAlive() && hurt.getHealth() < hurt.getMaxHealth() * SparedParley.GIVES_UP && hurt.level() instanceof ServerLevel level && !SparedParley.yielded(level)) {
						SparedParley.yield_(level, hurt);
					}
					return;
				}
				provoke(player);
				if (post.role() == Role.ROBBER && !SparedRoad.caught() && hurt.isAlive() && hurt.getHealth() < hurt.getMaxHealth() * SparedRoad.GIVES_UP && hurt.level() instanceof ServerLevel level) {
					SparedRoad.yield_(level, hurt, player);
				}
			}
			return;
		}
		if (post != null && source.getEntity() instanceof ServerPlayer player && !player.isCreative()) {
			anger(post.side(), player, hurt.level().getGameTime() + ANGRY);
		}
	}

	private static void died(LivingEntity dead, DamageSource source) {
		Post post = post(dead);
		if (post == null || !(dead.level() instanceof ServerLevel level)) {
			return;
		}
		ABOUT.remove(post.id(), dead);
		if (!dead.getOffhandItem().isEmpty() && post.role().outlaw()) {
			dead.spawnAtLocation(level, dead.getOffhandItem().copy());
			dead.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, ItemStack.EMPTY);
		}
		if (AFTER.remove(post.id()) != null) {
			FLED.remove(post.id());
			return;
		}
		CompoundTag who = SparedBook.person(level, post.id()).copy();
		if (post.role().one()) {
			who.putBoolean("dead", true);
		} else {
			who.putLong("back", level.getGameTime() + REPLACED);
		}
		SparedBook.person(level, post.id(), who);
		if (post.role() == Role.ELDER) {
			SparedFaces.over(level, null, dead.position());
			return;
		}
		if (post.role() == Role.FACE) {
			return;
		}
		if (post.role() == Role.SHOOTER) {
			SparedParley.killed(level, source.getEntity() instanceof ServerPlayer player ? player : null);
			return;
		}
		if (post.role() == Role.MOURNER && !(source.getEntity() instanceof ServerPlayer)) {
			return;
		}
		if (post.role() == Role.ROBBER) {
			if (source.getEntity() instanceof ServerPlayer player) {
				SparedRoad.killed(level, player);
			}
		} else if (source.getEntity() instanceof ServerPlayer player) {
			SparedLaw.killed(level, player, dead, post);
		}
	}
}
