package com.jaymoskingdoms.night.vampires;

import com.jaymoskingdoms.CastleCourts;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Introductions;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Menus;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.Speech;
import com.mojang.serialization.Codec;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Vampires come out at noon (Andy's pick, 2026-12-30): under the black Jaymo's Powers' Reef King shuts over our sky (its
 * {@code BlackShell}) there's no sun to keep them in, and they go about by day as they do by night ({@link Vampires#about}). The haunted
 * castle's court ({@link CastleCourts}) hunts at all hours, and has an offer for one of the living who comes to its gate: it likes the
 * dark, not whose it is. For three hearts' worth of blood, gone from them till the sky opens, three of the court come out of the mist
 * whenever he's down to fight, and nobody of theirs hunts whoever paid. When the sky breaks open in daylight, any still out in it burn;
 * and where a hole's been rung in it ({@code ShellHoles}) they burn too.
 */
public final class ShutSky {
	// ---- tuning ----
	/** From this much of the sky shut it's night for them. */
	private static final float SHUT = 0.9F;
	/** What they take (health), and how many of them come, from how far off (blocks). */
	static final double BLOOD = 6.0;
	private static final int COME = 3;
	private static final double FROM = 9.0;
	/** He's near enough to fight (blocks); how long after he's gone they go too (ticks). */
	private static final double NEAR = 64.0;
	private static final int STAY = 100;
	/** Their blow, how often (ticks) and from how near. */
	private static final float CLAW = 7.0F;
	private static final int CLAWS = 24;
	private static final double REACH = 3.2;
	/** Refused, or gone unanswered, they ask again after this long (ticks); and asked, somebody's left alone this long. */
	private static final long ASKS_AGAIN = 6000L, HEARD_OUT = 400L;
	/** Caught out in the sun as it comes back: how long they burn (seconds). */
	private static final float BURNS = 8.0F;
	private static final String TAG = "jaymoskingdoms_court_pact";

	/** On a player: they've paid the court, for as long as the sky's shut. */
	static final AttachmentType<Boolean> PAID = AttachmentRegistry.create(JaymosKingdoms.id("court_pact"), b -> b.persistent(Codec.BOOL).copyOnDeath());

	private static final Map<UUID, Long> ASKED = new HashMap<>();
	/** Who has come for whom, and when they were last wanted. */
	private static final Map<UUID, List<PathfinderMob>> HERE = new HashMap<>();
	private static final Map<UUID, Long> WANTED = new HashMap<>();

	/** Jaymo's Powers', looked up once (each null without it). */
	private static final class Shell {
		static final @Nullable MethodHandle OVER = find("BlackShell", "over", MethodType.methodType(float.class, MinecraftServer.class));
		static final @Nullable MethodHandle HOLE = find("ShellHoles", "over", MethodType.methodType(boolean.class, ServerLevel.class, Vec3.class));
		static final @Nullable MethodHandle KING = find("ReefKing", "nearest", MethodType.methodType(LivingEntity.class, ServerLevel.class, Vec3.class, double.class));

		private static @Nullable MethodHandle find(String cls, String name, MethodType type) {
			try {
				return MethodHandles.publicLookup().findStatic(Class.forName("com.jaymospowers.power.web." + cls), name, type);
			} catch (ReflectiveOperationException | LinkageError e) {
				return null;
			}
		}
	}

	private ShutSky() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(ShutSky::tick);
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && HERE.values().stream().noneMatch(all -> all.contains(entity))) {
				// (left behind when the server stopped)
				entity.discard();
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ASKED.clear();
			HERE.clear();
			WANTED.clear();
		});
	}

	/** Whether all that's asked of Powers here is there to be asked. */
	public static boolean linked() {
		return Shell.OVER != null && Shell.HOLE != null && Shell.KING != null;
	}

	/** How much of the Overworld's sky is shut (0 to 1); none without Powers. */
	public static float over(@Nullable MinecraftServer server) {
		if (server == null || Shell.OVER == null) {
			return 0.0F;
		}
		try {
			return (float) Shell.OVER.invokeExact(server);
		} catch (Throwable e) {
			return 0.0F;
		}
	}

	/** Whether there's no more sun out there than at midnight. */
	public static boolean shut(@Nullable MinecraftServer server) {
		return over(server) >= SHUT;
	}

	private static boolean holed(ServerLevel level, Vec3 at) {
		if (Shell.HOLE == null) {
			return false;
		}
		try {
			return (boolean) Shell.HOLE.invokeExact(level, at);
		} catch (Throwable e) {
			return false;
		}
	}

	/** Whether there's no sun to be had at {@code at} on {@code level}, for the black over it. */
	static boolean sunless(ServerLevel level, Vec3 at) {
		return level.dimension() == Level.OVERWORLD && shut(level.getServer()) && !holed(level, at);
	}

	private static @Nullable LivingEntity king(ServerLevel level, Vec3 at) {
		if (Shell.KING == null) {
			return null;
		}
		try {
			return (LivingEntity) Shell.KING.invokeExact(level, at, NEAR);
		} catch (Throwable e) {
			return null;
		}
	}

	// ---- the sun -------------------------------------------------------------------------------------------------------

	private static boolean inTheOpen(ServerLevel level, Entity e) {
		return level.canSeeSky(BlockPos.containing(e.getX(), e.getEyeY(), e.getZ())) && !e.isInWaterOrRain();
	}

	/** (From Powers' {@code BlackShell}, as it breaks.) The day comes in all at once: whoever of them is out in it burns, and what was paid is given back. */
	public static void broke(ServerLevel level) {
		if (!Vampires.night(level.getOverworldClockTime())) {
			for (PathfinderMob mob : Vampires.abroad()) {
				if (mob.level() == level && mob.isAlive() && !mob.isRemoved() && inTheOpen(level, mob)) {
					mob.igniteForSeconds(BURNS);
					level.playSound(null, mob.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 1.0F, 0.6F);
				}
			}
		}
		for (List<PathfinderMob> all : HERE.values()) {
			all.forEach(mob -> gone(level, mob));
		}
		HERE.clear();
		WANTED.clear();
		ASKED.clear();
		for (ServerPlayer player : level.getServer().getPlayerList().getPlayers()) {
			release(player);
		}
	}

	/** {@code mob}, one of them, is under a hole somebody has rung in the black: it's day there. True if it was burnt. */
	static boolean burnt(ServerLevel level, PathfinderMob mob) {
		if (mob.tickCount % 20 >= 5 || !holed(level, mob.position()) || !inTheOpen(level, mob)) {
			return false;
		}
		mob.igniteForSeconds(2.0F);
		return true;
	}

	// ---- the offer -----------------------------------------------------------------------------------------------------

	public static boolean paid(Entity e) {
		return e instanceof ServerPlayer player && player.getAttachedOrElse(PAID, false);
	}

	/** Whether the court leaves {@code player} be: they've paid, or they're still being asked. */
	public static boolean spared(ServerPlayer player) {
		return shut(player.level().getServer()) && (paid(player) || player.level().getGameTime() - ASKED.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < HEARD_OUT);
	}

	/** {@code player} is on the haunted castle's land: with the sky shut, whoever of the court is by makes them the offer. True if it's been made. */
	public static boolean offers(ServerLevel level, Faction f, ServerPlayer player, long now) {
		if (!shut(level.getServer()) || paid(player) || !Vampires.mortal(player) || Menus.asking(player)
			|| now - ASKED.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < ASKS_AGAIN) {
			return false;
		}
		PathfinderMob by = CastleCourts.nearest(level, f, player, Menus.REACH - 1.0);
		if (by == null || !by.hasLineOfSight(player)) {
			return false;
		}
		ASKED.put(player.getUUID(), now);
		by.getNavigation().stop();
		by.getLookControl().setLookAt(player, 30.0F, 30.0F);
		Menus.ask(player, by, Introductions.called(player, by), line("offer"), List.of(line("offer.more"), line("offer.price")), List.of(
			Menus.Choice.of(line("drink"), p -> pays(p, by)),
			Menus.Choice.of(line("no"), p -> Speech.sayTo(p.level(), by, p, line("refused"), Speech.YELLOW))));
		return true;
	}

	private static Component line(String key) {
		return Component.translatable("talk.jaymoskingdoms.court.pact." + key);
	}

	public static void pays(ServerPlayer player, LivingEntity by) {
		ServerLevel level = player.level();
		if (paid(player) || !shut(level.getServer())) {
			return;
		}
		player.setAttached(PAID, true);
		bleed(player);
		level.sendParticles(PowersCompat.blood(0x8A0F14, 1.0F), player.getX(), player.getEyeY() - 0.25, player.getZ(), 10, 0.15, 0.15, 0.15, 0.0);
		level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_DRINK.value(), SoundSource.PLAYERS, 1.0F, 0.55F);
		by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Speech.sayTo(level, by, player, line("sworn"), Speech.GOLD);
	}

	/** What they've given up shows for as long as it's owed (a death or a new day in the world doesn't give it back). */
	private static void bleed(ServerPlayer player) {
		AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
		if (health != null && !health.hasModifier(JaymosKingdoms.id("court_pact"))) {
			health.addPermanentModifier(new AttributeModifier(JaymosKingdoms.id("court_pact"), -BLOOD, AttributeModifier.Operation.ADD_VALUE));
			player.setHealth(Math.min(player.getHealth(), player.getMaxHealth()));
		}
	}

	private static void release(ServerPlayer player) {
		player.removeAttached(PAID);
		AttributeInstance health = player.getAttribute(Attributes.MAX_HEALTH);
		if (health != null) {
			health.removeModifier(JaymosKingdoms.id("court_pact"));
		}
	}

	// ---- what they give for it -----------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		ServerLevel level = server.overworld();
		long now = level.getGameTime();
		if (now % 20 == 0) {
			boolean here = over(server) > 0.0F;
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (!paid(player)) {
					continue;
				}
				if (!here) {
					// (the sky opened while they were away)
					release(player);
				} else {
					bleed(player);
					if (player.level() == level && player.isAlive()) {
						comes(level, player, now);
					}
				}
			}
		}
		if (HERE.isEmpty()) {
			return;
		}
		for (Map.Entry<UUID, List<PathfinderMob>> e : new ArrayList<>(HERE.entrySet())) {
			if (now - WANTED.getOrDefault(e.getKey(), 0L) > STAY) {
				e.getValue().forEach(mob -> gone(level, mob));
				HERE.remove(e.getKey());
				continue;
			}
			for (PathfinderMob mob : e.getValue()) {
				if (mob.isAlive() && !mob.isRemoved() && !Downed.isDowned(mob)) {
					fights(level, mob);
				}
			}
		}
	}

	/** He's near {@code player}: three of the court are too. */
	private static void comes(ServerLevel level, ServerPlayer player, long now) {
		if (king(level, player.position()) == null) {
			return;
		}
		WANTED.put(player.getUUID(), now);
		if (HERE.containsKey(player.getUUID())) {
			return;
		}
		List<PathfinderMob> all = new ArrayList<>();
		HERE.put(player.getUUID(), all);
		for (int i = 0; i < COME; i++) {
			double turn = Math.toRadians(player.getYRot() + 90.0 + 90.0 * (i + 1));
			BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, BlockPos.containing(player.getX() + Math.cos(turn) * FROM, 0.0, player.getZ() + Math.sin(turn) * FROM));
			Vec3 at = Math.abs(ground.getY() - player.getY()) > 12.0 ? player.position() : Vec3.atBottomCenterOf(ground);
			PathfinderMob mob = McaCompat.spawnGuard(level, at);
			if (mob == null) {
				return;
			}
			mob.addTag(TAG);
			all.add(mob);
			Vampires.turn(level, mob, Vampires.Kind.FEEDER);
			mist(level, at);
			if (i == 0) {
				Speech.sayTo(level, mob, player, line("comes"), Speech.GOLD);
			}
		}
	}

	private static void mist(ServerLevel level, Vec3 at) {
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 1.0, at.z, 24, 0.4, 0.8, 0.4, 0.03);
		level.sendParticles(ParticleTypes.SMOKE, at.x, at.y + 1.0, at.z, 16, 0.3, 0.8, 0.3, 0.02);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.VEX_AMBIENT, SoundSource.NEUTRAL, 1.0F, 0.5F);
	}

	private static void gone(ServerLevel level, PathfinderMob mob) {
		if (!mob.isRemoved()) {
			mist(level, mob.position());
			mob.discard();
		}
	}

	/** Whether {@code mob} is one of those who've come for somebody's blood: they hunt nobody meanwhile. */
	static boolean sworn(Entity mob) {
		return mob.entityTags().contains(TAG);
	}

	private static void fights(ServerLevel level, PathfinderMob mob) {
		if (mob.tickCount % 4 != 0) {
			return;
		}
		LivingEntity king = king(level, mob.position());
		if (king == null) {
			return;
		}
		mob.setTarget(king);
		mob.getLookControl().setLookAt(king, 30.0F, 30.0F);
		if (mob.distanceTo(king) > REACH + king.getBbWidth() * 0.5) {
			if (mob.tickCount % 12 == 0) {
				mob.getNavigation().moveTo(king, 1.5);
			}
		} else if (mob.tickCount % CLAWS == 0) {
			mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			king.hurtServer(level, level.damageSources().mobAttack(mob), CLAW);
			mob.heal(2.0F);
		}
	}
}
