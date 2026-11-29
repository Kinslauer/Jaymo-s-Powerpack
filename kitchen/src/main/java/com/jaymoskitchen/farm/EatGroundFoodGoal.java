package com.jaymoskitchen.farm;

import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.item.ItemEntity;
import org.jspecify.annotations.Nullable;

/**
 * A farm animal wanders over to its food lying on the ground (a chicken to seeds, a cow or sheep to wheat, a pig to
 * carrots, a horse to apples...) and eats it, one at a time. Now and then that puts it in the mood to breed, as
 * hand-feeding would ({@link #LOVE_CHANCE}); a chicken that pecks up a seed lays an egg at dawn ({@link LayingHens}).
 * Tame pets (wolves, cats, parrots) leave your dropped food alone.
 */
public class EatGroundFoodGoal extends Goal {
	private static final double SEARCH = 8.0, REACH_SQ = 1.8 * 1.8;
	/** One in this many mouthfuls puts a grown animal in love. */
	private static final int LOVE_CHANCE = 4;
	/** One in this many goal checks looks for food (the search isn't free). */
	private static final int LOOK_CHANCE = 10;
	/**
	 * Ticks between new paths to food it hasn't reached. Asking every tick, an animal by food it couldn't reach (behind a
	 * fence, across water) worked out a path every tick for ten seconds, a large share of a freeze on the Deck (2026-11-18).
	 */
	private static final int REPATH_TICKS = 20;

	private final Animal animal;
	private @Nullable ItemEntity target;
	private int giveUp, repathIn;

	public EatGroundFoodGoal(Animal animal) {
		this.animal = animal;
		setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
	}

	@Override
	public boolean canUse() {
		if (animal.isVehicle() || animal.isPassenger() || animal.getRandom().nextInt(LOOK_CHANCE) != 0
			|| animal instanceof TamableAnimal pet && pet.isTame()) {
			return false;
		}
		List<ItemEntity> food = animal.level().getEntitiesOfClass(ItemEntity.class, animal.getBoundingBox().inflate(SEARCH),
			item -> item.isAlive() && !item.getItem().isEmpty() && animal.isFood(item.getItem()));
		target = null;
		double best = Double.MAX_VALUE;
		for (ItemEntity item : food) {
			double distance = item.distanceToSqr(animal);
			if (distance < best) {
				best = distance;
				target = item;
			}
		}
		return target != null;
	}

	@Override
	public void start() {
		giveUp = 200;
		repathIn = REPATH_TICKS;
		if (target != null) {
			animal.getNavigation().moveTo(target, 1.1);
		}
	}

	@Override
	public boolean canContinueToUse() {
		return target != null && target.isAlive() && !target.getItem().isEmpty() && giveUp > 0;
	}

	@Override
	public void tick() {
		giveUp--;
		if (target == null) {
			return;
		}
		if (target.getItem().isEmpty()) {
			// Another animal can empty a shared item between this goal's checks.
			target.discard();
			target = null;
			return;
		}
		animal.getLookControl().setLookAt(target, 30.0F, 30.0F);
		if (animal.distanceToSqr(target) > REACH_SQ) {
			if (animal.getNavigation().isDone() && --repathIn <= 0) {
				repathIn = REPATH_TICKS;
				if (!animal.getNavigation().moveTo(target, 1.1)) {
					// no way to it: leave it
					target = null;
				}
			}
			return;
		}
		// eat (a chicken pecks)
		if (animal.level() instanceof ServerLevel level) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, target.getItem().getItem()),
				target.getX(), target.getY() + 0.1, target.getZ(), 4, 0.1, 0.05, 0.1, 0.05);
			animal.playSound(SoundEvents.GENERIC_EAT.value(), 0.5F, animal instanceof Chicken ? 1.4F : 1.0F);
			animal.heal(1.0F);
			if (animal.getAge() == 0 && animal.canFallInLove() && animal.getRandom().nextInt(LOVE_CHANCE) == 0) {
				animal.setInLove(null);
			}
			if (animal instanceof Chicken hen) {
				LayingHens.feed(hen);
			}
		}
		target.getItem().shrink(1);
		if (target.getItem().isEmpty()) {
			target.discard();
		}
		target = null;
	}

	@Override
	public void stop() {
		target = null;
		animal.getNavigation().stop();
	}
}
