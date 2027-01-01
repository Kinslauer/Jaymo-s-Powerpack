package com.jaymospowers.client.armory;

import com.jaymospowers.armory.TwinGuns;
import com.jaymospowers.armory.TaczGuns;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * A pistol held out in the one hand, seen from outside (Andy, 2026-12-18: "rework the model so it is smaller and fits in
 * one hand, right now the third person model holds it with two"): TaCZ's own third-person holds bring both arms up to
 * every gun, so this one, registered with TaCZ's {@code ThirdPersonManager} by the name our gunpack's pistols ask for
 * ({@code third_person_animation}, tools/gen_tacz_flintlocks.py), raises only the gun arm, out along the look, and
 * leaves the other at the side. Players and NPCs alike: TaCZ poses any humanoid holding one of its guns.
 * <p>
 * A brace, a pistol in each hand (Andy: "make sure you can still dual wield", "for modern guns too"), raises both arms,
 * each pistol out in its own hand, whatever hold the pistols' own displays ask for ({@code client/mixin/tacz/TaczTwinHoldMixin}): TaCZ would draw the off hand's gun stowed on the body instead, so {@code client/mixin/tacz/TaczOffhandPistolMixin}
 * stops that and {@code client/mixin/tacz/TaczTwinPistolHandMixin} draws it in the hand ({@link #brace}).
 */
public final class TaczOneHand {
	/** The name our pistols' displays give their third-person hold. */
	public static final String NAME = "jaymospowers_one_hand";
	/** The gun arm at rest: raised this far (radians, from hanging) and turned this far in toward the body's middle. */
	private static final float HOLD_PITCH = 1.5F, HOLD_IN = 0.1F;
	/** Aimed: raised level with the eye line, straight ahead. */
	private static final float AIM_PITCH = (float)(Math.PI / 2.0), AIM_IN = 0.0F;

	/** A brace canted, crouching: each pistol rolled in this far (radians). */
	private static final float CANT = (float) Math.toRadians(TwinGunsView.CANT);

	/** A brace's left pistol is being drawn in the hand ({@code TaczTwinLeftGunMixin}). */
	public static boolean drawingLeft;
	/** A shot throws the arm up this far (radians), over this long (ms), highest a fifth of the way through. */
	private static final float JUMP = 0.35F, JUMP_MS = 260.0F, JUMP_TOP = 0.2F;
	/** Honeycomb's crossed pistols: each arm this far across, one this far over the other (radians). */
	private static final float CROSS = 0.6F, CROSS_OVER = 0.1F;
	/** When each shooter's right and left hand last fired (ms), and whether the left hand's shot was the last. */
	private static final Map<LivingEntity, long[]> SHOTS = new WeakHashMap<>();

	private TaczOneHand() {
	}

	private static boolean looked, lookedReload;
	private static @Nullable Method holdName, stopAll, operatorOf, reloadState, stateType, reloading;

	/**
	 * Whether {@code who} holds a gun our way (a pistol whose display asks for {@link #NAME}, or a brace), so TaCZ's animation
	 * is stopped for our hold. Reloading is left to TaCZ's animation: it needs both hands.
	 */
	public static boolean ours(LivingEntity who, Object display) {
		if (!looked) {
			looked = true;
			try {
				stopAll = Class.forName("com.tacz.guns.compat.playeranimator.PlayerAnimatorCompat").getMethod("stopAllAnimation", LivingEntity.class);
				holdName = display.getClass().getMethod("getThirdPersonAnimation");
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				holdName = null;
				com.jaymospowers.JaymosPowers.LOGGER.warn("TaCZ's own animation holds our pistols from outside: {}", e.toString());
			}
		}
		if (holdName == null || stopAll == null) {
			return false;
		}
		again(who);
		mirror(who);
		try {
			if (!brace(who.getMainHandItem(), who.getOffhandItem()) && !NAME.equals(holdName.invoke(display))) {
				return false;
			}
			if (reloading(who)) {
				return false;
			}
			stopAll.invoke(null, who);
			return true;
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** When each player's last reload began (ms). */
	private static final Map<LivingEntity, Long> RELOADS = new WeakHashMap<>();
	/** TaCZ says a gun is being reloaded this long (ms) after the reload begins, at most: until then its animation would be stopped by our hold. */
	private static final long RELOAD_SOON = 600L;

	/** TaCZ's reload event, on this side: its animation from outside starts now. */
	static void startedReload(Object event) {
		try {
			if ("CLIENT".equals(String.valueOf(event.getClass().getMethod("getLogicalSide").invoke(event)))
				&& event.getClass().getMethod("getEntity").invoke(event) instanceof LivingEntity who) {
				RELOADS.put(who, Util.getMillis());
				PLAYED.put(who, Util.getMillis());
				if (replay == null) {
					clientSide = event.getClass().getMethod("getLogicalSide").invoke(event);
					Class<?> manager = Class.forName("com.tacz.guns.compat.playeranimator.animation.AnimationManager");
					reloads = manager.getConstructor().newInstance();
					reloadEvent = event.getClass().getConstructor(LivingEntity.class, ItemStack.class, clientSide.getClass());
					replay = manager.getMethod("onReload", event.getClass());
				}
			}
		} catch (ReflectiveOperationException e) {
			// our hold stays up through it
		}
	}

	/** TaCZ plays its reload from outside once, 2.4 seconds: a longer one of ours plays it again after this long (ms: it won't begin again before it's over), until this little is left. */
	private static final long AGAIN = 2450L, NEARLY = 400L;
	/** When each player's outside reload last began to play (ms). */
	private static final Map<LivingEntity, Long> PLAYED = new WeakHashMap<>();
	private static @Nullable Object clientSide, reloads;
	private static java.lang.reflect.@Nullable Constructor<?> reloadEvent;
	private static @Nullable Method replay;

	/** Who has TaCZ's animations turned left for right now. */
	private static final java.util.Set<LivingEntity> MIRRORED = java.util.Collections.newSetFromMap(new WeakHashMap<>());

	/** As {@code who}'s right hand loads the left one's pistol, the animation that has it the other way about is mirrored. */
	private static void mirror(LivingEntity who) {
		boolean traded = TwinGuns.traded(who);
		if (traded == MIRRORED.contains(who) || !(who instanceof net.minecraft.world.entity.Avatar avatar)) {
			return;
		}
		if (traded) {
			MIRRORED.add(who);
		} else {
			MIRRORED.remove(who);
		}
		try {
			TwinMirror.set(avatar, traded);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			com.jaymospowers.JaymosPowers.LOGGER.debug("Couldn't mirror a TaCZ animation: {}", e.toString());
		}
	}

	/** {@code who}'s hands stay at work through a reload longer than TaCZ's animation of it. */
	private static void again(LivingEntity who) {
		Long played = PLAYED.get(who);
		long now = Util.getMillis();
		if (played == null || now - played < AGAIN) {
			return;
		}
		PLAYED.remove(who);
		ItemStack gun = who.getMainHandItem();
		if (replay == null || reloadEvent == null || !reloading(who) || TaczGuns.flintlockName(gun).isEmpty() && !brace(gun, who.getOffhandItem())) {
			return;
		}
		try {
			Object state = reloadState == null || operatorOf == null ? null : reloadState.invoke(operatorOf.invoke(null, who));
			// (the count is to the ball going in; what's left after it is counted again)
			if (state != null && state.getClass().getMethod("getCountDown").invoke(state) instanceof Long left
				&& (left > NEARLY || String.valueOf(state.getClass().getMethod("getStateType").invoke(state)).endsWith("FEEDING"))) {
				replay.invoke(reloads, reloadEvent.newInstance(who, gun, clientSide));
				PLAYED.put(who, now);
			}
		} catch (ReflectiveOperationException | RuntimeException e) {
			// it plays the once
		}
	}

	/** How far {@code who} is through loading a long gun lying down (0 to 1, {@code TaczReloadPace.PRONE}), or NaN when they aren't. */
	public static float passing(@Nullable Object who) {
		if (!(who instanceof LivingEntity living) || !reloading(living) || !com.jaymospowers.armory.TaczReloadPace.ramrodLyingDown(living)) {
			return Float.NaN;
		}
		Long began = RELOADS.get(living);
		return began == null ? Float.NaN : Mth.clamp((Util.getMillis() - began) / (1000.0F * com.jaymospowers.armory.TaczReloadPace.lyingSeconds(living)), 0.0F, 1.0F);
	}

	/** One stroke of the ramrod, lying down (seconds). */
	private static final float RAM = 1.1F;

	/** Lying down, where the free hand is in its strokes up and down the barrel while {@code who} reloads: -1 to 1, or NaN when they aren't. */
	public static float ramming(@Nullable Object who) {
		if (!(who instanceof LivingEntity living) || !reloading(living)) {
			return Float.NaN;
		}
		Long began = RELOADS.get(living);
		return Mth.sin((Util.getMillis() - (began == null ? 0L : began)) % (long) (RAM * 1000.0F) / (RAM * 1000.0F) * Mth.TWO_PI);
	}

	/** Whether {@code who} is reloading a TaCZ gun. */
	public static boolean reloading(LivingEntity who) {
		Long began = RELOADS.get(who);
		if (began != null && Util.getMillis() - began < RELOAD_SOON) {
			return true;
		}
		if (!lookedReload) {
			lookedReload = true;
			try {
				Class<?> operator = Class.forName("com.tacz.guns.api.entity.IGunOperator");
				operatorOf = operator.getMethod("fromLivingEntity", LivingEntity.class);
				reloadState = operator.getMethod("getSynReloadState");
				stateType = reloadState.getReturnType().getMethod("getStateType");
				reloading = stateType.getReturnType().getMethod("isReloading");
			} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
				reloading = null;
				com.jaymospowers.JaymosPowers.LOGGER.warn("Can't tell when a TaCZ gun is reloading: {}", e.toString());
			}
		}
		if (operatorOf == null || reloadState == null || stateType == null || reloading == null) {
			return false;
		}
		try {
			return (boolean) reloading.invoke(stateType.invoke(reloadState.invoke(operatorOf.invoke(null, who))));
		} catch (ReflectiveOperationException | RuntimeException e) {
			return false;
		}
	}

	/** {@code who} fired, seen from outside: that arm jumps. {@code left} null: not told which, so a brace's take turns. */
	static void fired(LivingEntity who, @Nullable Boolean left) {
		long[] at = SHOTS.computeIfAbsent(who, w -> new long[3]);
		boolean off = left != null ? left : brace(who.getMainHandItem(), who.getOffhandItem()) && at[2] == 0L;
		// (a left-handed shooter's main gun is in the left)
		boolean leftArm = off != (who.getMainArm() == HumanoidArm.LEFT);
		at[leftArm ? 1 : 0] = Util.getMillis();
		at[2] = off ? 1L : 0L;
	}

	/** How far {@code who}'s arm is up from its last shot (radians). */
	private static float jump(long @Nullable [] at, int arm) {
		if (at == null || at[arm] == 0L) {
			return 0.0F;
		}
		float t = (Util.getMillis() - at[arm]) / JUMP_MS;
		return t >= 1.0F ? 0.0F : JUMP * (t < JUMP_TOP ? t / JUMP_TOP : Mth.square((1.0F - t) / (1.0F - JUMP_TOP)));
	}

	/** How far {@code who}'s left or right arm is up from its last shot (radians), for a pose of our own. */
	public static float jump(@Nullable Object who, boolean left) {
		return who instanceof LivingEntity living ? jump(SHOTS.get(living), left ? 1 : 0) : 0.0F;
	}

	public static void register() {
		if (!TaczGuns.LOADED) {
			return;
		}
		try {
			Class<?> anim = Class.forName("com.tacz.guns.api.client.other.IThirdPersonAnimation");
			Class<?> manager = Class.forName("com.tacz.guns.api.client.other.ThirdPersonManager");
			Object hold = Proxy.newProxyInstance(TaczOneHand.class.getClassLoader(), new Class<?>[] {anim}, HANDLER);
			manager.getMethod("register", String.class, anim).invoke(null, NAME, hold);
		} catch (ReflectiveOperationException | LinkageError | RuntimeException e) {
			// (without it TaCZ falls back to its default two-handed hold)
			com.jaymospowers.JaymosPowers.LOGGER.warn("Couldn't give TaCZ our one-handed pistol hold: {}", e.toString());
		}
	}

	/** TaCZ calls {@code animateGunHold(entity, rightArm, leftArm, body, head)} and {@code animateGunAim(..., progress)}. */
	private static final InvocationHandler HANDLER = (proxy, method, args) -> switch (method.getName()) {
		case "animateGunHold" -> {
			pose(args, 0.0F);
			yield null;
		}
		case "animateGunAim" -> {
			pose(args, args.length > 5 && args[5] instanceof Float f ? f : 1.0F);
			yield null;
		}
		case "hashCode" -> System.identityHashCode(proxy);
		case "equals" -> proxy == args[0];
		case "toString" -> NAME;
		default -> null;
	};

	private static void pose(Object[] args, float aim) {
		if (args == null || args.length < 5 || !(args[0] instanceof LivingEntity who) || !(args[1] instanceof ModelPart right)
			|| !(args[2] instanceof ModelPart left) || !(args[4] instanceof ModelPart head)) {
			return;
		}
		float pitch = Mth.lerp(aim, HOLD_PITCH, AIM_PITCH);
		float in = Mth.lerp(aim, HOLD_IN, AIM_IN);
		// (TaCZ puts the gun in the main hand: a left-handed shooter holds it out in the left)
		boolean leftMain = who.getMainArm() == HumanoidArm.LEFT;
		boolean twin = brace(who.getMainHandItem(), who.getOffhandItem());
		long[] shots = SHOTS.get(who);
		if (leftMain || twin) {
			left.xRot = head.xRot - pitch - jump(shots, 1);
			left.yRot = head.yRot + in;
			left.zRot = twin && who.isCrouching() ? CANT : 0.0F;
		}
		if (!leftMain || twin) {
			right.xRot = head.xRot - pitch - jump(shots, 0);
			right.yRot = head.yRot - in;
			right.zRot = twin && who.isCrouching() ? -CANT : 0.0F;
		}
		if (twin && who instanceof net.minecraft.world.entity.player.Player player
			&& com.jaymospowers.power.arsenal.ArsenalFarMoves.pose(player) == com.jaymospowers.power.arsenal.ArsenalFarMoves.HONEYCOMB) {
			// Honeycomb: the arms cross, the right over the left
			right.yRot = head.yRot - CROSS;
			left.yRot = head.yRot + CROSS;
			right.xRot -= CROSS_OVER;
			left.xRot += CROSS_OVER;
		}
	}

	/** A brace: a TaCZ pistol in each hand, ours or the future's ({@link TwinGuns}). */
	public static boolean brace(ItemStack main, ItemStack off) {
		return TwinGuns.brace(main, off);
	}
}
