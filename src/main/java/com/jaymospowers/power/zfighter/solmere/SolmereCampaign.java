package com.jaymospowers.power.zfighter.solmere;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.brawl.Brawl;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Knockout;
import com.jaymospowers.power.zfighter.WallBreak;
import com.jaymospowers.power.zfighter.ZFighterInvasions;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterNpcs.Option;
import com.jaymospowers.power.zfighter.ZFighterSiegeBeats;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.jaymospowers.power.zfighter.ZFighterStrings;
import com.jaymospowers.power.zfighter.sky.Charts;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The {@link Solmeri} who go out to conquer (Andy's picks, 2026-12-24). Kingdoms' {@code SolmereConquests} decides everything
 * about it: when a ship comes, over which kingdom, who of them does what and whom they fight. Here are their bodies: they are
 * made, flown, fought with and talked to like any of their people, and whoever they beat is mostly knocked cold, not killed.
 * <ul>
 * <li><b>The warrior</b> who leads them yields at a fifth of their health ({@link #YIELDS}), and never dies of it.</li>
 * <li><b>The one who warns</b> ({@link #warn}): once the letter was read aloud ({@link SolmereLetter}), a warrior who won't go
 * along comes to that player two days before a ship, names the kingdom, and stays to fight beside them if asked.</li>
 * </ul>
 */
public final class SolmereCampaign {
	// ---- tuning ----
	/** On each of them; one Kingdoms doesn't know (left over from before the server stopped) is taken out of the world. */
	static final String TAG = "jaymospowers_solmeri_campaign";
	/** The one who leads yields at this share of their health. */
	static final float YIELDS = 0.2F;
	/** One in this many of those they strike down is killed; the rest are knocked cold ("few people die"). */
	static final int KILLED_ONE_IN = 10;
	/** This near a goal they are there; further off than the other they fly, nearer they walk. */
	static final double THERE = 1.4, WALKS = 9.0;
	/** Not a block nearer their goal for this long (ticks), they go through the wall in the way; how deep a hole at most. */
	static final int STUCK = 60, THROUGH = 3;
	/** Coming up from under a place, they make for this far over it. */
	static final double OVER = 2.5;
	/** The one who warns says it this near, waits this long to be asked to stay, and follows and guards within these. */
	static final double SAYS_FROM = 5.0, FOLLOWS = 7.0, FLIES_AFTER = 14.0, GUARDS = 32.0, LOST = 80.0;
	static final int WAITS = 20 * 60 * 2;

	/** On a player: the kingdom the one who warned them was asked to stay and fight for. */
	static final AttachmentType<String> STAYS = AttachmentRegistry.create(JaymosPowers.id("solmere_stays"),
		builder -> builder.persistent(Codec.STRING).copyOnDeath());

	/** The one who warns: whom, of which kingdom, and until when they wait (0: they haven't said it yet; -1: they stay). */
	private static final class Friend {
		final PathfinderMob mob;
		final UUID player;
		final String kingdom;
		long until;

		Friend(PathfinderMob mob, UUID player, String kingdom, long until) {
			this.mob = mob;
			this.player = player;
			this.kingdom = kingdom;
			this.until = until;
		}
	}

	private static @Nullable Friend friend;

	/** How near one was to their goal at best, and when. */
	private record Headway(Vec3 goal, double best, long at) {
	}

	private static final Map<PathfinderMob, Headway> HEADWAY = new WeakHashMap<>();
	/** The player who last hurt each, and when. */
	private record Blow(UUID player, long at) {
	}

	private static final Map<PathfinderMob, Blow> BLOWS = new WeakHashMap<>();

	private SolmereCampaign() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SolmereCampaign::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			friend = null;
			HEADWAY.clear();
			BLOWS.clear();
		});
		ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> !spared(entity, source));
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (is(entity) && entity.isAlive() && entity.getHealth() <= entity.getMaxHealth() * YIELDS) {
				yields((PathfinderMob)entity);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (is(entity)) {
				ask("fell", null, new Class<?>[] {PathfinderMob.class}, entity);
			}
		});
	}

	/** Whether {@code e} is one of those out conquering. */
	static boolean is(@Nullable Entity e) {
		return e instanceof PathfinderMob && e.entityTags().contains(TAG);
	}

	/** One of them left over from before the server stopped, or from another day. */
	static boolean astray(PathfinderMob mob) {
		return is(mob) && !(ask("knows", false, new Class<?>[] {PathfinderMob.class}, mob) instanceof Boolean b && b);
	}

	private static @Nullable Object ask(String method, @Nullable Object otherwise, Class<?>[] types, Object... args) {
		return KingdomsCompat.call("SolmereConquests", method, types, otherwise, args);
	}

	// ---- called by Kingdoms (reflection) ----------------------------------------------------------------------------------

	/** One of them at {@code at}, the one who leads if {@code warrior}; null without MCA. */
	public static @Nullable PathfinderMob soldier(ServerLevel level, Vec3 at, float yaw, boolean warrior) {
		PathfinderMob mob = Solmeri.make(level, at, yaw, warrior ? Solmeri.WARRIOR : Solmeri.ORDINARY);
		if (mob != null) {
			mob.addTag(TAG);
		}
		return mob;
	}

	/** {@code mob} is done here: up into the sky, and gone. */
	public static void leave(PathfinderMob mob) {
		mob.stopRiding();
		SolmereThrone.go(mob, mob.level().getGameTime());
	}

	/** {@code mob} says one of the {@code n} ways of {@code key}. */
	public static void say(PathfinderMob mob, String key, int n, Object[] args) {
		Solmeri.say(mob, words(mob, key, n, args));
	}

	private static Component words(PathfinderMob mob, String key, int n, Object... args) {
		return Component.translatable("talk.jaymospowers.solmeri.coming." + key + "." + mob.getRandom().nextInt(n), args);
	}

	/** The player who holds the throne of the Solmeri, or null. */
	public static @Nullable UUID holder(MinecraftServer server) {
		return SolmereThrone.reign(server).holder().orElse(null);
	}

	/** What became of the letter: {@link SolmereLetter.Fate}'s place in its order. */
	public static int letter(MinecraftServer server) {
		return SolmereLetter.fate(server).ordinal();
	}

	public static @Nullable UUID letterBy(MinecraftServer server) {
		return SolmereLetter.by(server);
	}

	/** Solmere's star chart. */
	public static ItemStack chart() {
		return Charts.stack(ZFighterSpace.SOLMERE);
	}

	/** Whether the kingdom at {@code seat} is a tyrant's just now, or under attack by one. */
	public static boolean tyrants(ServerLevel level, BlockPos seat) {
		return ZFighterInvasions.at(seat) || ZFighterSiegeBeats.heldAt(level, seat);
	}

	/** The one who won't go along comes to {@code player} to name {@code kingdom}. False if they can't get there now. */
	public static boolean warn(ServerPlayer player, String kingdom) {
		if (friend != null) {
			return false;
		}
		PathfinderMob mob = SolmereThrone.come(player, Solmeri.WARRIOR);
		if (mob == null) {
			return false;
		}
		friend = new Friend(mob, player.getUUID(), kingdom, 0L);
		return true;
	}

	// ---- what the rest ask --------------------------------------------------------------------------------------------------

	/** Whether {@code npc} is the one who came to warn {@code player}, or one of those out conquering (who have their own word for everybody). */
	public static boolean visits(ServerPlayer player, LivingEntity npc) {
		return is(npc) || defector(npc) && friend.player.equals(player.getUUID());
	}

	/** Whether {@code e} is the one who warns, and may strike their own. */
	static boolean defector(@Nullable Entity e) {
		return friend != null && friend.mob == e;
	}

	/** {@code player} struck {@code victim}: true if it is nothing the people on Solmere hear of. */
	static boolean struck(ServerPlayer player, LivingEntity victim) {
		if (defector(victim)) {
			return true;
		}
		if (!is(victim)) {
			return false;
		}
		BLOWS.put((PathfinderMob)victim, new Blow(player.getUUID(), victim.level().getGameTime()));
		ask("struck", null, new Class<?>[] {PathfinderMob.class, ServerPlayer.class}, victim, player);
		return true;
	}

	/** Whom {@code mob} fights, if it is in this. */
	static @Nullable LivingEntity foe(ServerLevel level, PathfinderMob mob) {
		if (is(mob)) {
			return ask("foe", null, new Class<?>[] {PathfinderMob.class}, mob) instanceof LivingEntity e && e.isAlive() && e.level() == level ? e : null;
		}
		Friend f = friend;
		if (f == null || f.mob != mob || f.until != -1L || !(level.getPlayerByUUID(f.player) instanceof ServerPlayer player)) {
			return null;
		}
		LivingEntity hit = player.getLastHurtMob();
		if (hit != null && hit.isAlive() && hit.level() == level && player.tickCount - player.getLastHurtMobTimestamp() < 200 && hit.distanceTo(player) < GUARDS) {
			return hit;
		}
		PathfinderMob best = null;
		double bestD = GUARDS * GUARDS;
		for (PathfinderMob other : Solmeri.in(level)) {
			double d = other.distanceToSqr(player);
			if (d < bestD && is(other) && other.getTarget() != null) {
				bestD = d;
				best = other;
			}
		}
		return best;
	}

	/** Whether {@code mob} has something to do here with no one to fight, and does it. */
	static boolean leads(ServerLevel level, PathfinderMob mob, long now) {
		if (is(mob)) {
			if (ask("goal", null, new Class<?>[] {PathfinderMob.class}, mob) instanceof Vec3 goal) {
				goes(level, mob, goal, now);
			} else {
				HEADWAY.remove(mob);
			}
			return true;
		}
		Friend f = friend;
		if (f == null || f.mob != mob) {
			return false;
		}
		if (!(level.getPlayerByUUID(f.player) instanceof ServerPlayer player)) {
			return true;
		}
		double d = mob.distanceTo(player);
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (d > FLIES_AFTER || Brawl.flying(mob) && d > SAYS_FROM) {
			Brawl.flyTo(mob, player);
		} else if (d > (f.until == 0L ? SAYS_FROM : FOLLOWS)) {
			mob.getNavigation().moveTo(player, 1.1);
		} else if (f.until == 0L) {
			f.until = now + WAITS;
			Solmeri.say(mob, words(mob, "warn", 3, f.kingdom));
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.solmere.warned", f.kingdom));
		} else if (Solmeri.aloft(player)) {
			Solmeri.beside(mob, player);
		} else if (!Brawl.flying(mob)) {
			mob.getNavigation().stop();
		}
		return true;
	}

	/** On the way to {@code goal}: on foot when it is near and there is a way, else through the air, and at last through the wall. */
	private static void goes(ServerLevel level, PathfinderMob mob, Vec3 goal, long now) {
		double d = mob.position().distanceTo(goal);
		if (d < THERE) {
			HEADWAY.remove(mob);
			mob.getNavigation().stop();
			return;
		}
		mob.stopRiding();
		Headway h = HEADWAY.get(mob);
		if (h == null || h.goal().distanceToSqr(goal) > 16.0 || d < h.best() - 1.0) {
			h = new Headway(goal, d, now);
			HEADWAY.put(mob, h);
		}
		boolean stuck = now - h.at() > STUCK;
		if (stuck && d < WALKS) {
			// (as near as this they break nothing, it is someone's throne or a door: they are simply there, too quick to follow)
			HEADWAY.remove(mob);
			mob.getNavigation().stop();
			mob.setDeltaMovement(Vec3.ZERO);
			mob.snapTo(goal.x, goal.y, goal.z, mob.getYRot(), 0.0F);
			return;
		}
		if (stuck) {
			HEADWAY.put(mob, new Headway(goal, d, now));
			Vec3 way = goal.subtract(mob.position());
			// (a roof or a floor between goes up or down, not the wall beside them)
			HitResult between = level.clip(new ClipContext(mob.getBoundingBox().getCenter(), goal.add(0.0, 0.5, 0.0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob));
			boolean upright = way.horizontalDistance() * 2.0 < Math.abs(way.y) || between instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
				&& hit.getDirection().getAxis().isVertical();
			WallBreak.burst(level, mob, upright ? new Vec3(0.0, Math.signum(way.y), 0.0) : way.multiply(1.0, 0.0, 1.0).normalize(), THROUGH);
		}
		if (d < WALKS && !mob.onGround() && comesDown(level, mob, goal)) {
			// (over it with nothing between: they let themselves down, and walk the rest)
			return;
		}
		if (d < WALKS && !Brawl.flying(mob) && mob.getNavigation().moveTo(goal.x, goal.y, goal.z, 0.9) && mob.getNavigation().getPath() != null
			&& mob.getNavigation().getPath().canReach()) {
			return;
		}
		// (they'd hover short of it: under it, they make for a little over it)
		Brawl.flyOver(mob, mob.getY() < goal.y - 0.6 ? goal.add(0.0, OVER, 0.0) : goal, Solmeri.STEP + 4);
	}

	/** Whether {@code goal} is on the ground, and in plain sight. */
	private static boolean comesDown(ServerLevel level, PathfinderMob mob, Vec3 goal) {
		BlockPos under = BlockPos.containing(goal.x, goal.y - 0.2, goal.z);
		return mob.getY() > goal.y - 0.6 && !level.getBlockState(under).getCollisionShape(level, under).isEmpty() && level.clip(new ClipContext(mob.position().add(0.0, 0.5, 0.0), goal.add(0.0, 0.5, 0.0),
			ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mob)).getType() == HitResult.Type.MISS;
	}

	// ---- how it goes ----------------------------------------------------------------------------------------------------------

	/** Someone about to die: the one who leads yields instead, and most of those they strike down are only knocked cold. */
	private static boolean spared(LivingEntity entity, DamageSource source) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		if (is(entity)) {
			if (Solmeri.standing(entity) != Solmeri.WARRIOR) {
				return false;
			}
			entity.setHealth(entity.getMaxHealth() * YIELDS);
			yields((PathfinderMob)entity);
			return true;
		}
		if (!is(source.getEntity()) || entity instanceof ServerPlayer || Downed.isDowned(entity) || !Downed.downable(entity) || entity.getRandom().nextInt(KILLED_ONE_IN) == 0) {
			return false;
		}
		entity.setHealth(1.0F);
		return Downed.knockOut(level, entity, Knockout.npcTicks(entity.getRandom()), true, "message.jaymospowers.downed.knocked_out");
	}

	/** The one who leads is beaten: whoever hurt them last has won. */
	private static void yields(PathfinderMob mob) {
		if (Solmeri.standing(mob) != Solmeri.WARRIOR || SolmereThrone.busy(mob)) {
			return;
		}
		Blow blow = BLOWS.remove(mob);
		ServerPlayer by = blow != null && mob.level().getPlayerByUUID(blow.player()) instanceof ServerPlayer p ? p : null;
		mob.setTarget(null);
		mob.setLastHurtByMob(null);
		ZFighterStrings.release(mob);
		ask("beaten", null, new Class<?>[] {PathfinderMob.class, ServerPlayer.class}, mob, by);
	}

	// ---- talk -----------------------------------------------------------------------------------------------------------------

	/** {@code npc}'s talk screen for {@code player}, if it is in this. */
	static boolean talk(ServerPlayer player, PathfinderMob npc) {
		if (defector(npc)) {
			Friend f = friend;
			if (!f.player.equals(player.getUUID())) {
				ZFighterNpcs.ask(player, npc, words(npc, "warn.other", 2), List.of());
			} else {
				ZFighterNpcs.ask(player, npc, words(npc, f.until == -1L ? "warn.stays" : "warn", f.until == -1L ? 2 : 3, f.kingdom), f.until == -1L ? List.of()
					: List.of(Option.of("talk.jaymospowers.solmeri.ask.stay_and_fight", true, () -> stay(player))));
			}
			return true;
		}
		if (!is(npc)) {
			return false;
		}
		String at = ask("talks", "", new Class<?>[] {ServerPlayer.class, PathfinderMob.class}, player, npc) instanceof String s ? s : "";
		switch (at) {
			case "demand" -> ZFighterNpcs.ask(player, npc, words(npc, "demand", 3), List.of(
				Option.of("talk.jaymospowers.solmeri.ask.kneel", true, () -> answer(player, true)),
				Option.of("talk.jaymospowers.solmeri.ask.never", true, () -> answer(player, false))));
			case "mine" -> {
				// (they are the player's own: whoever holds the throne on Solmere)
				CompoundTag realm = ask("realm", null, new Class<?>[] {PathfinderMob.class}, npc) instanceof CompoundTag t ? t : new CompoundTag();
				ZFighterNpcs.ask(player, npc, words(npc, "mine", 2), realm.isEmpty() ? List.of() : options(player, npc, realm));
			}
			case "" -> ZFighterNpcs.ask(player, npc, words(npc, "talk", 3), List.of());
			default -> ZFighterNpcs.ask(player, npc, words(npc, "talk." + at, 3), List.of());
		}
		return true;
	}

	private static void answer(ServerPlayer player, boolean kneels) {
		ask("answer", null, new Class<?>[] {ServerPlayer.class, boolean.class}, player, kneels);
	}

	private static void stay(ServerPlayer player) {
		Friend f = friend;
		if (f != null && f.player.equals(player.getUUID()) && f.until != -1L) {
			f.until = -1L;
			player.setAttached(STAYS, f.kingdom);
			Solmeri.say(f.mob, words(f.mob, "warn.will", 2));
		}
	}

	/** What the holder of the throne may say of {@code realm}. */
	private static List<Option> options(ServerPlayer player, PathfinderMob npc, CompoundTag realm) {
		int id = realm.getIntOr("id", -1);
		boolean kept = realm.getBooleanOr("kept", false);
		String name = realm.getStringOr("name", "");
		List<Option> out = new ArrayList<>();
		if (!kept) {
			out.add(Option.of("talk.jaymospowers.solmeri.ask.keep", true, () -> decide(player, npc, id, name, true), name));
		}
		out.add(Option.of("talk.jaymospowers.solmeri.ask.free", true, () -> decide(player, npc, id, name, false), name));
		return out;
	}

	private static void decide(ServerPlayer player, PathfinderMob npc, int id, String name, boolean keep) {
		if (SolmereThrone.holds(player) && ask("decide", false, new Class<?>[] {ServerPlayer.class, int.class, boolean.class}, player, id, keep) instanceof Boolean b && b) {
			ZFighterNpcs.ask(player, npc, words(npc, keep ? "kept" : "freed", 2, name), List.of(Option.of("talk.jaymospowers.zfighter.back", true, () -> SolmereTalk.talk(player, npc))));
		}
	}

	/** Every kingdom the Solmeri hold: {@code id}, {@code name}, whether its {@code kept} by the throne's holder. */
	private static List<CompoundTag> realms(ServerPlayer player) {
		List<CompoundTag> out = new ArrayList<>();
		if (ask("realms", List.of(), new Class<?>[] {MinecraftServer.class}, player.level().getServer()) instanceof List<?> all) {
			for (Object o : all) {
				if (o instanceof CompoundTag t) {
					out.add(t);
				}
			}
		}
		return out;
	}

	/** The ruler on Solmere asks the holder of the throne about the first kingdom not decided yet; false when there is none. */
	static boolean asksOf(ServerPlayer player, PathfinderMob ruler) {
		for (CompoundTag realm : realms(player)) {
			if (!realm.getBooleanOr("kept", false)) {
				ZFighterNpcs.ask(player, ruler, words(ruler, "asks", 2, realm.getStringOr("name", "")), options(player, ruler, realm));
				return true;
			}
		}
		return false;
	}

	/** What the holder may ask the ruler of the kingdoms they kept: to let one go, or for what they paid. */
	static void keptOptions(ServerPlayer player, PathfinderMob ruler, List<Option> options) {
		List<CompoundTag> kept = realms(player);
		if (kept.isEmpty()) {
			return;
		}
		options.add(Option.of("talk.jaymospowers.solmeri.ask.tribute", true, () -> {
			int got = ask("collect", 0, new Class<?>[] {ServerPlayer.class}, player) instanceof Integer n ? n : 0;
			ZFighterNpcs.ask(player, ruler, words(ruler, got > 0 ? "tribute" : "no_tribute", 2),
				List.of(Option.of("talk.jaymospowers.zfighter.back", true, () -> SolmereTalk.talk(player, ruler))));
		}));
		for (CompoundTag realm : kept) {
			options.addAll(options(player, ruler, realm));
		}
	}

	// ---- every second ---------------------------------------------------------------------------------------------------------

	/** The one who warns: not asked, they go; asked, they are wherever that player is until it is over. */
	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 20 != 9) {
			return;
		}
		Friend f = friend;
		if (f != null) {
			ServerPlayer player = server.getPlayerList().getPlayer(f.player);
			boolean gone = f.mob.isRemoved() || !f.mob.isAlive();
			if (!f.mob.isAlive() && player != null) {
				player.removeAttached(STAYS);
			}
			if (gone || player == null || player.level() != f.mob.level() || f.mob.distanceTo(player) > LOST) {
				friend = null;
				if (!gone) {
					f.mob.discard();
				}
			} else if (f.until > 0L && f.mob.level().getGameTime() > f.until || f.until == -1L && !player.hasAttached(STAYS)) {
				friend = null;
				SolmereThrone.go(f.mob, f.mob.level().getGameTime());
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			String kingdom = player.getAttached(STAYS);
			if (kingdom == null || !player.isAlive() || player.isSpectator()) {
				continue;
			}
			if (!(ask("coming", false, new Class<?>[] {MinecraftServer.class, String.class}, server, kingdom) instanceof Boolean b && b)) {
				// (it is over, one way or the other)
				player.removeAttached(STAYS);
			} else if (friend == null) {
				PathfinderMob mob = SolmereThrone.come(player, Solmeri.WARRIOR);
				if (mob != null) {
					friend = new Friend(mob, player.getUUID(), kingdom, -1L);
				}
			}
		}
	}
}
