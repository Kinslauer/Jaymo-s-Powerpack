package com.jaymoskingdoms.fight.stealth;

import com.jaymoskingdoms.GuardWatch;
import com.jaymoskingdoms.Identities;
import com.jaymoskingdoms.fight.tactics.Comrades;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * Andy's stealth pick m4 (2026-12-17, from the Assassin's Creed AI video): your look remembered. A person who fights
 * ({@link GuardWatch#person}) who spotted you (set on you) or fought you knows your look for the rest of that day: they make
 * up their mind about you twice as fast ({@link #NOTICE}, {@link ThinkFirst}) and grow suspicious twice as fast
 * ({@link #SUSPICION}, {@link GuardWatch}), and the meter says why ({@link Noticers#KNOWN}).
 * <p>
 * Your look is what you wear over your body (helmet, chest, legs, boots: the kind and its dye, not its wear) and whether a
 * hood is up or a mask on, which one ({@link Identities}). Change any of it and they have to look twice. A downed one who
 * comes round tells his friends your look ({@link BodyFound}). Not saved: a restart forgets faces.
 */
public final class Looks {
	/** How much faster (a share of the time) a known look is noticed, and how much faster suspicion grows. */
	static final double NOTICE = 0.5;
	static final float SUSPICION = 2.0F;
	/** How often (ticks) those set on a player are looked over, and how far round each player (blocks). */
	static final int EVERY = 10;
	static final double RANGE = 48.0;

	/** A look counts as known from this long (ticks) after it was learnt: the meeting it was learnt in isn't "known" yet. */
	static final long SETTLES = 100L;

	private record Known(int look, long day, long at) {
	}

	private static final Map<Mob, Map<UUID, Known>> KNOWN = new WeakHashMap<>();

	private Looks() {
	}

	public static void register() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register(Looks::fought);
		ServerTickEvents.END_SERVER_TICK.register(Looks::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> KNOWN.clear());
	}

	/** {@code player}'s look just now, as one number. */
	static int look(ServerPlayer player) {
		int h = 17;
		for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
			ItemStack s = player.getItemBySlot(slot);
			h = h * 31 + (s.isEmpty() ? 0 : BuiltInRegistries.ITEM.getKey(s.getItem()).hashCode());
			DyedItemColor dye = s.isEmpty() ? null : s.get(DataComponents.DYED_COLOR);
			h = h * 31 + (dye == null ? 0 : dye.rgb());
		}
		String hood = Identities.hooded(player) ? Identities.hoodKey(player) : null;
		String mask = Identities.maskKey(player);
		h = h * 31 + (hood == null ? 0 : hood.hashCode() + 1);
		return h * 31 + (mask == null ? 0 : mask.hashCode() + 2);
	}

	private static long day(Level level) {
		return Math.floorDiv(level.getOverworldClockTime(), 24000L);
	}

	/** {@code mob} knows {@code player}'s look from now till the day is out. */
	static void remember(Mob mob, ServerPlayer player) {
		if (GuardWatch.person(mob)) {
			KNOWN.computeIfAbsent(mob, m -> new HashMap<>()).put(player.getUUID(), new Known(look(player), day(mob.level()), mob.level().getGameTime()));
		}
	}

	/** Whether {@code mob} knows the look {@code player} has on now. */
	public static boolean knows(Mob mob, @Nullable LivingEntity player) {
		if (!(player instanceof ServerPlayer p)) {
			return false;
		}
		Map<UUID, Known> known = KNOWN.get(mob);
		Known k = known == null ? null : known.get(p.getUUID());
		return k != null && k.day() == day(mob.level()) && mob.level().getGameTime() - k.at() >= SETTLES && k.look() == look(p);
	}

	/** Time to notice {@code player}, as a share: {@link #NOTICE} for a known look. */
	static double notice(Mob mob, ServerPlayer player) {
		return knows(mob, player) ? NOTICE : 1.0;
	}

	/** How fast suspicion of {@code player} grows, as a share: {@link #SUSPICION} for a known look. */
	public static float suspicion(Mob mob, ServerPlayer player) {
		return knows(mob, player) ? SUSPICION : 1.0F;
	}

	private static void fought(LivingEntity victim, DamageSource source, float baseDamage, float damage, boolean blocked) {
		if (victim instanceof Mob mob && source.getEntity() instanceof ServerPlayer player) {
			remember(mob, player);
		} else if (victim instanceof ServerPlayer player && source.getEntity() instanceof Mob mob) {
			remember(mob, player);
		}
	}

	/** Those set on a player have spotted them. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0) {
			return;
		}
		for (ServerLevel level : server.getAllLevels()) {
			for (ServerPlayer player : level.players()) {
				if (player.isSpectator() || player.isCreative() || !player.isAlive()) {
					continue;
				}
				for (Mob mob : level.getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE),
					m -> m.isAlive() && Comrades.target(m) == player && GuardWatch.person(m))) {
					remember(mob, player);
					// (Andy's stealth pick h1) one of a camp set on them on its ground blows the horn at once
					SpottedWord.targeting(level, mob, player);
				}
			}
		}
	}
}
