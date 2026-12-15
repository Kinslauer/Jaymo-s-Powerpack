// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities.renders;

import com.jaymoskingdoms.graveyard.entities.CorruptedIllager;
import net.minecraft.client.renderer.entity.state.IllagerRenderState;

public class CorruptedIllagerRenderState extends IllagerRenderState {
    public CorruptedIllager.State state = CorruptedIllager.State.CROSSED;
    public boolean modelDamaged;
    public boolean mainHandEmpty;
    public boolean chasing;
}
