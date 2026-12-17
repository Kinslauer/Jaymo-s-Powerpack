package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.gritshell.OldTurtle;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;

/** The old turtle, on the Gritshell mod's first turtle model (MIT, art by Rofoo): a slow walk and its one bite. */
public class OldTurtleModel extends RigModel<OldTurtle> {
	private final ModelPart head;
	private final KeyframeAnimation walk, attack;

	public OldTurtleModel(ModelPart root) {
		super(root);
		this.head = part("bone3");
		this.walk = bake(OldTurtleAnims.WALK);
		this.attack = bake(OldTurtleAnims.ATTACK);
	}

	@Override
	protected void animate(OldTurtle entity, CreatureRenderState<OldTurtle> state, float limbSwing, float limbSwingAmount,
		float ageInTicks, float netHeadYaw, float headPitch) {
		// The mod walked it at eight times the clip's speed: the clip is a slow 4.3 s loop.
		this.walk.applyWalk(limbSwing, limbSwingAmount, 8.0F, 2.5F);
		if ("attack".equals(entity.action())) {
			float age = entity.actionAge() + state.partialTick;
			CreatureAnim.at(this.attack, OldTurtleAnims.ATTACK, age / (OldTurtleAnims.ATTACK.lengthInSeconds() * 20.0F), 1.0F);
		}
		look(this.head, netHeadYaw, headPitch, 35.0F, 20.0F);
	}
}
