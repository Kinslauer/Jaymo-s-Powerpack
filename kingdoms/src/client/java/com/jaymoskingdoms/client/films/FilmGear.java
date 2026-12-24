package com.jaymoskingdoms.client.films;

import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.films.FilmActor;
import com.mojang.blaze3d.platform.NativeImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.resources.model.EquipmentAssetManager;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;
import org.jspecify.annotations.Nullable;

/**
 * The armour a film's actor wears. Andy: "They should all be wearing real armor too". An actor's body is jointed (an
 * elbow, a knee, a waist), so the game's own armour models, which are stiff from shoulder to wrist, can't go over it.
 * Instead what the actor really has on (its head, chest, legs and feet slots) is drawn onto its skin's outer layer from
 * that armour's own textures, as this game has them loaded (so a resource pack's steel is the film's steel): the helmet
 * on the hat, the chestplate on the jacket and sleeves, the leggings on the jacket and trousers, the boots on the
 * trousers, each face of each part copied to where the skin has it (the left limbs mirrored from the right, as armour
 * is). Armour that isn't drawn the plain way (no equipment asset, or a texture that isn't 64 by 32) leaves the skin as
 * it was painted. One texture is made per skin and set of armour, the first time it is drawn.
 *
 * <p>The line's armour has been fought in (Andy: "their armor is too shiny, it should be at max dirtiness and bloody
 * grime"): on a skin of the {@link #FOUGHT_IN} kind what is worn is dulled, caked with mud (thicker toward the foot of
 * each piece) and splashed with old blood, each man's his own way.
 */
final class FilmGear {
	static final EquipmentSlot[] SLOTS = {EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.CHEST, EquipmentSlot.HEAD};
	/** Less solid than this (0-255) and a pixel of the armour is left out. */
	static final int SOLID = 24;
	/** Skins whose armour is drawn filthy, and what leather is the colour of when nobody has dyed it. */
	static final String FOUGHT_IN = "soldier_";
	static final int LEATHER = 0xA06540;
	/**
	 * The dirt: how much of the armour's own light is left, how much of a pixel the mud takes at the least and at the most,
	 * the mud's two colours and dried blood's, how many splashes of blood a man has on him (and up to how many more) and
	 * how wide the widest is (pixels).
	 */
	static final float DULL = 0.6F, MUD_LEAST = 0.3F, MUD_MOST = 0.85F, BLOOD_DEEP = 0.82F;
	static final int MUD = 0x43362A, MUD_DARK = 0x221B15, BLOOD = 0x4F0D0B, SPLASHES = 7, SPLASHES_MORE = 5, SPLASH_WIDE = 3;

	/**
	 * The Quiet One's suit is the pack's white symbiote (Andy: "can you redo the suit with the white symbiote instead? it's
	 * supposed to adapt to the armor he is in, and become the cape at rest"). Where Powers is loaded to give its look, his
	 * skins are made from Powers' own white suit: all of him is under it on the whole suit ({@link #SUIT}), his trunk and
	 * arms on the half-grown one ({@link #HALF_SUIT}, over his rags: the symbiote's suit grows body first, then the arms,
	 * then the head and legs). The patches a skin carries beside its body (the cloth his cloak, its ribbons and its cords
	 * are cut from) stay the skin's own. Without Powers the skins are as they were painted.
	 */
	static final Identifier WHITE_SUIT = Identifier.fromNamespaceAndPath("jaymospowers", "textures/entity/web_symbiote_suit_white.png");
	static final String SUIT = "stranger", HALF_SUIT = "stranger_half", RAGS = "stranger_rags";
	/** The skin's boxes the half-grown suit has reached ({u, v, w, h}): the trunk and both arms, the skin and its outer layer. */
	static final int[][] HALF_GROWN = {{16, 16, 24, 16}, {16, 32, 24, 16}, {40, 16, 16, 16}, {40, 32, 16, 16}, {32, 48, 16, 16}, {48, 48, 16, 16}};
	/** The column of a skin its patches are in ({u, v, w, h}; tools/gen_film_actor.py's FLESH, IVORY and CLOTH): no body part is drawn from it. */
	static final int[] PATCHES = {56, 16, 8, 32};
	/**
	 * The armour he weaves on is the same symbiote in that armour's shape: the armour's own light and shade, in the suit's
	 * white. A pixel of the suit lighter than SUIT_LIGHT (0-1) is its white (its eye rings and teeth are black); the
	 * armour's light, against its own average, is kept between WOVEN_LEAST and WOVEN_MOST, deepened by WOVEN_DEPTH and
	 * dulled to WOVEN_DULL of the suit's white.
	 */
	static final float SUIT_LIGHT = 0.5F, WOVEN_LEAST = 0.45F, WOVEN_MOST = 1.25F, WOVEN_DEPTH = 1.7F, WOVEN_DULL = 0.86F;

	private static final Map<String, Identifier> MADE = new HashMap<>();
	static @Nullable EquipmentAssetManager assets;

	private FilmGear() {
	}

	/** A cast skin that is a player's own: {@code PLAYER + <their uuid>}. */
	static final String PLAYER = "@player:";

	/** The skin of the player with id {@code uuid} in this level, or the default skin for that id if they're not here. */
	private static Identifier playerSkin(String uuid) {
		Minecraft minecraft = Minecraft.getInstance();
		java.util.UUID id;
		try {
			id = java.util.UUID.fromString(uuid);
		} catch (IllegalArgumentException e) {
			return net.minecraft.client.resources.DefaultPlayerSkin.getDefaultTexture();
		}
		if (minecraft.level != null) {
			for (net.minecraft.client.player.AbstractClientPlayer player : minecraft.level.players()) {
				if (player.getUUID().equals(id)) {
					return player.getSkin().body().texturePath();
				}
			}
		}
		return net.minecraft.client.resources.DefaultPlayerSkin.get(id).body().texturePath();
	}

	/** What {@code actor} wears, as one word ("" for nothing): the same for the same armour on the same shape of arm. */
	static String key(FilmActor actor) {
		StringBuilder key = new StringBuilder();
		boolean any = false;
		for (EquipmentSlot slot : SLOTS) {
			ItemStack worn = actor.getItemBySlot(slot);
			any |= !worn.isEmpty();
			key.append(worn.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(worn.getItem()).toString()).append(',');
		}
		String worn = any ? key.append(actor.body == FilmActor.SLIM ? "slim" : "wide").toString() : "";
		return actor.close || actor.cloth != 0 ? worn + ";" + (actor.close ? "close" : "") + ";" + Integer.toHexString(actor.cloth) : worn;
	}

	/** {@code skin} with the armour of {@code key} on it. */
	static Identifier texture(String skin, String key) {
		if (skin.startsWith(PLAYER)) {
			// a real player cast as themselves (the Second Defence's morning): their own skin, as their game has it
			return playerSkin(skin.substring(PLAYER.length()));
		}
		if (skin.indexOf(DRESSED) >= 0) {
			// one of the townsfolk: a face of the pack's in clothes from its wardrobe
			Identifier face = skinOf(skin.substring(0, skin.indexOf(DRESSED)));
			return MADE.computeIfAbsent(skin + "|" + key, k -> {
				NativeImage img = dressed(face, skin.split("\\" + DRESSED, -1));
				return img == null ? face : make(face, img, key, MADE.size());
			});
		}
		// (a skin named with a folder is another of the pack's: "guard/cold_3" is a guard's face)
		Identifier plain = JaymosKingdoms.id("textures/entity/" + (skin.indexOf('/') < 0 ? "film/" : "") + skin + ".png");
		boolean suit = skin.equals(SUIT) || skin.equals(HALF_SUIT);
		return key.isEmpty() && !suit ? plain : MADE.computeIfAbsent(skin + "|" + key, k -> make(plain, suit ? suited(skin.equals(SUIT)) : null, key, MADE.size()));
	}

	/**
	 * A skin put together from the pack's own parts, named "face+clothes" and then any hair, each after another
	 * {@link #DRESSED}: "guard/cold_0+lady/blue_2+braid". The face is one of the pack's whole skins, or one of the
	 * game's own ("minecraft:player/wide/alex"): its head is kept, and its skin's colour is what shows at a cuff or a
	 * collar. The clothes are from the wardrobe the game's
	 * own villagers are dressed from ({@code skins/clothing}); the hair is a layer of {@code skins/layered_hair} or a
	 * beard of {@code skins/beard}, in the colour of the hair the face has. A "+mask:" part gives that much of the head
	 * (0-100) to another of the pack's skins, whose head lies so many rows down its sheet:
	 * "+mask:creatures/shapeshifter:40:19" is a face partly gone ({@link #slip}).
	 */
	static final char DRESSED = '+';
	static final String MASK = "mask:";
	/** A skin's body, part by part ({u, v, w, h}): the legs, the trunk and the arms, under the clothes; and the head's two layers. */
	static final int[][] BODY = {{0, 16, 16, 16}, {16, 16, 24, 16}, {40, 16, 16, 16}, {16, 48, 16, 16}, {32, 48, 16, 16}};
	static final int[][] HEAD = {{0, 0, 32, 16}, {32, 0, 32, 16}};
	static final String[] HAIR = {"layered_hair/back/", "layered_hair/front/", "layered_hair/extra/", "beard/"};

	/** The mean colour of {@code img}'s solid pixels in the box at {@code u, v}. */
	private static int mean(NativeImage img, int u, int v, int w, int h) {
		int red = 0, green = 0, blue = 0, n = 0;
		for (int y = v; y < v + h; y++) {
			for (int x = u; x < u + w; x++) {
				int pixel = img.getPixel(x, y);
				if (ARGB.alpha(pixel) >= SOLID) {
					red += ARGB.red(pixel);
					green += ARGB.green(pixel);
					blue += ARGB.blue(pixel);
					n++;
				}
			}
		}
		return n == 0 ? 0xFFB08868 : ARGB.color(255, red / n, green / n, blue / n);
	}

	/** {@code over} laid on {@code img} (each pixel by how solid it is), in {@code tint} if that isn't -1, within the box. */
	private static void lay(NativeImage img, NativeImage over, int tint, int u, int v, int w, int h, float share) {
		for (int y = v; y < v + h; y++) {
			for (int x = u; x < u + w; x++) {
				int pixel = over.getPixel(x, y), alpha = ARGB.alpha(pixel);
				if (alpha < SOLID) {
					continue;
				}
				int ink = ARGB.opaque(tint == -1 ? pixel : ARGB.multiply(ARGB.opaque(pixel), ARGB.opaque(tint))), under = img.getPixel(x, y);
				float much = alpha / 255.0F * share;
				img.setPixel(x, y, ARGB.alpha(under) < SOLID ? ARGB.color(Math.round(255.0F * much), ink) : ARGB.color(ARGB.alpha(under), ARGB.srgbLerp(much, ARGB.opaque(under), ink)));
			}
		}
	}

	/**
	 * {@code share} of {@code img}'s face gone to {@code other}'s, a few squares at a time and always the same ones first
	 * (so a face shown at 30 and then at 50 only loses more): each square of the head that goes takes the other's, whose head
	 * lies {@code down} rows down its sheet, and loses whatever hair or hat lay over it.
	 */
	private static void slip(NativeImage img, NativeImage other, int down, float share) {
		int[] head = HEAD[0], hat = HEAD[1];
		for (int y = 0; y < head[3]; y++) {
			for (int x = 0; x < head[2]; x++) {
				int mix = x * 374761393 + y * 668265263;
				mix = (mix ^ mix >>> 13) * 1274126177;
				int theirs = other.getPixel(x, down + y);
				if (((mix ^ mix >>> 16) & 0xFFFF) / 65536.0F >= share || ARGB.alpha(theirs) < SOLID) {
					continue;
				}
				img.setPixel(head[0] + x, head[1] + y, ARGB.opaque(theirs));
				img.setPixel(hat[0] + x, hat[1] + y, 0);
			}
		}
	}

	/** One of the pack's entity skins by its short name ("guard/cold_3"), or the game's own with its namespace before it ("minecraft:player/wide/alex"). */
	private static Identifier skinOf(String name) {
		int colon = name.indexOf(':');
		return colon < 0 ? JaymosKingdoms.id("textures/entity/" + name + ".png")
			: Identifier.fromNamespaceAndPath(name.substring(0, colon), "textures/entity/" + name.substring(colon + 1) + ".png");
	}

	private static @Nullable NativeImage dressed(Identifier face, String[] parts) {
		NativeImage img = read(face);
		if (img == null || img.getWidth() != 64 || img.getHeight() != 64) {
			if (img != null) {
				img.close();
			}
			return null;
		}
		// the skin's colour between the eyes and down the nose, the hair's on the crown of the head
		int tone = mean(img, 11, 12, 2, 2), hair = mean(img, 8, 0, 8, 8);
		NativeImage clothes = parts.length < 2 || parts[1].isEmpty() ? null : read(JaymosKingdoms.id("skins/clothing/" + parts[1] + ".png"));
		if (clothes != null && clothes.getWidth() == 64 && clothes.getHeight() == 64) {
			for (int[] box : BODY) {
				for (int y = box[1]; y < box[1] + box[3]; y++) {
					for (int x = box[0]; x < box[0] + box[2]; x++) {
						img.setPixel(x, y, tone);
					}
				}
			}
			for (int i = 1; i < OUTER.length; i++) {
				for (int y = OUTER[i][1]; y < OUTER[i][1] + OUTER[i][3]; y++) {
					for (int x = OUTER[i][0]; x < OUTER[i][0] + OUTER[i][2]; x++) {
						img.setPixel(x, y, 0);
					}
				}
			}
			lay(img, clothes, -1, 0, 16, 56, 48, 1.0F);
		}
		if (clothes != null) {
			clothes.close();
		}
		for (int i = 2; i < parts.length; i++) {
			if (parts[i].startsWith(MASK)) {
				String[] mask = parts[i].substring(MASK.length()).split(":");
				NativeImage other = read(skinOf(mask[0]));
				int down = mask.length > 2 ? Integer.parseInt(mask[2]) : 0;
				if (other != null && other.getWidth() >= HEAD[0][2] && other.getHeight() >= down + HEAD[0][3]) {
					slip(img, other, down, mask.length > 1 ? Mth.clamp(Integer.parseInt(mask[1]) / 100.0F, 0.0F, 1.0F) : 1.0F);
				}
				if (other != null) {
					other.close();
				}
				continue;
			}
			for (String folder : HAIR) {
				NativeImage layer = read(JaymosKingdoms.id("skins/" + folder + parts[i] + ".png"));
				if (layer == null) {
					continue;
				}
				if (layer.getWidth() == 64 && layer.getHeight() == 64) {
					// (the layers are drawn in greys, to be dyed: lifted, so the hair they add is no darker than the hair it joins)
					int dye = ARGB.color(255, Math.min(255, ARGB.red(hair) * 4 / 3), Math.min(255, ARGB.green(hair) * 4 / 3), Math.min(255, ARGB.blue(hair) * 4 / 3));
					lay(img, layer, dye, 0, 0, 56, 64, 1.0F);
				}
				layer.close();
				break;
			}
		}
		return img;
	}

	/** The outer layer of a skin, box by box ({u, v, w, h}): the hat, the jacket, the sleeves and the trouser legs. */
	static final int[][] OUTER = {{32, 0, 32, 16}, {16, 32, 24, 16}, {40, 32, 16, 16}, {48, 48, 16, 16}, {0, 32, 16, 16}, {0, 48, 16, 16}};
	/** Where a skin carries its cloak's cloth ({u, v, w, h}; tools/gen_film_actor.py's CLOTH), and the wool a cloak of another colour is cut from. */
	static final int[] CLOTH = {56, 32, 8, 16};
	static final Identifier WOOL = Identifier.withDefaultNamespace("textures/block/white_wool.png");

	/** {@code img}'s outer layer taken off, so that harness sits close on the body under it. */
	private static void bare(NativeImage img) {
		for (int[] box : OUTER) {
			for (int y = box[1]; y < box[1] + box[3]; y++) {
				for (int x = box[0]; x < box[0] + box[2]; x++) {
					img.setPixel(x, y, 0);
				}
			}
		}
	}

	/** {@code img}'s cloak cloth as wool dyed {@code colour}. */
	private static void cloth(NativeImage img, int colour) {
		NativeImage wool = read(WOOL);
		for (int y = 0; y < CLOTH[3]; y++) {
			for (int x = 0; x < CLOTH[2]; x++) {
				int weave = wool == null ? -1 : wool.getPixel(x % wool.getWidth(), y % wool.getHeight());
				img.setPixel(CLOTH[0] + x, CLOTH[1] + y, ARGB.opaque(ARGB.multiply(ARGB.opaque(weave), ARGB.opaque(colour))));
			}
		}
		if (wool != null) {
			wool.close();
		}
	}

	/** His skin in Powers' white suit, {@code whole} or half grown; null where Powers isn't there to give it. */
	private static @Nullable NativeImage suited(boolean whole) {
		NativeImage suit = read(WHITE_SUIT), img = suit == null ? null : read(JaymosKingdoms.id("textures/entity/film/" + (whole ? SUIT : RAGS) + ".png"));
		if (img == null || suit.getWidth() != 64 || suit.getHeight() != 64 || img.getWidth() != 64 || img.getHeight() != 64) {
			if (suit != null) {
				suit.close();
			}
			if (img != null) {
				img.close();
			}
			return null;
		}
		for (int[] box : whole ? new int[][] {{0, 0, 64, 64}} : HALF_GROWN) {
			for (int y = box[1]; y < box[1] + box[3]; y++) {
				for (int x = box[0]; x < box[0] + box[2]; x++) {
					boolean patch = x >= PATCHES[0] && x < PATCHES[0] + PATCHES[2] && y >= PATCHES[1] && y < PATCHES[1] + PATCHES[3];
					int pixel = suit.getPixel(x, y);
					if (!patch && ARGB.alpha(pixel) >= SOLID) {
						img.setPixel(x, y, ARGB.opaque(pixel));
					}
				}
			}
		}
		suit.close();
		return img;
	}

	/**
	 * {@code armour}'s texture as the white symbiote in its shape (see {@link #WOVEN_DULL}), made once and named for
	 * {@code set}; the armour's own texture where Powers isn't there to give the suit's white, or the armour isn't.
	 */
	static Identifier woven(Identifier armour, String set) {
		NativeImage suit = read(WHITE_SUIT), img = suit == null ? null : read(armour);
		if (img == null) {
			if (suit != null) {
				suit.close();
			}
			return armour;
		}
		// the suit's white: the average of everything light on it
		double red = 0.0, green = 0.0, blue = 0.0, light = 0.0;
		int whites = 0, solid = 0;
		for (int y = 0; y < suit.getHeight(); y++) {
			for (int x = 0; x < suit.getWidth(); x++) {
				int pixel = suit.getPixel(x, y);
				if (ARGB.alpha(pixel) >= SOLID && light(pixel) > SUIT_LIGHT) {
					red += ARGB.red(pixel);
					green += ARGB.green(pixel);
					blue += ARGB.blue(pixel);
					whites++;
				}
			}
		}
		suit.close();
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int pixel = img.getPixel(x, y);
				if (ARGB.alpha(pixel) >= SOLID) {
					light += light(pixel);
					solid++;
				}
			}
		}
		if (whites == 0 || solid == 0 || light <= 0.0) {
			img.close();
			return armour;
		}
		red /= whites;
		green /= whites;
		blue /= whites;
		light /= solid;
		for (int y = 0; y < img.getHeight(); y++) {
			for (int x = 0; x < img.getWidth(); x++) {
				int pixel = img.getPixel(x, y);
				if (ARGB.alpha(pixel) < SOLID) {
					continue;
				}
				double shade = WOVEN_DULL * Math.pow(Mth.clamp(light(pixel) / light, WOVEN_LEAST, WOVEN_MOST), WOVEN_DEPTH);
				img.setPixel(x, y, ARGB.color(ARGB.alpha(pixel), (int)Math.min(255.0, red * shade), (int)Math.min(255.0, green * shade), (int)Math.min(255.0, blue * shade)));
			}
		}
		Identifier made = JaymosKingdoms.id("film_gear/woven_" + set);
		Minecraft.getInstance().getTextureManager().register(made, new DynamicTexture(made::toString, img));
		return made;
	}

	/** How light {@code pixel} is, 0 to 1. */
	private static double light(int pixel) {
		return (ARGB.red(pixel) * 0.3 + ARGB.green(pixel) * 0.59 + ARGB.blue(pixel) * 0.11) / 255.0;
	}

	/** {@code plain} (or {@code suited}, his skin already in its suit: null for none) with the armour of {@code key} painted on. */
	private static Identifier make(Identifier plain, @Nullable NativeImage suited, String key, int number) {
		NativeImage img = suited != null ? suited : read(plain);
		if (img == null || img.getWidth() != 64 || img.getHeight() != 64 || assets == null || (suited == null && key.isEmpty())) {
			if (img != null) {
				img.close();
			}
			return plain;
		}
		// (after the armour: ";close" for no outer layer, then the cloak's cloth)
		String[] asked = key.split(";", -1);
		key = asked[0];
		if (asked.length > 2) {
			if (!asked[1].isEmpty()) {
				bare(img);
			}
			int colour = Integer.parseUnsignedInt(asked[2], 16);
			if (colour != 0) {
				cloth(img, colour);
			}
		}
		String[] ids = (key.isEmpty() ? ",,,,wide" : key).split(",", -1);
		boolean[] worn = new boolean[64 * 64];
		int arm = ids[SLOTS.length].equals("slim") ? 3 : 4;
		for (int i = 0; i < SLOTS.length; i++) {
			Identifier id = ids[i].isEmpty() ? null : Identifier.tryParse(ids[i]);
			Equippable equippable = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).map(item -> new ItemStack(item).get(DataComponents.EQUIPPABLE)).orElse(null);
			if (equippable == null || equippable.assetId().isEmpty()) {
				continue;
			}
			EquipmentClientInfo.LayerType type = SLOTS[i] == EquipmentSlot.LEGS ? EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS : EquipmentClientInfo.LayerType.HUMANOID;
			for (EquipmentClientInfo.Layer layer : assets.get(equippable.assetId().get()).getLayers(type)) {
				NativeImage armour = read(layer.getTextureLocation(type));
				if (armour == null) {
					continue;
				}
				if (armour.getWidth() == 64 && armour.getHeight() == 32) {
					// (leather is drawn in the colour it has undyed)
					int tint = layer.dyeable().map(dye -> dye.colorWhenUndyed().orElse(LEATHER)).orElse(-1);
					wear(img, armour, SLOTS[i], arm, tint, worn);
				}
				armour.close();
			}
		}
		if (plain.getPath().contains("/" + FOUGHT_IN)) {
			foul(img, worn, (plain.getPath() + key).hashCode());
		}
		Identifier made = JaymosKingdoms.id("film_gear/" + number);
		Minecraft.getInstance().getTextureManager().register(made, new DynamicTexture(made::toString, img));
		return made;
	}

	/** Mud and blood over every pixel of armour ({@code worn}), laid out by {@code seed}. */
	private static void foul(NativeImage img, boolean[] worn, int seed) {
		java.util.Random rnd = new java.util.Random(seed);
		// the mud lies in soft patches: a coarse grid of how thick it is, read between its points
		float[] thick = new float[17 * 17];
		for (int i = 0; i < thick.length; i++) {
			thick[i] = rnd.nextFloat();
		}
		float[] blood = new float[64 * 64];
		for (int i = 0, many = SPLASHES + rnd.nextInt(SPLASHES_MORE + 1); i < many; i++) {
			int cx = rnd.nextInt(64), cy = rnd.nextInt(64);
			float wide = 1.0F + rnd.nextFloat() * (SPLASH_WIDE - 1.0F);
			for (int y = Math.max(0, cy - SPLASH_WIDE); y <= Math.min(63, cy + SPLASH_WIDE + 2); y++) {
				for (int x = Math.max(0, cx - SPLASH_WIDE); x <= Math.min(63, cx + SPLASH_WIDE); x++) {
					// (it ran a little before it dried)
					float dy = y > cy ? (y - cy) * 0.6F : y - cy, far = (float)Math.sqrt((x - cx) * (x - cx) + dy * dy) / wide + rnd.nextFloat() * 0.35F;
					blood[y * 64 + x] = Math.max(blood[y * 64 + x], far < 1.0F ? 1.0F - far * 0.4F : 0.0F);
				}
			}
		}
		for (int y = 0; y < 64; y++) {
			for (int x = 0; x < 64; x++) {
				if (!worn[y * 64 + x]) {
					continue;
				}
				int gx = x / 4, gy = y / 4;
				float u = (x % 4) / 4.0F, v = (y % 4) / 4.0F;
				float mud = (thick[gy * 17 + gx] * (1.0F - u) + thick[gy * 17 + gx + 1] * u) * (1.0F - v)
					+ (thick[(gy + 1) * 17 + gx] * (1.0F - u) + thick[(gy + 1) * 17 + gx + 1] * u) * v;
				// (more of it lower down each piece, where the field got at it; a skin's rows of parts are 16 high)
				mud = Math.min(1.0F, mud * 0.75F + ((y % 16) / 16.0F) * 0.45F + (rnd.nextFloat() - 0.5F) * 0.2F);
				float share = MUD_LEAST + (MUD_MOST - MUD_LEAST) * Math.max(0.0F, mud);
				int pixel = img.getPixel(x, y), earth = ARGB.srgbLerp(Math.max(0.0F, mud), MUD, MUD_DARK);
				int dull = ARGB.color(255, (int)(ARGB.red(pixel) * DULL), (int)(ARGB.green(pixel) * DULL), (int)(ARGB.blue(pixel) * DULL));
				int out = ARGB.srgbLerp(share, dull, ARGB.opaque(earth));
				if (blood[y * 64 + x] > 0.0F) {
					out = ARGB.srgbLerp(BLOOD_DEEP * blood[y * 64 + x], out, ARGB.opaque(BLOOD));
				}
				img.setPixel(x, y, ARGB.opaque(out));
			}
		}
	}

	private static void wear(NativeImage skin, NativeImage armour, EquipmentSlot slot, int arm, int tint, boolean[] worn) {
		switch (slot) {
			case HEAD -> {
				box(armour, 0, 0, 8, 8, 8, skin, 32, 0, 8, false, tint, worn);
				box(armour, 32, 0, 8, 8, 8, skin, 32, 0, 8, false, tint, worn);
			}
			case CHEST -> {
				box(armour, 16, 16, 8, 12, 4, skin, 16, 32, 8, false, tint, worn);
				box(armour, 40, 16, 4, 12, 4, skin, 40, 32, arm, false, tint, worn);
				box(armour, 40, 16, 4, 12, 4, skin, 48, 48, arm, true, tint, worn);
			}
			case LEGS -> {
				box(armour, 16, 16, 8, 12, 4, skin, 16, 32, 8, false, tint, worn);
				box(armour, 0, 16, 4, 12, 4, skin, 0, 32, 4, false, tint, worn);
				box(armour, 0, 16, 4, 12, 4, skin, 0, 48, 4, true, tint, worn);
			}
			default -> {
				box(armour, 0, 16, 4, 12, 4, skin, 0, 32, 4, false, tint, worn);
				box(armour, 0, 16, 4, 12, 4, skin, 0, 48, 4, true, tint, worn);
			}
		}
	}

	/**
	 * Copies a box of the armour's ({@code w} wide, {@code h} high, {@code d} deep, laid out at {@code sx, sy} the way the
	 * game lays out a body part) onto the skin's at {@code dx, dy}, which is {@code dw} wide (a slim arm is narrower);
	 * {@code mirror} for a left limb, which armour draws as the right one turned over.
	 */
	private static void box(NativeImage src, int sx, int sy, int w, int h, int d, NativeImage dst, int dx, int dy, int dw, boolean mirror,
		int tint, boolean[] worn) {
		// top, bottom
		face(src, sx + d, sy, w, d, dst, dx + d, dy, dw, mirror, tint, worn);
		face(src, sx + d + w, sy, w, d, dst, dx + d + dw, dy, dw, mirror, tint, worn);
		// the outer side, the front, the inner side, the back
		face(src, mirror ? sx + d + w : sx, sy + d, d, h, dst, dx, dy + d, d, mirror, tint, worn);
		face(src, sx + d, sy + d, w, h, dst, dx + d, dy + d, dw, mirror, tint, worn);
		face(src, mirror ? sx : sx + d + w, sy + d, d, h, dst, dx + d + dw, dy + d, d, mirror, tint, worn);
		face(src, sx + d + w + d, sy + d, w, h, dst, dx + d + dw + d, dy + d, dw, mirror, tint, worn);
	}

	private static void face(NativeImage src, int sx, int sy, int sw, int sh, NativeImage dst, int dx, int dy, int dw, boolean flip, int tint,
		boolean[] worn) {
		for (int y = 0; y < sh; y++) {
			for (int x = 0; x < dw; x++) {
				int from = Math.min(sw - 1, x), pixel = src.getPixel(flip ? sx + sw - 1 - from : sx + from, sy + y);
				if (ARGB.alpha(pixel) >= SOLID) {
					dst.setPixel(dx + x, dy + y, ARGB.opaque(tint == -1 ? pixel : ARGB.multiply(pixel, ARGB.opaque(tint))));
					worn[(dy + y) * 64 + dx + x] = true;
				}
			}
		}
	}

	private static @Nullable NativeImage read(Identifier texture) {
		Optional<Resource> resource = Minecraft.getInstance().getResourceManager().getResource(texture);
		if (resource.isEmpty()) {
			return null;
		}
		try (InputStream in = resource.get().open()) {
			return NativeImage.read(in);
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}
}
