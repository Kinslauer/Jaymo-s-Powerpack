package com.jaymospowers.power.zfighter.parthenon;

import com.jaymospowers.api.PowerKey;
import com.jaymospowers.core.Powers;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * Which of a player's moves a blow was, for a copy to learn ({@link IronCopy}): a power's key (standing or crouched, each its own), the
 * thing in their hand, bare fists, or what they threw or loosed. Not the kind of harm it did: that's the Arbiter's way of learning.
 */
public final class Moves {
	/** How long after its key's press harm by a player's own hand is still taken for that move (ticks), for those whose moves aren't a power's. */
	private static final int LINGERS = 15;

	private record Pressed(String move, int at) {
	}

	private static final Map<UUID, Pressed> LAST = new HashMap<>();

	private Moves() {
	}

	/** (Every press of a power's key, of the Power Mode key and of the ultimate's.) */
	public static void pressed(ServerPlayer player, String key) {
		LAST.put(player.getUUID(), new Pressed("key:" + key + (player.isShiftKeyDown() ? "+" : ""), player.tickCount));
	}

	public static void pressed(ServerPlayer player, PowerKey key) {
		pressed(player, key.id());
	}

	static void forget() {
		LAST.clear();
	}

	/** The move of {@code player}'s that {@code source} is. */
	static String of(ServerPlayer player, DamageSource source) {
		Entity direct = source.getDirectEntity();
		if (direct != null && direct != player) {
			return "shot:" + BuiltInRegistries.ENTITY_TYPE.getKey(direct.getType());
		}
		Pressed last = LAST.get(player.getUUID());
		if (last != null && (Powers.actor() == player || Powers.of(player) == null && Math.abs(player.tickCount - last.at) <= LINGERS)) {
			return last.move;
		}
		if (source.is(DamageTypeTags.IS_PLAYER_ATTACK)) {
			ItemStack held = player.getMainHandItem();
			return held.isEmpty() ? "fists" : "hand:" + BuiltInRegistries.ITEM.getKey(held.getItem());
		}
		// (a power's harm that lands after its key is still the last one pressed; a spell's goes by its own name)
		return last != null && Powers.of(player) != null ? last.move : "kind:" + source.getMsgId();
	}

	/** What to call {@code move}, to them who made it. */
	static Component name(String move) {
		int at = move.indexOf(':');
		String kind = at < 0 ? move : move.substring(0, at), what = move.substring(at + 1);
		return switch (kind) {
			case "key" -> {
				boolean low = what.endsWith("+");
				Component key = Component.keybind("key.jaymospowers." + (low ? what.substring(0, what.length() - 1) : what));
				yield low ? Component.translatable("message.jaymospowers.parthenon.move_low", key) : Component.translatable("message.jaymospowers.parthenon.move_key", key);
			}
			case "hand" -> new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(what))).getHoverName();
			case "shot" -> BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(what)).getDescription();
			case "fists" -> Component.translatable("message.jaymospowers.parthenon.move_fists");
			default -> Component.translatable("message.jaymospowers.parthenon.move_other");
		};
	}
}
