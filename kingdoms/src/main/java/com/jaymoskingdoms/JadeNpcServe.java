package com.jaymoskingdoms;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IServerDataProvider;

/**
 * The server half of the "who they serve" line under a person's name in Jade's panel ({@link Allegiances}; Andy's pick
 * r5, 2026-12-18): worked out here for the player looking, who must know the colours or have been told. Only loaded by
 * Jade (registered from {@code client/compat/JadeIntroductions}, which Jade loads on both sides).
 */
public enum JadeNpcServe implements IServerDataProvider<EntityAccessor> {
	INSTANCE;

	public static final Identifier ID = Identifier.fromNamespaceAndPath(JaymosKingdoms.MOD_ID, "npc_serves");
	public static final String KEY = "JkServes";

	@Override
	public void appendServerData(CompoundTag data, EntityAccessor accessor) {
		if (!(accessor.getEntity() instanceof LivingEntity e) || !(accessor.getPlayer() instanceof ServerPlayer viewer)) {
			return;
		}
		Component line = Allegiances.line(viewer, e);
		if (line != null) {
			data.store(KEY, ComponentSerialization.CODEC, line);
		}
	}

	@Override
	public Identifier getUid() {
		return ID;
	}
}
