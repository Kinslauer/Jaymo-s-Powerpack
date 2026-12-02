package com.jaymospowers.client.combat;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.combat.Seize;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.phys.Vec3;

/**
 * The grapple ({@link Seize}), drawn for everyone, as Gravity's Lift reaches: the hands go out at the foe as the grab
 * winds up (both for a person's size or bigger, one for anything smaller), and hold it once caught, straining. Winding a
 * punch draws the main fist back while the other hand keeps hold; winding a throw or heaving up a slam takes both arms up
 * over the shoulder; the springs ({@link PoseBlend}) carry the arms through when it lets go.
 */
public final class GrapplePose {
	/** How far the reach turns the chest (radians at the most) and leans into it. */
	static final float BODY_TURN = 0.3F, BODY_TURN_MAX = 0.45F, LEAN = 0.1F;
	/** The hands' spread inward (radians), the strain's size and beat. */
	static final float SPREAD = 0.14F, STRAIN = 0.025F, STRAIN_BEAT = 1.7F;
	/** The punch's fist drawn back (arm pitch, radians, - is forward), the throw's and slam's arms up over the head. */
	static final float FIST_BACK = 0.35F, OVERHEAD = -Mth.PI + 0.35F;
	/** The free arm out for balance with one hand on it. */
	static final float FREE_ARM = -0.35F, FREE_OUT = 0.25F;
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("grapple");

	private GrapplePose() {
	}

	public static void applyModel(Model<?> model, Object state) {
		if (!(state instanceof AvatarRenderState avatar) || !(model instanceof HumanoidModel<?> humanoid)) {
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null) {
			return;
		}
		Entity self = minecraft.level.getEntity(avatar.id);
		Seize.Grab grab = self == null ? null : self.getAttached(Seize.GRAB);
		Entity foe = grab == null ? null : minecraft.level.getEntity(grab.target());
		boolean on = foe != null && avatar.deathTime <= 0.0F;
		PoseBlend.Track track = BLEND.track(avatar.id, on);
		if (track == null) {
			return;
		}
		if (!on) {
			track.apply(humanoid, null);
			return;
		}
		float partial = avatar.ageInTicks - (float) Math.floor(avatar.ageInTicks);
		float now = minecraft.level.getGameTime() + partial;
		// how far out the hands are: growing through the charge, full once caught
		float reach = grab.phase() == Seize.CHARGE ? Mth.clamp((now - grab.since()) / Seize.CHARGE_TICKS, 0.0F, 1.0F) : 1.0F;
		reach = 1.0F - (1.0F - reach) * (1.0F - reach);
		boolean right = avatar.mainArm != HumanoidArm.LEFT;
		float side = right ? 1.0F : -1.0F;
		Vec3 shoulder = self.position().add(0.0, self.getBbHeight() * 0.8, 0.0);
		Vec3 to = foe.getBoundingBox().getCenter().add(0.0, foe.getBbHeight() * 0.25, 0.0).subtract(shoulder);
		double horizontal = Math.sqrt(to.x * to.x + to.z * to.z);
		float yaw = (float) (Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
		float aimY = Mth.wrapDegrees(yaw - avatar.bodyRot) * Mth.DEG_TO_RAD;
		float pitchDown = (float) -Mth.atan2(to.y, horizontal);
		PoseBlend.Frame f = new PoseBlend.Frame(humanoid);
		float turn = Mth.clamp(aimY * BODY_TURN, -BODY_TURN_MAX, BODY_TURN_MAX);
		float lean = LEAN * reach;
		f.set(PoseBlend.HIP_YAW, turn);
		f.set(PoseBlend.HIP_PITCH, lean);
		int mainArm = right ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, offArm = right ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		float rest = f.vanilla(mainArm);
		float out = -Mth.HALF_PI + pitchDown - lean;
		float mainX = Mth.lerp(reach, rest, out), offX = Mth.lerp(reach, f.vanilla(offArm), out);
		float wound = grab.wind() == Seize.WIND_NONE ? 0.0F : Mth.clamp((now - grab.windSince()) / Seize.WIND_TICKS, 0.0F, 1.0F);
		float heave = 0.0F;
		if (grab.phase() == Seize.SLAM) {
			heave = Mth.clamp((now - grab.since()) / Seize.SLAM_LIFT_TICKS, 0.0F, 1.0F);
		} else if (grab.wind() == Seize.WIND_THROW) {
			heave = wound * 0.8F;
		}
		if (grab.wind() == Seize.WIND_ATTACK && grab.phase() == Seize.HOLD) {
			// the fist drawn back, the other hand still on it
			mainX = Mth.lerp(Math.min(1.0F, wound * 1.5F), mainX, FIST_BACK);
		}
		mainX = Mth.lerp(heave, mainX, OVERHEAD);
		offX = Mth.lerp(heave, offX, OVERHEAD);
		f.set(mainArm, mainX, (aimY - turn - side * SPREAD) * reach, 0.0F);
		f.shake(mainArm, Mth.sin(avatar.ageInTicks * STRAIN_BEAT) * STRAIN * reach);
		if (grab.both()) {
			f.set(offArm, offX, (aimY - turn + side * SPREAD) * reach, 0.0F);
			f.shake(offArm, -Mth.sin(avatar.ageInTicks * STRAIN_BEAT) * STRAIN * reach);
		} else {
			f.mix(offArm, FREE_ARM, 0.0F, -side * FREE_OUT, reach);
		}
		f.add(PoseBlend.HEAD, -lean);
		f.add(PoseBlend.HEAD + 1, -turn);
		track.apply(humanoid, f);
	}
}
