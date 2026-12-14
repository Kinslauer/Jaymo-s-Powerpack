// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.blocks;

import java.util.function.Consumer;
import net.minecraft.network.chat.Component;

public interface BlockItemTooltip {
    void appendItemTooltip(Consumer<Component> tooltip);
}
