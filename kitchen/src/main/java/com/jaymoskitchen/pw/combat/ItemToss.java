package com.jaymoskitchen.pw.combat;

import com.jaymoskitchen.pw.JaymosPowers;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * Hold the drop key to throw what's in hand (Vanilla+, Andy 2026-12-12: "hold to throw wasnt working on items"): the main
 * Jaymo's Powers pack throws any item on a held Q (Hold Drop to Throw KKP); Vanilla+ only had Kitchen's combat-mode weapon
 * throw ({@link WeaponThrow}). Held Q winds up, and letting go throws the item (the whole stack with Ctrl) as a dropped
 * item, further the longer it was held. A tap is still the game's own drop.
 */
public final class ItemToss {
	/** A throw's speed (blocks a tick): the least, a little past the game's drop (0.3), and what a full wind-up adds. */
	static final float SPEED_LEAST = 0.45F, SPEED_CHARGE = 0.85F;
	/** A tap of Q, sent as the charge: dropped at the game's own drop speed, with no throw sound. */
	public static final float DROP = -1.0F;
	/** The game's own drop speed (blocks a tick). */
	static final float SPEED_DROP = 0.3F;
	/** Ticks before a thrown item can be picked up, as the game's drop. */
	static final int PICKUP_DELAY = 40;

	/** Client to server: Q let go after winding up {@code charge} (0..1); {@code whole} throws the whole stack. */
	public record Toss(float charge, boolean whole) implements CustomPacketPayload {
		public static final Type<Toss> TYPE = new Type<>(JaymosPowers.id("item_toss"));
		public static final StreamCodec<ByteBuf, Toss> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Toss::charge, ByteBufCodecs.BOOL,
			Toss::whole, Toss::new);

		@Override
		public Type<Toss> type() {
			return TYPE;
		}
	}

	private ItemToss() {
	}

	public static void init() {
		PayloadTypeRegistry.serverboundPlay().register(Toss.TYPE, Toss.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Toss.TYPE, (payload, ctx) -> toss(ctx.player(), payload.charge(), payload.whole()));
	}

	private static void toss(ServerPlayer player, float rawCharge, boolean whole) {
		if (player.isSpectator() || !player.isAlive() || player.isUsingItem() || player.getMainHandItem().isEmpty()) {
			return;
		}
		boolean tap = rawCharge == DROP;
		// (written so a NaN from the client counts as none)
		float charge = rawCharge > 0.0F ? Math.min(rawCharge, 1.0F) : 0.0F;
		ItemStack thrown = player.getInventory().removeFromSelected(whole);
		if (thrown.isEmpty()) {
			return;
		}
		ItemEntity item = new ItemEntity(player.level(), player.getX(), player.getEyeY() - 0.3, player.getZ(), thrown);
		item.setPickUpDelay(PICKUP_DELAY);
		item.setThrower(player);
		Vec3 look = player.getLookAngle();
		float speed = tap ? SPEED_DROP : SPEED_LEAST + charge * SPEED_CHARGE;
		item.setDeltaMovement(look.scale(speed).add(0.0, 0.1, 0.0).add(player.getDeltaMovement().multiply(1.0, 0.0, 1.0)));
		player.level().addFreshEntity(item);
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.awardStat(Stats.ITEM_DROPPED.get(thrown.getItem()), thrown.getCount());
		player.awardStat(Stats.DROP);
		if (tap) {
			return;
		}
		player.level().playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SNOWBALL_THROW, SoundSource.PLAYERS,
			0.5F + 0.3F * charge, 0.8F + 0.2F * charge);
	}
}
