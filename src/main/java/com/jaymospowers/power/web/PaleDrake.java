package com.jaymospowers.power.web;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The pale drake inside the black ({@link InsideBlack}): a drake of the Reef's with the black gone out of it, chained down. Once its chains are
 * broken whoever it waits for can climb on, and it takes them where it's told and comes down. It fights nobody, and nobody can hurt it.
 * It wears the Black Panther Mod's symbiote dragon (CC0 1.0), its skin paled by {@code tools/gen_reef_land.py}.
 */
public class PaleDrake extends Mob implements GeoEntity {
	// ---- tuning ----
	/** How fast it flies (blocks a tick), how high over the ground, and how fast it goes up and down. */
	private static final double SPEED = 0.95, HIGH = 20.0, CLIMB = 0.42;
	/** How near over where it's going it begins to come down (blocks), and the longest it can take (ticks). */
	private static final double OVER = 9.0;
	private static final int LONGEST = 900;

	public static final int CHAINED = 0, WAITS = 1, FLIES = 2;
	private static final EntityDataAccessor<Integer> STATE = SynchedEntityData.defineId(PaleDrake.class, EntityDataSerializers.INT);

	public static EntityType<PaleDrake> TYPE;

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	private @Nullable Vec3 to;
	private int flown;
	private boolean stale;

	public PaleDrake(EntityType<? extends PaleDrake> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.setPermanentlyInvulnerable(true);
		this.noPhysics = true;
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("pale_drake"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<PaleDrake>of(PaleDrake::new, MobCategory.MISC)
			.sized(3.0F, 2.0F).eyeHeight(1.4F).passengerAttachments(1.7F).clientTrackingRange(12).updateInterval(1).noLootTable().noSummon().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 100.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(STATE, CHAINED);
	}

	public int state() {
		return this.entityData.get(STATE);
	}

	/** Its last chain has gone. */
	void freed() {
		if (this.state() == CHAINED) {
			this.entityData.set(STATE, WAITS);
		}
	}

	/** {@code player} climbs on, and it goes to {@code to}. */
	boolean takes(ServerPlayer player, Vec3 to) {
		if (this.state() != WAITS || !this.getPassengers().isEmpty() || !player.startRiding(this, true, true)) {
			return false;
		}
		this.to = to;
		this.flown = 0;
		this.entityData.set(STATE, FLIES);
		this.playSound(SoundEvents.ENDER_DRAGON_FLAP, 2.0F, 0.8F);
		return true;
	}

	/** (One that was saved with its land has nobody to wait for) */
	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.stale = true;
	}

	@Override
	public void aiStep() {
		if (!(this.level() instanceof ServerLevel level)) {
			super.aiStep();
			return;
		}
		if (this.stale) {
			this.discard();
			return;
		}
		if (this.state() == FLIES) {
			this.flies(level);
		} else {
			this.setDeltaMovement(Vec3.ZERO);
			if (this.state() == CHAINED && this.tickCount % 70 == 0) {
				this.playSound(SoundEvents.PHANTOM_AMBIENT, 1.6F, 0.5F);
			}
		}
	}

	private void flies(ServerLevel level) {
		Entity rider = this.getFirstPassenger();
		Vec3 to = this.to;
		double ground = InsideBlack.ground(level, this.getX(), this.getZ());
		if (!(rider instanceof ServerPlayer player) || to == null) {
			// (they've got off: it comes down and waits)
			double down = Math.max(ground, this.getY() - CLIMB * 1.5);
			this.setPos(this.getX(), down, this.getZ());
			if (down <= ground + 0.05) {
				this.entityData.set(STATE, WAITS);
			}
			return;
		}
		this.flown++;
		Vec3 way = to.subtract(this.position()).multiply(1.0, 0.0, 1.0);
		double left = way.length();
		boolean over = left < OVER;
		double speed = over ? Math.min(left, SPEED * 0.35) : Math.min(SPEED, this.flown * 0.025);
		Vec3 step = left < 1.0E-3 ? Vec3.ZERO : way.scale(speed / left);
		// (over whatever is in front of it as well as what's under it)
		double front = Math.max(ground, InsideBlack.ground(level, this.getX() + step.x * 14.0, this.getZ() + step.z * 14.0));
		double want = over ? to.y : front + HIGH;
		double rise = Mth.clamp(want - this.getY(), -CLIMB, CLIMB);
		Vec3 next = this.position().add(step.x, rise, step.z);
		this.setDeltaMovement(step.x, rise, step.z);
		this.setPos(next.x, Math.max(next.y, over ? to.y : ground), next.z);
		if (left > 0.5) {
			float yaw = (float) (Mth.atan2(way.z, way.x) * Mth.RAD_TO_DEG) - 90.0F;
			this.setYRot(Mth.rotLerp(0.15F, this.getYRot(), yaw));
			this.yBodyRot = this.getYRot();
			this.yHeadRot = this.getYRot();
		}
		player.fallDistance = 0.0;
		if (this.flown % 18 == 0) {
			this.playSound(SoundEvents.ENDER_DRAGON_FLAP, 1.4F, 1.0F);
		}
		if (this.flown % 2 == 0) {
			level.sendParticles(MagicFx.wisp(InsideBlack.PALE, 1.2F), this.getX(), this.getY() + 1.0, this.getZ(), 2, 1.2, 0.3, 1.2, 0.0);
		}
		if (over && left < 1.5 && this.getY() <= to.y + 0.4 || this.flown > LONGEST) {
			InsideBlack.home(player);
		}
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	public void travel(Vec3 input) {
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		return false;
	}

	@Override
	protected boolean canAddPassenger(Entity passenger) {
		return this.getPassengers().isEmpty() && passenger instanceof Player;
	}

	@Override
	protected boolean canRide(Entity vehicle) {
		return false;
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	public SoundSource getSoundSource() {
		return SoundSource.NEUTRAL;
	}

	// ---- GeckoLib ----------------------------------------------------------------------------------------------------

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<PaleDrake>("move", 8, test -> test.setAndContinue(switch (test.animatable().state()) {
			case CHAINED -> LIES;
			case FLIES -> FLY;
			default -> HOVER;
		})));
	}

	private static final RawAnimation LIES = RawAnimation.begin().thenLoop("animation.grendel_dragon.landed"),
		FLY = RawAnimation.begin().thenLoop("animation.grendel_dragon.fly"), HOVER = RawAnimation.begin().thenLoop("animation.grendel_dragon.hover");

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
