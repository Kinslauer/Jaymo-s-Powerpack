package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.Dismember;
import com.jaymospowers.core.Fractures;
import com.jaymospowers.core.Powers;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.core.wounds.Downed;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

/**
 * (0.17.60, Andy's NOEA picks) Realistic mode: a server setting that makes a Z Fighter's fights harsher. It is the line
 * {@code realistic_mode=true} in {@code config/jaymospowers-server.properties} (written, off, the first time the server
 * starts; read again at every server start; {@code /zfighter realism on|off} flips it for the running server and saves it).
 * Off, nothing here does anything. On, in any fight a Z Fighter is part of (he hits or is hit: a player, or a gifted villager
 * with the power, or one of the tyrants and champions):
 * <ul>
 * <li>a ki attack does {@link #KI_DAMAGE} times its damage and any other blow {@link #BLOW_DAMAGE} times, to both sides
 * (applied after the fists' cap and the toughness, so the hardest hitters hit hardest of all);</li>
 * <li>a Z Fighter's ki comes back at {@link #KI_REGEN} of its rate, and flight costs {@link #FLIGHT_COST} times the ki;</li>
 * <li>for {@link #FIGHT_TICKS} after a blow either way, natural healing is cut to {@link #HEALTH_REGEN} of itself (a heal of
 * more than {@link #HEAL_STEP} at once, a golden apple or a potion, is left alone);</li>
 * <li>a blow that does {@link #BREAK_MIN} or more may break a limb of the one it lands on: {@link #BREAK_BASE} plus
 * {@link #BREAK_PER_DAMAGE} per point over, no more than {@link #BREAK_MAX} (the wounds' own limb damage rises with the damage
 * itself, and a harder blow on a failing limb takes it off more often).</li>
 * </ul>
 */
public final class ZFighterRealism {
	static final String FILE = "jaymospowers-server.properties";
	static final String SETTING = "realistic_mode";
	/** (0.17.62) {@code afterlife=true} (the default): a Z Fighter who dies wakes in the Other World ({@link ZFighterAfterlife}). */
	static final String AFTERLIFE_SETTING = "afterlife";
	/** (0.20.26) {@code death_by_cause=true} (the default): a player's death is rolled on its cause (Mortality); and {@code final_odds}, a scale on those odds. */
	static final String DEATH_SETTING = "death_by_cause", ODDS_SETTING = "final_odds";
	/** {@code pvp_ability_cap}: the most of a player's full health one ability hit from another player may take (0, the default: no cap; {@code mortal/PvpCap}). */
	static final String PVP_CAP_SETTING = "pvp_ability_cap";
	/** {@code gore_bosses=true}: bosses can be gibbed by the gore that ends a body outright (a head-to-toe split); off by default, they take the damage only. */
	static final String GORE_BOSSES_SETTING = "gore_bosses";
	/** {@code player_toughness}: how many times as hard to bring down every player is (2.0, the default; 1.0 as before; {@code PlayerToughness}). */
	static final String TOUGHNESS_SETTING = "player_toughness";
	static final float TOUGHNESS_DEFAULT = 2.0F, TOUGHNESS_LEAST = 0.25F, TOUGHNESS_MOST = 10.0F;

	/** What a ki attack and any other blow do (multiplied). */
	static final float KI_DAMAGE = 2.0F;
	static final float BLOW_DAMAGE = 1.6F;
	/** The share of a Z Fighter's ki regeneration that is left, and the multiple that flight costs. */
	static final float KI_REGEN = 0.5F;
	static final float FLIGHT_COST = 1.75F;
	/** How long after a blow either way a Z Fighter counts as in a fight (ticks), the share of natural healing left, and the biggest heal that counts as natural. */
	static final int FIGHT_TICKS = 200;
	static final float HEALTH_REGEN = 0.4F;
	static final float HEAL_STEP = 1.5F;
	/** A blow of at least this damage may break a limb: this chance, plus this per point over, at most {@code BREAK_MAX}. */
	static final float BREAK_MIN = 3.0F;
	static final float BREAK_BASE = 0.08F;
	static final float BREAK_PER_DAMAGE = 0.02F;
	static final float BREAK_MAX = 0.4F;

	private static boolean realistic;
	private static boolean afterlife = true;
	private static boolean deathByCause = true;
	private static float finalOdds = 1.0F;
	private static float pvpAbilityCap;
	private static boolean goreBosses;
	private static float playerToughness = TOUGHNESS_DEFAULT;
	private static final Map<UUID, Float> LAST_HEALTH = new HashMap<>();

	private ZFighterRealism() {
	}

	static void init() {
		load();
		ServerLifecycleEvents.SERVER_STARTING.register(server -> load());
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> LAST_HEALTH.clear());
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (!realistic) {
				return;
			}
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				healing(player);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			// (a player's toughness divides the blow for its breaks too: PlayerToughness)
			if (realistic && !blocked && com.jaymospowers.core.wounds.PlayerToughness.felt(entity, source, damageTaken) >= BREAK_MIN && source.getEntity() instanceof LivingEntity attacker && attacker != entity
				&& fight(entity, source) && entity.isAlive()) {
				injure(entity, attacker, com.jaymospowers.core.wounds.PlayerToughness.felt(entity, source, damageTaken));
			}
		});
	}

	/** Whether realistic mode is on. */
	public static boolean on() {
		return realistic;
	}

	/** (0.17.62) Whether a Z Fighter's death takes him to the Other World ({@code afterlife} in the server properties; on by default). */
	/** The share of a player's full health one ability hit from another player may take (0: no cap). */
	public static float pvpAbilityCap() {
		return pvpAbilityCap;
	}

	/** How many times as hard to bring down every player is ({@code player_toughness}; {@code core/wounds/PlayerToughness}). */
	public static float playerToughness() {
		return playerToughness;
	}

	public static boolean afterlife() {
		return afterlife;
	}

	/** (0.20.26) Whether deaths are rolled on their cause ({@code death_by_cause}, on by default; {@code Mortality}). */
	public static boolean deathByCause() {
		return deathByCause;
	}

	/** (0.20.26) The scale on every cause's chance of a final death ({@code final_odds}, 1 by default; certain ones stay certain). */
	public static float finalOdds() {
		return finalOdds;
	}

	/** Whether bosses can be gibbed by a head-to-toe split ({@code gore_bosses}, off by default; {@code Dismember#gibsBoss}). */
	public static boolean goreBosses() {
		return goreBosses;
	}

	/** Turns it on or off for the running server and saves the setting. */
	static void set(boolean on) {
		realistic = on;
		save();
	}

	/** The multiple a Z Fighter's ki regeneration is taken by (1 when off). */
	public static float kiRegen() {
		return realistic ? KI_REGEN : 1.0F;
	}

	/** The multiple a Z Fighter's flight ki is taken by (1 when off). */
	public static float flightCost() {
		return realistic ? FLIGHT_COST : 1.0F;
	}

	/** Part of {@link ZFighterBattle#modifyDamage}: a fight's blows and ki, harder when realistic mode is on. */
	static float damage(LivingEntity victim, DamageSource source, float damage) {
		if (!realistic || damage <= 0.0F || !fight(victim, source)) {
			return damage;
		}
		return damage * (source.is(ZFighterKi.KI) ? KI_DAMAGE : BLOW_DAMAGE);
	}

	/** Whether this hit is part of a Z Fighter's fight: he hits, or is hit (by any blow of a living thing's, not a fall or fire). */
	static boolean fight(LivingEntity victim, DamageSource source) {
		Entity attacker = source.getEntity();
		if (attacker == null || attacker == victim) {
			return false;
		}
		return zFighter(victim) || zFighter(attacker);
	}

	private static boolean zFighter(Entity entity) {
		if (entity instanceof Player player) {
			return Powers.has(player, ZFighterPower.INSTANCE);
		}
		return entity instanceof ZFighterRogue || "zfighter".equals(Gifted.power(entity));
	}

	/** A hard blow may break a limb of the one it lands on. */
	private static void injure(LivingEntity victim, LivingEntity attacker, float damage) {
		if (victim instanceof Player player && (player.isCreative() || player.isSpectator()) || !Dismember.canLoseParts(victim) || Downed.isDowned(victim)) {
			return;
		}
		float chance = Math.min(BREAK_MAX, BREAK_BASE + BREAK_PER_DAMAGE * (damage - BREAK_MIN));
		if (victim.getRandom().nextFloat() < chance) {
			Fractures.breakBone(victim, Dismember.aimedPart(attacker, victim), attacker);
		}
	}

	/** A Z Fighter hurt lately heals only part of what natural regeneration gives. */
	private static void healing(ServerPlayer player) {
		float health = player.getHealth();
		Float last = LAST_HEALTH.put(player.getUUID(), health);
		if (last == null || health <= last || health - last > HEAL_STEP || !Powers.has(player, ZFighterPower.INSTANCE)) {
			return;
		}
		int now = player.tickCount;
		boolean fighting = now - player.getLastHurtByMobTimestamp() < FIGHT_TICKS || now - player.getLastHurtMobTimestamp() < FIGHT_TICKS;
		if (fighting) {
			float kept = last + (health - last) * HEALTH_REGEN;
			player.setHealth(kept);
			LAST_HEALTH.put(player.getUUID(), kept);
		}
	}

	// ---------------------------------------------------------------- the setting

	private static Path file() {
		return FabricLoader.getInstance().getConfigDir().resolve(FILE);
	}

	private static void load() {
		Path file = file();
		try {
			if (Files.exists(file)) {
				Properties properties = new Properties();
				try (Reader reader = Files.newBufferedReader(file)) {
					properties.load(reader);
				}
				realistic = "true".equalsIgnoreCase(properties.getProperty(SETTING, "false").trim());
				afterlife = !"false".equalsIgnoreCase(properties.getProperty(AFTERLIFE_SETTING, "true").trim());
				deathByCause = !"false".equalsIgnoreCase(properties.getProperty(DEATH_SETTING, "true").trim());
				try {
					finalOdds = Math.max(0.0F, Float.parseFloat(properties.getProperty(ODDS_SETTING, "1.0").trim()));
				} catch (NumberFormatException e) {
					finalOdds = 1.0F;
				}
				try {
					pvpAbilityCap = Math.clamp(Float.parseFloat(properties.getProperty(PVP_CAP_SETTING, "0").trim()), 0.0F, 1.0F);
				} catch (NumberFormatException e) {
					pvpAbilityCap = 0.0F;
				}
				goreBosses = "true".equalsIgnoreCase(properties.getProperty(GORE_BOSSES_SETTING, "false").trim());
				try {
					playerToughness = Math.clamp(Float.parseFloat(properties.getProperty(TOUGHNESS_SETTING, Float.toString(TOUGHNESS_DEFAULT)).trim()),
						TOUGHNESS_LEAST, TOUGHNESS_MOST);
				} catch (NumberFormatException e) {
					playerToughness = TOUGHNESS_DEFAULT;
				}
				if (properties.getProperty(AFTERLIFE_SETTING) == null || properties.getProperty(DEATH_SETTING) == null
					|| properties.getProperty(ODDS_SETTING) == null || properties.getProperty(PVP_CAP_SETTING) == null
					|| properties.getProperty(GORE_BOSSES_SETTING) == null || properties.getProperty(TOUGHNESS_SETTING) == null) {
					save();
				}
			} else {
				realistic = false;
				afterlife = true;
				deathByCause = true;
				finalOdds = 1.0F;
				pvpAbilityCap = 0.0F;
				goreBosses = false;
				playerToughness = TOUGHNESS_DEFAULT;
				save();
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't read {}", file, e);
		}
	}

	private static void save() {
		Path file = file();
		Properties properties = new Properties();
		properties.setProperty(SETTING, Boolean.toString(realistic));
		properties.setProperty(AFTERLIFE_SETTING, Boolean.toString(afterlife));
		properties.setProperty(DEATH_SETTING, Boolean.toString(deathByCause));
		properties.setProperty(ODDS_SETTING, Float.toString(finalOdds));
		properties.setProperty(PVP_CAP_SETTING, Float.toString(pvpAbilityCap));
		properties.setProperty(GORE_BOSSES_SETTING, Boolean.toString(goreBosses));
		properties.setProperty(TOUGHNESS_SETTING, Float.toString(playerToughness));
		try {
			Files.createDirectories(file.getParent());
			try (Writer writer = Files.newBufferedWriter(file)) {
				properties.store(writer, "Jaymo's Powers, server settings. realistic_mode=true makes Z Fighter fights harsher: ki x"
					+ KI_DAMAGE + " and blows x" + BLOW_DAMAGE + " damage to both sides, ki regen x" + KI_REGEN + ", flight ki x" + FLIGHT_COST
					+ ", natural healing x" + HEALTH_REGEN + " in a fight, and hard blows may break limbs (docs/Abilities.md, Realistic mode). "
					+ "afterlife=false stops a Z Fighter who dies from waking in the Other World (default true). "
					+ "death_by_cause=false turns off death by cause (a death's chance to be final, else waking left for dead; default true), "
					+ "final_odds scales those chances (default 1.0). "
					+ "pvp_ability_cap is the most of a player's full health one ability hit from another player may take (0.25 = a quarter; 0 = no cap, the default). "
					+ "gore_bosses=true lets bosses be split head to toe like anyone else (default false: they take the damage only). "
					+ "player_toughness is how many times as hard to bring down every player is: each hit on a player on their feet lands at "
					+ "1/player_toughness after armour, except bleeding, hunger, thirst, drowning, cold and heat (default 2.0; 1.0 = as before; "
					+ TOUGHNESS_LEAST + " to " + TOUGHNESS_MOST + ").");
			}
		} catch (IOException e) {
			JaymosPowers.LOGGER.warn("Couldn't write {}", file, e);
		}
	}
}
