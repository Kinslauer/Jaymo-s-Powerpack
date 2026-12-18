package com.jaymoskingdoms.client.compat;

import com.jaymoskingdoms.JadeNpcServe;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.Identifier;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.config.IPluginConfig;

/**
 * The client half of {@link JadeNpcServe}: the line under a person's name saying whom they serve ("Guard of the fief of
 * Aldmoor", "Redfang's camp", "Serves no realm"), when the server says you know it.
 */
enum JadeNpcServeClient implements IEntityComponentProvider {
	INSTANCE;

	@Override
	public void appendTooltip(ITooltip tooltip, EntityAccessor accessor, IPluginConfig config) {
		accessor.getServerData().read(JadeNpcServe.KEY, ComponentSerialization.CODEC)
			.ifPresent(line -> tooltip.add(line.copy().withStyle(ChatFormatting.GRAY)));
	}

	@Override
	public Identifier getUid() {
		return JadeNpcServe.ID;
	}

	@Override
	public int getDefaultPriority() {
		// under the name, just below what they're doing
		return -9990;
	}
}
