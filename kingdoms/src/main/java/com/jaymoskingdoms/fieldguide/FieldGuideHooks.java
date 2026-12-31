package com.jaymoskingdoms.fieldguide;

import com.evandev.fieldguide.api.AutoPopulateRegistry;
import com.evandev.fieldguide.entry.EntryResolver;
import com.evandev.fieldguide.server.ServerFieldGuideManager;
import com.evandev.fieldguide.server.progress.FieldGuideProgressManager;
import com.evandev.fieldguide.server.progress.PlayerFieldGuideProgress;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import org.jspecify.annotations.Nullable;

/**
 * The only Kingdoms class (with {@code mixin/fieldguide} and {@link Chapters}) that touches Field Guide's own classes; it is
 * loaded only when the mod is ({@link FieldGuide#ON}). Built against Field Guide 1.27.2 for 26.3.
 */
final class FieldGuideHooks {
	private FieldGuideHooks() {
	}

	static void init() {
		// our chapters: "jaymoskingdoms:<chapter>" in a category's auto_populate (data/jaymoskingdoms/fieldguide/categories)
		AutoPopulateRegistry.register("jaymoskingdoms", (chapter, category) -> Chapters.entries(chapter));
		ServerLifecycleEvents.SERVER_STARTING.register(Chapters::starting);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> Chapters.stopped());
	}

	private static @Nullable PlayerFieldGuideProgress progress(ServerPlayer player) {
		return FieldGuideProgressManager.getInstance() == null ? null : FieldGuideProgressManager.getInstance().getProgress(player);
	}

	/** The guide's key for {@code type}'s page ({@code entity:namespace/path}). */
	static Identifier key(EntityType<?> type) {
		return AutoPopulateRegistry.getEntryId(type, true);
	}

	static boolean has(ServerPlayer player, EntityType<?> type) {
		PlayerFieldGuideProgress progress = progress(player);
		return progress != null && progress.isUnlocked(key(type));
	}

	static boolean studyable(EntityType<?> type) {
		ServerFieldGuideManager guide = ServerFieldGuideManager.getInstance();
		Identifier key = key(type);
		return guide != null && guide.hasEntry(key) && !guide.isKillToUnlock(key);
	}

	static boolean grant(ServerPlayer player, EntityType<?> type) {
		PlayerFieldGuideProgress progress = progress(player);
		Identifier key = key(type);
		if (progress == null || ServerFieldGuideManager.getInstance() == null || !ServerFieldGuideManager.getInstance().hasEntry(key)
			|| progress.isUnlocked(key)) {
			return false;
		}
		progress.unlock(player, key, null, false);
		return true;
	}

	static float share(ServerPlayer player, String chapter) {
		PlayerFieldGuideProgress progress = progress(player);
		List<EntityType<?>> members = Chapters.members(chapter);
		if (progress == null || members.isEmpty()) {
			return 0.0F;
		}
		int known = 0;
		for (EntityType<?> type : members) {
			if (progress.isUnlocked(key(type))) {
				known++;
			}
		}
		return known / (float)members.size();
	}

	static Set<String> plantPages(ServerPlayer player) {
		PlayerFieldGuideProgress progress = progress(player);
		Set<String> out = new HashSet<>();
		if (progress == null) {
			return out;
		}
		for (String entry : progress.getUnlockedEntries()) {
			int variant = entry.indexOf('#');
			Identifier id = Identifier.tryParse(variant < 0 ? entry : entry.substring(0, variant));
			if (id == null || !id.getNamespace().equals("block") && !id.getNamespace().equals("item")) {
				continue;
			}
			Identifier raw = EntryResolver.getRawId(id);
			if (raw != null) {
				out.add(raw.toString());
			}
		}
		return out;
	}

	/** The entity type of a page's key, or null when the page is no creature's. Called from the unlock mixin. */
	static @Nullable EntityType<?> typeOf(Identifier key) {
		if (!key.getNamespace().equals("entity")) {
			return null;
		}
		Identifier raw = EntryResolver.getRawId(key);
		return raw == null ? null : BuiltInRegistries.ENTITY_TYPE.getOptional(raw).orElse(null);
	}

	/** Whether the page {@code key} is a plant's (a block or an item), and its raw id; null if not. */
	static @Nullable String plantOf(Identifier key) {
		if (!key.getNamespace().equals("block") && !key.getNamespace().equals("item")) {
			return null;
		}
		Identifier raw = EntryResolver.getRawId(key);
		return raw == null ? null : raw.toString();
	}
}
