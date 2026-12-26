package com.jaymospowers.power.zfighter.wroth;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.power.zfighter.PatrolLaw;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.farwatch.FarwatchHunting;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Who comes after a Vile soul of the {@link Wroth} (Andy's pick: "it grows with you"): nobody knows them at first; then the
 * realms put a price on them; then heroes come looking, and the Patrol; and once they've destroyed a world, the Farwatch, by
 * name. Nobody comes for them in the Wroth, where they're nothing out of the ordinary.
 */
public final class WrothHunted {
	// ---- tuning ----
	/** What's held against them for somebody killed, for the urge had its way, for the other one of them killed, and for a world kept or destroyed. */
	static final float KILLED = 1.0F, FED = 2.0F, TWIN = 4.0F, KEPT = 12.0F, BROKEN = 30.0F;
	/** From how much of it there's a price on them, and heroes. */
	static final float PRICE = 8.0F, HEROES = 24.0F;
	private static final long DAY = 24000L;
	/** How long between one coming and the next (least, and spread). */
	private static final long LEAST = 2 * DAY, SPREAD = 2 * DAY;
	/** What a realm adds to their price each time (emeralds), and more for each this much held against them. */
	private static final int EMERALDS = 60, MORE = 10;
	/** How long the Patrol's officer stays. */
	private static final int STAYS = 9600;
	/** Heroes: how many, how tough, from how far, how long they keep at it (ticks), and past where they've lost them (blocks). */
	private static final int MANY = 2, KEEP_AT_IT = 6000;
	private static final double HEALTH = 70.0, FROM_LEAST = 18.0, FROM_MOST = 30.0, LOST = 90.0;
	private static final float BLOW = 6.5F;
	private static final String[] GIFTS = {"wind", "cryo", "resonance", "fire", "gravity"};
	private static final int LINES = 3, COLOR = 0xFFF0E0B0;

	/** Who knows of them. */
	enum Known {
		NOBODY, REALMS, HEROES, FARWATCH
	}

	/** What's held against one, and when somebody next comes (the Overworld's time). */
	record Name(float held, long next) {
		static final Name NONE = new Name(0.0F, 0L);
		static final Codec<Name> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.optionalFieldOf("held", 0.0F).forGetter(Name::held),
			Codec.LONG.optionalFieldOf("next", 0L).forGetter(Name::next)).apply(i, Name::new));
	}

	/** On a Vile soul of the Wroth. */
	public static final AttachmentType<Name> NAME = AttachmentRegistry.create(JaymosPowers.id("wroth_name"), b -> b.persistent(Name.CODEC).copyOnDeath());

	private record Hunt(PathfinderMob mob, UUID player, int until) {
	}

	private static final List<Hunt> HUNTS = new ArrayList<>();

	private WrothHunted() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (source.getEntity() instanceof ServerPlayer player && player != entity && WrothUrge.person(entity) && !entity.entityTags().contains(WrothWorlds.TAG)) {
				// (those who came to fight them aren't held against them)
				held(player, KILLED);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> HUNTS.clear());
	}

	static boolean about(Entity e) {
		return HUNTS.stream().anyMatch(h -> h.mob() == e);
	}

	/** Something more is held against {@code player}, if they're one of the Wroth's and it's anywhere but there. */
	static void held(ServerPlayer player, float much) {
		if (!player.hasAttached(WrothUrge.URGE) || player.level().dimension() == Wroth.LEVEL) {
			return;
		}
		Name was = player.getAttachedOrElse(NAME, Name.NONE);
		Known before = known(was.held(), 0), now = known(was.held() + much, 0);
		// (once word's out it doesn't take them long, the first time)
		player.setAttached(NAME, new Name(was.held() + much, now != before ? time(player) + DAY / 2 : was.next()));
	}

	/** (A world's destroyed: it's held against them wherever they are.) */
	static void broke(ServerPlayer player) {
		Name was = player.getAttachedOrElse(NAME, Name.NONE);
		player.setAttached(NAME, new Name(was.held() + BROKEN, time(player) + DAY / 2));
		FarwatchHunting.no(player);
	}

	private static long time(ServerPlayer player) {
		return player.level().getServer().overworld().getGameTime();
	}

	static Known known(float held, int broken) {
		return broken > 0 ? Known.FARWATCH : held >= HEROES ? Known.HEROES : held >= PRICE ? Known.REALMS : Known.NOBODY;
	}

	static Known known(ServerPlayer player) {
		return !player.hasAttached(WrothUrge.URGE) ? Known.NOBODY : known(player.getAttachedOrElse(NAME, Name.NONE).held(), WrothWorlds.broken(player));
	}

	/** Whether the Farwatch want nothing to do with {@code player} but to stop them. */
	public static boolean shunned(ServerPlayer player) {
		return known(player).ordinal() >= Known.HEROES.ordinal();
	}

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 5 == 0) {
			for (Hunt hunt : List.copyOf(HUNTS)) {
				if (hunts(server, hunt, now)) {
					HUNTS.remove(hunt);
					hunt.mob().discard();
				}
			}
		}
		if (now % 100 != 0) {
			return;
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Known known = known(player);
			if (known == Known.NOBODY || !player.isAlive() || player.isCreative() || player.isSpectator() || WrothWorlds.busy(player)
				|| HUNTS.stream().anyMatch(h -> h.player().equals(player.getUUID()))) {
				continue;
			}
			if (known == Known.FARWATCH) {
				FarwatchHunting.no(player);
			}
			Name name = player.getAttachedOrElse(NAME, Name.NONE);
			if (time(player) >= name.next() && comes(player, known)) {
				player.setAttached(NAME, new Name(name.held(), time(player) + LEAST + (long) (player.getRandom().nextDouble() * SPREAD)));
			}
		}
	}

	/** Somebody comes for {@code player}, {@code known} as they are. False if nobody can get at them just now. */
	static boolean comes(ServerPlayer player, Known known) {
		ServerLevel level = player.level();
		if (level.dimension() == Wroth.LEVEL || level.dimension() == SpaceFlight.DEEP_SPACE) {
			return false;
		}
		int roll = player.getRandom().nextInt(4);
		if (known == Known.FARWATCH && roll < 2 && FarwatchHunting.after(player)) {
			return true;
		}
		if (level.dimension() != Level.OVERWORLD) {
			return false;
		}
		if (known == Known.REALMS) {
			return price(player);
		}
		if (roll % 2 == 0) {
			// (the price goes on growing all the while)
			price(player);
			return heroes(player);
		}
		return PatrolLaw.after(player, STAYS) || heroes(player);
	}

	/** The nearest realm puts more on their head: its hunters are Kingdoms' own ({@code Manhunters}). */
	private static boolean price(ServerPlayer player) {
		int emeralds = EMERALDS + (int) (player.getAttachedOrElse(NAME, Name.NONE).held() / 4.0F) * MORE;
		return KingdomsCompat.call("WrothSoul", "price", new Class<?>[] {ServerPlayer.class, int.class}, false, player, emeralds) instanceof Boolean put && put;
	}

	private static boolean heroes(ServerPlayer player) {
		ServerLevel level = player.level();
		int now = level.getServer().getTickCount();
		boolean came = false;
		for (int i = 0; i < MANY; i++) {
			PathfinderMob mob = WrothWorlds.defender(level, SpaceFlight.HOME, WrothWorlds.around(level, player.position(), FROM_LEAST, FROM_MOST),
				player.getRandom().nextBoolean(), "", new CompoundTag());
			if (mob == null) {
				continue;
			}
			WrothWorlds.champion(mob, GIFTS[player.getRandom().nextInt(GIFTS.length)], HEALTH);
			HUNTS.add(new Hunt(mob, player.getUUID(), now + KEEP_AT_IT));
			if (!came) {
				say(mob, "comes");
			}
			came = true;
		}
		if (came) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 16.0F, 1.1F);
		}
		return came;
	}

	private static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.wroth.hero." + what + "." + mob.getRandom().nextInt(LINES)), COLOR, 48.0);
	}

	/** A moment of it; true once this one's done. */
	private static boolean hunts(MinecraftServer server, Hunt hunt, int now) {
		PathfinderMob mob = hunt.mob();
		ServerPlayer player = server.getPlayerList().getPlayer(hunt.player());
		if (mob.isRemoved() || !mob.isAlive()) {
			// (the dead lie where they are)
			return mob.isRemoved();
		}
		boolean won = player == null || !player.isAlive();
		if (won || now > hunt.until() || player.level() != mob.level() || mob.distanceTo(player) > LOST) {
			if (won) {
				say(mob, "won");
			}
			Vec3 at = mob.position();
			((ServerLevel) mob.level()).sendParticles(ParticleTypes.CLOUD, at.x, at.y + 1.0, at.z, 16, 0.4, 0.8, 0.4, 0.02);
			return true;
		}
		ZFighterPatrol.brawl((ServerLevel) mob.level(), mob, player, BLOW, 3);
		return false;
	}
}
