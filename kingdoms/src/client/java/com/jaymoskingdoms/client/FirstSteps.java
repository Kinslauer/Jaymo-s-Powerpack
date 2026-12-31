package com.jaymoskingdoms.client;

import com.jaymoskingdoms.client.films.BossIntroClient;
import com.jaymoskingdoms.client.films.FarmWakeFilmClient;
import com.jaymoskingdoms.client.films.LoreFilmClient;
import com.jaymoskingdoms.client.films.PlaceIntroClient;
import com.jaymoskingdoms.client.scenes.StageClient;
import com.jaymoskingdoms.client.scenes.StorySceneClient;
import com.jaymoskingdoms.client.spirits.ClashCinematic;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Input;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-31): "Alot of the achievements fire as soon as you join, and the book or page telling you your origin
 * sometimes displays over your intro cutscene, so it should come after any cinematic, when the player starts to move, so
 * nothing is lost."
 * <p>
 * After joining, and after every new life or far journey that puts the story's black back up, the player hasn't taken
 * their first steps until the story, its screens and every film are done ({@link #filmOrStory}) and they then press a
 * movement key (walk, strafe, jump or sneak). Until then two things wait: the life aim's page ({@link AimPageClient}),
 * and every toast (advancements earned on joining, new recipes, heritages woken: {@code mixin.tweaks.HeldToastsMixin}).
 * Later on, a toast that comes while a film plays waits for the film's end the same way, and no step is needed then.
 * The toasts come up in the order they were earned, each for its full time.
 * <p>
 * The world needs a moment after the black lifts to start an opening film (the farmhand's wake, a place's entrance), so a
 * step only counts once nothing has held the player for {@link #CLEAR_TICKS}. Should a step never come (keys held dead
 * by something this doesn't know of), everything is let through after {@link #GIVE_UP_TICKS} in the clear.
 */
public final class FirstSteps {
	/** Ticks with no story and no film before a step counts. */
	static final int CLEAR_TICKS = 20;
	/** Ticks in the clear with no step before everything is let through anyway (two minutes). */
	static final int GIVE_UP_TICKS = 2 * 60 * 20;

	/**
	 * Jaymo's Powers' own films, when it's loaded: a Z Fighter start's opening, an ultimate's, a beam clash's, the execution
	 * camera, and the eyes opening on a wake (then getting up off your back is the first step).
	 */
	private static final List<MethodHandle> POWERS_FILMS = powers(new String[][] {
		{"com.jaymospowers.client.power.zfighter.ZFighterOpeningsClient", "filming"}, {"com.jaymospowers.client.UltimateCinematic", "filming"},
		{"com.jaymospowers.client.BeamCinematic", "running"}, {"com.jaymospowers.client.finisher.ExecutionCamera", "running"},
		{"com.jaymospowers.client.wounds.WakeEyes", "active"}});

	private static boolean waiting = true;
	private static int clear;
	/** Toasts held back, oldest first. */
	private static final List<Toast> HELD = new ArrayList<>();
	/** Set while the held toasts are handed to the toast manager, so they go straight through. */
	private static boolean releasing;

	private FirstSteps() {
	}

	static void register() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, minecraft) -> {
			waiting = true;
			clear = 0;
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, minecraft) -> {
			waiting = true;
			clear = 0;
			HELD.clear();
		});
		ClientTickEvents.END_CLIENT_TICK.register(FirstSteps::tick);
	}

	private static void tick(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		if (player == null) {
			return;
		}
		if (story(minecraft)) {
			// a new life or a far journey: the first steps are still to come
			waiting = true;
			clear = 0;
		} else if (filmOrStory(minecraft)) {
			clear = 0;
		} else if (waiting) {
			if (minecraft.gui.screen() == null && ++clear >= CLEAR_TICKS && (stepped(player) || clear >= GIVE_UP_TICKS)) {
				waiting = false;
			}
		}
		if (!held(minecraft) && !HELD.isEmpty()) {
			List<Toast> out = new ArrayList<>(HELD);
			HELD.clear();
			releasing = true;
			try {
				for (Toast toast : out) {
					minecraft.gui.toastManager().addToast(toast);
				}
			} finally {
				releasing = false;
			}
		}
	}

	/** Whether the player has taken their first steps since joining or their last new life. */
	public static boolean taken() {
		return !waiting;
	}

	/** Whether toasts wait just now: before the first steps, or while a film or the story has the screen. */
	static boolean held(Minecraft minecraft) {
		return minecraft.player != null && (waiting || filmOrStory(minecraft));
	}

	/**
	 * From {@code HeldToastsMixin}, as a toast is added: true if it's held back (so the add is cancelled), to come up once
	 * the player has taken their first steps and no film plays.
	 */
	public static boolean hold(Toast toast) {
		Minecraft minecraft = Minecraft.getInstance();
		// (a tutorial toast is shown and taken down by the tutorial itself as you move: holding it would leave it stuck up)
		if (releasing || toast instanceof TutorialToast || !held(minecraft)) {
			return false;
		}
		HELD.add(toast);
		return true;
	}

	/**
	 * From {@code HeldToastsMixin}, when the toast manager finds no toast of {@code kind} under {@code token}: a held one,
	 * so a recipe or system toast held back is added to, as a showing one would be, rather than doubled.
	 */
	public static @Nullable Toast heldToast(Class<?> kind, Object token) {
		for (Toast toast : HELD) {
			if (kind.isAssignableFrom(toast.getClass()) && token.equals(toast.getToken())) {
				return toast;
			}
		}
		return null;
	}

	/** The story holds the newcomer: its black, its screens, MCA's creator, the road's screen. */
	private static boolean story(Minecraft minecraft) {
		Screen screen = minecraft.gui.screen();
		return StoryCurtain.up() || StoryIntroScreen.active() || StoryHoldScreen.holding() || LifeStoryScreen.owed()
			|| screen instanceof LifeStoryScreen || screen instanceof StoryHoldScreen;
	}

	/** Whether the story, a film or a cutscene has the screen just now (this mod's or Jaymo's Powers'). */
	static boolean filmOrStory(Minecraft minecraft) {
		return story(minecraft) || minecraft.gui.screen() instanceof TravelScreen || StoryCurtain.isCreator(minecraft.gui.screen())
			|| PlaceIntroClient.locked() || BossIntroClient.locked() || LoreFilmClient.locked() || FarmWakeFilmClient.running()
			|| HandshakeCinematic.running() || ClashCinematic.locked() || StorySceneClient.running() || StageClient.on()
			|| DialogueCinematic.on() || powersFilm();
	}

	/** Whether the player is pressing a movement key: walking, strafing, jumping or sneaking. */
	private static boolean stepped(LocalPlayer player) {
		Input keys = player.input.keyPresses;
		return keys.forward() || keys.backward() || keys.left() || keys.right() || keys.jump() || keys.shift();
	}

	private static List<MethodHandle> powers(String[][] calls) {
		List<MethodHandle> out = new ArrayList<>();
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			for (String[] call : calls) {
				try {
					out.add(MethodHandles.publicLookup().findStatic(Class.forName(call[0]), call[1], MethodType.methodType(boolean.class)));
				} catch (ReflectiveOperationException | LinkageError e) {
					com.jaymoskingdoms.JaymosKingdoms.LOGGER.warn("Jaymo's Powers changed: toasts may show over its {} ({})", call[0], e.toString());
				}
			}
		}
		return List.copyOf(out);
	}

	private static boolean powersFilm() {
		for (MethodHandle handle : POWERS_FILMS) {
			try {
				if ((boolean)handle.invokeExact()) {
					return true;
				}
			} catch (Throwable e) {
				// read as not filming
			}
		}
		return false;
	}
}
