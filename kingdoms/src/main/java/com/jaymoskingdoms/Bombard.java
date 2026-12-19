package com.jaymoskingdoms;

import com.jaymoskingdoms.sailing.ShotKind;
import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (siege-bombard) A bombard (our own): a short, thick iron gun bound in hoops on a heavy two-wheeled bed. It fires the
 * ship guns' shot, all seven kinds ({@link ShotKind}), as a wall gun's ball ({@link Cannonball#engine}). Loading takes
 * three steps, then it's lit: powder (gunpowder), ram it home (an empty hand), the shot. Then light it: attack from the
 * seat, or use flint and steel or a fire charge on it standing. It lays from a little below level to {@link #maxLay}
 * up and turns slowly. It rolls ({@link #mobile}).
 */
public final class Bombard extends SiegeEngine {
	/** The steps: powder, rammed, shot in. */
	public static final int POWDER = 1, RAMMED = 2, STEPS = 3;
	/** The barrel's trunnions over its foot, and its length ahead of them (blocks). */
	public static final double TRUNNION = 0.85, BARREL = 1.3;
	/** It jumps back on firing, this far (blocks). */
	static final double RECOIL = 0.35;

	/** The bed, the wheels and axle, then the barrel's iron in three: breech, chase, the hoops and touch hole. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.IRON),
		new Part(SiegeEngines.IRON), new Part(SiegeEngines.IRON));
	/** How many parts the model shows, one group each. */
	public static final int PARTS_DRAWN = PARTS.size();

	/** The shot in it ({@link ShotKind} ordinal), -1 for none. */
	private static final EntityDataAccessor<Integer> SHOT = SynchedEntityData.defineId(Bombard.class, EntityDataSerializers.INT);

	public static EntityType<Bombard> TYPE;

	public Bombard(EntityType<? extends Bombard> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("bombard"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Bombard>of(Bombard::new, MobCategory.MISC)
			.noLootTable()
			.sized(1.7F, 1.4F)
			.clientTrackingRange(10)
			.updateInterval(2)
			.build(key));
	}

	/** The shot in it, or null. */
	public @Nullable ShotKind shot() {
		int i = this.entityData.get(SHOT);
		return i < 0 || i >= ShotKind.values().length ? null : ShotKind.values()[i];
	}

	/** The shot it's loaded with, else round shot (for the arc before it's loaded). */
	private ShotKind kindOrRound() {
		ShotKind kind = this.shot();
		return kind == null ? ShotKind.ROUND : kind;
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
		return 90.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.BOMBARD_PLANS;
	}

	@Override
	protected Vec3 seat() {
		// on the bed behind the breech
		return new Vec3(0.0, 0.25, -1.35);
	}

	@Override
	protected float traverse() {
		return 2.5F;
	}

	@Override
	public float minLay() {
		return -5.0F;
	}

	@Override
	public float maxLay() {
		return 35.0F;
	}

	@Override
	public double shotSpeed() {
		return Cannonball.SPEED * this.kindOrRound().speed;
	}

	@Override
	public double shotGravity() {
		return Cannonball.GRAVITY * this.kindOrRound().gravity;
	}

	@Override
	public Vec3 muzzle(float yaw, float lay) {
		double cos = Math.cos(lay * Mth.DEG_TO_RAD), sin = Math.sin(lay * Mth.DEG_TO_RAD);
		return this.position().add(new Vec3(0.0, TRUNNION + BARREL * sin, BARREL * cos).yRot(-yaw * Mth.DEG_TO_RAD));
	}

	@Override
	public double burst() {
		return this.kindOrRound().burst;
	}

	@Override
	public int steps() {
		return STEPS;
	}

	/** (field battles) A war crew brings its own powder and round shot (rammed with an empty hand between). */
	@Override
	protected ItemStack warLoad() {
		return switch (this.step()) {
			case 0 -> new ItemStack(Items.GUNPOWDER);
			case RAMMED -> new ItemStack(com.jaymoskingdoms.sailing.ShotKind.ROUND.item());
			default -> ItemStack.EMPTY;
		};
	}

	@Override
	protected boolean work(ServerLevel level, LivingEntity by, ItemStack held) {
		double y = this.getY() + TRUNNION;
		switch (this.step()) {
			case 0 -> {
				if (!held.is(Items.GUNPOWDER)) {
					return false;
				}
				held.consume(1, by);
				this.setStep(POWDER);
				level.playSound(null, this.getX(), y, this.getZ(), SoundEvents.SAND_PLACE, SoundSource.NEUTRAL, 0.8F, 1.2F);
			}
			case POWDER -> {
				if (!held.isEmpty()) {
					return false;
				}
				this.setStep(RAMMED);
				level.playSound(null, this.getX(), y, this.getZ(), SoundEvents.WOOD_HIT, SoundSource.NEUTRAL, 1.0F, 0.7F);
			}
			case RAMMED -> {
				ShotKind kind = held.isEmpty() ? null : ShotKind.of(held);
				if (kind == null) {
					return false;
				}
				held.consume(1, by);
				this.entityData.set(SHOT, kind.ordinal());
				this.setStep(STEPS);
				level.playSound(null, this.getX(), y, this.getZ(), SoundEvents.CHAIN_PLACE, SoundSource.NEUTRAL, 1.0F, 0.6F);
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	@Override
	protected Component loadingHint() {
		return Component.translatable(switch (this.step()) {
			case 0 -> "hud.jaymoskingdoms.engine.bombard.powder";
			case POWDER -> "hud.jaymoskingdoms.engine.bombard.ram";
			case RAMMED -> "hud.jaymoskingdoms.engine.bombard.shot";
			default -> "hud.jaymoskingdoms.engine.bombard.light";
		});
	}

	/** Loaded, it's lit standing at it with flint and steel or a fire charge; otherwise as any engine. */
	@Override
	public InteractionResult interact(Player player, InteractionHand hand, Vec3 location) {
		ItemStack held = player.getItemInHand(hand);
		boolean light = held.is(Items.FLINT_AND_STEEL) || held.is(Items.FIRE_CHARGE);
		if (hand != InteractionHand.MAIN_HAND || !light || player.isShiftKeyDown() || player.getVehicle() == this) {
			return super.interact(player, hand, location);
		}
		if (!(this.level() instanceof ServerLevel level)) {
			return InteractionResult.SUCCESS;
		}
		if (!this.ready()) {
			return super.interact(player, hand, location);
		}
		if (held.is(Items.FIRE_CHARGE)) {
			held.consume(1, player);
		} else {
			held.hurtAndBreak(1, player, hand);
		}
		level.playSound(null, this.getX(), this.getY() + TRUNNION, this.getZ(), SoundEvents.FLINTANDSTEEL_USE, SoundSource.NEUTRAL, 1.0F, 1.0F);
		this.fire(level, player, this.lay());
		return InteractionResult.SUCCESS;
	}

	@Override
	protected void loose(ServerLevel level, LivingEntity by, float lay) {
		ShotKind kind = this.kindOrRound();
		this.entityData.set(SHOT, -1);
		Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot());
		double cos = Math.cos(lay * Mth.DEG_TO_RAD), sin = Math.sin(lay * Mth.DEG_TO_RAD);
		Vec3 dir = new Vec3(forward.x * cos, sin, forward.z * cos);
		Vec3 muzzle = this.muzzle(this.getYRot(), lay);
		Cannonball.engine(level, by, muzzle, dir.scale(this.shotSpeed()), kind);
		level.playSound(null, muzzle.x, muzzle.y, muzzle.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.NEUTRAL, 3.0F, 0.6F);
		level.sendParticles(ParticleTypes.EXPLOSION, muzzle.x, muzzle.y, muzzle.z, 1, 0.0, 0.0, 0.0, 0.0);
		level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 16, 0.3, 0.3, 0.3, 0.05);
		level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 6, 0.15, 0.15, 0.15, 0.05);
		// it jumps back on its wheels, unless it's hitched or there's no room
		if (!this.hitched()) {
			Vec3 back = forward.scale(-RECOIL);
			this.move(net.minecraft.world.entity.MoverType.SELF, back);
		}
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder entityData) {
		super.defineSynchedData(entityData);
		entityData.define(SHOT, -1);
	}

	@Override
	protected void readAdditionalSaveData(ValueInput input) {
		super.readAdditionalSaveData(input);
		this.entityData.set(SHOT, input.getIntOr("shot", -1));
	}

	@Override
	protected void addAdditionalSaveData(ValueOutput output) {
		super.addAdditionalSaveData(output);
		output.putInt("shot", this.entityData.get(SHOT));
	}
}
