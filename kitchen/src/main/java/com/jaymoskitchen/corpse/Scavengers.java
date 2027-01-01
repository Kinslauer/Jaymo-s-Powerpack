package com.jaymoskitchen.corpse;

import com.jaymoskitchen.JaymosKitchen;
import com.jaymoskitchen.Loaded;
import com.jaymoskitchen.mixin.MobAccessor;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.4.35) Predators eat their kills. A wolf, fox, bear or zombie (anything in {@link #SCAVENGERS}) that has nothing to
 * fight goes to a body it killed (or one nobody's player killed) and tears into it: lunging in, worrying it from side to
 * side and dragging it back, blood flying, until it's torn open. The meat spills on the ground with the rest of what it
 * carried, and the scavengers nearby eat the meat off the ground, one piece at a time, until they're full. Tame animals
 * don't. (Andy: "everything should be able to be eaten": players' bodies and kills, monsters' and the rotten dead's
 * bodies too, {@link CorpseEntity#isCarrionFor}; what a player's body had on it is left on the ground for good.)
 * <p>
 * (0.5.5) Zombies go for villagers' bodies first, and a zombie in a village doesn't leave a meal to chase the next
 * villager: only a player (or anything else) it's fighting pulls it off. A villager that's been eaten (by anything)
 * isn't buried: with MCA its tombstone is emptied again ({@link McaGraves}).
 * <p>
 * Andy (2026-11-23, a clip of vultures making off with his body while he watched from Limbo): "vultures should land and
 * pick at the body limb from limb, until disturbed by other mobs or players ... all scavengers and body eaters should go
 * limb at a time, giving players more time to recover their party members or revive a fallen MCA." So a body is eaten a
 * part at a time ({@link CorpseEntity#nextPart}): a monster goes for the head (the brains) and then the belly (the guts), anything else for each arm and leg and then the belly, and these are torn off and eaten there beside
 * it ({@link #CHEW_TICKS}, the part in its mouth), and only then is the trunk torn open. A flier comes down onto the
 * ground to eat; a lone eater or two eat those and move on, and only a horde or a blood moon goes on to the rest
 * ({@link #finishes}); no more than {@link #MAX_EATERS} tear at one body at once, the rest wait their turn. A full scavenger
 * leaves what's left. Feeding, it notices less ({@link #FEEDING_SIGHT}, {@code ScavengerSightMixin}): the skittish ones
 * ({@link #SKITTISH}: vultures, foxes, coyotes) let a sneaking player come closer before they bolt, a moment after they
 * notice ({@link #REACT}), and a bigger scavenger or a monster drives any of them off it ({@link #DISPLACE}). One driven
 * off with a part half torn takes it in its mouth and eats it somewhere else.
 */
public final class Scavengers {
	/** Mobs that eat bodies (data/jaymoskitchen/tags/entity_type/scavengers.json). */
	public static final TagKey<EntityType<?>> SCAVENGERS = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("scavengers"));
	/** How far a scavenger smells a body (blocks), and how far it sees torn-off meat. */
	private static final double SMELL = 16.0, MEAT_SIGHT = 10.0;
	/** Scavengers that smell the dead from much farther ({@link #KEEN} times as far): grave-gnawers and ghouls (data/jaymoskitchen/tags/entity_type/keen_noses.json). */
	public static final TagKey<EntityType<?>> KEEN_NOSES = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("keen_noses"));
	private static final double KEEN = 3.0;
	/** Scavengers that gnaw like a zombie: ahead of a fight, villagers' bodies first (data/jaymoskitchen/tags/entity_type/zombie_gnawers.json). */
	public static final TagKey<EntityType<?>> ZOMBIE_GNAWERS = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("zombie_gnawers"));
	/** Ticks between bites, and bites to tear off each part, then the trunk (plus this many per block of the body's width). */
	private static final int BITE_EVERY = 14, BITES = 5, BITES_PER_WIDTH = 3;
	/** Ticks to eat a part torn off, there by the body; and to eat one it was driven off with, wherever it went. */
	private static final int CHEW_TICKS = 100, CARRY_TICKS = 300;
	/**
	 * Andy (2026-11-25): "it should take longer for them to finish eating across the board, even longer for passive
	 * scavengers, and the hostile ones are faster. make it about double". How many times over the bites and chewing above
	 * a monster takes ({@link #pace}), and any other scavenger (a wolf, a vulture, a deer).
	 */
	private static final float HOSTILE_PACE = 1.6F, WILD_PACE = 2.4F;
	/** Scavengers tearing at one body at once; the others wait their turn. */
	private static final int MAX_EATERS = 2;
	/** How fast a flier at the body comes down onto the ground beside it (blocks a tick). */
	private static final double LAND = 0.25;
	/** Scavengers that bolt from a player, rather than stand their ground (data/jaymoskitchen/tags/entity_type/skittish_scavengers.json). */
	public static final TagKey<EntityType<?>> SKITTISH = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("skittish_scavengers"));
	/** Feeding, a scavenger notices anyone at this share of the distance ({@code ScavengerSightMixin}). */
	public static final double FEEDING_SIGHT = 0.4;
	/** How far a skittish one watches for players (blocks, before {@link #FEEDING_SIGHT} and sneaking); ticks it has noticed one before it bolts. */
	private static final double WARY = 12.0;
	private static final int REACT = 20;
	/** A monster, or a scavenger this much bigger, this near (blocks) drives a feeding one off the body. */
	private static final double DISPLACE = 3.0, BIGGER = 1.5;
	/** Ticks a scavenger driven off stays off the bodies. */
	private static final int SCARED_TICKS = 400;
	/** How often a feeding one looks about for trouble (ticks). */
	private static final int LOOK_ABOUT = 5;
	/** How hard it lunges in and yanks back, and how far each yank drags the body (blocks). */
	private static final double LUNGE = 0.18, YANK = 0.22, DRAG = 0.07;
	/** Those that only nibble (maggots): the body they eat doesn't jerk, shift or throw chunks. */
	public static final TagKey<EntityType<?>> NIBBLERS = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("nibblers"));
	/** How high off the ground of a lying body a bite closes (blocks). */
	private static final double BITE_HEIGHT = 0.2;
	/** Pieces of meat until it's full, and how long it stays full (ticks; 2400 is two days' quarter). */
	private static final int FULL_AFTER = 3, FULL_TICKS = 4800;
	/** After swallowing a part, a scavenger isn't hunting for this long (ticks), unless something hurt it ({@link #sated}). */
	private static final int SATED_TICKS = 2400, HURT_MEMORY = 200;
	/** Health back per piece eaten. */
	private static final float HEAL = 3.0F;
	/** How often a scavenger with nothing else to do sniffs for a gut pile (ticks). */
	private static final int GUTS_SNIFF_EVERY = 20;
	/** How often a feeding sun-burner checks whether it stands in the sun (ticks; the check casts rays). */
	private static final int SUN_CHECK_EVERY = 10;
	/** Ticks before it gives up on a body or meat it can't reach. */
	private static final int GIVE_UP = 300;

	/** Meat torn from a body, which any scavenger may eat (a player's own dropped meat isn't in here). */
	private static final Set<ItemEntity> CARRION = Collections.newSetFromMap(new WeakHashMap<>());

	private Scavengers() {
	}

	/** How far {@code mob} smells a body, a gut pile or a heap: {@link #SMELL}, and much farther for the keen-nosed. */
	private static double smell(Mob mob) {
		return mob.is(KEEN_NOSES) ? SMELL * KEEN : SMELL;
	}

	/** A zombie, or a ghoul or the like that gnaws as one does. */
	private static boolean zombielike(Mob mob) {
		return mob instanceof Zombie || mob.is(ZOMBIE_GNAWERS);
	}

	public static void register() {
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 10 == 0) {
				HUNGERS.forEach((mob, hunger) -> {
					hunger.digest(mob);
					fedPace(mob, hunger);
				});
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && isMouthful(mob.getMainHandItem())) {
				// (a part it was eating when the world was saved: gone with the rest of its meal)
				mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
			}
			if (entity instanceof Mob mob && mob.is(SCAVENGERS)) {
				Hunger hunger = new Hunger();
				HUNGERS.put(mob, hunger);
				// (0.5.5) a zombie stops to feed even mid-chase (ahead of its attack), as long as it's only villagers it's after
				((MobAccessor) mob).jaymoskitchen$goals().addGoal(zombielike(mob) ? 1 : 6, new GnawGoal(mob, hunger));
				((MobAccessor) mob).jaymoskitchen$goals().addGoal(6, new EatMeatGoal(mob, hunger));
				((MobAccessor) mob).jaymoskitchen$goals().addGoal(6, new EatPileGoal(mob, hunger, false));
			} else if (entity instanceof Mob mob && mob.is(SALT_LICKERS)) {
				Hunger hunger = new Hunger();
				// (game at a lick has its head down too)
				HUNGERS.put(mob, hunger);
				((MobAccessor) mob).jaymoskitchen$goals().addGoal(6, new EatPileGoal(mob, hunger, true));
			}
		});
	}

	/** Grazers and browsers that come to a salt lick (SaltLickBlock): deer, boar, cattle, horses. */
	public static final TagKey<EntityType<?>> SALT_LICKERS = TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("salt_lickers"));
	/** How far off a salt lick draws game. */
	private static final double LICK_DRAW = 24.0;
	/** Game won't come to a lick while a player who isn't sneaking stands this near it. */
	private static final double LICK_WARY = 10.0;
	/** A visit to the lick in this many uses a piece of it up. */
	private static final int LICK_USES_ONE_IN = 4;

	/** Gut piles and salt licks animals may know of, by level: told as one is set down, and again as it lies there. */
	private static final java.util.Map<net.minecraft.server.level.ServerLevel, Set<net.minecraft.core.BlockPos>> PILES = new WeakHashMap<>();

	/** A gut pile lies at {@code pos}: scavengers within {@link #SMELL} of it come to eat. */
	public static void smellPile(net.minecraft.server.level.ServerLevel level, net.minecraft.core.BlockPos pos) {
		PILES.computeIfAbsent(level, l -> new java.util.HashSet<>()).add(pos.immutable());
	}

	private static boolean busy(Mob mob) {
		// (a cub eats only with a parent by it, Families; a baby zombie is as hungry as the rest)
		return mob.getTarget() != null && !feedingOver(mob, mob.getTarget())
			|| mob.isVehicle() || mob.isPassenger() || mob.isLeashed()
			|| mob instanceof TamableAnimal tame && tame.isTame()
			|| cub(mob) && escort(mob) == null;
	}

	// ---- cubs fed first ----------------------------------------------------------------------------------------------
	// Andy (2026-11-24): "cubs should first, escorted by their parent, and guarded while they fill their stomachs". A cub
	// (a young scavenger that isn't a monster: a wolf pup, a bear cub, a fox kit) eats from a body only with a grown one
	// of its kind by it, and only the body that one leads it to. At the body the parent doesn't eat while any of its
	// cubs is still hungry: it stands over them on guard, warning off anyone who comes near ({@link #WARN}) and going for
	// them if they come closer ({@link #CHARGE}), a monster or another scavenger too; a skittish one (a fox) bolts with
	// them instead. Once they're full, it eats.

	/** How near a grown one of its kind keeps a cub's company (blocks); a cub is full after this many pieces. */
	private static final double FAMILY = 12.0;
	private static final int CUB_FULL_AFTER = 1;
	/** Guarding its cubs: it warns off anything this near the body (blocks), and goes for it this near; its warning every this many ticks. */
	private static final double WARN = 8.0, CHARGE = 4.0;
	private static final int WARN_EVERY = 40;
	/** Leading its cubs to a body, it goes at their pace. */
	private static final double LEAD_SPEED = 0.9;

	/** A young scavenger that's fed by its parent (not a baby zombie, which feeds as the grown ones do). */
	static boolean cub(Mob mob) {
		return mob.isBaby() && !(mob instanceof net.minecraft.world.entity.monster.Enemy);
	}

	/** The nearest grown one of {@code cub}'s kind keeping it company (wild, within {@link #FAMILY}), or null. */
	private static @Nullable Mob escort(Mob cub) {
		Mob best = null;
		for (Mob parent : cub.level().getEntitiesOfClass(Mob.class, cub.getBoundingBox().inflate(FAMILY), other -> other.getType() == cub.getType()
			&& other.isAlive() && !other.isBaby() && !(other instanceof TamableAnimal pet && pet.isTame()))) {
			if (best == null || parent.distanceToSqr(cub) < best.distanceToSqr(cub)) {
				best = parent;
			}
		}
		return best;
	}

	/** {@code parent}'s cubs about it (within {@link #FAMILY}) still hungry and not driven off. */
	private static boolean hungryCubs(Mob parent) {
		// (a monster has no cubs to feed)
		if (parent.isBaby() || parent instanceof net.minecraft.world.entity.monster.Enemy) {
			return false;
		}
		return !parent.level().getEntitiesOfClass(Mob.class, parent.getBoundingBox().inflate(FAMILY), cub -> cub.getType() == parent.getType()
			&& cub.isAlive() && cub(cub) && !(cub instanceof TamableAnimal pet && pet.isTame())
			&& HUNGERS.get(cub) instanceof Hunger h && !h.full(cub) && !h.scared(cub)).isEmpty();
	}

	/**
	 * Whether {@code mob} burns in the sun (a zombie) and {@code at} lies open to it while the sun burns, so it won't feed
	 * there: by day it goes for shade (Jaymo's Powers' shelter search) instead of standing over a meal in the sun. Andy
	 * (2026-11-22): "all these zombies should have ran for cover instead of crowding my already dead corpse". (A zombie's
	 * gnawing runs at the same priority as the shelter search, and a goal is only cut off by a higher one, so the meal
	 * held it.)
	 */
	static boolean sunlit(Mob mob, @Nullable Vec3 at) {
		return mob.is(EntityTypeTags.BURN_IN_DAYLIGHT) && mob.getItemBySlot(EquipmentSlot.HEAD).isEmpty() && !mob.isInWaterOrRain()
			&& mob.level().environmentAttributes().getValue(EnvironmentAttributes.MONSTERS_BURN, at != null ? at : mob.position())
			&& sunReaches.test(mob, at);
	}

	/**
	 * Whether the sun reaches {@code at} (null: any of the mob's own body). The game's own test (open sky) until Jaymo's
	 * Powers sets its own ({@link #setSunTest}), the one its sun-burning goes by: leaves don't shade there.
	 */
	private static java.util.function.BiPredicate<Mob, @Nullable Vec3> sunReaches =
		(mob, at) -> mob.level().canSeeSky(net.minecraft.core.BlockPos.containing(at != null ? at : mob.getEyePosition()));

	/** (Jaymo's Powers) What decides whether the sun reaches a point, or (given null) any of a mob's body. */
	public static void setSunTest(java.util.function.BiPredicate<Mob, @Nullable Vec3> test) {
		sunReaches = test;
	}

	/** Whether {@code mob} stands in the burning sun: asked now and then while it feeds (every {@link #SUN_CHECK_EVERY} ticks). */
	private static boolean sunCheck(Mob mob) {
		return (mob.tickCount + mob.getId()) % SUN_CHECK_EVERY == 0 && sunlit(mob, null);
	}

	/** (0.5.5) Whether {@code mob} may feed with {@code target} about: a zombie leaves villagers be while it eats one. */
	private static boolean feedingOver(Mob mob, net.minecraft.world.entity.LivingEntity target) {
		return zombielike(mob) && target.is(Corpses.VILLAGERS);
	}

	/** A pet (a tamed wolf): it doesn't scavenge, but it eats meat dropped on the ground for it. */
	private static boolean tame(Mob mob) {
		return mob instanceof TamableAnimal pet && pet.isTame();
	}

	/** Whether a pet will eat this off the ground: its own food (a wolf's is meat), or any meat if it has no say. */
	private static boolean petFood(Mob mob, ItemEntity item) {
		return mob instanceof net.minecraft.world.entity.animal.Animal animal ? animal.isFood(item.getItem())
			: item.getItem().has(net.minecraft.core.component.DataComponents.FOOD);
	}

	/**
	 * Whether there's still meat to {@code item}. Another mod's animal may eat the last of a stack and leave the item lying
	 * empty until its own next tick (Alex's Mobs): still alive, and a particle made of nothing stops the server.
	 */
	private static boolean edible(ItemEntity item) {
		return item.isAlive() && !item.getItem().isEmpty();
	}

	/** Each scavenger's appetite, for {@link #feeding} and the parts it's eating. */
	private static final java.util.Map<Mob, Hunger> HUNGERS = new WeakHashMap<>();
	/** Marks the part a scavenger holds in its mouth (it isn't one to keep: see {@link #register}). */
	private static final String MOUTHFUL = "jaymoskitchen:mouthful";

	/**
	 * (2026-11-23) Whether {@code mob} is feeding: tearing at a body, eating a part it tore off, or eating meat or a pile
	 * where it lies. Its mind is on its meal, so it notices less ({@link #FEEDING_SIGHT}).
	 */
	public static boolean feeding(net.minecraft.world.entity.@Nullable Entity mob) {
		Hunger hunger = mob == null ? null : HUNGERS.get(mob);
		return hunger != null && (hunger.eating || hunger.chewing());
	}

	/**
	 * Whether {@code mob} has just eaten and isn't hunting: it takes up no new target (see {@code ScavengerFedMixin}) for
	 * {@link #SATED_TICKS} after swallowing a part, unless something hurt it in the last {@link #HURT_MEMORY} ticks.
	 */
	public static boolean sated(Mob mob) {
		Hunger hunger = HUNGERS.get(mob);
		if (hunger == null || !hunger.fed(mob)) {
			return false;
		}
		return !hurtLately(mob);
	}

	/** Something hurt {@code mob} in the last {@link #HURT_MEMORY} ticks: fed or not, it fights back. */
	private static boolean hurtLately(Mob mob) {
		return mob.getLastHurtByMob() != null && mob.tickCount - mob.getLastHurtByMobTimestamp() <= HURT_MEMORY;
	}

	/**
	 * Andy (2026-11-25, of a baby zombie charging him from its meal): "it should only be this aggressive when hungry". A
	 * fed monster ({@link Hunger#fed}: it swallowed a part lately, or it's full) isn't on the hunt: it drops whoever it
	 * was after (unless they hurt it) and ambles at {@link #FED_PACE} of its speed. Hungry, it hunts as hard as ever.
	 * Wild scavengers (wolves, vultures) only stop taking up new prey ({@code ScavengerFedMixin}), as before.
	 */
	private static void fedPace(Mob mob, Hunger hunger) {
		if (!(mob instanceof net.minecraft.world.entity.monster.Enemy)) {
			return;
		}
		boolean fed = mob.isAlive() && hunger.fed(mob);
		if (fed && mob.getTarget() != null && !hurtLately(mob) && !feedingOver(mob, mob.getTarget())) {
			mob.setTarget(null);
		}
		net.minecraft.world.entity.ai.attributes.AttributeInstance speed = mob.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED);
		if (speed == null) {
			return;
		}
		boolean slowed = speed.getModifier(FED_PACE_ID) != null;
		if (fed && !slowed) {
			speed.addTransientModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(FED_PACE_ID, FED_PACE - 1.0,
				net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (!fed && slowed) {
			speed.removeModifier(FED_PACE_ID);
		}
	}

	/**
	 * Andy (2026-11-25): "during blood moons, every zombie is ravenous so they will not stop feasting until done". Under a
	 * Blood Moon (Jaymo's Kingdoms' {@code Moons}) a monster is never fed or full: it hunts and eats on, and finishes
	 * the bodies it eats ({@link #finishes}).
	 */
	static boolean ravenous(Mob mob) {
		return mob instanceof net.minecraft.world.entity.monster.Enemy && mob.level() instanceof ServerLevel level
			&& com.jaymoskitchen.compat.MoonCompat.bloodMoon(level.getServer());
	}

	/**
	 * Andy (2026-11-25): "the only time someone should be completely devoured is during an encounter with a horde (as they
	 * all will want a bite) and during blood moons", then "they should focus on the head and body, then move on. so the
	 * hordes will be the ones to start the limbs and finish", and at last "mobs will moreso go for limbs and then body and
	 * move, most leaving the head alone" (of "deer and other scavengers"). Whether {@code eater} goes on eating a body
	 * that's {@link CorpseEntity#pickedOver picked over} (a zombie has had the head and guts, anything else the limbs and
	 * guts): when it's ravenous, or when {@link #HORDE} scavengers or more are about the body (within {@link #HORDE_REACH}).
	 * Otherwise the rest is left lying, with what it wore.
	 */
	private static boolean finishes(ServerLevel level, Mob eater, CorpseEntity body) {
		return ravenous(eater) || level.getEntitiesOfClass(Mob.class, body.getBoundingBox().inflate(HORDE_REACH),
			other -> other.isAlive() && HUNGERS.containsKey(other)).size() >= HORDE;
	}

	/** How much longer than {@link #BITES} and {@link #CHEW_TICKS} {@code mob} takes over a body ({@link #HOSTILE_PACE}, {@link #WILD_PACE}). */
	private static float pace(Mob mob) {
		return mob instanceof net.minecraft.world.entity.monster.Enemy ? HOSTILE_PACE : WILD_PACE;
	}

	/** Scavengers about a body that make a horde, and how near it they must be (blocks). */
	private static final int HORDE = 4;
	private static final double HORDE_REACH = 8.0;

	/** A fed monster moves at this share of its speed ({@link #fedPace}). */
	private static final double FED_PACE = 0.7;
	private static final net.minecraft.resources.Identifier FED_PACE_ID = JaymosKitchen.id("fed_pace");

	private static boolean isMouthful(net.minecraft.world.item.ItemStack stack) {
		net.minecraft.world.item.component.CustomData data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(MOUTHFUL, false);
	}

	/** One scavenger's appetite: full for a while after eating. */
	private static final class Hunger {
		long fullUntil;
		/** Not hunting anyone till this game time (it has just eaten). */
		long satedUntil;
		int eaten;
		/** At its meal (at a body, meat or a pile, in reach of it). */
		boolean eating;
		/** The body it's gone for (its cubs follow it there). */
		@Nullable CorpseEntity going;
		/** Driven off: it leaves the bodies be until this game time. */
		long scaredUntil;
		/** A part it tore off, eaten at this game time (-1: none); and what shows in its mouth meanwhile, if its mouth was free. */
		long swallowAt = -1;
		net.minecraft.world.item.@Nullable ItemStack mouthful;

		boolean full(Mob mob) {
			return mob.level().getGameTime() < fullUntil && !ravenous(mob);
		}

		/** It has eaten lately: a part swallowed within {@link #SATED_TICKS}, or a full stomach. */
		boolean fed(Mob mob) {
			return (mob.level().getGameTime() < satedUntil || full(mob)) && !ravenous(mob);
		}

		boolean scared(Mob mob) {
			return mob.level().getGameTime() < scaredUntil;
		}

		void ate(Mob mob) {
			satedUntil = mob.level().getGameTime() + SATED_TICKS;
			mob.setTarget(null);
			if (++eaten >= (cub(mob) ? CUB_FULL_AFTER : FULL_AFTER)) {
				eaten = 0;
				fullUntil = mob.level().getGameTime() + FULL_TICKS;
			}
		}

		boolean chewing() {
			return swallowAt >= 0;
		}

		/** It has a part torn off in its mouth, eaten {@code ticks} from now. */
		void take(Mob mob, int ticks) {
			swallowAt = mob.level().getGameTime() + ticks;
			if (mob.getMainHandItem().isEmpty()) {
				net.minecraft.nbt.CompoundTag tag = new net.minecraft.nbt.CompoundTag();
				tag.putBoolean(MOUTHFUL, true);
				mouthful = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ROTTEN_FLESH);
				mouthful.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(tag));
				mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, mouthful);
			}
		}

		/** The part it has is eaten, once its time comes (or dropped, if it died or was taken from it). */
		void digest(Mob mob) {
			if (!chewing() || mob.isAlive() && mob.level().getGameTime() < swallowAt) {
				return;
			}
			if (mouthful != null && mob.getMainHandItem() == mouthful) {
				mob.setItemSlot(net.minecraft.world.entity.EquipmentSlot.MAINHAND, net.minecraft.world.item.ItemStack.EMPTY);
			}
			mouthful = null;
			swallowAt = -1;
			if (mob.isAlive()) {
				mob.heal(HEAL);
				ate(mob);
				com.jaymoskitchen.sound.KitchenSounds.chew(mob, 0.8F, 0.8F);
			}
		}
	}

	/** Goes to a body and eats it, a part at a time, until it's full, the body's gone, or it's driven off. */
	private static final class GnawGoal extends Goal {
		private final Mob mob;
		private final Hunger hunger;
		private @Nullable CorpseEntity body;
		private int ticks, giveUp, noticed;
		/** Driven off: its own running away is left to go on after the goal stops. */
		private boolean fled;

		GnawGoal(Mob mob, Hunger hunger) {
			this.mob = mob;
			this.hunger = hunger;
			setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			if (busy(mob) || hunger.full(mob) && !hungryCubs(mob) || hunger.scared(mob) || hunger.chewing() || mob.getRandom().nextInt(10) != 0) {
				return false;
			}
			if (cub(mob)) {
				// a cub goes only where its parent leads it
				Mob parent = escort(mob);
				CorpseEntity led = parent == null || !(HUNGERS.get(parent) instanceof Hunger h) ? null : h.going;
				body = led != null && led.isAlive() && led.isCarrionFor(mob) ? led : null;
				return body != null;
			}
			List<CorpseEntity> bodies = mob.level().getEntitiesOfClass(CorpseEntity.class, mob.getBoundingBox().inflate(smell(mob)),
				corpse -> corpse.isCarrionFor(mob) && (!corpse.pickedOver(mob) || mob.level() instanceof ServerLevel at && finishes(at, mob, corpse)));
			body = null;
			double best = Double.MAX_VALUE;
			for (CorpseEntity corpse : bodies) {
				// its own kill first (and for a zombie, a villager)
				double distance = corpse.distanceToSqr(mob) * (corpse.killedBy(mob) ? 0.25 : 1.0)
					* (zombielike(mob) && corpse.isVillager() ? 0.25 : 1.0);
				if (distance < best) {
					best = distance;
					body = corpse;
				}
			}
			// (a skittish one doesn't come down to it with someone about)
			return body != null && (!(mob.level() instanceof ServerLevel level) || trouble(level) == null);
		}

		@Override
		public void start() {
			ticks = 0;
			noticed = 0;
			fled = false;
			giveUp = GIVE_UP;
			hunger.going = body;
			if (body != null) {
				mob.getNavigation().moveTo(body, speed());
			}
		}

		/** How fast it goes to the body: at its cubs' pace, leading them. */
		private double speed() {
			return hungryCubs(mob) ? LEAD_SPEED : 1.15;
		}

		@Override
		public boolean canContinueToUse() {
			return body != null && body.isCarrionFor(mob) && giveUp > 0 && !busy(mob) && !hunger.scared(mob)
				&& (hunger.chewing() || !hunger.full(mob) || hungryCubs(mob));
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		private double reach() {
			double r = mob.getBbWidth() / 2.0 + body.getBbWidth() / 2.0 + 0.9;
			return r * r;
		}

		private int needed() {
			return Math.round((BITES + Mth.floor(body.getBbWidth() * BITES_PER_WIDTH)) * pace(mob));
		}

		@Override
		public void tick() {
			if (body == null || !(mob.level() instanceof ServerLevel level)) {
				return;
			}
			double dx = body.getX() - mob.getX(), dz = body.getZ() - mob.getZ();
			if (dx * dx + dz * dz > reach()) {
				hunger.eating = false;
				Gnawing.feed(mob, body, Gnawing.UP);
				giveUp--;
				ticks = 0;
				mob.getLookControl().setLookAt(body, 30.0F, 30.0F);
				if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(body, speed());
				}
				return;
			}
			mob.getNavigation().stop();
			if (!mob.onGround() && !mob.isInWater() && !mob.isInLava()) {
				// a flier comes down onto the ground beside it to eat
				Gnawing.feed(mob, body, Gnawing.UP);
				Vec3 v = mob.getDeltaMovement();
				mob.setDeltaMovement(v.x * 0.5, Math.min(v.y, -LAND), v.z * 0.5);
				mob.getLookControl().setLookAt(body, 30.0F, 30.0F);
				return;
			}
			if (ticks % LOOK_ABOUT == 0) {
				net.minecraft.world.entity.Entity who = trouble(level);
				noticed = who == null ? 0 : noticed + LOOK_ABOUT;
				// a monster or a bigger beast at once; a player only once it's sure (it was busy eating)
				if (who != null && (!(who instanceof net.minecraft.world.entity.player.Player) || noticed >= REACT)) {
					flee(level, who);
					return;
				}
			}
			ticks++;
			if (hunger.chewing()) {
				// eating the part it tore off, head down over it
				hunger.eating = true;
				Gnawing.feed(mob, body, Gnawing.CHEW);
				mob.getLookControl().setLookAt(body.getX(), body.getY() - 0.3, body.getZ(), 30.0F, 30.0F);
				if (ticks % 10 == 0) {
					com.jaymoskitchen.sound.KitchenSounds.chew(mob, 0.7F, 0.85F);
					com.jaymoskitchen.KitchenBlood.send(level, body, mob.getX(), mob.getY() + mob.getBbHeight() * 0.4, mob.getZ(), 2, 0.1, 0.05, 0.1, 0.05);
				}
				return;
			}
			if (!hunger.chewing() && hungryCubs(mob)) {
				// its cubs eat first: it stands over them on guard (it waits a while for them, if none has come to it yet)
				hunger.eating = false;
				Gnawing.feed(mob, body, Gnawing.UP);
				CorpseEntity at = body;
				if (level.getEntitiesOfClass(Mob.class, at.getBoundingBox().inflate(3.0), cub -> cub.getType() == mob.getType() && cub(cub)
					&& HUNGERS.get(cub) instanceof Hunger h && h.eating).isEmpty()) {
					giveUp--;
				}
				guard(level);
				return;
			}
			if (!hunger.eating && waiting(level)) {
				// its turn hasn't come: it stands by and watches the ones at it
				Gnawing.feed(mob, body, Gnawing.UP);
				giveUp--;
				mob.getLookControl().setLookAt(body, 30.0F, 30.0F);
				return;
			}
			hunger.eating = true;
			// worrying it: the head down at the body and shaking from side to side
			Vec3 toBody = new Vec3(dx, 0.0, dz);
			Vec3 side = toBody.lengthSqr() < 1.0E-4 ? Vec3.ZERO : new Vec3(-toBody.z, 0.0, toBody.x).normalize();
			double shake = Mth.sin(ticks * 1.3F) * 0.7;
			mob.getLookControl().setLookAt(body.getX() + side.x * shake, body.getY() - 0.3, body.getZ() + side.z * shake, 90.0F, 90.0F);
			int phase = ticks % BITE_EVERY;
			Vec3 in = toBody.lengthSqr() < 1.0E-4 ? Vec3.ZERO : toBody.normalize();
			// down over it (bent double, a zombie: GnawPose), each bite drawn from the lunge to the rip back
			Gnawing.feed(mob, body, phase == 1 ? Gnawing.BITE : Gnawing.DOWN);
			if (phase == 1) {
				// lunge in, jaws first
				mob.setDeltaMovement(mob.getDeltaMovement().add(in.scale(LUNGE)));
				mob.syncVelocity = true;
			} else if (phase == 5) {
				bite(level, in);
			}
		}

		/** Whether {@link #MAX_EATERS} others are already at this body. */
		private boolean waiting(ServerLevel level) {
			CorpseEntity at = body;
			return level.getEntitiesOfClass(Mob.class, at.getBoundingBox().inflate(3.0), other -> other != mob && HUNGERS.get(other) instanceof Hunger h
				&& h.eating && other.getNavigation().isDone() && other.distanceToSqr(at) < 9.0).size() >= MAX_EATERS + (cub(mob) ? 1 : 0);
		}

		private void bite(ServerLevel level, Vec3 in) {
			// yank back, dragging the body a little after it
			mob.setDeltaMovement(mob.getDeltaMovement().add(in.scale(-YANK)).add(0.0, 0.05, 0.0));
			mob.syncVelocity = true;
			if (mob.getRandom().nextInt(3) == 0) {
				// growling over it
				mob.playAmbientSound();
			}
			if (body.pickedOver(mob) && !finishes(level, mob, body)) {
				// (it has had its share: it leaves the rest lying, unless a horde is at it or the moon is red)
				body = null;
				return;
			}
			int torn = tear(level, mob, body, in, needed());
			if (torn == GONE) {
				body = null;
			} else if (torn > 0) {
				// the part's off: it eats it there
				hunger.take(mob, Math.round(CHEW_TICKS * pace(mob)));
			}
		}

		/**
		 * What drives it off the body, if anything: a monster near (not of its own kind), a scavenger much bigger than it,
		 * and for a skittish one a player it notices ({@link #WARY}; less far while it feeds, {@code ScavengerSightMixin}).
		 * Monsters (zombies, ogres) aren't driven off: their own minds see to who they fight.
		 */
		private net.minecraft.world.entity.@Nullable Entity trouble(ServerLevel level) {
			if (mob instanceof net.minecraft.world.entity.monster.Enemy) {
				return null;
			}
			if (!mob.is(SKITTISH) && (cub(mob) || hungryCubs(mob))) {
				// its parent stands guard over it; a parent on guard sees to what comes ({@link #guard})
				return null;
			}
			double size = mob.getBbWidth() * mob.getBbWidth() * mob.getBbHeight();
			for (Mob other : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(DISPLACE), other -> other != mob && other.isAlive()
				&& other.getType() != mob.getType() && !(other instanceof TamableAnimal pet && pet.isTame()))) {
				// (a skittish one, a deer or a fox, drives nothing off, and gives way to any hunter that comes)
				if (other instanceof net.minecraft.world.entity.monster.Enemy || other.is(SCAVENGERS) && !other.is(SKITTISH)
					&& (mob.is(SKITTISH) || other.getBbWidth() * other.getBbWidth() * other.getBbHeight() > size * BIGGER)) {
					return other;
				}
			}
			if (!mob.is(SKITTISH)) {
				return null;
			}
			net.minecraft.world.entity.player.Player player = level.getNearestPlayer(WATCHING, mob, mob.getX(), mob.getEyeY(), mob.getZ());
			return player != null && !player.isCreative() ? player : null;
		}

		/**
		 * Standing over its cubs at the body: it watches about it, and anyone (or anything not its own kind, not a pet)
		 * that comes within {@link #WARN} of the body is warned off, growled at; one that comes within {@link #CHARGE} it
		 * goes for. A skittish one bolts with its cubs instead (theirs is the same fright, {@link #trouble}).
		 */
		private void guard(ServerLevel level) {
			net.minecraft.world.entity.LivingEntity threat = null;
			double best = WARN * WARN;
			for (net.minecraft.world.entity.LivingEntity near : level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
				body.getBoundingBox().inflate(WARN), e -> e != mob && e.isAlive() && e.getType() != mob.getType()
					&& !(e instanceof TamableAnimal pet && pet.isTame()) && !(e instanceof net.minecraft.world.entity.player.Player p && (p.isCreative() || p.isSpectator()))
					&& (e instanceof net.minecraft.world.entity.player.Player || e instanceof net.minecraft.world.entity.monster.Enemy || e.is(SCAVENGERS)))) {
				double distance = near.distanceToSqr(body);
				if (distance < best) {
					best = distance;
					threat = near;
				}
			}
			if (threat == null) {
				// nothing about: it keeps an eye on its cubs, and on the way it came
				if (ticks % 30 == 0) {
					mob.getLookControl().setLookAt(body.getX() + (mob.getRandom().nextDouble() - 0.5) * 8.0, mob.getEyeY(),
						body.getZ() + (mob.getRandom().nextDouble() - 0.5) * 8.0, 30.0F, 30.0F);
				}
				return;
			}
			if (mob.is(SKITTISH)) {
				flee(level, threat);
				return;
			}
			mob.getLookControl().setLookAt(threat, 30.0F, 30.0F);
			if (ticks % WARN_EVERY == 0) {
				// warning it off
				mob.playAmbientSound();
			}
			if (best < CHARGE * CHARGE && mob.getAttributes().hasAttribute(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) {
				mob.setTarget(threat);
			}
		}

		/**
		 * Driven off by {@code who}: a part it had half torn comes away in its jaws (it eats that wherever it goes), and a
		 * skittish one bolts (a vulture leaps up into the air, Naturalist's own startle); the rest only leave it be a while.
		 */
		private void flee(ServerLevel level, net.minecraft.world.entity.Entity who) {
			if (!hunger.chewing() && body.isCarrionFor(mob) && body.biteCount() * 2 >= needed()) {
				int part = body.nextPart(mob);
				if (part != 0) {
					body.eatPart(level, part);
					com.jaymoskitchen.KitchenBlood.send(level, body, body.getX(), body.getY() + 0.25, body.getZ(), 15, 0.2, 0.1, 0.2, 0.2);
					hunger.take(mob, CARRY_TICKS);
				}
			}
			hunger.scaredUntil = level.getGameTime() + SCARED_TICKS;
			hunger.eating = false;
			hunger.going = null;
			Gnawing.feed(mob, null, Gnawing.UP);
			body = null;
			if (mob.is(SKITTISH)) {
				fled = true;
				if (!startle(mob, who.position()) && mob instanceof net.minecraft.world.entity.PathfinderMob runner) {
					Vec3 away = net.minecraft.world.entity.ai.util.DefaultRandomPos.getPosAway(runner, 16, 7, who.position());
					if (away != null) {
						runner.getNavigation().moveTo(away.x, away.y, away.z, 1.5);
					}
				}
			}
		}

		@Override
		public void stop() {
			body = null;
			hunger.eating = false;
			hunger.going = null;
			Gnawing.feed(mob, null, Gnawing.UP);
			if (!fled) {
				mob.getNavigation().stop();
			}
			fled = false;
		}
	}

	/** Who a skittish scavenger watches for: anyone it can see within {@link #WARY} (how far follows how well it sees them). */
	private static final net.minecraft.world.entity.ai.targeting.TargetingConditions WATCHING =
		net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat().range(WARY);

	/** Each kind's own startle ({@code startle(Vec3)}: Naturalist's vulture leaping into the air), looked up once. */
	private static final java.util.Map<Class<?>, java.util.Optional<java.lang.reflect.Method>> STARTLES = new java.util.concurrent.ConcurrentHashMap<>();

	/** Startles {@code mob} away from {@code from} its own way, if it has one. */
	private static boolean startle(Mob mob, Vec3 from) {
		java.util.Optional<java.lang.reflect.Method> method = STARTLES.computeIfAbsent(mob.getClass(), type -> {
			try {
				return java.util.Optional.of(type.getMethod("startle", Vec3.class));
			} catch (NoSuchMethodException e) {
				return java.util.Optional.empty();
			}
		});
		if (method.isEmpty()) {
			return false;
		}
		try {
			method.get().invoke(mob, from);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** {@link #tear}: the body is gone, torn open; or only bitten. Anything else is the {@code PART_} bit torn off. */
	private static final int GONE = 0, BITTEN = -1;

	/**
	 * How much of {@code body} is eaten: a share (under 1) of its parts and trunk, a part being done when it's torn off, so the
	 * flesh falls away in patches as the meal goes on ({@link CorpseEntity#eaten}).
	 */
	static float eatenShare(CorpseEntity body, int bites, int needed) {
		// (the belly torn open is a stage of its own)
		int lost = Integer.bitCount(body.missing() & CorpseEntity.ALL_PARTS) + (body.gutted() ? 1 : 0);
		int stages = lost > 0 || body.nextPart(null) != 0 ? Integer.bitCount(CorpseEntity.ALL_PARTS) + 2 : 1;
		return Math.min(0.99F, (lost + Math.min(1.0F, bites / (float) Math.max(1, needed))) / stages);
	}

	/**
	 * What a bite into {@code body} by {@code eater} looks and sounds like, its jaws (or hands) coming in along {@code in}: the
	 * body dragged a little after them, jerking, its flesh going in patches ({@link #eatenShare}), chunks and blood flying.
	 * One of the {@link #NIBBLERS} takes its bite quietly, the body lying still.
	 * Returns the bites taken toward its next part, {@code needed} to each. Used by the scavengers' {@link #tear}.
	 */
	static int chew(ServerLevel level, net.minecraft.world.entity.Entity eater, CorpseEntity body, Vec3 in, int needed, SoundSource source) {
		if (eater.is(NIBBLERS)) {
			int nibbles = body.bite(false);
			body.eaten(eatenShare(body, nibbles, needed));
			com.jaymoskitchen.KitchenBlood.send(level, body, eater.getX(), eater.getY() + 0.1, eater.getZ(), 1, 0.05, 0.03, 0.05, 0.02);
			level.playSound(null, eater.getX(), eater.getY(), eater.getZ(), SoundEvents.SLIME_SQUISH, source, 0.15F, 1.6F + eater.getRandom().nextFloat() * 0.3F);
			return nibbles;
		}
		int bites = body.bite(true);
		Vec3 drag = in.scale(-DRAG);
		if (level.noCollision(body, body.getBoundingBox().move(drag))) {
			body.setPos(body.getX() + drag.x, body.getY(), body.getZ() + drag.z);
		}
		// (Andy, 2026-11-24) where the jaws closed: its near side, which jerks after them as they rip back and throws chunks
		Vec3 at = body.position().add(-in.x * body.getBbWidth() * 0.4, BITE_HEIGHT, -in.z * body.getBbWidth() * 0.4);
		boolean partOff = bites >= needed;
		body.tug(at, in, partOff);
		body.eaten(eatenShare(body, bites, needed));
		Gibs.bitten(body, level, at, in.scale(-1.0), partOff);
		com.jaymoskitchen.KitchenBlood.send(level, body, body.getX(), body.getY() + 0.25, body.getZ(), 10, 0.2, 0.1, 0.2, 0.15);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, body.getX(), body.getY() + 0.3, body.getZ(), 2, 0.2, 0.1, 0.2, 0.05);
		float pitch = 0.6F + eater.getRandom().nextFloat() * 0.3F;
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.GENERIC_EAT.value(), source, 1.0F, pitch);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.SLIME_SQUISH, source, 0.8F, pitch);
		return bites;
	}

	/** A part of {@code body} torn away: a gout of blood and a crack. */
	static void partOff(ServerLevel level, CorpseEntity body, SoundSource source) {
		com.jaymoskitchen.KitchenBlood.send(level, body, body.getX(), body.getY() + 0.3, body.getZ(), 25, 0.3, 0.15, 0.3, 0.2);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, source, 0.8F, 0.7F);
	}

	/**
	 * One bite into {@code body} by {@code eater}, its jaws coming in along {@code in}: the body is dragged a little after
	 * them and blood flies. Each {@code needed} bites tear off its next part ({@link CorpseEntity#nextPart}: a monster
	 * the head, the belly, then the limbs; anything else the limbs, the belly, then the head), and that's returned; with none left, the trunk is torn open: its meat spilled for the
	 * scavengers, a villager's grave emptied, the body gone ({@link #GONE}). {@link #BITTEN} for a bite and no more.
	 */
	private static int tear(ServerLevel level, net.minecraft.world.entity.Entity eater, CorpseEntity body, Vec3 in, int needed) {
		int bites = chew(level, eater, body, in, needed, SoundSource.HOSTILE);
		if (bites < needed) {
			return BITTEN;
		}
		int part = body.nextPart(eater);
		if (part != 0) {
			// the head, the guts or a limb comes away
			body.eatPart(level, part);
			partOff(level, body, SoundSource.HOSTILE);
			return part;
		}
		com.jaymoskitchen.KitchenBlood.send(level, body, body.getX(), body.getY() + 0.3, body.getZ(), 40, 0.35, 0.15, 0.35, 0.25);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.HOSTILE, 1.0F, 0.5F);
		java.util.Optional<java.util.UUID> villager = body.isVillager() ? body.deadId() : java.util.Optional.empty();
		CARRION.addAll(body.tearApart(level));
		// (0.5.5) nothing left of them to bury
		villager.ifPresent(dead -> McaGraves.unbury(level, dead));
		return GONE;
	}

	/**
	 * Andy: "werewolves can also eat the corpses and parts." For Jaymo's Kingdoms (by name, it doesn't compile against
	 * Kitchen): whether {@code corpse} is a body a werewolf may eat ({@link CorpseEntity#isFleshForDevourer}).
	 */
	public static boolean devourable(net.minecraft.world.entity.Entity corpse) {
		return corpse instanceof CorpseEntity body && body.isFleshForDevourer();
	}

	/**
	 * A werewolf ({@code eater}, a beast or a player wearing one) bites into {@code corpse}: torn at as a scavenger tears
	 * it, a part at a time, {@code needed} bites to each. True when it's been torn open (the body's gone); false for a
	 * bite (or a part off), or for something that isn't a body it may eat.
	 */
	public static boolean devourBite(ServerLevel level, net.minecraft.world.entity.Entity eater, net.minecraft.world.entity.Entity corpse, int needed) {
		if (!(corpse instanceof CorpseEntity body) || !body.isFleshForDevourer()) {
			return false;
		}
		Vec3 in = body.position().subtract(eater.position()).multiply(1.0, 0.0, 1.0);
		in = in.lengthSqr() < 1.0E-4 ? Vec3.ZERO : in.normalize();
		return tear(level, eater, body, in, needed) == GONE;
	}

	/**
	 * Eats torn-off meat off the ground, a piece at a time. A pet eats any meat lying near it (so its owner can drop
	 * meat for it), and while it's hurt it's never too full to.
	 */
	private static final class EatMeatGoal extends Goal {
		private static final double REACH_SQ = 1.8 * 1.8;
		private final Mob mob;
		private final Hunger hunger;
		private @Nullable ItemEntity meat;
		private int giveUp, chew;

		EatMeatGoal(Mob mob, Hunger hunger) {
			this.mob = mob;
			this.hunger = hunger;
			setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		private boolean unable() {
			if (tame(mob)) {
				TamableAnimal pet = (TamableAnimal) mob;
				return pet.isOrderedToSit() || pet.getTarget() != null || mob.isPassenger() || mob.isVehicle()
					|| hunger.full(mob) && mob.getHealth() >= mob.getMaxHealth();
			}
			return busy(mob) || hunger.full(mob);
		}

		@Override
		public boolean canUse() {
			// (a sun-burner looks only now and then, and not while it stands in the sun: the check casts rays)
			if (unable() || mob.is(EntityTypeTags.BURN_IN_DAYLIGHT) && ((mob.tickCount + mob.getId()) % SUN_CHECK_EVERY != 0 || sunlit(mob, null))) {
				return false;
			}
			meat = null;
			double best = MEAT_SIGHT * MEAT_SIGHT;
			Iterable<ItemEntity> near = tame(mob)
				? mob.level().getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(MEAT_SIGHT), item -> petFood(mob, item))
				: CARRION;
			if (!tame(mob) && (mob.tickCount + mob.getId()) % GUTS_SNIFF_EVERY == 0) {
				// a gut pile (offal left lying, whoever dropped it) is smelt as far off as a body
				for (ItemEntity guts : mob.level().getEntitiesOfClass(ItemEntity.class, mob.getBoundingBox().inflate(smell(mob)),
					item -> item.getItem().is(com.jaymoskitchen.butchery.Butchery.OFFAL) && !sunlit(mob, item.position().add(0.0, 0.5, 0.0)))) {
					double distance = guts.distanceToSqr(mob);
					if (meat == null || distance < meat.distanceToSqr(mob)) {
						meat = guts;
					}
				}
				if (meat != null) {
					return true;
				}
			}
			for (ItemEntity item : near) {
				if (edible(item) && item.level() == mob.level() && !sunlit(mob, item.position().add(0.0, 0.5, 0.0))) {
					double distance = item.distanceToSqr(mob);
					if (distance < best) {
						best = distance;
						meat = item;
					}
				}
			}
			return meat != null;
		}

		@Override
		public void start() {
			giveUp = GIVE_UP;
			chew = 0;
			if (meat != null) {
				mob.getNavigation().moveTo(meat, 1.1);
			}
		}

		@Override
		public boolean canContinueToUse() {
			return meat != null && edible(meat) && giveUp > 0 && !unable() && !sunCheck(mob);
		}

		@Override
		public void tick() {
			giveUp--;
			if (meat == null || !edible(meat)) {
				return;
			}
			mob.getLookControl().setLookAt(meat.getX(), meat.getY(), meat.getZ(), 60.0F, 60.0F);
			if (mob.distanceToSqr(meat) > REACH_SQ) {
				chew = 0;
				hunger.eating = false;
				if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(meat, 1.1);
				}
				return;
			}
			mob.getNavigation().stop();
			hunger.eating = true;
			if (++chew < 20) {
				if (chew % 5 == 0 && mob.level() instanceof ServerLevel level) {
					if (!meat.getItem().isEmpty()) {
						level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, meat.getItem().getItem()),
							meat.getX(), meat.getY() + 0.15, meat.getZ(), 4, 0.1, 0.05, 0.1, 0.06);
					}
					com.jaymoskitchen.sound.KitchenSounds.chew(mob, 0.7F, 0.85F);
				}
				return;
			}
			chew = 0;
			meat.getItem().shrink(1);
			if (meat.getItem().isEmpty()) {
				CARRION.remove(meat);
				meat.discard();
				meat = null;
			}
			mob.heal(HEAL);
			hunger.ate(mob);
		}

		@Override
		public void stop() {
			meat = null;
			hunger.eating = false;
			mob.getNavigation().stop();
		}
	}

	/**
	 * Goes to a gut pile set down on the ground and eats it, a piece at a time. Pets don't. With {@code salt}, it is game
	 * coming to a salt lick instead: from farther off, never while a player stands in plain sight by it, and a lick lasts
	 * several visits.
	 */
	private static final class EatPileGoal extends Goal {
		private static final double REACH_SQ = 1.8 * 1.8;
		private final Mob mob;
		private final Hunger hunger;
		private net.minecraft.core.@Nullable BlockPos pile;
		private int giveUp, chew;

		private final boolean salt;

		EatPileGoal(Mob mob, Hunger hunger, boolean salt) {
			this.mob = mob;
			this.hunger = hunger;
			this.salt = salt;
			setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
		}

		private boolean anyPile(net.minecraft.core.BlockPos pos) {
			return Loaded.made(mob.level(), pos) && mob.level().getBlockState(pos).getBlock() instanceof com.jaymoskitchen.butchery.OffalPileBlock;
		}

		/** A pile of this animal's kind (salt for game, guts for scavengers), with nobody standing over it if it's a lick. */
		private boolean isPile(net.minecraft.core.BlockPos pos) {
			return anyPile(pos) && mob.level().getBlockState(pos).getBlock() instanceof com.jaymoskitchen.butchery.SaltLickBlock == salt
				&& !(salt && watched(pos));
		}

		private boolean watched(net.minecraft.core.BlockPos pos) {
			for (net.minecraft.world.entity.player.Player player : mob.level().players()) {
				if (!player.isSpectator() && !player.isCrouching() && pos.distToCenterSqr(player.position()) < LICK_WARY * LICK_WARY) {
					return true;
				}
			}
			return false;
		}

		@Override
		public boolean canUse() {
			if ((mob.tickCount + mob.getId()) % GUTS_SNIFF_EVERY != 0 || busy(mob) || hunger.full(mob) || sunlit(mob, null)) {
				return false;
			}
			Set<net.minecraft.core.BlockPos> piles = PILES.get(mob.level());
			if (piles == null || piles.isEmpty()) {
				return false;
			}
			pile = null;
			double best = salt ? LICK_DRAW * LICK_DRAW : smell(mob) * smell(mob);
			for (java.util.Iterator<net.minecraft.core.BlockPos> it = piles.iterator(); it.hasNext();) {
				net.minecraft.core.BlockPos pos = it.next();
				double distance = pos.distToCenterSqr(mob.position());
				if (distance >= best) {
					continue;
				}
				if (!anyPile(pos)) {
					it.remove();
					continue;
				}
				if (!isPile(pos) || sunlit(mob, net.minecraft.world.phys.Vec3.atCenterOf(pos))) {
					continue;
				}
				best = distance;
				pile = pos;
			}
			return pile != null;
		}

		@Override
		public void start() {
			giveUp = GIVE_UP;
			chew = 0;
		}

		@Override
		public boolean canContinueToUse() {
			return pile != null && giveUp > 0 && !busy(mob) && !hunger.full(mob) && isPile(pile) && !sunCheck(mob);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			giveUp--;
			// (the AI ticks a goal again before asking canContinueToUse: the pile may be gone, eaten by another or washed away)
			if (pile == null || !isPile(pile)) {
				return;
			}
			mob.getLookControl().setLookAt(pile.getX() + 0.5, pile.getY() + 0.1, pile.getZ() + 0.5, 60.0F, 60.0F);
			if (pile.distToCenterSqr(mob.position()) > REACH_SQ) {
				chew = 0;
				hunger.eating = false;
				if (mob.getNavigation().isDone()) {
					mob.getNavigation().moveTo(pile.getX() + 0.5, pile.getY(), pile.getZ() + 0.5, 1.1);
				}
				return;
			}
			mob.getNavigation().stop();
			hunger.eating = true;
			if (++chew < 20) {
				net.minecraft.world.item.Item bits = mob.level().getBlockState(pile).getBlock().asItem();
				if (chew % 5 == 0 && mob.level() instanceof ServerLevel level && bits != net.minecraft.world.item.Items.AIR) {
					level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, bits),
						pile.getX() + 0.5, pile.getY() + 0.15, pile.getZ() + 0.5, 4, 0.1, 0.05, 0.1, 0.06);
					com.jaymoskitchen.sound.KitchenSounds.chew(mob, 0.7F, 0.85F);
				}
				return;
			}
			chew = 0;
			giveUp = GIVE_UP;
			if (!salt || mob.getRandom().nextInt(LICK_USES_ONE_IN) == 0) {
				com.jaymoskitchen.butchery.OffalPileBlock.takeOne(mob.level(), pile, mob.level().getBlockState(pile));
			}
			mob.heal(HEAL);
			hunger.ate(mob);
		}

		@Override
		public void stop() {
			pile = null;
			hunger.eating = false;
			mob.getNavigation().stop();
		}
	}
}
