package com.jaymospowers.client.power.zfighter.sky;

import com.jaymospowers.client.power.nanite.look.SuitHud;
import com.jaymospowers.client.power.zfighter.FlightClient;
import com.jaymospowers.implant.ImplantKind;
import com.jaymospowers.implant.Implants;
import com.jaymospowers.power.zfighter.ZFighterScouter;
import com.jaymospowers.power.zfighter.pod.PodEntity;
import com.jaymospowers.power.zfighter.pod.Wayfarers;
import com.jaymospowers.rig.Rig;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Whether you have anything to put marks on deep space with (Andy, 2026-12-29: "without any spaceship for a hud or technological
 * implants or rigs, space travel should stay visible like it is from high altitude, without the indicators around locations"): a pod
 * or a ship round you, the Rig's Helm, a nanite suit's visor, a scouter, or the brass eyepiece (the implant that brings the minimap
 * too). Without, {@link SpaceFlightClient} marks nothing, and {@link HighSkyClient} keeps home looking as it does from the high sky
 * while you are near it.
 */
public final class SpaceInstruments {
	private static int askedAt = Integer.MIN_VALUE, askedOf;
	private static boolean had;

	private SpaceInstruments() {
	}

	/** Looked at once a tick, however often it is asked. */
	public static boolean has(LocalPlayer player) {
		if (player.tickCount != askedAt || player.getId() != askedOf) {
			askedAt = player.tickCount;
			askedOf = player.getId();
			had = look(player);
		}
		return had;
	}

	private static boolean look(LocalPlayer player) {
		Entity ride = player.getRootVehicle();
		return FlightClient.inSpace() || ride instanceof PodEntity || Wayfarers.ship(ride) || Wayfarers.aboard(player)
			|| Rig.wears(player, Rig.Piece.HELM) || SuitHud.visor(player) || ZFighterScouter.wearing(player)
			|| Implants.has(player, ImplantKind.EYEPIECE);
	}
}
