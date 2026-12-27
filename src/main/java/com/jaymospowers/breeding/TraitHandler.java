package com.jaymospowers.breeding;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;

/** Runs in JSON order before the offspring is added to the world. Table entries belong to the handler. */
@FunctionalInterface
public interface TraitHandler {
	void inherit(ServerLevel level, Mob first, Mob second, Mob child, Spec spec);

	record Spec(Identifier handler, String inherit, float mutationChance, List<String> mutationTable,
				Map<String, String> hybrids) {
		static final Codec<Spec> CODEC = RecordCodecBuilder.create(i -> i.group(
			Identifier.CODEC.fieldOf("handler").forGetter(Spec::handler),
			Codec.STRING.optionalFieldOf("inherit", "mix").forGetter(Spec::inherit),
			Codec.floatRange(0, 1).optionalFieldOf("mutation_chance", 0F).forGetter(Spec::mutationChance),
			Codec.STRING.listOf().optionalFieldOf("mutation_table", List.of()).forGetter(Spec::mutationTable),
			Codec.unboundedMap(Codec.STRING, Codec.STRING).optionalFieldOf("hybrids", Map.of()).forGetter(Spec::hybrids)
		).apply(i, Spec::new));
	}
}
