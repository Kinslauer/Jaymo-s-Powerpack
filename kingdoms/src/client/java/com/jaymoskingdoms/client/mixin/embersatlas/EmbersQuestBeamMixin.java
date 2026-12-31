package com.jaymoskingdoms.client.mixin.embersatlas;

import com.jaymoskingdoms.client.EmbersQuests;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.tysontheember.embersatlas.client.marker.WaypointRenderer;
import dev.tysontheember.embersatlas.marker.Marker;
import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Andy (2026-12-31), of a quest's marker: "the beam should only be visible for 3s after quest obtainment or selection". Ember's
 * Atlas has one switch for every waypoint's beam, so a quest's is left out of the ones it draws here the rest of the time
 * ({@link EmbersQuests#noBeam}). Its name and distance are drawn elsewhere, and stay.
 */
@Mixin(value = WaypointRenderer.class, remap = false)
abstract class EmbersQuestBeamMixin {
	@ModifyExpressionValue(method = "render", at = @At(value = "INVOKE",
		target = "Ldev/tysontheember/embersatlas/client/AtlasClient;waypoints()Ljava/util/List;"))
	private static List<Marker> jaymoskingdoms$questBeams(List<Marker> waypoints) {
		// (a list made for this call, not the kept one)
		waypoints.removeIf(EmbersQuests::noBeam);
		return waypoints;
	}
}
