// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.init;

import com.jaymoskingdoms.graveyard.platform.RegistryHelper;
import net.minecraft.core.particles.SimpleParticleType;

public class TGParticles {

    public static SimpleParticleType GRAVEYARD_FOG_PARTICLE = net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(false);
    public static SimpleParticleType GRAVEYARD_SOUL_PARTICLE = net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(false);
    public static SimpleParticleType GRAVEYARD_HAND_PARTICLE = net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(false);
    public static SimpleParticleType GRAVEYARD_LEFT_HAND_PARTICLE = net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(false);
    public static SimpleParticleType GRAVEYARD_SOUL_BEAM_PARTICLE = net.fabricmc.fabric.api.particle.v1.FabricParticleTypes.simple(false);

    static {
        RegistryHelper.registerParticleType("graveyard_fog_particle", GRAVEYARD_FOG_PARTICLE);
        RegistryHelper.registerParticleType("graveyard_soul_particle", GRAVEYARD_SOUL_PARTICLE);
        RegistryHelper.registerParticleType("graveyard_hand_particle", GRAVEYARD_HAND_PARTICLE);
        RegistryHelper.registerParticleType("graveyard_left_hand_particle", GRAVEYARD_LEFT_HAND_PARTICLE);
        RegistryHelper.registerParticleType("graveyard_soul_beam_particle", GRAVEYARD_SOUL_BEAM_PARTICLE);
    }

    public static void init() {

    }

}
