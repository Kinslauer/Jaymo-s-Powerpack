package com.jaymoskitchen.client.snow.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.jaymoskitchen.client.snow.SnowAngelClient;
import com.jaymoskitchen.client.snow.clash.ClashClient;
import com.jaymoskitchen.client.snow.frost.FrostClient;

@Mixin(value={KeyboardInput.class})
public abstract class FrostInputMixin
extends ClientInput {
    @Inject(method={"tick"}, at={@At(value="TAIL")})
    private void snow$frozenControls(CallbackInfo ci) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null) {
            return;
        }
        if (SnowAngelClient.selfBusy()) {
            Input in = this.keyPresses;
            this.moveVector = Vec2.ZERO;
            if (!SnowAngelClient.selfLying()) {
                this.keyPresses = new Input(false, false, false, false, false, false, false);
            } else {
                boolean up = in.forward() || in.backward() || in.jump();
                this.keyPresses = new Input(up, false, in.left(), in.right(), false, false, false);
            }
            return;
        }
        if (ClashClient.isActive()) {
            this.keyPresses = new Input(false, false, false, false, false, false, false);
            this.moveVector = Vec2.ZERO;
            return;
        }
        FrostClient.Frost frost = FrostClient.get(client.player.getId());
        int stage = frost.stacks();
        if (stage < 4 && !frost.trapped()) {
            return;
        }
        Input in = this.keyPresses;
        if (frost.trapped()) {
            this.keyPresses = new Input(false, false, false, false, in.jump(), false, false);
            this.moveVector = Vec2.ZERO;
        } else {
            this.keyPresses = stage >= 5 ? new Input(in.forward(), in.backward(), in.left(), in.right(), false, true, false) : new Input(in.forward(), in.backward(), in.left(), in.right(), false, in.shift(), in.sprint());
        }
    }
}

