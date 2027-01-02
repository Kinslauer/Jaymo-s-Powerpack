package com.jaymospowers.core.hats;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Tripped;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A hat that's come off ({@link Hats}): it flips through the air, lighter than a severed head ({@code SeveredPart}, whose tumbling
 * this follows), bounces, rolls on its brim and settles, brim down or upside down; a hard wind sends it on. Right-click puts it on
 * ({@link HatPickup}), sneaking puts it in the bag. A person whose hat it is walks back for it once the trouble's over. It floats.
 * <p>A player's own never goes; anyone else's is gone in as long as a dropped item.
 */
public final class LooseHat extends Entity {
	// ===== the knobs ================================================================================================
	/** Blocks a tick, each tick; a hat is light and catches the air. */
	static final double GRAVITY = 0.032, AIR = 0.95, GROUND = 0.78, WATER = 0.85;
	/** How much of its speed it keeps off the ground and off a wall. */
	static final double BOUNCE = 0.42;
	/** The slowest it still rolls (blocks a tick), and how far round it goes for each block (degrees: a brim of 0.38). */
	static final double ROLL_MIN = 0.025;
	static final float ROLL_RATE = 150.0F;
	/** How long one that isn't a player's lies there (ticks). */
	static final int LIFE = 6000;
	/** People go back for theirs from this near, once it has lain this long (ticks), and give up on it after so many. */
	static final double WALK_BACK = 24.0, REACH = 1.5;
	static final int WALK_AFTER = 60, WALK_GIVES_UP = 1800;
	static final double WALK_SPEED = 0.6;
	/** How far off a player may bend for it (blocks along the ground). */
	static final double PLAYER_REACH = 2.5;
	/** How hard the wind pushes one along (blocks a tick, each look). */
	static final double BLOWN = 0.16;
	// ================================================================================================================

	public static EntityType<LooseHat> TYPE;
	private static final EntityDataAccessor<ItemStack> STACK = SynchedEntityData.defineId(LooseHat.class, EntityDataSerializers.ITEM_STACK);
	/** Who's bending for it (their entity id; 0 nobody). */
	private static final EntityDataAccessor<Integer> TAKER = SynchedEntityData.defineId(LooseHat.class, EntityDataSerializers.INT);

	private @Nullable UUID owner;
	private boolean players;
	private int age;

	/** The client's: how far it has flipped (degrees), which way round it lies, and its turn about the upright. */
	public float flip, flipO, turn, turnO;
	private float flipSpeed;

	public LooseHat(EntityType<? extends LooseHat> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosPowers.id("loose_hat"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<LooseHat>of(LooseHat::new, MobCategory.MISC)
			.noLootTable().sized(0.5F, 0.3F).eyeHeight(0.15F).clientTrackingRange(8).updateInterval(2).build(key));
	}

	/** It comes off {@code wearer}'s head, {@code motion} on it. */
	void off(LivingEntity wearer, ItemStack stack, Vec3 motion) {
		this.entityData.set(STACK, stack);
		this.owner = wearer.getUUID();
		this.players = wearer instanceof Player;
		Vec3 at = new Vec3(wearer.getX(), wearer.getBoundingBox().maxY, wearer.getZ());
		this.setPos(at.x, at.y, at.z);
		this.setYRot(wearer.yHeadRot);
		this.setDeltaMovement(motion);
		this.needsSync = true;
	}

	public ItemStack stack() {
		return this.entityData.get(STACK);
	}

	/** The slot it's worn in: the head's own, or (null) the head bauble's. */
	public net.minecraft.world.entity.@Nullable EquipmentSlot getHatSlot() {
		net.minecraft.world.item.equipment.Equippable worn = this.stack().get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
		return worn != null && worn.slot() == net.minecraft.world.entity.EquipmentSlot.HEAD ? net.minecraft.world.entity.EquipmentSlot.HEAD : null;
	}

	/** The id of whoever is putting it on (0: nobody). */
	public int taker() {
		return this.entityData.get(TAKER);
	}

	void takenBy(LivingEntity who) {
		this.entityData.set(TAKER, who.getId());
		this.setDeltaMovement(Vec3.ZERO);
	}

	/** {@code by} lost hold of it half way. */
	void dropped(LivingEntity by) {
		this.entityData.set(TAKER, 0);
		Vec3 ahead = Vec3.directionFromRotation(0.0F, by.getYRot()).scale(0.4);
		this.setPos(by.getX() + ahead.x, by.getY() + by.getBbHeight() * 0.5, by.getZ() + ahead.z);
		this.setDeltaMovement(ahead.scale(0.2).add(0.0, 0.1, 0.0));
		this.needsSync = true;
	}

	@Override
	public void tick() {
		super.tick();
		this.flipO = this.flip;
		this.turnO = this.turn;
		if (this.taker() != 0) {
			// (it stays where it lay: the client draws it in their hand from there, HatPickupPose)
			if (this.level() instanceof ServerLevel level) {
				if (!(level.getEntity(this.taker()) instanceof LivingEntity who) || HatPickup.at(who) == null) {
					this.entityData.set(TAKER, 0);
				}
			}
			return;
		}
		fall();
		if (this.level() instanceof ServerLevel level) {
			lie(level);
		} else {
			tumble();
		}
	}

	private void fall() {
		boolean wet = this.isInWater();
		this.setDeltaMovement(this.getDeltaMovement().add(0.0, wet ? GRAVITY * 1.4 : -GRAVITY, 0.0));
		Vec3 before = this.getDeltaMovement();
		this.move(MoverType.SELF, before);
		Vec3 after = this.getDeltaMovement();
		if (this.verticalCollision && before.y < -0.1) {
			after = new Vec3(after.x, -before.y * BOUNCE, after.z);
			if (this.level() instanceof ServerLevel level && before.y < -0.16) {
				level.playSound(null, this.getX(), this.getY(), this.getZ(), Hats.hat(this.stack()) ? SoundEvents.WOOL_FALL : SoundEvents.CHAIN_FALL,
					SoundSource.NEUTRAL, 0.5F, 1.2F);
			}
		}
		if (this.horizontalCollision) {
			after = new Vec3(-before.x * BOUNCE, after.y, -before.z * BOUNCE);
		}
		this.setDeltaMovement(after.scale(wet ? WATER : this.onGround() ? GROUND : AIR));
	}

	private void tumble() {
		Vec3 motion = this.getDeltaMovement();
		float along = (float) motion.horizontalDistance();
		if (!this.onGround() && !this.isInWater()) {
			this.flipSpeed = (float) Math.min(38.0, 9.0 + motion.length() * 70.0);
			this.turn += 7.0F;
		} else if (along > ROLL_MIN && !this.isInWater()) {
			this.flipSpeed = along * ROLL_RATE;
		} else {
			// over onto its brim or its crown, whichever is nearer, rocking as it settles
			float rest = Math.round(this.flip / 180.0F) * 180.0F;
			this.flipSpeed = (this.flipSpeed + Mth.wrapDegrees(rest - this.flip) * 0.3F) * 0.72F;
		}
		if (along > ROLL_MIN) {
			// it goes over the way it's going
			float way = (float) (Mth.atan2(-motion.x, motion.z) * Mth.RAD_TO_DEG);
			this.turn += Mth.wrapDegrees(way - this.turn) * 0.25F;
		}
		this.flip += this.flipSpeed;
	}

	private void lie(ServerLevel level) {
		this.age++;
		if (!this.players && this.age > LIFE || this.stack().isEmpty() || this.getY() < level.getMinY() - 32) {
			this.discard();
			return;
		}
		if ((this.age + this.getId()) % 10 != 0) {
			return;
		}
		if (this.getDeltaMovement().horizontalDistanceSqr() < 0.04 && Hats.hat(this.stack())) {
			Vec3 wind = Hats.wind(this);
			if (wind != null && this.random.nextInt(3) == 0) {
				this.setDeltaMovement(this.getDeltaMovement().add(wind.x * BLOWN, 0.1, wind.z * BLOWN));
				this.needsSync = true;
				return;
			}
		}
		if (!this.players && this.age > WALK_AFTER && this.age < WALK_GIVES_UP && this.onGround() && this.owner != null
			&& level.getEntity(this.owner) instanceof Mob who) {
			comeBack(who);
		}
	}

	/** Whose it is comes back for it, when there's nothing worse to see to. */
	private void comeBack(Mob who) {
		if (who.getTarget() != null || who.isAggressive() || who.hurtTime > 0 || who.isNoAi() || !HatPickup.free(who) || Downed.isDowned(who) || Tripped.tripped(who)
			|| who.distanceToSqr(this) > WALK_BACK * WALK_BACK || !HatPickup.bare(who, this.stack())
			|| who.getLastHurtByMob() != null && who.tickCount - who.getLastHurtByMobTimestamp() < 100) {
			return;
		}
		double dx = this.getX() - who.getX(), dz = this.getZ() - who.getZ();
		if (dx * dx + dz * dz < REACH * REACH && Math.abs(this.getY() - who.getY()) < 1.2) {
			face(who, dx, dz);
			HatPickup.begin(who, this);
		} else {
			who.getNavigation().moveTo(this.getX(), this.getY(), this.getZ(), WALK_SPEED);
		}
	}

	private static void face(LivingEntity who, double dx, double dz) {
		if (dx * dx + dz * dz > 0.01) {
			float yaw = (float) (Mth.atan2(-dx, dz) * Mth.RAD_TO_DEG);
			who.setYRot(yaw);
			who.setYHeadRot(yaw);
			who.setYBodyRot(yaw);
		}
	}

	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) {
		if (hand != InteractionHand.MAIN_HAND || this.taker() != 0 || player.isSpectator()) {
			return InteractionResult.PASS;
		}
		if (!(this.level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		double dx = this.getX() - player.getX(), dz = this.getZ() - player.getZ();
		if (player.isShiftKeyDown() || !HatPickup.bare(player, this.stack()) || dx * dx + dz * dz > PLAYER_REACH * PLAYER_REACH || !HatPickup.begin(player, this)) {
			// into the bag: asked for, or there's one on already, or no bending for it from here (a saddle, the water)
			player.take(this, 1);
			ItemStack stack = this.stack();
			this.discard();
			HatPickup.keep(player, level, stack);
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.3F, 1.2F);
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	@Override
	public boolean isPickable() {
		return !this.isRemoved() && this.taker() == 0;
	}

	@Override
	public ItemStack getPickResult() {
		return this.stack().copy();
	}

	@Override
	public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
		return false;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(STACK, ItemStack.EMPTY);
		builder.define(TAKER, 0);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		this.entityData.set(STACK, input.read("Hat", ItemStack.CODEC).orElse(ItemStack.EMPTY));
		this.owner = input.read("Owner", UUIDUtil.CODEC).orElse(null);
		this.players = input.getBooleanOr("Players", false);
		this.age = input.getIntOr("Age", 0);
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		if (!this.stack().isEmpty()) {
			output.store("Hat", ItemStack.CODEC, this.stack());
		}
		output.storeNullable("Owner", UUIDUtil.CODEC, this.owner);
		output.putBoolean("Players", this.players);
		output.putInt("Age", this.age);
	}
}
