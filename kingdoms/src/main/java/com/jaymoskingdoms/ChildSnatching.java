package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.npc.villager.Villager;

/**
 * A child carried off by a player (Andy, 2026-12-16): Powers' F grab slings a village child over the shoulder
 * ({@code Carry#snatch}), as raiders carry off captives ({@link KidnapRaids}). The child cries out for help. Anyone of the
 * town's people near enough to hear it ({@link #HEAR_RANGE}, no need to see) makes it a kidnapping: the heaviest kind of crime
 * ({@link Theft.Crime#KIDNAP}), so the cry goes up, the realm turns on you and its guards come after you. Andy: "if noone is
 * around to hear, then nothing happen either".
 */
final class ChildSnatching {
	/** How far the child's cry carries to the town's people (blocks), and to everyone's ears ({@link Speech#say}). */
	static final double HEAR_RANGE = 16.0, CRY_RANGE = 24.0;

	private ChildSnatching() {
	}

	static void register() {
		PowersCompat.listen("com.jaymospowers.core.Carry", "SNATCHED_LISTENERS", (ServerPlayer carrier, Entity child) -> snatched(carrier, child));
	}

	private static void snatched(ServerPlayer player, Entity taken) {
		if (!(taken instanceof LivingEntity child) || !(child.level() instanceof ServerLevel level)) {
			return;
		}
		Speech.say(level, child, Component.translatable("speech.jaymoskingdoms.raid.kidnap_cry"), Speech.RED, CRY_RANGE);
		level.playSound(null, child.getX(), child.getY(), child.getZ(), SoundEvents.VILLAGER_HURT, SoundSource.NEUTRAL, 1.0F, 1.5F);
		Faction f = Theft.lawAt(level, child.blockPosition());
		if (f == null) {
			return;
		}
		List<LivingEntity> heard = hearers(level, f, player, child);
		if (!heard.isEmpty()) {
			Theft.commit(player, level, f, Theft.Crime.KIDNAP, null, false, heard);
		}
	}

	/** The town's people awake within {@link #HEAR_RANGE} of the child: its folk, villagers (not other children), its golems. Nearest first. */
	static List<LivingEntity> hearers(ServerLevel level, Faction f, ServerPlayer player, LivingEntity child) {
		List<LivingEntity> out = new ArrayList<>();
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, child.getBoundingBox().inflate(HEAR_RANGE), LivingEntity::isAlive)) {
			if (e == child || e == player || e.isSleeping() || e.isBaby() || e.distanceTo(child) > HEAR_RANGE) {
				continue;
			}
			boolean ours = e instanceof Folk folk ? folk.factionId() == f.id() : e instanceof Villager || e instanceof IronGolem g && !g.isPlayerCreated();
			if (!ours) {
				continue;
			}
			if (e instanceof Villager || e instanceof IronGolem) {
				Faction theirs = Theft.lawAt(level, e.blockPosition());
				if (theirs == null || theirs.id() != f.id()) {
					continue;
				}
			}
			out.add(e);
		}
		out.sort((a, b) -> Double.compare(a.distanceToSqr(child), b.distanceToSqr(child)));
		return out;
	}
}
