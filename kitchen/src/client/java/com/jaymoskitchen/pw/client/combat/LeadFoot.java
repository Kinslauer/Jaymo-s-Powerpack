package com.jaymoskitchen.pw.client.combat;

import com.jaymoskitchen.pw.client.power.wind.CombatAnimCompat;
import java.util.Map;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Avatar;
import org.jspecify.annotations.Nullable;

/**
 * The lead foot (Andy picked it from the Hellish Quart list, 2026-12-12: "each weapon's string swings get L-foot and
 * R-foot versions; a passing cut switches which comes next"). Every swing's clip keys its own legs; with the other foot
 * leading, the legs are drawn swapped, each one where the other foot's clip put its partner, so every swing of every
 * weapon has both versions without a second clip. A passing cut, a swing begun while walking or running forward,
 * brings the back foot through, so it and the swings after it lead with the other foot. A while without swinging puts
 * the clips' own foot back in front.
 *
 * <p>In Vanilla+ the swings of combat mode (their clips on the Fiery layer, {@link FieryCombatClient}) count as well as
 * Better Combat's own.
 *
 * <p>Only drawn: nothing on the server knows the lead, so the reach and timing of a swing don't change. Each client
 * works it out from what it sees of the swinger (the swing starting and the step under it).
 */
public final class LeadFoot {
	/** The other foot leads this swing: the legs are drawn swapped. */
	private static final RenderStateDataKey<Boolean> KEY = RenderStateDataKey.create(() -> "jaymoskitchen:lead_foot");
	/** Blocks a tick forward along the facing that make a swing a passing cut. */
	static final double PASSING = 0.09;
	/** Ticks without a swing before the clips' own foot leads again. */
	static final int FORGET = 100;

	private static final class Lead {
		@Nullable Object swing;
		float ticks;
		boolean swapped;
		int lastSwing;
	}

	private static final Map<Avatar, Lead> LEADS = new WeakHashMap<>();

	private LeadFoot() {
	}

	/** From the avatar renderer's {@code extractRenderState}: whether the other foot leads the swing drawn. */
	public static void extract(Avatar entity, AvatarRenderState state) {
		Object swing = null;
		float ticks = 0.0F;
		CombatAnimCompat.Attack attack = CombatAnimCompat.attack(entity);
		if (attack != null) {
			swing = attack.id() + "/" + attack.name() + "/" + attack.mirrored();
			ticks = attack.ticks();
		} else {
			FieryCombatClient.Clip clip = FieryCombatClient.clip(entity);
			if (clip != null && clip.group().equals(FieryCombatClient.SWING)) {
				// a combat mode swing: each one keyed by when it began
				swing = clip.id() + "@" + clip.key() + "/" + clip.mirror();
			}
		}
		Lead lead = LEADS.get(entity);
		if (swing == null) {
			if (lead != null) {
				lead.swing = null;
				if (entity.tickCount - lead.lastSwing > FORGET) {
					LEADS.remove(entity);
				}
			}
			state.setData(KEY, null);
			return;
		}
		if (lead == null) {
			lead = new Lead();
			LEADS.put(entity, lead);
		}
		if (!swing.equals(lead.swing) || ticks < lead.ticks) {
			// a new swing
			if (entity.tickCount - lead.lastSwing > FORGET) {
				lead.swapped = false;
			}
			if (passing(entity)) {
				lead.swapped = !lead.swapped;
			}
		}
		lead.swing = swing;
		lead.ticks = ticks;
		lead.lastSwing = entity.tickCount;
		state.setData(KEY, lead.swapped ? Boolean.TRUE : null);
	}

	/** Stepping forward, on the ground, as the swing starts. */
	static boolean passing(Avatar entity) {
		if (!entity.onGround()) {
			return false;
		}
		double dx = entity.getX() - entity.xo;
		double dz = entity.getZ() - entity.zo;
		float yaw = entity.getYRot() * Mth.DEG_TO_RAD;
		double forward = -Mth.sin(yaw) * dx + Mth.cos(yaw) * dz;
		return forward > PASSING;
	}

	/** Right after the model animates (the swing's own legs laid): the other foot in front. */
	public static void applyModel(Model<?> model, Object renderState) {
		if (!(renderState instanceof AvatarRenderState state) || !(model instanceof HumanoidModel<?> h)
			|| !Boolean.TRUE.equals(state.getData(KEY))) {
			return;
		}
		swap(h.rightLeg, h.leftLeg);
	}

	/** Each leg where its partner was, mirrored across the body. */
	static void swap(ModelPart right, ModelPart left) {
		float x = right.x, y = right.y, z = right.z, xRot = right.xRot, yRot = right.yRot, zRot = right.zRot;
		right.x = -left.x;
		right.y = left.y;
		right.z = left.z;
		right.xRot = left.xRot;
		right.yRot = -left.yRot;
		right.zRot = -left.zRot;
		left.x = -x;
		left.y = y;
		left.z = z;
		left.xRot = xRot;
		left.yRot = -yRot;
		left.zRot = -zRot;
	}
}
