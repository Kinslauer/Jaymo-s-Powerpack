package com.jaymospowers.power.arsenal;

import com.jaymospowers.core.TeamTime;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.power.arsenal.entity.RiftBlade;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The doors along each wing cast a paired volley, from the shoulder out to the tips. */
public final class SovereignVolley {
	public static final int RECOVERY = 160;

	private SovereignVolley() {}

	public static boolean valid(ServerPlayer owner, LivingEntity victim) {
		return ArsenalWing.fair(owner, victim) && !victim.isSpectator() && !owner.isAlliedTo(victim)
			&& !(victim instanceof ServerPlayer other && TeamTime.allied(owner, other));
	}

	static void fire(ServerPlayer player) {
		int form = Riftstrider.sovereign(player);
		if (form == Riftstrider.NONE || !Riftstrider.active(player) || !ArsenalBlinks.voided(player)
				|| !ArsenalCannons.unlocked(player) || HeavensArmoury.busy(player)) return;
		if (form != Riftstrider.INFERNAL && !com.jaymospowers.core.Fate.isAscended(player)) return;
		var level = player.level();
		long now = level.getGameTime();
		long ready = player.getAttachedOrElse(ArsenalCannons.WING_READY, 0L);
		if (ready > now) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.arsenal.wing_wait", (ready - now + 19) / 20));
			return;
		}
		player.setAttached(ArsenalCannons.WING_READY, now + RECOVERY);
		Riftstrider.spread(player, 26);
		Vec3 eye = player.getEyePosition();
		Vec3 aim = ArsenalCannons.aimPoint(player, 1);
		LivingEntity target = ArsenalWing.looked(player, 40);
		if (target != null && valid(player, target) && player.distanceToSqr(target) <= 1600 && player.hasLineOfSight(target)) {
			aim = target.getBoundingBox().getCenter();
		} else {
			target = null;
		}
		Vec3 across = Vec3.directionFromRotation(0, player.yBodyRot - 90);
		Vec3 back = Vec3.directionFromRotation(0, player.yBodyRot).scale(-0.8);
		for (int side = -1; side <= 1; side += 2) {
			boolean hot = form == Riftstrider.INFERNAL || form == Riftstrider.CONVERGENCE && side > 0;
			for (int i = 0; i < 3; i++) {
				Vec3 from = eye.add(back).add(across.scale(side * (i == 1 ? 2.1 : 1.4))).add(0, 0.55 - i * 0.95, 0);
				// A door cannot fire through the wall next to its wielder.
				if (level.clip(new ClipContext(eye, from, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType()
						!= HitResult.Type.MISS) from = eye;
				boolean fan = form == Riftstrider.INFERNAL;
				Vec3 point = fan ? from.add(aim.subtract(from).yRot(side * i * 0.17F)) : aim;
				var item = new ItemStack(hot ? Items.NETHERITE_AXE : Items.NETHERITE_SWORD);
				var blade = RiftBlade.create(level, player, item, from, point, fan ? null : target,
					4 + i * 2, fan ? 3F : form == Riftstrider.CONVERGENCE ? 5F : 4F);
				blade.fromWing(form, hot);
				level.addFreshEntity(blade);
				MagicFx.ring(level, from, 0.45F, fan ? MagicFx.EMBER_COLOR : form == Riftstrider.CONVERGENCE ? Riftstrider.END_SKY : MagicFx.VOID_COLOR);
			}
		}
	}

	public static void hit(int form, boolean hot, ServerPlayer owner, LivingEntity victim) {
		if (hot) {
			victim.igniteForSeconds(5);
		} else {
			victim.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 50, 3), owner);
		}
		if (form == Riftstrider.CONVERGENCE && owner.isAlive() && Riftstrider.sovereign(owner) == form) {
			owner.heal(1);
			MagicFx.bolt(owner.level(), victim.getBoundingBox().getCenter(), owner.getBoundingBox().getCenter(),
				0.06F, Riftstrider.END_SKY, 5);
		}
	}
}
