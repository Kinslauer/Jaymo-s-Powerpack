package com.jaymospowers.fight;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.freerun.CoreMotion;
import com.jaymospowers.power.darktide.DarktideWeapons;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * Iai (Kinslauer, 2026-12-12: "the blade stays hidden in it until you cut"): the grip switch with a katana drawn in one hand
 * sends it home into the scabbard at the hip, over {@link #SLIDE} ticks and with a click; pressed again there, it changes
 * the grip as ever. The first blow out of the scabbard is quicker and lands harder. The guard can't come up for
 * {@link #SHUT} ticks after the click; striking, guarding or using anything draws it. It takes the Weapon Forms with
 * Kingdoms. Off with {@code sheathe} in {@code fight.properties}.
 *
 * <p>Costs a map lookup as a stroke or guard begins, and a look at each sheathed player's hand every tick.
 */
public final class KatanaSheath {
	/** Ticks the flick and the slide home take, and ticks after the click the guard stays shut. */
	static final int SLIDE = 14, SHUT = 7;
	/** The first blow out of the scabbard: how many times as quick, and how much harder. */
	static final float QUICK = 1.25F, HARD = 1.2F;

	/** The game time the blade went home, while it's there. Told to everyone who draws them. */
	public static final AttachmentType<Long> SHEATHED = AttachmentRegistry.create(JaymosPowers.id("katana_sheathed"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** A blade on its way home, or in: whose, which, and the tick (theirs) it clicks. */
	private record Blade(ItemStack stack, int clicks) {
	}

	private static final Map<ServerPlayer, Blade> BLADES = new IdentityHashMap<>();

	private KatanaSheath() {
	}

	static void init() {
		net.fabricmc.fabric.api.event.player.AttackEntityCallback.EVENT.register((player, level, hand, entity, hit) -> used(player));
		net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, level, hand, pos, side) -> used(player));
	}

	private static InteractionResult used(Player player) {
		if (player instanceof ServerPlayer server) {
			out(server);
		}
		return InteractionResult.PASS;
	}

	/** Whether {@code player}'s katana is in its scabbard. Both sides. */
	public static boolean sheathed(Player player) {
		return player.hasAttached(SHEATHED) && DarktideWeapons.isKatana(player.getMainHandItem());
	}

	/** Whether the guard can't come up yet, the blade having only just gone home. */
	static boolean shut(LivingEntity body) {
		Blade blade = body instanceof ServerPlayer ? BLADES.get(body) : null;
		return blade != null && body.hasAttached(SHEATHED) && body.tickCount - blade.clicks < SHUT;
	}

	private static boolean can(ServerPlayer player) {
		return FightModules.SHEATHE && DarktideWeapons.isKatana(player.getMainHandItem()) && !Wield.swapped(player) && !Wield.pair(player)
			&& KingdomsCompat.knowsForms(player);
	}

	/** The grip switch: true if it sent a drawn katana home, or one is on its way. */
	static boolean sheathe(ServerPlayer player) {
		if (!can(player) || player.hasAttached(SHEATHED)) {
			return false;
		}
		if (!BLADES.containsKey(player)) {
			BLADES.put(player, new Blade(player.getMainHandItem(), player.tickCount + SLIDE));
			CoreMotion.play(player, "katana_form.noto", SLIDE);
		}
		return true;
	}

	/** {@code body}'s blade comes out, if it was home or going there. True if it was home. */
	static boolean out(LivingEntity body) {
		if (!(body instanceof ServerPlayer player) || BLADES.remove(player) == null) {
			return false;
		}
		CoreMotion.Clip clip = player.getAttached(CoreMotion.CLIP);
		if (clip != null && clip.animation().getPath().startsWith("katana_form.")) {
			player.removeAttached(CoreMotion.CLIP);
		}
		return player.removeAttached(SHEATHED) != null;
	}

	/** {@code swing} has begun: straight out of the scabbard it's quicker and harder. */
	static void draw(Swing swing) {
		if (!BLADES.isEmpty() && out(swing.owner) && swing.move != null) {
			swing.bonus *= HARD;
			if (swing.paced == 0 && swing.move != swing.style.plunge) {
				swing.paced = Math.round(swing.move.duration() / QUICK);
			}
			swing.sound(SoundEvents.ARMOR_EQUIP_CHAIN.value(), 0.7F, 1.6F);
		}
	}

	static void tickAll() {
		if (BLADES.isEmpty()) {
			return;
		}
		for (Map.Entry<ServerPlayer, Blade> entry : new java.util.ArrayList<>(BLADES.entrySet())) {
			ServerPlayer player = entry.getKey();
			Blade blade = entry.getValue();
			if (player.isRemoved() || !player.isAlive() || blade.stack != player.getMainHandItem() || !can(player) || player.isUsingItem()) {
				out(player);
			} else if (!player.hasAttached(SHEATHED) && player.tickCount >= blade.clicks) {
				player.setAttached(SHEATHED, player.level().getGameTime());
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.katana_iai"));
				player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.7F, 1.9F);
			}
		}
	}

	static void clear() {
		BLADES.clear();
	}
}
