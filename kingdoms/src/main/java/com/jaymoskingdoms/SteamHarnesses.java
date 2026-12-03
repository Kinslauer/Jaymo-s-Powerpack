package com.jaymoskingdoms;

import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import org.jspecify.annotations.Nullable;

/**
 * Steam-town work harnesses (Andy's pick E3 from Adventurer's Harness: "they should be a steampunk thing only"). Jaymo's
 * Powers makes the harness (its {@code steam_harness}, found by id like the rest of {@link SteamGoods}, so a world without
 * Powers has none); the steam towns are the only places that build it ({@link SteamTrades}: their engineers sell it), and
 * the only places its people wear it. About half of a steam town's builders and miners ({@link Folk#FOREMAN},
 * {@link Folk#WORKER}, {@link Folk#MINER}, the folk or the MCA villagers in the job) and of its tinkers wear one, strapped
 * on the back (the body slot, which Powers draws as two brass arms round a boiler, striking at the work with each swing of
 * the hand). Who wears one is fixed by who they are, so it doesn't come and go. It isn't theirs to drop.
 * <ul>
 * <li>At the work, the arms speed it: a harnessed builder lays, and a harnessed miner digs, in {@link #WORK_PACE} of the
 * time ({@link #pace}; Construction, Mines, Gatherers).</li>
 * <li>A harnessed tinker near the bench works it now and then, the arms going at it ({@link #TINKER_ONE_IN}).</li>
 * </ul>
 */
public final class SteamHarnesses {
	/** How often the towns' people are looked over (ticks), and how far out from the bell a town's builders and miners are found (blocks). */
	static final int EVERY = 100;
	static final double REACH = 160.0;
	/** One in this many of the trades wears one (by who they are). */
	static final int ONE_IN = 2;
	/** How much of the time a harnessed worker's work takes. */
	static final float WORK_PACE = 0.6F;
	/** A harnessed tinker at the bench: within this many blocks of it, it works it one look in this many. */
	static final double BENCH_NEAR = 3.0;
	static final int TINKER_ONE_IN = 2;

	private SteamHarnesses() {
	}

	static void register() {
		ServerTickEvents.END_LEVEL_TICK.register(level -> {
			if (level.getGameTime() % EVERY == 0L && level == Factions.level(level.getServer()) && SteamGoods.powers()) {
				look(level);
			}
		});
	}

	/** Powers' steam work harness, or null without Powers. */
	static @Nullable Item harness() {
		return SteamGoods.item(SteamGoods.POWERS, "steam_harness");
	}

	/** Whether {@code body} wears a steam work harness. */
	static boolean wears(LivingEntity body) {
		Item item = harness();
		return item != null && body.getItemBySlot(EquipmentSlot.BODY).is(item);
	}

	/** {@code ticks} of work, cut to {@link #WORK_PACE} of it for a worker in a harness. */
	static int pace(LivingEntity worker, int ticks) {
		return wears(worker) ? Math.max(1, Math.round(ticks * WORK_PACE)) : ticks;
	}

	/** Whether {@code id} is one who wears one, of a trade that might (half of them, the same half every time). */
	private static boolean chosen(UUID id) {
		return Math.floorMod(id.getLeastSignificantBits() ^ id.getMostSignificantBits() >>> 7, ONE_IN) == 0;
	}

	private static void look(ServerLevel level) {
		Item item = harness();
		if (item == null) {
			return;
		}
		for (SteamTowns.Town town : SteamTowns.all(level)) {
			Faction f = Factions.get(level.getServer(), town.id());
			if (f == null || !level.isPositionEntityTicking(f.seat())) {
				continue;
			}
			for (Mob mob : level.getEntitiesOfClass(Mob.class, new AABB(f.seat()).inflate(REACH), m -> m.isAlive() && !m.isBaby())) {
				boolean tinker = mob instanceof Villager v && v.getVillagerData().profession().value() == Professions.TINKER
					&& mob.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(f.seat())) <= SteamTowns.TOWN_REACH * SteamTowns.TOWN_REACH;
				boolean digs = mob instanceof Worker w && w.factionId() == town.id()
					&& (w.role() == Folk.FOREMAN || w.role() == Folk.WORKER || w.role() == Folk.MINER);
				if (!tinker && !digs || !chosen(mob.getUUID())) {
					continue;
				}
				if (!wears(mob) && mob.getItemBySlot(EquipmentSlot.BODY).isEmpty()) {
					mob.setItemSlot(EquipmentSlot.BODY, new ItemStack(item));
					mob.setDropChance(EquipmentSlot.BODY, 0.0F);
				}
				if (tinker && wears(mob) && level.getRandom().nextInt(TINKER_ONE_IN) == 0) {
					atBench(level, (Villager)mob);
				}
			}
		}
	}

	/** A harnessed tinker standing by the bench works it: a look at it and a swing, the arms going at it. */
	private static void atBench(ServerLevel level, Villager v) {
		GlobalPos site = v.getBrain().getMemory(MemoryModuleType.JOB_SITE).orElse(null);
		if (site == null || site.dimension() != level.dimension()) {
			return;
		}
		BlockPos bench = site.pos();
		if (v.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(bench)) > BENCH_NEAR * BENCH_NEAR || v.isSleeping() || v.isTrading()) {
			return;
		}
		v.getLookControl().setLookAt(bench.getX() + 0.5, bench.getY() + 0.8, bench.getZ() + 0.5);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
	}
}
