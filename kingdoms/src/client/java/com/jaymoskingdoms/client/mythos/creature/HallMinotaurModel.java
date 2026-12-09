package com.jaymoskingdoms.client.mythos.creature;

import com.jaymoskingdoms.beasts.HallMinotaur;
import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.client.mythos.anim.HallMinotaurAnimations;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;

/**
 * The hall minotaur, on Mythos &amp; Mortals' minotaur model and animations (recovered by
 * {@code tools/recover_mythos_models.py}). It stands calm or in its fighting stance, walks, and plays its moves as the
 * server makes them: the two combo swings, the overhead, the shove, the roar, the charge, and the daze after a wall.
 * Dying, it drops its axe (Mythos' second axe part, shown from {@link #AXE_DROP_TICK} of the death animation on).
 */
public class HallMinotaurModel extends RigModel<HallMinotaur> {
	/** Ticks a dying mob lasts before it is removed (vanilla's). */
	private static final float DEATH_TICKS = 20.0F;
	/** Where in its death animation the axe leaves its hand (Mythos' tick of 49). */
	private static final float AXE_DROP_TICK = 11.0F;
	/** How long the daze after a wall lasts (ticks), as the server's. */
	private static final float STUN_TICKS = 60.0F;

	private final ModelPart head, axe, droppedAxe;
	private final KeyframeAnimation idle, walk, stance, comboA, comboB, comboC, push, death, roar, chargeLoop, chargeStun;

	public HallMinotaurModel(ModelPart root) {
		super(root);
		this.head = part("head");
		this.axe = part("axe");
		this.droppedAxe = part("axe2");
		this.idle = bake(HallMinotaurAnimations.IDLE);
		this.walk = bake(HallMinotaurAnimations.WALK);
		this.stance = bake(HallMinotaurAnimations.COMBAT_STANCE);
		this.comboA = bake(HallMinotaurAnimations.COMBO_A);
		this.comboB = bake(HallMinotaurAnimations.COMBO_B);
		this.comboC = bake(HallMinotaurAnimations.COMBO_C);
		this.push = bake(HallMinotaurAnimations.FRONT_PUSH);
		this.death = bake(HallMinotaurAnimations.DEATH);
		this.roar = bake(HallMinotaurAnimations.ALERT_ROAR);
		this.chargeLoop = bake(HallMinotaurAnimations.CHARGE_LOOP);
		this.chargeStun = bake(HallMinotaurAnimations.CHARGE_STUN);
	}

	@Override
	protected void animate(HallMinotaur entity, CreatureRenderState<HallMinotaur> state, float limbSwing, float limbSwingAmount,
		float ageInTicks, float netHeadYaw, float headPitch) {
		this.axe.visible = true;
		this.droppedAxe.visible = false;
		if (entity.deathTime > 0) {
			float progress = Math.min(1.0F, (entity.deathTime + state.partialTick) / DEATH_TICKS);
			CreatureAnim.at(this.death, HallMinotaurAnimations.DEATH, progress, 1.0F);
			boolean dropped = progress * HallMinotaurAnimations.DEATH.lengthInSeconds() * 20.0F >= AXE_DROP_TICK;
			this.axe.visible = !dropped;
			this.droppedAxe.visible = dropped;
			return;
		}
		String action = entity.action();
		float age = entity.actionAge() + state.partialTick;
		if ("running".equals(action)) {
			CreatureAnim.loop(this.chargeLoop, ageInTicks);
			return;
		}
		if ("stunned".equals(action)) {
			CreatureAnim.at(this.chargeStun, HallMinotaurAnimations.CHARGE_STUN, age / STUN_TICKS, 1.0F);
			return;
		}
		float moving = Math.min(1.0F, limbSwingAmount * 3.0F);
		this.walk.applyWalk(limbSwing, limbSwingAmount, 2.0F, 2.5F);
		CreatureAnim.loop(entity.hostile() ? this.stance : this.idle, ageInTicks, 1.0F, 1.0F - moving);
		if (action != null) {
			switch (action) {
				case "swing_1" -> once(this.comboA, HallMinotaurAnimations.COMBO_A, age);
				case "swing_2" -> once(this.comboB, HallMinotaurAnimations.COMBO_B, age);
				case "slam" -> once(this.comboC, HallMinotaurAnimations.COMBO_C, age);
				case "shove" -> once(this.push, HallMinotaurAnimations.FRONT_PUSH, age);
				case "roar" -> once(this.roar, HallMinotaurAnimations.ALERT_ROAR, age);
				default -> {
				}
			}
		}
		look(this.head, netHeadYaw, headPitch, 40.0F, 25.0F);
	}

	/** A one-off move, {@code age} ticks in. */
	private static void once(KeyframeAnimation animation, AnimationDefinition definition, float age) {
		CreatureAnim.at(animation, definition, age / (definition.lengthInSeconds() * 20.0F), 1.0F);
	}
}
