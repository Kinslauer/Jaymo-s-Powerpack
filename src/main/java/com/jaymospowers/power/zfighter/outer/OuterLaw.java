package com.jaymospowers.power.zfighter.outer;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.KingdomsMoney;
import com.jaymospowers.power.zfighter.PatrolLaw;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

/**
 * The one law of deep space (Andy's pick: "Our warrants and patrolmen stay. A crime in space only counts if somebody saw it and lived, and
 * rescues earn you some leave").
 * <ul>
 * <li>Killing or striking one of the ten peoples or a patrolman, or breaking up a town, out among the stars, is a {@link Crime}. It
 * comes to nothing unless somebody was there to see it ({@link #SEES} blocks, in plain sight) and is still alive {@link #TELLS} ticks on,
 * when word gets out.</li>
 * <li>What's known of somebody is their {@link Name}: heat, and a fine. Heat fades with time ({@link #FADES}) and takes the fine down with it. Past
 * {@link #WANTED} the Patrol writes one of its own warrants ({@link PatrolLaw}), and everything a warrant already does follows.</li>
 * <li>Each time they've come when somebody called ({@link OuterTroubles#RESCUES}) buys leave for one crime: it counts for half.</li>
 * <li>A fine can be paid to any patrolman, or to the speaker of any town, and that's the end of it.</li>
 * </ul>
 * At home nothing's changed: the realms' own law is there.
 */
public final class OuterLaw {
	// ---- tuning ----
	/** How near somebody has to be to have seen it (blocks), and how long they have to live to tell it (ticks). */
	private static final double SEES = 40.0;
	static final int TELLS = 1200;
	/** The heat at which there's a warrant, the most there is, and how long one point takes to fade (ticks). */
	public static final double WANTED = 3.0, MOST = 9.0;
	static final long FADES = 12000L;
	/** How many blocks of a town broken make one crime; how long before the same blow counts again (ticks). */
	private static final int BREAKS = 6;
	private static final long AGAIN = 400L;
	private static final String KEY = "talk.jaymospowers.law.", SAYS = "message.jaymospowers.law.";

	/** What can be done wrong: how hot it makes it, and what it costs (emeralds' worth). */
	public enum Crime {
		WRECKING(0.75, 8), ASSAULT(1.0, 10), MURDER(2.5, 45), PATROLMAN(3.5, 60);

		final double heat;
		final int fine;

		Crime(double heat, int fine) {
			this.heat = heat;
			this.fine = fine;
		}

		public String key() {
			return this.name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	/** What the law knows of somebody: how hot as of when, the fine as it stood then, how many rescues have been spent on leave, and whether a warrant came of it. */
	public record Name(double heat, double fine, long at, int spent, boolean written) {
		static final Codec<Name> CODEC = RecordCodecBuilder.create(i -> i.group(Codec.DOUBLE.fieldOf("heat").forGetter(Name::heat), Codec.DOUBLE.fieldOf("fine").forGetter(Name::fine),
			Codec.LONG.fieldOf("at").forGetter(Name::at), Codec.INT.optionalFieldOf("spent", 0).forGetter(Name::spent), Codec.BOOL.optionalFieldOf("written", false).forGetter(Name::written)).apply(i, Name::new));
		static final StreamCodec<ByteBuf, Name> STREAM = StreamCodec.composite(ByteBufCodecs.DOUBLE, Name::heat, ByteBufCodecs.DOUBLE, Name::fine, ByteBufCodecs.VAR_LONG, Name::at,
			ByteBufCodecs.VAR_INT, Name::spent, ByteBufCodecs.BOOL, Name::written, Name::new);
		static final Name CLEAN = new Name(0.0, 0.0, 0L, 0, false);

		/** As it is at {@code now}, with what has faded gone. */
		Name fade(long now) {
			double left = Math.max(0.0, this.heat - Math.max(0L, now - this.at) / (double) FADES);
			return new Name(left, this.heat <= 0.0 ? 0.0 : this.fine * left / this.heat, now, this.spent, this.written);
		}
	}

	/** Synced to its own player, for the star map. */
	public static final AttachmentType<Name> NAME = AttachmentRegistry.create(JaymosPowers.id("space_law"),
		b -> b.persistent(Name.CODEC).copyOnDeath().syncWith(Name.STREAM, AttachmentSyncPredicate.targetOnly()));

	/** Something done that somebody saw, and hasn't told yet. */
	private static final class Seen {
		final UUID player, victim;
		final Crime crime;
		final long told;
		final Set<UUID> by;

		Seen(UUID player, UUID victim, Crime crime, long told, Set<UUID> by) {
			this.player = player;
			this.victim = victim;
			this.crime = crime;
			this.told = told;
			this.by = by;
		}
	}

	private static final List<Seen> SEEN = new ArrayList<>();
	private static final java.util.Map<UUID, Integer> BROKEN = new java.util.HashMap<>();

	private OuterLaw() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 20 == 0) {
				tick(server);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SEEN.clear();
			BROKEN.clear();
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0.0F && entity.isAlive() && source.getEntity() instanceof ServerPlayer player && protects(entity) && !resisting(player, entity)) {
				done(player, entity, Crime.ASSAULT);
			}
		});
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (!protects(entity)) {
				return;
			}
			dead(entity);
			if (source.getEntity() instanceof ServerPlayer player) {
				done(player, entity, entity instanceof OuterFolk ? Crime.MURDER : Crime.PATROLMAN);
			}
		});
		PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, entity) -> {
			if (level instanceof ServerLevel server && player instanceof ServerPlayer breaks && OuterWorld.on(level) && state.getDestroySpeed(level, pos) > 0.0F) {
				OuterTowns towns = OuterLand.of(OuterWorld.at(pos.getX()), server.getSeed()).towns();
				if (towns != null && towns.in(pos.getX(), pos.getZ()) && BROKEN.merge(player.getUUID(), 1, Integer::sum) % BREAKS == 0) {
					done(breaks, null, Crime.WRECKING);
				}
			}
		});
	}

	/** Whether {@code level} is out among the stars, where this law is. */
	static boolean out(Level level) {
		int index = OuterWorld.on(level) ? 0 : ZFighterSpace.indexOf(level.dimension());
		return OuterWorld.on(level) || level.dimension() == SpaceFlight.DEEP_SPACE || index >= 0 && index != ZFighterSpace.HOME_INDEX;
	}

	/** Whether the law looks after {@code entity}, where it is. */
	private static boolean protects(LivingEntity entity) {
		return (entity instanceof OuterFolk || entity.entityTags().contains(ZFighterPatrol.TAG)) && out(entity.level());
	}

	/** Whether {@code man} is a patrolman who has come for {@code player}: that's settled between the two of them, till he's dead. */
	private static boolean resisting(ServerPlayer player, LivingEntity man) {
		return !(man instanceof OuterFolk) && ZFighterPatrol.wanted(player);
	}

	// ---------------------------------------------------------------- who saw

	/** {@code player} has done {@code crime} (to {@code victim}): nothing comes of it unless somebody saw. How many did. */
	static int done(ServerPlayer player, @Nullable LivingEntity victim, Crime crime) {
		if (player.isCreative() || player.isSpectator()) {
			return 0;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		UUID who = victim == null ? player.getUUID() : victim.getUUID();
		for (Iterator<Seen> it = SEEN.iterator(); it.hasNext();) {
			Seen seen = it.next();
			if (seen.player.equals(player.getUUID()) && seen.victim.equals(who)) {
				if (crime == Crime.ASSAULT || crime == seen.crime && seen.told - now > TELLS - AGAIN) {
					return 0;
				}
				if (seen.crime == Crime.ASSAULT && crime != Crime.WRECKING) {
					// (killed for good: that's what'll be told, if anybody's left)
					it.remove();
				}
			}
		}
		Set<UUID> by = new HashSet<>();
		for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(SEES), e -> e.isAlive() && protects(e))) {
			if (one == victim || one.hasLineOfSight(player) || victim != null && one.hasLineOfSight(victim)) {
				by.add(one.getUUID());
			}
		}
		if (!by.isEmpty()) {
			SEEN.add(new Seen(player.getUUID(), who, crime, now + TELLS, by));
			player.sendOverlayMessage(Component.translatable(SAYS + "seen").withStyle(ChatFormatting.RED));
		} else if (crime != Crime.WRECKING) {
			player.sendOverlayMessage(Component.translatable(SAYS + "unseen").withStyle(ChatFormatting.GRAY));
		}
		return by.size();
	}

	/** {@code entity} won't be telling anybody anything. */
	private static void dead(LivingEntity entity) {
		for (Iterator<Seen> it = SEEN.iterator(); it.hasNext();) {
			Seen seen = it.next();
			if (seen.by.remove(entity.getUUID()) && seen.by.isEmpty()) {
				it.remove();
				if (entity.level().getPlayerByUUID(seen.player) instanceof ServerPlayer player) {
					player.sendOverlayMessage(Component.translatable(SAYS + "nobody").withStyle(ChatFormatting.GRAY));
				}
			}
		}
	}

	private static void tick(MinecraftServer server) {
		long now = server.overworld().getGameTime();
		for (Iterator<Seen> it = SEEN.iterator(); it.hasNext();) {
			Seen seen = it.next();
			if (now >= seen.told) {
				ServerPlayer player = server.getPlayerList().getPlayer(seen.player);
				it.remove();
				if (player != null) {
					told(player, seen.crime);
				}
			}
		}
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			Name name = player.getAttached(NAME);
			if (name != null && name.written && name.fade(now).heat < WANTED - 1.0) {
				// (it's gone cold)
				player.setAttached(NAME, new Name(name.heat, name.fine, name.at, name.spent, false));
				if (PatrolLaw.drops(player)) {
					player.sendOverlayMessage(Component.translatable(SAYS + "cold").withStyle(ChatFormatting.AQUA));
				}
			}
		}
	}

	// ---------------------------------------------------------------- what's known

	/** Word of {@code crime} has got out. */
	static void told(ServerPlayer player, Crime crime) {
		Name was = name(player);
		int rescues = player.getAttachedOrElse(OuterTroubles.RESCUES, 0);
		boolean leave = rescues > was.spent;
		double much = leave ? 0.5 : 1.0;
		Name is = new Name(Math.min(MOST, was.heat + crime.heat * much), was.fine + crime.fine * much, was.at, was.spent + (leave ? 1 : 0), was.written);
		boolean writes = is.heat >= WANTED;
		player.setAttached(NAME, writes ? new Name(is.heat, is.fine, is.at, is.spent, true) : is);
		player.sendOverlayMessage(Component.translatable(SAYS + (writes ? "warrant" : leave ? "leave" : "told"), Component.translatable(SAYS + "crime." + crime.key())).withStyle(ChatFormatting.RED));
		if (writes) {
			PatrolLaw.writes(player);
		}
	}

	/** What the law knows of {@code player}, just now. Works on both sides. */
	public static Name name(Player player) {
		Name name = player.getAttachedOrElse(NAME, Name.CLEAN);
		return name.fade(player.level().getGameTime());
	}

	/** Whether there's anything against {@code player} out here. */
	public static boolean owes(Player player) {
		return name(player).heat > 0.05;
	}

	/** Whether the law of space, and not a realm at home, wants {@code player}. */
	public static boolean wants(Player player) {
		return player.getAttachedOrElse(NAME, Name.CLEAN).written;
	}

	/** The fine, as money. */
	static long fine(Player player) {
		return KingdomsMoney.worth(Math.max(1L, Math.round(name(player).fine)));
	}

	/** What {@code player} owes for what they've done out in space, or 0. */
	public static long owed(ServerPlayer player) {
		return owes(player) || wants(player) ? fine(player) : 0L;
	}

	/** It's paid, at the Farwatch's own desk, and forgotten. */
	public static void clears(ServerPlayer player) {
		if (owes(player) || wants(player)) {
			Name was = name(player);
			player.setAttached(NAME, new Name(0.0, 0.0, was.at, was.spent, false));
		}
	}

	/** Brought in, or come quietly: the fine's taken if they have it, and it's forgotten. If they haven't, their name stays a little warm. */
	public static void served(ServerPlayer player) {
		if (!owes(player) && !wants(player)) {
			return;
		}
		Name name = name(player);
		boolean paid = KingdomsMoney.canPay(player, fine(player)) && KingdomsMoney.charge(player, fine(player));
		player.setAttached(NAME, paid ? new Name(0.0, 0.0, name.at, name.spent, false) : new Name(Math.min(name.heat, WANTED - 1.0), name.fine, name.at, name.spent, false));
		player.sendOverlayMessage(Component.translatable(SAYS + (paid ? "served" : "short")).withStyle(ChatFormatting.AQUA));
	}

	// ---------------------------------------------------------------- talking about it

	/** "How do I stand with the law?", if there's anything to say, for {@code npc}'s menu. */
	public static void option(ServerPlayer player, LivingEntity npc, List<ZFighterNpcs.Option> options, Runnable back) {
		if (owes(player) || wants(player)) {
			options.add(ZFighterNpcs.Option.of(KEY + "opt.stand", true, () -> stand(player, npc, back)));
		}
	}

	private static void stand(ServerPlayer player, LivingEntity npc, Runnable back) {
		Name name = name(player);
		long fine = fine(player);
		int leave = Math.max(0, player.getAttachedOrElse(OuterTroubles.RESCUES, 0) - name.spent);
		Component words = Component.translatable(KEY + (name.written ? "stand.wanted" : name.heat >= 1.5 ? "stand.hot" : "stand.warm"), KingdomsMoney.text(player, fine))
			.append(leave > 0 ? Component.translatable(KEY + "stand.leave", leave) : Component.empty());
		ZFighterNpcs.ask(player, npc, words, List.of(
			ZFighterNpcs.Option.of(KEY + "opt.pay", KingdomsMoney.canPay(player, fine), () -> {
				if (npc.isAlive() && KingdomsMoney.charge(player, fine)) {
					Name was = name(player);
					player.setAttached(NAME, new Name(0.0, 0.0, was.at, was.spent, false));
					if (was.written) {
						PatrolLaw.drops(player);
					}
					ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "paid"), List.of(ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
				}
			}, KingdomsMoney.text(player, fine)),
			ZFighterNpcs.Option.of("talk.jaymospowers.zfighter.back", true, back)));
	}
}
