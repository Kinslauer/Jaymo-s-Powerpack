package com.jaymoskingdoms.powder;

import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.instance.AnimatableInstanceCache;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.RawAnimation;
import com.geckolib.util.GeckoLibUtil;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Mercenaries &amp; Artificers' 'Pinecone' trap (its model and its laying-down animation, CC0), set on the ground
 * ({@link Explosives}): whoever steps on it is caught in a small blast that leaves the ground whole and held fast. Beyond
 * {@link Explosives#TRAP_HIDDEN} blocks only its setter can see it ({@link #seenBy}, the renderer asks).
 */
public class PowderTrap extends PlacedCharge implements GeoEntity {
	static final RawAnimation LAY = RawAnimation.begin().thenPlayAndHold("animation.model.new");
	private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

	public PowderTrap(EntityType<? extends PowderTrap> type, Level level) {
		super(type, level);
	}

	/** Whether {@code viewer} can see it: its setter always, anyone else from {@link Explosives#TRAP_HIDDEN} blocks or nearer. */
	public boolean seenBy(Player viewer) {
		return viewer.getUUID().equals(this.owner()) || viewer.isSpectator() || viewer.isCreative()
			|| viewer.distanceToSqr(this) <= Explosives.TRAP_HIDDEN * Explosives.TRAP_HIDDEN;
	}

	@Override
	ItemStack asItem() {
		ItemStack stack = new ItemStack(Explosives.TRAP);
		if (this.spell() != null) {
			stack.set(Explosives.SPELL, this.spell());
		}
		return stack;
	}

	@Override
	protected void trip(LivingEntity body) {
		if (this.level() instanceof ServerLevel level) {
			this.explode();
			if (body.isAlive()) {
				Explosives.hold(level, body);
			}
		}
	}

	@Override
	void explode() {
		if (!(this.level() instanceof ServerLevel level) || this.isRemoved()) {
			return;
		}
		this.spent();
		Explosives.blast(level, this.position(), this, owner(level), Explosives.TRAP_DAMAGE, Explosives.TRAP_RADIUS, null, this.spell());
	}

	net.minecraft.world.entity.@org.jspecify.annotations.Nullable Entity owner(ServerLevel level) {
		return this.owner() == null ? null : level.getEntity(this.owner());
	}

	@Override
	public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
		controllers.add(new AnimationController<PowderTrap>("lay", 0, test -> test.setAndContinue(LAY)));
	}

	@Override
	public AnimatableInstanceCache getAnimatableInstanceCache() {
		return this.cache;
	}
}
