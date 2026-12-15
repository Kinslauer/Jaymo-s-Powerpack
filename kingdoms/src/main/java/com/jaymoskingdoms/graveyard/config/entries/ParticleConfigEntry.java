// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.config.entries;

public class ParticleConfigEntry {
    public final boolean canGenerate;
    public final int spawnChance;

    private ParticleConfigEntry(int spawnChance) {
        this(true, spawnChance);
    }

    private ParticleConfigEntry(boolean canGenerate, int spawnChance) {
        this.canGenerate = canGenerate;
        this.spawnChance = spawnChance;
    }

    public static ParticleConfigEntry of(boolean canGenerate, int spawnChance) {
        return new ParticleConfigEntry(canGenerate, spawnChance);
    }

    public static ParticleConfigEntry of(int spawnChance) {
        return new ParticleConfigEntry(spawnChance);
    }
}
