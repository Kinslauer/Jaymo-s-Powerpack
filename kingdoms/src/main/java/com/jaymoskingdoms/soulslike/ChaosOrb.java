package com.jaymoskingdoms.soulslike;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * A thrown Chaos Orb (Soulslike Weaponry's {@code ChaosOrbEntity}): it drifts up into the sky, spinning, and when it has
 * risen a while it breaks, and the Day Stalker and the Night Prowler come down out of it together, bound as twins.
 */
public class ChaosOrb extends Entity implements GeoEntity {
	/** How long it rises before it breaks (ticks), and how fast. */
	static final int RISE_TICKS = 100;
	static final double RISE = 0.05;

	static final RawAnimation SPIN = RawAnimation.begin().thenLoop("spin");

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public ChaosOrb(EntityType<? extends ChaosOrb> type, Level level) {
		super(type, level);
		this.noPhysics = true;
	}

	@Override
	public void tick() {
		super.tick();
		this.setPos(this.getX(), this.getY() + RISE, this.getZ());
		if (this.level().isClientSide()) {
			for (int i = 0; i < 4; i++) {
				this.level().addParticle(ParticleTypes.PORTAL, this.getX() + (this.random.nextDouble() - 0.5) * 0.6, this.getY() + this.random.nextDouble() * 0.6,
					this.getZ() + (this.random.nextDouble() - 0.5) * 0.6, (this.random.nextDouble() - 0.5) * 0.5, -this.random.nextDouble(),
					(this.random.nextDouble() - 0.5) * 0.5);
			}
			return;
		}
		if (this.tickCount >= RISE_TICKS && this.level() instanceof ServerLevel level) {
			this.open(level);
			this.discard();
		}
	}

	/** It breaks, and the twins come down out of it. */
	private void open(ServerLevel level) {
		level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.ENDER_EYE_DEATH, SoundSource.HOSTILE, 1.0F, 1.0F);
		DayStalker stalker = Souls.DAY_STALKER.create(level, EntitySpawnReason.MOB_SUMMONED);
		NightProwler prowler = Souls.NIGHT_PROWLER.create(level, EntitySpawnReason.MOB_SUMMONED);
		if (stalker == null || prowler == null) {
			return;
		}
		stalker.snapTo(this.getX(), this.getY(), this.getZ(), 0.0F, 0.0F);
		prowler.snapTo(this.getX(), this.getY(), this.getZ(), 180.0F, 0.0F);
		stalker.finalizeSpawn(level, level.getCurrentDifficultyAt(this.blockPosition()), EntitySpawnReason.MOB_SUMMONED, null);
		prowler.finalizeSpawn(level, level.getCurrentDifficultyAt(this.blockPosition()), EntitySpawnReason.MOB_SUMMONED, null);
		stalker.pair(prowler);
		prowler.pair(stalker);
		stalker.setFlying(true);
		prowler.setFlying(true);
		stalker.setDeltaMovement(new Vec3(0.2, -0.1, -0.2));
		prowler.setDeltaMovement(new Vec3(-0.2, -0.1, 0.2));
		level.addFreshEntity(stalker);
		level.addFreshEntity(prowler);
		for (ServerPlayer player : level.players()) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), Souls.HARD_BOSS_SPAWN, SoundSource.HOSTILE, 0.3F, 1.0F);
		}
	}

	@Override
	protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) {
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	public boolean isPickable() {
		return false;
	}

	@Override
	protected double getDefaultGravity() {
		return 0.0;
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<ChaosOrb>("spin", 0, test -> test.setAndContinue(SPIN)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}

	/** The orb in hand: thrown, it rises and calls the twins down. */
	static final class Thrown extends Item {
		/** Its tooltip's lines. */
		static final int LINES = 3;

		Thrown(Item.Properties properties) {
			super(properties);
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ENDER_EYE_LAUNCH, SoundSource.NEUTRAL, 0.5F, 0.4F);
			if (level instanceof ServerLevel server) {
				ChaosOrb orb = new ChaosOrb(Souls.CHAOS_ORB, server);
				Vec3 look = player.getLookAngle();
				orb.snapTo(player.getX() + look.x, player.getEyeY(), player.getZ() + look.z, 0.0F, 0.0F);
				server.addFreshEntity(orb);
				stack.consume(1, player);
			}
			return InteractionResult.SUCCESS;
		}

		@Override
		public void appendHoverText(ItemStack stack, Item.TooltipContext context, TooltipDisplay display, Consumer<Component> tooltip, TooltipFlag flag) {
			for (int i = 1; i <= LINES; i++) {
				tooltip.accept(Component.translatable("tooltip.jaymoskingdoms.chaos_orb." + i).withStyle(ChatFormatting.GRAY));
			}
		}
	}
}
