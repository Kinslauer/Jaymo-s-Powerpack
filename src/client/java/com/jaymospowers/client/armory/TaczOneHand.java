package com.jaymospowers.client.armory;

import com.jaymospowers.armory.TwinGuns;
import com.jaymospowers.armory.TaczGuns;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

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

	private TaczOneHand() {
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
		if (leftMain || twin) {
			left.xRot = head.xRot - pitch;
			left.yRot = head.yRot + in;
			left.zRot = 0.0F;
		}
		if (!leftMain || twin) {
			right.xRot = head.xRot - pitch;
			right.yRot = head.yRot - in;
			right.zRot = 0.0F;
		}
	}

	/** A brace: a TaCZ pistol in each hand, ours or the future's ({@link TwinGuns}). */
	public static boolean brace(ItemStack main, ItemStack off) {
		return TwinGuns.brace(main, off);
	}
}
