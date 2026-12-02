package com.jaymoskingdoms.storm;

import com.jaymoskingdoms.JaymosKingdoms;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.Attribute;
import org.jspecify.annotations.Nullable;

/**
 * The Mage's storm: lightning spells, the lightning wands and staves, the shock, the Thunderstorm's cloud and the Storm
 * Elemental. Ported from Stormcaller (RPG Series Plus) by Drehverschluss (MIT; the licence and the list of ported files are
 * in {@code licenses/stormcaller}).
 * <ul>
 * <li>The spells are Spell Engine spells ({@code data/jaymoskingdoms/spell}), school {@code spell_power:lightning}, paid in
 * lightning runes. Spark and Lightning Bolt come with the wand and the staff; Chain Lightning, Lightning Nova, Lightning
 * Strike, Thunderstorm and Storm Elemental are the Mage tree's storm column. All of them are the Mage's
 * ({@code RpgSeriesGate.casters}).</li>
 * <li>The shock ({@link StormShock}) works with or without Spell Engine: the lightning Sorcerer's strikes shock too.</li>
 * <li>Amber and aeternium ({@link Amber}), and the storm column's upgrades on the Mage's tree ({@link StormTree}), are there
 * with or without it too.</li>
 * <li>Everything that touches Spell Engine is in {@link StormSpellHooks}, loaded only when it is there.</li>
 * </ul>
 * This class names the spells and starts the rest; it never touches Spell Engine itself.
 */
public final class StormSpells {
	static final String SPELL_ENGINE = "spell_engine";
	public static final String SPARK = "spark", LIGHTNING_BOLT = "lightning_bolt", CHAIN_LIGHTNING = "chain_lightning",
		LIGHTNING_NOVA = "lightning_nova", LIGHTNING_STRIKE = "lightning_strike", THUNDERSTORM = "thunderstorm",
		STORM_ELEMENTAL = "storm_elemental", BALL_LIGHTNING_STAFF = "ball_lightning_staff";
	/** Every storm spell (paths under {@code jaymoskingdoms:}): the Mage casts them all (Ball Lightning is the Stormbringer's). */
	public static final Set<String> MAGE_SPELLS = Set.of(SPARK, LIGHTNING_BOLT, CHAIN_LIGHTNING, LIGHTNING_NOVA, LIGHTNING_STRIKE,
		THUNDERSTORM, STORM_ELEMENTAL, BALL_LIGHTNING_STAFF);
	/** The ricochetting bolts: no target skipped after a jump, and an arc from the old target to the new one. */
	static final Set<String> CHAIN_ARC = Set.of(SPARK, LIGHTNING_BOLT, CHAIN_LIGHTNING);
	/** Of those, the one whose arc is drawn thick. */
	static final Set<String> CHAIN_ARC_STRONG = Set.of(CHAIN_LIGHTNING);
	/** The id of Spell Power's lightning school (its attribute and its damage type share it). */
	public static final Identifier LIGHTNING_SCHOOL = Identifier.fromNamespaceAndPath("spell_power", "lightning");
	/** Electric yellow, the colour of the storm's arcs, flashes and the shock. */
	public static final int COLOR = 0xFFFF66;

	private static @Nullable Holder<Attribute> lightningPower;

	private StormSpells() {
	}

	public static void init() {
		StormShock.register();
		Amber.register();
		// the storm mages among the people (court and folk wizards of the believing kingdoms)
		StormMages.register();
		if (FabricLoader.getInstance().isModLoaded(SPELL_ENGINE)) {
			StormSpellHooks.init();
		}
	}

	/** {@code jaymoskingdoms:<path>}. */
	public static Identifier id(String path) {
		return JaymosKingdoms.id(path);
	}

	/** Whether {@code spell} ("namespace:path") is one of the storm spells. */
	public static boolean isStormSpell(String spell) {
		return spell.startsWith(JaymosKingdoms.MOD_ID + ":") && MAGE_SPELLS.contains(spell.substring(JaymosKingdoms.MOD_ID.length() + 1));
	}

	/** Whether {@code spell} is one of the storm spells. */
	public static boolean isStormSpell(@Nullable Identifier spell) {
		return spell != null && spell.getNamespace().equals(JaymosKingdoms.MOD_ID) && MAGE_SPELLS.contains(spell.getPath());
	}

	/** Whether {@code spell} is the storm spell {@code path}. */
	static boolean is(@Nullable Identifier spell, String path) {
		return spell != null && spell.getNamespace().equals(JaymosKingdoms.MOD_ID) && spell.getPath().equals(path);
	}

	/** Spell Power's lightning spell power, or null when Spell Power isn't loaded. */
	public static @Nullable Holder<Attribute> lightningPower() {
		if (lightningPower == null) {
			// a miss isn't kept: asked before Spell Power registered, the next ask finds it
			lightningPower = BuiltInRegistries.ATTRIBUTE.get(LIGHTNING_SCHOOL).map(h -> (Holder<Attribute>)h).orElse(null);
		}
		return lightningPower;
	}
}
