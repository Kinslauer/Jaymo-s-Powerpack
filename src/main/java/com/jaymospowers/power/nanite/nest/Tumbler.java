package com.jaymospowers.power.nanite.nest;

import java.util.EnumSet;
import java.util.List;
import com.jaymospowers.power.nanite.NanoSounds;
import com.jaymospowers.power.nanite.item.NanoItems;
import com.jaymospowers.power.nanite.pickup.Belongings;
import com.jaymospowers.power.nanite.pickup.PickupFilter;
import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.BreedGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.FollowOwnerGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.SitWhenOrderedToGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

/**
 * A Tumbler: an old nanite nest's gentle one: a frame of nanite cubes round a glowing core, that gets about by tumbling over
 * its own edges (its core stays level). Iron nuggets tame it (one in three). A tame one follows you, sits when you
 * right-click it, and gathers what's lying about into its frame (where you can see it turning): never what you've told your
 * nanites to leave alone, and never what someone else dropped or owns ({@link Belongings}). Crouch and right-click it to
 * take what it's carrying. Two tame ones fed Seed Nanites build a little one. Shown a Cube Cache, it calls that home (see
 * CubeCacheBlock).
 */
public class Tumbler extends TamableAnimal implements InventoryCarrier {
	private static final EntityDataAccessor<ItemStack> SHOWN = SynchedEntityData.defineId(Tumbler.class, EntityDataSerializers.ITEM_STACK);
	/** How far it looks for things to gather, and how far from you it goes for them (blocks). */
	public static final double GATHER_RANGE = 10.0;
	private static final double LEASH = 16.0;

	private final SimpleContainer inventory = new SimpleContainer(9);
	/** How far from its Cube Cache a Tumbler that calls one home gathers (blocks). */
	public static final double HOME_RANGE = 24.0;
	/** Carrying anything this long (ticks), it takes it home even if there's more to gather. */
	public static final int CARRY_LIMIT = 1200;
	/** The Cube Cache it calls home (none: it follows its owner, as before). */
	private @Nullable BlockPos cache;
	/** How long it's been carrying something (ticks). */
	private int carriedFor;
	/** (Drawing: how far it's rolled, now and a tick ago.) */
	public float rolled;
	public float rolledBefore;

	public Tumbler(final EntityType<? extends Tumbler> type, final Level level) {
		super(type, level);
	}

	public static AttributeSupplier.Builder createAttributes() {
		return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 14.0).add(Attributes.MOVEMENT_SPEED, 0.24).add(Attributes.ARMOR, 4.0)
			.add(Attributes.TEMPT_RANGE, 10.0);
	}

	/** None come into the world on their own (they come up out of an old nest's moss, see NaniteNest): only an egg or a spawner's. */
	public static boolean canSpawn(final EntityType<Tumbler> type, final LevelAccessor level, final EntitySpawnReason reason, final BlockPos pos,
		final RandomSource random) {
		return reason == EntitySpawnReason.SPAWNER || reason == EntitySpawnReason.SPAWN_ITEM_USE;
	}

	@Override
	protected void defineSynchedData(final SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(SHOWN, ItemStack.EMPTY);
	}

	/** What it shows turning inside its frame (the first thing it carries). */
	public ItemStack shown() {
		return this.entityData.get(SHOWN);
	}

	private void updateShown() {
		ItemStack first = ItemStack.EMPTY;
		for (int i = 0; i < this.inventory.getContainerSize(); i++) {
			if (!this.inventory.getItem(i).isEmpty()) {
				first = this.inventory.getItem(i).copyWithCount(1);
				break;
			}
		}
		this.entityData.set(SHOWN, first);
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(1, new FloatGoal(this));
		this.goalSelector.addGoal(2, new SitWhenOrderedToGoal(this));
		this.goalSelector.addGoal(3, new BreedGoal(this, 1.0));
		this.goalSelector.addGoal(3, new DeliverGoal(this));
		this.goalSelector.addGoal(4, new GatherGoal(this));
		this.goalSelector.addGoal(5, new TemptGoal(this, 1.1, stack -> stack.is(Items.IRON_NUGGET) || this.isFood(stack), false));
		this.goalSelector.addGoal(6, new FollowOwnerGoal(this, 1.1, 8.0F, 3.0F) {
			// one that calls a Cube Cache home stays home
			@Override
			public boolean canUse() {
				return Tumbler.this.cache == null && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return Tumbler.this.cache == null && super.canContinueToUse();
			}
		});
		this.goalSelector.addGoal(7, new WaterAvoidingRandomStrollGoal(this, 0.8));
		this.goalSelector.addGoal(8, new LookAtPlayerGoal(this, Player.class, 6.0F));
		this.goalSelector.addGoal(9, new RandomLookAroundGoal(this));
	}

	@Override
	public boolean isFood(final ItemStack stack) {
		return stack.is(NanoItems.SEED_NANITES);
	}

	@Override
	public @Nullable AgeableMob getBreedOffspring(final ServerLevel level, final AgeableMob partner) {
		final Tumbler baby = NestMobs.TUMBLER.create(level, EntitySpawnReason.BREEDING);
		if (baby != null && this.getOwnerReference() != null) {
			baby.setOwnerReference(this.getOwnerReference());
			baby.setTame(true, true);
		}
		return baby;
	}

	@Override
	public InteractionResult mobInteract(final Player player, final InteractionHand hand) {
		final ItemStack held = player.getItemInHand(hand);
		if (!this.isTame()) {
			if (held.is(Items.IRON_NUGGET)) {
				held.consume(1, player);
				if (this.level() instanceof ServerLevel) {
					if (this.random.nextInt(3) == 0) {
						this.tame(player);
						this.clearHome();
						this.navigation.stop();
						this.level().broadcastEntityEvent(this, (byte) 7);
					} else {
						this.level().broadcastEntityEvent(this, (byte) 6);
					}
				}
				return InteractionResult.SUCCESS;
			}
			return super.mobInteract(player, hand);
		}
		if (!this.isOwnedBy(player)) {
			return super.mobInteract(player, hand);
		}
		if (this.isFood(held)) {
			return super.mobInteract(player, hand);
		}
		if (held.isEmpty() && player.isSecondaryUseActive()) {
			// what it's carrying, to you
			if (this.level() instanceof ServerLevel) {
				for (ItemStack stack : this.inventory.removeAllItems()) {
					if (!player.getInventory().add(stack)) {
						player.spawnAtLocation((ServerLevel) this.level(), stack);
					}
				}
				this.updateShown();
				this.playSound(NanoSounds.TUMBLER_CLACK, 0.8F, 1.4F);
			}
			return InteractionResult.SUCCESS;
		}
		if (held.isEmpty()) {
			this.setOrderedToSit(!this.isOrderedToSit());
			this.jumping = false;
			this.navigation.stop();
			this.setTarget(null);
			return InteractionResult.SUCCESS;
		}
		return super.mobInteract(player, hand);
	}

	// ---------------------------------------------------------------- gathering

	@Override
	public SimpleContainer getInventory() {
		return this.inventory;
	}

	@Override
	public boolean canPickUpLoot() {
		return this.isTame() && !this.isOrderedToSit();
	}

	@Override
	public boolean wantsToPickUp(final ServerLevel level, final ItemStack stack) {
		if (!this.canPickUpLoot() || !this.inventory.canAddItem(stack)) {
			return false;
		}
		final LivingEntity owner = this.getOwner();
		return !(owner instanceof ServerPlayer player) || !PickupFilter.of(player).leaves(stack.getItem());
	}

	/** Lying loose, or thrown down by its own owner: not something of anyone else's. */
	private boolean free(final ItemEntity item) {
		return this.getOwnerReference() != null && Belongings.freeOrThrownBy(item, this.getOwnerReference().getUUID());
	}

	@Override
	protected void pickUpItem(final ServerLevel level, final ItemEntity entity) {
		if (!this.free(entity)) {
			return;
		}
		if (!this.carrying()) {
			this.carriedFor = 0;
		}
		InventoryCarrier.pickUpItem(level, this, this, entity);
		this.updateShown();
	}

	// ---------------------------------------------------------------- a home: the Cube Cache

	/** Takes the Cube Cache here as its home: stands up, stays near it, and brings what it gathers there. */
	public void callHome(final BlockPos pos) {
		this.cache = pos.immutable();
		this.setHomeTo(this.cache, (int) HOME_RANGE);
		this.setOrderedToSit(false);
		this.setInSittingPose(false);
		this.navigation.stop();
	}

	/** The Cube Cache it calls home, if it has one. */
	public @Nullable BlockPos cache() {
		return this.cache;
	}

	/** No home any more (its cache is gone): back to following its owner. */
	public void forgetHome() {
		this.cache = null;
		this.clearHome();
	}

	private boolean carrying() {
		return !this.inventory.isEmpty();
	}

	private boolean full() {
		for (int i = 0; i < this.inventory.getContainerSize(); i++) {
			if (this.inventory.getItem(i).isEmpty()) {
				return false;
			}
		}
		return true;
	}

	/** Puts what it carries into its cache: true if anything went in. */
	private boolean deliver(final ServerLevel level) {
		if (this.cache == null || !(level.getBlockEntity(this.cache) instanceof CubeCacheBlockEntity box)) {
			return false;
		}
		boolean moved = false;
		for (int i = 0; i < this.inventory.getContainerSize(); i++) {
			final ItemStack stack = this.inventory.getItem(i);
			if (stack.isEmpty()) {
				continue;
			}
			final ItemStack left = net.minecraft.world.level.block.entity.HopperBlockEntity.addItem(this.inventory, box, stack.copy(), null);
			if (left.getCount() != stack.getCount()) {
				moved = true;
			}
			this.inventory.setItem(i, left);
		}
		if (moved) {
			box.setChanged();
			this.updateShown();
			this.carriedFor = 0;
			this.playSound(NanoSounds.TUMBLER_CLACK, 0.8F, 1.5F);
		}
		return moved;
	}

	@Override
	protected void dropEquipment(final ServerLevel level) {
		super.dropEquipment(level);
		for (ItemStack stack : this.inventory.removeAllItems()) {
			this.spawnAtLocation(level, stack);
		}
	}

	@Override
	protected void addAdditionalSaveData(final ValueOutput output) {
		super.addAdditionalSaveData(output);
		this.writeInventoryToTag(output);
		if (this.cache != null) {
			output.store("CubeCache", BlockPos.CODEC, this.cache);
		}
	}

	@Override
	protected void readAdditionalSaveData(final ValueInput input) {
		super.readAdditionalSaveData(input);
		this.readInventoryFromTag(input);
		this.updateShown();
		input.read("CubeCache", BlockPos.CODEC).ifPresent(pos -> {
			this.cache = pos;
			this.setHomeTo(pos, (int) HOME_RANGE);
		});
	}

	/** Goes to whatever's lying near that it would gather (not far from its owner), and takes it in. */
	private static final class GatherGoal extends Goal {
		private final Tumbler tumbler;
		private @Nullable ItemEntity target;
		/**
		 * Looks about every half second, and paths again as often (counted, not from its tick count: a mob checks its goals on
		 * every other tick only, which tick by its id, so a tick-count test could fall on ticks it never checks).
		 */
		private int wait;
		private int repath;

		GatherGoal(final Tumbler tumbler) {
			this.tumbler = tumbler;
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		private @Nullable ItemEntity find() {
			if (!(this.tumbler.level() instanceof ServerLevel level) || !this.tumbler.canPickUpLoot()) {
				return null;
			}
			final net.minecraft.world.phys.AABB around;
			if (this.tumbler.cache != null) {
				// at home: what's lying round its Cube Cache, wherever its owner is
				around = new net.minecraft.world.phys.AABB(this.tumbler.cache).inflate(HOME_RANGE, 6.0, HOME_RANGE);
			} else {
				final LivingEntity owner = this.tumbler.getOwner();
				if (owner == null || owner.distanceToSqr(this.tumbler) > LEASH * LEASH) {
					return null;
				}
				around = this.tumbler.getBoundingBox().inflate(GATHER_RANGE, 4.0, GATHER_RANGE);
			}
			final List<ItemEntity> items = level.getEntitiesOfClass(ItemEntity.class, around,
				item -> item.isAlive() && !item.hasPickUpDelay() && this.tumbler.wantsToPickUp(level, item.getItem()) && this.tumbler.free(item));
			ItemEntity best = null;
			double nearest = Double.MAX_VALUE;
			for (ItemEntity item : items) {
				final double d = item.distanceToSqr(this.tumbler);
				if (d < nearest) {
					nearest = d;
					best = item;
				}
			}
			return best;
		}

		@Override
		public boolean canUse() {
			if (this.wait > 0) {
				this.wait--;
				return false;
			}
			this.wait = 4;
			this.target = this.find();
			return this.target != null;
		}

		@Override
		public boolean canContinueToUse() {
			return this.target != null && this.target.isAlive() && this.tumbler.canPickUpLoot() && this.target.distanceToSqr(this.tumbler) < 20.0 * 20.0;
		}

		@Override
		public void start() {
			this.repath = 0;
			if (this.target != null) {
				this.tumbler.getNavigation().moveTo(this.target, 1.15);
			}
		}

		@Override
		public void tick() {
			if (this.target == null) {
				return;
			}
			if (this.tumbler.distanceToSqr(this.target) < 2.0 && this.tumbler.level() instanceof ServerLevel level) {
				this.tumbler.pickUpItem(level, this.target);
				this.target = null;
				return;
			}
			if (++this.repath >= 5) {
				this.repath = 0;
				this.tumbler.getNavigation().moveTo(this.target, 1.15);
			}
		}

		@Override
		public void stop() {
			this.target = null;
			this.tumbler.getNavigation().stop();
		}
	}

	/**
	 * Takes what it carries home to its Cube Cache: when its frame is full, when there's nothing more to gather
	 * near the cache, or after a minute of carrying. With the cache full it waits beside it, trying again now and then.
	 */
	private static final class DeliverGoal extends Goal {
		private final Tumbler tumbler;
		private final GatherGoal looks;
		private int wait;
		private int repath;
		private int retry;

		DeliverGoal(final Tumbler tumbler) {
			this.tumbler = tumbler;
			this.looks = new GatherGoal(tumbler);
			this.setFlags(EnumSet.of(Goal.Flag.MOVE));
		}

		private boolean ready() {
			return this.tumbler.cache != null && this.tumbler.carrying() && !this.tumbler.isOrderedToSit();
		}

		@Override
		public boolean canUse() {
			if (this.wait > 0) {
				this.wait--;
				return false;
			}
			this.wait = 10;
			return this.ready() && (this.tumbler.full() || this.tumbler.carriedFor >= CARRY_LIMIT || this.looks.find() == null);
		}

		@Override
		public boolean canContinueToUse() {
			return this.ready();
		}

		@Override
		public void start() {
			this.repath = 0;
			this.go();
		}

		private void go() {
			final BlockPos at = this.tumbler.cache;
			if (at != null) {
				this.tumbler.getNavigation().moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 1.15);
			}
		}

		@Override
		public void tick() {
			final BlockPos at = this.tumbler.cache;
			if (at == null || !(this.tumbler.level() instanceof ServerLevel level)) {
				return;
			}
			final double dx = at.getX() + 0.5 - this.tumbler.getX();
			final double dz = at.getZ() + 0.5 - this.tumbler.getZ();
			if (dx * dx + dz * dz < 2.5 * 2.5 && Math.abs(at.getY() - this.tumbler.getY()) < 2.5) {
				if (this.retry > 0) {
					this.retry--;
				} else if (!this.tumbler.deliver(level)) {
					// the cache is full: wait here, trying again every 2 seconds
					this.tumbler.getNavigation().stop();
					this.retry = 40;
				}
				return;
			}
			if (++this.repath >= 10) {
				this.repath = 0;
				this.go();
			}
		}

		@Override
		public void stop() {
			this.tumbler.getNavigation().stop();
		}
	}

	// ---------------------------------------------------------------- the rest

	@Override
	public void tick() {
		super.tick();
		if (!this.level().isClientSide()) {
			if (this.carrying()) {
				this.carriedFor++;
			}
			// its cache broken: no home any more
			if (this.cache != null && this.tickCount % 100 == 0 && this.level().isLoaded(this.cache)
				&& !(this.level().getBlockState(this.cache).getBlock() instanceof CubeCacheBlock)) {
				this.forgetHome();
			}
		}
		this.rolledBefore = this.rolled;
		final double dx = this.getX() - this.xo;
		final double dz = this.getZ() - this.zo;
		this.rolled += (float) Math.sqrt(dx * dx + dz * dz);
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return NanoSounds.TUMBLER_CLACK;
	}

	@Override
	protected SoundEvent getHurtSound(final DamageSource source) {
		return NanoSounds.TUMBLER_HURT;
	}

	@Override
	protected SoundEvent getDeathSound() {
		return NanoSounds.TUMBLER_DEATH;
	}

	@Override
	protected void playStepSound(final BlockPos pos, final BlockState state) {
		this.playSound(NanoSounds.TUMBLER_CLACK, 0.25F, 1.0F + this.random.nextFloat() * 0.3F);
	}

	@Override
	protected float getSoundVolume() {
		return 0.5F;
	}
}
