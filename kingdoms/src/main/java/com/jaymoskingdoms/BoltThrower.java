package com.jaymoskingdoms;

import java.util.List;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * A bolt thrower (our own; the idea from Siegeworks' ballista): a great crossbow on a two-wheeled carriage that shoots an
 * iron-headed bolt nearly flat, far and hard ({@link SiegeBolt}), through a man and the one behind him. Five parts go
 * into it ({@link #PARTS}). Loading: winch the arms back with an empty hand, {@link #WINCHES} turns, then lay a
 * {@link SiegeEngines#BOLT bolt} in the channel. Sitting at it, it turns quickly to your view and lays from a little
 * below level to {@link #maxLay} up.
 */
public final class BoltThrower extends SiegeEngine {
	/** Turns of the winch to draw it, then the bolt: the steps. */
	public static final int WINCHES = 2, STEPS = WINCHES + 1;
	/** How high over its foot the bolt sits in the channel, and how far ahead it leaves the arms. */
	static final double CHANNEL = 0.95, AHEAD = 0.9;
	/** The arms' snap forward on the client: this long, then they're slack until winched. */
	public static final int SNAP_TICKS = 3;

	/** The carriage and stock, the wheels and axle, the bow arms, the iron fittings and trigger, the bowstring. */
	static final List<Part> PARTS = List.of(new Part(SiegeEngines.PLANKS), new Part(SiegeEngines.LOGS), new Part(SiegeEngines.PLANKS),
		new Part(SiegeEngines.IRON), new Part(SiegeEngines.ROPE));
	/** How many parts the model shows, one group each. */
	public static final int PARTS_DRAWN = PARTS.size();

	public static EntityType<BoltThrower> TYPE;

	public BoltThrower(EntityType<? extends BoltThrower> type, Level level) {
		super(type, level);
	}

	static void register() {
		ResourceKey<EntityType<?>> key = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKingdoms.id("bolt_thrower"));
		TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<BoltThrower>of(BoltThrower::new, MobCategory.MISC)
			.noLootTable()
			.sized(1.6F, 1.3F)
			.clientTrackingRange(10)
			.updateInterval(2)
			.build(key));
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
		return 60.0F;
	}

	@Override
	public Item plans() {
		return SiegeEngines.BOLT_THROWER_PLANS;
	}

	@Override
	protected Vec3 seat() {
		// on the trail behind the stock
		return new Vec3(0.0, 0.2, -1.25);
	}

	@Override
	protected float traverse() {
		return 6.0F;
	}

	@Override
	public float minLay() {
		return -10.0F;
	}

	@Override
	public float maxLay() {
		return 35.0F;
	}

	@Override
	public double shotSpeed() {
		return SiegeBolt.SPEED;
	}

	@Override
	public double shotGravity() {
		return SiegeBolt.GRAVITY;
	}

	@Override
	public Vec3 muzzle(float yaw, float lay) {
		return this.position().add(new Vec3(0.0, CHANNEL, AHEAD).yRot(-yaw * Mth.DEG_TO_RAD));
	}

	@Override
	public double burst() {
		return 0.4;
	}

	@Override
	public int steps() {
		return STEPS;
	}

	/** Whether a bolt lies in the channel. */
	public boolean loaded() {
		return this.step() >= STEPS;
	}

	/** (siege-wall-bolts) A kingdom's (or a war party's) crew brings its own bolts. */
	@Override
	protected ItemStack warLoad() {
		return new ItemStack(SiegeEngines.BOLT);
	}

	@Override
	protected boolean work(ServerLevel level, LivingEntity by, ItemStack held) {
		if (this.step() < WINCHES) {
			if (!held.isEmpty()) {
				return false;
			}
			this.setStep(this.step() + 1);
			level.playSound(null, this.getX(), this.getY() + 0.8, this.getZ(), SoundEvents.CROSSBOW_LOADING_MIDDLE.value(), SoundSource.NEUTRAL, 1.0F,
				0.7F + this.step() * 0.1F);
			return true;
		}
		if (!held.is(SiegeEngines.BOLT)) {
			return false;
		}
		held.consume(1, by);
		this.setStep(STEPS);
		level.playSound(null, this.getX(), this.getY() + 0.8, this.getZ(), SoundEvents.CROSSBOW_LOADING_END.value(), SoundSource.NEUTRAL, 1.0F, 0.6F);
		return true;
	}

	@Override
	protected Component loadingHint() {
		return Component.translatable(this.step() < WINCHES ? "hud.jaymoskingdoms.engine.bolt_thrower.winch"
			: this.step() < STEPS ? "hud.jaymoskingdoms.engine.bolt_thrower.load" : "hud.jaymoskingdoms.engine.ready", this.step(), WINCHES);
	}

	@Override
	protected void loose(ServerLevel level, LivingEntity by, float lay) {
		Vec3 forward = Vec3.directionFromRotation(0.0F, this.getYRot());
		double cos = Math.cos(lay * Mth.DEG_TO_RAD), sin = Math.sin(lay * Mth.DEG_TO_RAD);
		Vec3 velocity = new Vec3(forward.x * cos, sin, forward.z * cos).scale(SiegeBolt.SPEED);
		SiegeBolt.shoot(level, by, this.muzzle(this.getYRot(), lay), velocity);
		level.playSound(null, this.getX(), this.getY() + 1.0, this.getZ(), SoundEvents.CROSSBOW_SHOOT, SoundSource.NEUTRAL, 2.0F, 0.5F);
	}
}
