package com.jaymoskitchen.snow.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.snow.SnowHooks;
import com.jaymoskitchen.snow.util.SnowFrost;

@Mixin(value={Snowball.class})
public class SnowballEntityMixin {
    @Inject(method={"onHit"}, at={@At(value="TAIL")})
    private void snow$frost(HitResult hit, CallbackInfo ci) {
        Entity entity;
        // (only a snowball: a rock, a smoke bomb or an ice shard wears the same entity and leaves no snow)
        if (!((Object)this instanceof Snowball self) || !self.getItem().is(Items.SNOWBALL) || self.entityTags().contains(SnowHooks.OWN_SNOW)) {
            return;
        }
        Level level = self.level();
        if (!(level instanceof ServerLevel)) {
            return;
        }
        ServerLevel world = (ServerLevel)level;
        LivingEntity target = null;
        if (hit.getType() == HitResult.Type.ENTITY && (entity = ((EntityHitResult)hit).getEntity()) instanceof LivingEntity) {
            LivingEntity living;
            target = living = (LivingEntity)entity;
            SnowFrost.hit(world, living, 0.25f, Math.abs(hit.getLocation().y - living.getEyeY()) < 0.35, self.getOwner());
        }
        SnowFrost.impactAt(world, hit.getLocation(), 1, target);
    }
}

