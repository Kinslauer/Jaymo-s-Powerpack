// From The Graveyard by finallion (GPL-3.0; github.com/finallion/The_Graveyard, commit cfb1cc2), folded into Jaymo's
// Kingdoms (GPL-3.0). Licence: kingdoms/src/main/resources/licenses/the-graveyard/.
package com.jaymoskingdoms.graveyard.entities;

import com.jaymoskingdoms.graveyard.init.TGAdvancements;
import com.jaymoskingdoms.graveyard.init.TGItems;
import com.jaymoskingdoms.graveyard.init.TGSounds;
import com.jaymoskingdoms.graveyard.item.DaggerItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

public class AcolyteEntity extends CorruptedIllager {

    public AcolyteEntity(EntityType<? extends CorruptedIllager> entityType, Level world) {
        super(entityType, world, "acolyte");
    }

    @Override
    protected void populateDefaultEquipmentSlots(RandomSource random, DifficultyInstance localDifficulty) {
        this.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(TGItems.BONE_DAGGER.get()));
    }

    @Override
    public void playAmbientSound() {
        this.playSound(TGSounds.ACOLYTE_AMBIENT.get(), 1.0F, 0.75F);
    }

    @Override
    protected void playHurtSound(DamageSource source) {
        this.playSound(TGSounds.ACOLYTE_HURT.get(), 1.0F, 0.75F);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        this.playSound(TGSounds.ACOLYTE_DEATH.get(), 1.0F, 0.75F);
    }

    @Override
    protected void createWitherRose(@Nullable LivingEntity adversary) {
        if (adversary instanceof ServerPlayer player) {
            if (player.getMainHandItem().getItem() instanceof DaggerItem) {
                TGAdvancements.KILLED_BY_BONE_DAGGER.trigger(player);
            }
        }

        super.createWitherRose(adversary);
    }
}
