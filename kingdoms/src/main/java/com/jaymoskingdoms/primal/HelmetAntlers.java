package com.jaymoskingdoms.primal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * The antlers fixed to a helmet ({@link HelmetAntlersRecipe}): which breed's on each side of its wearer's head
 * ({@link DeerBreed#coat}; empty for none). A look only.
 */
public record HelmetAntlers(String left, String right) {
	public static final Codec<HelmetAntlers> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.STRING.optionalFieldOf("left", "").forGetter(HelmetAntlers::left),
		Codec.STRING.optionalFieldOf("right", "").forGetter(HelmetAntlers::right)
	).apply(i, HelmetAntlers::new));
	public static final StreamCodec<RegistryFriendlyByteBuf, HelmetAntlers> STREAM_CODEC = StreamCodec.composite(
		ByteBufCodecs.STRING_UTF8, HelmetAntlers::left, ByteBufCodecs.STRING_UTF8, HelmetAntlers::right, HelmetAntlers::new);
	public static final HelmetAntlers NONE = new HelmetAntlers("", "");

	public boolean bare() {
		return this.left.isEmpty() && this.right.isEmpty();
	}
}
