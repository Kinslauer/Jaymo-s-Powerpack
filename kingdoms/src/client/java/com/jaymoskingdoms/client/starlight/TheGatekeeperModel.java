package com.jaymoskingdoms.client.starlight;

import com.jaymoskingdoms.client.starlight.anim.TheGatekeeperAnimation;
import com.jaymoskingdoms.starlight.boss.FalseGatekeeper;
import com.jaymoskingdoms.starlight.boss.GatekeeperLastSpells;
import com.jaymoskingdoms.starlight.boss.TheGatekeeper;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.animation.AnimationDefinition;
import net.minecraft.client.animation.KeyframeAnimation;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;

/**
 * The Gatekeeper's model: Eternal Starlight's (MIT, LeoMinecraftModding), its geometry and animations copied over by
 * {@code tools/port_starlight_models.py}. Calm, he sits or leans on his wall, and gestures as he talks; fighting, he
 * runs and plays the move the server runs, or his parry between moves. He holds his weapons in his hands.
 */
class TheGatekeeperModel extends EntityModel<GatekeeperState> implements ArmedModel<GatekeeperState> {
	private final ModelPart root, body, head, leftArm, rightArm, leftHand, rightHand, leftLeg, rightLeg;
	private final KeyframeAnimation sit, stand, talk, run, block;
	private final KeyframeAnimation[] moves = new KeyframeAnimation[51];

	TheGatekeeperModel(ModelPart mesh) {
		super(mesh);
		this.root = mesh.getChild("root");
		this.body = this.root.getChild("body");
		this.head = this.body.getChild("head");
		this.leftArm = this.body.getChild("left_arm");
		this.rightArm = this.body.getChild("right_arm");
		this.leftHand = this.leftArm.getChild("left_hand");
		this.rightHand = this.rightArm.getChild("right_hand");
		this.leftLeg = this.root.getChild("left_leg");
		this.rightLeg = this.root.getChild("right_leg");
		this.sit = bake(TheGatekeeperAnimation.SIT);
		this.stand = bake(TheGatekeeperAnimation.STAND);
		this.talk = bake(TheGatekeeperAnimation.TALK);
		this.run = bake(TheGatekeeperAnimation.RUN);
		this.block = bake(TheGatekeeperAnimation.BLOCK);
		this.moves[TheGatekeeper.STEP_BACK] = bake(TheGatekeeperAnimation.STEP_BACK);
		this.moves[TheGatekeeper.JUMP_START] = bake(TheGatekeeperAnimation.JUMP_START);
		this.moves[TheGatekeeper.JUMP_TRANSITION] = bake(TheGatekeeperAnimation.JUMP_TRANSITION);
		this.moves[TheGatekeeper.JUMP_END] = bake(TheGatekeeperAnimation.JUMP_END);
		this.moves[TheGatekeeper.SWORD] = bake(TheGatekeeperAnimation.SWORD);
		this.moves[TheGatekeeper.GREATSWORD] = bake(TheGatekeeperAnimation.GREATSWORD);
		this.moves[TheGatekeeper.HAMMER] = bake(TheGatekeeperAnimation.HAMMER);
		this.moves[TheGatekeeper.DASH] = bake(TheGatekeeperAnimation.DASH);
		this.moves[TheGatekeeper.GREATSWORD_COMBO] = bake(TheGatekeeperAnimation.GREATSWORD_COMBO);
		this.moves[TheGatekeeper.BOW] = bake(TheGatekeeperAnimation.BOW);
		this.moves[TheGatekeeper.BOW_COMBO] = bake(TheGatekeeperAnimation.BOW_COMBO);
		this.moves[TheGatekeeper.CAST_FIREBALL] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.TELEPORT] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.BURST] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.CALL] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.LONG_DARK] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.VOLLEY] = bake(TheGatekeeperAnimation.MAGIC);
		for (int spell : new int[] {TheGatekeeper.IMAGES, TheGatekeeper.SHACKLES, TheGatekeeper.CAGE, TheGatekeeper.VORTEX, TheGatekeeper.LEVITATE, TheGatekeeper.HELLFIRE,
			TheGatekeeper.DOMINATE, TheGatekeeper.STASIS}) {
			this.moves[spell] = bake(TheGatekeeperAnimation.MAGIC);
		}
		this.moves[FalseGatekeeper.SONIC] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[FalseGatekeeper.MISSILES] = bake(TheGatekeeperAnimation.MAGIC);
		this.moves[TheGatekeeper.EAT] = bake(TheGatekeeperAnimation.EAT);
		this.moves[TheGatekeeper.EAT_FAIL] = bake(TheGatekeeperAnimation.EAT_FAIL);
	}

	private KeyframeAnimation bake(AnimationDefinition definition) {
		return definition.bake(this.root());
	}

	/** The moves he plays standing still (no run under them). */
	private static boolean planted(int move) {
		return move == TheGatekeeper.STEP_BACK || move == TheGatekeeper.JUMP_END || move == TheGatekeeper.SWORD || move == TheGatekeeper.GREATSWORD
			|| move == TheGatekeeper.HAMMER || move == TheGatekeeper.DASH || move == TheGatekeeper.GREATSWORD_COMBO || move >= TheGatekeeper.SEIZE;
	}

	@Override
	public void setupAnim(GatekeeperState state) {
		super.setupAnim(state);
		this.head.yRot = state.yRot * Mth.DEG_TO_RAD;
		this.head.xRot = state.xRot * Mth.DEG_TO_RAD;
		TheGatekeeper g = state.entity;
		// (split open, a false one's hood and what's in it are drawn by {@link SplitHood})
		boolean split = g instanceof FalseGatekeeper machine && machine.broken();
		this.head.visible = !split;
		if (g == null) {
			return;
		}
		if (split) {
			this.breaks(state.ageInTicks - ((FalseGatekeeper) g).brokeAt, state.ageInTicks);
			return;
		}
		if (!g.activated()) {
			this.sit.apply(g.sit, state.ageInTicks);
			this.stand.apply(g.stand, state.ageInTicks);
			this.talk.apply(g.talk, state.ageInTicks);
		} else if (state.deathTime <= 0.0F) {
			int move = g.behaviorState();
			if (!planted(move)) {
				this.run.applyWalk(state.walkAnimationPos, state.walkAnimationSpeed, 2.0F, 1.0F);
			}
			if (move == TheGatekeeper.SEIZE) {
				this.seizes(state.ageInTicks - g.moveAt);
			} else if (move == FalseGatekeeper.REPULSE) {
				this.palms(state.ageInTicks - g.moveAt);
			} else if (move == TheGatekeeper.ABSORB) {
				this.absorbs(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.BLAST) {
				this.aims(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.STORM) {
				this.storms(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.TEMPEST) {
				// (called a little longer than the other)
				this.storms(state.ageInTicks - g.moveAt - 3.0F, state.ageInTicks);
			} else if (move == TheGatekeeper.KNEEL) {
				this.commands(state.ageInTicks - g.moveAt);
			} else if (move == TheGatekeeper.SIPHON) {
				this.draws(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.FIELD) {
				this.wards(state.ageInTicks - g.moveAt);
			} else if (move == TheGatekeeper.REEL) {
				this.reels(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.DECREE) {
				this.decrees(state.ageInTicks - g.moveAt);
			} else if (move == TheGatekeeper.RAY) {
				// (Blast's, held longer)
				float t = state.ageInTicks - g.moveAt;
				this.aims(t < GatekeeperLastSpells.RAY_OUT ? t * TheGatekeeper.BLAST_OUT / GatekeeperLastSpells.RAY_OUT : t - GatekeeperLastSpells.RAY_OUT + TheGatekeeper.BLAST_OUT, state.ageInTicks);
			} else if (move == TheGatekeeper.EDICT) {
				// (Decree's: his hand stays up till the last bell)
				this.decrees(Math.min(state.ageInTicks - g.moveAt, 14.0F) + Math.max(0.0F, state.ageInTicks - g.moveAt - GatekeeperLastSpells.EDICT_SAID + 14.0F));
			} else if (move == TheGatekeeper.PETRIFY) {
				this.stares(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.UNMAKE) {
				this.unmakes(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.GODSUN) {
				this.raises(state.ageInTicks - g.moveAt);
			} else if (move == TheGatekeeper.ASCEND) {
				this.ascends(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.WREATHE) {
				this.wreathes(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.CROWN) {
				this.crowns(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move == TheGatekeeper.STALK) {
				this.rides(state.ageInTicks - g.moveAt, state.ageInTicks);
			} else if (move > 0 && move < this.moves.length && this.moves[move] != null) {
				this.moves[move].apply(g.move, state.ageInTicks);
			} else {
				this.block.apply(g.block, state.ageInTicks);
			}
		}
	}

	private static float ease(float from, float to, float t) {
		float f = Mth.clamp((t - from) / (to - from), 0.0F, 1.0F);
		return f * f * (3.0F - 2.0F * f);
	}

	/** Seizing somebody: his hand drawn back, flung out after the tendrils, raised with who they hold, and brought down as he throws them. */
	private void seizes(float t) {
		float back = ease(0.0F, 8.0F, t) - ease(TheGatekeeper.SEIZE_OUT - 1, TheGatekeeper.SEIZE_OUT + 3, t), out = ease(TheGatekeeper.SEIZE_OUT - 1, TheGatekeeper.SEIZE_OUT + 3, t);
		float up = ease(TheGatekeeper.SEIZE_CATCH, TheGatekeeper.SEIZE_CATCH + 12, t), thrown = ease(TheGatekeeper.SEIZE_THROW - 3, TheGatekeeper.SEIZE_THROW + 2, t);
		float left = 1.0F - ease(TheGatekeeper.SEIZE_THROW + 5, TheGatekeeper.SEIZE_THROW + 14, t);
		this.rightArm.xRot += (back * 0.7F - out * 1.5F - (up - thrown) * 1.3F + thrown * 0.6F) * left;
		this.leftArm.xRot += (-back * 0.6F - out * 0.5F - (up - thrown) * 1.6F) * left;
		this.leftArm.zRot -= back * 0.4F * left;
		this.body.yRot += (back * 0.5F - (out - up) * 0.35F) * left;
		this.body.xRot += (out * 0.2F - (up - thrown) * 0.45F + thrown * 0.3F) * left;
		this.leftLeg.xRot -= (0.3F * out + 0.2F * thrown) * left;
		this.rightLeg.xRot += (0.35F * out + 0.15F * thrown) * left;
	}

	/** Blast: his right palm levelled at them, his left hand to that wrist, and the kick of it. */
	private void aims(float t, float age) {
		float left = 1.0F - ease(TheGatekeeper.BLAST_OUT + 7.0F, TheGatekeeper.BLAST_OUT + 16.0F, t), up = ease(0.0F, 10.0F, t) * left;
		float kick = (ease(TheGatekeeper.BLAST_OUT - 1.0F, TheGatekeeper.BLAST_OUT + 1.0F, t) - ease(TheGatekeeper.BLAST_OUT + 2.0F, TheGatekeeper.BLAST_OUT + 9.0F, t)) * left;
		float shakes = t < TheGatekeeper.BLAST_OUT ? Mth.sin(age * 2.3F) * 0.03F * up * Mth.clamp(t / TheGatekeeper.BLAST_OUT, 0.0F, 1.0F) : 0.0F;
		this.rightArm.xRot -= up * 1.5F + kick * 0.4F - shakes;
		this.rightArm.yRot -= up * 0.1F;
		this.leftArm.xRot -= up * 1.3F + kick * 0.3F - shakes;
		this.leftArm.yRot += up * 0.65F;
		this.body.xRot += up * 0.1F - kick * 0.25F;
		this.leftLeg.xRot -= up * 0.35F;
		this.rightLeg.xRot += up * 0.4F;
	}

	/** Eldritch Storm: both arms raised to it, then brought down. */
	private void storms(float t, float age) {
		float end = TheGatekeeper.STORM_OUT + 20.0F, down = ease(TheGatekeeper.STORM_OUT - 2.0F, TheGatekeeper.STORM_OUT + 3.0F, t), left = 1.0F - ease(end - 9.0F, end, t);
		float up = ease(0.0F, 10.0F, t) * (1.0F - down), shakes = Mth.sin(age * 1.7F) * 0.04F * up;
		this.rightArm.xRot -= (up * 2.75F + down * 0.9F) * left + shakes;
		this.leftArm.xRot -= (up * 2.75F + down * 0.9F) * left - shakes;
		// (raised past the shoulder, an arm turns the other way to go outward)
		this.rightArm.zRot += (down * 0.45F - up * 0.4F) * left;
		this.leftArm.zRot -= (down * 0.45F - up * 0.4F) * left;
		this.body.xRot += (-up * 0.2F + down * 0.25F) * left;
		this.head.xRot += (-up * 0.35F + down * 0.1F) * left;
	}

	/** Force Field: his forearms crossed before him while it stands, flung out as it bursts, and hanging once it's gone. */
	private void wards(float t) {
		float end = TheGatekeeper.FIELD_UP + TheGatekeeper.FIELD_TICKS, gone = 1.0F - ease(end + TheGatekeeper.FIELD_SPENT - 10.0F, end + TheGatekeeper.FIELD_SPENT, t);
		float out = ease(end - 2.0F, end + 2.0F, t) - ease(end + 7.0F, end + 15.0F, t), spent = ease(end + 7.0F, end + 15.0F, t) * gone;
		float crossed = ease(0.0F, TheGatekeeper.FIELD_UP, t) * (1.0F - ease(end - 2.0F, end + 2.0F, t));
		this.rightArm.xRot -= crossed * 1.55F + out * 0.3F - spent * 0.1F;
		this.leftArm.xRot -= crossed * 1.4F + out * 0.3F - spent * 0.1F;
		this.rightArm.yRot -= crossed * 0.75F;
		this.leftArm.yRot += crossed * 0.75F;
		this.rightArm.zRot += out * 1.4F;
		this.leftArm.zRot -= out * 1.4F;
		this.body.xRot += crossed * 0.08F - out * 0.2F + spent * 0.4F;
		this.head.xRot += spent * 0.35F;
		this.leftLeg.zRot -= crossed * 0.15F;
		this.rightLeg.zRot += crossed * 0.15F;
	}

	/** His Force Field broken: thrown back, then bent over and swaying. */
	private void reels(float t, float age) {
		float left = 1.0F - ease(TheGatekeeper.REELING - 9.0F, TheGatekeeper.REELING, t), back = ease(0.0F, 3.0F, t) - ease(6.0F, 14.0F, t);
		float bent = ease(6.0F, 14.0F, t) * left, sways = Mth.sin(age * 0.35F) * 0.08F * bent;
		this.body.xRot += bent * 0.5F - back * 0.4F;
		this.body.zRot += sways;
		this.head.xRot += bent * 0.4F - back * 0.4F;
		this.head.zRot += sways;
		this.rightArm.xRot += -bent * 0.35F - back * 0.6F;
		this.leftArm.xRot += -bent * 1.1F - back * 0.6F;
		this.leftArm.yRot += bent * 0.6F;
		this.rightArm.zRot += back * 1.1F;
		this.leftArm.zRot -= back * 1.1F;
		this.leftLeg.xRot -= bent * 0.2F;
		this.rightLeg.xRot += bent * 0.25F + back * 0.3F;
	}

	/** Kneel: a flat hand held high, then brought down as if on their heads. */
	private void commands(float t) {
		float said = ease(23.0F, 27.0F, t), left = 1.0F - ease(33.0F, 42.0F, t), up = ease(0.0F, 12.0F, t) * (1.0F - said);
		this.rightArm.xRot -= (up * 2.7F + said * 0.75F) * left;
		this.rightArm.zRot -= up * 0.3F * left;
		this.leftArm.xRot += (up * 0.2F + said * 0.35F) * left;
		this.leftArm.zRot -= said * 0.25F * left;
		this.body.xRot += (-up * 0.12F + said * 0.18F) * left;
		this.head.xRot += (-up * 0.15F + said * 0.3F) * left;
	}

	/** Life Siphon: one hand out to them, and the other drawing it in to his chest. */
	private void draws(float t, float age) {
		float on = ease(0.0F, 10.0F, t) * (1.0F - ease(63.0F, 72.0F, t)), pulls = Mth.sin(age * 0.5F) * 0.12F * on;
		this.rightArm.xRot -= on * 1.45F + pulls;
		this.rightArm.yRot -= on * 0.15F;
		this.leftArm.xRot -= on * 0.95F - pulls;
		this.leftArm.yRot += on * 0.8F;
		this.body.xRot -= on * 0.14F + pulls * 0.3F;
		this.head.xRot += on * 0.12F;
		this.leftLeg.xRot -= on * 0.3F;
		this.rightLeg.xRot += on * 0.3F;
	}

	/** Decree: one hand raised, then thrown out toward whoever's to go. */
	private void decrees(float t) {
		float said = ease(TheGatekeeper.DECREE_SAID - 3.0F, TheGatekeeper.DECREE_SAID + 1.0F, t), left = 1.0F - ease(TheGatekeeper.DECREE_SAID + 9.0F, TheGatekeeper.DECREE_SAID + 18.0F, t);
		float up = ease(0.0F, 12.0F, t) * (1.0F - said);
		this.rightArm.xRot -= (up * 2.6F + said * 1.5F) * left;
		this.rightArm.zRot += (said * 0.35F - up * 0.35F) * left;
		this.leftArm.xRot += (up + said) * 0.25F * left;
		this.body.yRot += (-up * 0.2F + said * 0.2F) * left;
		this.head.xRot -= (up * 0.2F - said * 0.1F) * left;
	}

	/** Petrify: both hands up at his hood, then thrown wide as he leans out and looks at them. */
	private void stares(float t, float age) {
		float looks = ease(GatekeeperLastSpells.PETRIFY_OUT - 3.0F, GatekeeperLastSpells.PETRIFY_OUT, t), left = 1.0F - ease(GatekeeperLastSpells.PETRIFY_OUT + 9.0F, GatekeeperLastSpells.PETRIFY_OUT + 18.0F, t);
		float up = ease(0.0F, 14.0F, t) * (1.0F - looks), shakes = Mth.sin(age * 1.9F) * 0.03F * up;
		this.rightArm.xRot -= (up * 2.2F + looks * 0.5F) * left + shakes;
		this.leftArm.xRot -= (up * 2.2F + looks * 0.5F) * left - shakes;
		this.rightArm.yRot -= up * 0.45F * left;
		this.leftArm.yRot += up * 0.45F * left;
		this.rightArm.zRot += looks * 1.1F * left;
		this.leftArm.zRot -= looks * 1.1F * left;
		this.body.xRot += (looks * 0.28F - up * 0.1F) * left;
		this.head.xRot += (up * 0.4F - looks * 0.3F) * left;
	}

	/** Unmake: an open hand held out over what's to go, then shut and drawn back to him. */
	private void unmakes(float t, float age) {
		float shut = ease(GatekeeperLastSpells.UNMAKE_OUT - 2.0F, GatekeeperLastSpells.UNMAKE_OUT + 2.0F, t), left = 1.0F - ease(GatekeeperLastSpells.UNMAKE_OUT + 6.0F, GatekeeperLastSpells.UNMAKE_OUT + 14.0F, t);
		float out = ease(0.0F, 12.0F, t) * (1.0F - shut), shakes = Mth.sin(age * 2.1F) * 0.04F * out;
		this.rightArm.xRot -= (out * 1.75F + shut * 1.2F) * left + shakes;
		this.rightArm.yRot -= shut * 0.8F * left;
		this.rightArm.zRot += out * 0.3F * left;
		this.leftArm.xRot += (out * 0.3F + shut * 0.1F) * left;
		this.body.yRot += (shut * 0.35F - out * 0.25F) * left;
		this.head.xRot += shut * 0.2F * left;
	}

	/** Godsun: both hands lift it, slowly, till it's over him. */
	private void raises(float t) {
		float left = 1.0F - ease(GatekeeperLastSpells.GODSUN_OUT + 9.0F, GatekeeperLastSpells.GODSUN_OUT + 19.0F, t), up = ease(0.0F, GatekeeperLastSpells.GODSUN_OUT, t) * left;
		this.rightArm.xRot -= up * 2.6F;
		this.leftArm.xRot -= up * 2.6F;
		this.rightArm.zRot -= up * 0.55F;
		this.leftArm.zRot += up * 0.55F;
		this.body.xRot -= up * 0.15F;
		this.head.xRot -= up * 0.55F;
	}

	/** Ascension: bent over it, then up with his chest out and his arms down and wide while he grows. */
	private void ascends(float t, float age) {
		float end = GatekeeperLastSpells.ASCEND_OUT + 26.0F, opens = ease(GatekeeperLastSpells.ASCEND_OUT - 4.0F, GatekeeperLastSpells.ASCEND_OUT + 6.0F, t), left = 1.0F - ease(end - 8.0F, end, t);
		float bent = ease(0.0F, 10.0F, t) * (1.0F - opens), shakes = Mth.sin(age * 2.3F) * 0.03F * (bent + opens * left);
		this.rightArm.xRot -= bent * 1.1F - opens * 0.35F * left + shakes;
		this.leftArm.xRot -= bent * 1.1F - opens * 0.35F * left - shakes;
		this.rightArm.yRot -= bent * 0.9F;
		this.leftArm.yRot += bent * 0.9F;
		this.rightArm.zRot += opens * 0.75F * left;
		this.leftArm.zRot -= opens * 0.75F * left;
		this.body.xRot += bent * 0.4F - opens * 0.22F * left;
		this.head.xRot += bent * 0.4F - opens * 0.3F * left;
		this.leftLeg.zRot -= opens * 0.12F * left;
		this.rightLeg.zRot += opens * 0.12F * left;
	}

	/** His Power Absorber: feet apart and arms spread low, palms open to it; then he folds round what he's taken, throws it out, and hangs there spent. */
	private void absorbs(float t, float age) {
		float end = TheGatekeeper.ABSORB_OPEN + TheGatekeeper.ABSORB_TICKS, gone = 1.0F - ease(end + TheGatekeeper.ABSORB_SPENT - 10, end + TheGatekeeper.ABSORB_SPENT, t);
		float plants = ease(0.0F, 12.0F, t) * gone, folds = ease(end - 14.0F, end - 3.0F, t) - ease(end - 2.0F, end + 2.0F, t);
		float out = ease(end - 2.0F, end + 2.0F, t) - ease(end + 8.0F, end + 18.0F, t), spent = ease(end + 8.0F, end + 18.0F, t) * gone;
		float open = plants * (1.0F - spent) * (1.0F - folds), shakes = t < end ? Mth.sin(age * 1.9F) * 0.025F * open : 0.0F;
		this.leftLeg.zRot -= plants * 0.22F;
		this.rightLeg.zRot += plants * 0.22F;
		this.leftArm.zRot -= open * 0.85F + out * 0.5F - shakes;
		this.rightArm.zRot += open * 0.85F + out * 0.5F + shakes;
		this.leftArm.xRot -= open * 0.35F + folds * 1.25F - spent * 0.15F;
		this.rightArm.xRot -= open * 0.35F + folds * 1.25F - spent * 0.15F;
		this.leftArm.yRot += folds * 0.7F;
		this.rightArm.yRot -= folds * 0.7F;
		this.body.xRot += folds * 0.4F - out * 0.3F + spent * 0.45F + shakes;
		this.head.xRot += spent * 0.4F - open * 0.12F;
	}

	/** Down on a knee ({@code how} far): one foot before him, the other leg under him. */
	private void kneels(float how) {
		this.root.y += 4.5F * how;
		this.rightLeg.xRot += 1.25F * how;
		this.leftLeg.xRot -= 0.95F * how;
		this.rightLeg.z += 1.0F * how;
	}

	/** The black wreath's suit: he goes down on a knee, both hands on the wreath, and gets up in it with his arms flung wide. */
	private void wreathes(float t, float age) {
		float up = ease(TheGatekeeper.WREATHING - 26.0F, TheGatekeeper.WREATHING - 13.0F, t), down = ease(0.0F, 9.0F, t) * (1.0F - up);
		float wide = up * (1.0F - ease(TheGatekeeper.WREATHING - 8.0F, TheGatekeeper.WREATHING, t)), shakes = Mth.sin(age * 2.1F) * 0.03F * down;
		this.kneels(down);
		this.body.xRot += down * 0.45F - wide * 0.2F + shakes;
		this.head.xRot += down * 0.45F - wide * 0.35F;
		this.rightArm.xRot -= down * 1.25F + wide * 0.4F;
		this.leftArm.xRot -= down * 1.25F + wide * 0.4F;
		this.rightArm.yRot -= down * 0.6F;
		this.leftArm.yRot += down * 0.6F;
		this.rightArm.zRot += wide * 1.1F;
		this.leftArm.zRot -= wide * 1.1F;
	}

	/** The end of it: thrown back onto a knee as it breaks, he tears the wreath off and flings it aside, then rises off the ground with his arms spreading, and lands as the Kingslayer. */
	private void crowns(float t, float age) {
		float rises = ease(TheGatekeeper.CROWN_THROWS + 10.0F, TheGatekeeper.CROWN_FORMS - 4.0F, t), down = ease(0.0F, 5.0F, t) * (1.0F - rises);
		float grips = ease(8.0F, TheGatekeeper.CROWN_THROWS - 6.0F, t) - ease(TheGatekeeper.CROWN_THROWS - 4.0F, TheGatekeeper.CROWN_THROWS, t);
		float flings = ease(TheGatekeeper.CROWN_THROWS - 4.0F, TheGatekeeper.CROWN_THROWS, t) - ease(TheGatekeeper.CROWN_THROWS + 6.0F, TheGatekeeper.CROWN_THROWS + 18.0F, t);
		float lands = ease(TheGatekeeper.CROWN_FORMS + 4.0F, TheGatekeeper.CROWN_FORMS + 12.0F, t), wide = rises * (1.0F - ease(TheGatekeeper.CROWNING - 10.0F, TheGatekeeper.CROWNING, t));
		this.kneels(down);
		this.root.y -= (rises - lands) * (5.0F + Mth.sin(age * 0.3F) * 0.4F);
		this.body.xRot += down * 0.4F - wide * 0.15F;
		this.body.yRot += grips * 0.25F - flings * 0.45F;
		this.head.xRot += down * 0.35F - wide * 0.4F;
		this.rightArm.xRot -= grips * 1.3F + flings * 0.9F + wide * 0.3F;
		this.rightArm.yRot -= grips * 0.65F;
		this.rightArm.zRot += flings * 1.3F + wide * 1.25F;
		this.leftArm.xRot -= down * 0.5F + wide * 0.3F;
		this.leftArm.zRot -= wide * 1.25F;
		this.leftLeg.zRot -= (rises - lands) * 0.06F;
		this.rightLeg.zRot += (rises - lands) * 0.06F;
	}

	/** Both palms brought up to its chest, and out. */
	private void palms(float t) {
		float in = ease(0.0F, 8.0F, t), out = ease(FalseGatekeeper.REPULSE_OUT - 2, FalseGatekeeper.REPULSE_OUT + 1, t), left = 1.0F - ease(20.0F, 28.0F, t);
		this.rightArm.xRot -= (in * 1.1F + out * 0.45F) * left;
		this.leftArm.xRot -= (in * 1.1F + out * 0.45F) * left;
		this.rightArm.yRot += (in * 0.55F - out * 0.5F) * left;
		this.leftArm.yRot -= (in * 0.55F - out * 0.5F) * left;
		this.body.xRot += (-in * 0.12F + out * 0.3F) * left;
		this.leftLeg.xRot -= (in * 0.35F) * left;
		this.rightLeg.xRot += (in * 0.45F) * left;
	}

	/** A false one coming apart: it jerks upright as its hood splits, then its strings go: its arms hang, its knees give and it folds over. */
	private void breaks(float t, float age) {
		float jerk = ease(0.0F, 3.0F, t) - ease(5.0F, 12.0F, t), folds = ease(12.0F, FalseGatekeeper.FALLS - 8, t);
		float shakes = Mth.sin(age * 2.7F) * 0.05F * (1.0F - folds);
		this.body.xRot += -jerk * 0.3F + folds * 0.75F;
		this.body.zRot += shakes + folds * 0.12F;
		this.rightArm.xRot += jerk * 0.5F - folds * 0.85F + shakes;
		this.leftArm.xRot += jerk * 0.4F - folds * 0.65F - shakes;
		this.rightArm.zRot += 0.12F + jerk * 0.5F;
		this.leftArm.zRot -= 0.12F + jerk * 0.5F;
		// (down on its knees: they're twelve long, and go under it)
		this.root.y += folds * 6.5F;
		this.leftLeg.xRot += folds * 1.05F;
		this.rightLeg.xRot += folds * 0.98F;
	}

	/** Carried by his tendrils: he leans into it and his legs hang. */
	private void rides(float t, float age) {
		float in = ease(0.0F, 8.0F, t), sway = Mth.sin(age * 0.18F) * 0.06F;
		this.body.xRot += 0.28F * in + sway * 0.5F;
		this.rightArm.xRot += (-0.55F + sway) * in;
		this.rightArm.zRot += 0.35F * in;
		this.leftArm.xRot += (0.35F - sway) * in;
		this.leftArm.zRot -= 0.5F * in;
		this.leftLeg.xRot += (0.45F + sway) * in;
		this.rightLeg.xRot += (0.15F - sway) * in;
	}

	ModelPart rootPart() {
		return this.root;
	}

	ModelPart bodyPart() {
		return this.body;
	}

	ModelPart rightArmPart() {
		return this.rightArm;
	}

	ModelPart leftArmPart() {
		return this.leftArm;
	}

	ModelPart rightLegPart() {
		return this.rightLeg;
	}

	ModelPart leftLegPart() {
		return this.leftLeg;
	}

	@Override
	public void translateToHand(GatekeeperState state, HumanoidArm arm, PoseStack poseStack) {
		this.root().translateAndRotate(poseStack);
		this.root.translateAndRotate(poseStack);
		this.body.translateAndRotate(poseStack);
		(arm == HumanoidArm.LEFT ? this.leftArm : this.rightArm).translateAndRotate(poseStack);
		(arm == HumanoidArm.LEFT ? this.leftHand : this.rightHand).translateAndRotate(poseStack);
		poseStack.translate(0.0F, -0.55F, 0.0F);
	}
}
