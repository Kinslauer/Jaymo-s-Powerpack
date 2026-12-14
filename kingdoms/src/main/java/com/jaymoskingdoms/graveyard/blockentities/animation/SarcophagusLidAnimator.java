// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.blockentities.animation;

import net.minecraft.util.Mth;

public class SarcophagusLidAnimator {
    private boolean open;
    private float progress;
    private float lastProgress;

    public SarcophagusLidAnimator() {}

    public void step() {
        this.lastProgress = this.progress;
        float f = 0.1F;

        if (!this.open && this.progress > 0.0F) {
            this.progress = Math.max(this.progress - 0.1F, 0.0F);
        } else if (this.open && this.progress < 1.0F) {
            this.progress = Math.min(this.progress + 0.1F, 1.0F);
        }

    }

    public float getProgress(float delta) {
        return Mth.lerp(delta, this.lastProgress, this.progress);
    }

    public void setOpen(boolean open) {
        this.open = open;
    }
}
