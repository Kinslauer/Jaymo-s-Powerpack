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
	/** Another takes a dead one's place after so long (ticks). */
	private static final long REPLACED = 48000L;
	/** Whoever strikes one of them is their side's foe for this long (ticks). */
	private static final int ANGRY = 1200;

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
		HUNTER(Side.WEST, "hunter", 2, Items.IRON_AXE, 38.0, 6.0F, 3), WEST(Side.WEST, "west", 4, null, 20.0, 0.0F, 0), OTHER(null, "", 0, Items.IRON_SWORD, 40.0, 6.0F, 3);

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
			return this == LORD || this == HEAD || this == OTHER;
		}
	}

	/** One of them: where they belong (from the middle of their place) and how far from there they go about. */
	record Post(String id, Role role, Place place, int x, int z, int roams) {
		Side side() {
			return this.role.side != null ? this.role.side : this.place.dx > 0 ? Side.EAST : Side.WEST;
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
		all.add(new Post("foreman", Role.FOREMAN, Place.FOUNDRY, -22, -10, 4));
		all.add(new Post(HEAD, Role.HEAD, Place.TOWN, 0, -33, 2));
		all.add(new Post("greeter", Role.GREETER, Place.TOWN, 46, -4, 2));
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
			if (mob.isAlive() && (time + i++) % THINKS == 0L && !com.jaymoskingdoms.SparedPeople.held(mob)) {
				think(level, land, WHO.get(e.getKey()), mob, time);
			}
		}
	}

	/** The nobody-there half of it: everybody's taken in. */
	static void home() {
		ABOUT.values().forEach(Entity::discard);
		ABOUT.clear();
	}

	private static void rollcall(ServerLevel level, Country land, long time) {
		ABOUT.values().removeIf(mob -> mob.isRemoved() || !mob.isAlive());
		List<Post> all = new ArrayList<>(POSTS);
		for (ServerPlayer player : level.players()) {
			// (the other you: on the side you didn't join)
			Side side = SparedBook.of(player).side;
			if (side != null) {
				all.add(new Post(OTHER + player.getStringUUID(), Role.OTHER, side == Side.WEST ? Place.CITY : Place.TOWN, side == Side.WEST ? -52 : 12, side == Side.WEST ? -58 : 8, 10));
			}
		}
		for (Post post : all) {
			PathfinderMob mob = ABOUT.get(post.id());
			double near = nearest(level, land.at(post.place()));
			if (mob != null) {
				if (near > SLEEPS && nearest(level, mob.blockPosition()) > SLEEPS) {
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
		RandomSource random = RandomSource.create(level.getSeed() ^ post.id().hashCode() * 31L ^ time * (fresh ? 1L : 0L));
		BlockPos at = stand(level, land, post, random);
		if (at == null) {
			return;
		}
		PathfinderMob mob;
		boolean female = from.isEmpty() ? random.nextBoolean() : from.getBooleanOr("female", false);
		if (post.role() == Role.OTHER) {
			ServerPlayer you = level.getServer().getPlayerList().getPlayer(java.util.UUID.fromString(post.id().substring(OTHER.length())));
			mob = you == null ? null : SparedPeople.other(you, level, Vec3.atBottomCenterOf(at));
		} else {
			String clothes = post.role().looks == 0 ? post.role().clothes : post.role().clothes + "_" + Math.floorMod(post.id().hashCode() >> 3, post.role().looks);
			mob = SparedPeople.spawn(level, Vec3.atBottomCenterOf(at), random.nextFloat() * 360.0F, female, clothes, from.getStringOr("name", ""), from.getCompoundOrEmpty("look"));
		}
		if (mob == null) {
			return;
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
		if (post.role() == Role.HUNTER) {
			PowersCompat.give(mob, HUNTS[Math.floorMod(post.id().hashCode(), HUNTS.length)], 0);
		}
		ABOUT.put(post.id(), mob);
		WHO.put(post.id(), post);
		if (fresh && post.role() != Role.OTHER) {
			CompoundTag who = new CompoundTag();
			who.putString("name", mob.getName().getString());
			who.putBoolean("female", female);
			who.put("look", SparedPeople.look(mob));
			who.putBoolean("known", !from.isEmpty());
			SparedBook.person(level, post.id(), who);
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
		BlockPos middle = land.at(post.place()).atY(ground(level, land, post.place()));
		for (int i = 0; i < 12; i++) {
			int wide = post.roams() == 0 ? i / 4 : Math.max(1, post.roams());
			BlockPos feet = floor(level, middle.offset(post.x() + (wide == 0 ? 0 : random.nextInt(wide * 2 + 1) - wide), 1, post.z() + (wide == 0 ? 0 : random.nextInt(wide * 2 + 1) - wide)), 5);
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
		if (post.role().fights()) {
			LivingEntity foe = foe(level, land, post, mob, time);
			if (foe != null) {
				if (mob.getTarget() == null && foe instanceof ServerPlayer player) {
					Speech.say(level, mob, Component.translatable("speech.jaymoskingdoms.spared." + (post.side() == Side.EAST ? "halt" : "hunt") + "." + mob.getRandom().nextInt(3)), Speech.RED, 24.0);
				}
				PowersCompat.brawl(level, mob, foe, post.role().blow, post.role().rank);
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
		BlockPos middle = land.at(post.place()).atY(ground(level, land, post.place())), home = middle.offset(post.x(), 1, post.z());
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
		BlockPos home = land.at(post.place());
		LivingEntity best = null;
		double least = SEES * SEES;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, mob.getBoundingBox().inflate(SEES), e -> e != mob && e.isAlive())) {
			double d = e.distanceToSqr(mob);
			if (d >= least || !hates(level, post.side(), e, time) || Math.hypot(e.getX() - home.getX(), e.getZ() - home.getZ()) > post.place().clear + CHASES || !mob.hasLineOfSight(e)) {
				continue;
			}
			best = e;
			least = d;
		}
		return best;
	}

	/** Whether {@code side} goes for {@code e} on sight. */
	static boolean hates(ServerLevel level, Side side, LivingEntity e, long time) {
		if (e instanceof ServerPlayer player) {
			return !player.isCreative() && !player.isSpectator() && (angry(side, player, time) || SparedLaw.wants(side, player));
		}
		Post post = post(e);
		if (post != null) {
			return post.side() != side && post.role().fights();
		}
		return e instanceof Enemy && e instanceof Mob mob && !(mob instanceof net.minecraft.world.entity.monster.Creeper) && !mob.isPersistenceRequired();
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
		if (post.role() != Role.OTHER) {
			CompoundTag who = SparedBook.person(level, post.id()).copy();
			if (post.role().one()) {
				who.putBoolean("dead", true);
			} else {
				who.putLong("back", level.getGameTime() + REPLACED);
			}
			SparedBook.person(level, post.id(), who);
		}
		if (source.getEntity() instanceof ServerPlayer player) {
			SparedLaw.killed(level, player, dead, post);
		}
	}
}
