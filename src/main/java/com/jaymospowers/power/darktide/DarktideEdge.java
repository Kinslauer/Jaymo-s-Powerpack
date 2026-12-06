package com.jaymospowers.power.darktide;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Mastery;
import com.jaymospowers.core.Training;
import java.util.HashMap;
import java.util.Map;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemAttributeModifiers;

/**
 * A Darktide user's blades grow with them (Andy, 2026-12-03: "they increase in damage as he levels, but they all do the
 * same, so he can make the wooden variants just as strong as steel eventually"; picks: levels are Mastery, wood to
 * netherite, the trident matches the katana, and they wear slower).
 * <ul>
 * <li>Every katana (the blade of dark water too) and trident in a Darktide user's main hand hits like a WeaponMod katana
 * of the tier their {@link #step} has reached, and every knife like a knife of that tier: a wooden blade at a fresh
 * awakening, netherite at Paragon, the tiers between spread evenly over the {@link #STEPS} steps (the four abilities
 * unlocking, then the five Mastery ranks), so the blade in hand no longer matters. A transient attack-damage modifier
 * makes up the difference from the blade's own damage, put on and taken off each tick.</li>
 * <li>Those blades take only {@link #WEAR_SHARE} of their wear in a Darktide user's hands
 * ({@code DarktideEdgeWearMixin}).</li>
 * </ul>
 * Without WeaponMod there are no tiers to climb, so nothing changes.
 */
public final class DarktideEdge {
	static final Identifier EDGE_ID = JaymosPowers.id("darktide_edge");
	/** The steps from a fresh awakening to Paragon: four abilities, then five ranks. */
	public static final int STEPS = Mastery.ALL + Training.RANKS;
	/** The share of a blade's wear a Darktide user's hands pass on (Andy's pick: "wears slower"). */
	public static final float WEAR_SHARE = 0.25F;

	/** Each WeaponMod blade's own damage, by kind and tier (a fixed table once the items exist). */
	private static final Map<String, Double> TIER_DAMAGE = new HashMap<>();

	private DarktideEdge() {
	}

	static void init() {
		// a modifier left on someone who lost Darktide (or whose blade it wasn't) is cleared once a second
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 != 0) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!DarktidePower.has(player)) {
					clear(player);
				}
			}
		});
	}

	/** How far {@code player} has grown into Darktide: 0 at a fresh awakening, {@link #STEPS} at Paragon. */
	public static int step(Player player) {
		return Math.min(Mastery.unlocked(player), Mastery.ALL) + Math.min(Mastery.rank(player), Training.RANKS);
	}

	/** Each tick of a Darktide user (DarktidePower#tick): their main hand's blade hits for their step's damage. */
	static void tick(ServerPlayer player) {
		AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack == null) {
			return;
		}
		ItemStack main = player.getMainHandItem();
		double want = 0.0;
		if (main.getItem() instanceof net.minecraft.world.item.TridentItem) {
			// Trident starts at default damage (1x) and scales to 5x total damage at max Mastery while keeping all enchants
			double frac = Math.max(0, Math.min(STEPS, step(player))) / (double) STEPS;
			want = (damage(main) + 1.0) * 4.0 * frac;
		} else if (DarktideWeapons.loaded() && DarktideWeapons.inked(player, main)) {
			String kind = DarktideWeapons.isKnife(main) ? "knife" : "katana";
			double target = target(kind, step(player));
			if (target > 0.0) {
				want = target - damage(main);
			}
		}
		AttributeModifier now = attack.getModifier(EDGE_ID);
		if (Math.abs(want) < 1.0E-4) {
			if (now != null) {
				attack.removeModifier(EDGE_ID);
			}
		} else if (now == null || Math.abs(now.amount() - want) > 1.0E-4) {
			attack.addOrUpdateTransientModifier(new AttributeModifier(EDGE_ID, want, AttributeModifier.Operation.ADD_VALUE));
		}
	}

	static void clear(ServerPlayer player) {
		AttributeInstance attack = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (attack != null && attack.getModifier(EDGE_ID) != null) {
			attack.removeModifier(EDGE_ID);
		}
	}

	/** What a {@code kind} blade hits for at {@code step}: between the two tiers it falls between (0 if unknown). */
	static double target(String kind, int step) {
		String[] tiers = DarktideWeapons.TIERS;
		double at = Math.max(0, Math.min(STEPS, step)) / (double) STEPS * (tiers.length - 1);
		int low = (int) Math.floor(at);
		int high = Math.min(tiers.length - 1, low + 1);
		double from = tierDamage(kind, tiers[low]);
		double to = tierDamage(kind, tiers[high]);
		return from + (to - from) * (at - low);
	}

	private static double tierDamage(String kind, String tier) {
		return TIER_DAMAGE.computeIfAbsent(kind + "." + tier, key -> damage(DarktideWeapons.conjure(kind, tier)));
	}

	/** The attack damage a stack adds in the hand (its flat attack-damage modifiers). */
	static double damage(ItemStack stack) {
		double total = 0.0;
		for (ItemAttributeModifiers.Entry entry : stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY).modifiers()) {
			if (entry.attribute().is(Attributes.ATTACK_DAMAGE) && entry.modifier().operation() == AttributeModifier.Operation.ADD_VALUE) {
				total += entry.modifier().amount();
			}
		}
		return total;
	}

	/** How much of {@code wear} a blade in {@code player}'s hands takes ({@code DarktideEdgeWearMixin}): each point kept 1 time in 4. */
	public static int wear(ServerPlayer player, ItemStack stack, int wear) {
		if (wear <= 0 || !DarktideWeapons.inked(player, stack)) {
			return wear;
		}
		RandomSource random = player.getRandom();
		int kept = 0;
		for (int i = 0; i < wear; i++) {
			if (random.nextFloat() < WEAR_SHARE) {
				kept++;
			}
		}
		return kept;
	}
}
