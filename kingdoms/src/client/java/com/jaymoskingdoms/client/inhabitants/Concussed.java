package com.jaymoskingdoms.client.inhabitants;

import com.jaymoskingdoms.inhabitants.ImpalerGear;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.effect.MobEffectInstance;

/**
 * Concussion as the one who has it feels it ({@link ImpalerGear}, or a big blast close by, {@code BlastWave}): the eyes lag
 * behind the head (the mouse turns as the cinematic camera does, ConcussionMouseMixin), the view sways slowly (Jaymo's
 * Powers' {@code ScreenShake.daze}, when it's there), the world goes muffled (sounds that start while it lasts play at
 * {@link #MUFFLED} of their volume, ConcussionSoundMixin), and the ears ring as it sets in.
 * <p>Joined to Deafened ({@code FifthClient}): while a blast rings your ears, that whine and muffle are the concussion's
 * too, so it adds no second ringing and no second muffle.
 */
public final class Concussed {
	/** Sounds that start while concussed play at this share of their volume. */
	public static final float MUFFLED = 0.35F;
	/** The ringing waits this many ticks after it sets in (the blast's deafness reaches this side in the same moment). */
	static final int BUZZ_WAIT = 3;
	/** How far the view sways (degrees) as it sets in, easing off over the concussion's length. */
	static final float DAZE = 3.0F;

	private static boolean was;
	private static int buzzIn = -1;
	private static final MethodHandle DAZE_HANDLE;

	static {
		MethodHandle daze = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				daze = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.ScreenShake"), "daze",
					MethodType.methodType(void.class, float.class, int.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				daze = null;
			}
		}
		DAZE_HANDLE = daze;
	}

	private Concussed() {
	}

	static void register() {
		ClientTickEvents.END_CLIENT_TICK.register(Concussed::tick);
	}

	/** Whether the local player is concussed now. */
	public static boolean now() {
		LocalPlayer player = Minecraft.getInstance().player;
		return player != null && ImpalerGear.CONCUSSION != null && player.hasEffect(ImpalerGear.CONCUSSION);
	}

	/** Whether the local player's ears ring from a blast just now (Deafened). */
	static boolean deaf() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.level != null && com.jaymoskingdoms.fight.combat.Afflictions.clientDeafUntil > minecraft.level.getGameTime();
	}

	/** Whether sounds go muffled by the concussion now: concussed, and not already muffled by deafness. */
	public static boolean muffles() {
		return now() && !deaf();
	}

	/** Whether this sound rings through the muffle: the ringing itself, and the game's own menus and music. */
	public static boolean heardClearly(SoundInstance sound) {
		SoundSource source = sound.getSource();
		return source == SoundSource.MASTER || source == SoundSource.MUSIC || source == SoundSource.UI
			|| ImpalerGear.CONCUSSION_BUZZ != null && sound.getIdentifier().equals(ImpalerGear.CONCUSSION_BUZZ.location());
	}

	private static void tick(Minecraft minecraft) {
		boolean concussed = now();
		if (concussed && !was) {
			buzzIn = BUZZ_WAIT;
			MobEffectInstance effect = minecraft.player.getEffect(ImpalerGear.CONCUSSION);
			if (DAZE_HANDLE != null && effect != null) {
				try {
					DAZE_HANDLE.invoke(DAZE, effect.getDuration());
				} catch (Throwable ignored) {
				}
			}
		}
		if (buzzIn >= 0 && --buzzIn < 0 && concussed && !deaf()) {
			// (deafened already: its whine is the ringing)
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(ImpalerGear.CONCUSSION_BUZZ, 1.0F, 0.6F));
		}
		was = concussed;
	}
}
