package com.jaymoskitchen.pw.api;

/** Stand-in for Powers' power type: Kitchen has no powers, so nothing is ever one. */
public interface Power {
	int color();

	default void flourish(net.minecraft.server.level.ServerPlayer player, int tier) {
	}
}
