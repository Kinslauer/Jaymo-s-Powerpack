package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Comrades;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The people a frontier encounter brings into the world ({@link Manhunters}, {@link Frontierfolk}, {@link OutpostRule},
 * {@link TavernLife}): how they fight, whose side they're on, and how they leave.
 * <ul>
 * <li><b>Fighting:</b> an MCA villager without a trade never acts on a target and panics when struck, so anyone who may
 * have to fight takes a guard's trade ({@link #ready}) and is set on a foe through its brain ({@link #fight}).</li>
 * <li><b>Sides:</b> everyone of one encounter shares a side ({@link Comrades#side}) and never goes for the others.</li>
 * <li><b>Leaving:</b> once their part is over they walk off, and go when nobody's looking. When it was cut short (the
 * server stopped, their chunk unloaded) they leave as soon as they load again, so none is left standing about.</li>
 * </ul>
 */
public final class FrontierCast {
	static final int EVERY = 10;
	/** A foe this far off (blocks) has got away; one further than {@link #CLOSE} and out of sight is walked toward. */
	static final double LOST = 72.0, CLOSE = 12.0;
	/** Struck by someone, they're after them this long after the last blow (ticks). */
	static final int ANSWER_TICKS = 200;
	/** Leaving, they're gone past this far from every player (blocks), or out of sight after the first time, or anyway after the second (ticks). */
	static final double GONE_RANGE = 40.0;
	static final long UNSEEN_TICKS = 20L * 15, GONE_TICKS = 20L * 120;
	/** For {@link Part#until}: they're here for good (a garrison) or till their own contract says otherwise. */
	static final long STAYS = Long.MAX_VALUE;

	/** Someone's part: their side, when it ends (game time), whether they're a raider anyone may cut down, and whether they keep their own clothes. */
	record Part(String side, long until, boolean raider, boolean plain) {
		static final Codec<Part> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("side").forGetter(Part::side),
			Codec.LONG.fieldOf("until").forGetter(Part::until),
			Codec.BOOL.optionalFieldOf("raider", false).forGetter(Part::raider),
			Codec.BOOL.optionalFieldOf("plain", false).forGetter(Part::plain)).apply(i, Part::new));
	}

	static final AttachmentType<Part> PART = AttachmentRegistry.create(JaymosKingdoms.id("frontier_part"),
		builder -> builder.persistent(Part.CODEC));

	/** What one of them is at now. */
	private static final class Act {
		@Nullable LivingEntity foe;
		/** The foe is only someone who struck them: dropped once they've been let alone a while. */
		boolean answering;
		/** They leave once this fight's over. */
		boolean thenLeave;
		/** They came to talk to this player, and leave once that's done. */
		@Nullable UUID talkingTo;
		long talkFrom;
		/** Leaving since then (game time), or -1. */
		long leaving = -1L;
	}

	private static final Map<Mob, Act> ABOUT = new IdentityHashMap<>();

	private FrontierCast() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			Part part = entity.getAttached(PART);
			if (part != null && entity instanceof Mob m && !ABOUT.containsKey(m)) {
				Act act = new Act();
				if (part.until() != STAYS) {
					// (the encounter they belonged to is over: nothing remembers it past a restart or an unloaded chunk)
					act.leaving = level.getGameTime();
				}
				ABOUT.put(m, act);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob m) {
				ABOUT.remove(m);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(FrontierCast::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> ABOUT.clear());
	}

	// ---- taking a part ------------------------------------------------------------------------------------------------

	/** A side of its own for a new encounter. */
	static String newSide() {
		return "cast:" + UUID.randomUUID();
	}

	/** {@code mob} has a part on {@code side} for {@code ticks} (or {@link #STAYS}). */
	static void enter(Mob mob, String side, long ticks, boolean plain) {
		long until = ticks == STAYS ? STAYS : mob.level().getGameTime() + ticks;
		mob.setAttached(PART, new Part(side, until, false, plain));
		mob.setPersistenceRequired();
		ABOUT.computeIfAbsent(mob, m -> new Act()).leaving = -1L;
	}

	/** {@link #enter} for one who may have to fight: a guard's trade too. Arm them after this ({@link #arm}), not before. */
	static void ready(Villager v, String side, long ticks, boolean plain) {
		enter(v, side, ticks, plain);
		if (McaCompat.LOADED) {
			McaBridge.fighter(v, plain);
		}
	}

	/** {@code mob} holds or wears {@code stack}, and carries one too: MCA's guards dress from what they carry. */
	static void arm(Mob mob, EquipmentSlot slot, ItemStack stack) {
		if (McaCompat.LOADED) {
			McaBridge.arm(mob, slot, stack);
			if (slot != EquipmentSlot.OFFHAND) {
				// (the one they carry can fall from them, so the one they wear doesn't: never two of a thing)
				mob.setDropChance(slot, 0.0F);
			}
		} else {
			mob.setItemSlot(slot, stack);
		}
	}

	/** {@code mob} is an open enemy from now on: an outlaw to every guard ({@link Outlaws#is}). */
	static void turnRaider(Mob mob) {
		Part part = mob.getAttached(PART);
		if (part != null) {
			mob.setAttached(PART, new Part(part.side(), part.until(), true, part.plain()));
		}
	}

	/** {@code mob} has no part here any more (hired away, say): it goes on as whatever it is now. */
	static void release(Mob mob) {
		mob.removeAttached(PART);
		ABOUT.remove(mob);
	}

	/** {@code mob} is here to talk to {@code player}, and leaves once the talk is over. */
	static void talkingTo(Mob mob, ServerPlayer player) {
		Act act = ABOUT.computeIfAbsent(mob, m -> new Act());
		act.talkingTo = player.getUUID();
		act.talkFrom = mob.level().getGameTime();
	}

	// ---- who they are ---------------------------------------------------------------------------------------------------

	static boolean is(Entity e) {
		return e.hasAttached(PART);
	}

	/** (Comrades.side) the side of {@code e}'s encounter, or null. */
	public static @Nullable String side(Entity e) {
		Part part = e.getAttached(PART);
		return part == null ? null : part.side();
	}

	/** (Outlaws.is) one who came to rob, burn or kill. */
	static boolean raider(Entity e) {
		Part part = e.getAttached(PART);
		return part != null && part.raider();
	}

	/** (Uniforms.outfits) they keep the clothes they came in, not a guard's. */
	static boolean plain(Entity e) {
		Part part = e.getAttached(PART);
		return part != null && part.plain();
	}

	/** {@code by} struck {@code mob} within the last {@code ticks}. */
	static boolean struckBy(@Nullable Mob mob, LivingEntity by, int ticks) {
		return mob != null && mob.getLastHurtByMob() == by && mob.tickCount - mob.getLastHurtByMobTimestamp() < ticks;
	}

	/** {@code mob} landed a blow on {@code on} within the last {@code ticks}. */
	static boolean struckMob(LivingEntity on, Mob mob, int ticks) {
		return on.getLastHurtByMob() == mob && on.tickCount - on.getLastHurtByMobTimestamp() < ticks;
	}

	// ---- fighting -------------------------------------------------------------------------------------------------------

	/** {@code mob} goes for {@code foe} till one is down or away, then leaves. */
	static void fight(@Nullable Mob mob, LivingEntity foe) {
		engage(mob, foe);
		Act act = mob == null ? null : ABOUT.get(mob);
		if (act != null && act.foe == foe) {
			act.thenLeave = true;
		}
	}

	/** {@code mob} goes for {@code foe}, its encounter still under way: it waits to be told what's next once one is down or away. */
	static void engage(@Nullable Mob mob, LivingEntity foe) {
		if (mob == null || !mob.isAlive() || Downed.isDowned(mob) || over(mob, foe)) {
			return;
		}
		Act act = ABOUT.computeIfAbsent(mob, m -> new Act());
		act.foe = foe;
		act.answering = false;
		act.thenLeave = false;
		act.talkingTo = null;
		act.leaving = -1L;
		press(mob, foe);
	}

	/** {@code mob} lets its foe go and does nothing more about them (its encounter has other plans). */
	static void letGo(@Nullable Mob mob) {
		if (mob == null || !mob.isAlive()) {
			return;
		}
		Act act = ABOUT.get(mob);
		if (act != null) {
			act.foe = null;
			act.answering = false;
		}
		mob.setAggressive(false);
		if (Comrades.target(mob) != null) {
			Comrades.stand(mob);
		}
	}

	/** {@code foe} is no longer worth chasing: gone, far off, or down and not one {@code mob} would finish. */
	static boolean over(Mob mob, LivingEntity foe) {
		return !foe.isAlive() || foe.isRemoved() || foe.level() != mob.level() || mob.distanceToSqr(foe) > LOST * LOST
			|| foe instanceof Player p && (p.isCreative() || p.isSpectator())
			|| Downed.isDowned(foe) && !mob.canAttack(foe);
	}

	private static void press(Mob mob, LivingEntity foe) {
		if (Comrades.target(mob) != null || Comrades.busy(mob) || !mob.canAttack(foe)) {
			// (at it already, perhaps with another of the same fight; falling back or mending; or made to hold off for now)
			return;
		}
		mob.setAggressive(true);
		if (mob.hasLineOfSight(foe) || mob.distanceToSqr(foe) < CLOSE * CLOSE) {
			Comrades.aim(mob, foe);
		} else {
			mob.getNavigation().moveTo(foe, 1.1);
		}
	}

	// ---- leaving --------------------------------------------------------------------------------------------------------

	/** {@code mob}'s part is over: it sets down whoever it carries, walks off, and goes when nobody's looking. */
	static void leave(@Nullable Mob mob) {
		if (mob == null || mob.isRemoved() || !mob.isAlive()) {
			return;
		}
		PowersCompat.npcLetGo(mob);
		letGo(mob);
		Act act = ABOUT.computeIfAbsent(mob, m -> new Act());
		act.talkingTo = null;
		if (act.leaving < 0L) {
			act.leaving = mob.level().getGameTime();
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 7 || ABOUT.isEmpty()) {
			return;
		}
		for (Map.Entry<Mob, Act> e : new ArrayList<>(ABOUT.entrySet())) {
			Mob mob = e.getKey();
			Part part = mob.getAttached(PART);
			if (part == null || mob.isRemoved() || !mob.isAlive() || !(mob.level() instanceof ServerLevel level)) {
				ABOUT.remove(mob);
				continue;
			}
			step(level, mob, part, e.getValue(), level.getGameTime());
		}
	}

	private static void step(ServerLevel level, Mob mob, Part part, Act act, long now) {
		if (mob instanceof Villager v && (Captives.bound(v) || Arrests.held(v) || Company.soldier(v) || McaCompat.following(v) != null)) {
			// taken prisoner, or taken on: somebody else's to deal with now
			mob.removeAttached(PART);
			ABOUT.remove(mob);
			return;
		}
		if (com.jaymoskingdoms.forms.Duels.busy(mob.getUUID())) {
			// (in a fair bout with somebody, a road's ronin: RoadRonin; its blows are no quarrel)
			act.foe = null;
			return;
		}
		if (Downed.isDowned(mob) || PowersCompat.isCarried(mob)) {
			// (they leave once they're up again)
			act.foe = null;
			return;
		}
		if (act.foe == null && mob instanceof PathfinderMob p && McaCompat.isGuard(p)) {
			LivingEntity by = mob.getLastHurtByMob();
			if (by != null && struckBy(mob, by, ANSWER_TICKS) && !part.side().equals(Comrades.side(by)) && !Downed.isDowned(by) && !over(mob, by)) {
				act.foe = by;
				act.answering = true;
			}
		}
		if (act.foe != null) {
			// (someone who only struck them is let be once down, or quiet a while)
			boolean calm = act.answering && (Downed.isDowned(act.foe) || !struckBy(mob, act.foe, ANSWER_TICKS));
			if (!calm && !over(mob, act.foe)) {
				press(mob, act.foe);
				return;
			}
			boolean done = act.thenLeave && !act.answering && part.until() != STAYS;
			letGo(mob);
			if (done) {
				leave(mob);
			}
			return;
		}
		if (act.talkingTo != null && now - act.talkFrom > 40L) {
			ServerPlayer to = level.getServer().getPlayerList().getPlayer(act.talkingTo);
			if (to == null || !Menus.askedBy(to, mob)) {
				leave(mob);
			}
		}
		if (act.leaving < 0L && now > part.until()) {
			leave(mob);
		}
		if (act.leaving >= 0L) {
			walkOff(level, mob, now - act.leaving);
		}
	}

	private static void walkOff(ServerLevel level, Mob mob, long since) {
		Player near = level.getNearestPlayer(mob, GONE_RANGE);
		if (near == null || since > GONE_TICKS || since > UNSEEN_TICKS && !seen(level, mob)) {
			ABOUT.remove(mob);
			McaCompat.vanish(mob);
			return;
		}
		if (Comrades.target(mob) != null) {
			// (a monster on the way)
			return;
		}
		Vec3 away = mob.position().subtract(near.position()).multiply(1.0, 0.0, 1.0);
		away = away.lengthSqr() < 1.0E-3 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
		Manhunters.marchToward(mob, BlockPos.containing(mob.position().add(away.scale(24.0))), 0.95);
	}

	private static boolean seen(ServerLevel level, Mob mob) {
		List<ServerPlayer> near = level.getPlayers(p -> !p.isSpectator() && p.distanceToSqr(mob) < GONE_RANGE * GONE_RANGE);
		for (ServerPlayer p : near) {
			if (p.hasLineOfSight(mob)) {
				return true;
			}
		}
		return false;
	}
}
