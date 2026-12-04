package com.jaymospowers.mixin;

import net.fabricmc.fabric.impl.networking.server.ServerPlayNetworkAddon;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The server a play connection's Fabric addon belongs to, for {@link LeaveOnServerThreadMixin}. */
@Mixin(value = ServerPlayNetworkAddon.class, remap = false)
public interface ServerPlayNetworkAddonAccessor {
	@Accessor("server")
	MinecraftServer jaymospowers$server();
}
