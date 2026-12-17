package com.jaymoskingdoms.client.gritshell;

import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.gritshell.Gritshell;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * The gritshell, on the Gritshell mod's model and animations (MIT, art and animations by Rofoo). It idles, walks or
 * swims, lies hidden in its mud pit, sits, and plays its moves as the server sends them: the two bites, the crush,
 * the roar, the sniff, the climb out of the pit, the going down into its shell, the spin and coming up, the mud
 * spit and the digging down and up. Its shell is left off once it was broken off.
 */
public class GritshellModel extends RigModel<Gritshell> {
	private static final float MAX_ROLL = 0.35F;

	private final ModelPart head, shell, rootPart;
	private final KeyframeAnimation idle, walk, swim, biteLeft, biteRight, spin, crush, roar, sniff, hide, emerge, sit, down,
		spit, up, digDown, buried, digUp;

	public GritshellModel(ModelPart root) {
		super(root);
		this.rootPart = this.root();
		this.head = part("head");
		this.shell = part("shell");
		this.idle = bake(GritshellAnims.IDLE);
		this.walk = bake(GritshellAnims.WALK);
		this.swim = bake(GritshellAnims.SWIM);
		this.biteLeft = bake(GritshellAnims.BITE_LEFT);
		this.biteRight = bake(GritshellAnims.BITE_RIGHT);
		this.spin = bake(GritshellAnims.SPIN);
		this.crush = bake(GritshellAnims.CRUSH);
		this.roar = bake(GritshellAnims.ROAR);
		this.sniff = bake(GritshellAnims.PUKPUK);
		this.hide = bake(GritshellAnims.HIDE);
		this.emerge = bake(GritshellAnims.EMERGE);
		this.sit = bake(GritshellAnims.SIT);
		this.down = bake(GritshellAnims.DOWN);
		this.spit = bake(GritshellAnims.SPIT);
		this.up = bake(GritshellAnims.UP);
		this.digDown = bake(GritshellAnims.DIG_DOWN);
		this.buried = bake(GritshellAnims.BURIED);
		this.digUp = bake(GritshellAnims.DIG_UP);
	}

	@Override
	protected void animate(Gritshell entity, CreatureRenderState<Gritshell> state, float limbSwing, float limbSwingAmount,
		float ageInTicks, float netHeadYaw, float headPitch) {
		this.shell.visible = entity.shelled();
		String action = entity.action();
		float age = entity.actionAge() + state.partialTick;
		if (entity.hidden()) {
			if ("emerge".equals(action)) {
				once(this.emerge, GritshellAnims.EMERGE, age);
			} else {
				CreatureAnim.at(this.hide, GritshellAnims.HIDE, 0.0F, 1.0F);
			}
			return;
		}
		if (action != null) {
			switch (action) {
				case "emerge" -> {
					once(this.emerge, GritshellAnims.EMERGE, age);
					return;
				}
				case "down" -> {
					once(this.down, GritshellAnims.DOWN, age);
					return;
				}
				case "up" -> {
					once(this.up, GritshellAnims.UP, age);
					return;
				}
				case "dig_down" -> {
					once(this.digDown, GritshellAnims.DIG_DOWN, age);
					return;
				}
				case "dig_up" -> {
					once(this.digUp, GritshellAnims.DIG_UP, age);
					return;
				}
				default -> {
				}
			}
		}
		if (entity.spinning()) {
			CreatureAnim.loop(this.spin, ageInTicks);
			return;
		}
		if (entity.buried()) {
			CreatureAnim.loop(this.buried, ageInTicks);
			return;
		}
		boolean water = entity.isInWater();
		float moving = Math.min(1.0F, limbSwingAmount * 3.0F);
		if (water) {
			CreatureAnim.loop(this.swim, ageInTicks, 1.0F, Math.max(0.3F, moving));
		} else {
			this.walk.applyWalk(limbSwing, limbSwingAmount, 2.0F, 2.5F);
		}
		if (entity.sitting()) {
			CreatureAnim.loop(this.sit, ageInTicks);
		} else {
			CreatureAnim.loop(this.idle, ageInTicks, 1.0F, 1.0F - moving);
		}
		if (action != null) {
			switch (action) {
				case "bite_left" -> once(this.biteLeft, GritshellAnims.BITE_LEFT, age);
				case "bite_right" -> once(this.biteRight, GritshellAnims.BITE_RIGHT, age);
				case "crush" -> CreatureAnim.loop(this.crush, age);
				case "roar" -> once(this.roar, GritshellAnims.ROAR, age);
				case "pukpuk" -> once(this.sniff, GritshellAnims.PUKPUK, age);
				case "spit" -> once(this.spit, GritshellAnims.SPIT, age);
				default -> {
				}
			}
		}
		look(this.head, netHeadYaw, headPitch, 35.0F, 20.0F);
		if (water) {
			// Swimming, it pitches with its head and rolls into its turns.
			this.rootPart.xRot += headPitch * Mth.DEG_TO_RAD;
			float target = Mth.clamp((entity.getYRot() - entity.yRotO) * 0.1F, -MAX_ROLL, MAX_ROLL);
			entity.swimRoll += (target - entity.swimRoll) * 0.1F;
			this.rootPart.zRot += entity.swimRoll;
		} else {
			entity.swimRoll = 0.0F;
		}
	}

	/** A one-off move, {@code age} ticks in. */
	private static void once(KeyframeAnimation animation, AnimationDefinition definition, float age) {
		CreatureAnim.at(animation, definition, age / (definition.lengthInSeconds() * 20.0F), 1.0F);
	}
}
