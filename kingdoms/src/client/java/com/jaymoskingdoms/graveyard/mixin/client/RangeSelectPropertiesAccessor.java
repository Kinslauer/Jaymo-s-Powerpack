// Jaymo's Kingdoms: in place of The Graveyard's access widener (GPL-3.0, by finallion), which opened this field.
package com.jaymoskingdoms.graveyard.mixin.client;

import com.mojang.serialization.MapCodec;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperties;
import net.minecraft.client.renderer.item.properties.numeric.RangeSelectItemModelProperty;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ExtraCodecs;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The game's list of number-valued item model properties, to add the vial of blood's "charged" to. */
@Mixin(RangeSelectItemModelProperties.class)
public interface RangeSelectPropertiesAccessor {
    @Accessor("ID_MAPPER")
    static ExtraCodecs.LateBoundIdMapper<Identifier, MapCodec<? extends RangeSelectItemModelProperty>> graveyard$idMapper() {
        throw new AssertionError();
    }
}
