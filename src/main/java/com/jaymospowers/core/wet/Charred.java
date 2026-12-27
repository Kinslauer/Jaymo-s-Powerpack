package com.jaymospowers.core.wet;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.costume.Costume;
import com.jaymospowers.costume.CostumeDesign;
import com.jaymospowers.costume.CostumeWear;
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
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
 * Off armour it washes as grime does, in water or scrubbed by hand ({@link ArmourGrime}), but rain is too little for it. Burnt
 * cloth no water mends: a tailor does, or sells new clothes (Andy: "This should work for the mca clothing too so they can visit a
 * tailor and repair or buy new clothes"; {@link #mend}, {@link #renew}), or they come with a new life. A costume worn over them
 * burns in their place ({@link CostumeDesign#burnt}) and is mended as its tears are ({@link CostumeWear}).
 * Drawn by the client's {@code CharTextures}: scorched patches that spread and blacken, never on bare skin.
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

	/** The stages of it ({@link #stage}), as the tooltips and what you're told name them. */
	public static final String[] STAGES = {"", "singed", "charred", "black"};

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
		ServerPlayer player = body instanceof ServerPlayer p ? p : null;
		CostumeDesign costume = player == null ? null : Costume.shown(player);
		int was = costume == null ? of(body) : costume.burnt(), now = Math.min(MAX, was + much);
		if (now != was) {
			if (costume == null) {
				body.setAttached(BODY, now);
			} else {
				// (the costume over them takes it)
				player.setAttached(Costume.WORN, costume.withBurnt(now));
			}
			if (player != null && stage(now) > stage(was)) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.charred." + STAGES[stage(now)]));
			}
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

	/** How bad so much burning is: 0 none, 1 singed, 2 charred, 3 burnt black. */
	public static int stage(int charred) {
		return charred <= 0 ? 0 : charred <= MAX / 3 ? 1 : charred <= MAX * 2 / 3 ? 2 : 3;
	}

	/** The worst stage of burning on {@code body}'s own clothes and the armour on it. */
	private static int worst(LivingEntity body) {
		int worst = of(body);
		for (EquipmentSlot slot : ArmourGrime.SLOTS) {
			worst = Math.max(worst, of(body.getItemBySlot(slot)));
		}
		return stage(worst);
	}

	/**
	 * How many stages of mending what {@code player} wears needs, 0 for none: their burnt clothes and armour or their torn or
	 * burnt costume ({@link CostumeWear#tears}), whichever is worse. For Jaymo's Kingdoms' tailors, by reflection.
	 */
	public static int mending(ServerPlayer player) {
		return Math.max(worst(player), CostumeWear.tears(player));
	}

	/** A tailor mends all of that (by reflection). False if there's nothing to mend or they're in a fight, which it tells them. */
	public static boolean mend(ServerPlayer player) {
		if (mending(player) == 0 || CostumeWear.fighting(player)) {
			return false;
		}
		boolean costume = CostumeWear.mend(player);
		if (worst(player) > 0) {
			renew(player);
			for (EquipmentSlot slot : ArmourGrime.SLOTS) {
				ItemStack stack = player.getItemBySlot(slot);
				if (of(stack) > 0) {
					stack.remove(CHARRED);
				}
			}
			if (!costume) {
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER, SoundSource.PLAYERS, 1.0F, 1.2F);
			}
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.charred.mended"));
		}
		return true;
	}

	/** {@code body} has new clothes on, unburnt (a tailor's outfit, by reflection). */
	public static void renew(LivingEntity body) {
		body.removeAttached(BODY);
	}

	/** How burnt {@code body}'s own clothes are, 0 to {@link #MAX}. */
	public static int of(LivingEntity body) {
		return body.getAttachedOrElse(BODY, 0);
	}

	/** How burnt {@code stack} is, 0 to {@link #MAX}. */
	public static int of(ItemStack stack) {
		return CHARRED == null || stack.isEmpty() ? 0 : stack.getOrDefault(CHARRED, 0);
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
