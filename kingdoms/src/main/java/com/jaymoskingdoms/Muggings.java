package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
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
 * <p>
 * Andy's pick r4 (2026-12-18): it reads as robbing. He kneels at your belt and pack, not by your head, and goes through
 * them; he pulls each thing out, holds it up a moment ({@link #HOLD} ticks, in his free off hand), then tucks it away,
 * with the rustle as before. Whoever robs you is one of the side you fought ({@link DownedFoes#robbed}).
 */
final class Muggings {
	/** Looked at this often (ticks); the blow that put them down was this recent (ticks); he comes from no further than this (blocks). */
	static final int EVERY = 5, BLOW_TICKS = 100;
	static final double FROM = 24.0;
	/** Close enough to go through them (blocks); it takes this long (ticks), a rustle every so often; he gives up after this long. */
	static final double REACH = 1.8;
	static final int ROB_TICKS = 50, RUSTLE = 10, GIVE_UP = 600;
	/** Each thing is held up this long (ticks), and the next is pulled out this long after it's tucked away. */
	static final int HOLD = 25, NEXT = 15;
	/** Where he kneels: this far from the middle of the body toward its feet (the belt), and this far out to its side (blocks). */
	static final double BELT = 0.8, SIDE = 0.8;
	static final double PACE = 1.1;
	static final int LINES = 3;
	static final double SAY_RANGE = 12.0;

	private static final class Job {
		final PathfinderMob mugger;
		final UUID mark;
		final long until;
		int robbing;
		/** Things tucked away so far; when the next one comes out (in {@link #robbing} ticks); the one held up now, till when. */
		int taken;
		int nextPull = ROB_TICKS;
		@Nullable ItemStack holding;
		int holdUntil;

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
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			// (anything held up is tucked away before the world is saved)
			for (Job j : JOBS.values()) {
				tuck(j);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			JOBS.clear();
			SEEN_TO.clear();
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
			for (Job j : JOBS.values()) {
				if (j.mugger == entity && j.holding != null) {
					// (struck down with it in his hand: it falls where he does)
					ItemStack held = j.holding;
					j.holding = null;
					if (ItemStack.matches(entity.getItemBySlot(EquipmentSlot.OFFHAND), held)) {
						entity.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
					}
					if (entity.level() instanceof ServerLevel level) {
						ItemEntity drop = new ItemEntity(level, entity.getX(), entity.getY() + 0.5, entity.getZ(), held);
						drop.setDefaultPickUpDelay();
						level.addFreshEntity(drop);
					}
				}
			}
			return true;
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
					end(gone);
				}
				continue;
			}
			Job job = JOBS.get(id);
			if (job != null) {
				if (!step(level, player, job)) {
					JOBS.remove(id);
					end(job);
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
		Vec3 belt = belt(player);
		if (m.position().distanceTo(belt) > REACH) {
			// (to their side, by the belt and pack: not by their head)
			Vec3 spot = kneel(player, belt, m);
			m.getLookControl().setLookAt(belt.x, belt.y + 0.2, belt.z);
			m.getNavigation().moveTo(spot.x, spot.y, spot.z, PACE);
			return true;
		}
		m.getNavigation().stop();
		m.setPose(Pose.CROUCHING);
		j.robbing += EVERY;
		if (j.holding != null) {
			// held up to look at: his eyes on it, not on them
			Vec3 look = m.getEyePosition().add(m.getLookAngle().multiply(1.0, 0.0, 1.0).normalize().scale(0.6));
			m.getLookControl().setLookAt(look.x, m.getEyeY() - 0.1, look.z);
			if (j.robbing >= j.holdUntil) {
				tuck(j);
				m.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, true);
				rustle(level, player);
				j.nextPull = j.robbing + NEXT;
			}
			return true;
		}
		m.getLookControl().setLookAt(belt.x, belt.y + 0.2, belt.z);
		if (j.robbing % RUSTLE < EVERY) {
			m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			rustle(level, player);
		}
		if (j.robbing < j.nextPull) {
			return true;
		}
		List<ItemStack> pulled = j.taken >= TakenGear.MOST ? List.of() : TakenGear.takeFrom(player, 1);
		if (pulled.isEmpty()) {
			Speech.say(level, m, Component.translatable("message.jaymoskingdoms.mugging.done." + level.getRandom().nextInt(LINES)), Speech.YELLOW, SAY_RANGE);
			return false;
		}
		DownedFoes.robbed(player, m);
		ItemStack thing = pulled.getFirst();
		if (m.getItemBySlot(EquipmentSlot.OFFHAND).isEmpty()) {
			// pulled out and held up a moment
			m.setItemSlot(EquipmentSlot.OFFHAND, thing);
			j.holding = thing;
			j.holdUntil = j.robbing + HOLD;
		} else {
			// (no free hand to hold it up in: straight into his things)
			TakenGear.keep(level, m, List.of(thing), j.mark, player.getDisplayName().getString());
			j.taken++;
			j.nextPull = j.robbing + NEXT;
		}
		return true;
	}

	/** Their belt: from the middle of the body lying there, toward its feet (the camera, and the head, are at its position). */
	private static Vec3 belt(ServerPlayer player) {
		double yaw = Math.toRadians(player.yBodyRot);
		return player.position().add(Math.sin(yaw) * BELT, 0.0, -Math.cos(yaw) * BELT);
	}

	/** Where {@code m} kneels to go through them: beside the belt, on his side of the body. */
	private static Vec3 kneel(ServerPlayer player, Vec3 belt, Mob m) {
		double yaw = Math.toRadians(player.yBodyRot);
		Vec3 out = new Vec3(Math.cos(yaw) * SIDE, 0.0, Math.sin(yaw) * SIDE);
		Vec3 a = belt.add(out), b = belt.subtract(out);
		return m.distanceToSqr(a) <= m.distanceToSqr(b) ? a : b;
	}

	private static void rustle(ServerLevel level, ServerPlayer player) {
		BodySearch.sound(level, player, BodySearch.rummageSound(player, level.getRandom().nextInt(3)), 0.55F,
			0.85F + level.getRandom().nextFloat() * 0.3F, 12.0);
	}

	/** What {@code j}'s mugger holds up goes into his things (or falls, if he's gone). */
	private static void tuck(Job j) {
		ItemStack held = j.holding;
		if (held == null) {
			return;
		}
		j.holding = null;
		j.taken++;
		PathfinderMob m = j.mugger;
		if (ItemStack.matches(m.getItemBySlot(EquipmentSlot.OFFHAND), held)) {
			m.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
		}
		if (!(m.level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer owner = level.getServer().getPlayerList().getPlayer(j.mark);
		String name = owner != null ? owner.getDisplayName().getString() : "";
		if (m.isAlive() && !m.isRemoved()) {
			TakenGear.keep(level, m, List.of(held), j.mark, name);
		} else {
			ItemEntity drop = new ItemEntity(level, m.getX(), m.getY() + 0.5, m.getZ(), held);
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
		}
	}

	/** {@code j} is over: anything held up is tucked away, and he gets up. */
	private static void end(Job j) {
		tuck(j);
		stand(j.mugger);
	}

	private static void stand(@Nullable Mob m) {
		if (m != null && m.isAlive() && m.getPose() == Pose.CROUCHING) {
			m.setPose(Pose.STANDING);
		}
	}
}
