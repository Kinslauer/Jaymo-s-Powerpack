package com.jaymospowers.client;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.baubles.Baubles;
import com.jaymospowers.baubles.WornSpyglass;
import com.jaymospowers.client.freerun.FreerunClient;
import com.jaymospowers.freerun.Slide;
import com.jaymospowers.power.web.WebParkour;
import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * (0.20.74) Andy: "shift + left alt should make you zoom". Holding Sneak and the Dodge key (Left Alt) together zooms
 * as well, until Alt is let go (0.20.98: letting go of Shift first keeps it); {@code DodgeClient} doesn't dodge on Alt while Sneak is down. Alt alone still rolls,
 * except with a fishing line out ({@link #lineOut}): then Alt alone zooms.
 * <p>Kept from the old double-tap gesture: no zoom from Sneak while clinging to a wall or hanging from a bar (Sneak lets go
 * there) nor until {@link #CLING_SETTLE} ticks after, none from Web's double-Sneak yank, and none in a slide (a held
 * Sneak in a fast run is the slide's).
 * <p>The zoom is our own, not OK Zoomer's. Andy's clip (2026-11-28) showed OK Zoomer turned on by its Zoom key (the HUD
 * blown up past the screen edges, its "zoomed interface") while the world's field of view never narrowed: something in
 * the pack after OK Zoomer's own change to {@code Camera#calculateFov} put the plain field of view back. So the zoom
 * here is applied to the field of view the camera's projection is built from ({@code ZoomFovMixin}): it eases in over {@link #EASE_TICKS} to
 * {@link #ZOOM} times and out again the same way, and the mouse turns slower by the same amount while it's on
 * ({@code ZoomMouseMixin}), as OK Zoomer's did. OK Zoomer's own key (unbound by {@code KeyConflicts}) is left alone.
 * the fight's dash, on the same Left Alt, stays still for the zoom ({@link #ownsAlt}).
 * <p>Andy, 2026-12-01: "can you make the spyglass a bauble? that way when you zoom you get the spyglass instead?" A
 * spyglass worn as a bauble (amulet or charm slot) turns the zoom into the spyglass's own view ({@link #spyglass}): the
 * spyglass's {@link #SPYGLASS_ZOOM} times, quick to come up, its sounds, and the game's own spyglass overlay, hidden
 * hands and slow mouse, because the local player counts as scoping meanwhile ({@code WornSpyglassMixin}). Whether a
 * spyglass is worn is read when the zoom starts. Others see it raised to the eye ({@code WornSpyglass}).
 */
public final class SneakZoom {
	/** After a cling or bar hang, ticks on the ground before Sneak taps zoom again. */
	private static final int CLING_SETTLE = 10;
	/** How far the view zooms in (the field of view is divided by this), OK Zoomer's default. */
	static final float ZOOM = 4.0F;
	/** Ticks the zoom takes to ease in, and out (OK Zoomer's default transition length). */
	static final float EASE_TICKS = 8.0F;
	/** How far a worn spyglass zooms in: the spyglass's own (its field of view is a tenth). */
	static final float SPYGLASS_ZOOM = 10.0F;
	/** Ticks a worn spyglass's view takes to come up, and go: about as quick as raising a spyglass. */
	static final float SPYGLASS_EASE_TICKS = 2.0F;

	private static int held;
	private static boolean afterCling;
	private static int groundedAfterCling;
	/** The zoom is Shift + Alt's: it ends when Alt is let go. */
	private static boolean zooming;
	/** How far in the zoom is (0 out, 1 all the way in), now and a tick ago, before easing. */
	private static float progress, progressOld;
	/** Why the last held Shift + Alt didn't zoom, already put in the log (null: nothing to say). */
	private static @Nullable String told;
	/** This hold's full zoom is already in the log ({@link #noteFov}). */
	private static boolean noted;
	/** This zoom is through a worn spyglass (read as it starts; kept until the view is all the way out). */
	private static boolean glass;

	/** How far in the plain zoom goes, now and a tick ago: eased, as the nanite visor's steps change it while you're zoomed. */
	private static float times = ZOOM, timesOld = ZOOM;
	/** The field of view the world was last drawn with (degrees), for what has to point at places in it. */
	private static float drawnFov = 70.0F;

	private SneakZoom() {
	}

	public static void init() {
		ClientTickEvents.END_CLIENT_TICK.register(SneakZoom::tick);
	}

	/**
	 * Sneak is held: its mapping, or its key read off the keyboard itself (the way {@code DodgeClient#keyDown} reads Alt),
	 * so a mapping something has let go of between key events still counts.
	 */
	public static boolean sneakDown(Minecraft minecraft) {
		KeyMapping sneak = minecraft.options.keyShift;
		if (sneak.isDown()) {
			return true;
		}
		InputConstants.Key bound = KeyMappingHelper.getBoundKeyOf(sneak);
		return HeldKeys.down(bound);
	}

	/**
	 * Alt is the zoom's just now, not a dash or a roll: Sneak is held with it, a fishing line is out, or the view is zoomed
	 * in already ({@link #zoomed}) (the fight's dash, on the same key, holds off then; {@code ClientCombatMixin}).
	 */
	public static boolean ownsAlt() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer player = minecraft.player;
		return player != null && (sneakDown(minecraft) || lineOut(player) || zoomed(player));
	}

	/**
	 * (Andy, 2026-12-01: "dash should not fire when zoomed") Any zoom is on, or still easing out: our Shift + Alt zoom, a
	 * spyglass to the eye, a gun aimed down its sights or scope (TaCZ), the scouter's scan lens, or OK Zoomer's or Camera
	 * Utils' zoom on (OK Zoomer's toggle too). No dash, roll or dive comes of Alt then ({@code DodgeClient}, and the fight's dash through
	 * {@link #ownsAlt}).
	 */
	public static boolean zoomed(LocalPlayer player) {
		return zooming || progress > 0.0F || progressOld > 0.0F || player.isScoping()
			|| com.jaymospowers.client.armory.GunHandling.aimingDownSights(player)
			|| com.jaymospowers.client.power.zfighter.ZFighterScanClient.zooming()
			|| otherZoomKeyDown(Minecraft.getInstance());
	}

	/** Other mods' zoom keys, found by name once the options are loaded (null: not looked for yet). */
	private static KeyMapping @Nullable [] otherZoomKeys;

	/** OK Zoomer's {@code Zoom#isZooming} (null: not looked up yet, or OK Zoomer isn't loaded). */
	private static java.lang.invoke.@Nullable MethodHandle okZoomerZooming;
	private static boolean okZoomerLooked;

	/**
	 * (Andy, 2026-12-01: "detect it") OK Zoomer's zoom is on, however its key is set (hold, toggle or persistent): asked of
	 * its own {@code page.langeweile.ok_zoomer.zoom.Zoom#isZooming}, by reflection, so the pack runs without it.
	 */
	private static boolean okZoomerZooming() {
		if (!okZoomerLooked) {
			okZoomerLooked = true;
			try {
				okZoomerZooming = java.lang.invoke.MethodHandles.publicLookup().findStatic(Class.forName("page.langeweile.ok_zoomer.zoom.Zoom"),
					"isZooming", java.lang.invoke.MethodType.methodType(boolean.class));
			} catch (ReflectiveOperationException | LinkageError e) {
				okZoomerZooming = null;
			}
		}
		java.lang.invoke.MethodHandle zooming = okZoomerZooming;
		if (zooming == null) {
			return false;
		}
		try {
			return (boolean) zooming.invokeExact();
		} catch (Throwable e) {
			return false;
		}
	}

	/** OK Zoomer's zoom is on (any key mode), or OK Zoomer's or Camera Utils' zoom key is held. */
	private static boolean otherZoomKeyDown(Minecraft minecraft) {
		if (okZoomerZooming()) {
			return true;
		}
		KeyMapping[] keys = otherZoomKeys;
		if (keys == null) {
			if (minecraft.options == null) {
				return false;
			}
			java.util.List<KeyMapping> found = new java.util.ArrayList<>();
			for (KeyMapping key : minecraft.options.keyMappings) {
				String name = key.getName();
				if ("key.ok_zoomer.zoom".equals(name) || "key.camerautils.zoom".equals(name)) {
					found.add(key);
				}
			}
			keys = otherZoomKeys = found.toArray(new KeyMapping[0]);
		}
		for (KeyMapping key : keys) {
			if (key.isDown()) {
				return true;
			}
		}
		return false;
	}

	/**
	 * What the field of view is multiplied by for the zoom this frame (1 with no zoom): eased in and out, so the view
	 * glides rather than jumps.
	 */
	public static float fovFactor(float partialTicks) {
		float shown = Mth.lerp(partialTicks, progressOld, progress);
		if (shown <= 0.0F) {
			return 1.0F;
		}
		// smoothstep: slow at both ends
		float eased = shown * shown * (3.0F - 2.0F * shown);
		// (a brass eyepiece with its lens down zooms further: client.implant.EyepieceClient)
		return 1.0F / Mth.lerp(eased, 1.0F, glass ? SPYGLASS_ZOOM
			: com.jaymospowers.client.implant.EyepieceClient.lensDown() ? com.jaymospowers.client.implant.EyepieceClient.ZOOM
			: Mth.lerp(partialTicks, timesOld, times));
	}

	/**
	 * The zoom is held and is through a worn spyglass: the local player counts as scoping ({@code WornSpyglassMixin}), so
	 * the game draws the spyglass's overlay, hides the hands and slows the mouse, as with one raised in hand.
	 */
	public static boolean spyglass() {
		return zooming && glass;
	}

	/** Tells the server the worn spyglass went up to the eye or down, so others see it held up ({@code WornSpyglass}). */
	private static void raise(boolean up) {
		if (ClientPlayNetworking.canSend(WornSpyglass.Raise.TYPE)) {
			ClientPlayNetworking.send(new WornSpyglass.Raise(up));
		}
	}

	/** Zoomed in with our own zoom, not through a worn spyglass (the nanite visor's steps and rangefinder: {@code VisorZoom}). */
	public static boolean plainZoom() {
		return zooming && !glass;
	}

	/** How far in our own zoom is, 0 to 1 (0 through a worn spyglass). */
	public static float plainAmount() {
		return glass ? 0.0F : Mth.lerp(partialTicks(), progressOld, progress);
	}

	/** The field of view the world was last drawn with (degrees). */
	public static float drawnFov() {
		return drawnFov;
	}

	/** How far in the plain zoom should go: the nanite visor's pick with the suit's helmet on, or {@link #ZOOM}. */
	private static float wantedTimes() {
		return com.jaymospowers.client.power.nanite.look.VisorZoom.ours() ? com.jaymospowers.client.power.nanite.look.VisorZoom.level() : ZOOM;
	}

	/** This frame's share of the way to the next tick (for {@code ZoomFovMixin}). */
	public static float partialTicks() {
		return Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
	}

	/**
	 * From {@code ZoomFovMixin}: the field of view the camera worked out ({@code in}) and the one its projection is built
	 * from ({@code out}). Once a hold, when fully zoomed, the log says both ("Zoom: ..."), so a zoom that still doesn't show
	 * in play can be told apart from one that never started.
	 */
	public static void noteFov(float in, float out) {
		drawnFov = out;
		if (!zooming) {
			noted = false;
		} else if (!noted && progress >= 1.0F && progressOld >= 1.0F) {
			noted = true;
			JaymosPowers.LOGGER.info("Zoom: fully in, the camera's field of view {} drawn at {} (x{})", in, out, glass ? SPYGLASS_ZOOM : times);
		}
	}

	/** What the mouse's turning is multiplied by while zoomed (1 with no zoom): slower the further in the view is. */
	public static float turnFactor() {
		// a worn spyglass's view is slowed by the game's own scoping turn instead (MouseHandler)
		return glass ? 1.0F : fovFactor(1.0F);
	}

	private static void tick(Minecraft minecraft) {
		boolean was = zooming;
		tickZoom(minecraft);
		LocalPlayer player = minecraft.player;
		if (zooming && !was) {
			glass = player != null && Baubles.wears(player, Items.SPYGLASS);
			if (glass) {
				player.playSound(SoundEvents.SPYGLASS_USE, 1.0F, 1.0F);
				raise(true);
			}
		} else if (!zooming && was && glass) {
			if (player != null) {
				player.playSound(SoundEvents.SPYGLASS_STOP_USING, 1.0F, 1.0F);
			}
			raise(false);
		}
		timesOld = times;
		times = progress <= 0.0F ? wantedTimes() : Mth.lerp(0.4F, times, wantedTimes());
		if (progress <= 0.0F) {
			timesOld = times;
		}
		float step = 1.0F / (glass ? SPYGLASS_EASE_TICKS : EASE_TICKS);
		progressOld = progress;
		progress = zooming ? Math.min(1.0F, progress + step) : Math.max(0.0F, progress - step);
		if (!zooming && progress <= 0.0F && progressOld <= 0.0F) {
			glass = false;
		}
	}

	private static void tickZoom(Minecraft minecraft) {
		LocalPlayer player = minecraft.player;
		boolean sneak = sneakDown(minecraft);
		if (player == null || minecraft.gui.screen() != null || UltimateCinematic.filming()) {
			held = 0;
			zooming = false;
			return;
		}
		Integer move = player.getAttached(WebParkour.MOVE);
		if (move != null && WebParkour.kind(move) == WebParkour.CLING || FreerunClient.holding()) {
			afterCling = true;
			groundedAfterCling = 0;
		} else if (afterCling && (player.onGround() || player.isInWater()) && ++groundedAfterCling >= CLING_SETTLE) {
			afterCling = false;
		}
		boolean blocked = afterCling || player.hasAttached(Slide.SLIDING) || FreerunClient.active()
			// double Sneak with two webs on small things is Web's yank, not a zoom
			|| player.tickCount - com.jaymospowers.client.power.web.WebSwing.reelReadyTick <= 1;
		if (blocked) {
			if (!sneak || !com.jaymospowers.client.stamina.DodgeClient.keyDown()) {
				told = null;
			} else {
				tell(afterCling ? "just off a wall or bar" : player.hasAttached(Slide.SLIDING) || FreerunClient.active() ? "in a freerun move"
					: "a web yank");
			}
			held = sneak ? held + 1 : 0;
			zooming = false;
			return;
		}
		held = sneak ? held + 1 : 0;
		boolean alt = com.jaymospowers.client.stamina.DodgeClient.keyDown();
		if (zooming) {
			// (0.20.98) Andy: "releasing shift shouldnt stop your zoom but alt does": Shift + Alt's zoom lasts while Alt is
			// held, Shift or not
			if (!alt) {
				zooming = false;
			}
		} else if (sneak && alt || alt && lineOut(player)) {
			// (0.20.74) Shift + Left Alt zooms too, for as long as both are held (Alt with Shift down doesn't dodge);
			// (Andy, 2026-11-26) with a fishing line out, Alt alone zooms, and DodgeClient throws no dash or roll
			zooming = true;
		}
		if (zooming || !(sneak && alt)) {
			told = null;
		}
	}

	/**
	 * (Andy, 2026-11-26: "make alt zoom alone when the line is out, so you dont do the dash or cancel the cast") A fishing
	 * line is out: Alt alone is the zoom then, not a dodge ({@code DodgeClient} skips the press).
	 */
	public static boolean lineOut(LocalPlayer player) {
		return player.fishing != null && !player.fishing.isRemoved();
	}

	/** Shift + Alt is held and no zoom comes of it: the log says why, once a hold. */
	private static void tell(String why) {
		if (!why.equals(told)) {
			told = why;
			JaymosPowers.LOGGER.info("Zoom: Shift + Alt held but no zoom ({})", why);
		}
	}
}
