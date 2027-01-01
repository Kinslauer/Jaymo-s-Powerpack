package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.tactics.Callouts;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-12-08): "any captured alive or brought in start should have you bandaged to whatever standard your captor or
 * savior meets. with all arrows removed and health restored or healing, or rarely festering if your pillager or barbarian
 * captors use rags. they will still keep you alive although barely."
 * <p>
 * Jaymo's Powers ({@code TakenCare}) does the tending; this says who has the player, so it is done to their standard:
 * a camp by its people (barbarians, pillagers, outlaws, goblins, pirates, orcs, ogres), a realm's cells by how rich the realm
 * is, a village by its folk, travellers with clean rags. It also has captors keep a held captive alive ({@link #tick}: rags
 * retied on a bleed, a bowl of scraps when starving, never past two hearts by their hand), and gives a new life that starts
 * in chains or in the cells old wounds, bandaged and healing ({@link #oldWounds}).
 */
final class CaptiveCare {
	// ================================================================================================================
	// Tuning
	/** How often held captives are looked at (ticks). */
	static final int EVERY = 40;
	/** How far a captor comes from to keep them alive (blocks); how near he has to be (blocks). */
	static final double RANGE = 24.0, HAND = 2.4;
	/** A captor who hasn't reached them by now does it anyway, from where he is (ticks); after, none for this long (ticks). */
	static final int GIVE_UP = 300, GAP = 600;
	/** Lines a captor has for it. */
	static final int LINES = 3;
	// ================================================================================================================

	/** Powers' keepers ({@code TakenCare}): the names it knows. */
	static final String VILLAGE = "village", REALM_RICH = "realm_rich", REALM_POOR = "realm_poor", TRAVELLER = "traveller",
		BARBARIAN = "barbarian", PILLAGER = "pillager", OUTLAW = "outlaw", GOBLIN = "goblin", PIRATE = "pirate", ORC = "orc",
		OGRE = "ogre", HAVEN = "haven";

	private record Visit(Mob captor, String keeper, long since) {
	}

	private static final Map<UUID, Visit> VISITS = new HashMap<>();
	private static final Map<UUID, Long> NEXT = new HashMap<>();

	private static @Nullable MethodHandle keptBy, tendTaken, dressBy, keepAlive, oldWounds, mendTo, pullAll, bleeding;
	private static boolean looked;

	private CaptiveCare() {
	}

	static void register() {
		Callouts.LINES.put("captive.tend", LINES);
		ServerTickEvents.END_SERVER_TICK.register(CaptiveCare::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			VISITS.clear();
			NEXT.clear();
		});
	}

	// ---- Powers ------------------------------------------------------------------------------------------------------

	private static void look() {
		if (looked) {
			return;
		}
		looked = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		try {
			Class<?> care = Class.forName("com.jaymospowers.core.wounds.TakenCare");
			MethodHandles.Lookup lookup = MethodHandles.publicLookup();
			MethodType named = MethodType.methodType(void.class, ServerPlayer.class, String.class);
			keptBy = lookup.findStatic(care, "keptBy", named);
			tendTaken = lookup.findStatic(care, "tendTaken", named);
			dressBy = lookup.findStatic(care, "dressBy", named);
			oldWounds = lookup.findStatic(care, "oldWounds", named);
			keepAlive = lookup.findStatic(care, "keepAlive", MethodType.methodType(int.class, ServerPlayer.class, String.class));
			mendTo = lookup.findStatic(care, "mendTo", MethodType.methodType(void.class, ServerPlayer.class, float.class));
			pullAll = lookup.findStatic(care, "pullAll", MethodType.methodType(List.class, LivingEntity.class, boolean.class));
			bleeding = lookup.findStatic(Class.forName("com.jaymospowers.core.wounds.Bleeding"), "bleeding",
				MethodType.methodType(int.class, Entity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' TakenCare (older Powers?): captives are tended the old way", e);
		}
	}

	private static void call(@Nullable MethodHandle h, ServerPlayer player, String keeper) {
		if (h == null) {
			return;
		}
		try {
			h.invoke(player, keeper);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Powers' TakenCare failed", e);
		}
	}

	/** {@code player} is held by {@code keeper}: their wake (Powers' {@code TakenCare.tendTaken}) is tended to its standard. */
	static void keptBy(ServerPlayer player, String keeper) {
		look();
		call(keptBy, player, keeper);
	}

	/** {@code player} tended as one carried off and woken on line {@code line} ("captured", "jailed", "sheltered"). */
	static void tendTaken(ServerPlayer player, String line) {
		look();
		call(tendTaken, player, line);
	}

	/** {@code player}'s wounds dressed where they are by {@code keeper}'s people. False without Powers' TakenCare. */
	static boolean dressBy(ServerPlayer player, String keeper) {
		look();
		if (dressBy == null) {
			return false;
		}
		call(dressBy, player, keeper);
		return true;
	}

	/** A new life's old wounds, dressed and healing, by {@code keeper}'s people. */
	static void oldWounds(ServerPlayer player, String keeper) {
		look();
		call(oldWounds, player, keeper);
	}

	/** {@code player}'s health raised to at least {@code health}. */
	static void mendTo(ServerPlayer player, float health) {
		look();
		if (mendTo == null) {
			player.setHealth(Math.max(player.getHealth(), Math.min(player.getMaxHealth(), health)));
			return;
		}
		try {
			mendTo.invoke(player, health);
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Powers' TakenCare.mendTo failed", e);
		}
	}

	/** Every arrow and stuck weapon out of {@code player}; the weapons into their pack (for captors to strip with the rest). */
	@SuppressWarnings("unchecked")
	static void pullIntoPack(ServerPlayer player) {
		look();
		if (pullAll == null) {
			return;
		}
		try {
			for (ItemStack stack : (List<ItemStack>)pullAll.invoke((LivingEntity)player, false)) {
				if (!player.getInventory().add(stack)) {
					player.drop(stack, false, net.minecraft.util.Prediction.SERVER_ONLY);
				}
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.warn("Powers' TakenCare.pullAll failed", e);
		}
	}

	private static int keepAlive(ServerPlayer player, String keeper) {
		look();
		if (keepAlive == null) {
			return 0;
		}
		try {
			return (int)keepAlive.invoke(player, keeper);
		} catch (Throwable e) {
			return 0;
		}
	}

	// ---- who keeps them ----------------------------------------------------------------------------------------------

	/** The standard {@code by} (and its camp {@code camp}, or -1) tends a captive to. */
	static String keeperOf(MinecraftServer server, @Nullable Entity by, int camp) {
		if (by instanceof com.jaymoskingdoms.monsters.Ogre) {
			return OGRE;
		}
		if (by != null && Outlaws.is(by)) {
			return OUTLAW;
		}
		if (by instanceof LivingEntity living) {
			if (Orcs.isOrc(living)) {
				return ORC;
			}
			if (Captors.goblin(living)) {
				return GOBLIN;
			}
			if (Pirates.isPirate(living)) {
				return PIRATE;
			}
		}
		if (by instanceof AbstractIllager || by != null && Illagers.isCampIllager(by)) {
			return PILLAGER;
		}
		return campKeeper(server, camp);
	}

	/** The standard camp {@code camp}'s people tend a captive to. */
	static String campKeeper(MinecraftServer server, int camp) {
		if (camp == ShellHunters.CAMP) {
			// (the Bellwardens keep theirs clean and bandaged: they mean to send them home)
			return REALM_POOR;
		}
		if (camp < 0) {
			return BARBARIAN;
		}
		if (Camps.orc(server, camp)) {
			return ORC;
		}
		if (Camps.goblin(server, camp)) {
			return GOBLIN;
		}
		if (Camps.pirate(server, camp)) {
			return PIRATE;
		}
		if (Camps.illager(server, camp)) {
			return PILLAGER;
		}
		return BARBARIAN;
	}

	/**
	 * A realm's standard (Andy's pick): linen in a realm that isn't poor, rags in a poor one; grass bandages in a haven of
	 * the non-human folk ({@link Havens}; Andy: "they can use grass bandages in havens"). {@code f} a realm, fief or village.
	 */
	static String realmKeeper(MinecraftServer server, @Nullable Faction f) {
		if (f == null) {
			return REALM_POOR;
		}
		if (Havens.is(server, f)) {
			return HAVEN;
		}
		Faction realm = f.type() == FactionType.KINGDOM ? f : WalledTowns.realm(server, f);
		return realm != null && Wealth.of(server, realm) != Wealth.Tier.POOR ? REALM_RICH : REALM_POOR;
	}

	// ---- kept alive while held ---------------------------------------------------------------------------------------

	/**
	 * Andy's pick: while held in a camp, captors step in if a captive would bleed out or starve: one of them walks over,
	 * reties the rags, a bowl of scraps, never past two hearts by their hand. A captive they mean to kill is left be; one
	 * being dealt with (a beating) is seen to after.
	 */
	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			UUID id = player.getUUID();
			Visit visit = VISITS.get(id);
			if (!StoryHard.shackled(player) || !player.isAlive() || player.isSpectator() || player.isCreative()
				|| CaptiveConduct.doomed(player)) {
				VISITS.remove(id);
				NEXT.remove(id);
				continue;
			}
			long now = player.level().getGameTime();
			if (visit != null) {
				step(player, visit, now);
				continue;
			}
			if (now % EVERY != 0L || NEXT.getOrDefault(id, Long.MIN_VALUE) > now || !CaptiveConduct.settled(player) || !needs(player)) {
				continue;
			}
			int camp = StoryHard.shackleCamp(player);
			Mob captor = nearest(player, camp);
			if (captor != null) {
				VISITS.put(id, new Visit(captor, keeperOf(server, captor, camp), now));
			}
		}
	}

	/** Bleeding, starving, or below two hearts: what captors won't let a captive come to. */
	private static boolean needs(ServerPlayer player) {
		return bleeding(player) || player.getFoodData().getFoodLevel() <= STARVING
			|| player.getHealth() < Math.min(CAMP_HEALTH, player.getMaxHealth()) && !Downed.isDowned(player);
	}

	/** Whether any part of {@code player} bleeds (Powers' {@code Bleeding.bleeding}). */
	private static boolean bleeding(ServerPlayer player) {
		look();
		if (bleeding == null) {
			return false;
		}
		try {
			return (int)bleeding.invoke((Entity)player) != 0;
		} catch (Throwable e) {
			return false;
		}
	}

	/** Food at or below this is starving (Powers' {@code TakenCare.STARVING}). */
	private static final int STARVING = 4;
	/** Two hearts (Powers' {@code TakenCare.CAMP_HEALTH}). */
	private static final float CAMP_HEALTH = 4.0F;

	private static @Nullable Mob nearest(ServerPlayer player, int camp) {
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob m : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(RANGE),
			m -> m.isAlive() && !m.isNoAi() && !m.isBaby() && !Downed.isDowned(m) && m.getTarget() == null && !m.isSleeping()
				&& !CampNights.asleep(m) && !CaptiveConduct.dealing(m) && Temperaments.humanoid(m) && CaptiveConduct.captor(m, camp))) {
			double d = m.distanceToSqr(player);
			if (d < bestDistance) {
				best = m;
				bestDistance = d;
			}
		}
		return best;
	}

	private static void step(ServerPlayer player, Visit visit, long now) {
		Mob captor = visit.captor();
		boolean late = now - visit.since() > GIVE_UP;
		if (captor.isRemoved() || !captor.isAlive() || Downed.isDowned(captor) || captor.level() != player.level()) {
			VISITS.remove(player.getUUID());
			NEXT.put(player.getUUID(), now + GAP / 4);
			return;
		}
		if (!late && captor.distanceToSqr(player) > HAND * HAND) {
			if (now % 10L == 0L || captor.getNavigation().isDone()) {
				captor.getNavigation().moveTo(player, 0.9);
			}
			return;
		}
		VISITS.remove(player.getUUID());
		NEXT.put(player.getUUID(), now + GAP);
		captor.getNavigation().stop();
		captor.getLookControl().setLookAt(player, 30.0F, 30.0F);
		captor.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		int did = keepAlive(player, visit.keeper());
		if (did == 0) {
			return;
		}
		String what = (did & 1) != 0 ? "rags" : (did & 2) != 0 ? "fed" : "mended";
		if (ORC.equals(visit.keeper()) || OGRE.equals(visit.keeper())) {
			what = (did & 1) != 0 ? "seared" : what;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.captive_care." + what).withStyle(ChatFormatting.GRAY));
		Callouts.say(captor, "captive.tend", player, true);
	}

	// ---- a new life's old wounds -------------------------------------------------------------------------------------

	/** Andy's pick: a life that starts chained, an escaped captive or in the cells has old wounds, bandaged and healing. */
	static void oldWounds(ServerPlayer player, LifeStory.Start landed, int camp, @Nullable Faction realm) {
		MinecraftServer server = player.level().getServer();
		switch (landed) {
			case CHAINED, CAPTIVE -> oldWounds(player, campKeeper(server, camp));
			case SENTENCED -> oldWounds(player, realmKeeper(server, realm));
			default -> {
			}
		}
	}
}
