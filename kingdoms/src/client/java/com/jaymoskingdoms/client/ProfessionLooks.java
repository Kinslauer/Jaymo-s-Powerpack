package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Professions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import org.jspecify.annotations.Nullable;

/**
 * The game's own job clothes for a profession that has none drawn for the game's villager model. The game's villager
 * and zombie villager put on their job's clothes from {@code textures/entity/<villager|zombie_villager>/profession/<job>.png};
 * our jobs (the cloudwright, the farrier, the sexton...) and some of MCA's have no such file, so a vanilla villager or
 * a zombie villager in one (an MCA villager in our trade who rose as a zombie) was drawn in the purple-and-black
 * missing texture. Such a job wears the nearest of the game's own instead (VillagerProfessionLayer, through
 * {@code ProfessionLookMixin}): the one picked for it here, else the one MCA dresses it as ({@link Professions#clothes}),
 * else the game's job with the same work sound, else the nitwit's plain smock. A job whose file exists (the game's,
 * MCA's guard on a living villager, or one a resource pack adds) keeps its own.
 */
public final class ProfessionLooks {
	/** The game's jobs that have clothes of their own, in the order a work sound is matched against. */
	private static final List<ResourceKey<VillagerProfession>> GAME_JOBS = List.of(VillagerProfession.ARMORER, VillagerProfession.BUTCHER,
		VillagerProfession.CARTOGRAPHER, VillagerProfession.CLERIC, VillagerProfession.FARMER, VillagerProfession.FISHERMAN,
		VillagerProfession.FLETCHER, VillagerProfession.LEATHERWORKER, VillagerProfession.LIBRARIAN, VillagerProfession.MASON,
		VillagerProfession.SHEPHERD, VillagerProfession.TOOLSMITH, VillagerProfession.WEAPONSMITH);

	/** Picked by hand where MCA's look isn't one of the game's, or there is none. */
	private static final Map<String, ResourceKey<VillagerProfession>> PICKED = Map.ofEntries(
		Map.entry("jaymoskingdoms:miner", VillagerProfession.TOOLSMITH),
		Map.entry("jaymoskingdoms:woodcutter", VillagerProfession.FLETCHER),
		Map.entry("jaymoskingdoms:necromancer", VillagerProfession.CLERIC),
		Map.entry("jaymoskingdoms:shaman", VillagerProfession.LEATHERWORKER),
		Map.entry("jaymoskingdoms:blood_witch", VillagerProfession.CLERIC),
		Map.entry("jaymoskingdoms:changer", VillagerProfession.CARTOGRAPHER),
		Map.entry("jaymoskingdoms:cloudwright", VillagerProfession.SHEPHERD),
		Map.entry("jaymoskingdoms:sky_whaler", VillagerProfession.FISHERMAN),
		Map.entry("jaymoskingdoms:ambrosia_farmer", VillagerProfession.FARMER),
		Map.entry("jaymoskingdoms:ruin_keeper", VillagerProfession.LIBRARIAN),
		Map.entry("jaymoskingdoms:jester", VillagerProfession.NITWIT),
		// MCA's own jobs: they have clothes for the living villager only, and the mercenary none at all
		Map.entry("mca:guard", VillagerProfession.ARMORER),
		Map.entry("mca:archer", VillagerProfession.FLETCHER),
		Map.entry("mca:mercenary", VillagerProfession.WEAPONSMITH),
		Map.entry("mca:outlaw", VillagerProfession.LEATHERWORKER),
		Map.entry("mca:adventurer", VillagerProfession.CARTOGRAPHER),
		Map.entry("mca:cultist", VillagerProfession.CLERIC));

	private ProfessionLooks() {
	}

	/**
	 * The game's job whose clothes {@code holder} wears on the {@code folder} model ("villager" or "zombie_villager"),
	 * or null when it has its own (or isn't a job at all).
	 */
	public static @Nullable Holder<VillagerProfession> standIn(ResourceManager resources, String folder, String kind, Holder<?> holder) {
		if (!"profession".equals(kind)) {
			return null;
		}
		Optional<? extends ResourceKey<?>> key = holder.unwrapKey();
		if (key.isEmpty() || !key.get().isFor(Registries.VILLAGER_PROFESSION) || !(holder.value() instanceof VillagerProfession job)) {
			return null;
		}
		Identifier id = key.get().identifier();
		Identifier texture = id.withPath(p -> "textures/entity/" + folder + "/" + kind + "/" + p + ".png");
		if (resources.getResource(texture).isPresent()) {
			return null;
		}
		return BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(nearest(id.toString(), job));
	}

	/** The game's job nearest {@code job} (named {@code name}). */
	static ResourceKey<VillagerProfession> nearest(String name, VillagerProfession job) {
		ResourceKey<VillagerProfession> picked = PICKED.get(name);
		if (picked != null) {
			return picked;
		}
		String clothes = Professions.clothes(name);
		if (clothes != null && clothes.startsWith("minecraft:")) {
			for (ResourceKey<VillagerProfession> game : GAME_JOBS) {
				if (game.identifier().toString().equals(clothes)) {
					return game;
				}
			}
		}
		SoundEvent sound = job.workSound();
		if (sound != null) {
			for (ResourceKey<VillagerProfession> game : GAME_JOBS) {
				if (sound.equals(BuiltInRegistries.VILLAGER_PROFESSION.getOrThrow(game).value().workSound())) {
					return game;
				}
			}
		}
		return VillagerProfession.NITWIT;
	}
}
