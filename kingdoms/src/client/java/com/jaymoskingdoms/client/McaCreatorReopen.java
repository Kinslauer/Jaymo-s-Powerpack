package com.jaymoskingdoms.client;

import java.util.List;
import net.minecraft.client.Minecraft;

/**
 * Andy: "You also NEED to be able to go back from every screen, it pushed me through the creator and i couldnt go back to
 * modify the hair i wanted." The ways back through MCA's start-up creator ({@code McaDestinyBackMixin}): the start page's
 * Back opens the creator again on its looks, and the creator's first page's Back goes into the life story. Only touched
 * when MCA is loaded (McaCompat.LOADED).
 */
public final class McaCreatorReopen {
	/** The creator about to open was opened from the start page: it starts on the looks, not the name. */
	public static boolean toLooks;

	private McaCreatorReopen() {
	}

	/** From the start page (the road, after the creator): MCA's creator again, on its looks. Finishing it comes back to the road. */
	static void open() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null) {
			return;
		}
		toLooks = true;
		minecraft.gui.setScreen(new net.conczin.mca.client.gui.DestinyScreen(minecraft.player.getUUID(), false));
	}

	/** Whether the creator's Back can go into a story told before it (the road is still to come). */
	public static boolean canRetell() {
		return LifeStoryScreen.canRetell();
	}

	/** From the creator's first page: back into the story told before it. */
	public static void retell() {
		LifeStoryScreen.retell();
	}

	/** MCA's creator owed on this client again, to open once the story is told again ({@code McaDestinyWaitMixin} holds it till then). */
	static void rearm() {
		net.conczin.mca.MCAClient.getDestinyManager().requestOpen(false, List.of());
	}
}
