/*
 * Ported from Cold Sweat by Mikul (Momo-Softworks), https://github.com/Momo-Studios/Cold-Sweat (branch 26.2-FG,
 * common/entity/goal/EatObjectsGoal.java, EdibleTemptGoal.java, LazyLookGoal.java), GNU General Public License v3: see
 * kingdoms/src/main/resources/licenses/cold-sweat/LICENSE. An unofficial Fabric port, with Mikul's blessing (2026-12-24).
 * Changed: the three goals live in one file; the tongue's pull and swallow are timed by the goal's own tick counts in
 * place of Cold Sweat's task scheduler; who a tossed item is for is a Fabric attachment ({@link Chameleons#RECIPIENT}).
 */
package com.jaymoskingdoms.chameleon;

import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The chameleon's own goals: snapping things up, following food, looking about lazily. */
final class ChameleonGoals {
	private ChameleonGoals() {
	}

	/** Food tossed by someone it trusts (or for taming), and silverfish: walk up, then the tongue. */
	static final class EatObjects extends Goal {
		private final TagKey<EntityType<?>> wanted;
		private final Chameleon entity;
		private @Nullable Entity target;
		private Vec3 lookPos = Vec3.ZERO;
		/** Ticks till the tongue pulls the target in, and till it's swallowed (-1 when not under way). */
		private int pullIn = -1, swallowIn = -1;

		EatObjects(Chameleon chameleon, TagKey<EntityType<?>> wanted) {
			this.wanted = wanted;
			this.entity = chameleon;
		}

		@Override
		public boolean canUse() {
			return this.entity.getLastHurtByMob() == null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.target != null && this.target.isAlive() && !this.target.isRemoved() || this.entity.getEatTimer() > 0 || this.swallowIn >= 0;
		}

		@Override
		public boolean isInterruptable() {
			return false;
		}

		@Override
		public void start() {
			List<Entity> near = this.entity.level().getEntities(this.entity, new AABB(this.entity.blockPosition()).inflate(5), e -> true);
			for (Entity ent : near) {
				if (ent instanceof ItemEntity item && item.getOwner() != null
					&& (this.entity.isPlayerTrusted(item.getOwner().getUUID()) || this.entity.isTamingItem(item.getItem()))) {
					ItemStack stack = item.getItem();
					ChameleonEdibles.Edible edible = ChameleonEdibles.of(stack);
					UUID recipient = item.getAttached(Chameleons.RECIPIENT);
					if (edible != null && (recipient == null || recipient.equals(this.entity.getUUID()))) {
						if (this.entity.getCooldown(edible) <= 0 && edible.shouldEat(stack, this.entity, item.getOwner()) || this.isBreedingItem(stack)) {
							this.target = ent;
							this.lookPos = ent.position();
							break;
						}
					}
				} else if (ent.getType().builtInRegistryHolder().is(this.wanted)) {
					this.target = ent;
					this.lookPos = ent.position();
					break;
				}
			}
		}

		@Override
		public void stop() {
			this.target = null;
			this.pullIn = -1;
			this.swallowIn = -1;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			if (this.pullIn >= 0 && this.pullIn-- == 0 && this.target != null) {
				// the tongue has it: send it flying in
				this.target.setDeltaMovement(this.entity.position().subtract(this.target.position()).normalize().scale(0.75));
			}
			if (this.swallowIn >= 0 && this.swallowIn-- == 0) {
				this.swallow();
			}
			if ((this.target == null || this.target.isRemoved()) && this.entity.getEatTimer() <= 0) {
				return;
			}
			if (this.target == null) {
				return;
			}
			this.lookPos = this.target.position().add(this.target.getDeltaMovement());
			this.entity.getLookControl().setLookAt(this.lookPos);
			if (this.entity.getEatTimer() <= 0 && this.swallowIn < 0) {
				PathNavigation navigator = this.entity.getNavigation();
				Path path = navigator.createPath(this.target, 0);
				if (path != null) {
					navigator.moveTo(path, 1.5);
				}
				if (Math.sqrt(this.entity.distanceToSqr(this.target)) < 1.5 && Math.abs(this.entity.getY() - this.target.getY()) < 1 && this.target.isAlive()) {
					navigator.stop();
					this.entity.getLookControl().setLookAt(this.lookPos);
					this.entity.eatAnimation();
					this.entity.playSound(Chameleons.TONGUE_OUT, 1.0F, this.entity.getRandom().nextFloat() * 0.2F + 0.9F);
					this.pullIn = this.entity.getEatAnimLength() / 2;
					this.swallowIn = this.entity.getEatAnimLength() / 2 + 2;
				}
			}
		}

		private void swallow() {
			Entity eaten = this.target;
			if (eaten == null || !eaten.isAlive() || eaten.isRemoved() || !(this.entity.level() instanceof ServerLevel level)) {
				return;
			}
			this.entity.onEatEntity(eaten);
			eaten.remove(Entity.RemovalReason.KILLED);
			if (eaten instanceof ItemEntity item) {
				Entity thrower = item.getOwner();
				if (thrower != null && item.getItem().getCount() > 1) {
					// one eaten: the rest is still yours, still for it
					ItemStack rest = item.getItem().copy();
					rest.shrink(1);
					ItemEntity left = this.entity.spawnAtLocation(level, rest);
					if (left != null) {
						left.setThrower(thrower);
						left.setAttached(Chameleons.RECIPIENT, this.entity.getUUID());
					}
				}
			}
			this.entity.playSound(Chameleons.TONGUE_IN, 1.0F, this.entity.getRandom().nextFloat() * 0.2F + 0.9F);
			this.target = null;
		}

		private boolean isBreedingItem(ItemStack stack) {
			return this.entity.canFallInLove() && this.entity.isFood(stack);
		}
	}

	/** It follows someone holding something it would eat. */
	static final class EdibleTempt extends TemptGoal {
		private static final TargetingConditions TEMPT_TARGETING = TargetingConditions.forNonCombat().range(10.0D).ignoreLineOfSight();
		private final TargetingConditions targeting;
		private final Chameleon chameleon;
		private int calmDown = 0;
		private boolean running = false;

		EdibleTempt(Chameleon mob, double speedModifier, boolean canScare) {
			super(mob, speedModifier, stack -> false, canScare);
			this.chameleon = mob;
			this.targeting = TEMPT_TARGETING.copy().selector((target, level) -> this.shouldFollow(target));
		}

		@Override
		public boolean canUse() {
			if (this.calmDown > 0) {
				this.calmDown--;
				return false;
			}
			this.player = getServerLevel(this.chameleon).getNearestPlayer(this.targeting, this.chameleon);
			return this.player != null;
		}

		private boolean shouldFollow(LivingEntity entity) {
			for (ItemStack stack : List.of(entity.getMainHandItem(), entity.getOffhandItem())) {
				ChameleonEdibles.Edible edible = ChameleonEdibles.of(stack);
				if (edible != null && edible.shouldEat(stack, this.chameleon, entity)) {
					return true;
				}
			}
			return false;
		}

		@Override
		public void start() {
			super.start();
			this.running = true;
		}

		@Override
		public void stop() {
			super.stop();
			this.running = false;
		}

		@Override
		public boolean isRunning() {
			return this.running;
		}
	}

	/** Now and then it turns its head to look somewhere else for a second or two. */
	static final class LazyLook extends Goal {
		private final Mob mob;
		private double relX;
		private double relZ;
		private int lookTime;

		LazyLook(Mob mob) {
			this.mob = mob;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			return this.mob.getRandom().nextFloat() < 0.02F;
		}

		@Override
		public boolean canContinueToUse() {
			return this.lookTime >= 0;
		}

		@Override
		public void start() {
			double angle = (Math.PI * 2D) * this.mob.getRandom().nextDouble();
			this.relX = Math.cos(angle);
			this.relZ = Math.sin(angle);
			this.lookTime = 20 + this.mob.getRandom().nextInt(20);
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			--this.lookTime;
			if (!(this.mob.getVehicle() instanceof Player)) {
				this.mob.getLookControl().setLookAt(this.mob.getX() + this.relX, this.mob.getEyeY(), this.mob.getZ() + this.relZ);
			}
		}
	}
}
