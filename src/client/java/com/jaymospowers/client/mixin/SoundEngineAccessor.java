package com.jaymospowers.client.mixin;

import com.google.common.collect.Multimap;
import java.util.Map;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.client.sounds.ChannelAccess;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.sounds.SoundSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The sounds playing by their volume slider, and each one's channel, for MusicFilter (both read on the game's thread). */
@Mixin(SoundEngine.class)
public interface SoundEngineAccessor {
	@Accessor("instanceBySource")
	Multimap<SoundSource, SoundInstance> jaymospowers$bySource();

	@Accessor("instanceToChannel")
	Map<SoundInstance, ChannelAccess.ChannelHandle> jaymospowers$channels();
}
