package com.jaymoskingdoms;

import com.jaymoskingdoms.mixin.SinglePoolElementAccessor;
import com.jaymoskingdoms.mixin.TemplatePoolAccessor;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.levelgen.structure.pools.SinglePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructurePoolElement;
import net.minecraft.world.level.levelgen.structure.pools.StructureTemplatePool;

/**
 * Fewer of the tiny plains huts (Andy's picks, 2026-12-02). Epic Structures: Villages redraws vanilla's plains small
 * houses 1, 5, 6, 7 and 8 as 11 by 9 huts with about six free floor cells, room for a bed and little else, and vanilla's
 * pool gives the five of them ten draws out of the houses' total: a big town came out a row of huts where nobody could be
 * seen working. As each server starts, before any chunk generates, the plains house pool keeps one draw each of huts 1
 * and 8 and none of 5, 6 and 7, so two draws in place of ten; every other house keeps its weight. Only the draw list
 * changes (the pool's own record, and so {@code /place}, are as shipped), and villages already generated keep theirs.
 */
public final class EpicHuts {
	static final Identifier POOL = Identifier.fromNamespaceAndPath("minecraft", "village/plains/houses");
	/** Each hut's draws in the pool after the trim (by its template's path). */
	static final Map<String, Integer> DRAWS = Map.of(
		"village/plains/houses/plains_small_house_1", 1,
		"village/plains/houses/plains_small_house_5", 0,
		"village/plains/houses/plains_small_house_6", 0,
		"village/plains/houses/plains_small_house_7", 0,
		"village/plains/houses/plains_small_house_8", 1);

	private EpicHuts() {
	}

	static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(EpicHuts::trim);
	}

	private static void trim(MinecraftServer server) {
		StructureTemplatePool pool = server.registryAccess().lookupOrThrow(Registries.TEMPLATE_POOL).getValue(POOL);
		if (pool == null) {
			return;
		}
		ObjectArrayList<StructurePoolElement> draws = ((TemplatePoolAccessor) pool).jaymoskingdoms$templates();
		int before = draws.size();
		Map<String, Integer> left = new java.util.HashMap<>(DRAWS);
		ObjectArrayList<StructurePoolElement> kept = new ObjectArrayList<>(before);
		for (StructurePoolElement e : draws) {
			String path = e instanceof SinglePoolElement single
				? ((SinglePoolElementAccessor) single).jaymoskingdoms$template().left().map(Identifier::getPath).orElse("") : "";
			Integer n = left.get(path);
			if (n == null) {
				kept.add(e);
			} else if (n > 0) {
				kept.add(e);
				left.put(path, n - 1);
			}
		}
		if (kept.size() != before) {
			draws.clear();
			draws.addAll(kept);
			JaymosKingdoms.LOGGER.info("Plains villages draw their tiny huts less: {} house draws, from {}", kept.size(), before);
		}
	}
}
