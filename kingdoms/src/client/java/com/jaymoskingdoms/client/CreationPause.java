package com.jaymoskingdoms.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenKeyboardEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/**
 * Andy: "players are currently unable to go to the main menu from these screens. esc should be accessible the whole
 * time." Character creation's screens can't be shut (the life story, the loading hold, a heritage or class owed, MCA's
 * creator), so Esc on them opens the pause menu instead, for Options, Disconnect or Quit. Back to Game puts the very
 * screen that was up back, on the page it was on with every choice kept; creation is never skipped. The story's,
 * heritage's, class's and hold's own ticks would bring theirs back anyway (with the answers kept), MCA's creator only
 * comes back this way.
 */
public final class CreationPause {
	/** The creation screen the pause menu was opened over, put back once the menu goes (null: none). */
	private static @Nullable Screen held;

	private CreationPause() {
	}

	static void register() {
		ScreenEvents.AFTER_INIT.register((minecraft, screen, width, height) -> {
			if (!creation(screen)) {
				return;
			}
			ScreenKeyboardEvents.allowKeyPress(screen).register((s, event) -> {
				if (event.key() != InputConstants.KEY_ESCAPE || !creation(s)) {
					return true;
				}
				pause(s);
				return false;
			});
		});
		ClientTickEvents.END_CLIENT_TICK.register(minecraft -> {
			if (held == null) {
				return;
			}
			Screen screen = minecraft.gui.screen();
			if (minecraft.player == null || creation(screen)) {
				// left the world, or creation is already back up (its own tick, or the server sent it anew)
				held = null;
			} else if (screen == null) {
				// Back to Game (the pause menu, its Options and the rest leave a screen up till then)
				Screen back = held;
				held = null;
				minecraft.gui.setScreen(back);
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> held = null);
	}

	/**
	 * Whether {@code screen} is a character creation screen that Esc can't shut: MCA's creator, or one of ours while it's
	 * owed (a story, heritage or class opened by choice still shuts on Esc as ever).
	 */
	static boolean creation(@Nullable Screen screen) {
		if (screen == null) {
			return false;
		}
		if (StoryCurtain.isCreator(screen)) {
			return true;
		}
		return (screen instanceof LifeStoryScreen || screen instanceof StoryHoldScreen || screen instanceof HeritageScreen
			|| screen instanceof ClassScreen) && !screen.shouldCloseOnEsc();
	}

	/** The pause menu over {@code screen}, which comes back after it. */
	private static void pause(Screen screen) {
		Minecraft minecraft = Minecraft.getInstance();
		held = screen;
		minecraft.gui.setScreen(null);
		// (as Esc in the world: the full menu, and a world of one's own stops meanwhile)
		minecraft.pauseGame(false);
	}
}
