package com.jaymospowers.client.wounds;

import com.jaymospowers.core.wounds.DownKick;
import com.jaymospowers.fight.FightModules;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;

/** Attack pressed while down: the kick is asked for ({@link DownKick}; the server finds who it lands on). */
public final class DownKickClient {
	private DownKickClient() {
	}

	/** From {@code DownedKeysMixin}, as the press is swallowed. */
	public static void press() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		if (FightModules.DOWN_KICK && player != null && minecraft.gui.screen() == null && DownKick.able(player)
			&& ClientPlayNetworking.canSend(DownKick.Kick.TYPE)) {
			ClientPlayNetworking.send(new DownKick.Kick());
		}
	}
}
