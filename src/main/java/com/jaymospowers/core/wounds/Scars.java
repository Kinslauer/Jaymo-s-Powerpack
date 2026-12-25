package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.stamina.Feathers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;

/**
 * (0.20.26) What one left for dead carries for the rest of that life ({@link Mortality}, Jungxvv: "permanent character injuries
 * that forever hinder your gameplay"). Nothing cures a scar (but a symbiote cords a lost eye back, {@link #remove}, and drowned lungs can be made whole, {@link #breathe}); a new life ({@link Mortality#endLife}) starts without them.
 * <ul>
 * <li><b>Burns</b> (fire): the skin is thin and tight, so blows and cuts go deeper: less armour and toughness.</li>
 * <li><b>Weak lungs</b> (drowned): {@link #LUNG_FEATHERS} stamina held back, till they are made whole ({@link #breathe}).</li>
 * <li><b>Frostbite</b> (frozen): stiff fingers, slower swings and digging.</li>
 * <li><b>Lightning scars</b>, <b>wasting</b> (starved): less most health.</li>
 * <li><b>Crushed ribs</b> (anything else the world did: walls, cactus, crowding): a slower step.</li>
 * <li><b>Rope and shackle marks</b>: no hindrance and not for life: Kingdoms puts them on one who got out of a camp and takes
 * them off when they've healed ({@link #fading}).</li>
 * <li><b>Carved-out eyes</b>: not from dying but chosen, by Blindness's devout; Blindness reads it.</li>
 * </ul>
 * Synced so the wounds screen (and a later skin layer for the burns) can show them.
 */
public final class Scars {
	static final double BURN_ARMOR = -3.0, BURN_TOUGHNESS = -2.0;
	static final int LUNG_FEATHERS = 4 * com.jaymospowers.stamina.Feathers.SCALE;
	static final double FROST_ATTACK_SPEED = -0.1, FROST_DIG = -0.15;
	static final double LIGHTNING_HEALTH = -2.0, WASTING_HEALTH = -2.0;
	static final double CRUSHED_SPEED = -0.05;

	public enum Kind {
		BURNS, WEAK_LUNGS, FROSTBITE, LIGHTNING, WASTING, CRUSHED,
		/** The eyes carved out ({@code BlindnessDevotion}, {@code Blind}): nothing here, {@code Blind} reads it. */
		CARVED_EYES,
		/** One eye lost to a blow ({@code Blind#struck}): nothing here, {@code Blind} reads it. */
		LEFT_EYE, RIGHT_EYE,
		/** Rope burns round both wrists, a shackle's gall round the right ankle: only to be seen, and they heal ({@link #fading}). */
		ROPED_WRISTS, SHACKLED_ANKLE;

		public String key() {
			return name().toLowerCase(Locale.ROOT);
		}
	}

	/** The scars, by {@link Kind#key()}. */
	public static final AttachmentType<List<String>> SCARS = AttachmentRegistry.create(JaymosPowers.id("scars"),
		builder -> builder.persistent(Codec.STRING.listOf()).copyOnDeath()
			.syncWith(ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	private Scars() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Scars::tick);
		Feathers.addPenalty(Feathers.WATER, player -> has(player, Kind.WEAK_LUNGS) ? LUNG_FEATHERS : 0);
	}

	public static List<String> of(Player player) {
		List<String> list = player.getAttached(SCARS);
		return list == null ? List.of() : list;
	}

	public static boolean has(Player player, Kind kind) {
		return of(player).contains(kind.key());
	}

	/** {@code kind} for life (once). */
	public static void add(ServerPlayer player, Kind kind) {
		if (has(player, kind)) {
			return;
		}
		List<String> list = new ArrayList<>(of(player));
		list.add(kind.key());
		player.setAttached(SCARS, List.copyOf(list));
		apply(player);
		player.sendSystemMessage(Component.translatable("message.jaymospowers.scar." + kind.key()).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
	}

	/**
	 * {@code kind} is gone after all, quietly. Only a lost eye, which a symbiote cords whole again
	 * (WebSymbioteMend), and drowned lungs ({@link #breathe}) are ever taken back; every other scar stays for life.
	 */
	public static void remove(ServerPlayer player, Kind kind) {
		if (!has(player, kind)) {
			return;
		}
		List<String> list = new ArrayList<>(of(player));
		list.remove(kind.key());
		if (list.isEmpty()) {
			player.removeAttached(SCARS);
		} else {
			player.setAttached(SCARS, List.copyOf(list));
		}
		apply(player);
	}

	/** (Kingdoms' {@code RopeMarks}, by reflection) The mark {@code key} is on {@code player}'s skin, or has healed; no word to them, nothing hindered. */
	public static void fading(ServerPlayer player, String key, boolean on) {
		if (!key.equals(Kind.ROPED_WRISTS.key()) && !key.equals(Kind.SHACKLED_ANKLE.key()) || of(player).contains(key) == on) {
			return;
		}
		List<String> list = new ArrayList<>(of(player));
		if (on) {
			list.add(key);
		} else {
			list.remove(key);
		}
		if (list.isEmpty()) {
			player.removeAttached(SCARS);
		} else {
			player.setAttached(SCARS, List.copyOf(list));
		}
	}

	/** Seconds on end under water, the Deep Breath working, that make drowned lungs whole. */
	public static final int BREATHE_SECONDS = 30;
	/** By player: seconds of it so far, and the game time of the last. */
	private static final java.util.Map<java.util.UUID, long[]> BREATHING = new java.util.HashMap<>();

	/**
	 * The cure for drowned lungs (Andy, 2026-11-30: "Yes, add a cure"): the hunters' Draught of the Deep Breath, and
	 * {@link #BREATHE_SECONDS} on end under the water that did it. Called each second the draught works on someone under
	 * water ({@code alchemy.hunter.Draughts}). Not while water still sits in them ({@link Afflictions.Kind#WET_LUNGS}): a
	 * healer draws that out first.
	 */
	public static void breathe(ServerPlayer player) {
		if (!has(player, Kind.WEAK_LUNGS)) {
			return;
		}
		if (Afflictions.has(player, Afflictions.Kind.WET_LUNGS)) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.scar.weak_lungs.wet").withStyle(ChatFormatting.DARK_AQUA));
			return;
		}
		long now = player.level().getGameTime();
		long[] s = BREATHING.computeIfAbsent(player.getUUID(), id -> new long[2]);
		s[0] = now - s[1] <= 30L ? s[0] + 1 : 1;
		s[1] = now;
		if (s[0] < BREATHE_SECONDS) {
			if (s[0] % 10 == 1) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.scar.weak_lungs.easing").withStyle(ChatFormatting.AQUA));
			}
			return;
		}
		BREATHING.remove(player.getUUID());
		remove(player, Kind.WEAK_LUNGS);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_BREATH,
			net.minecraft.sounds.SoundSource.PLAYERS, 1.0F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.scar.weak_lungs.cured").withStyle(ChatFormatting.AQUA));
	}

	static void clear(ServerPlayer player) {
		BREATHING.remove(player.getUUID());
		player.removeAttached(SCARS);
		apply(player);
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 100 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			apply(player);
		}
	}

	/** Brings the scars' modifiers in line (they're transient: put back after a respawn or a rejoin). */
	static void apply(ServerPlayer player) {
		set(player, Attributes.ARMOR, "burns_armor", has(player, Kind.BURNS) ? BURN_ARMOR : 0.0, AttributeModifier.Operation.ADD_VALUE);
		set(player, Attributes.ARMOR_TOUGHNESS, "burns_toughness", has(player, Kind.BURNS) ? BURN_TOUGHNESS : 0.0, AttributeModifier.Operation.ADD_VALUE);
		set(player, Attributes.ATTACK_SPEED, "frostbite_swing", has(player, Kind.FROSTBITE) ? FROST_ATTACK_SPEED : 0.0,
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		set(player, Attributes.BLOCK_BREAK_SPEED, "frostbite_dig", has(player, Kind.FROSTBITE) ? FROST_DIG : 0.0,
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		double health = (has(player, Kind.LIGHTNING) ? LIGHTNING_HEALTH : 0.0) + (has(player, Kind.WASTING) ? WASTING_HEALTH : 0.0);
		set(player, Attributes.MAX_HEALTH, "scarred_health", health, AttributeModifier.Operation.ADD_VALUE);
		set(player, Attributes.MOVEMENT_SPEED, "crushed_step", has(player, Kind.CRUSHED) ? CRUSHED_SPEED : 0.0,
			AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
		if (player.getHealth() > player.getMaxHealth()) {
			player.setHealth(player.getMaxHealth());
		}
	}

	private static void set(ServerPlayer player, Holder<Attribute> attribute, String name, double amount, AttributeModifier.Operation op) {
		AttributeInstance instance = player.getAttribute(attribute);
		if (instance == null) {
			return;
		}
		Identifier id = JaymosPowers.id("scar_" + name);
		if (amount == 0.0) {
			instance.removeModifier(id);
			return;
		}
		AttributeModifier now = instance.getModifier(id);
		if (now == null || now.amount() != amount) {
			instance.addOrUpdateTransientModifier(new AttributeModifier(id, amount, op));
		}
	}
}
