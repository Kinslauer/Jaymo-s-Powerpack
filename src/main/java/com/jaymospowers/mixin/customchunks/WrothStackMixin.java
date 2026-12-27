package com.jaymospowers.mixin.customchunks;

import codx.customchunks.StackBuilder;
import codx.customchunks.StackDefinition;
import codx.customchunks.gen.StackedChunkGenerator;
import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.wroth.Wroth;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.storage.LevelResource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The {@link Wroth} is our world's double, so where our Overworld is a stack (One Dimension, through CustomChunks; CodxIO, both
 * shipped unchanged) the Wroth is one too, the same realms in the same order with its own land in the place of ours: the same
 * long way up to space, islands and clouds of its own overhead, a Nether of its own underneath. CustomChunks lays out any
 * number of stacks but takes only one dimension's place, so the Wroth's is put in here, just after the Overworld's.
 * <p>
 * The first time, the Wroth's bands are put at the Overworld's own heights as that world has them written down, so a height means
 * the same realm in both ({@code compat.Stacked}). Land of the Wroth made before this stays as it is, with open sky over it.
 */
@Mixin(value = StackBuilder.class, remap = false)
abstract class WrothStackMixin {
	/** A dimension type of its own, which CustomChunks fits to the stack: the Wroth's own must stay as it is, for its band. */
	@Unique
	private static final ResourceKey<DimensionType> JAYMOSPOWERS$TYPE = ResourceKey.create(Registries.DIMENSION_TYPE, JaymosPowers.id("wroth_stacked"));

	@Shadow
	static <T> void replace(Registry<T> registry, Holder.Reference<T> reference, T value) {
		throw new AssertionError();
	}

	@Inject(method = "replaceDimensions", at = @At("RETURN"))
	private static void jaymospowers$stackTheWroth(MinecraftServer server, Registry<LevelStem> stems,
			CallbackInfoReturnable<Map<ResourceKey<LevelStem>, LevelStem>> cir) {
		LevelStem home = stems.getValue(LevelStem.OVERWORLD);
		ResourceKey<LevelStem> key = Registries.levelToLevelStem(Wroth.LEVEL);
		Holder.Reference<LevelStem> wroth = stems.get(key).orElse(null);
		Holder.Reference<DimensionType> type = server.registryAccess().lookupOrThrow(Registries.DIMENSION_TYPE).get(JAYMOSPOWERS$TYPE).orElse(null);
		if (home == null || !(home.generator() instanceof StackedChunkGenerator stacked) || wroth == null || type == null
			|| wroth.value().generator() instanceof StackedChunkGenerator) {
			return;
		}
		StackDefinition ours = stacked.definition();
		if (!ours.bands().contains(Level.OVERWORLD) || ours.bands().contains(Wroth.LEVEL)) {
			return;
		}
		List<ResourceKey<Level>> bands = ours.bands().stream().map(WrothStackMixin::jaymospowers$double).toList();
		Map<ResourceKey<Level>, Integer> gaps = new LinkedHashMap<>();
		ours.gapsBelow().forEach((band, gap) -> gaps.put(jaymospowers$double(band), gap));
		jaymospowers$sameHeights(server);
		cir.getReturnValue().put(key, wroth.value());
		replace(stems, wroth, new LevelStem(type, new StackedChunkGenerator(new StackDefinition(bands, Optional.of(Wroth.LEVEL), ours.includeOthers(),
			ours.exclude(), ours.gap(), gaps, ours.trim(), ours.separateSkies(), Optional.of(Wroth.LEVEL), ours.scalePortals()))));
		JaymosPowers.LOGGER.info("The Wroth is stacked as the Overworld is: {}", bands.stream().map(band -> band.identifier().toString()).toList());
	}

	@Unique
	private static ResourceKey<Level> jaymospowers$double(ResourceKey<Level> band) {
		return band == Level.OVERWORLD ? Wroth.LEVEL : band;
	}

	/** Writes down the Wroth's band heights as the Overworld's, if this world has the Overworld's and not yet the Wroth's. */
	@Unique
	private static void jaymospowers$sameHeights(MinecraftServer server) {
		Path folder = server.getWorldPath(LevelResource.ROOT).resolve("customchunks");
		Path ours = folder.resolve("minecraft_overworld.json"), theirs = folder.resolve("jaymospowers_wroth.json");
		if (!Files.exists(ours) || Files.exists(theirs)) {
			return;
		}
		try {
			String heights = Files.readString(ours, StandardCharsets.UTF_8);
			Files.writeString(theirs, heights.replace("\"" + Level.OVERWORLD.identifier() + "\"", "\"" + Wroth.LEVEL.identifier() + "\""), StandardCharsets.UTF_8);
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't put the Wroth's bands at the Overworld's heights; they're laid out afresh", e);
		}
	}
}
