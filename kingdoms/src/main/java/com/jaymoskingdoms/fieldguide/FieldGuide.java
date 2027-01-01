package com.jaymoskingdoms.fieldguide;

import java.util.List;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

/**
 * Field Guide (code MIT, evanbones and Kobber; shipped unchanged in Powers' pack): the safe way in for the rest of Kingdoms.
 * Every call here works without the mod (it does nothing, or answers no); only {@link FieldGuideHooks} and the
 * {@code mixin/fieldguide} classes touch the mod's own classes, and only when it is loaded.
 *
 * <p>What a page is: one entry of the guide, unlocked for one player (a beast seen through a spyglass, a plant picked).
 * The rest of the tie-ins (Rangers, Druids, everyone) are in {@link FieldGuideTies}; the chapters in {@link Chapters}.
 */
public final class FieldGuide {
	/** Whether Field Guide is loaded. */
	public static final boolean ON = FabricLoader.getInstance().isModLoaded("fieldguide");

	private FieldGuide() {
	}

	/** Called from Kingdoms' init. */
	public static void init() {
		FieldGuideTies.init();
		Studying.init();
		if (ON) {
			FieldGuideHooks.init();
		}
	}

	/** Whether {@code player} has a page for {@code type}. */
	public static boolean has(ServerPlayer player, EntityType<?> type) {
		return ON && FieldGuideHooks.has(player, type);
	}

	/** Whether the guide has a page for {@code type} that looking at one can give (not one only a kill gives). */
	public static boolean studyable(EntityType<?> type) {
		return ON && FieldGuideHooks.studyable(type);
	}

	/** Gives {@code player} the page for {@code type}, if the guide has one. True if it was new. */
	public static boolean grant(ServerPlayer player, EntityType<?> type) {
		return ON && FieldGuideHooks.grant(player, type);
	}

	/** Spoor read (Kitchen's droppings): the kind of animal that left it gets its page. */
	public static void told(ServerPlayer player, EntityType<?> type) {
		grant(player, type);
	}

	/** A beast read by its prints ({@link com.jaymoskingdoms.fight.stealth.TrailReading}): it gets its page, if it's still about. */
	public static void tracked(ServerPlayer player, @Nullable Entity maker) {
		if (maker != null && maker.isAlive() && !(maker instanceof Player)) {
			grant(player, maker.getType());
		}
	}

	/** How much of chapter {@code chapter} ({@link Chapters}) {@code player} has pages for, 0 to 1 (0 with none or no mod). */
	public static float share(ServerPlayer player, String chapter) {
		return ON ? FieldGuideHooks.share(player, chapter) : 0.0F;
	}

	/** The beasts of chapter {@code chapter} (empty without the mod or before the server has sorted them). */
	public static List<EntityType<?>> members(String chapter) {
		return ON ? Chapters.members(chapter) : List.of();
	}

	/** The chapter {@code type} is in, or null. */
	public static @Nullable String chapterOf(EntityType<?> type) {
		return ON ? Chapters.of(type) : null;
	}

	/** The ids of the plant pages {@code player} has (blocks and items: {@code namespace:path}). */
	public static Set<String> plantPages(ServerPlayer player) {
		return ON ? FieldGuideHooks.plantPages(player) : Set.of();
	}
}
