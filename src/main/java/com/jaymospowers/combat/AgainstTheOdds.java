package com.jaymospowers.combat;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.wounds.Downed;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/**
 * Against the Odds, Kingdoms' Strength perk (Andy's Kingdom Come picks, m8: "outnumbered three to one or worse, you hit a
 * little harder and feathers come back faster"; Kingdoms' {@code Skills.Perk.AGAINST_THE_ODDS}, read here by its key).
 * <p>
 * Every {@link #STEP} ticks each player with the perk is weighed up: the foes after them or anyone on their side within
 * {@link #RANGE} (a mob whose target is one of them, up and fighting, not downed), against their side (themselves, every other
 * player near who is in the same fight, a foe's target or striking one, and every mob near whose target is one of the foes:
 * companions, guards, pets). {@link #ODDS} foes or more to each of theirs and the odds are on:
 * <ul>
 * <li>every blow lands {@link #HARDER} harder (a transient multiplier on attack damage, so Better Combat's swings, a blow of
 * the string and a fist all feel it);</li>
 * <li>feathers grow back {@link #REGEN} times as fast ({@code stamina.Feathers} asks {@link #regen});</li>
 * <li>the moment it comes on a low heartbeat is heard by that player alone, nothing on screen.</li>
 * </ul>
 * It goes off at the next step the odds even out.
 */
public final class AgainstTheOdds {
	/** The perk's key, Kingdoms' {@code Skills.Perk.AGAINST_THE_ODDS}. */
	static final String PERK = "against_the_odds";
	// ---- tuning ----
	/** Foes to each of yours for the odds to be on. */
	public static final int ODDS = 3;
	/** How far round a player the fight is counted (blocks): as far as a crowd is (Crowds). */
	public static final double RANGE = Crowds.RANGE;
	/** How much harder every blow lands while the odds are on (a share of the whole). */
	public static final double HARDER = 0.15;
	/** How much faster feathers grow back while the odds are on. */
	public static final float REGEN = 1.5F;
	/** How often the odds are weighed (ticks). */
	static final int STEP = 10;
	/** A player who struck one of the foes this lately (ticks) is in the fight. */
	static final int STRUCK_LATELY = 100;
	/** The heartbeat's loudness and pitch. */
	static final float BEAT_VOLUME = 0.7F, BEAT_PITCH = 0.8F;

	private static final Identifier ID = JaymosPowers.id("against_the_odds");
	/** Players the odds are on for now. */
	private static final Set<UUID> ON = new HashSet<>();

	private AgainstTheOdds() {
	}

	public static void init() {
		ServerTickEvents.END_SERVER_TICK.register(AgainstTheOdds::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> ON.remove(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ON.clear());
	}

	/** Whether the odds are on for {@code player} just now (server). */
	public static boolean on(Player player) {
		return ON.contains(player.getUUID());
	}

	/** How much faster {@code player}'s feathers grow back for the odds (1 when they're off). */
	public static float regen(ServerPlayer player) {
		return on(player) ? REGEN : 1.0F;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % STEP != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			boolean now = player.isAlive() && !player.isSpectator() && Finishers.perkRank(player, PERK) > 0 && outnumbered(player);
			boolean was = ON.contains(player.getUUID());
			// a new body (a respawn) starts with clean attributes, so the modifier is put back whatever was
			apply(player, now);
			if (now && !was) {
				ON.add(player.getUUID());
				player.connection.send(new ClientboundSoundPacket(BuiltInRegistries.SOUND_EVENT.wrapAsHolder(SoundEvents.WARDEN_HEARTBEAT),
					SoundSource.PLAYERS, player.getX(), player.getEyeY(), player.getZ(), BEAT_VOLUME, BEAT_PITCH, player.getRandom().nextLong()));
			} else if (!now && was) {
				ON.remove(player.getUUID());
			}
		}
	}

	/** Whether {@code player} faces {@link #ODDS} foes or more to each one on their side. */
	public static boolean outnumbered(ServerPlayer player) {
		AABB box = player.getBoundingBox().inflate(RANGE);
		List<Player> players = player.level().getEntitiesOfClass(Player.class, box, p -> p.isAlive() && !p.isSpectator());
		Set<LivingEntity> people = new HashSet<>(players);
		List<Mob> foes = player.level().getEntitiesOfClass(Mob.class, box,
			m -> m.isAlive() && m.getTarget() != null && people.contains(m.getTarget()) && !Downed.isDowned(m));
		if (foes.size() < ODDS) {
			return false;
		}
		Set<LivingEntity> foeSet = new HashSet<>(foes);
		int side = 1;
		for (Player other : players) {
			if (other != player && inFight(other, foes, foeSet)) {
				side++;
			}
		}
		side += player.level().getEntitiesOfClass(Mob.class, box, m -> m.isAlive() && !foeSet.contains(m) && m.getTarget() != null
			&& foeSet.contains(m.getTarget()) && !Downed.isDowned(m)).size();
		return foes.size() >= ODDS * side;
	}

	/** Whether {@code other} is in this fight: a foe is after them, or they struck one lately. */
	private static boolean inFight(Player other, List<Mob> foes, Set<LivingEntity> foeSet) {
		for (Mob foe : foes) {
			if (foe.getTarget() == other) {
				return true;
			}
		}
		LivingEntity struck = other.getLastHurtMob();
		return struck != null && foeSet.contains(struck) && other.tickCount - other.getLastHurtMobTimestamp() < STRUCK_LATELY;
	}

	private static void apply(ServerPlayer player, boolean on) {
		AttributeInstance damage = player.getAttribute(Attributes.ATTACK_DAMAGE);
		if (damage == null) {
			return;
		}
		boolean has = damage.hasModifier(ID);
		if (on && !has) {
			damage.addTransientModifier(new AttributeModifier(ID, HARDER, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		} else if (!on && has) {
			damage.removeModifier(ID);
		}
	}
}
