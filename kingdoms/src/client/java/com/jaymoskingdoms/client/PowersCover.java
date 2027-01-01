package com.jaymoskingdoms.client;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.world.entity.player.Player;

/**
 * (0.7.81) What Jaymo's Powers covers on a player just now (its {@code BodyCover}: a costume, the symbiote's suit), read
 * by reflection when Powers is loaded, so a heritage's look doesn't poke through or flicker against it: under a mask or
 * the suit no glowing eyes, fangs or face marks; under a hood or helmet no antennae or head fins; under the suit or a
 * costume no arm fins. Without Powers nothing is ever covered.
 */
final class PowersCover {
	private static final MethodHandle HEAD, FACE, BODY, COSTUME;
	/** Jaymo's Powers' {@code NaniteBody.atWork(Player)}: a nanite form, the suit or a nano tool in use. */
	private static final MethodHandle AT_WORK;
	/** Jaymo's Powers' {@code BackpackClient.worn(AvatarRenderState)}: drawn with a backpack on. */
	private static final MethodHandle BACKPACK;

	static {
		MethodHandle head = null, face = null, body = null, costume = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				Class<?> cover = Class.forName("com.jaymospowers.client.BodyCover");
				MethodType type = MethodType.methodType(boolean.class, Object.class);
				MethodHandles.Lookup lookup = MethodHandles.publicLookup();
				head = lookup.findStatic(cover, "head", type);
				face = lookup.findStatic(cover, "face", type);
				body = lookup.findStatic(cover, "body", type);
				costume = lookup.findStatic(cover, "costume", type);
			} catch (ReflectiveOperationException | LinkageError e) {
				head = face = body = costume = null;
			}
		}
		HEAD = head;
		MethodHandle atWork = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				atWork = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.nanite.NaniteBody"), "atWork",
					MethodType.methodType(boolean.class, Player.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				atWork = null;
			}
		}
		AT_WORK = atWork;
		MethodHandle backpack = null;
		if (FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			try {
				backpack = MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.client.backpack.BackpackClient"), "worn",
					MethodType.methodType(boolean.class, AvatarRenderState.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				backpack = null;
			}
		}
		BACKPACK = backpack;
		FACE = face;
		BODY = body;
		COSTUME = costume;
	}

	private PowersCover() {
	}

	/** Whether the head and hair are covered (a mask over the whole head, a hood, the symbiote). */
	static boolean head(Object state) {
		return ask(HEAD, state);
	}

	/** Whether the face is covered (a mask that hides who you are, the symbiote). */
	static boolean face(Object state) {
		return ask(FACE, state);
	}

	/** Whether the body and limbs are covered (a costume, the symbiote). */
	static boolean body(Object state) {
		return ask(BODY, state);
	}

	/** Whether what covers the body is a worn costume (not the symbiote's suit): the harness's metal and mail go on over it. */
	static boolean costume(Object state) {
		return ask(COSTUME, state);
	}

	/** (Andy's nanite pick B6) Whether {@code player}'s nanites are at work just now (the Swarm's seam light shows). */
	static boolean nanitesAtWork(Player player) {
		if (AT_WORK == null) {
			return false;
		}
		try {
			return (boolean)AT_WORK.invokeExact(player);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether the one {@code state} draws has a backpack on its back. */
	static boolean backpack(Object state) {
		if (BACKPACK == null || !(state instanceof AvatarRenderState avatar)) {
			return false;
		}
		try {
			return (boolean)BACKPACK.invokeExact(avatar);
		} catch (Throwable e) {
			return false;
		}
	}

	private static boolean ask(MethodHandle handle, Object state) {
		if (handle == null) {
			return false;
		}
		try {
			return (boolean)handle.invokeExact(state);
		} catch (Throwable e) {
			return false;
		}
	}
}
