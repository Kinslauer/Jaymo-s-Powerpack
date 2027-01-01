package com.jaymospowers.client.power.web.model;

import com.jaymospowers.core.Fate;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.web.AllBlack;
import com.jaymospowers.power.web.WebBehemoth;
import com.jaymospowers.power.web.WebHive;
import com.jaymospowers.power.web.WebHiveBoss;
import com.jaymospowers.power.web.WebSymbioteStrain;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Witch;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.illager.Illusioner;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.illager.Vindicator;
import net.minecraft.world.entity.monster.piglin.AbstractPiglin;
import net.minecraft.world.entity.monster.piglin.PiglinBrute;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.skeleton.Bogged;
import net.minecraft.world.entity.monster.skeleton.Stray;
import net.minecraft.world.entity.monster.skeleton.WitherSkeleton;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.monster.zombie.Husk;
import net.minecraft.world.entity.npc.wanderingtrader.WanderingTrader;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Resolves which ported symbiote intermediary mutation ({@link SymbioteModelSpec}) emerges on a powerful infested
 * humanoid or a bonded player based on host species, role, armor, Gifted power, dimension, biome, and strain.
 *
 * <p>Per Andy's rulings (2026-12-04):
 * <ul>
 *   <li>Only the 3 original strains drop from meteors; mutations are never picked manually — who and where they infest
 *   determines the form.</li>
 *   <li>The intermediary body represents control and bond: weak infested humanoids never develop it (they go straight
 *   to the unleashed Big Suit), while powerful humanoids fight in their matched intermediary form and escalate into
 *   the towering Big Suit at low health (&le; 40% HP).</li>
 *   <li>{@code AGENT} mutates only from White or Black symbiotes. {@code ALL_BLACK} is never a mutation: it's won
 *   by beating Xanu (2026-12-31, {@link AllBlack}).</li>
 * </ul>
 */
public final class SymbioteMutationResolver {
	/** Health fraction at or below which a bonded/intermediary humanoid loses control and swells into the Big Suit. */
	public static final float ESCALATE_HEALTH_RATIO = 0.40F;

	private static final SymbioteModelSpec[] BLACK_POOL = {
		SymbioteModelSpec.GUARDIAN, SymbioteModelSpec.MAEVE, SymbioteModelSpec.NYCTUS,
		SymbioteModelSpec.HYBRID, SymbioteModelSpec.ECLIPSE
	};
	private static final SymbioteModelSpec[] RED_POOL = {
		SymbioteModelSpec.PREDATOR, SymbioteModelSpec.MAUL, SymbioteModelSpec.PRAETYR, SymbioteModelSpec.CYANIDE
	};
	private static final SymbioteModelSpec[] WHITE_POOL = {
		SymbioteModelSpec.NEGATIVE, SymbioteModelSpec.MIRRA, SymbioteModelSpec.ORRYX,
		SymbioteModelSpec.VESPERA, SymbioteModelSpec.RAVOK
	};

	private SymbioteMutationResolver() {
	}

	/**
	 * Whether this infested humanoid is powerful enough to form an intermediary bond instead of immediately losing
	 * control to the unleashed Big Suit animal.
	 */
	public static boolean canFormIntermediary(LivingEntity entity) {
		if (Gifted.power(entity) != null) {
			return true;
		}
		if (WebHiveBoss.is(entity) || entity.hasAttached(WebHive.HIVE_OF) || entity.hasAttached(WebBehemoth.HOST)) {
			return true;
		}
		if (entity instanceof Raider raider && raider.isPatrolLeader()) {
			return true;
		}
		if (entity instanceof Evoker || entity instanceof Vindicator || entity instanceof Illusioner
			|| entity instanceof Pillager || entity instanceof PiglinBrute || entity instanceof WitherSkeleton
			|| entity instanceof Witch || entity instanceof WanderingTrader) {
			return true;
		}
		return entity.getMaxHealth() >= 30.0F || entity.getArmorValue() >= 8;
	}

	/**
	 * Returns the intermediary {@link SymbioteModelSpec} for an infested humanoid, or {@code null} when the host should
	 * render in the towering Big Suit ({@code WebHulk} / {@code WebSlender}) — either because the host isn't strong
	 * enough to hold a bond, or because low health triggered an unleashed Big Suit takeover.
	 */
	public static @Nullable SymbioteModelSpec resolveHumanoidIntermediary(LivingEntity entity, WebSymbioteStrain strain) {
		if (!canFormIntermediary(entity)) {
			return null;
		}
		float maxHp = Math.max(1.0F, entity.getMaxHealth());
		if (entity.getHealth() / maxHp <= ESCALATE_HEALTH_RATIO) {
			return null;
		}

		// 1. Small / baby humanoids
		if (entity.isBaby()) {
			return switch (strain) {
				case RED -> SymbioteModelSpec.MAUL;
				case WHITE -> SymbioteModelSpec.NEGATIVE;
				default -> SymbioteModelSpec.AGENT;
			};
		}

		// 2. Gifted NPCs
		String gift = Gifted.power(entity);
		if (gift != null) {
			if ("darktide".equals(gift)) {
				return SymbioteModelSpec.NYCTUS;
			}
			if ("dawn".equals(gift)) {
				return SymbioteModelSpec.VESPERA;
			}
			if (Gifted.master(entity)) {
				return SymbioteModelSpec.HYPERION;
			}
			if ("chrono".equals(gift) || "resonance".equals(gift) || "cryo".equals(gift) || "magic".equals(gift)) {
				return SymbioteModelSpec.NEXUS;
			}
		}

		// 3. Hive Bosses, Raid Captains & Hive elites
		if (WebHiveBoss.is(entity) || (entity instanceof Raider r && r.isPatrolLeader())) {
			return strain == WebSymbioteStrain.RED ? SymbioteModelSpec.PRAETYR : SymbioteModelSpec.VHARAXIS;
		}
		if (entity.hasAttached(WebHive.HIVE_OF)) {
			return switch (strain) {
				case RED -> SymbioteModelSpec.PRAETYR;
				case WHITE -> SymbioteModelSpec.ORRYX;
				default -> SymbioteModelSpec.HYBRID;
			};
		}

		// 4. Distinct humanoid roles & species
		if (entity instanceof WanderingTrader) {
			return switch (strain) {
				case RED -> SymbioteModelSpec.MAUL;
				case WHITE -> SymbioteModelSpec.NEGATIVE;
				default -> SymbioteModelSpec.VAELTHORN;
			};
		}
		if (entity instanceof Illusioner) {
			return SymbioteModelSpec.NEXUS;
		}
		if (entity instanceof Evoker) {
			return switch (strain) {
				case RED -> SymbioteModelSpec.REAPER;
				case WHITE -> SymbioteModelSpec.PRINCE;
				default -> SymbioteModelSpec.ECLIPSE;
			};
		}
		if (entity instanceof Witch) {
			return strain == WebSymbioteStrain.RED ? SymbioteModelSpec.CYANIDE : SymbioteModelSpec.FEBRIS;
		}
		if (entity instanceof Pillager) {
			// Andy's constraint: Agent only from White or Black symbiotes
			return strain == WebSymbioteStrain.RED ? SymbioteModelSpec.MAUL : SymbioteModelSpec.AGENT;
		}
		if (entity instanceof Vindicator) {
			return SymbioteModelSpec.JUGGERNAUT;
		}
		if (entity instanceof PiglinBrute) {
			return (entity.getId() & 1) == 0 ? SymbioteModelSpec.JUGGERNAUT : SymbioteModelSpec.NETHERRACK;
		}
		if (wearsGoldArmor(entity)) {
			return SymbioteModelSpec.GOLDEN_KNIGHT;
		}
		if (entity instanceof AbstractPiglin) {
			return SymbioteModelSpec.NETHERRACK;
		}
		if (entity instanceof Drowned) {
			return SymbioteModelSpec.THALASEL;
		}
		if (entity instanceof Bogged) {
			return strain == WebSymbioteStrain.RED ? SymbioteModelSpec.CYANIDE : SymbioteModelSpec.BIOHAZARD;
		}
		if (entity instanceof Stray) {
			return SymbioteModelSpec.ECLIPSE;
		}
		if (entity instanceof Husk) {
			return SymbioteModelSpec.CORPUS;
		}
		if (entity instanceof WitherSkeleton) {
			return SymbioteModelSpec.REAPER;
		}
		if (entity instanceof AbstractSkeleton) {
			return SymbioteModelSpec.REAPER;
		}

		// 5. Armed / heavily armored Kingdom guards, knights, or future soldiers
		if (entity.getArmorValue() >= 12) {
			return strain == WebSymbioteStrain.WHITE ? SymbioteModelSpec.ORRYX : SymbioteModelSpec.JUGGERNAUT;
		}
		if (isRangedArmed(entity) && strain != WebSymbioteStrain.RED) {
			return SymbioteModelSpec.AGENT;
		}

		// 6. Dimension & biome mutations
		SymbioteModelSpec env = resolveEnvironment(entity.level(), entity.blockPosition(), entity.isInWater(), strain, entity.getId());
		if (env != null) {
			return env;
		}

		// 7. Deterministic strain-pool fallback
		SymbioteModelSpec[] pool = switch (strain) {
			case RED -> RED_POOL;
			case WHITE -> WHITE_POOL;
			default -> BLACK_POOL;
		};
		return pool[Math.floorMod(entity.getId(), pool.length)];
	}

	/**
	 * Auto-adapts a bonded player's intermediary Living Armor form by dimension, biome, and Ascension state,
	 * falling back to the canonical strain defaults ({@code GUARDIAN} / {@code PREDATOR} / {@code RAVOK}).
	 */
	public static SymbioteModelSpec resolveForPlayer(Player player, WebSymbioteStrain strain, boolean bloomOpen) {
		if (AllBlack.worn(player)) {
			return SymbioteModelSpec.ALL_BLACK;
		}
		if (bloomOpen && strain == WebSymbioteStrain.RED) {
			return SymbioteModelSpec.PRAETYR;
		}
		SymbioteModelSpec env = resolveEnvironment(player.level(), player.blockPosition(), player.isInWater(), strain, player.getId());
		if (env != null) {
			return env;
		}
		if (Fate.isAscended(player)) {
			return switch (strain) {
				case WHITE -> SymbioteModelSpec.HYPERION;
				case RED -> SymbioteModelSpec.VHARAXIS;
				default -> SymbioteModelSpec.ECLIPSE;
			};
		}
		return SymbioteModelSpec.defaultFor(strain, bloomOpen);
	}

	private static @Nullable SymbioteModelSpec resolveEnvironment(Level level, BlockPos pos, boolean inWater,
		WebSymbioteStrain strain, int seed) {
		String dim = level.dimension().identifier().getPath().toLowerCase(Locale.ROOT);
		if (dim.contains("future") || dim.contains("perrito")) {
			return SymbioteModelSpec.PLASMA;
		}
		if (dim.contains("nether") || dim.contains("cinder")) {
			return SymbioteModelSpec.NETHERRACK;
		}
		if (dim.contains("end") || dim.contains("hollow")) {
			return SymbioteModelSpec.VOIDBORN;
		}
		if (dim.contains("verdant")) {
			return SymbioteModelSpec.VIRIDIAN;
		}

		String biome = level.getBiome(pos).unwrapKey()
			.map(k -> k.identifier().getPath().toLowerCase(Locale.ROOT))
			.orElse("");
		if (biome.contains("deep_dark")) {
			return SymbioteModelSpec.VOIDBORN;
		}
		if (biome.contains("toxic") || biome.contains("swamp") || biome.contains("mangrove")) {
			if (strain == WebSymbioteStrain.RED) {
				return SymbioteModelSpec.CYANIDE;
			}
			return pos.getY() < 48 ? SymbioteModelSpec.BEITHIR : SymbioteModelSpec.BIOHAZARD;
		}
		if (inWater || biome.contains("ocean") || biome.contains("river") || biome.contains("beach") || biome.contains("abyss")) {
			return SymbioteModelSpec.THALASEL;
		}
		if (biome.contains("jungle") || biome.contains("lush") || biome.contains("verdant")) {
			return SymbioteModelSpec.VIRIDIAN;
		}
		if (biome.contains("cherry") || biome.contains("blossom")) {
			return SymbioteModelSpec.VAELTHORN;
		}
		if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice") || biome.contains("glacia")) {
			return SymbioteModelSpec.ECLIPSE;
		}
		if (biome.contains("desert") || biome.contains("badlands")) {
			return SymbioteModelSpec.CORPUS;
		}
		if (pos.getY() < 32) {
			return switch (strain) {
				case RED -> SymbioteModelSpec.CYANIDE;
				case WHITE -> SymbioteModelSpec.VESPERA;
				default -> SymbioteModelSpec.BEITHIR;
			};
		}
		return null;
	}

	private static boolean wearsGoldArmor(LivingEntity entity) {
		return isGold(entity.getItemBySlot(EquipmentSlot.CHEST)) || isGold(entity.getItemBySlot(EquipmentSlot.HEAD));
	}

	private static boolean isGold(ItemStack stack) {
		return stack.is(Items.GOLDEN_CHESTPLATE) || stack.is(Items.GOLDEN_HELMET);
	}

	private static boolean isRangedArmed(LivingEntity entity) {
		ItemStack main = entity.getMainHandItem();
		return main.is(Items.BOW) || main.is(Items.CROSSBOW);
	}
}
