package com.jaymoskingdoms.soulslike;

import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/**
 * An Invading Forlorn, a lone {@link Forlorn} that walks the Nether hunting players from far off, glowing red through walls:
 * Soulslike Weaponry's {@code EvilForlorn}, rewritten. It takes no harm from fire but lava eats at it all the same.
 */
public class EvilForlorn extends Forlorn {
	static final double HEALTH = 30.0, ARMOR = 0.0, FOLLOW = 250.0;
	/** Its glow's colour. */
	static final int GLOW = 0x9e0010;
	/** How often lava hurts it (ticks), and how much. */
	static final int LAVA_EVERY = 10;
	static final float LAVA_DAMAGE = 1.0F;
	/** How often it spawns among the Nether's monsters, and how many come; the heights it spawns between. */
	static final int WEIGHT = 15, MIN = 1, MAX = 1, LOWEST = 40, HIGHEST = 100;
	/** What it never spawns on (the old mod kept it out of the forests' trees and wart, and the basalt deltas). */
	private static final Set<Block> NOT_ON = Set.of(Blocks.WARPED_WART_BLOCK, Blocks.WARPED_NYLIUM, Blocks.WARPED_STEM, Blocks.SHROOMLIGHT,
		Blocks.CRIMSON_STEM, Blocks.NETHER_WART_BLOCK, Blocks.BASALT);

	public EvilForlorn(EntityType<? extends EvilForlorn> type, Level level) {
		super(type, level);
		this.xpReward = 20;
	}

	public static AttributeSupplier.Builder createEvilForlornAttributes() {
		return Forlorn.createForlornAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.ARMOR, ARMOR).add(Attributes.FOLLOW_RANGE, FOLLOW);
	}

	public static boolean canSpawn(EntityType<EvilForlorn> type, ServerLevelAccessor level, EntitySpawnReason reason, BlockPos pos, RandomSource random) {
		return level.getDifficulty() != Difficulty.PEACEFUL && pos.getY() > LOWEST && pos.getY() < HIGHEST
			&& !NOT_ON.contains(level.getBlockState(pos.below()).getBlock()) && level.getFluidState(pos).isEmpty();
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.0, true));
		this.goalSelector.addGoal(8, new WaterAvoidingRandomStrollGoal(this, 1.0));
		this.goalSelector.addGoal(10, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(10, new RandomLookAroundGoal(this));
		this.targetSelector.addGoal(1, new NearestAttackableTargetGoal<>(this, Player.class, true));
		this.targetSelector.addGoal(4, new HurtByTargetGoal(this).setAlertOthers());
	}

	@Override
	public void tick() {
		super.tick();
		if (this.level() instanceof ServerLevel level && this.isInLava() && this.tickCount % LAVA_EVERY == 0) {
			this.hurtServer(level, this.damageSources().magic(), LAVA_DAMAGE);
		}
	}

	@Override
	public boolean isCurrentlyGlowing() {
		return true;
	}

	@Override
	public int getTeamColor() {
		return GLOW;
	}
}
