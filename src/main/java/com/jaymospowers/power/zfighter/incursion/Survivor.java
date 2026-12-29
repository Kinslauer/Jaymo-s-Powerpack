package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * One who got out (Andy's pick: "a survivor who won't forgive you"). Break a living world with one of its champions still standing,
 * and that one may get off it. Weeks later they walk up to whoever did the most of the breaking, say who they are, and give
 * them {@link #GRACE} to answer. The people that player carried off the world, or being known by then to be just ({@link Karma}), will turn them
 * back; nothing else does. Beaten, they give it up, and what's done then is the player's own choice.
 * <p>
 * It's one meeting: once it's settled, either way, they don't come again. Whoever gets away from them, or isn't there to be
 * found, is found another day. Without Kingdoms and MCA nobody comes.
 */
public final class Survivor {
	// ---- tuning ----
	/** Whether one gets out. */
	static final float CHANCE = 0.5F;
	/** How long till they come (ticks): this, and up to this much more; and till they try again. */
	static final long LEAST = 14 * 24000L, SPREAD = 7 * 24000L, AGAIN = 3 * 24000L;
	/** How long they wait to be answered, once they've reached you, and how long they'll look for you or fight you (ticks). */
	private static final int GRACE = 700, STAYS = 6000;
	private static final double HEALTH = 300.0, FROM_LEAST = 16.0, FROM_MOST = 26.0, SPEAKS = 7.0, LOST = 80.0;
	private static final float BLOW = 7.0F, YIELDS = 0.25F;
	private static final int EVERY = 5, LOOKS = 100, GOES = 80, LINES = 3, COLOR = 0xFFE8D0D0;

	/** On them. */
	static final String TAG = "jaymospowers_falling_survivor";
	private static final String K = "talk.jaymospowers.survivor.";

	/** Somebody who got out: whom they'll come for and when (the Overworld's time), their name, look and gift, and how many people that player carried off their world. */
	record Grudge(UUID player, long due, String name, CompoundTag look, boolean female, String gift, int carried) {
		static final Codec<Grudge> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.STRING_CODEC.fieldOf("player").forGetter(Grudge::player),
			Codec.LONG.fieldOf("due").forGetter(Grudge::due),
			Codec.STRING.fieldOf("name").forGetter(Grudge::name),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Grudge::look),
			Codec.BOOL.optionalFieldOf("female", false).forGetter(Grudge::female),
			Codec.STRING.optionalFieldOf("gift", "").forGetter(Grudge::gift),
			Codec.INT.optionalFieldOf("carried", 0).forGetter(Grudge::carried)).apply(i, Grudge::new));

		Grudge due(long due) {
			return new Grudge(this.player, due, this.name, this.look, this.female, this.gift, this.carried);
		}
	}

	/** On the Overworld: everybody who got out and hasn't settled it. */
	static final AttachmentType<List<Grudge>> GRUDGES = AttachmentRegistry.create(JaymosPowers.id("incursion_survivors"), b -> b.persistent(Grudge.CODEC.listOf()));

	/** One who has come. */
	private static final class Meeting {
		final Grudge grudge;
		final PathfinderMob mob;
		int age, waited = -1, going = -1;
		boolean fights;

		Meeting(Grudge grudge, PathfinderMob mob) {
			this.grudge = grudge;
			this.mob = mob;
		}
	}

	private static final Map<UUID, Meeting> MEETINGS = new HashMap<>();
	/** Left over from before a restart. */
	private static final List<Entity> STALE = new ArrayList<>();

	private Survivor() {
	}

	static void init() {
		// (killing them while they're trying to kill you is no innocent's death; once they've stopped, it is)
		Karma.GUILTY.add(entity -> of(entity) instanceof Meeting meeting && meeting.fights);
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer && of(entity) instanceof Meeting meeting && meeting.going < 0) {
				draws(meeting);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && of(entity) == null) {
				STALE.add(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			MEETINGS.clear();
			STALE.clear();
		});
	}

	private static @Nullable Meeting of(Entity entity) {
		for (Meeting meeting : MEETINGS.values()) {
			if (meeting.mob == entity) {
				return meeting;
			}
		}
		return null;
	}

	static List<Grudge> all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(GRUDGES, List.of());
	}

	private static void set(MinecraftServer server, List<Grudge> grudges) {
		server.overworld().setAttached(GRUDGES, grudges.isEmpty() ? null : List.copyOf(grudges));
	}

	// ---------------------------------------------------------------- getting out

	/** {@code state}'s world is being broken: perhaps one gets out. */
	static void broken(MinecraftServer server, Incursion.State state) {
		if (server.overworld().getRandom().nextFloat() < CHANCE) {
			out(server, state, server.overworld().getRandom());
		}
	}

	/** One of the champions still standing on {@code state}'s world gets out of it. False if there are none, or nobody broke it. */
	static boolean out(MinecraftServer server, Incursion.State state, RandomSource random) {
		Falls.Fall fall = Falls.on(server, state.target());
		if (fall == null || state.what() != Incursion.Kind.LIVING) {
			return false;
		}
		UUID who = null;
		float most = 0.0F;
		for (Map.Entry<UUID, Float> one : Aftermath.breaking(server, state.target()).entrySet()) {
			if (one.getValue() > most) {
				who = one.getKey();
				most = one.getValue();
			}
		}
		int index = Parley.spare(fall);
		if (who == null || index < 0) {
			return false;
		}
		Parley.Other other = index < fall.talks().doubles().size() ? fall.talks().doubles().get(index) : null;
		CompoundTag look = other == null ? new CompoundTag() : other.look();
		List<Grudge> next = new ArrayList<>(all(server));
		next.add(new Grudge(who, server.overworld().getGameTime() + LEAST + (long) (random.nextDouble() * SPREAD),
			other == null ? Landing.called(fall, index).getString() : other.name(), look, other == null ? random.nextBoolean() : look.getBooleanOr("female", false),
			Landing.gift(fall, index), Math.round(fall.ferried().getOrDefault(who, 0.0F))));
		set(server, next);
		return true;
	}

	// ---------------------------------------------------------------- finding you

	static void tick(MinecraftServer server) {
		List.copyOf(STALE).forEach(Entity::discard);
		STALE.clear();
		int now = server.getTickCount();
		if (now % EVERY != 0) {
			return;
		}
		for (Map.Entry<UUID, Meeting> one : List.copyOf(MEETINGS.entrySet())) {
			if (step(server, one.getValue())) {
				MEETINGS.remove(one.getKey());
			}
		}
		if (now % LOOKS != 0) {
			return;
		}
		long time = server.overworld().getGameTime();
		for (Grudge grudge : all(server)) {
			ServerPlayer player = server.getPlayerList().getPlayer(grudge.player());
			if (time >= grudge.due() && player != null && !MEETINGS.containsKey(grudge.player())) {
				comes(player, grudge);
			}
		}
	}

	/** They walk up out of the distance. False if {@code player} can't be come at just now. */
	static boolean comes(ServerPlayer player, Grudge grudge) {
		ServerLevel level = player.level();
		if (level.dimension() != Level.OVERWORLD || !player.isAlive() || player.isSpectator() || player.isCreative() || player.isPassenger() || player.isSleeping()
			|| !level.canSeeSky(player.blockPosition()) || Incursion.on(level).closing()) {
			return false;
		}
		BlockPos spot = Charge.spot(level, player.position(), FROM_LEAST, FROM_MOST);
		PathfinderMob mob = spot == null ? null : Parley.person(level, Vec3.atBottomCenterOf(spot), grudge.female(), grudge.name(), grudge.look());
		if (mob == null) {
			return false;
		}
		Parley.stout(mob, HEALTH);
		if (Gifted.giftable().contains(grudge.gift())) {
			Gifted.give(mob, grudge.gift(), Gifted.BOLD, true, true);
		}
		meet(grudge, mob);
		return true;
	}

	/** {@code mob} has come over {@code grudge}. */
	static void meet(Grudge grudge, PathfinderMob mob) {
		mob.addTag(TAG);
		MEETINGS.put(grudge.player(), new Meeting(grudge, mob));
	}

	/** Whether somebody has come for {@code player}, and it's come to blows. */
	static boolean fighting(ServerPlayer player) {
		Meeting meeting = MEETINGS.get(player.getUUID());
		return meeting != null && meeting.fights;
	}

	/** Whoever has come for {@code player} gets on with it for {@link #EVERY} ticks. */
	static void step(ServerPlayer player) {
		Meeting meeting = MEETINGS.get(player.getUUID());
		if (meeting != null && step(player.level().getServer(), meeting)) {
			MEETINGS.remove(player.getUUID());
		}
	}

	/** A moment of it; true once it's over. */
	private static boolean step(MinecraftServer server, Meeting meeting) {
		PathfinderMob mob = meeting.mob;
		if (mob.isDeadOrDying()) {
			settled(server, meeting.grudge);
			return true;
		}
		if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) {
			again(server, meeting.grudge);
			return true;
		}
		meeting.age += EVERY;
		if (meeting.going >= 0) {
			meeting.going -= EVERY;
			if (meeting.going < 0) {
				Parley.off(mob);
				return true;
			}
			mob.getNavigation().stop();
			return false;
		}
		ServerPlayer player = server.getPlayerList().getPlayer(meeting.grudge.player());
		if (player != null && !player.isAlive()) {
			// (they came to settle it, and it's settled)
			goes(server, meeting, "won");
			return false;
		}
		if (player == null || player.level() != level || player.distanceTo(mob) > LOST || meeting.age > STAYS) {
			again(server, meeting.grudge);
			Parley.off(mob);
			return true;
		}
		if (mob.getHealth() <= mob.getMaxHealth() * YIELDS) {
			goes(server, meeting, "beaten");
			return false;
		}
		if (meeting.fights) {
			Parley.fight(level, mob, player, BLOW);
			return false;
		}
		mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (player.distanceTo(mob) > SPEAKS) {
			mob.getNavigation().moveTo(player, 0.9);
		} else {
			mob.getNavigation().stop();
			if (meeting.waited < 0) {
				meeting.waited = 0;
				say(mob, "comes", meeting.grudge.name());
			}
		}
		if (meeting.waited >= 0) {
			meeting.waited += EVERY;
			if (meeting.waited > GRACE) {
				draws(meeting);
			}
		}
		return false;
	}

	private static void draws(Meeting meeting) {
		if (!meeting.fights) {
			meeting.fights = true;
			say(meeting.mob, "draws");
		}
	}

	private static void settled(MinecraftServer server, Grudge grudge) {
		List<Grudge> left = new ArrayList<>(all(server));
		left.remove(grudge);
		set(server, left);
	}

	private static void again(MinecraftServer server, Grudge grudge) {
		List<Grudge> next = new ArrayList<>(all(server));
		if (next.remove(grudge)) {
			next.add(grudge.due(server.overworld().getGameTime() + AGAIN));
			set(server, next);
		}
	}

	/** It's settled: they say {@code line} (null: they've said it) and go. */
	private static void goes(MinecraftServer server, Meeting meeting, @Nullable String line) {
		settled(server, meeting.grudge);
		meeting.going = GOES;
		meeting.fights = false;
		meeting.mob.setTarget(null);
		meeting.mob.getNavigation().stop();
		if (line != null) {
			say(meeting.mob, line);
		}
	}

	private static void say(PathfinderMob mob, String what, Object... args) {
		ZFighterKingdoms.say(mob, Component.translatable(K + what + "." + mob.getRandom().nextInt(LINES), args), COLOR, 48.0);
	}

	// ---------------------------------------------------------------- answering them

	/** {@code player} talks to them. False if {@code npc} isn't one. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		Meeting meeting = of(npc);
		if (meeting == null) {
			return false;
		}
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		String line = "busy";
		if (meeting.going >= 0) {
			line = "going";
		} else if (!meeting.grudge.player().equals(player.getUUID())) {
			line = "others";
		} else if (!meeting.fights) {
			line = "asks";
			// (long enough to pick)
			meeting.waited = 0;
			if (meeting.grudge.carried() > 0) {
				options.add(ZFighterNpcs.Option.of(K + "opt.carried", true, () -> answers(player, npc, true), meeting.grudge.carried()));
			}
			options.add(ZFighterNpcs.Option.of(K + "opt.sorry", true, () -> answers(player, npc, false)));
			options.add(ZFighterNpcs.Option.of(K + "opt.fight", true, () -> draws(meeting)));
		}
		ZFighterNpcs.ask(player, npc, Component.translatable(K + line + "." + npc.getRandom().nextInt(LINES)), options);
		return true;
	}

	private static void answers(ServerPlayer player, LivingEntity npc, boolean carried) {
		Meeting meeting = MEETINGS.get(player.getUUID());
		if (meeting != null && meeting.mob == npc && !meeting.fights && meeting.going < 0) {
			boolean turned = answered(player, carried);
			ZFighterNpcs.ask(player, npc, Component.translatable(K + (turned ? carried ? "carried" : "forgives" : "refuses") + "." + npc.getRandom().nextInt(LINES)), List.of());
		}
	}

	/** {@code player} answers whoever has come for them with the people they {@code carried} off, or says they're sorry. Whether it turns them back; if not, it's a fight. */
	static boolean answered(ServerPlayer player, boolean carried) {
		Meeting meeting = MEETINGS.get(player.getUUID());
		if (meeting == null) {
			return false;
		}
		if (carried ? meeting.grudge.carried() > 0 : Karma.of(player) >= Karma.JUST) {
			goes(player.level().getServer(), meeting, null);
			return true;
		}
		meeting.fights = true;
		return false;
	}
}
