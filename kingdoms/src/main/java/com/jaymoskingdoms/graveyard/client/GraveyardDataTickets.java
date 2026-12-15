// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.client;

import com.jaymoskingdoms.graveyard.entities.CorvidEntity;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import com.geckolib.constant.dataticket.DataTicket;

public final class GraveyardDataTickets {
    public static final DataTicket<Float> GHOUL_DIG_WEIGHT = DataTicket.create("graveyard_ghoul_dig_weight", Float.class);
    public static final DataTicket<Byte> GHOUL_VARIANT = DataTicket.create("graveyard_ghoul_variant", Byte.class);
    public static final DataTicket<Byte> GHOULING_VARIANT = DataTicket.create("graveyard_ghouling_variant", Byte.class);
    public static final DataTicket<Boolean> GHOULING_HAS_COFFIN = DataTicket.create("graveyard_ghouling_has_coffin", Boolean.class);
    public static final DataTicket<ItemStack> GHOULING_OFFHAND = DataTicket.create("graveyard_ghouling_offhand", ItemStack.class);
    public static final DataTicket<Identifier> ILLAGER_TEXTURE = DataTicket.create("graveyard_illager_texture", Identifier.class);
    public static final DataTicket<Boolean> ILLAGER_LEFT_CLAW = DataTicket.create("graveyard_illager_left_claw", Boolean.class);
    public static final DataTicket<Boolean> ILLAGER_RIGHT_CLAW = DataTicket.create("graveyard_illager_right_claw", Boolean.class);
    public static final DataTicket<CorvidEntity.Species> CORVID_SPECIES = DataTicket.create("graveyard_corvid_species", CorvidEntity.Species.class);
    public static final DataTicket<Float> CORVID_LOOK_WEIGHT = DataTicket.create("graveyard_corvid_look_weight", Float.class);
    public static final DataTicket<Integer> LICH_PHASE = DataTicket.create("graveyard_lich_phase", Integer.class);

    private GraveyardDataTickets() {}
}
