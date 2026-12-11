package com.jaymoskitchen.pw.client.fishing;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

/**
 * A fish's body, swimming by its rig. From Reel n Creel by EsclovrRivulet, CC BY-SA 4.0
 * (https://github.com/EsclovrRivulet/Reel-n-Creel, commit aac06682); this file is under that licence too. Changed: FishModel and FishSwim made one class.
 * The licence is in src/main/resources/licenses/reel-n-creel.
 */
final class CreelFishModel extends EntityModel<LivingEntityRenderState> {
    private final CreelRigs.Rig rig;
    private final ModelPart[] limbs;

    CreelFishModel(String model) {
        this(CreelLayers.create(model).bakeRoot(), CreelRigs.rig(model));
    }

    private CreelFishModel(ModelPart root, CreelRigs.Rig rig) {
        super(root);
        this.rig = rig;
        this.limbs = new ModelPart[rig.limbs().size()];
        for (int i = 0; i < this.limbs.length; i++) {
            ModelPart part = root;
            for (String name : rig.limbs().get(i).part().split("/")) {
                part = part.getChild(name);
            }
            this.limbs[i] = part;
        }
    }

    /** How far the whole fish is turned as it sways (degrees). */
    float sway(float ageInTicks) {
        return this.rig.bodyYaw() * Mth.sin(this.rig.beat() * ageInTicks);
    }

    @Override
    public void setupAnim(LivingEntityRenderState state) {
        super.setupAnim(state);
        float effort = state.isInWater ? 1.0F : 1.5F;
        float beat = this.rig.beat() * state.ageInTicks;
        for (int i = 0; i < this.limbs.length; i++) {
            CreelRigs.Limb limb = this.rig.limbs().get(i);
            float angle = (limb.effort() ? effort : 1.0F) * limb.amp() * Mth.sin(limb.freq() * beat + limb.phase());
            ModelPart part = this.limbs[i];
            switch (limb.axis()) {
                case 'x' -> part.xRot += angle;
                case 'y' -> part.yRot += angle;
                case 'z' -> part.zRot += angle;
                case 'X' -> part.x += angle;
                case 'Y' -> part.y += angle;
                case 'Z' -> part.z += angle;
                default -> {
                }
            }
        }
    }
}
