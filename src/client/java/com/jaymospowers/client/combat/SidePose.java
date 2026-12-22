package com.jaymospowers.client.combat;

import com.jaymospowers.client.PoseBlend;
import com.jaymospowers.client.power.wind.CombatAnimCompat;
import com.jaymospowers.combat.Sides;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * The weapon's side shown on the body (Andy's KingdomCome pick s4, 2026-12-18: the side on the body and as a star round
 * the lock's dot). A player flicking sides ({@link Sides}) carries their stance that way, laid over whatever stance they
 * stand in: the shoulders turned and the weapon arm drawn up for a blow from the left or right, both arms up for one from
 * above, the body sunk and the arms low for one from below. Off while they swing or guard. Small and eased; the numbers
 * are a first guess, unplayed. People holding a side showed it the same way (Andy's pick n1) until his pick t3 (2026-12-22):
 * now a person's held wind-up shows where its blow comes from, and they don't lean ({@link #NPC_LEAN}).
 */
public final class SidePose {
	// ===== the knobs ================================================================================================
	/** Left and right: the shoulders turned (the side's shoulder back) and the weapon arm raised. */
	static final float SIDE_YAW = 0.28F, SIDE_ARM = -0.3F;
	/** Up: the weapon arm and the other raised, the body leant back a little. */
	static final float UP_ARM = -0.55F, UP_OTHER = -0.25F, UP_LEAN = -0.06F;
	/** Down: the arms lowered ahead, the body bent and sunk (model pixels). */
	static final float DOWN_ARM = 0.2F, DOWN_LEAN = 0.12F, DOWN_DROP = 0.8F;
	/** How quick it comes and goes. */
	static final float SPEED = 1.2F;
	/** Whether people (not players) lean to their weapon's side too: off since Andy's pick t3 (2026-12-22). */
	static final boolean NPC_LEAN = false;
	// ================================================================================================================

	/** On a fighter's render state: who, the side held ({@link Sides#NONE}: eases out), which hand holds the weapon. */
	public record Held(int id, int side, boolean right) {
	}

	public static final RenderStateDataKey<Held> KEY = RenderStateDataKey.create(() -> "jaymospowers:weapon_side");
	private static final PoseBlend.Channel BLEND = PoseBlend.channel("weapon_side");

	private SidePose() {
	}

	/** From the living renderer's extractRenderState. */
	public static void extract(LivingEntity entity, LivingEntityRenderState state, float partialTicks) {
		int side = Sides.of(entity);
		if (!(entity instanceof Player) && (!NPC_LEAN || side == Sides.NONE && BLEND.peek(entity.getId()) == null)) {
			// (Andy's pick n1 had people show their side too; his pick t3, 2026-12-22, drops it: their swing's own held wind-up
			// shows where a blow comes from, and a lean drawn by a rule could disagree with it)
			state.setData(KEY, null);
			return;
		}
		if (side != Sides.NONE && (!entity.isAlive() || entity.isUsingItem() || entity.isSwinging() || FieryCombatClient.guarding(entity)
			|| CombatAnimCompat.attack(entity) != null)) {
			side = Sides.NONE;
		}
		state.setData(KEY, new Held(entity.getId(), side, entity.getMainArm() == HumanoidArm.RIGHT));
	}

	/** Right after a model is animated. */
	public static void applyModel(Model<?> m, Object s) {
		if (!(m instanceof HumanoidModel<?> h) || !(s instanceof LivingEntityRenderState state)) {
			return;
		}
		Held held = state.getData(KEY);
		if (held == null) {
			return;
		}
		boolean on = Sides.valid(held.side());
		PoseBlend.Track track = BLEND.track(held.id(), on, 0.0F, SPEED);
		if (track == null) {
			return;
		}
		if (!on) {
			track.apply(h, null);
			return;
		}
		int main = held.right() ? PoseBlend.RIGHT_ARM : PoseBlend.LEFT_ARM, other = held.right() ? PoseBlend.LEFT_ARM : PoseBlend.RIGHT_ARM;
		PoseBlend.Frame f = new PoseBlend.Frame(h);
		switch (held.side()) {
			case Sides.UP -> {
				f.add(main, UP_ARM);
				f.add(other, UP_OTHER);
				f.add(PoseBlend.HIP_PITCH, UP_LEAN);
			}
			case Sides.DOWN -> {
				f.add(main, DOWN_ARM);
				f.add(other, DOWN_ARM);
				f.add(PoseBlend.HIP_PITCH, DOWN_LEAN);
				f.add(PoseBlend.DROP, DOWN_DROP);
			}
			default -> {
				// (+ yaw draws the right shoulder back)
				f.add(PoseBlend.HIP_YAW, held.side() == Sides.RIGHT ? SIDE_YAW : -SIDE_YAW);
				f.add(main, SIDE_ARM);
			}
		}
		track.apply(h, f);
	}
}
