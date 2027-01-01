package com.jaymospowers.client.power.web;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;

/**
 * First-person Model (tr7zw), if it's installed: it draws your own body in first person, so Living Armor's tendrils
 * render from {@link WebTendrilLayer} with it (it hides no layer unless its player sets {@code hiddenLayers}). Its
 * API is reached by reflection, so it isn't a compile dependency: {@code FirstPersonAPI.isEnabled()} (it can be toggled
 * with a key) and {@code isRenderingPlayer()}.
 */
public final class FirstPersonCompat {
	private static final boolean LOADED = FabricLoader.getInstance().isModLoaded("firstperson");
	private static final String API = "dev.tr7zw.firstperson.api.FirstPersonAPI";
	private static final String STATE_ACCESS = "dev.tr7zw.firstperson.access.LivingEntityRenderStateAccess";
	private static final String ACTIVATION = "dev.tr7zw.firstperson.api.ActivationHandler";
	private static MethodHandle enabled;
	private static boolean looked;
	private static Class<?> stateAccess;
	private static MethodHandle hideLeftArm;
	private static MethodHandle hideRightArm;
	private static boolean lookedArms;
	private static MethodHandle cameraEntity;
	private static boolean lookedCamera;
	private static MethodHandle vanillaHands;
	private static boolean lookedHands;

	private FirstPersonCompat() {
	}

	public static boolean loaded() {
		return LOADED;
	}

	/**
	 * (0.18.12) Andy: "the logout screen shouldn't render the player's body". Last World Panorama shoots six first-person
	 * views from where you stand as you leave a world (the title screen's panorama after), and First-person Model drew
	 * your body into them. This hands it an {@code ActivationHandler} that turns it off while the camera is panoramic
	 * (vanilla's {@code Camera.enablePanoramicMode}, which that mod's shots and vanilla's panorama screenshot both use).
	 */
	public static void hideInPanoramas() {
		if (!LOADED) {
			return;
		}
		try {
			Class<?> handler = Class.forName(ACTIVATION);
			Object prevent = Proxy.newProxyInstance(handler.getClassLoader(), new Class<?>[] {handler}, (proxy, method, args) -> switch (method.getName()) {
				case "preventFirstperson" -> panoramic();
				case "hashCode" -> System.identityHashCode(proxy);
				case "equals" -> proxy == args[0];
				case "toString" -> "JaymosPowers panorama handler";
				default -> null;
			});
			MethodHandles.publicLookup().findStatic(Class.forName(API), "registerPlayerHandler", MethodType.methodType(void.class, Object.class))
				.invoke(prevent);
		} catch (Throwable e) {
			// its API moved: the body may show in the panorama, nothing worse
		}
	}

	/** Lying on your back, the body it draws goes under your chin ({@link com.jaymospowers.client.CrawlPose#supineBodyOffset}). */
	public static void placeOnBack() {
		if (!LOADED) {
			return;
		}
		try {
			Class<?> handler = Class.forName("dev.tr7zw.firstperson.api.PlayerOffsetHandler");
			Object place = Proxy.newProxyInstance(handler.getClassLoader(), new Class<?>[] {handler}, (proxy, method, args) -> switch (method.getName()) {
				case "applyOffset" -> args[0] instanceof net.minecraft.world.entity.player.Player player && args[1] instanceof Float partial
					? com.jaymospowers.client.CrawlPose.supineBodyOffset(player, partial, (net.minecraft.world.phys.Vec3) args[3]) : args[3];
				case "hashCode" -> System.identityHashCode(proxy);
				case "equals" -> proxy == args[0];
				case "toString" -> "JaymosPowers lying body handler";
				default -> null;
			});
			MethodHandles.publicLookup().findStatic(Class.forName(API), "registerPlayerHandler", MethodType.methodType(void.class, Object.class))
				.invoke(place);
		} catch (Throwable e) {
			// its API moved: the body lies a little far ahead on the back, nothing worse
		}
	}

	private static boolean panoramic() {
		Minecraft minecraft = Minecraft.getInstance();
		return minecraft.gameRenderer != null && minecraft.gameRenderer.mainCamera().isPanoramicMode();
	}

	/**
	 * (0.19.45) {@code state} is your own body being drawn in first person by First-person Model (its
	 * {@code LivingEntityRenderStateAccess.isCameraEntity}, set only while it draws the camera's player from inside), so
	 * {@code FirstPersonTrim} can cut the top of the torso off it.
	 */
	public static boolean isCameraBody(Object state) {
		if (!LOADED || state == null) {
			return false;
		}
		if (!lookedCamera) {
			lookedCamera = true;
			try {
				Class<?> access = Class.forName(STATE_ACCESS);
				cameraEntity = MethodHandles.publicLookup().findVirtual(access, "isCameraEntity", MethodType.methodType(boolean.class))
					.asType(MethodType.methodType(boolean.class, Object.class));
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				cameraEntity = null;
			}
		}
		if (cameraEntity == null || !Minecraft.getInstance().options.getCameraType().isFirstPerson()) {
			return false;
		}
		try {
			return (boolean)cameraEntity.invokeExact(state);
		} catch (ClassCastException e) {
			// not a living thing's state
			return false;
		} catch (Throwable e) {
			cameraEntity = null;
			return false;
		}
	}

	/** Your own body (and so its tendrils) is being drawn in first person right now, by First-person Model. */
	public static boolean bodyShown() {
		if (!LOADED) {
			return false;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (!minecraft.options.getCameraType().isFirstPerson()) {
			return false;
		}
		if (!looked) {
			looked = true;
			try {
				enabled = MethodHandles.publicLookup().findStatic(Class.forName(API), "isEnabled", MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				enabled = null;
			}
		}
		if (enabled == null) {
			// it's there but its API moved: assume it's drawing the body (its default)
			return true;
		}
		try {
			return (boolean)enabled.invokeExact();
		} catch (Throwable e) {
			return true;
		}
	}

	/**
	 * Whether First-person Model draws the vanilla first-person hands over your body right now (its
	 * {@code LogicHandler.showVanillaHands()}: its vanilla-hands setting, the items on its list such as TaCZ's gun and the
	 * musket, and our riding and spear answers). While it doesn't, it cancels every vanilla hand it is asked to draw, so
	 * any first-person hand still drawn came by another route. True when it isn't there or its API moved (nothing hidden).
	 */
	public static boolean vanillaHandsShown() {
		if (!LOADED) {
			return true;
		}
		if (!lookedHands) {
			lookedHands = true;
			try {
				Class<?> core = Class.forName("dev.tr7zw.firstperson.FirstPersonModelCore");
				Object instance = core.getField("instance").get(null);
				Object logic = core.getMethod("getLogicHandler").invoke(instance);
				vanillaHands = MethodHandles.publicLookup().findVirtual(logic.getClass(), "showVanillaHands", MethodType.methodType(boolean.class))
					.bindTo(logic);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				vanillaHands = null;
			}
		}
		if (vanillaHands == null) {
			return true;
		}
		try {
			return (boolean)vanillaHands.invokeExact();
		} catch (Throwable e) {
			vanillaHands = null;
			return true;
		}
	}

	/**
	 * Undoes First-person Model hiding your body's arms (it does while it shows the vanilla hands instead, holding an item
	 * or with its vanilla hands mode on), so a move that poses them shows on the body; called before the body is
	 * submitted, as its arm and held-item rendering read these flags then. Its {@code LivingEntityRenderStateAccess},
	 * by reflection.
	 */
	public static void showArms(Object state) {
		setArmsHidden(state, false);
	}

	/** (0.18.88) The other way: First-person Model hides your body's arms, for a move that draws its own first-person hands. */
	public static void hideArms(Object state) {
		setArmsHidden(state, true);
	}

	private static void setArmsHidden(Object state, boolean hidden) {
		if (!LOADED) {
			return;
		}
		if (!lookedArms) {
			lookedArms = true;
			try {
				stateAccess = Class.forName(STATE_ACCESS);
				MethodType set = MethodType.methodType(void.class, boolean.class);
				hideLeftArm = MethodHandles.publicLookup().findVirtual(stateAccess, "setHideLeftArm", set);
				hideRightArm = MethodHandles.publicLookup().findVirtual(stateAccess, "setHideRightArm", set);
			} catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
				stateAccess = null;
			}
		}
		if (stateAccess == null || !stateAccess.isInstance(state)) {
			return;
		}
		try {
			hideLeftArm.invoke(state, hidden);
			hideRightArm.invoke(state, hidden);
		} catch (Throwable e) {
			stateAccess = null;
		}
	}
}
