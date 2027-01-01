package com.jaymoskingdoms.client.creatures;

import com.jaymoskingdoms.client.glowwood.CreatureAnim;
import com.jaymoskingdoms.client.glowwood.CreatureRenderState;
import com.jaymoskingdoms.client.glowwood.RigModel;
import com.jaymoskingdoms.client.mythos.anim.PeakHarpyAnimations;
import com.jaymoskingdoms.client.wings.WingMoves;
import com.jaymoskingdoms.creatures.Harpy;
import java.util.HashMap;
import java.util.Set;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * The harpy of the sea cliffs, on the peak harpy's body and animations (Mythos &amp; Mortals'). It stands with its wings shut,
 * stretching them now and then, and sings with its head up; fighting, it lifts them wide to warn and beats them as it strikes,
 * and it flutters down a fall.
 */
final class HarpyModel extends RigModel<Harpy> {
	/** Ticks a dying mob lasts before it is removed (vanilla's). */
	private static final float DEATH_TICKS = 20.0F;
	private static final Set<String> WINGS = Set.of("arm", "arm2", "wing", "wing2");
	/** Fighting, how far open it holds its wings on the ground, and how much further a strike throws them. */
	private static final float WARN = 0.7F, STRIKE = 0.3F;
	/** Ticks to raise its wings and to shut them, to leave the ground and to settle on it, and to lift its head to sing. */
	private static final float RAISE = 8.0F, SHUT = 16.0F, RISE = 4.0F, SETTLE = 8.0F, SING = 14.0F;
	/** Singing: how far up its head is, how wide its mouth opens (pixels), and how quickly it moves through the song. */
	private static final float SING_HEAD = 0.32F, SING_JAW = 1.9F, SONG = 0.17F;

	private static final WingMoves.Ease AIR = new WingMoves.Ease(), OPEN = new WingMoves.Ease(), SINGING = new WingMoves.Ease();

	private final ModelPart head, jaw;
	private final KeyframeAnimation stand, standWings, walk, flutter, flutterWings, fly, deathGround, deathFalling;

	HarpyModel(ModelPart root) {
		super(root);
		this.head = part("head");
		this.jaw = part("jaw");
		this.stand = bake(only(PeakHarpyAnimations.IDLE_GROUND, false));
		this.standWings = bake(only(PeakHarpyAnimations.IDLE_GROUND, true));
		this.walk = bake(PeakHarpyAnimations.WALK);
		this.flutter = bake(PeakHarpyAnimations.IDLE_FLY);
		this.flutterWings = bake(only(PeakHarpyAnimations.IDLE_FLY, true));
		this.fly = bake(PeakHarpyAnimations.FLY_SPRINT);
		this.deathGround = bake(PeakHarpyAnimations.DEATH_GROUND);
		this.deathFalling = bake(PeakHarpyAnimations.DEATH_FALLING);
	}

	/** An animation's wings alone, or the rest of it without them. */
	private static AnimationDefinition only(AnimationDefinition whole, boolean wings) {
		var parts = new HashMap<>(whole.boneAnimations());
		parts.keySet().removeIf(part -> WINGS.contains(part) != wings);
		return new AnimationDefinition(whole.lengthInSeconds(), whole.looping(), parts);
	}

	@Override
	protected void animate(Harpy entity, CreatureRenderState<Harpy> state, float limbSwing, float limbSwingAmount, float ageInTicks, float netHeadYaw,
		float headPitch) {
		boolean ground = entity.onGround() || entity.isInWater() || entity.isPassenger();
		if (entity.deathTime > 0) {
			if (ground) {
				CreatureAnim.at(this.deathGround, PeakHarpyAnimations.DEATH_GROUND, (entity.deathTime + state.partialTick) / DEATH_TICKS, 1.0F);
			} else {
				CreatureAnim.loop(this.deathFalling, ageInTicks);
			}
			return;
		}
		int id = entity.getId(), look = entity.look();
		float air = WingMoves.smooth(AIR.to(id, ageInTicks, ground ? 0.0F : 1.0F, RISE, SETTLE));
		float moving = (float)Math.min(1.0, entity.getDeltaMovement().horizontalDistance() / 0.3);
		float walking = Math.min(1.0F, limbSwingAmount * 3.0F), strike = Mth.sin(entity.getSwingAnimation(state.partialTick) * Mth.PI);
		float open = WingMoves.smooth(OPEN.to(id, ageInTicks, look == Harpy.FIGHTING ? 1.0F : 0.0F, RAISE, SHUT)) * WARN;
		float stretch = look == Harpy.PERCHED && walking < 0.1F ? WingMoves.stretch(id, ageInTicks) : 0.0F;
		open = Math.min(1.0F, Math.max(open, stretch) + STRIKE * strike) * (1.0F - air);

		CreatureAnim.loop(this.flutter, ageInTicks, 1.0F, air * (1.0F - moving));
		CreatureAnim.loop(this.fly, ageInTicks, 1.0F, air * moving);
		this.walk.applyWalk(limbSwing, limbSwingAmount * (1.0F - air), 2.0F, 2.5F);
		CreatureAnim.loop(this.stand, ageInTicks, 1.0F, (1.0F - walking) * (1.0F - air));
		CreatureAnim.loop(this.standWings, ageInTicks, 1.0F, (1.0F - walking) * (1.0F - air) * (1.0F - open));
		CreatureAnim.loop(this.flutterWings, ageInTicks, 1.0F, open);

		look(this.head, netHeadYaw, headPitch, 45.0F, 30.0F);
		float song = WingMoves.smooth(SINGING.to(id, ageInTicks, look == Harpy.SINGING ? 1.0F : 0.0F, SING, SING));
		if (song > 0.0F) {
			// two slow waves that never quite meet, so the song has no beat to it
			float note = 0.5F + 0.3F * Mth.sin(ageInTicks * SONG) + 0.2F * Mth.sin(ageInTicks * SONG * 2.7F);
			this.head.xRot -= song * (SING_HEAD + 0.06F * note);
			this.head.zRot += song * 0.08F * Mth.sin(ageInTicks * SONG * 0.4F);
			this.jaw.y += song * SING_JAW * note;
		}
	}
}
