package com.jaymospowers.client.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.armory.TwinGuns;
import com.jaymospowers.power.arsenal.ArsenalFarMoves;
import com.jaymospowers.core.Kneel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Optional;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

/**
 * The left hand's pistol in your own view, when you hold one in each ({@link TwinGuns#brace}). TaCZ (GPL-3.0, optional,
 * nothing of it copied) draws only the main hand's gun in first person, so its own drawing is asked for a second time here,
 * mirrored to the left: the gun, its arm (the right arm mirrored is a left one), its sway and its flash.
 * <p>
 * A gun's model and its moves are one shared thing to TaCZ, and two pistols alike would kick together. So the left one is
 * drawn from a copy of its own ({@link #copyOf}), handed over in place of the shared one only while it's being drawn
 * ({@link #drawing}, {@code client/mixin/tacz/TaczTwinDisplayMixin}). The muzzle flash and the shake after a shot are one
 * for every gun as well: the left hand's own are put in their place meanwhile, and the right hand's put back after.
 */
public final class TwinGunsView {
	/**
	 * Aimed, TaCZ brings a gun's sights to the middle of the view; each of the two stays this far out to its own side of that and
	 * below it (blocks), so neither's sights are looked down.
	 */
	private static final float AIM_OUT = 0.13F, AIM_DOWN = 0.05F;
	/**
	 * Crouching, each is rolled in toward the other. From the hip that's TaCZ's own crouch ({@link #tick} gives the left one the
	 * same), which it drops as you aim: then this roll takes over (degrees), eased over about this many ticks.
	 */
	static final float CANT = 28.0F, CANT_TICKS = 4.0F;
	private static float cant, cantBefore;
	/** Honeycomb: the grips come in this far (blocks), turned in this much (degrees), one over the other (blocks), over this many ticks. */
	static final float CROSS_IN = 0.08F, CROSS_TURN = 24.0F, CROSS_OVER = 0.03F, CROSS_TICKS = 3.0F;
	private static float cross, crossBefore;
	/** The pose was pushed for the gun being drawn ({@link #hold}). */
	private static boolean held;

	/** The left pistol's own copy of its look, the shared one it was made from, and whether that failed. */
	private static @Nullable Object copy;
	private static @Nullable Object shared;
	private static boolean drawing;
	private static boolean broken;

	/** The fields of the flash and the shake TaCZ keeps one of, and the left hand's own values for them. */
	private static Field @Nullable [] shot;
	private static Object @Nullable [] leftShot;
	private static @Nullable Vector3f muzzle;

	private static @Nullable Method getGunDisplay, create, stateMachine, trigger, initialized, exit, needReInit, tryInit, renderFirstPerson,
		operatorOf, aiming, refitOpening, onShoot;
	private static @Nullable Field displayId, display;

	private TwinGunsView() {
	}

	private static boolean look(Object renderer) {
		if (renderFirstPerson != null || broken) {
			return !broken;
		}
		try {
			Class<?> instance = Class.forName("com.tacz.guns.client.resource.GunDisplayInstance");
			getGunDisplay = Class.forName("com.tacz.guns.api.TimelessAPI").getMethod("getGunDisplay", ItemStack.class);
			display = instance.getDeclaredField("display");
			displayId = instance.getDeclaredField("displayId");
			display.setAccessible(true);
			displayId.setAccessible(true);
			create = instance.getMethod("create", Identifier.class, display.getType());
			stateMachine = instance.getMethod("getAnimationStateMachine");
			Class<?> machine = Class.forName("com.tacz.guns.api.client.animation.statemachine.AnimationStateMachine");
			trigger = machine.getMethod("trigger", String.class);
			initialized = machine.getMethod("isInitialized");
			exit = machine.getMethod("exit");
			Class<?> wrapper = renderer.getClass();
			needReInit = wrapper.getMethod("needReInit", ItemStack.class);
			tryInit = wrapper.getMethod("tryInit", ItemStack.class, Player.class, float.class);
			Class<?> operator = Class.forName("com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator");
			operatorOf = operator.getMethod("fromLocalPlayer", LocalPlayer.class);
			aiming = operator.getMethod("getClientAimingProgress", float.class);
			refitOpening = Class.forName("com.tacz.guns.client.animation.screen.RefitTransform").getMethod("getOpeningProgress");
			muzzle = (Vector3f) wrapper.getField("muzzleRenderOffset").get(null);
			Class<?> flash = Class.forName("com.tacz.guns.client.model.functional.MuzzleFlashRender");
			onShoot = flash.getMethod("onShoot");
			Field[] fields = {
				Class.forName("com.tacz.guns.client.event.FirstPersonRenderGunEvent").getDeclaredField("shootTimeStamp"),
				flash.getDeclaredField("shootTimeStamp"), flash.getDeclaredField("muzzleFlashStartMark"),
				flash.getDeclaredField("muzzleFlashRandomRotate"), flash.getDeclaredField("muzzleFlashNormal"), flash.getDeclaredField("muzzleFlashPose")};
			for (Field field : fields) {
				field.setAccessible(true);
			}
			shot = fields;
			leftShot = new Object[] {-1L, -1L, false, 0.0F, null, null};
			for (Method method : wrapper.getMethods()) {
				if (method.getName().equals("renderFirstPerson") && method.getParameterCount() == 7 && !method.isBridge()) {
					renderFirstPerson = method;
				}
			}
			broken = renderFirstPerson == null;
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			JaymosPowers.LOGGER.warn("Couldn't reach TaCZ to draw the left hand's pistol: {}", e.toString());
			broken = true;
		}
		return !broken;
	}

	/** The look TaCZ should use for {@code gun} just now: the left hand's copy while that's being drawn, else null for its own. */
	public static @Nullable Object standIn(ItemStack gun) {
		return drawing ? copy : null;
	}

	/** The left hand's own copy of {@code gun}'s look, made when the gun changes, or null when it has none. */
	private static @Nullable Object copyOf(ItemStack gun) throws ReflectiveOperationException {
		Object now = ((Optional<?>) getGunDisplay.invoke(null, gun)).orElse(null);
		if (now == null) {
			return null;
		}
		if (now != shared || copy == null) {
			putAway();
			copy = create.invoke(null, displayId.get(now), display.get(now));
			shared = now;
		}
		return copy;
	}

	/** No pistol in the left hand any more: the next one is drawn afresh. */
	static void putAway() {
		Object old = copy;
		copy = null;
		shared = null;
		if (old == null) {
			return;
		}
		try {
			Object machine = stateMachine.invoke(old);
			if (machine != null && Boolean.TRUE.equals(initialized.invoke(machine))) {
				exit.invoke(machine);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// it's let go of either way
		}
	}

	/** As one's loaded, the other goes down to the belt this far (blocks), turned muzzle down this far (degrees), over this many ticks. */
	private static final float BELT_DOWN = 0.75F, BELT_TURN = 55.0F, BELT_TICKS = 7.0F;
	/** How far the right and the left hand's are in the belt. */
	private static final float[] BELT = new float[2], BELT_BEFORE = new float[2];
	/** The two have traded hands to load the left one's ({@link TwinGuns#traded}): TaCZ's gun is drawn on the left, and ours on the right. */
	private static boolean traded;

	/** Whether either is in the belt, or nearly: its hand is free, and it can't fire. */
	static boolean sheathed() {
		return BELT[0] > 0.6F || BELT[1] > 0.6F;
	}

	/** Whether the gun being drawn now has the other hand at work on it. */
	public static boolean helped() {
		return !drawing && BELT[traded ? 0 : 1] > 0.6F;
	}

	/** Each tick with one in each hand (or not: they come level at once). */
	static void tick(LocalPlayer player, boolean brace) {
		traded = brace && TwinGuns.traded(player);
		boolean loading = brace && TwinGunsClient.handsFull(player);
		for (int i = 0; i < 2; i++) {
			BELT_BEFORE[i] = BELT[i];
			BELT[i] = !brace ? 0.0F : Mth.clamp(BELT[i] + (loading && (i == 0) == traded ? 1.0F : -1.0F) / BELT_TICKS, 0.0F, 1.0F);
		}
		cantBefore = cant;
		boolean low = brace && !player.isVisuallySwimming() && (player.isCrouching() || Kneel.crouched(player));
		crossBefore = cross;
		cross = !brace ? 0.0F : Mth.clamp(cross + (ArsenalFarMoves.pose(player) == ArsenalFarMoves.HONEYCOMB ? 1.0F : -1.0F) / CROSS_TICKS, 0.0F, 1.0F);
		cant = !brace ? 0.0F : Mth.clamp(cant + (low ? 1.0F : -1.0F) / CANT_TICKS, 0.0F, 1.0F);
		// the left one's own animations are told how you're moving, as TaCZ tells the right one's each tick
		if (!brace || copy == null || stateMachine == null || trigger == null) {
			return;
		}
		try {
			Object machine = stateMachine.invoke(copy);
			if (machine != null && Boolean.TRUE.equals(initialized.invoke(machine))) {
				boolean slow = player.isMovingSlowly();
				trigger.invoke(machine, !slow && player.isSprinting() ? "run"
					: !slow && player.input.getMoveVector().length() > 0.0F ? "walk" : "idle");
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// it holds still
		}
	}

	/**
	 * Right before either pistol is drawn: in toward the middle as you aim, canted as you crouch, and its own shot's jump. The left
	 * one's pose is already mirrored, so all of it goes the other way for that one.
	 */
	public static void hold(LocalPlayer player, PoseStack pose, float partialTick) {
		held = TwinGuns.brace(player);
		if (!held) {
			return;
		}
		pose.pushPose();
		traded = TwinGuns.traded(player);
		if (traded && !drawing) {
			pose.scale(-1.0F, 1.0F, 1.0F);
		}
		float aim = 0.0F;
		if (aiming != null && operatorOf != null) {
			try {
				aim = (float) aiming.invoke(operatorOf.invoke(null, player), partialTick);
			} catch (ReflectiveOperationException | RuntimeException e) {
				// held as from the hip
			}
		}
		int hand = drawing != traded ? 1 : 0;
		float b = Mth.lerp(partialTick, BELT_BEFORE[hand], BELT[hand]);
		if (b > 0.0F) {
			b = b * b * (3.0F - 2.0F * b);
			pose.translate(GunHandling.GRIP_X, GunHandling.GRIP_Y - BELT_DOWN * b, GunHandling.GRIP_Z);
			pose.rotateDegrees(Axis.XP, -BELT_TURN * b);
			pose.translate(-GunHandling.GRIP_X, -GunHandling.GRIP_Y, -GunHandling.GRIP_Z);
		}
		pose.translate(AIM_OUT * aim, -AIM_DOWN * aim, 0.0F);
		float x0 = Mth.lerp(partialTick, crossBefore, cross);
		if (x0 > 0.0F) {
			x0 = x0 * x0 * (3.0F - 2.0F * x0);
			pose.translate(-CROSS_IN * (1.0F - aim) * x0, (drawing ? -CROSS_OVER : CROSS_OVER) * x0, 0.0F);
			float x = GunHandling.GRIP_X * (1.0F - aim);
			pose.translate(x, GunHandling.GRIP_Y, GunHandling.GRIP_Z);
			pose.rotateDegrees(Axis.YP, CROSS_TURN * x0);
			pose.translate(-x, -GunHandling.GRIP_Y, -GunHandling.GRIP_Z);
		}
		GunHandling.jump(pose, drawing, partialTick);
		float c = Mth.lerp(partialTick, cantBefore, cant) * aim;
		if (c > 0.0F) {
			c = c * c * (3.0F - 2.0F * c);
			// (about its grip: out to the side from the hip, near the middle aimed)
			float x = GunHandling.GRIP_X * (1.0F - aim), y = GunHandling.GRIP_Y;
			pose.translate(x, y, 0.0F);
			pose.rotateDegrees(Axis.ZP, CANT * c);
			pose.translate(-x, -y, 0.0F);
		}
	}

	/** The pistol {@link #hold} was for has been drawn. */
	public static void letGo(PoseStack pose) {
		if (held) {
			held = false;
			pose.popPose();
		}
	}

	/** The left hand's pistol fired: it kicks, shakes and flashes by itself, and your view with it. */
	static void fired(LocalPlayer player, ItemStack gun) {
		GunHandling.offShot(player, gun);
		leftFires();
	}

	/** A shot of yours the server made with one hand (Honeycomb's): that gun kicks and flashes, your view stays put. */
	static void firedForYou(ItemStack gun, boolean off) {
		GunHandling.jumped(gun, off);
		if (off) {
			leftFires();
			return;
		}
		if (shot == null || getGunDisplay == null) {
			return;
		}
		try {
			Object now = ((Optional<?>) getGunDisplay.invoke(null, gun)).orElse(null);
			Object machine = now == null ? null : stateMachine.invoke(now);
			if (machine != null && Boolean.TRUE.equals(initialized.invoke(machine))) {
				trigger.invoke(machine, "shoot");
			}
			onShoot.invoke(null);
			shot[0].set(null, System.currentTimeMillis());
		} catch (ReflectiveOperationException | RuntimeException e) {
			// a shot with no kick
		}
	}

	private static void leftFires() {
		if (copy == null || shot == null) {
			return;
		}
		try {
			Object machine = stateMachine.invoke(copy);
			if (machine != null && Boolean.TRUE.equals(initialized.invoke(machine))) {
				trigger.invoke(machine, "shoot");
			}
			Object[] right = trade(leftShot);
			onShoot.invoke(null);
			shot[0].set(null, System.currentTimeMillis());
			leftShot = trade(right);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// a shot with no kick
		}
	}

	/** Puts {@code values} in the shared flash and shake, and gives back what was there. */
	private static Object[] trade(Object[] values) throws IllegalAccessException {
		Object[] was = new Object[shot.length];
		for (int i = 0; i < was.length; i++) {
			was[i] = shot[i].get(null);
			// (no flash seen yet on this hand: the other's place will do till its own first one is worked out)
			if (values[i] != null) {
				shot[i].set(null, values[i]);
			}
		}
		return was;
	}

	/** TaCZ has just drawn the right hand's gun with {@code renderer}: draw the left hand's. */
	public static void afterRight(Object renderer, LocalPlayer player, PoseStack pose, Object buffers, int light, float partialTick) {
		int hand = traded ? 0 : 1;
		if (drawing || BELT[hand] >= 1.0F && BELT_BEFORE[hand] >= 1.0F || !TwinGuns.brace(player) || !look(renderer)) {
			return;
		}
		ItemStack gun = player.getOffhandItem();
		Object[] right = null;
		Vector3f rightMuzzle = new Vector3f(muzzle);
		pose.pushPose();
		try {
			if ((float) refitOpening.invoke(null) != 0.0F || copyOf(gun) == null) {
				return;
			}
			drawing = true;
			if (Boolean.TRUE.equals(needReInit.invoke(renderer, gun))) {
				tryInit.invoke(renderer, gun, player, partialTick);
			}
			right = trade(leftShot);
			if (!traded) {
				pose.scale(-1.0F, 1.0F, 1.0F);
			}
			renderFirstPerson.invoke(renderer, player, gun, ItemDisplayContext.FIRST_PERSON_RIGHT_HAND, pose, buffers, light, partialTick);
		} catch (ReflectiveOperationException | RuntimeException e) {
			Throwable why = e.getCause() == null ? e : e.getCause();
			JaymosPowers.LOGGER.warn("Couldn't draw the left hand's pistol, so it stays hidden", why);
			broken = true;
		} finally {
			drawing = false;
			if (right != null) {
				try {
					leftShot = trade(right);
				} catch (IllegalAccessException e) {
					broken = true;
				}
			}
			muzzle.set(rightMuzzle);
			pose.popPose();
		}
	}
}
