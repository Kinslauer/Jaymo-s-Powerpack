package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * Robbed where you fell. Andy (2026-12-17, his note on the battlefield looters page, g1): "any humanoid who downs you will
 * loot you now, or take your body like diggers if they have use". Whoever thinks and has pockets ({@link NpcPockets#has}:
 * a camp's raider, a bandit, a pirate, an orc or goblin, an illager, a crook, an outlaw, a stranger of no settlement) and
 * brings a player down comes over, kneels and goes through them: up to {@link TakenGear#MOST} of the best things they have,
 * marked as theirs, to wear and keep ({@link TakenGear#keep}). Those who'd take the body as well (a camp's people,
 * {@link Captors}) still do, when the player passes out, as before. A realm's own people never rob you: its guards take you
 * in instead ({@link HeldBack}). Once each time you go down; getting up, or a blow to him, stops it.
 */
final class Muggings {
	/** Looked at this often (ticks); the blow that put them down was this recent (ticks); he comes from no further than this (blocks). */
	static final int EVERY = 5, BLOW_TICKS = 100;
	static final double FROM = 24.0;
	/** Close enough to go through them (blocks); it takes this long (ticks), a rustle every so often; he gives up after this long. */
	static final double REACH = 1.8;
	static final int ROB_TICKS = 50, RUSTLE = 10, GIVE_UP = 400;
	static final double PACE = 1.1;
	static final int LINES = 3;
	static final double SAY_RANGE = 12.0;

	private static final class Job {
		final PathfinderMob mugger;
		final UUID mark;
		final long until;
		int robbing;

		Job(PathfinderMob mugger, UUID mark, long until) {
			this.mugger = mugger;
			this.mark = mark;
			this.until = until;
		}
	}

	/** Player → the one going through them. */
	private static final Map<UUID, Job> JOBS = new HashMap<>();
	/** Players already seen to this time down (cleared when they're up). */
	private static final Set<UUID> SEEN_TO = new HashSet<>();

	private Muggings() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Muggings::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			SEEN_TO.clear();
		});
	}

	/** {@code mob} is going through someone's pockets. */
	static boolean busy(Entity mob) {
		for (Job j : JOBS.values()) {
			if (j.mugger == mob) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			if (!(player.level() instanceof ServerLevel level) || player.isSpectator() || player.isCreative() || !player.isAlive()
				|| PowersCompat.downedState(player) == 0) {
				SEEN_TO.remove(id);
				Job gone = JOBS.remove(id);
				if (gone != null) {
					stand(gone.mugger);
				}
				continue;
			}
			Job job = JOBS.get(id);
			if (job != null) {
				if (!step(level, player, job)) {
					JOBS.remove(id);
					stand(job.mugger);
				}
				continue;
			}
			if (!SEEN_TO.add(id)) {
				continue;
			}
			LivingEntity by = player.getLastHurtByMob();
			if (by instanceof PathfinderMob mugger && player.tickCount - player.getLastHurtByMobTimestamp() <= BLOW_TICKS && player.distanceTo(mugger) <= FROM
				&& mugger(level, mugger)) {
				JOBS.put(id, new Job(mugger, id, level.getGameTime() + GIVE_UP));
				Speech.say(level, mugger, Component.translatable("message.jaymoskingdoms.mugging.come." + level.getRandom().nextInt(LINES)), Speech.YELLOW,
					SAY_RANGE);
			}
		}
	}

	/** One who'd rob a player he's put down: thinks, has pockets, isn't anyone's companion, and isn't a standing realm's own. */
	static boolean mugger(ServerLevel level, PathfinderMob mob) {
		if (!mob.isAlive() || Downed.isDowned(mob) || !NpcPockets.has(mob) || Arrests.held(mob) || mob.hasAttached(Captives.CAPTIVE)
			|| Bonds.lordOf(mob) != null || mob instanceof Villager v && McaCompat.following(v) != null) {
			return false;
		}
		if (Captors.sentient(mob) || Crooks.isCrook(mob) || Assassins.is(mob) || Looters.is(mob) || Outlaws.is(mob)) {
			return true;
		}
		// a realm's own (its guards, its townsfolk) take you in, or leave you be
		if (mob instanceof Worker w && w.factionId() >= 0) {
			Faction f = Factions.get(level.getServer(), w.factionId());
			return f == null || f.fallen();
		}
		Faction law = Pickpocket.law(level, mob);
		return law == null;
	}

	/** One tick of it; false when it's done or dropped. */
	private static boolean step(ServerLevel level, ServerPlayer player, Job j) {
		PathfinderMob m = j.mugger;
		long now = level.getGameTime();
		if (!m.isAlive() || m.isRemoved() || m.level() != level || Downed.isDowned(m) || Arrests.held(m) || now > j.until || m.distanceTo(player) > FROM * 1.5
			|| m.getLastHurtByMob() != null && m.tickCount - m.getLastHurtByMobTimestamp() < 20) {
			return false;
		}
		m.setTarget(null);
		m.getLookControl().setLookAt(player);
		if (m.distanceTo(player) > REACH) {
			m.getNavigation().moveTo(player.getX(), player.getY(), player.getZ(), PACE);
			return true;
		}
		m.getNavigation().stop();
		m.setPose(Pose.CROUCHING);
		j.robbing += EVERY;
		if (j.robbing % RUSTLE < EVERY) {
			m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			BodySearch.sound(level, player, BodySearch.rummageSound(player, level.getRandom().nextInt(3)), 0.55F,
				0.85F + level.getRandom().nextFloat() * 0.3F, 12.0);
		}
		if (j.robbing < ROB_TICKS) {
			return true;
		}
		List<net.minecraft.world.item.ItemStack> taken = TakenGear.takeFrom(player, TakenGear.MOST);
		TakenGear.keep(level, m, taken, player.getUUID(), player.getDisplayName().getString());
		Speech.say(level, m, Component.translatable("message.jaymoskingdoms.mugging.done." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SAY_RANGE);
		return false;
	}

	private static void stand(@Nullable Mob m) {
		if (m != null && m.isAlive() && m.getPose() == Pose.CROUCHING) {
			m.setPose(Pose.STANDING);
		}
	}
}
