package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Anglers;
import com.jaymoskingdoms.world.woodland.FallingTree;
import com.jaymoskingdoms.HeritageHold;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.world.woodland.LogCarry;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;

/**
 * Kingdoms' side of the line that hangs and swings from a held fishing rod (Powers' {@code client.fishing.RodSwing}, or
 * Kitchen's copy where Powers isn't there): an angler with a line out ({@link Anglers}) has none hanging from the rod, and
 * Hold My Items ({@code client.fishing.HoldMyItems}) leaves your hands alone while they're on a log, a fallen tree, a spell
 * or a swallow. Reached by reflection, as neither mod is a compile dependency.
 */
final class RodHands {
	private RodHands() {
	}

	static void register() {
		Predicate<LivingEntity> out = Anglers::angling;
		BooleanSupplier busy = RodHands::busy;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			tell("com.jaymospowers.client.fishing.RodSwing", "lineOut", Predicate.class, out);
			tell("com.jaymospowers.client.fishing.HoldMyItems", "yieldWhile", BooleanSupplier.class, busy);
		} else if (FabricLoader.getInstance().isModLoaded("jaymoskitchen")) {
			tell("com.jaymoskitchen.pw.client.fishing.RodSwing", "lineOut", Predicate.class, out);
		}
	}

	private static void tell(String type, String method, Class<?> takes, Object what) {
		try {
			Class.forName(type).getMethod(method, takes).invoke(null, what);
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't reach {}.{}; a held fishing rod may show a line it shouldn't", type, method, e);
		}
	}

	private static boolean busy() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && (player.getAttached(LogCarry.HOLDING) != null || player.getAttached(FallingTree.PUSHING) != null
			|| player.getAttached(HeritageHold.ABSORBING) != null || CastPose.casting(player));
	}
}
