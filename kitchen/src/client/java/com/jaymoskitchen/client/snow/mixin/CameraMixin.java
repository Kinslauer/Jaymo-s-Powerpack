package com.jaymoskitchen.client.snow.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Camera;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FogType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.jaymoskitchen.client.snow.SnowAngelClient;
import com.jaymoskitchen.client.snow.SnowmanRideClient;
import com.jaymoskitchen.client.snow.frost.ScreenShake;
import com.jaymoskitchen.snow.entity.BigSnowballEntity;

@Mixin(value={Camera.class})
public abstract class CameraMixin {
    @Shadow
    private Level level;
    @Shadow
    private boolean initialized;

    @Shadow
    public abstract Vec3 position();

    @Shadow
    protected abstract void setRotation(float var1, float var2);

    @Shadow
    public abstract float yRot();

    @Shadow
    public abstract float xRot();

    @Inject(method={"alignWithEntity"}, at={@At(value="TAIL")})
    private void snow$screenShake(float tickProgress, CallbackInfo ci) {
        Player player;
        SnowAngelClient.Pose pose;
        Entity focusedEntity = this.entity();
        boolean thirdPerson = this.isDetached();
        float[] o = ScreenShake.offsets();
        if (o != null) {
            this.setRotation(this.yRot() + o[0], this.xRot() + o[1]);
        }
        if (focusedEntity instanceof Player && (pose = SnowAngelClient.pose((player = (Player)focusedEntity).getId())) != null) {
            this.setPosition(SnowAngelClient.eye(player, pose, tickProgress, player.getEyePosition(tickProgress)));
            if (thirdPerson) {
                this.move(-this.getMaxZoom(4.0f), 0.0f, 0.0f);
            }
        }
    }

    @Shadow
    protected abstract void setPosition(Vec3 var1);

    @Shadow
    protected abstract void move(float var1, float var2, float var3);

    @Shadow
    private float getMaxZoom(float distance) {
        throw new AssertionError();
    }

    @Shadow
    public abstract Entity entity();

    @Shadow
    public abstract boolean isDetached();

    @ModifyExpressionValue(method={"extractRenderState"}, at={@At(value="INVOKE", target="Lnet/minecraft/world/entity/LivingEntity;isSleeping()Z")})
    private boolean snow$noHandInSnow(boolean sleeping) {
        return sleeping || SnowAngelClient.selfBusy();
    }

    @ModifyReturnValue(method={"calculateFov"}, at={@At(value="RETURN")})
    private float snow$snowmanFov(float fov) {
        return fov * SnowmanRideClient.fovMultiplier();
    }

    @Inject(method={"getFluidInCamera"}, at={@At(value="HEAD")}, cancellable=true)
    private void snow$insideSnowball(CallbackInfoReturnable<FogType> cir) {
        boolean inside;
        if (!this.initialized || this.level == null) {
            return;
        }
        Vec3 pos = this.position();
        boolean bl = inside = !this.level.getEntitiesOfClass(BigSnowballEntity.class, new AABB(pos, pos).inflate(0.1), b -> b.getSize() >= 0.75f && b.getState() == 0 && b.getBoundingBox().contains(pos)).isEmpty();
        if (inside) {
            cir.setReturnValue(FogType.POWDER_SNOW);
        }
    }
}

