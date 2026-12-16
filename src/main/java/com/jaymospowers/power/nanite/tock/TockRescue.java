package com.jaymospowers.power.nanite.tock;

import com.jaymospowers.power.nanite.NaniteBody;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.SuitRules;
import com.jaymospowers.power.nanite.server.SuitCall;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;

/**
 * Tock seals you in (Andy's nanite suit pick a4): its host blacking out from no air (drowning, thin air, the void of space: they
 * all drown you in this pack), a fall, or being buried in a wall, Tock pours the helmet and chest on and fills their air. Only with
 * Tock awake in them, and the suit open to them.
 */
public final class TockRescue {
	private TockRescue() {
	}

	static void init() {
		com.jaymospowers.core.wounds.Downed.WENT_DOWN_LISTENERS.add(TockRescue::wentDown);
	}

	/** Whether {@code source} is one Tock seals its host in against: no air, a fall, being buried. */
	static boolean blackout(final DamageSource source) {
		return source.is(DamageTypes.DROWN) || source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.IN_WALL);
	}

	public static void wentDown(final ServerPlayer player, final DamageSource source) {
		if (!blackout(source) || !TockMind.in(player)) {
			return;
		}
		if (!SuitCall.pourOn(player, SuitRules.bit(EquipmentSlot.HEAD) | SuitRules.bit(EquipmentSlot.CHEST))) {
			return;
		}
		player.setAirSupply(player.getMaxAirSupply());
		player.sendOverlayMessage(Txt.t("tock.sealed", "Tock pours your helmet and chest on and seals you in"));
		TockMind.chime(player);
		NaniteBody.event("[nanotech] Tock sealed {} in as they went down ({})", player.getScoreboardName(), source.getMsgId());
	}
}
