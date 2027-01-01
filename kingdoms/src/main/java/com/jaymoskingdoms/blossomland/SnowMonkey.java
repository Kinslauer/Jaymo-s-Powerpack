package com.jaymoskingdoms.blossomland;

import com.jaymoskingdoms.StallRaids;
import java.util.EnumSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The snow monkey of the cherry hills, a macaque that lives in troops.
 * <ul>
 * <li><b>What it does.</b> It keeps with its troop, runs from wolves and the other hunters, and by day a hungry one
 * goes into the fields and eats a ripe crop down to the ground ({@link #RAID_TICKS} before it wants another). In
 * winter it finds the still, warm water of a settlement (the bath house pool) and sits in it.</li>
 * <li><b>The market.</b> A hungry one by a town's stalls takes a piece of fruit off one ({@link StallRaids}) and makes
 * off with it in its hand, to eat it where nobody is near. One of the folk who sees it cries out and runs after it. Hit,
 * caught up with, or run at by a player, it drops what it took.</li>
 * <li><b>What comes back.</b> A troop by a village costs it part of its harvest and its wares for as long as the troop is
 * hungry.</li>
 * <li><b>Looked after.</b> Fruit or roots from the hand feed the whole troop near for a day ({@link #FED_TICKS}), and a
 * fed troop leaves the fields and the stalls alone and cries out when a monster comes near ({@link #ALARM_RANGE}), as macaques do
 * for a snake or a hawk.</li>
 * </ul>
 */
public class SnowMonkey extends BlossomAnimal {
	static final double HEALTH = 10.0, SPEED = 0.28;
	static final long FED_TICKS = 24000L, RAID_TICKS = 6000L;
	static final double SHARE_RANGE = 10.0, ALARM_RANGE = 12.0;
	static final int ALARM_EVERY = 100, SOAK_TICKS = 1200;
	/** How far (blocks) a troop looks for a hot spring in winter, and how often (ticks). */
	static final int ONSEN_RANGE = 32, ONSEN_EVERY = 400;
	static final Set<Item> FOOD = Set.of(Items.APPLE, Items.SWEET_BERRIES, Items.GLOW_BERRIES, Items.MELON_SLICE, Items.CARROT, Items.POTATO,
		Items.BEETROOT, Items.BREAD, Items.PUMPKIN_SEEDS, Items.MELON_SEEDS);

	/** How far it looks for a stall, and how often (ticks). */
	static final int STALL_RANGE = 14, STALL_EVERY = 160;
	/** It eats what it took once it has run this long (ticks) and nobody is this near, or after this long at all. */
	static final int BOLT_TICKS = 60, BOLT_MOST = 400;
	static final double ALONE = 8.0;
	/** It is caught: one of the folk, or a running player, this near. One gives up after this long (ticks). */
	static final double CAUGHT = 2.5, RUN_AT = 3.5;
	static final int CHASE_TICKS = 200, CHASE_EVERY = 10;
	/** Made to drop it, it keeps off the stalls this long (ticks). */
	static final int WARY_TICKS = 2400;

	private int soakUntil, waryUntil;
	private @Nullable Villager chaser;
	private int chasedUntil;

	public SnowMonkey(EntityType<? extends SnowMonkey> type, Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return createAnimalAttributes().add(Attributes.MAX_HEALTH, HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED);
	}

	static boolean food(ItemStack stack) {
		return FOOD.contains(stack.getItem());
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		this.goalSelector.addGoal(1, this.fleePredators(10.0F, 1.3));
		this.goalSelector.addGoal(1, new PanicGoal(this, 1.5));
		this.goalSelector.addGoal(1, new Bolt());
		this.goalSelector.addGoal(2, new Soak());
		this.goalSelector.addGoal(3, new TemptGoal(this, 1.1, SnowMonkey::food, false));
		this.goalSelector.addGoal(4, new SeekBlock(STALL_RANGE, 3, STALL_EVERY, 1.2, 2.0) {
			@Override
			protected boolean wants() {
				return !SnowMonkey.this.fed() && !SnowMonkey.this.loaded() && SnowMonkey.this.tickCount >= SnowMonkey.this.waryUntil
					&& SnowMonkey.this.level().isBrightOutside();
			}

			@Override
			protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
				return StallRaids.wares(level, pos, state);
			}

			@Override
			protected void arrive(ServerLevel level, BlockPos pos) {
				SnowMonkey.this.rob(level, pos);
			}
		});
		this.goalSelector.addGoal(4, new SeekBlock(10, 3, 100, 1.1, 1.6) {
			@Override
			protected boolean wants() {
				return !SnowMonkey.this.fed() && !SnowMonkey.this.loaded() && SnowMonkey.this.level().isBrightOutside();
			}

			@Override
			protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
				return state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state);
			}

			@Override
			protected void arrive(ServerLevel level, BlockPos pos) {
				// it eats the ripe crop where it stands and leaves the root
				BlockState state = level.getBlockState(pos);
				level.setBlock(pos, ((CropBlock) state.getBlock()).getStateForAge(0), 3);
				level.levelEvent(2001, pos, net.minecraft.world.level.block.Block.getId(state));
				SnowMonkey.this.feed(level, RAID_TICKS);
			}
		});
		this.goalSelector.addGoal(5, new SeekBlock(12, 3, 200, 1.0, 1.2) {
			@Override
			protected boolean wants() {
				return winter(SnowMonkey.this.level()) && SnowMonkey.this.soakUntil < SnowMonkey.this.tickCount && SnowMonkey.this.amongBlossomFolk();
			}

			@Override
			protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
				return level.getFluidState(pos).is(FluidTags.WATER) && level.getBlockState(pos.above()).isAir() && level.getFluidState(pos.below()).isEmpty();
			}

			@Override
			protected void arrive(ServerLevel level, BlockPos pos) {
				SnowMonkey.this.soakUntil = SnowMonkey.this.tickCount + SOAK_TICKS;
			}
		});
		// a hot spring beyond the village's fields (Psithurism's onsen water, set by PsithurismCompat) is worth a longer walk in winter
		this.goalSelector.addGoal(5, new SeekBlock(ONSEN_RANGE, 4, ONSEN_EVERY, 1.0, 1.2) {
			@Override
			protected boolean wants() {
				return winter(SnowMonkey.this.level()) && SnowMonkey.this.soakUntil < SnowMonkey.this.tickCount;
			}

			@Override
			protected boolean matches(ServerLevel level, BlockPos pos, BlockState state) {
				return com.jaymoskingdoms.PsithurismCompat.onsenWater(state) && level.getBlockState(pos.above()).isAir();
			}

			@Override
			protected void arrive(ServerLevel level, BlockPos pos) {
				SnowMonkey.this.soakUntil = SnowMonkey.this.tickCount + SOAK_TICKS;
			}
		});
		this.goalSelector.addGoal(6, new KeepTogether(10.0, 1.1));
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.9));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
	}

	@Override
	protected void customServerAiStep(ServerLevel level) {
		super.customServerAiStep(level);
		if (this.loaded()) {
			this.chased(level);
		}
		if (this.fed() && (this.tickCount + this.getId()) % ALARM_EVERY == 0) {
			Monster seen = level.getNearestEntity(Monster.class, net.minecraft.world.entity.ai.targeting.TargetingConditions.forNonCombat().range(ALARM_RANGE),
				this, this.getX(), this.getY(), this.getZ(), this.getBoundingBox().inflate(ALARM_RANGE, 4.0, ALARM_RANGE));
			if (seen != null && this.hasLineOfSight(seen)) {
				this.getLookControl().setLookAt(seen);
				this.playSound(SoundEvents.FOX_SCREECH, 1.4F, 1.7F);
			}
		}
	}

	// ---- the stalls --------------------------------------------------------------------------------------------------------

	/** It has something in its hand it took. */
	boolean loaded() {
		return !this.getMainHandItem().isEmpty();
	}

	/** Takes a piece of fruit off the stall at {@code pos}; whoever of the folk sees it gives chase. */
	void rob(ServerLevel level, BlockPos pos) {
		this.setItemSlot(EquipmentSlot.MAINHAND, StallRaids.take(level, pos, SnowMonkey::food));
		this.setGuaranteedDrop(EquipmentSlot.MAINHAND);
		this.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		this.playSound(SoundEvents.ITEM_PICKUP, 0.6F, 0.8F);
		this.chaser = StallRaids.cry(level, this);
		this.chasedUntil = this.tickCount + CHASE_TICKS;
	}

	private void chased(ServerLevel level) {
		if (this.chaser != null) {
			if (this.tickCount >= this.chasedUntil || this.tickCount % CHASE_EVERY == 0 && !StallRaids.chase(this.chaser, this)) {
				this.chaser = null;
			} else if (this.chaser.distanceTo(this) < CAUGHT && this.chasedUntil - this.tickCount < CHASE_TICKS - 2 * CHASE_EVERY) {
				this.letGo(level);
				return;
			}
		}
		Player near = level.getNearestPlayer(this, RUN_AT);
		if (near != null && near.isSprinting() && !near.isSpectator()) {
			this.letGo(level);
		}
	}

	/** Drops what it took and keeps off the stalls a while. */
	void letGo(ServerLevel level) {
		ItemStack took = this.getMainHandItem();
		this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		this.spawnAtLocation(level, took);
		this.playSound(SoundEvents.FOX_SCREECH, 1.0F, 1.8F);
		this.waryUntil = this.tickCount + WARY_TICKS;
		this.chaser = null;
	}

	private void eat(ServerLevel level) {
		ItemStack took = this.getMainHandItem();
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, took.getItem()), this.getX(), this.getY() + 0.7, this.getZ(), 8, 0.12, 0.1, 0.12, 0.04);
		this.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
		this.feed(level, RAID_TICKS);
		this.chaser = null;
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		boolean hurt = super.hurtServer(level, source, damage);
		if (hurt && this.isAlive() && this.loaded()) {
			this.letGo(level);
		}
		return hurt;
	}

	@Override
	public InteractionResult mobInteract(Player player, InteractionHand hand) {
		InteractionResult fed = this.handFeed(player, hand, SnowMonkey::food, FED_TICKS);
		if (fed == InteractionResult.PASS) {
			return super.mobInteract(player, hand);
		}
		if (this.level() instanceof ServerLevel level) {
			// what one is given the troop shares
			for (SnowMonkey m : level.getEntitiesOfClass(SnowMonkey.class, this.getBoundingBox().inflate(SHARE_RANGE), m -> m != this)) {
				m.fedUntil = Math.max(m.fedUntil, this.fedUntil);
			}
		}
		return fed;
	}

	@Override
	protected SoundEvent getAmbientSound() {
		return SoundEvents.FOX_AMBIENT;
	}

	@Override
	protected SoundEvent getHurtSound(DamageSource source) {
		return SoundEvents.FOX_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return SoundEvents.FOX_DEATH;
	}

	@Override
	public float getVoicePitch() {
		return 1.5F;
	}

	/** Away with what it took, and eating it once it is by itself. */
	private final class Bolt extends Goal {
		private int ran;

		Bolt() {
			this.setFlags(EnumSet.of(Flag.MOVE));
		}

		@Override
		public boolean canUse() {
			return SnowMonkey.this.loaded();
		}

		@Override
		public void start() {
			this.ran = 0;
		}

		@Override
		public boolean requiresUpdateEveryTick() {
			return true;
		}

		@Override
		public void tick() {
			SnowMonkey me = SnowMonkey.this;
			this.ran++;
			if (!(me.level() instanceof ServerLevel level) || !me.getNavigation().isDone() && this.ran < BOLT_MOST) {
				return;
			}
			LivingEntity near = me.chaser;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, me.getBoundingBox().inflate(ALONE, 4.0, ALONE), e -> e instanceof Villager || e instanceof Player p && !p.isSpectator())) {
				if (near == null || e.distanceToSqr(me) < near.distanceToSqr(me)) {
					near = e;
				}
			}
			if (this.ran >= BOLT_MOST || near == null && this.ran >= BOLT_TICKS) {
				me.eat(level);
				return;
			}
			Vec3 to = near == null ? DefaultRandomPos.getPos(me, 12, 5) : DefaultRandomPos.getPosAway(me, 16, 6, near.position());
			if (to != null) {
				me.getNavigation().moveTo(to.x, to.y, to.z, 1.6);
			}
		}
	}

	/** Sitting in the warm water: it does not move while the soak lasts and it is still in the water. */
	private final class Soak extends Goal {
		Soak() {
			this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
		}

		@Override
		public boolean canUse() {
			return SnowMonkey.this.tickCount < SnowMonkey.this.soakUntil && SnowMonkey.this.isInWater();
		}

		@Override
		public void start() {
			SnowMonkey.this.getNavigation().stop();
		}
	}
}
