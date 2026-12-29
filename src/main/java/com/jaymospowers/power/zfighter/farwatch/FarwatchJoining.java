package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.SpaceFlight;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterPatrol;
import com.jaymospowers.power.zfighter.incursion.Answer;
import com.jaymospowers.power.zfighter.incursion.Incursion;
import com.jaymospowers.power.zfighter.incursion.Landing;
import com.jaymospowers.power.zfighter.incursion.Raids;
import com.jaymospowers.power.zfighter.solmere.Solmeri;
import com.jaymospowers.wreaths.WreathKeepers;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Being one of the {@link Farwatch} (Andy's picks: you can't ask, somebody has to speak for you).
 * <ul>
 * <li><b>What they see.</b> While a world's falling, what each player does about it is kept ({@link Work}). Each of them
 * warms to something of their own ({@link #won}): Karrow to one great blow, Tobin, Ondric and Idris to somebody saved, Vesna
 * only to a world pushed away whole.</li>
 * <li><b>They speak for you.</b> If one who was there saw it, they come and find you afterwards, a day at a time until you
 * answer. Say yes and you're given your token ({@link StarIronToken}).</li>
 * <li><b>After that</b> every falling world you help stop gives the token more: air in the dark, one of them at your call, and
 * at the last the say over who has an empty place ({@link #choose}).</li>
 * </ul>
 */
public final class FarwatchJoining {
	// ---- tuning ----
	/** What it takes to be noticed: foes put down, people saved, one blow or all your pushing (shares of the whole world). */
	private static final int KILLS = 12, SAVES = 2;
	private static final float HARD = 0.08F, PUSHED = 0.2F;
	/** They come to find you this long after (ticks), wait this long, and come back a day later if you've not answered. */
	private static final int AFTER = 1200, WAITS = 3600, AGAIN = 24000;
	/** One you call stays this long and looks this far for whoever's after you; you may call one every so many ticks. */
	private static final int HELPS = 3600;
	static final int CALL_EVERY = 4 * 24000;
	private static final double LOOKS = 24.0, KEEPS = 7.0, LOST = 40.0, COMES_FROM = 24.0;
	/** What the token does, by how many worlds you've helped to stop since you joined. */
	static final int BREATH = 1, CALL = 2, CHOOSE = 3;
	private static final int COLOR = 0xFFEEDCFF, CALLED = 3;

	/** What a player has done about the world that's falling now: their hardest blow, all they've pushed, and the rest counted. */
	record Work(float hard, float pushed, int kills, int saves, int champions, boolean heart) {
		static final Work NONE = new Work(0.0F, 0.0F, 0, 0, 0, false);
		static final Codec<Work> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.optionalFieldOf("hard", 0.0F).forGetter(Work::hard),
			Codec.FLOAT.optionalFieldOf("pushed", 0.0F).forGetter(Work::pushed),
			Codec.INT.optionalFieldOf("kills", 0).forGetter(Work::kills),
			Codec.INT.optionalFieldOf("saves", 0).forGetter(Work::saves),
			Codec.INT.optionalFieldOf("champions", 0).forGetter(Work::champions),
			Codec.BOOL.optionalFieldOf("heart", false).forGetter(Work::heart)).apply(i, Work::new));
	}

	/** On the Overworld: every player's {@link Work} at each falling world ({@link #key}). */
	public static final AttachmentType<Map<String, Work>> WORK = AttachmentRegistry.create(JaymosPowers.id("farwatch_work"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Work.CODEC)));

	/** On a player: who has spoken for them (their place and which holder of it), and when they'll next come. */
	record Spoken(String who, int holder, long comes) {
		static final Codec<Spoken> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("who").forGetter(Spoken::who),
			Codec.INT.optionalFieldOf("holder", 0).forGetter(Spoken::holder),
			Codec.LONG.optionalFieldOf("comes", 0L).forGetter(Spoken::comes)).apply(i, Spoken::new));
	}

	public static final AttachmentType<Spoken> SPOKEN = AttachmentRegistry.create(JaymosPowers.id("farwatch_spoken"), b -> b.persistent(Spoken.CODEC).copyOnDeath());

	/** On a player who's one of them: the worlds they've helped stop since, and when they last called somebody. */
	record Joined(int helped, long called) {
		static final Codec<Joined> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.INT.optionalFieldOf("helped", 0).forGetter(Joined::helped),
			Codec.LONG.optionalFieldOf("called", (long) -CALL_EVERY).forGetter(Joined::called)).apply(i, Joined::new));
	}

	public static final AttachmentType<Joined> JOINED = AttachmentRegistry.create(JaymosPowers.id("farwatch_joined"), b -> b.persistent(Joined.CODEC).copyOnDeath());

	/** Somebody a player chose for an empty place ("serrat.2"): their name, face and gift. */
	record Chosen(String name, CompoundTag look, String gift) {
		static final Codec<Chosen> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.fieldOf("name").forGetter(Chosen::name),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Chosen::look),
			Codec.STRING.optionalFieldOf("gift", "").forGetter(Chosen::gift)).apply(i, Chosen::new));
	}

	public static final AttachmentType<Map<String, Chosen>> CHOSEN = AttachmentRegistry.create(JaymosPowers.id("farwatch_chosen"),
		b -> b.persistent(Codec.unboundedMap(Codec.STRING, Chosen.CODEC)));

	/** One who's come to {@code player}: to speak for them, or to fight at their call. */
	private record Visit(UUID player, Farwatch.Who who, int until, boolean fights) {
	}

	private static final List<Visit> VISITS = new ArrayList<>();

	private FarwatchJoining() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof Mob mob && source.getEntity() instanceof ServerPlayer player) {
				if (mob.entityTags().contains(Landing.TAG) || mob.entityTags().contains(Raids.TAG)) {
					LivingEntity after = mob.getTarget();
					boolean saved = after != null && after != player && after.isAlive();
					boolean champion = Landing.champion(mob);
					work(player, Incursion.about((ServerLevel) mob.level(), mob.position()).target(), w -> new Work(w.hard, w.pushed, w.kills + 1, w.saves + (saved ? 1 : 0), w.champions + (champion ? 1 : 0), w.heart));
				}
			}
		});
	}

	static void forget() {
		VISITS.clear();
	}

	// ---------------------------------------------------------------- what they see

	/** Whose and where: the one falling on {@code world}, and the player. A save from when only one could fall has only the player. */
	private static String key(int world, UUID player) {
		return world + "|" + player;
	}

	private static void work(ServerPlayer player, int world, UnaryOperator<Work> more) {
		if (world == Incursion.NONE) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		Map<String, Work> all = new HashMap<>(server.overworld().getAttachedOrElse(WORK, Map.of()));
		Work old = all.remove(player.getStringUUID());
		all.put(key(world, player.getUUID()), more.apply(all.getOrDefault(key(world, player.getUUID()), old == null ? Work.NONE : old)));
		server.overworld().setAttached(WORK, Map.copyOf(all));
	}

	/** {@code player} has struck the one falling on {@code world}, for {@code share} of what it takes, pushing it or breaking it. */
	public static void struck(ServerPlayer player, int world, float share, boolean push) {
		work(player, world, w -> new Work(Math.max(w.hard, share), w.pushed + (push ? share : 0.0F), w.kills, w.saves, w.champions, w.heart));
	}

	/** {@code player} has stopped the heart of the one falling on {@code world}, one way or the other. */
	public static void heart(ServerPlayer player, int world) {
		work(player, world, w -> new Work(w.hard, w.pushed, w.kills, w.saves, w.champions, true));
	}

	/** Whether {@code work} is what {@code who} looks for in somebody, at a world that went away {@code whole} or in pieces. */
	static boolean won(Farwatch.Who who, Work work, boolean whole) {
		return switch (who) {
			case SERRAT, HALLA, SISSEL -> work.champions() > 0;
			case ONDRIC, TOBIN, IDRIS, CAEL -> work.saves() >= SAVES;
			case TARROW, NERIN, PELL -> work.kills() >= KILLS;
			case KARROW -> work.hard() >= HARD;
			case DUNNA -> work.pushed() >= PUSHED;
			case LOWEN, OSKAR -> work.heart();
			case BRYONY -> whole && work.pushed() >= PUSHED;
			case VESNA -> whole && (work.pushed() >= PUSHED || work.heart());
		};
	}

	/** It's over: the world was stopped, {@code whole} or in pieces, or it wasn't. {@code there}: those of them who saw it, and lived. */
	static void over(MinecraftServer server, int world, List<Farwatch.Who> there, boolean lost, boolean whole) {
		Map<String, Work> all = new HashMap<>(), left = new HashMap<>();
		server.overworld().getAttachedOrElse(WORK, Map.of()).forEach((key, work) -> (key.contains("|") && !key.startsWith(world + "|") ? left : all).put(key, work));
		server.overworld().setAttached(WORK, Map.copyOf(left));
		if (lost) {
			return;
		}
		for (Map.Entry<String, Work> one : all.entrySet()) {
			ServerPlayer player = server.getPlayerList().getPlayer(UUID.fromString(one.getKey().substring(one.getKey().indexOf('|') + 1)));
			if (player == null || one.getValue().equals(Work.NONE)) {
				continue;
			}
			Joined joined = player.getAttached(JOINED);
			if (joined != null) {
				player.setAttached(JOINED, new Joined(joined.helped() + 1, joined.called()));
				continue;
			}
			List<Farwatch.Who> speak = there.stream().filter(who -> won(who, one.getValue(), whole)).toList();
			if (player.getAttached(SPOKEN) == null && !speak.isEmpty()) {
				speaks(player, speak.get(player.getRandom().nextInt(speak.size())), AFTER);
			}
		}
	}

	/** {@code who} has spoken for {@code player}, and will find them {@code in} so many ticks. */
	static void speaks(ServerPlayer player, Farwatch.Who who, int in) {
		if (com.jaymospowers.power.zfighter.wroth.WrothHunted.shunned(player)) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		player.setAttached(SPOKEN, new Spoken(who.key(), Farwatch.roll(server).holder(who), server.overworld().getGameTime() + in));
	}

	/** Whether {@code who} is the one who spoke for {@code player}, who hasn't answered. */
	static boolean asks(ServerPlayer player, Farwatch.Who who) {
		Spoken spoken = player.getAttached(SPOKEN);
		return spoken != null && !joined(player) && spoken.who().equals(who.key()) && spoken.holder() == Farwatch.roll(player.level().getServer()).holder(who);
	}

	public static boolean joined(ServerPlayer player) {
		return player.hasAttached(JOINED);
	}

	/** How much of their token {@code player} has earned: the worlds they've helped to stop since joining, or -1 if they're not one of them. */
	static int rank(ServerPlayer player) {
		Joined joined = player.getAttached(JOINED);
		return joined == null ? -1 : Math.min(CHOOSE, joined.helped());
	}

	/** {@code player} has said yes. */
	static void join(ServerPlayer player) {
		player.setAttached(JOINED, new Joined(0, -CALL_EVERY));
		player.removeAttached(SPOKEN);
		StarIronToken.give(player);
	}

	// ---------------------------------------------------------------- coming to you

	static void tick(MinecraftServer server) {
		int now = server.getTickCount();
		if (now % 40 == 0) {
			long time = server.overworld().getGameTime();
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				Spoken spoken = player.getAttached(SPOKEN);
				if (spoken == null || time < spoken.comes() || joined(player) || Incursion.falling(server)) {
					continue;
				}
				Farwatch.Who who = Farwatch.Who.byKey(spoken.who());
				if (who == null || Farwatch.roll(server).gone(who) || Farwatch.roll(server).holder(who) != spoken.holder()) {
					// (they've died since; nobody else knows what they saw)
					player.removeAttached(SPOKEN);
				} else if (visit(player, who, false)) {
					player.setAttached(SPOKEN, new Spoken(spoken.who(), spoken.holder(), time + AGAIN));
				}
			}
		}
		if (now % 5 == 0) {
			visits(server, now);
		}
	}

	/** {@code who} comes down out of the sky near {@code player}. False if they can't now. */
	private static boolean visit(ServerPlayer player, Farwatch.Who who, boolean fights) {
		return visit(player, who, fights, fights ? Component.translatable("talk.jaymospowers.farwatch.called." + player.getRandom().nextInt(CALLED)) : FarwatchTalk.spoken(player, who));
	}

	/** The same, saying {@code words} as they come. */
	static boolean visit(ServerPlayer player, Farwatch.Who who, boolean fights, Component words) {
		ServerLevel level = player.level();
		if (level.dimension() == SpaceFlight.DEEP_SPACE && !FarwatchStation.inside(player) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		Vec3 at = null;
		for (int i = 0; i < 10 && at == null; i++) {
			double a = player.getRandom().nextDouble() * Math.PI * 2.0, r = 4.0 + i * 0.5;
			int x = (int) Math.floor(player.getX() + Math.cos(a) * r), z = (int) Math.floor(player.getZ() + Math.sin(a) * r);
			int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - player.getY()) < 6.0 && level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty()) {
				at = new Vec3(x + 0.5, y, z + 0.5);
			}
		}
		if (at == null) {
			return false;
		}
		PathfinderMob mob = Farwatch.come(level, who, at, player.getYRot() + 180.0F);
		if (mob == null) {
			return false;
		}
		for (double up = 0.0; up < COMES_FROM; up += 0.8) {
			level.sendParticles(ParticleTypes.END_ROD, true, false, at.x, at.y + up, at.z, 1, 0.05, 0.05, 0.05, 0.0);
		}
		level.sendParticles(ParticleTypes.CLOUD, at.x, at.y + 0.2, at.z, 24, 0.7, 0.1, 0.7, 0.06);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.NEUTRAL, 2.0F, 0.6F);
		ZFighterKingdoms.say(mob, words, COLOR, 32.0);
		Farwatch.meet(player, who);
		VISITS.add(new Visit(player.getUUID(), who, level.getServer().getTickCount() + (fights ? HELPS : WAITS), fights));
		return true;
	}

	/** {@code who} isn't here to see anybody any more. */
	static void leaves(Farwatch.Who who) {
		VISITS.removeIf(visit -> visit.who() == who);
	}

	private static void visits(MinecraftServer server, int now) {
		for (Visit v : List.copyOf(VISITS)) {
			PathfinderMob mob = Farwatch.ABOUT.get(v.who());
			ServerPlayer player = server.getPlayerList().getPlayer(v.player());
			if (mob == null || mob.isRemoved()) {
				VISITS.remove(v);
				continue;
			}
			boolean done = now > v.until() || player == null || player.level() != mob.level() || !v.fights() && joined(player) && now > v.until() - WAITS + AFTER;
			if (done) {
				VISITS.remove(v);
				if (mob.level() instanceof ServerLevel level) {
					level.sendParticles(ParticleTypes.END_ROD, true, false, mob.getX(), mob.getY() + 2.0, mob.getZ(), 40, 0.2, 2.0, 0.2, 0.05);
				}
				mob.discard();
				continue;
			}
			Mob foe = v.fights() && v.who().fights() ? foe(player, mob) : null;
			beside((ServerLevel) mob.level(), player, v.who(), mob, foe, KEEPS, LOST);
		}
	}

	/** Whoever's after {@code player} nearest {@code by}, or they're fighting. */
	private static @Nullable Mob foe(ServerPlayer player, PathfinderMob by) {
		Mob best = null;
		for (Mob other : by.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(LOOKS), e -> e.isAlive() && e != by && Farwatch.who(e) == null)) {
			boolean after = other.getTarget() == player || other.getTarget() == by || other == player.getLastHurtMob() && other instanceof Enemy;
			if (after && (best == null || other.distanceToSqr(by) < best.distanceToSqr(by))) {
				best = other;
			}
		}
		return best;
	}

	/** One of them for a moment at {@code player}'s side: at {@code foe}, or keeping near. */
	static void beside(ServerLevel level, ServerPlayer player, Farwatch.Who who, PathfinderMob mob, @Nullable Mob foe, double keeps, double lost) {
		WreathKeepers.beside(level, player, mob, foe);
		if (foe != null) {
			if (who.solmeri()) {
				Solmeri.champion(level, mob, foe);
			} else {
				ZFighterPatrol.champion(level, mob, foe, Farwatch.BLOW, who == Farwatch.Who.KARROW);
			}
			return;
		}
		mob.setTarget(null);
		double far = mob.distanceTo(player);
		if (far > lost && player.onGround()) {
			mob.teleportTo(player.getX(), player.getY(), player.getZ());
		} else if (far > keeps) {
			mob.getNavigation().moveTo(player, 1.1);
		} else {
			mob.getNavigation().stop();
			mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
		}
	}

	// ---------------------------------------------------------------- what the token does

	/** Whether {@code player} breathes out in the dark by their token. */
	public static boolean breathes(ServerPlayer player) {
		return rank(player) >= BREATH && StarIronToken.carried(player);
	}

	/** {@code player} holds their token up: one of them comes. False if nobody can. */
	static boolean call(ServerPlayer player) {
		Joined joined = player.getAttached(JOINED);
		MinecraftServer server = player.level().getServer();
		long time = server.overworld().getGameTime();
		if (joined == null || time - joined.called() < CALL_EVERY) {
			return false;
		}
		List<Farwatch.Who> free = Farwatch.free(server).stream().filter(Farwatch.Who::fights).filter(who -> PassTheBread.comes(server, who)).toList();
		if (free.isEmpty() || !visit(player, free.get(player.getRandom().nextInt(free.size())), true)) {
			return false;
		}
		player.setAttached(JOINED, new Joined(joined.helped(), time));
		return true;
	}

	/** How long till {@code player} can call one of them again (ticks). */
	static int callIn(ServerPlayer player) {
		Joined joined = player.getAttached(JOINED);
		return joined == null ? 0 : (int) Math.clamp(CALL_EVERY - (player.level().getServer().overworld().getGameTime() - joined.called()), 0L, CALL_EVERY);
	}

	/** {@code player} holds their token out to {@code mob}, one of the gifted: an empty place among the Farwatch is theirs. */
	static boolean choose(ServerPlayer player, PathfinderMob mob) {
		MinecraftServer server = player.level().getServer();
		String gift = Gifted.power(mob);
		if (gift == null || Farwatch.who(mob) != null) {
			return false;
		}
		Farwatch.Who place = null;
		for (Farwatch.Who who : Farwatch.Who.values()) {
			if (Farwatch.roll(server).gone(who) && (place == null || Farwatch.roll(server).fell().get(who.key()) < Farwatch.roll(server).fell().get(place.key()))) {
				place = who;
			}
		}
		if (place == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.farwatch.full"));
			return false;
		}
		Farwatch.Who goes = place;
		String name = mob.getName().getString();
		CompoundTag look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag tag ? tag : new CompoundTag();
		// (a pod comes for them; until they're in it nothing's settled)
		boolean comes = Answer.lift(mob, () -> Farwatch.roll(server).gone(goes), () -> {
			Farwatch.Roll roll = Farwatch.roll(server).heir(goes);
			Map<String, Chosen> all = new HashMap<>(server.overworld().getAttachedOrElse(CHOSEN, Map.of()));
			all.put(goes.key() + "." + roll.holder(goes), new Chosen(name, look, gift));
			server.overworld().setAttached(CHOSEN, Map.copyOf(all));
			Farwatch.set(server, roll);
			mob.discard();
		});
		if (comes) {
			ZFighterKingdoms.say(mob, Component.translatable("talk.jaymospowers.farwatch.agree"), COLOR, 24.0);
		}
		return comes;
	}

	/** Whoever a player chose for {@code who}'s place, if the one who has it now was chosen. */
	static @Nullable Chosen chosen(MinecraftServer server, Farwatch.Who who) {
		return server.overworld().getAttachedOrElse(CHOSEN, Map.of()).get(who.key() + "." + Farwatch.roll(server).holder(who));
	}
}
