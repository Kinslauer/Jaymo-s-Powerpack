package com.jaymospowers.power.zfighter.farshore.life;

import com.jaymospowers.power.zfighter.farshore.ShoreLand;
import com.jaymospowers.power.zfighter.farshore.ShoreWeather;
import com.jaymospowers.power.zfighter.farshore.ShoreWorld;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.PanicGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.TemptGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** The beasts of the Far Shore that leave you be, on foot: the ones you can ride, shear, milk, follow, rob, or had better get away from. */
public abstract class ShoreGrazer extends ShoreBeast {
	private final ShoreKind kind;

	protected ShoreGrazer(ShoreKind kind, EntityType<? extends ShoreBeast> type, Level level) {
		super(type, level);
		this.kind = kind;
	}

	@Override
	public final ShoreKind kind() {
		return this.kind == null ? ShoreKind.HIDEWALKER : this.kind;
	}

	/** Whether it stands up for itself when it's hurt, or runs. */
	protected abstract boolean stands();

	protected boolean likes(ItemStack food) {
		return false;
	}

	@Override
	protected void registerGoals() {
		this.goalSelector.addGoal(0, new FloatGoal(this));
		if (this.stands()) {
			this.goalSelector.addGoal(2, new MeleeAttackGoal(this, 1.3, true));
			this.targetSelector.addGoal(1, new HurtByTargetGoal(this).setAlertOthers());
		} else {
			this.goalSelector.addGoal(1, new PanicGoal(this, 1.5));
		}
		this.goalSelector.addGoal(4, new TemptGoal(this, 1.1, this::likes, false));
		this.goalSelector.addGoal(6, new WaterAvoidingRandomStrollGoal(this, 0.7));
		this.goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 8.0F));
		this.goalSelector.addGoal(8, new RandomLookAroundGoal(this));
	}

	@Override
	public void aiStep() {
		super.aiStep();
		if (this.level() instanceof ServerLevel level && this.isAlive()) {
			this.lives(level);
		}
	}

	protected void lives(ServerLevel level) {
	}

	// ================================================================ Halfday

	/** Long in the leg, and never still: they walk the strip of evening. Win one over with food, and it carries you. */
	public static final class Duskstrider extends ShoreGrazer {
		private static final EntityDataAccessor<Boolean> TAME = SynchedEntityData.defineId(Duskstrider.class, EntityDataSerializers.BOOLEAN);
		private static final float RIDES = 0.42F;

		public Duskstrider(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.DUSKSTRIDER, type, level);
		}

		@Override
		protected void defineSynchedData(SynchedEntityData.Builder builder) {
			super.defineSynchedData(builder);
			builder.define(TAME, false);
		}

		public boolean tame() {
			return this.entityData.get(TAME);
		}

		@Override
		protected boolean stands() {
			return false;
		}

		@Override
		protected boolean likes(ItemStack food) {
			return food.is(Items.WHEAT) || food.is(Items.APPLE) || food.is(Items.SUGAR) || food.is(Items.CARROT);
		}

		@Override
		protected InteractionResult mobInteract(Player player, InteractionHand hand) {
			ItemStack held = player.getItemInHand(hand);
			if (this.likes(held) && (!this.tame() || this.getHealth() < this.getMaxHealth())) {
				if (this.level() instanceof ServerLevel level) {
					held.consume(1, player);
					this.heal(6.0F);
					level.playSound(null, this.blockPosition(), SoundEvents.CAMEL_EAT, SoundSource.NEUTRAL, 1.0F, 1.0F);
					if (!this.tame() && this.random.nextInt(4) == 0) {
						this.entityData.set(TAME, true);
						this.keep();
						level.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 2.4, this.getZ(), 8, 0.6, 0.5, 0.6, 0.0);
						player.sendOverlayMessage(Component.translatable("message.jaymospowers.duskstrider.tame").withStyle(ChatFormatting.GOLD));
					}
				}
				return InteractionResult.SUCCESS;
			}
			if (this.tame() && !this.isVehicle() && !player.isSecondaryUseActive()) {
				if (!this.level().isClientSide()) {
					player.startRiding(this);
				}
				return InteractionResult.SUCCESS;
			}
			return super.mobInteract(player, hand);
		}

		@Override
		public @Nullable LivingEntity getControllingPassenger() {
			return this.tame() && this.getFirstPassenger() instanceof Player rider ? rider : null;
		}

		@Override
		protected Vec3 getRiddenInput(Player rider, Vec3 input) {
			return new Vec3(rider.xxa * 0.5, 0.0, rider.zza < 0.0F ? rider.zza * 0.3 : rider.zza);
		}

		@Override
		protected float getRiddenSpeed(Player rider) {
			// (faster still over the ground it walks at home)
			return RIDES * (rider.isSprinting() ? 1.35F : 1.0F);
		}

		@Override
		protected void tickRidden(Player rider, Vec3 input) {
			super.tickRidden(rider, input);
			this.setRot(rider.getYRot(), rider.getXRot() * 0.5F);
			this.yRotO = this.yBodyRot = this.yHeadRot = this.getYRot();
		}

		@Override
		protected void addAdditionalSaveData(ValueOutput output) {
			super.addAdditionalSaveData(output);
			output.putBoolean("tame", this.tame());
		}

		@Override
		protected void readAdditionalSaveData(ValueInput input) {
			super.readAdditionalSaveData(input);
			this.entityData.set(TAME, input.getBooleanOr("tame", false));
		}
	}

	// ================================================================ Twain

	/** A goat that leaps from one land to the other. It only ever goes from a well, so follow one if you're looking for a safe place to jump. */
	public static final class Twinhorn extends ShoreGrazer {
		private static final int EVERY = 900, REACH = 48, CROUCH = 14;
		private int waits = 200 + this.random.nextInt(EVERY), leaps;
		private double @Nullable [] well;

		public Twinhorn(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.TWINHORN, type, level);
		}

		@Override
		protected boolean stands() {
			return true;
		}

		@Override
		protected boolean likes(ItemStack food) {
			return food.is(Items.WHEAT);
		}

		@Override
		protected void lives(ServerLevel level) {
			if (ShoreWorld.of(level) != ShoreWorld.TWAIN || this.getTarget() != null) {
				return;
			}
			boolean other = this.getZ() > ShoreWorld.OTHER / 2.0;
			if (this.leaps > 0) {
				this.leaps++;
				if (this.leaps > CROUCH) {
					this.setDeltaMovement(0.0, 0.95, 0.0);
					this.resetFallDistance();
				} else {
					this.getNavigation().stop();
				}
				if (this.getY() > ShoreWorld.MIDDLE - 4) {
					// over, and out of sight on the other side; one like it comes down there if anyone's there to see
					Vec3 there = new Vec3(this.getX(), ShoreWorld.MIDDLE - 6.0, other ? this.getZ() - ShoreWorld.OTHER : this.getZ() + ShoreWorld.OTHER);
					this.special(false);
					this.leaps = 0;
					this.waits = EVERY;
					if (level.isLoaded(BlockPos.containing(there))) {
						this.teleportTo(there.x, there.y, there.z);
						this.setDeltaMovement(Vec3.ZERO);
					} else if (!this.kept() && !this.hasCustomName()) {
						this.discard();
					}
				} else if (this.leaps > 200) {
					this.leaps = 0;
					this.special(false);
				}
				return;
			}
			if (this.waits > 0) {
				this.waits--;
				return;
			}
			if (this.well == null) {
				this.well = nearestWell(level, this.getX(), other ? this.getZ() - ShoreWorld.OTHER : this.getZ(), other ? 1 : 0);
				if (this.well == null) {
					this.waits = EVERY / 3;
					return;
				}
			}
			double wx = this.well[0], wz = this.well[1] + (other ? ShoreWorld.OTHER : 0);
			if (Math.hypot(this.getX() - wx, this.getZ() - wz) < 2.0 && this.onGround()) {
				this.leaps = 1;
				this.special(true);
				this.well = null;
				level.playSound(null, this.blockPosition(), SoundEvents.GOAT_PREPARE_RAM, SoundSource.NEUTRAL, 1.4F, 0.9F);
			} else if (this.tickCount % 20 == 0) {
				this.getNavigation().moveTo(wx, this.getY(), wz, 1.2);
				if (this.random.nextInt(40) == 0) {
					this.well = null;
					this.waits = EVERY / 2;
				}
			}
		}

		/** The middle of the nearest well to a place on one of the lands, or null with none near. */
		private static double @Nullable [] nearestWell(ServerLevel level, double x, double lz, int which) {
			ShoreLand land = ShoreLand.of(ShoreWorld.TWAIN, level.getSeed());
			double[] best = null;
			double least = REACH;
			for (int i = -1; i <= 1; i++) {
				for (int j = -1; j <= 1; j++) {
					double[] at = land.wellAt(which, (int) x + i * 150, (int) lz + j * 150);
					double off = at == null ? Double.MAX_VALUE : Math.hypot(at[0] - x, at[1] - lz);
					if (off < least) {
						best = at;
						least = off;
					}
				}
			}
			return best;
		}
	}

	// ================================================================ Cullet

	/** Tall and still, and it sings. The storm comes to whoever's nearest. */
	public static final class Chimer extends ShoreGrazer {
		private static final int EVERY = 320, SINGS = 80;
		private static final double HEARD = 22.0;
		private int song = -100;

		public Chimer(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.CHIMER, type, level);
		}

		@Override
		protected boolean stands() {
			return false;
		}

		@Override
		protected void lives(ServerLevel level) {
			this.song++;
			if (this.song < 0) {
				return;
			}
			Player near = this.song == 0 || this.special() ? this.nearest(HEARD) : null;
			if (this.song == 0) {
				if (near == null) {
					this.song = -40;
					return;
				}
				this.special(true);
			}
			this.getNavigation().stop();
			if (this.song % 6 == 0) {
				level.playSound(null, this.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 2.4F, 0.5F + (this.song * 7 % 30) / 30.0F);
				level.sendParticles(ParticleTypes.NOTE, this.getX(), this.getY() + 3.2, this.getZ(), 2, 0.5, 0.2, 0.5, 1.0);
			}
			if (this.song == SINGS / 2 && near != null) {
				ShoreWeather.comes(level, near.blockPosition());
			}
			if (this.song >= SINGS) {
				this.special(false);
				this.song = -EVERY;
				if (near != null) {
					ShoreWeather.comes(level, near.blockPosition());
				}
			}
		}
	}

	// ================================================================ Longbone

	/** Shaggy and slow. It feeds you, clothes you and warms you, if you're polite. */
	public static final class Hidewalker extends ShoreGrazer {
		private static final int GROWS = 6000;
		private int bare;

		public Hidewalker(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.HIDEWALKER, type, level);
		}

		@Override
		protected boolean stands() {
			return true;
		}

		@Override
		protected boolean likes(ItemStack food) {
			return food.is(Items.WHEAT) || food.is(Items.NETHER_WART);
		}

		@Override
		protected InteractionResult mobInteract(Player player, InteractionHand hand) {
			ItemStack held = player.getItemInHand(hand);
			if (this.getTarget() == null && held.is(Items.BUCKET)) {
				player.playSound(SoundEvents.COW_MILK, 1.0F, 0.7F);
				player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, new ItemStack(Items.MILK_BUCKET)));
				return InteractionResult.SUCCESS;
			}
			if (this.getTarget() == null && held.is(Items.SHEARS)) {
				if (this.level() instanceof ServerLevel level) {
					if (this.bare > 0) {
						player.sendOverlayMessage(Component.translatable("message.jaymospowers.hidewalker.bare").withStyle(ChatFormatting.GRAY));
						return InteractionResult.SUCCESS;
					}
					this.bare = GROWS;
					level.playSound(null, this.blockPosition(), SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 1.0F, 0.8F);
					this.spawnAtLocation(level, new ItemStack(Items.WOOL.pick(net.minecraft.world.item.DyeColor.BROWN), 3 + this.random.nextInt(4)));
					if (player instanceof net.minecraft.server.level.ServerPlayer holder) {
						held.hurtAndBreak(1, holder, hand);
					}
				}
				return InteractionResult.SUCCESS;
			}
			return super.mobInteract(player, hand);
		}

		@Override
		protected void lives(ServerLevel level) {
			if (this.bare > 0) {
				this.bare--;
			}
		}

		@Override
		protected void addAdditionalSaveData(ValueOutput output) {
			super.addAdditionalSaveData(output);
			output.putInt("bare", this.bare);
		}

		@Override
		protected void readAdditionalSaveData(ValueInput input) {
			super.readAdditionalSaveData(input);
			this.bare = input.getIntOr("bare", 0);
		}
	}

	// ================================================================ the Works

	/** It carries things from one belt to another, and takes no notice of you at all, until you take something. */
	public static final class Porter extends ShoreGrazer {
		private boolean robbed;

		public Porter(EntityType<? extends ShoreBeast> type, Level level) {
			super(ShoreKind.PORTER, type, level);
		}

		@Override
		protected boolean stands() {
			return true;
		}

		@Override
		protected InteractionResult mobInteract(Player player, InteractionHand hand) {
			if (this.robbed || hand != InteractionHand.MAIN_HAND) {
				return InteractionResult.PASS;
			}
			if (this.level() instanceof ServerLevel level) {
				this.robbed = true;
				ItemStack crate = switch (this.random.nextInt(6)) {
					case 0 -> new ItemStack(Items.IRON_INGOT, 4 + this.random.nextInt(9));
					case 1 -> new ItemStack(Items.COPPER_INGOT, 8 + this.random.nextInt(17));
					case 2 -> new ItemStack(Items.REDSTONE, 6 + this.random.nextInt(13));
					case 3 -> new ItemStack(Items.GOLD_INGOT, 3 + this.random.nextInt(6));
					case 4 -> new ItemStack(Items.COAL, 10 + this.random.nextInt(23));
					default -> new ItemStack(Items.PISTON, 2 + this.random.nextInt(4));
				};
				if (!player.getInventory().add(crate)) {
					player.drop(crate, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
				level.playSound(null, this.blockPosition(), SoundEvents.BARREL_OPEN, SoundSource.NEUTRAL, 1.0F, 0.8F);
				level.playSound(null, this.blockPosition(), SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 2.0F, 1.6F);
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.porter.robbed").withStyle(ChatFormatting.RED));
				if (fair(player)) {
					this.setTarget(player);
					for (ShoreBeast other : level.getEntitiesOfClass(ShoreBeast.class, this.getBoundingBox().inflate(24.0), b -> b != this && b.kind().world == ShoreWorld.WORKS)) {
						if (!(other instanceof Porter)) {
							other.setTarget(player);
						}
					}
				}
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		protected void addAdditionalSaveData(ValueOutput output) {
			super.addAdditionalSaveData(output);
			output.putBoolean("robbed", this.robbed);
		}

		@Override
		protected void readAdditionalSaveData(ValueInput input) {
			super.readAdditionalSaveData(input);
			this.robbed = input.getBooleanOr("robbed", false);
		}
	}
}
