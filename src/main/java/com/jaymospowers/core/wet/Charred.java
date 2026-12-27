package com.jaymospowers.core.wet;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.breath.Breath;
import com.mojang.serialization.Codec;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Andy: the Solmeri "are unaffected by the burning upon entering atmosphere as they can achieve such speeds themselves, their
 * clothing should be charred increasingly as they spend longer times at that speed". How burnt what they wear is, from the air
 * tearing past at sonic speed ({@link KingdomsCompat#sonic}) or coming down out of space ({@link SpaceFlight}): kept on their own
 * clothes ({@link #BODY}) and on each piece of armour ({@link #CHARRED}), so it stays on a piece taken off. There's no air to burn
 * them out in space or on the airless worlds, and what fire can't hurt (netherite) doesn't char. Nothing of it hurts.
 * <p>
 * It comes off as grime does, in water or scrubbed by hand ({@link ArmourGrime}), but rain is too little for it, and new clothes
 * come with a new life. Drawn by the client's {@code CharTextures}: scorched patches that spread and blacken, never on bare skin.
 */
public final class Charred {
	/** As burnt as clothes get (0 to this). */
	public static final int MAX = 100;
	/** Checked this often (ticks); at sonic speed each check burns them this much more: black after a hundred seconds of it. */
	static final int CHECK_TICKS = 40, SONIC = 2;
	/** Each second of coming down through a world's air. */
	public static final int REENTRY = 4;

	/** How burnt a piece of armour is, 1 to {@link #MAX}; none for not at all. */
	public static DataComponentType<Integer> CHARRED;
	/** How burnt a body's own clothes are: synced to everyone near, saved, and gone with a new life. */
	public static final AttachmentType<Integer> BODY = AttachmentRegistry.create(JaymosPowers.id("charred_clothes"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));

	private Charred() {
	}

	public static void init() {
		CHARRED = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosPowers.id("charred"),
			DataComponentType.<Integer>builder().persistent(Codec.INT).networkSynchronized(ByteBufCodecs.VAR_INT).build());
		ServerTickEvents.END_SERVER_TICK.register(Charred::tick);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % CHECK_TICKS != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isAlive() && !player.isSpectator() && KingdomsCompat.sonic(player) && KingdomsCompat.solmeriBlood(player) && inAir(player)) {
				singe(player, SONIC);
			}
		}
	}

	/** Whether there's air round {@code player} to burn them. */
	private static boolean inAir(ServerPlayer player) {
		return player.level().dimension() != SpaceFlight.DEEP_SPACE && !Breath.airless(player.level()) && !player.isUnderWater();
	}

	/** Burns {@code body}'s own clothes and the armour on them by {@code much} more. */
	public static void singe(LivingEntity body, int much) {
		int was = of(body), now = Math.min(MAX, was + much);
		if (now != was) {
			body.setAttached(BODY, now);
		}
		for (EquipmentSlot slot : ArmourGrime.SLOTS) {
			singe(body.getItemBySlot(slot), much, body);
		}
	}

	private static void singe(ItemStack stack, int much, LivingEntity body) {
		if (stack.isEmpty() || !stack.canBeHurtBy(body.damageSources().onFire())) {
			return;
		}
		int was = of(stack), now = Math.min(MAX, was + much);
		if (now != was) {
			stack.set(CHARRED, now);
		}
	}

	/** How burnt {@code body}'s own clothes are, 0 to {@link #MAX}. */
	public static int of(LivingEntity body) {
		return body.getAttachedOrElse(BODY, 0);
	}

	/** How burnt {@code stack} is, 0 to {@link #MAX}. */
	public static int of(ItemStack stack) {
		return CHARRED == null || stack.isEmpty() ? 0 : stack.getOrDefault(CHARRED, 0);
	}

	/** Washes {@code amount} off {@code body}'s own clothes (rain does nothing to it); true if they had any on them. */
	static boolean wash(LivingEntity body, int amount) {
		int was = of(body);
		if (was <= 0 || amount <= ArmourGrime.RAIN_WASH) {
			return false;
		}
		if (was <= amount) {
			body.removeAttached(BODY);
		} else {
			body.setAttached(BODY, was - amount);
		}
		return true;
	}

	/** Washes {@code amount} off {@code stack} (rain does nothing to it); true if it had any on it. */
	static boolean wash(ItemStack stack, int amount) {
		int was = of(stack);
		if (was <= 0 || amount <= ArmourGrime.RAIN_WASH) {
			return false;
		}
		if (was <= amount) {
			stack.remove(CHARRED);
		} else {
			stack.set(CHARRED, was - amount);
		}
		return true;
	}
}
