package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * (siege-arrow-cart) An arrow cart (our own): a two-wheeled cart carrying a rack of {@link #RACK} arrows on springs,
 * loosed all at once in a spreading volley. Loading: fill the rack with arrows (they go in from the stack you hold,
 * as many as it still wants), then crank the springs with an empty hand. The arrows are plain ones, and can be picked
 * up where they land. It turns quickly and lays from a little below level to {@link #maxLay} up. It rolls.
 */
public final class ArrowCart extends SiegeEngine {
	/** Arrows in a full rack: three rows of four. */
	public static final int RACK = 12, ROWS = 3, COLUMNS = 4;
	/** The steps: the rack full, then cranked. */
	public static final int FILLED = 1, STEPS = 2;
	/** The rack's height over the cart's foot, and how far ahead of the axle the arrows leave it (blocks). */
	public static final double RACK_UP = 1.0, RACK_AHEAD = 0.8;
	/** The arrows' speed and fall (vanilla arrows), and how far apart the volley spreads (degrees between neighbours). */
	static final double SPEED = 3.0, GRAVITY = 0.05;
	static final float FAN = 2.5F, INACCURACY = 2.0F, DAMAGE = 2.5F;

	/** The cart bed, the wheels and axle, the rack, its springs, its iron trigger bar. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS),
		new Part(SiegeEngines.ROPE), new Part(SiegeEngines.IRON));
	public static final int PARTS_DRAWN = PARTS.size();

	/** Arrows in the rack. */
	private static final EntityDataAccessor<Integer> ARROWS = SynchedEntityData.defineId(ArrowCart.class, EntityDataSerializers.INT);

	public static EntityType<ArrowCart> TYPE;

	public ArrowCart(EntityType<? extends ArrowCart> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("arrow_cart"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<ArrowCart>of(ArrowCart::new, MobCategory.MISC)
			.noLootTable()
			.sized(1.5F, 1.3F)
			.clientTrackingRange(10)
			.updateInterval(2)
			.build(key));
	}

	/** Arrows in the rack now. */
	public int arrows() {
		return this.entityData.get(ARROWS);
	}

	@Override
	public List<Part> parts() {
		return PARTS;
	}

	@Override
	protected boolean direct() {
		return true;
	}

	@Override
	public boolean mobile() {
		return true;
	}

	@Override
	public float health() {
		return 50.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.ARROW_CART_PLANS;
	}

	@Override
	protected Vec3 seat() {
		return new Vec3(0.0, 0.2, -1.2);
	}

	@Override
	protected float traverse() {
		return 5.0F;
	}

	@Override
	public float minLay() {
		return -10.0F;
	}

	@Override
	public float maxLay() {
		return 30.0F;
	}

	@Override
	public double shotSpeed() {
		return SPEED;
	}

	@Override
	public double shotGravity() {
		return GRAVITY;
	}

	@Override
	public Vec3 muzzle(float yaw, float lay) {
		return this.position().add(new Vec3(0.0, RACK_UP, RACK_AHEAD).yRot(-yaw * Mth.DEG_TO_RAD));
	}

	@Override
	public double burst() {
		// the volley's spread where it lands, roughly
		return 2.0;
	}

	@Override
	public int steps() {
		return STEPS;
	}

	/** (field battles) A war crew brings its own arrows, a rack at a time. */
	@Override
	protected ItemStack warLoad() {
		return new ItemStack(Items.ARROW, RACK);
	}

	@Override
	protected boolean work(ServerLevel level, LivingEntity by, ItemStack held) {
		if (this.step() == 0) {
			if (!held.is(Items.ARROW)) {
				return false;
			}
			int take = Math.min(RACK - this.arrows(), held.getCount());
			held.consume(take, by);
			this.entityData.set(ARROWS, this.arrows() + take);
			if (this.arrows() >= RACK) {
				this.setStep(FILLED);
			}
			level.playSound(null, this.getX(), this.getY() + RACK_UP, this.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.NEUTRAL, 0.8F, 1.3F);
			return true;
		}
		if (this.step() == FILLED && held.isEmpty()) {
			this.setStep(STEPS);
			level.playSound(null, this.getX(), this.getY() + RACK_UP, this.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.NEUTRAL, 1.0F, 0.7F);
			return true;
		}
		return false;
	}

	@Override
	protected Component loadingHint() {
		return this.step() == 0 ? Component.translatable("hud.jaymoskingdoms.engine.arrow_cart.fill", this.arrows(), RACK)
			: Component.translatable(this.step() == FILLED ? "hud.jaymoskingdoms.engine.arrow_cart.crank" : "hud.jaymoskingdoms.engine.ready");
	}

	@Override
	protected void loose(ServerLevel level, LivingEntity by, float lay) {
		int count = this.arrows();
		this.entityData.set(ARROWS, 0);
		Vec3 muzzle = this.muzzle(this.getYRot(), lay);
		int n = 0;
		for (int row = 0; row < ROWS && n < count; row++) {
			for (int col = 0; col < COLUMNS && n < count; col++, n++) {
				float yaw = this.getYRot() + (col - (COLUMNS - 1) * 0.5F) * FAN;
				float pitch = lay + (row - (ROWS - 1) * 0.5F) * FAN * 0.6F;
				Vec3 forward = Vec3.directionFromRotation(0.0F, yaw);
				double cos = Math.cos(pitch * Mth.DEG_TO_RAD), sin = Math.sin(pitch * Mth.DEG_TO_RAD);
				Arrow arrow = new Arrow(level, by, new ItemStack(Items.ARROW), null);
				arrow.setPos(muzzle.x + forward.z * (col - 1.5) * 0.12, muzzle.y + (row - 1) * 0.12, muzzle.z - forward.x * (col - 1.5) * 0.12);
				arrow.pickup = AbstractArrow.Pickup.ALLOWED;
				arrow.setBaseDamage(DAMAGE);
				arrow.shoot(forward.x * cos, sin, forward.z * cos, (float) SPEED, INACCURACY);
				level.addFreshEntity(arrow);
			}
		}
		level.playSound(null, this.getX(), this.getY() + RACK_UP, this.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.NEUTRAL, 2.0F, 0.8F);
		level.playSound(null, this.getX(), this.getY() + RACK_UP, this.getZ(), SoundEvents.ARROW_SHOOT, SoundSource.NEUTRAL, 1.5F, 0.7F);
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(ARROWS, 0);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(ARROWS, input.getIntOr("arrows", 0));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("arrows", this.arrows());
	}
}
