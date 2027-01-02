package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ClassCasters;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;

/**
 * The Sorcerer's arts for the seven other elements (RPG classes patch 8, rows E19 and E20; the plan: "Fire, ice, lightning,
 * restoration, death, blood and wild each get four spells: a held beam or cone, a field, a wave, a summon"). Twenty-eight arts,
 * each one of rpg-classes-7's element arts in every way ({@link ElementArts}): it is on the Spell Engine skill bar for a Sorcerer
 * of its element once they have grown to its level (born to it, not taught), it has a scroll a Mage learns and casts from a staff
 * (anyone may read it once), only a Sorcerer of the element casts it bare, the held ones are held with {@link Concentration}, an
 * element staff or wand is a focus for them, and a spell of theirs that lands may wake the Avatar's echo ({@link Avatar}).
 * <ul>
 * <li>{@link FireArts}: Fire Wave, Flame Breath, Ember Field, Fire Spirit, and its ultimate {@link RainOfFire}.</li>
 * <li>{@link IceArts}: Frost Wave, Rime Breath, Ice Field, Frost Wraith.</li>
 * <li>{@link LightningArts}: Thunder Roll, Arc Beam, Chain Storm, Storm Hawk.</li>
 * <li>{@link RestorationArts}: Dawn Wave, Dawn Ray, Mending Rain, Dawn Wisp.</li>
 * <li>{@link DeathArts}: Dread Wave, Soul Siphon, Grave Field, Grave Shade, and its fifth, {@link DeathsRaiment}.</li>
 * <li>{@link BloodArts}: Blood Tide, Blood Draw, Blood Mire, Blood Fiend.</li>
 * <li>{@link WildArts}: Wild Wave, Wild Surge, Wild Bloom, Wild Sprite.</li>
 * </ul>
 * The shapes are {@link ArtShapes}' and the summons {@link ArtSpirit}s. Death's and blood's stay forbidden arts
 * ({@link ForbiddenArts#death}, {@link ForbiddenArts#blood}): each cast lays corruption and is a crime where a realm's people
 * see, and blood's are paid in blood as the Hemomancer's are ({@link #BLOOD_COST}). Sneak and a tap of J casts fire's, ice's and
 * lightning's wave ({@link #KEY_ART}): the other four elements' sneak-tap already has a key of its own (restoration's healing,
 * death's raising, blood's grip, and the wild sigil). The element staves and wands of the six elements that had only a burst and
 * a bolt now hold two of these ({@link #STAVES}).
 */
public final class SevenArts {
	public static final String FIRE_WAVE = "fire_wave", FLAME_BREATH = "flame_breath", EMBER_FIELD = "ember_field", FIRE_SPIRIT = "fire_spirit";
	public static final String FROST_WAVE = "frost_wave", RIME_BREATH = "rime_breath", ICE_FIELD = "ice_field", FROST_WRAITH = "frost_wraith";
	public static final String THUNDER_ROLL = "thunder_roll", ARC_BEAM = "arc_beam", CHAIN_STORM = "chain_storm", STORM_HAWK = "storm_hawk";
	public static final String DAWN_WAVE = "dawn_wave", DAWN_RAY = "dawn_ray", MENDING_RAIN = "mending_rain", DAWN_WISP = "dawn_wisp";
	public static final String DREAD_WAVE = "dread_wave", SOUL_SIPHON = "soul_siphon", GRAVE_FIELD = "grave_field", GRAVE_SHADE = "grave_shade";
	public static final String BLOOD_TIDE = "blood_tide", BLOOD_DRAW = "blood_draw", BLOOD_MIRE = "blood_mire", BLOOD_FIEND = "blood_fiend";
	public static final String WILD_WAVE = "wild_wave", WILD_SURGE = "wild_surge", WILD_BLOOM = "wild_bloom", WILD_SPRITE = "wild_sprite";

	/** The Sorcerer levels the four open at: the wave, the beam or cone, the field, the summon. */
	static final int WAVE_LEVEL = 3, BEAM_LEVEL = 6, FIELD_LEVEL = 10, SUMMON_LEVEL = 15;
	/** Their waits (ticks) on the key and the bar (a staff's spell waits the same). */
	static final int WAVE_WAIT = 20 * 12, BEAM_WAIT = 20 * 14, FIELD_WAIT = 20 * 30, SUMMON_WAIT = 20 * 75;
	/** Their mana. */
	static final float WAVE_MANA = 20.0F, BEAM_MANA = 22.0F, FIELD_MANA = 30.0F, SUMMON_MANA = 45.0F;

	/** The twenty-eight, element by element, each element's in the order they open. */
	static final Map<String, ElementArts.Art> ARTS = new LinkedHashMap<>();
	/**
	 * The held ones (the beams and cones, the fields and the summons; every one but the waves): as rpg-classes-7's held arts,
	 * each ends when its caster leaves, dies, goes to another dimension or is held fast, netted, bound or downed
	 * ({@link ElementArts#held}).
	 */
	static final Set<String> HELD = new HashSet<>();
	/** Sneak and a tap of the class key: the element's wave, where the tap has room. */
	static final Map<String, String> KEY_ART = Map.of("fire", FIRE_WAVE, "ice", FROST_WAVE, "lightning", THUNDER_ROLL);
	/** Each element staff's and wand's spell now: {staff's, wand's}. The wave on the staff, the beam or cone on the wand (restoration: its rain and its ray). */
	static final Map<String, String[]> STAVES = new LinkedHashMap<>();
	/** Blood's arts are paid in health (as {@link Hemomancy#cost}'s keys), not mana. */
	static final Map<String, Float> BLOOD_COST = Map.of(BLOOD_TIDE, 4.0F, BLOOD_DRAW, 3.0F, BLOOD_MIRE, 5.0F, BLOOD_FIEND, 8.0F);

	static {
		four("fire", FIRE_WAVE, FLAME_BREATH, EMBER_FIELD, FIRE_SPIRIT, Mana.HARM);
		// (Andy, 2026-12-09) fire's fifth, its ultimate: Rain of Fire (RainOfFire)
		ARTS.put(RainOfFire.ID, new ElementArts.Art("fire", SUMMON_LEVEL, RainOfFire.WAIT, RainOfFire.MANA, Mana.HARM));
		four("ice", FROST_WAVE, RIME_BREATH, ICE_FIELD, FROST_WRAITH, Mana.HARM);
		four("lightning", THUNDER_ROLL, ARC_BEAM, CHAIN_STORM, STORM_HAWK, Mana.HARM);
		four("restoration", DAWN_WAVE, DAWN_RAY, MENDING_RAIN, DAWN_WISP, Mana.HEAL);
		four("death", DREAD_WAVE, SOUL_SIPHON, GRAVE_FIELD, GRAVE_SHADE, Mana.HARM);
		// (Andy, 2027-01-01) death's fifth: the Suit of Death and the Dark Scythe, as a mode (DeathsRaiment)
		ARTS.put(DeathsRaiment.ID, new ElementArts.Art("death", SUMMON_LEVEL, DeathsRaiment.WAIT, DeathsRaiment.MANA, Mana.HARM));
		four("blood", BLOOD_TIDE, BLOOD_DRAW, BLOOD_MIRE, BLOOD_FIEND, Mana.HARM);
		four("wild", WILD_WAVE, WILD_SURGE, WILD_BLOOM, WILD_SPRITE, Mana.HARM);
		// (Avatar Addon) lightning's burst, sweep and electroshock, and the magma surge for fire and earth (AvatarArts)
		AvatarArts.into(ARTS);
		HELD.addAll(AvatarArts.HELD);
		STAVES.put("fire", new String[] {FIRE_WAVE, FLAME_BREATH});
		STAVES.put("ice", new String[] {FROST_WAVE, RIME_BREATH});
		STAVES.put("lightning", new String[] {THUNDER_ROLL, ARC_BEAM});
		STAVES.put("restoration", new String[] {MENDING_RAIN, DAWN_RAY});
		STAVES.put("death", new String[] {DREAD_WAVE, SOUL_SIPHON});
		STAVES.put("blood", new String[] {BLOOD_TIDE, BLOOD_DRAW});
		// (Avatar Addon) earth's barrage and spikes, wild's vines (EarthAvatarArts)
		EarthAvatarArts.into(ARTS);
		HELD.addAll(EarthAvatarArts.HELD);
	}

	private SevenArts() {
	}

	private static void four(String element, String wave, String beam, String field, String summon, int harm) {
		ARTS.put(wave, new ElementArts.Art(element, WAVE_LEVEL, WAVE_WAIT, WAVE_MANA, harm));
		ARTS.put(beam, new ElementArts.Art(element, BEAM_LEVEL, BEAM_WAIT, BEAM_MANA, harm));
		// (lightning's storm takes a little longer to call)
		ARTS.put(field, new ElementArts.Art(element, element.equals("lightning") ? FIELD_LEVEL + 1 : FIELD_LEVEL, FIELD_WAIT, FIELD_MANA,
			element.equals("restoration") ? Mana.HEAL : element.equals("wild") ? Mana.WILL : harm));
		ARTS.put(summon, new ElementArts.Art(element, SUMMON_LEVEL, SUMMON_WAIT, SUMMON_MANA, Mana.WILL));
		HELD.addAll(List.of(beam, field, summon));
	}

	/** The twenty-eight into rpg-classes-7's table of arts, so they are cast, scrolled, barred and paid for as its own are. */
	static void into(Map<String, ElementArts.Art> arts) {
		arts.putAll(ARTS);
	}

	static void register() {
		ArtShapes.register();
		ArtSpirit.register();
		FireArts.register();
		IceArts.register();
		LightningArts.register();
		RestorationArts.register();
		DeathArts.register();
		BloodArts.register();
		WildArts.register();
		SorcererRobes.register();
		// a Cleric's calling takes restoration's rain and ray, a Druid's the wild bloom
		for (String id : List.of(MENDING_RAIN, DAWN_RAY)) {
			ClassCasters.allow(PlayerClass.CLERIC, id);
		}
		ClassCasters.allow(PlayerClass.DRUID, WILD_BLOOM);
	}

	static void clear() {
		ArtShapes.clear();
		ArtSpirit.clear();
	}

	/** Whether {@code spell} is one of the twenty-eight. */
	static boolean ours(String spell) {
		return ARTS.containsKey(spell);
	}

	/** Whether {@code spell} is one of death's four (a forbidden art). */
	static boolean death(String spell) {
		ElementArts.Art art = ARTS.get(spell);
		return art != null && art.element().equals("death");
	}

	/** Whether {@code spell} is one of blood's four (a forbidden art, paid in blood). */
	static boolean blood(String spell) {
		ElementArts.Art art = ARTS.get(spell);
		return art != null && art.element().equals("blood");
	}

	/** Casts one of the twenty-eight for {@code caster} at {@code power}: true if it took. */
	static boolean cast(String spell, ServerLevel level, Player caster, float power) {
		if (EarthAvatarArts.ours(spell)) {
			return EarthAvatarArts.cast(spell, level, caster, power);
		}
		ElementArts.Art art = ARTS.get(spell);
		if (art == null) {
			return false;
		}
		if (AvatarArts.ours(spell)) {
			return AvatarArts.cast(spell, level, caster, power);
		}
		return switch (art.element()) {
			case "fire" -> FireArts.cast(spell, level, caster, power);
			case "ice" -> IceArts.cast(spell, level, caster, power);
			case "lightning" -> LightningArts.cast(spell, level, caster, power);
			case "restoration" -> RestorationArts.cast(spell, level, caster, power);
			case "death" -> DeathArts.cast(spell, level, caster, power);
			case "blood" -> BloodArts.cast(spell, level, caster, power);
			case "wild" -> WildArts.cast(spell, level, caster, power);
			default -> false;
		};
	}
}
