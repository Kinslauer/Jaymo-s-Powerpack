package com.jaymospowers.power.nanite.gadget;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.item.NanoItems;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrowableItemProjectile;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A thrown can of Nanite Foam: it bursts into foam where it hits (or as soon as it's in water or lava). */
public class ThrownNaniteFoam extends ThrowableItemProjectile {
	public static final ResourceKey<EntityType<?>> KEY = ResourceKey.create(Registries.ENTITY_TYPE,
		Identifier.fromNamespaceAndPath(NaniteBody.MOD_ID, "nanite_foam"));
	public static final EntityType<ThrownNaniteFoam> TYPE = Registry.register(BuiltInRegistries.ENTITY_TYPE, KEY,
		EntityType.Builder.<ThrownNaniteFoam>of(ThrownNaniteFoam::new, MobCategory.MISC).sized(0.25F, 0.25F).clientTrackingRange(4)
			.updateInterval(10).build(KEY));

	public ThrownNaniteFoam(final EntityType<? extends ThrownNaniteFoam> type, final Level level) {
		super(type, level);
	}

	public ThrownNaniteFoam(final Level level, final LivingEntity owner, final ItemStack stack) {
		super(TYPE, owner, level, stack);
	}

	public ThrownNaniteFoam(final Level level, final double x, final double y, final double z, final ItemStack stack) {
		super(TYPE, x, y, z, level, stack);
	}

	public static void init() {
		// the fields above register themselves when this class loads
	}

	@Override
	protected Item getDefaultItem() {
		return NanoItems.NANITE_FOAM;
	}

	@Override
	public void tick() {
		// (already inside a creature as the tick starts: that's a hit, or it would fly straight through: see ThrownHits)
		if (this.level() instanceof ServerLevel && this.isAlive()) {
			final Entity inside = ThrownHits.inside(this, this::canHitEntity);
			if (inside != null) {
				this.hitTargetOrDeflectSelf(new EntityHitResult(inside, this.position()));
				if (this.isRemoved()) {
					return;
				}
			}
		}
		super.tick();
		// it plugs water and lava from their surface rather than sinking to the bottom
		if (!this.isRemoved() && this.level() instanceof ServerLevel level && (this.isInWater() || this.isInLava())) {
			NaniteFoam.burst(level, this.position(), this.getOwner());
			this.discard();
		}
	}

	@Override
	protected void onHit(final HitResult hit) {
		super.onHit(hit);
		if (!this.isRemoved() && this.level() instanceof ServerLevel level) {
			Vec3 at = hit.getLocation();
			if (hit instanceof BlockHitResult block) {
				// it swells out of the face it hit, not into it
				at = at.add(Vec3.atLowerCornerOf(block.getDirection().getUnitVec3i()).scale(0.5));
			}
			NaniteFoam.burst(level, at, this.getOwner());
			this.discard();
		}
	}
}
