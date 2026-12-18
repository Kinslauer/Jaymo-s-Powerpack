package com.jaymoskingdoms;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import com.mojang.serialization.Codec;

/**
 * Andy (2026-12-18): "the unknown tags shouldn't be villagers in the future. just unknown male, unknown female, android, and
 * gynoid." His picks: what a stranger of the future goes by before they've told you their name ({@link Introductions#what}),
 * wherever a name would show (the talk box, the card, Jade, MCA's screens, chat):
 * <ul>
 * <li>the future's people (the rooftop crews and holdouts, the Omen pilots, the Maw's holdouts, any of MCA's people in Powers'
 * future): "Unknown Male" / "Unknown Female", their own name once they've given it;</li>
 * <li>the Frostborn troopers: "Frostborn" (his pick n1);</li>
 * <li>the androids: "Android" for a man's body, "Gynoid" for a woman's, always: they only bark, so their MCA name never shows.</li>
 * </ul>
 * Kept on the person ({@link #KIND}), saved and synced, so it goes with one who follows you home and the client can name them.
 * Set when they come into a world ({@link #mark}), and checked again whenever the server names them.
 */
public final class FutureLabels {
	/** Powers' future (Los Perrito). */
	public static final ResourceKey<Level> FUTURE = ResourceKey.create(Registries.DIMENSION, Identifier.fromNamespaceAndPath("jaymospowers", "future"));
	/** What they are: one of {@link #PERSON}, {@link #FROSTBORN}, {@link #ANDROID}. */
	public static final String PERSON = "person", FROSTBORN = "frostborn", ANDROID = "android";
	/** Powers' Maw holdouts' walker pilots (MawHoldouts.PILOT_TAG). */
	static final String MAW_PILOT_TAG = "jaymospowers_maw_pilot";

	/** On one of the future's people: what they are ({@link #PERSON}, {@link #FROSTBORN}, {@link #ANDROID}). Saved and synced to all. */
	public static final AttachmentType<String> KIND = AttachmentRegistry.create(JaymosKingdoms.id("future_label"),
		builder -> builder.persistent(Codec.STRING).syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));

	private FutureLabels() {
	}

	static void register() {
		JaymosKingdoms.LOGGER.debug("future label attachment: {}", KIND);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> mark(entity));
	}

	/** Gives {@code e} its {@link #KIND} if it's one of the future's people and hasn't got it (server only). */
	static void mark(Entity e) {
		if (e.level().isClientSide() || e.hasAttached(KIND)) {
			return;
		}
		String kind = kindOf(e);
		if (kind != null) {
			e.setAttached(KIND, kind);
		}
	}

	/** What {@code e} is, read from Powers' tags and where it is (server only: tags aren't synced). */
	static @Nullable String kindOf(Entity e) {
		if (!mcaPerson(e)) {
			return null;
		}
		var tags = e.entityTags();
		if (tags.contains(ZFighterFolk.ANDROID_TAG)) {
			return ANDROID;
		}
		if (tags.contains(ZFighterFolk.TROOPER_TAG)) {
			return FROSTBORN;
		}
		if (tags.contains(ZFighterFolk.SURVIVOR_TAG) || tags.contains(ZFighterFolk.PILOT_TAG) || tags.contains(MAW_PILOT_TAG)) {
			return PERSON;
		}
		// anyone else of MCA's people in the future, but Powers' own characters there (the Tinkerer), who keep their part
		return e.level().dimension() == FUTURE && ZFighterFolk.kind(e) == null ? PERSON : null;
	}

	/** One of MCA's people (a man's or a woman's body). */
	static boolean mcaPerson(Entity e) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
		return "mca".equals(id.getNamespace()) && id.getPath().endsWith("villager") && !(e instanceof Folk);
	}

	/** {@code e}'s {@link #KIND}, or null if it isn't one of the future's people. On the server it's worked out if it's missing. */
	public static @Nullable String of(Entity e) {
		String kind = e.getAttached(KIND);
		if (kind == null && !e.level().isClientSide()) {
			mark(e);
			kind = e.getAttached(KIND);
		}
		return kind;
	}

	/** An android: never named, whoever you are. */
	public static boolean android(Entity e) {
		return ANDROID.equals(of(e));
	}

	/** What a stranger of the future goes by ({@code kind}: their {@link #KIND}). */
	static Component label(Entity e, String kind) {
		boolean woman = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).getPath().startsWith("female");
		return switch (kind) {
			case ANDROID -> Component.translatable(woman ? "identity.jaymoskingdoms.gynoid" : "identity.jaymoskingdoms.android");
			case FROSTBORN -> Component.translatable("identity.jaymoskingdoms.frostborn");
			default -> Component.translatable(woman ? "identity.jaymoskingdoms.unknown_female" : "identity.jaymoskingdoms.unknown_male");
		};
	}
}
