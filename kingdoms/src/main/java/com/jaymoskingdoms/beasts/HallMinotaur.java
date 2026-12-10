package com.jaymoskingdoms.beasts;

import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import org.jspecify.annotations.Nullable;

/**
 * The hall minotaur (Mythos track k5): the guardian of the sunken halls under the plains, savannas and dripstone caves
 * ({@code worldgen/structure/minotaur_hall}, Mythos &amp; Mortals' arena), drawn as Mythos' minotaur with its axe. It
 * fights as the labyrinth's {@link Minotaur} does, with Mythos' numbers: tougher, slower to its overhead, and its
 * overhead and gore go through half a foe's armour. It stays in its hall, shows its health bar to everyone within
 * {@link Minotaur#BAR_RANGE} while it fights, and once killed the hall stays empty (it is stood there once, when the hall
 * is made).
 */
public class HallMinotaur extends Minotaur {
	/** Mythos' numbers: health, armour, toughness, knockback resistance, swing, overhead, shove, gore, armour pierced. */
	static final double HALL_HEALTH = 260.0, HALL_ARMOR = 10.0, HALL_TOUGHNESS = 6.0, HALL_KNOCKBACK_RESIST = 0.9, HALL_SWING = 13.0;
	static final float HALL_SLAM = 20.0F, HALL_SHOVE = 8.0F, HALL_GORE = 20.0F, HALL_PIERCE = 0.5F;
	/** Its blows' timing, from Mythos' animations: a combo swing (17 ticks, landing at 8) and the overhead (37, at 20). */
	static final int HALL_SWING_TICKS = 17, HALL_SWING_HIT = 8, HALL_SLAM_TICKS = 37, HALL_SLAM_HIT = 20;
	/** How far from where it was stood it keeps (blocks): the hall is 39 across. */
	static final int HALL_RADIUS = 17;

	public HallMinotaur(EntityType<? extends HallMinotaur> type, Level level) {
		super(type, level);
		this.xpReward = 80;
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Minotaur.createAttributes().add(Attributes.MAX_HEALTH, HALL_HEALTH).add(Attributes.ARMOR, HALL_ARMOR)
			.add(Attributes.ARMOR_TOUGHNESS, HALL_TOUGHNESS).add(Attributes.KNOCKBACK_RESISTANCE, HALL_KNOCKBACK_RESIST)
			.add(Attributes.ATTACK_DAMAGE, HALL_SWING);
	}

	@Override
	public @Nullable SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason reason,
		@Nullable SpawnGroupData data) {
		this.setPersistenceRequired();
		this.setHomeTo(this.blockPosition(), HALL_RADIUS);
		return super.finalizeSpawn(level, difficulty, reason, data);
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected float slamDamage() {
		return HALL_SLAM;
	}

	@Override
	protected float shoveDamage() {
		return HALL_SHOVE;
	}

	@Override
	protected float goreDamage() {
		return HALL_GORE;
	}

	@Override
	protected float pierce() {
		return HALL_PIERCE;
	}

	@Override
	protected int swingTicks() {
		return HALL_SWING_TICKS;
	}

	@Override
	protected int swingHit() {
		return HALL_SWING_HIT;
	}

	@Override
	protected int slamTicks() {
		return HALL_SLAM_TICKS;
	}

	@Override
	protected int slamHit() {
		return HALL_SLAM_HIT;
	}

	@Override
	protected boolean barred() {
		return true;
	}

	/** Its moves are drawn by its own keyframed model, not GeckoLib. */
	@Override
	protected void animate(String anim) {
	}
}
