package com.jaymospowers.power.zfighter.farshore.wakes;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.util.GeckoLibUtil;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Shakes;
import java.util.function.Consumer;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Longbone's eye. Shut, it's a hump in the hillside behind the dig that rises and settles. It's part of a world, so it's never saved, never
 * moves and can't be hurt; {@link LongboneDig} puts it there and says when it wakes. What it does on the server is only whether it's open
 * and where it looks, so everyone sees the same; the lids, the ball and the breath are moved on the client. Shape and skin:
 * {@code tools/gen_longbone_eye.py}.
 */
public final class LongboneEye extends PathfinderMob implements GeoEntity {
	private static final EntityDataAccessor<Boolean> OPEN = SynchedEntityData.defineId(LongboneEye.class, EntityDataSerializers.BOOLEAN);
	private static final EntityDataAccessor<Float> YAW = SynchedEntityData.defineId(LongboneEye.class, EntityDataSerializers.FLOAT);
	private static final EntityDataAccessor<Float> PITCH = SynchedEntityData.defineId(LongboneEye.class, EntityDataSerializers.FLOAT);
	/** How long one breath takes (ticks). */
	public static final int BREATH = 160;
	/** From the click: how long till the lids start up, till it has found somebody to look at, and till it's done looking (ticks). */
	static final int OPENS = 35, FINDS = 250, WATCHES = 1400;
	/** How long the lids take to come up and to go down (ticks). */
	private static final float UP = 70.0F, DOWN = 22.0F;
	/** How far round it can look, up and down (degrees), and how fast (degrees a tick). */
	private static final float ASIDE = 30.0F, HIGH = -14.0F, LOW = 24.0F, FAST = 1.6F;
	/** Once it has been woken it opens for somebody this near (blocks); how far off it looks at people; how long a blow keeps it shut (ticks). */
	private static final double OPENS_FOR = 30.0, SEES = 72.0;
	private static final int SORE = 600;
	private static final byte RIPPLES = 72;

	public static EntityType<LongboneEye> TYPE;
	/** What the client does on its screen as the ground gives. */
	public static Consumer<LongboneEye> ripples = eye -> {
	};

	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);
	/** How far it is into waking (ticks), or -1; when in that the ground gives; whether a scene does the shaking; how long it's sore. */
	private int step = -1, clicks, sore;
	private boolean staged;
	private @Nullable ServerPlayer first;
	/** (the client's) how far up the lids are, 0 to 1, and where it looks, now and a tick ago. */
	private float lids, lidsO, yaw, yawO, pitch, pitchO;

	public LongboneEye(EntityType<? extends LongboneEye> type, Level level) {
		super(type, level);
		this.setNoGravity(true);
		this.noPhysics = true;
		this.setPermanentlyInvulnerable(true);
	}

	static void init() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("longbone_eye"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<LongboneEye>of(LongboneEye::new, MobCategory.MISC).sized(9.0F, 8.4F).eyeHeight(3.75F)
			.clientTrackingRange(12).noLootTable().noSave().build(key));
		FabricDefaultAttributeRegistry.register(TYPE, PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 1000.0).add(Attributes.KNOCKBACK_RESISTANCE, 1.0)
			.add(Attributes.MOVEMENT_SPEED, 0.0));
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		super.defineSynchedData(builder);
		builder.define(OPEN, false);
		builder.define(YAW, 0.0F);
		builder.define(PITCH, 0.0F);
	}

	public boolean open() {
		return this.entityData.get(OPEN);
	}

	boolean waking() {
		return this.step >= 0;
	}

	/** It wakes: the ground gives {@code wait} ticks from now, and the rest follows. {@code first} is who it finds; {@code staged} if a scene shakes the camera. */
	void wakes(int wait, @Nullable ServerPlayer first, boolean staged) {
		this.step = 0;
		this.clicks = Math.max(1, wait);
		this.sore = 0;
		this.first = first;
		this.staged = staged;
		this.entityData.set(OPEN, false);
	}

	/** Shut, and nothing the matter. */
	void sleeps() {
		this.step = -1;
		this.first = null;
		this.entityData.set(OPEN, false);
	}

	@Override
	public void tick() {
		super.tick();
		this.setDeltaMovement(Vec3.ZERO);
		if (this.level() instanceof ServerLevel level) {
			this.minds(level);
			return;
		}
		this.lidsO = this.lids;
		this.lids = Mth.clamp(this.lids + (this.open() ? 1.0F / UP : -1.0F / DOWN), 0.0F, 1.0F);
		this.yawO = this.yaw;
		this.pitchO = this.pitch;
		this.yaw += (this.entityData.get(YAW) - this.yaw) * 0.35F;
		this.pitch += (this.entityData.get(PITCH) - this.pitch) * 0.35F;
	}

	private void minds(ServerLevel level) {
		if (level.getGameTime() % BREATH == 0L) {
			this.sounds(LongboneSounds.BREATH, 2.2F, this.open() ? 0.8F : 0.62F);
		}
		if (this.sore > 0) {
			this.sore--;
		}
		if (this.step >= 0) {
			this.step++;
			int since = this.step - this.clicks;
			if (since == 0) {
				this.gives(level);
			} else if (since == 9) {
				this.sounds(LongboneSounds.THUMP, 5.0F, 0.5F);
			} else if (since == OPENS) {
				this.entityData.set(OPEN, true);
				this.sounds(LongboneSounds.WAKE, 4.0F, 0.6F);
			} else if (since == FINDS) {
				this.sounds(LongboneSounds.LOOK, 3.0F, 0.6F);
			} else if (since >= WATCHES) {
				this.step = -1;
				this.first = null;
			}
		} else if (level.getGameTime() % 10L == 0L) {
			boolean opens = this.sore <= 0 && LongboneDig.woken(level.getServer()) && level.hasNearbyAlivePlayer(this.getX(), this.getY(), this.getZ(), OPENS_FOR)
				// (asleep, it only wakes for somebody it knows)
				&& (!LongboneTurn.turned(level.getServer()) || level.players().stream().anyMatch(p -> p.isAlive() && !p.isSpectator() && p.distanceTo(this) < OPENS_FOR && LongboneBook.knows(p)));
			if (opens != this.open()) {
				this.entityData.set(OPEN, opens);
				this.sounds(opens ? LongboneSounds.CREAK : LongboneSounds.RUBBLE, 2.0F, 0.6F);
			}
		}
		if (this.open()) {
			this.looks(level);
		}
	}

	/** The click: one knock through all of it, and the ground drops as far as it's going to. */
	private void gives(ServerLevel level) {
		level.broadcastEntityEvent(this, RIPPLES);
		this.sounds(LongboneSounds.CLICK, 6.0F, 0.5F);
		this.sounds(LongboneSounds.RUBBLE, 4.0F, 0.6F);
		if (!this.staged) {
			Shakes.around(level, this.position(), 96.0, 2.4F);
		}
	}

	/** Where it looks: about it, slowly, as it wakes; then at whoever's nearest. */
	private void looks(ServerLevel level) {
		float yaw, pitch;
		int since = this.step - this.clicks;
		ServerPlayer found = this.first != null && this.first.isAlive() && !this.first.isRemoved() && this.first.level() == level && this.step >= 0 && since < FINDS + 160 ? this.first : null;
		Player near = found != null ? found : level.getNearestPlayer(this, SEES);
		if (this.step >= 0 && since < FINDS || near == null) {
			yaw = Mth.sin(level.getGameTime() / 46.0F) * 22.0F;
			pitch = 4.0F + Mth.sin(level.getGameTime() / 31.0F) * 5.0F;
		} else {
			Vec3 to = near.getEyePosition().subtract(this.getEyePosition());
			yaw = Mth.wrapDegrees((float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F - this.getYRot());
			pitch = (float) -(Mth.atan2(to.y, to.horizontalDistance()) * Mth.RAD_TO_DEG);
		}
		this.entityData.set(YAW, Mth.approach(this.entityData.get(YAW), Mth.clamp(yaw, -ASIDE, ASIDE), FAST));
		this.entityData.set(PITCH, Mth.approach(this.entityData.get(PITCH), Mth.clamp(pitch, HIGH, LOW), FAST));
	}

	private void sounds(SoundEvent sound, float loud, float deep) {
		this.level().playSound(null, this.getX(), this.getY() + 3.0, this.getZ(), sound, SoundSource.AMBIENT, loud, deep + this.random.nextFloat() * 0.05F);
	}

	@Override
	public void handleEntityEvent(byte event) {
		if (event == RIPPLES) {
			ripples.accept(this);
		} else {
			super.handleEntityEvent(event);
		}
	}

	/** (the client's) How far up the lids are, 0 to 1: slow to start and slow to finish, and down for a moment now and then. */
	public float lids(float part) {
		float t = Mth.lerp(part, this.lidsO, this.lids), up = t * t * (3.0F - 2.0F * t);
		float blink = (this.level().getGameTime() % 230L) + part;
		return t < 1.0F || blink >= 14.0F ? up : up * (0.08F + 0.92F * Math.abs(blink / 7.0F - 1.0F));
	}

	/** (the client's) How far round from straight ahead it looks, and how far down (degrees). */
	public float aside(float part) {
		return Mth.lerp(part, this.yawO, this.yaw);
	}

	public float down(float part) {
		return Mth.lerp(part, this.pitchO, this.pitch);
	}

	/** (the client's) Where it is in its breath, -1 out to 1 in. */
	public float breath(float part) {
		return -Mth.cos(((this.level().getGameTime() % BREATH) + part) / BREATH * Mth.TWO_PI);
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
		if (source.getEntity() instanceof ServerPlayer && this.step < 0 && this.sore <= 0 && this.open()) {
			// (it doesn't hit back. It shuts, and it's a while before it looks at anybody again)
			this.sore = SORE;
			this.entityData.set(OPEN, false);
			this.sounds(LongboneSounds.LOOK, 3.0F, 0.45F);
			Shakes.around(level, this.position(), 48.0, 1.2F);
		}
		return false;
	}

	@Override
	protected void registerGoals() {
	}

	@Override
	public boolean isPushable() {
		return false;
	}

	@Override
	protected void doPush(Entity other) {
	}

	/** (as solid as the hill it's in) */
	@Override
	public boolean canBeCollidedWith(@Nullable Entity other) {
		return true;
	}

	@Override
	public boolean isInWall() {
		return false;
	}

	@Override
	public boolean removeWhenFarAway(double distance) {
		return false;
	}

	@Override
	protected @Nullable SoundEvent getAmbientSound() {
		return null;
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
