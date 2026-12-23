package com.jaymoskitchen.corpse;

import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-23): a zombie that rotted down far enough to get up as a skeleton ({@link CorpseEntity}'s rise as bones)
 * "should not just get bows, they still fight unarmed until they find a weapon". Such a skeleton is marked
 * ({@link #TAG}, saved with it) and gets up with nothing in its hands, so it fights with its fists (the game's own skeleton
 * melee goal for an empty hand). It looks for a weapon lying on the ground ({@link Seek}): with no foe, any it can see
 * within {@link #SEARCH_RANGE}; in a fight, only one within {@link #FIGHT_RANGE} of it, else it keeps swinging. Whatever it
 * finds (a blade, an axe, a spear, a bow) goes in its hand, and it fights with that from then on; it drops it when it falls.
 * Kingdoms leaves the tag's skeletons out of the weapons and shields a world tier hands monsters (armour still comes).
 */
public final class RisenBones {
	/** On a skeleton risen from a rotted zombie. Kingdoms reads it by name. */
	public static final String TAG = "jaymoskitchen.risen_bones";
	/** How far it looks for a weapon when there's no fight on, and in one (blocks). */
	static final double SEARCH_RANGE = 16.0, FIGHT_RANGE = 4.0;
	/** How near it must get to take it up (blocks). */
	static final double REACH = 1.6;
	/** How often it looks about for one (ticks), and the longest it walks after one before giving up. */
	static final int LOOK_EVERY = 20, GIVE_UP_TICKS = 200;

	/** Skeletons already given the goal (the load event can come more than once for one mob). */
	private static final Set<PathfinderMob> GIVEN = Collections.newSetFromMap(new WeakHashMap<>());

	private RisenBones() {
	}

	public static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof PathfinderMob mob && mob.entityTags().contains(TAG) && GIVEN.add(mob)) {
				((com.jaymoskitchen.mixin.MobAccessor) mob).jaymoskitchen$goals().addGoal(2, new Seek(mob));
			}
		});
	}

	/** Whether {@code stack} is something to fight with: a blade, axe, spear, mace, trident, bow or crossbow. */
	static boolean weapon(ItemStack stack) {
		return !stack.isEmpty() && (stack.getItem() instanceof ProjectileWeaponItem || stack.is(ItemTags.SWORDS) || stack.is(ItemTags.AXES)
			|| stack.is(ItemTags.SPEARS) || stack.is(Items.MACE) || stack.is(Items.TRIDENT) || stack.is(ItemTags.WEAPON_ENCHANTABLE));
	}

	/** An empty-handed risen skeleton goes for a weapon it can see lying near (see the class note), and takes it up. */
	static final class Seek extends Goal {
		private final PathfinderMob mob;
		private @Nullable ItemEntity item;
		private int cooldown, walked, repath;

		Seek(PathfinderMob mob) {
			this.mob = mob;
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
		}

		@Override
		public boolean canUse() {
			if (!this.mob.getMainHandItem().isEmpty() || !(this.mob.level() instanceof ServerLevel level) || --this.cooldown > 0) {
				return false;
			}
			this.cooldown = LOOK_EVERY;
			this.item = nearest(level);
			return this.item != null;
		}

		@Override
		public boolean canContinueToUse() {
			ItemEntity at = this.item;
			return at != null && at.isAlive() && this.mob.getMainHandItem().isEmpty() && this.walked < GIVE_UP_TICKS
				&& this.mob.distanceToSqr(at) <= range() * range() * 2.25;
		}

		@Override
		public void start() {
			this.walked = 0;
			this.repath = 0;
		}

		@Override
		public void stop() {
			this.item = null;
			this.mob.getNavigation().stop();
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			ItemEntity at = this.item;
			if (at == null) {
				return;
			}
			this.walked++;
			this.mob.getLookControl().setLookAt(at, 30.0F, 30.0F);
			if (this.mob.distanceToSqr(at) <= REACH * REACH && this.mob.level() instanceof ServerLevel level) {
				take(level, at);
				this.item = null;
			} else if (--this.repath <= 0) {
				this.repath = 10;
				this.mob.getNavigation().moveTo(at, 1.1);
			}
		}

		/** How far it will go for one now: near at hand in a fight, else as far as it sees. */
		private double range() {
			LivingEntity foe = this.mob.getTarget();
			return foe != null && foe.isAlive() ? FIGHT_RANGE : SEARCH_RANGE;
		}

		private @Nullable ItemEntity nearest(ServerLevel level) {
			double range = range();
			ItemEntity best = null;
			double bestDistance = Double.MAX_VALUE;
			for (ItemEntity found : level.getEntitiesOfClass(ItemEntity.class, this.mob.getBoundingBox().inflate(range))) {
				if (!found.isAlive() || found.isInLava() || !weapon(found.getItem())) {
					continue;
				}
				double distance = this.mob.distanceToSqr(found);
				if (distance <= range * range && distance < bestDistance && this.mob.getSensing().hasLineOfSight(found)) {
					bestDistance = distance;
					best = found;
				}
			}
			return best;
		}

		/** One of the stack into its hand, dropped again when it falls. */
		private void take(ServerLevel level, ItemEntity at) {
			if (!at.isAlive() || !this.mob.getMainHandItem().isEmpty()) {
				return;
			}
			ItemStack stack = at.getItem().copy();
			ItemStack one = stack.split(1);
			this.mob.take(at, 1);
			if (stack.isEmpty()) {
				at.discard();
			} else {
				at.setItem(stack);
			}
			// (a skeleton picks its bow or melee goal again as its hand changes)
			this.mob.setItemSlot(EquipmentSlot.MAINHAND, one);
			this.mob.setGuaranteedDrop(EquipmentSlot.MAINHAND);
			level.playSound(null, this.mob.getX(), this.mob.getY(), this.mob.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE, 0.4F, 0.8F);
		}
	}
}
