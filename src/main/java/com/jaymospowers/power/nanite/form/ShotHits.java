package com.jaymospowers.power.nanite.form;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * What the swarm shot hits besides creatures, the way an
 * arrow would: an end crystal blows up, a shulker bullet is shot down, and a ghast's fireball or a wind charge (the game's
 * "redirectable" projectiles) is knocked back the way the shooter is looking. And a block the swarm shot bursts on does
 * what a thrown projectile does to it: a target block gives a signal, a bell rings, a decorated pot or a chorus flower
 * breaks. Item frames, paintings, armor stands and vehicles are left alone on purpose: the swarm shot aims itself at what's
 * nearest the crosshair, and a shot at a mob shouldn't knock someone's build about.
 */
public final class ShotHits {
	private ShotHits() {
	}

	/** Something that isn't a creature that a nanite shot hits (both sides: the swarm shot's aim asks too). */
	public static boolean hittable(final Entity entity) {
		if (!entity.isAlive() || entity.isRemoved()) {
			return false;
		}
		return entity instanceof EndCrystal || entity instanceof ShulkerBullet || entity.is(EntityTypeTags.REDIRECTABLE_PROJECTILE);
	}

	/**
	 * Hits it the way the game does: the crystal explodes and the bullet breaks (their own hurt), and a fireball or a
	 * wind charge turns where whoever's behind {@code source} is looking and becomes theirs (the game's deflection, as when
	 * a player punches one). Returns whether it took the hit.
	 */
	public static boolean hit(final ServerLevel level, final Entity entity, final DamageSource source) {
		if (!hittable(entity)) {
			return false;
		}
		if (entity instanceof net.minecraft.world.entity.projectile.Projectile projectile && !(entity instanceof ShulkerBullet)) {
			final Entity by = source.getEntity();
			return by != null && projectile.deflect(net.minecraft.world.entity.projectile.ProjectileDeflection.AIM_DEFLECT, by,
				net.minecraft.world.entity.EntityReference.of(by), true, 1.0);
		}
		return entity.hurtServer(level, source, 1.0F);
	}

	/**
	 * A shot burst against this block: what a thrown snowball would do to it (a target block's signal, a bell, a pot or a
	 * chorus flower breaking; nothing at all for most blocks). The snowball is a stand-in, never in the world: the block
	 * only asks it who threw it, where it is and how it's moving.
	 */
	public static void blockHit(final ServerLevel level, final BlockHitResult hit, final @Nullable ServerPlayer by, final Vec3 going) {
		if (by == null) {
			return;
		}
		final BlockState state = level.getBlockState(hit.getBlockPos());
		if (state.isAir()) {
			return;
		}
		final net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball standIn =
			new net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball(level, by, new ItemStack(Items.SNOWBALL));
		standIn.setPos(hit.getLocation());
		standIn.setDeltaMovement(going);
		state.onProjectileHit(level, state, hit, standIn);
	}
}
