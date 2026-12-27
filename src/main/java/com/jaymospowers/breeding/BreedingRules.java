package com.jaymospowers.breeding;

import com.jaymospowers.JaymosPowers;
import com.mojang.datafixers.util.Either;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.tags.TagKey;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class BreedingRules extends SimpleJsonResourceReloadListener<BreedingRules.Rule> {
	record Count(int min, int max) {
		static final Codec<Count> CODEC = RecordCodecBuilder.<Count>create(i -> i.group(
			Codec.intRange(1, 16).fieldOf("min").forGetter(Count::min),
			Codec.intRange(1, 16).fieldOf("max").forGetter(Count::max)
		).apply(i, Count::new)).validate(c -> c.min <= c.max ? DataResult.success(c)
			: DataResult.error(() -> "offspring_count min exceeds max"));
	}

	record Rule(Either<Identifier, TagKey<EntityType<?>>> entity, List<Either<Identifier, TagKey<Item>>> food,
				int cooldownTicks, int loveTicks, boolean inWater, boolean sameKind, Count offspringCount, List<TraitHandler.Spec> traits) {
		static final Codec<Rule> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.either(Identifier.CODEC, TagKey.hashedCodec(Registries.ENTITY_TYPE)).fieldOf("entity").forGetter(Rule::entity),
			Codec.either(Identifier.CODEC, TagKey.hashedCodec(Registries.ITEM)).listOf().fieldOf("food").forGetter(Rule::food),
			Codec.intRange(0, Integer.MAX_VALUE).optionalFieldOf("cooldown_ticks", 6000).forGetter(Rule::cooldownTicks),
			Codec.intRange(1, Integer.MAX_VALUE).optionalFieldOf("love_ticks", 600).forGetter(Rule::loveTicks),
			Codec.BOOL.optionalFieldOf("in_water", false).forGetter(Rule::inWater),
			Codec.BOOL.optionalFieldOf("same_kind", false).forGetter(Rule::sameKind),
			Count.CODEC.optionalFieldOf("offspring_count", new Count(1, 1)).forGetter(Rule::offspringCount),
			TraitHandler.Spec.CODEC.listOf().optionalFieldOf("traits", List.of()).forGetter(Rule::traits)
		).apply(i, Rule::new));

		boolean matches(Mob mob, ItemStack stack) {
			Holder<EntityType<?>> type = mob.getType().builtInRegistryHolder();
			return entity.map(type::is, type::is) && food.stream().anyMatch(f -> f.map(stack.typeHolder()::is, stack.typeHolder()::is));
		}
	}

	private static List<Rule> rules = List.of();

	private BreedingRules() {
		super(Rule.CODEC, FileToIdConverter.json("breeding"));
	}

	static void init() {
		ResourceLoader.get(PackType.SERVER_DATA).registerReloadListener(JaymosPowers.id("breeding"), new BreedingRules());
	}

	@Override
	protected void apply(Map<Identifier, Rule> loaded, ResourceManager manager, ProfilerFiller profiler) {
		// Stable precedence for overlapping tags. Never let a removed rule produce offspring after reload.
		rules = loaded.entrySet().stream().sorted(Map.Entry.comparingByKey()).filter(entry -> {
			for (var spec : entry.getValue().traits()) {
				if (!Breeding.valid(spec)) {
					JaymosPowers.LOGGER.error("Skipping breeding rule {} with invalid trait {}", entry.getKey(), spec);
					return false;
				}
			}
			return true;
		}).map(Map.Entry::getValue).toList();
		Breeding.clear();
	}

	static Rule find(Mob mob, ItemStack stack) {
		for (Rule rule : rules) if (rule.matches(mob, stack)) return rule;
		return null;
	}
}
