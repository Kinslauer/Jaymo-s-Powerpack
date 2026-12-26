package com.jaymoskingdoms;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import org.jspecify.annotations.Nullable;

/**
 * Each wayfarer's own fixed look (Andy's patch 8 pick r2: "a fixed look for each of the 24", approved on a page), from
 * {@code data/jaymoskingdoms/wayfarer_looks.json}: MCA's genes (height, build, skin, face, voice), their hair (one of MCA's
 * layered styles, how long, how it's tied, Immersive Hair Growth's type and comb style, its colour, and a beard), and their
 * own clothes ({@code skins/clothing/wayfarer/<id>.png}, drawn by {@code tools/gen_wayfarer_looks.py} under the Reason look
 * rules), locked so nothing dresses them otherwise. Put on once, when they first come ({@link #dress}). Their hair keeps to
 * its length and their beard to its own ({@link #length}, {@link #beard}): nobody's hair grows out of its look.
 */
public final class WayfarerLooks {
	static final String DRESSED = "jaymoskingdoms.wayfarer_dressed";
	/** The look of the hair as {@link HairGrowth} keeps it: a wayfarer's own, never their land's or calling's. */
	static final String HAIR_LOOK = "wayfarer";
	static final String CLOTHES = "jaymoskingdoms:skins/clothing/wayfarer/%s.png";

	/** One wayfarer's look. */
	record Look(Map<String, Float> genes, String[] layers, float length, int tie, String structure, int comb, int bangs, int pose, int colour,
		float beard) {
	}

	private static @Nullable Map<String, Look> looks;

	private WayfarerLooks() {
	}

	static Map<String, Look> looks() {
		if (looks == null) {
			looks = load("wayfarer_looks");
		}
		return looks;
	}

	/** The looks in {@code data/jaymoskingdoms/<file>.json}, by who ({@link FarwatchFolk} keeps its own there too). */
	static Map<String, Look> load(String file) {
		Map<String, Look> out = new HashMap<>();
		try (InputStream in = WayfarerLooks.class.getResourceAsStream("/data/jaymoskingdoms/" + file + ".json")) {
			if (in == null) {
				JaymosKingdoms.LOGGER.warn("No {}.json: its people keep MCA's looks", file);
				return out;
			}
			JsonObject root = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
			for (Map.Entry<String, JsonElement> e : root.entrySet()) {
				if (e.getKey().startsWith("_")) {
					continue;
				}
				JsonObject o = e.getValue().getAsJsonObject();
				Map<String, Float> genes = new HashMap<>();
				for (Map.Entry<String, JsonElement> g : o.getAsJsonObject("genes").entrySet()) {
					genes.put(g.getKey(), g.getValue().getAsFloat());
				}
				JsonObject hair = o.getAsJsonObject("hair");
				out.put(e.getKey(), new Look(genes, layers(hair.get("style").getAsString()), hair.get("length").getAsFloat(),
					tie(hair.get("tie").getAsString()), hair.get("structure").getAsString(), hair.get("comb").getAsInt(),
					hair.has("bangs") ? hair.get("bangs").getAsInt() : 0, hair.has("pose") ? pose(hair.get("pose").getAsString()) : -1,
					Integer.parseInt(hair.get("colour").getAsString().substring(1), 16), hair.get("beard").getAsFloat()));
			}
		} catch (Exception e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read {}.json: its people keep MCA's looks", file, e);
		}
		return out;
	}

	/** MCA's layered style {@code style} ("short_1", "medium_2", "long_3"...) as its five layers: base, bangs, back, front, extra. */
	static String[] layers(String style) {
		String base = "", bangs = "", back = "", front = "", extra = "";
		int n = Integer.parseInt(style.substring(style.indexOf('_') + 1));
		if (style.startsWith("short_")) {
			base = layer("base", n);
			bangs = layer("bangs", n);
			front = n == 3 || n == 5 ? "" : layer("front", n);
		} else if (style.startsWith("medium_")) {
			base = layer("base", n);
			bangs = layer("bangs", n + 6);
			back = layer("back", n);
			front = n == 3 ? "" : layer("front", n + 6);
		} else {
			// (long_1 to long_4, as MCA's own: bases 5, 6, 1, 2; backs 5 to 8; extras on 1 and 3)
			base = layer("base", new int[] {5, 6, 1, 2}[n - 1]);
			bangs = layer("bangs", n + 10);
			back = layer("back", n + 4);
			front = layer("front", n + 10);
			extra = n == 1 ? layer("extra", 1) : n == 3 ? layer("extra", 2) : "";
		}
		return new String[] {base, bangs, back, front, extra};
	}

	private static String layer(String category, int n) {
		return "mca:skins/layered_hair/" + category + "/" + n + ".png";
	}

	private static int tie(String name) {
		return switch (name.toLowerCase(Locale.ROOT)) {
			case "ponytail" -> HairGrowth.PONYTAIL;
			case "bun" -> HairGrowth.BUN;
			case "two_tails" -> HairGrowth.TWO_TAILS;
			case "braid" -> HairGrowth.BRAID;
			case "two_braids" -> HairGrowth.TWO_BRAIDS;
			case "topknot" -> HairGrowth.TOPKNOT;
			default -> HairGrowth.UNTIED;
		};
	}

	private static @Nullable Look of(Entity who) {
		if (!Wayfarers.is(who)) {
			return FarwatchFolk.of(who);
		}
		Wayfarers.Wayfarer w = Wayfarers.cast(who);
		return w == null ? null : looks().get(w.id());
	}

	/** Where tied hair sits, as Immersive Hair Growth has it: "top", "mid" or "bottom" (-1: where the tie puts it). */
	static int pose(String name) {
		return switch (name) {
			case "top" -> 0;
			case "mid" -> 1;
			case "bottom" -> 2;
			default -> -1;
		};
	}

	/** {@code v} ({@code w}) put in their own look, once (again only for one who never was: a body from before looks were fixed). */
	static void dress(ServerLevel level, Villager v, Wayfarers.Wayfarer w) {
		Look look = looks().get(w.id());
		if (look == null || v.entityTags().contains(DRESSED) || !McaCompat.LOADED) {
			return;
		}
		wear(level, v, look, String.format(Locale.ROOT, CLOTHES, w.id()));
		v.addTag(DRESSED);
	}

	/** {@code v} in {@code look} and {@code clothes}, from now on. */
	static void wear(ServerLevel level, Villager v, Look look, String clothes) {
		McaCompat.look(v, look.genes(), clothes);
		HairGrowth.fix(level, v, look.layers(), look.length(), look.tie(),
			new HairGrowth.Shape(look.structure(), look.comb(), look.bangs(), look.pose(), look.colour()), look.beard());
	}

	/** How long a wayfarer's hair stays (body rows), or null for anyone else ({@link HairGrowth}'s cap). */
	static @Nullable Float length(LivingEntity who) {
		Look look = of(who);
		return look == null ? null : look.length();
	}

	/** How long a wayfarer keeps their beard (days grown), or null for anyone else. */
	static @Nullable Float beard(LivingEntity who) {
		Look look = of(who);
		return look == null ? null : look.beard();
	}
}
