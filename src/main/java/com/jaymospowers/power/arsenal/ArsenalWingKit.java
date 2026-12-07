package com.jaymospowers.power.arsenal;

import com.jaymospowers.armory.GunBlast;
import com.jaymospowers.core.Fate;
import com.jaymospowers.power.chrono.future.MuzzleFlash;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the Attendant Blades ({@link ArsenalWing}) do because of what they are:
 * <ul>
 * <li><b>Guns and bows</b> on the wing don't fly at a target, they fire from where they hang. A bow or crossbow looses
 * an arrow and is ready again like any blade; a flintlock or musket fires its one shot, with its muzzle flash, and goes
 * home (one of the holder's own, back to their pack).</li>
 * <li><b>The Void wing</b>: Endermen near a corrupted holder's blades turn on the holder.</li>
 * </ul>
 * A relic's own gift on a flying blade is in {@code RelicWeapons.flyingCut} (from {@code RiftBlade}).
 */
final class ArsenalWingKit {
	/** A gun on the wing: what its shot does. */
	static final float GUN_DAMAGE = 9.0F;
	static final float ARROW_SPEED = 2.6F;
	/** The Void wing: this often, one Enderman within this range with nothing else to hunt turns on the holder. */
	static final int NOTICE_EVERY = 80;
	static final double NOTICE_RANGE = 16.0;

	private ArsenalWingKit() {
	}

	static boolean gun(ItemStack stack) {
		return GunBlast.Gun.of(stack) != null || ArsenalFlintlock.isFlintlock(stack);
	}

	static boolean shoots(ItemStack stack) {
		return gun(stack) || stack.getItem() instanceof BowItem || stack.getItem() instanceof CrossbowItem;
	}

	/** Blade {@code i} (a gun or a bow) fires at {@code target} from where it hangs. */
	static void shoot(ServerPlayer player, ArsenalWing.Wing wing, int i, LivingEntity target) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		ArsenalWing.Blade blade = wing.blades().get(i);
		boolean corrupted = Fate.isCorrupted(player);
		Vec3 from = ArsenalWing.slot(player, wing, i, now, 1.0F);
		Vec3 to = target.getBoundingBox().getCenter();
		Vec3 dir = to.subtract(from).normalize();
		List<ArsenalWing.Blade> blades = new ArrayList<>(wing.blades());
		if (!gun(blade.item())) {
			Arrow arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
			arrow.setPos(from);
			arrow.shoot(dir.x, dir.y + 0.02, dir.z, ARROW_SPEED, 1.0F);
			arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
			level.addFreshEntity(arrow);
			level.playSound(null, from.x, from.y, from.z, SoundEvents.ARROW_SHOOT, SoundSource.PLAYERS, 0.8F, 1.2F);
			blades.set(i, blade.away(now + ArsenalWing.RETURN_TICKS));
			player.setAttached(ArsenalWing.WING, wing.with(blades));
			return;
		}
		// one ball, straight: it lands unless something solid is in the way
		BlockHitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
		if (wall.getType() == HitResult.Type.MISS) {
			target.setInvulnerableTime(0);
			// (gore 6) in corrupted hands, the void unmakes what it kills
			if (com.jaymospowers.core.Vaporize.strikes(corrupted ? player : null,
				() -> target.hurtServer(level, player.damageSources().playerAttack(player), GUN_DAMAGE * (corrupted ? ArsenalVoid.DAMAGE_MULTIPLIER : 1.0F)))) {
				com.jaymospowers.core.BladeBlood.shot(target, player, GUN_DAMAGE);
				if (corrupted) {
					ArsenalVoid.voidHit(target, player, false);
				}
			}
		}
		MuzzleFlash.execution(level, blade.item(), from.add(dir.scale(0.5)), dir);
		level.playSound(null, from.x, from.y, from.z, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.PLAYERS, 0.7F, 1.7F);
		// spent: home it goes
		Summoned.dissolveEffects(level, from);
		ArsenalWing.home(player, blade);
		blades.remove(i);
		if (blades.isEmpty()) {
			player.removeAttached(ArsenalWing.WING);
		} else {
			player.setAttached(ArsenalWing.WING, wing.with(blades));
		}
	}

	/** The Void wing is out: now and then an Enderman near it turns on its holder. */
	static void notice(ServerPlayer player) {
		ServerLevel level = player.level();
		if (!Fate.isCorrupted(player) || (level.getGameTime() + player.getId()) % NOTICE_EVERY != 0 || player.isCreative()) {
			return;
		}
		for (Enderman enderman : level.getEntitiesOfClass(Enderman.class, player.getBoundingBox().inflate(NOTICE_RANGE),
			e -> e.isAlive() && e.getTarget() == null && e.hasLineOfSight(player))) {
			enderman.setTarget(player);
			return;
		}
	}
}
