package com.jaymoskingdoms.seas;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.KitchenCompat;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.VillagerHeritage;
import com.jaymoskingdoms.mixin.MobAccessor;
import com.jaymoskingdoms.mixin.TargetGoalAccessor;
import com.jaymoskingdoms.wild.SharkWays;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.fish.AbstractFish;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Sharks that follow blood ({@code docs/Sharks-Plan.md}, steps 1 to 4):
 * <ul>
 *   <li><b>Neutral until blood:</b> wild sharks in {@link #SHARKS} lose the goals that hunt players when they load, so
 *       an unhurt swimmer can pass them safely. They still hunt fish as they always did, and fight back if struck.</li>
 *   <li><b>Blood scent:</b> wound damage in water (not drowning, not bloodless mobs like skeletons) and edible severed
 *       limbs or soft viscera in water send a slow red wisp toward the nearest shark within {@link #RANGE} blocks.
 *       Only when the wisp arrives does the shark hunt.</li>
 *   <li><b>Prey ranks:</b> undead and guardians ({@link Rank#LOW}), most mobs and players ({@link Rank#MID}), fish and
 *       edible limbs/viscera ({@link Rank#HIGH}). A shark only switches strictly upward, so hurting a fish or dropping
 *       a limb in the water draws a shark off you.</li>
 *   <li><b>Bite and break off:</b> Alex's Mobs' frilled shark, the one with no such rhythm of its own, peels away
 *       briefly after landing a hit, then circles back (Cube Animals' shark has {@link SharkWays}' circling).</li>
 *   <li><b>Chainmail:</b> each piece of chainmail worn cuts shark bite damage by {@link #CHAINMAIL_REDUCTION} (15%).</li>
 * </ul>
 */
public final class BloodScent {
	/** Wild sharks steered by blood scent (data/jaymoskingdoms/tags/entity_type/sharks.json). */
	public static final TagKey<EntityType<?>> SHARKS = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("sharks"));
	/** Lowest-rank prey: undead and guardians. */
	public static final TagKey<EntityType<?>> PREY_LOW = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("shark_prey_low"));
	/** Highest-rank prey: fish and sea life. */
	public static final TagKey<EntityType<?>> PREY_HIGH = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("shark_prey_high"));
	/** Mobs that do not bleed (skeletons, golems, constructs). */
	public static final TagKey<EntityType<?>> NO_BLOOD = TagKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("shark_no_blood"));

	/** The damage that opens a wound (data/jaymoskingdoms/tags/damage_type/draws_blood.json). */
	public static final TagKey<DamageType> DRAWS_BLOOD = TagKey.create(Registries.DAMAGE_TYPE, JaymosKingdoms.id("draws_blood"));

	/** Alex's Mobs' hammerhead goes for anything at half health, players too, through a goal that names no players. */
	private static final Set<Identifier> HUNTS_THE_HURT = Set.of(Identifier.fromNamespaceAndPath("alexsmobs", "hammerhead_shark"));
	/** Sharks that do not already have their own retreat/circle-away bite rhythm. */
	private static final Set<Identifier> NEEDS_RETREAT = Set.of(Identifier.fromNamespaceAndPath("alexsmobs", "frilled_shark"));

	/** How far blood scent reaches (blocks), wisp speed (blocks/tick), arrival radius, and max lifetime (ticks). */
	public static final double RANGE = 32.0;
	/** Tideborn pack safety: this many Tideborn swimming within {@link #TIDEBORN_PACK_RANGE} blocks are left alone by sharks. */
	public static final int TIDEBORN_PACK_MIN = 3;
	public static final double TIDEBORN_PACK_RANGE = 16.0;
	/** Greyfins ("a shark's nose for blood") see blood scent wisps from this far off (blocks). */
	public static final double GREYFIN_SENSE_RANGE = 64.0;
	static final double WISP_SPEED = 0.35, ARRIVE_DIST = 1.8, MAX_WISP_DIST = 48.0;
	static final int WISP_LIFE = 160;
	/** Rate limits and caps to stay light on the server. */
	static final int SCENT_COOLDOWN = 20, GORE_SCENT_COOLDOWN = 60, GORE_CHECK_EVERY = 20, HUNT_EVERY = 10;
	static final int MAX_WISPS = 32, MAX_GREYFIN_WISPS = 16, MAX_TRACKED_GORE = 256;
	/** Hunt, meal, retreat, and fed timings (ticks). */
	static final int HUNT_GIVE_UP = 600, MEAL_GIVE_UP = 300, RETREAT_TICKS = 50, FED_TICKS = 100;
	static final double CHASE_SPEED = 1.4, RETREAT_DIST = 10.0, MEAL_REACH = 2.6;
	/** Damage reduction per piece of chainmail worn against a shark's bite (15% per piece, up to 60%). */
	public static final float CHAINMAIL_REDUCTION = 0.15F;

	private static final int BLOOD_COLOR = 0x8A1010;
	private static final EquipmentSlot[] ARMOR_SLOTS = {
		EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
	};

	/** Prey priority order. Sharks only switch strictly upward ({@link #canSwitch}). */
	public enum Rank {
		NONE(0),
		LOW(1),
		MID(2),
		HIGH(3);

		public final int level;

		Rank(int level) {
			this.level = level;
		}
	}

	private static final class Wisp {
		final ServerLevel level;
		Vec3 pos;
		final UUID shark;
		final @Nullable UUID prey;
		final Vec3 spot;
		final Rank rank;
		final boolean gore;
		final long born;

		Wisp(ServerLevel level, Vec3 pos, UUID shark, @Nullable UUID prey, Vec3 spot, Rank rank, boolean gore, long born) {
			this.level = level;
			this.pos = pos;
			this.shark = shark;
			this.prey = prey;
			this.spot = spot;
			this.rank = rank;
			this.gore = gore;
			this.born = born;
		}
	}

	private static final class Hunt {
		final @Nullable UUID prey;
		final Vec3 spot;
		final Rank rank;
		final boolean meal;
		final boolean gore;
		final long started;

		Hunt(@Nullable UUID prey, Vec3 spot, Rank rank, boolean meal, boolean gore, long started) {
			this.prey = prey;
			this.spot = spot;
			this.rank = rank;
			this.meal = meal;
			this.gore = gore;
			this.started = started;
		}
	}

	private static final class Retreat {
		final UUID prey;
		final long until;
		/** Set once it has turned away: the bite lands in the middle of its own attack goal, so it turns at the tick's end. */
		boolean away;

		Retreat(UUID prey, long until) {
			this.prey = prey;
			this.until = until;
		}
	}

	private static final class GreyfinWisp {
		final ServerLevel level;
		Vec3 pos;
		final UUID viewer;
		final long born;

		GreyfinWisp(ServerLevel level, Vec3 pos, UUID viewer, long born) {
			this.level = level;
			this.pos = pos;
			this.viewer = viewer;
			this.born = born;
		}
	}

	private static final List<Wisp> WISPS = new ArrayList<>();
	private static final List<GreyfinWisp> GREYFIN_WISPS = new ArrayList<>();
	private static final Map<UUID, Hunt> HUNTS = new HashMap<>();
	private static final Map<UUID, Retreat> RETREATS = new HashMap<>();
	private static final Map<UUID, Long> LAST_SCENT = new HashMap<>();
	private static final Map<UUID, Long> FED_UNTIL = new HashMap<>();
	private static final Map<UUID, ServerLevel> TRACKED_GORE = new HashMap<>();

	private BloodScent() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register(BloodScent::onLoad);
		ServerEntityEvents.ENTITY_UNLOAD.register(BloodScent::onUnload);
		ServerLivingEntityEvents.AFTER_DAMAGE.register(BloodScent::onDamage);
		// (AFTER_DAMAGE says nothing of a blow that kills: a cod dead in one hit bleeds here)
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (victim.level() instanceof ServerLevel level) {
				bleed(level, victim, source, level.getGameTime());
			}
		});
		ServerTickEvents.END_LEVEL_TICK.register(BloodScent::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> clear());
	}

	/** Clears all runtime state (on server stop or between tests). */
	public static void clear() {
		WISPS.clear();
		GREYFIN_WISPS.clear();
		HUNTS.clear();
		RETREATS.clear();
		LAST_SCENT.clear();
		FED_UNTIL.clear();
		TRACKED_GORE.clear();
	}

	/** Whether {@code entity} is Tideborn (player or villager/NPC). */
	public static boolean isTideborn(Entity entity) {
		if (entity instanceof Player player) {
			return Heritage.is(player, Heritage.Kind.TIDEBORN);
		}
		return VillagerHeritage.of(entity) == Heritage.Kind.TIDEBORN;
	}

	/** Whether {@code entity} is a Greyfin Tideborn ("a shark's nose for blood"). */
	public static boolean isGreyfin(Entity entity) {
		return HeritageVariants.of(entity) == HeritageVariants.Variant.GREYFIN;
	}

	/**
	 * Whether {@code entity} is a Tideborn swimming in a hunting pack of at least {@link #TIDEBORN_PACK_MIN} Tideborn
	 * within {@link #TIDEBORN_PACK_RANGE} blocks. Sharks leave a pack alone; a lone Tideborn is still hunted.
	 */
	public static boolean inTidebornPack(Entity entity) {
		if (entity == null || !entity.isAlive() || !entity.isInWater() || !isTideborn(entity)) {
			return false;
		}
		double maxDistSqr = TIDEBORN_PACK_RANGE * TIDEBORN_PACK_RANGE;
		List<LivingEntity> kin = entity.level().getEntitiesOfClass(LivingEntity.class,
			entity.getBoundingBox().inflate(TIDEBORN_PACK_RANGE),
			e -> e.isAlive() && e.isInWater() && !(e instanceof Player p && p.isSpectator())
				&& isTideborn(e) && e.distanceToSqr(entity) <= maxDistSqr);
		return kin.size() >= TIDEBORN_PACK_MIN;
	}

	/** How far {@code viewer} can see blood scent wisps in water (64 blocks for Greyfins, 32 for others). */
	public static double scentSightRange(Entity viewer) {
		return isGreyfin(viewer) ? GREYFIN_SENSE_RANGE : RANGE;
	}

	/** Whether {@code viewer} is within scent-sight range of {@code pos}. */
	public static boolean seesScentAt(Entity viewer, Vec3 pos) {
		double range = scentSightRange(viewer);
		return viewer.position().distanceToSqr(pos) <= range * range;
	}

	/** Active personal Greyfin scent wisps (for tests). */
	static int greyfinWispCount() {
		return GREYFIN_WISPS.size();
	}

	/** Whether {@code entity} is a wild shark governed by blood scent. */
	public static boolean isShark(Entity entity) {
		return entity.is(SHARKS);
	}

	/** Whether {@code current} prey rank can be overridden by {@code incoming}: only strictly upward. */
	public static boolean canSwitch(Rank current, Rank incoming) {
		return incoming.level > current.level;
	}

	/** Whether {@code source} is a wound that spills blood in water: a blow, blade, shot or blast, not drowning, poison or cold. */
	public static boolean isWound(DamageSource source) {
		return source.is(DRAWS_BLOOD);
	}

	/** Whether {@code entity} is a severed limb or soft viscera chunk that draws sharks in water. */
	public static boolean isEdibleGore(Entity entity) {
		return PowersCompat.ediblePart(entity) || KitchenCompat.edibleGib(entity);
	}

	/** Whether {@code entity} is a limb or viscera at all, even one that can't be eaten just now (carried, burning, nailed up). */
	private static boolean isGore(Entity entity) {
		return PowersCompat.isSeveredPart(entity) || KitchenCompat.edibleGib(entity);
	}

	/** The prey rank of {@code entity}, or {@link Rank#NONE} if it does not draw sharks. */
	public static Rank rankOf(Entity entity) {
		if (entity == null || isShark(entity)) {
			return Rank.NONE;
		}
		if (entity instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return Rank.NONE;
		}
		if (inTidebornPack(entity)) {
			return Rank.NONE;
		}
		if (isEdibleGore(entity)) {
			return Rank.HIGH;
		}
		if (!(entity instanceof LivingEntity)) {
			return Rank.NONE;
		}
		if (entity.is(NO_BLOOD) || entity.is(EntityTypeTags.SKELETONS)) {
			return Rank.NONE;
		}
		if (entity.is(PREY_LOW) || entity.is(EntityTypeTags.UNDEAD) || entity instanceof Guardian) {
			return Rank.LOW;
		}
		if (entity.is(PREY_HIGH) || entity instanceof AbstractFish) {
			return Rank.HIGH;
		}
		return Rank.MID;
	}

	/** Counts worn chainmail armor pieces (vanilla or modded chainmail). */
	public static int chainmailPieces(LivingEntity victim) {
		int count = 0;
		for (EquipmentSlot slot : ARMOR_SLOTS) {
			ItemStack stack = victim.getItemBySlot(slot);
			if (stack.isEmpty()) {
				continue;
			}
			if (stack.is(Items.CHAINMAIL_HELMET) || stack.is(Items.CHAINMAIL_CHESTPLATE)
				|| stack.is(Items.CHAINMAIL_LEGGINGS) || stack.is(Items.CHAINMAIL_BOOTS)) {
				count++;
				continue;
			}
			Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
			if (id != null && id.getPath().contains("chainmail")) {
				count++;
			}
		}
		return count;
	}

	/** Cuts shark bite damage by {@link #CHAINMAIL_REDUCTION} per worn piece of chainmail. */
	public static float biteDamage(LivingEntity victim, DamageSource source, float amount) {
		if (amount <= 0.0F || !(source.getEntity() instanceof Mob attacker) || !isShark(attacker)) {
			return amount;
		}
		int pieces = chainmailPieces(victim);
		if (pieces <= 0) {
			return amount;
		}
		return amount * Math.max(0.0F, 1.0F - CHAINMAIL_REDUCTION * pieces);
	}

	/** Takes a shark's hunting of players from it, so it stays neutral until something bleeds; its hunting of fish stays. */
	public static void makeNeutral(Mob shark) {
		boolean huntsTheHurt = HUNTS_THE_HURT.contains(BuiltInRegistries.ENTITY_TYPE.getKey(shark.getType()));
		((MobAccessor) shark).jaymoskingdoms$targets().removeAllGoals(goal -> {
			if (!(goal instanceof NearestAttackableTargetGoal<?>)) {
				return false;
			}
			Class<?> prey = ((TargetGoalAccessor) goal).jaymoskingdoms$targetType();
			return Player.class.isAssignableFrom(prey) || huntsTheHurt && prey == LivingEntity.class;
		});
	}

	/**
	 * Has {@code shark} drop whoever it's after for good. Clearing its target isn't enough: a fighting-back goal still
	 * running remembers who struck it and sets them as the target again.
	 */
	private static void letGo(Mob shark) {
		for (WrappedGoal goal : ((MobAccessor) shark).jaymoskingdoms$targets().getAvailableGoals()) {
			if (goal.isRunning()) {
				goal.stop();
			}
		}
		shark.setLastHurtByMob(null);
		shark.setTarget(null);
	}

	/** Whether {@code shark} is on its way to a meal (a limb, viscera, or where something died). */
	static boolean feeding(Mob shark) {
		Hunt hunt = HUNTS.get(shark.getUUID());
		return hunt != null && hunt.meal;
	}

	/** Whether {@code shark} is after {@code prey} by its blood. */
	public static boolean hunting(Mob shark, LivingEntity prey) {
		Hunt hunt = HUNTS.get(shark.getUUID());
		return hunt != null && !hunt.meal && prey.getUUID().equals(hunt.prey);
	}

	/** Whether {@code shark} has just fed and is calm. */
	static boolean fed(Mob shark) {
		return FED_UNTIL.getOrDefault(shark.getUUID(), Long.MIN_VALUE) > shark.level().getGameTime();
	}

	/** Whether {@code shark} is fed, feeding, or after better prey than {@code other}: a ship's pack leaves it to that. */
	public static boolean busy(Mob shark, @Nullable LivingEntity other) {
		Hunt hunt = HUNTS.get(shark.getUUID());
		return fed(shark) || hunt != null && (hunt.meal || other == null || hunt.rank.level > rankOf(other).level);
	}

	/** Sends {@code shark} to feed where something of {@code rank} died, if that's better than what it's after. */
	public static void sendToSpot(ServerLevel level, Mob shark, Vec3 spot, Rank rank) {
		if (isShark(shark) && !fed(shark) && canSwitch(currentRank(level, shark), rank)) {
			feedOn(shark, null, spot, rank, level.getGameTime());
		}
	}

	private static void feedOn(Mob shark, @Nullable UUID gore, Vec3 spot, Rank rank, long now) {
		RETREATS.remove(shark.getUUID());
		letGo(shark);
		HUNTS.put(shark.getUUID(), new Hunt(gore, spot, rank, true, gore != null, now));
		shark.getNavigation().moveTo(spot.x, spot.y, spot.z, CHASE_SPEED);
	}

	private static boolean needsRetreat(Mob shark) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(shark.getType());
		return id != null && NEEDS_RETREAT.contains(id);
	}

	private static void onLoad(Entity entity, ServerLevel level) {
		if (entity instanceof Mob mob && isShark(mob)) {
			makeNeutral(mob);
		} else if (TRACKED_GORE.size() < MAX_TRACKED_GORE && isGore(entity)) {
			TRACKED_GORE.put(entity.getUUID(), level);
		}
	}

	private static void onUnload(Entity entity, ServerLevel level) {
		UUID id = entity.getUUID();
		TRACKED_GORE.remove(id);
		HUNTS.remove(id);
		RETREATS.remove(id);
		LAST_SCENT.remove(id);
		FED_UNTIL.remove(id);
	}

	private static void onDamage(LivingEntity victim, DamageSource source, float base, float taken, boolean blocked) {
		if (taken <= 0.0F || !(victim.level() instanceof ServerLevel level)) {
			return;
		}
		long now = level.getGameTime();
		if (source.getEntity() instanceof Mob attacker && isShark(attacker)) {
			if (chainmailPieces(victim) > 0) {
				level.playSound(null, victim.getX(), victim.getY(), victim.getZ(), SoundEvents.CHAIN_HIT, SoundSource.PLAYERS, 0.9F, 1.1F);
			}
			// Sharks that don't already retreat after a bite peel off and circle back
			if (needsRetreat(attacker)) {
				RETREATS.put(attacker.getUUID(), new Retreat(victim.getUUID(), now + RETREAT_TICKS));
			}
		}
		bleed(level, victim, source, now);
	}

	/** A wound in the water, or a death by one, sends a red wisp of scent toward the nearest shark. */
	private static void bleed(ServerLevel level, LivingEntity victim, DamageSource source, long now) {
		if (!victim.isInWater() || !isWound(source)) {
			return;
		}
		Rank rank = rankOf(victim);
		if (rank == Rank.NONE) {
			return;
		}
		// (a shark at its own fishing calls no others, or one shoal would keep every shark near it feeding without end)
		if (rank == Rank.HIGH && source.getEntity() instanceof Mob m && isShark(m)) {
			return;
		}
		UUID victimId = victim.getUUID();
		if (victim.isAlive() && LAST_SCENT.getOrDefault(victimId, Long.MIN_VALUE) + SCENT_COOLDOWN > now) {
			return;
		}
		// If a shark just killed its meal in one bite, don't re-trigger that same shark on the corpse
		UUID skipShark = !victim.isAlive() && source.getEntity() instanceof Mob m && isShark(m) ? m.getUUID() : null;
		Vec3 origin = victim.position().add(0.0, victim.getBbHeight() * 0.5, 0.0);
		boolean sent = emitWisp(level, origin, victim.isAlive() ? victimId : null,
			victim.position(), rank, false, skipShark, now);
		sent |= emitGreyfinWisps(level, origin, victimId, now);
		if (sent) {
			LAST_SCENT.put(victimId, now);
		}
	}

	private static void turnAway(ServerLevel level, Mob shark, @Nullable Entity victim) {
		letGo(shark);
		if (victim == null) {
			return;
		}
		Vec3 away = shark.position().subtract(victim.position());
		if (away.lengthSqr() < 1.0E-4) {
			away = new Vec3(1.0, 0.0, 0.0);
		} else {
			away = away.normalize();
		}
		Vec3 dest = shark.position().add(away.scale(RETREAT_DIST));
		shark.getNavigation().moveTo(dest.x, Math.min(dest.y, level.getSeaLevel() - 1.5), dest.z, CHASE_SPEED);
	}

	/** Finds the nearest eligible shark within {@link #RANGE} and launches a wisp toward it. */
	private static boolean emitWisp(ServerLevel level, Vec3 origin, @Nullable UUID prey, Vec3 spot, Rank rank,
		boolean gore, @Nullable UUID skipShark, long now) {
		if (WISPS.size() >= MAX_WISPS) {
			return false;
		}
		List<Mob> sharks = level.getEntitiesOfClass(Mob.class,
			new net.minecraft.world.phys.AABB(origin, origin).inflate(RANGE),
			m -> isShark(m) && !PowersCompat.isSharkPup(m) && m.isAlive() && m.isInWater() && (skipShark == null || !skipShark.equals(m.getUUID())));
		Mob best = null;
		double bestDist = RANGE * RANGE;
		for (Mob shark : sharks) {
			if (fed(shark)) {
				continue;
			}
			if (!canSwitch(currentRank(level, shark), rank)) {
				continue;
			}
			double d = shark.distanceToSqr(origin);
			if (d <= bestDist) {
				bestDist = d;
				best = shark;
			}
		}
		if (best == null) {
			return false;
		}
		WISPS.add(new Wisp(level, origin, best.getUUID(), prey, spot, rank, gore, now));
		return true;
	}

	private static Rank currentRank(ServerLevel level, Mob shark) {
		Hunt hunt = HUNTS.get(shark.getUUID());
		if (hunt != null) {
			return hunt.rank;
		}
		LivingEntity target = shark.getTarget();
		if (target != null && target.isAlive()) {
			return rankOf(target);
		}
		return Rank.NONE;
	}

	/** Sends personal blood-scent wisps to any Greyfin player in water within {@link #GREYFIN_SENSE_RANGE} blocks. */
	private static boolean emitGreyfinWisps(ServerLevel level, Vec3 origin, @Nullable UUID skipViewer, long now) {
		if (GREYFIN_WISPS.size() >= MAX_GREYFIN_WISPS) {
			return false;
		}
		boolean any = false;
		double maxDistSqr = GREYFIN_SENSE_RANGE * GREYFIN_SENSE_RANGE;
		for (ServerPlayer player : level.players()) {
			if (GREYFIN_WISPS.size() >= MAX_GREYFIN_WISPS) {
				break;
			}
			if (!player.isAlive() || player.isSpectator() || !player.isInWater() || !isGreyfin(player)) {
				continue;
			}
			if (skipViewer != null && skipViewer.equals(player.getUUID())) {
				continue;
			}
			if (player.position().distanceToSqr(origin) <= maxDistSqr) {
				GREYFIN_WISPS.add(new GreyfinWisp(level, origin, player.getUUID(), now));
				any = true;
			}
		}
		return any;
	}

	private static void tick(ServerLevel level) {
		long now = level.getGameTime();
		if (!WISPS.isEmpty()) {
			tickWisps(level, now);
		}
		if (!GREYFIN_WISPS.isEmpty()) {
			tickGreyfinWisps(level, now);
		}
		if (now % GORE_CHECK_EVERY == 0 && !TRACKED_GORE.isEmpty()) {
			tickGore(level, now);
		}
		if (!RETREATS.isEmpty()) {
			tickRetreats(level, now);
		}
		if (now % HUNT_EVERY == 0) {
			if (!HUNTS.isEmpty()) {
				tickHunts(level, now);
			}
			if (now % 200 == 0) {
				LAST_SCENT.values().removeIf(t -> t + GORE_SCENT_COOLDOWN < now);
				FED_UNTIL.values().removeIf(t -> t < now);
			}
		}
	}

	private static void tickWisps(ServerLevel level, long now) {
		for (Iterator<Wisp> it = WISPS.iterator(); it.hasNext(); ) {
			Wisp w = it.next();
			if (w.level != level) {
				continue;
			}
			if (now - w.born > WISP_LIFE) {
				it.remove();
				continue;
			}
			Entity target = level.getEntity(w.shark);
			if (!(target instanceof Mob shark) || !shark.isAlive() || !shark.isInWater()) {
				it.remove();
				continue;
			}
			Vec3 dest = shark.position().add(0.0, shark.getBbHeight() * 0.5, 0.0);
			Vec3 delta = dest.subtract(w.pos);
			double distSqr = delta.lengthSqr();
			if (distSqr > MAX_WISP_DIST * MAX_WISP_DIST) {
				it.remove();
				continue;
			}
			if (distSqr <= ARRIVE_DIST * ARRIVE_DIST) {
				arrive(level, shark, w, now);
				it.remove();
				continue;
			}
			w.pos = w.pos.add(delta.normalize().scale(WISP_SPEED));
			long age = now - w.born;
			emitWispParticles(level, w.pos, age);
		}
	}

	private static void emitWispParticles(ServerLevel level, Vec3 pos, long age) {
		boolean blood = age % 2 == 0;
		boolean bubble = age % 4 == 0;
		if (!blood && !bubble) {
			return;
		}
		if (blood) {
			level.sendParticles(PowersCompat.blood(BLOOD_COLOR, 1.1F), pos.x, pos.y, pos.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
		if (bubble) {
			level.sendParticles(ParticleTypes.BUBBLE, pos.x, pos.y, pos.z, 1, 0.06, 0.06, 0.06, 0.01);
		}
		// Greyfins see wisps beyond vanilla's 32-block particle cutoff, out to GREYFIN_SENSE_RANGE (64 blocks)
		double minDistSqr = RANGE * RANGE;
		double maxDistSqr = GREYFIN_SENSE_RANGE * GREYFIN_SENSE_RANGE;
		for (ServerPlayer player : level.players()) {
			if (!player.isAlive() || player.isSpectator() || !isGreyfin(player)) {
				continue;
			}
			double d2 = player.position().distanceToSqr(pos);
			if (d2 > minDistSqr && d2 <= maxDistSqr) {
				if (blood) {
					level.sendParticles(player, PowersCompat.blood(BLOOD_COLOR, 1.4F), true, false, pos.x, pos.y, pos.z, 1, 0.05, 0.05, 0.05, 0.0);
				}
				if (bubble) {
					level.sendParticles(player, ParticleTypes.BUBBLE, true, false, pos.x, pos.y, pos.z, 1, 0.06, 0.06, 0.06, 0.01);
				}
			}
		}
	}

	private static void tickGreyfinWisps(ServerLevel level, long now) {
		double maxDistSqr = (GREYFIN_SENSE_RANGE + 16.0) * (GREYFIN_SENSE_RANGE + 16.0);
		for (Iterator<GreyfinWisp> it = GREYFIN_WISPS.iterator(); it.hasNext(); ) {
			GreyfinWisp w = it.next();
			if (w.level != level) {
				continue;
			}
			if (now - w.born > WISP_LIFE) {
				it.remove();
				continue;
			}
			Entity target = level.getEntity(w.viewer);
			if (!(target instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator() || !player.isInWater() || !isGreyfin(player)) {
				it.remove();
				continue;
			}
			Vec3 dest = player.position().add(0.0, player.getBbHeight() * 0.5, 0.0);
			Vec3 delta = dest.subtract(w.pos);
			double distSqr = delta.lengthSqr();
			if (distSqr > maxDistSqr || distSqr <= ARRIVE_DIST * ARRIVE_DIST) {
				it.remove();
				continue;
			}
			w.pos = w.pos.add(delta.normalize().scale(WISP_SPEED * 1.3));
			long age = now - w.born;
			if (age % 2 == 0) {
				level.sendParticles(player, PowersCompat.blood(BLOOD_COLOR, 1.3F), true, false, w.pos.x, w.pos.y, w.pos.z, 1, 0.05, 0.05, 0.05, 0.0);
			}
			if (age % 4 == 0) {
				level.sendParticles(player, ParticleTypes.BUBBLE, true, false, w.pos.x, w.pos.y, w.pos.z, 1, 0.06, 0.06, 0.06, 0.01);
			}
		}
	}

	private static void arrive(ServerLevel level, Mob shark, Wisp w, long now) {
		if (!canSwitch(currentRank(level, shark), w.rank)) {
			return;
		}
		if (w.gore) {
			Entity gore = w.prey == null ? null : level.getEntity(w.prey);
			if (gore == null || gore.isRemoved() || !gore.isInWater() || !isEdibleGore(gore)) {
				return;
			}
			feedOn(shark, gore.getUUID(), gore.position(), w.rank, now);
			return;
		}
		LivingEntity prey = w.prey == null ? null : level.getEntity(w.prey) instanceof LivingEntity l && l.isAlive() && l.isInWater() ? l : null;
		if (prey instanceof Player player && SharkWays.friend(shark, player)) {
			// (a conduit's friend may bleed in peace)
			return;
		}
		if (prey != null && inTidebornPack(prey)) {
			return;
		}
		if (prey != null) {
			RETREATS.remove(shark.getUUID());
			letGo(shark);
			HUNTS.put(shark.getUUID(), new Hunt(prey.getUUID(), prey.position(), w.rank, false, false, now));
			shark.setTarget(prey);
		} else {
			// Dead fish / decoy spot: break off any lower-rank combat target and swim to feed at the spot
			feedOn(shark, null, w.spot, w.rank, now);
		}
	}

	private static void tickGore(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, ServerLevel>> it = TRACKED_GORE.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, ServerLevel> entry = it.next();
			if (entry.getValue() != level) {
				continue;
			}
			Entity gore = level.getEntity(entry.getKey());
			if (gore == null || gore.isRemoved()) {
				it.remove();
				continue;
			}
			// (one that's carried now may be let go in the water later: it stays on the list)
			if (!gore.isInWater() || !isEdibleGore(gore)) {
				continue;
			}
			if (LAST_SCENT.getOrDefault(entry.getKey(), Long.MIN_VALUE) + GORE_SCENT_COOLDOWN > now) {
				continue;
			}
			Vec3 goreOrigin = gore.position().add(0.0, 0.15, 0.0);
			boolean sent = emitWisp(level, goreOrigin, entry.getKey(), gore.position(), Rank.HIGH, true, null, now);
			sent |= emitGreyfinWisps(level, goreOrigin, null, now);
			if (sent) {
				LAST_SCENT.put(entry.getKey(), now);
			}
		}
	}

	private static void tickRetreats(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Retreat>> it = RETREATS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Retreat> entry = it.next();
			Entity e = level.getEntity(entry.getKey());
			if (!(e instanceof Mob shark)) {
				continue;
			}
			if (!shark.isAlive()) {
				it.remove();
				continue;
			}
			Retreat retreat = entry.getValue();
			if (!retreat.away) {
				retreat.away = true;
				turnAway(level, shark, level.getEntity(retreat.prey));
				continue;
			}
			if (shark.getTarget() != null) {
				// struck again as it went: it turns and fights
				it.remove();
				continue;
			}
			if (now < retreat.until) {
				continue;
			}
			it.remove();
			Hunt hunt = HUNTS.get(shark.getUUID());
			if (hunt != null && hunt.meal) {
				continue;
			}
			Entity prey = level.getEntity(retreat.prey);
			if (prey instanceof LivingEntity living && living.isAlive() && living.isInWater()
				&& !inTidebornPack(living) && shark.distanceToSqr(living) <= RANGE * RANGE) {
				shark.setTarget(living);
			}
		}
	}

	private static void tickHunts(ServerLevel level, long now) {
		for (Iterator<Map.Entry<UUID, Hunt>> it = HUNTS.entrySet().iterator(); it.hasNext(); ) {
			Map.Entry<UUID, Hunt> entry = it.next();
			Entity e = level.getEntity(entry.getKey());
			if (!(e instanceof Mob shark)) {
				continue;
			}
			if (!shark.isAlive() || !shark.isInWater()) {
				it.remove();
				continue;
			}
			Hunt hunt = entry.getValue();
			if (hunt.meal) {
				// (struck on its way to the meal, it fights back; or a live fish crossed its path)
				if (now - hunt.started > MEAL_GIVE_UP || shark.getTarget() != null) {
					it.remove();
					continue;
				}
				Entity gore = hunt.gore && hunt.prey != null ? level.getEntity(hunt.prey) : null;
				if (hunt.gore && (gore == null || gore.isRemoved() || !gore.isInWater() || !isEdibleGore(gore))) {
					it.remove();
					continue;
				}
				Vec3 targetPos = gore != null ? gore.position() : hunt.spot;
				if (shark.position().distanceToSqr(targetPos) <= MEAL_REACH * MEAL_REACH) {
					boolean done = feedAt(level, shark, gore, targetPos);
					if (done) {
						FED_UNTIL.put(shark.getUUID(), now + FED_TICKS);
						shark.setTarget(null);
						it.remove();
					}
				} else {
					shark.getNavigation().moveTo(targetPos.x, targetPos.y, targetPos.z, CHASE_SPEED);
				}
			} else {
				Entity prey = hunt.prey == null ? null : level.getEntity(hunt.prey);
				if (!(prey instanceof LivingEntity living) || !living.isAlive() || !living.isInWater() || inTidebornPack(living)
					|| now - hunt.started > HUNT_GIVE_UP || shark.distanceToSqr(living) > (RANGE * 1.5) * (RANGE * 1.5)) {
					if (shark.getTarget() == prey) {
						letGo(shark);
					}
					it.remove();
					continue;
				}
				if (!RETREATS.containsKey(shark.getUUID()) && shark.getTarget() != living) {
					shark.setTarget(living);
				}
			}
		}
	}

	/** Shark feeds on a severed limb, viscera chunk, or dead fish spot. Returns true when finished eating. */
	private static boolean feedAt(ServerLevel level, Mob shark, @Nullable Entity gore, Vec3 at) {
		if (gore != null && PowersCompat.ediblePart(gore)) {
			return PowersCompat.bitePart(level, gore, shark);
		}
		level.sendParticles(PowersCompat.blood(BLOOD_COLOR, 1.3F), at.x, at.y + 0.2, at.z, 10, 0.35, 0.2, 0.35, 0.04);
		level.sendParticles(ParticleTypes.BUBBLE, at.x, at.y + 0.2, at.z, 6, 0.3, 0.2, 0.3, 0.05);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.GENERIC_EAT.value(), SoundSource.NEUTRAL, 1.0F, 0.75F);
		if (gore != null && KitchenCompat.edibleGib(gore)) {
			level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH_SMALL, SoundSource.NEUTRAL, 0.7F, 0.8F);
			gore.discard();
		}
		return true;
	}
}
