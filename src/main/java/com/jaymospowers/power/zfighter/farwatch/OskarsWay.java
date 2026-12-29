package com.jaymospowers.power.zfighter.farwatch;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.incursion.LastIncursion;
import com.jaymospowers.power.zfighter.pangaea.PangaeaWay;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The one way back from the joined land (Andy: "Oskar will die if he does it, and warns about it. multiple players or npcs must
 * agree or be convinced to make it happen"). Oskar can wind a falling world back a little. He could wind this one all the way.
 * <ul>
 * <li><b>He finds you</b>, a day or so after the lands join, and says what it would take and what it would cost him.</li>
 * <li><b>It isn't his to decide</b>, or yours: he wants the word of a lord of every world that's in it ({@code
 * pangaea.PangaeaTalk} asks them), and of every player about when it's done.</li>
 * <li><b>His coils</b> stand in the middle of the land. When all have agreed and somebody tells him to, twice, he does it. It kills
 * him. The old land comes back as it was, what was built on the joined one goes with it, and it never joins again.</li>
 * </ul>
 * If Oskar has died before, whoever has his place has his notebooks, and it kills them.
 */
public final class OskarsWay {
	// ---- tuning ----
	private static final int LOOKS_EVERY = 40;
	/** He turns up this long after the joining, this near somebody, for this long, and again as long after (ticks, blocks). */
	private static final long AFTER = 24000L, AGAIN = 12000L;
	private static final double BESIDE = 6.0;
	private static final int STAYS = 2400;
	/** He's at his coils with somebody this near, gone with nobody this near; his coils' ground is looked for with somebody this near the land's middle. */
	private static final double OUT = 48.0, GONE = 90.0, SEEKS = 100.0;
	/** The winding: how long, and when he says each thing (ticks). */
	private static final int WINDS = 420;
	private static final int[] SAYS = {20, 140, 270, 380};
	private static final int COLOR = 0xFFEEDCFF;
	private static final String KEY = "talk.jaymospowers.farwatch.way.";

	/**
	 * How it stands: when the lands joined as far as he knows (0: they haven't), whether he's been asked, where his coils are (null: not
	 * yet), the worlds whose lords have agreed, till when a lord won't hear it again, the players who have agreed, and whether it's been done.
	 */
	record Way(long since, long came, boolean asked, @Nullable BlockPos coils, List<String> lords, Map<String, Long> cross, List<String> players, boolean done) {
		static final Way NONE = new Way(0L, 0L, false, null, List.of(), Map.of(), List.of(), false);
		static final Codec<Way> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.LONG.optionalFieldOf("since", 0L).forGetter(Way::since),
			Codec.LONG.optionalFieldOf("came", 0L).forGetter(Way::came),
			Codec.BOOL.optionalFieldOf("asked", false).forGetter(Way::asked),
			BlockPos.CODEC.optionalFieldOf("coils").forGetter(w -> java.util.Optional.ofNullable(w.coils)),
			Codec.STRING.listOf().optionalFieldOf("lords", List.of()).forGetter(Way::lords),
			Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("cross", Map.of()).forGetter(Way::cross),
			Codec.STRING.listOf().optionalFieldOf("players", List.of()).forGetter(Way::players),
			Codec.BOOL.optionalFieldOf("done", false).forGetter(Way::done)).apply(i,
				(since, came, asked, coils, lords, cross, players, done) -> new Way(since, came, asked, coils.orElse(null), lords, cross, players, done)));

		Way came(long now) {
			return new Way(this.since == 0L ? now : this.since, now, this.asked, this.coils, this.lords, this.cross, this.players, this.done);
		}

		Way begun() {
			return new Way(this.since, this.came, true, this.coils, this.lords, this.cross, this.players, this.done);
		}

		Way at(BlockPos coils) {
			return new Way(this.since, this.came, this.asked, coils, this.lords, this.cross, this.players, this.done);
		}

		Way lord(String world) {
			List<String> all = new ArrayList<>(this.lords);
			all.add(world);
			return new Way(this.since, this.came, this.asked, this.coils, List.copyOf(all), this.cross, this.players, this.done);
		}

		Way crossed(String hold, long till) {
			Map<String, Long> all = new HashMap<>(this.cross);
			all.put(hold, till);
			return new Way(this.since, this.came, this.asked, this.coils, this.lords, Map.copyOf(all), this.players, this.done);
		}

		Way player(String id, boolean agrees) {
			List<String> all = new ArrayList<>(this.players);
			all.remove(id);
			if (agrees) {
				all.add(id);
			}
			return new Way(this.since, this.came, this.asked, this.coils, this.lords, this.cross, List.copyOf(all), this.done);
		}

		Way finished() {
			return new Way(0L, 0L, false, null, List.of(), Map.of(), List.of(), true);
		}
	}

	/** On the Overworld. */
	public static final AttachmentType<Way> WAY = AttachmentRegistry.create(JaymosPowers.id("oskars_way"), b -> b.persistent(Way.CODEC));

	/** Whether he's about for this just now, and since when; and how far the winding is (-1: it isn't). */
	private static int about = -1, winding = -1;

	private OskarsWay() {
	}

	static void clear() {
		about = -1;
		winding = -1;
	}

	private static Way way(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(WAY, Way.NONE);
	}

	private static void set(MinecraftServer server, Way way) {
		server.overworld().setAttached(WAY, way);
	}

	/** The old land came back some other way ({@code incursion.Orchestrator}): nobody has to ask him any more, and he lives. */
	public static void freed(MinecraftServer server) {
		winding = -1;
		goes(Farwatch.ABOUT.get(Farwatch.Who.OSKAR));
		set(server, way(server).finished());
	}

	/** Whether there's another way, and where: whoever threw the worlds together keeps a gate on the joined land. */
	private static List<ZFighterNpcs.Option> other(ServerPlayer player, LivingEntity npc) {
		int[] gate = com.jaymospowers.power.zfighter.incursion.Orchestrator.gate(player.level().getServer());
		if (gate == null) {
			return List.of();
		}
		return List.of(ZFighterNpcs.Option.of(KEY + "opt.other", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "other", gate[0], gate[1]), List.of(
			ZFighterNpcs.Option.of(KEY + "opt.who", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "who"), List.of()))))));
	}

	// ---------------------------------------------------------------- the lords' part ({@code pangaea.PangaeaTalk})

	/** Whether Oskar has been asked, and a lord of {@code world} hasn't given their word yet. */
	public static boolean asking(MinecraftServer server, String world) {
		Way way = way(server);
		return PangaeaWay.open() && !LastIncursion.sealed(server) && way.asked() && !way.lords().contains(world) && PangaeaWay.askable(server).contains(world);
	}

	/** Whether the lord of {@code hold} won't hear any more of it today. */
	public static boolean cross(MinecraftServer server, String hold) {
		return way(server).cross().getOrDefault(hold, 0L) > server.overworld().getGameTime();
	}

	public static void crossed(MinecraftServer server, String hold) {
		set(server, way(server).crossed(hold, server.overworld().getGameTime() + 24000L));
	}

	/** A lord of {@code world} gives their word. */
	public static void agreed(MinecraftServer server, String world) {
		if (asking(server, world)) {
			set(server, way(server).lord(world));
		}
	}

	private static List<String> missing(MinecraftServer server) {
		Way way = way(server);
		return PangaeaWay.askable(server).stream().filter(world -> !way.lords().contains(world)).toList();
	}

	private static List<ServerPlayer> unasked(MinecraftServer server) {
		Way way = way(server);
		return server.getPlayerList().getPlayers().stream().filter(p -> !way.players().contains(p.getStringUUID())).toList();
	}

	// ---------------------------------------------------------------- his comings and goings

	static void tick(MinecraftServer server) {
		if (winding >= 0) {
			winds(server);
			return;
		}
		if (server.getTickCount() % LOOKS_EVERY != 0) {
			return;
		}
		Way way = way(server);
		ServerLevel level = server.overworld();
		PathfinderMob oskar = Farwatch.ABOUT.get(Farwatch.Who.OSKAR);
		if (!PangaeaWay.open() || way.done() || LastIncursion.sealed(server)) {
			if (about >= 0) {
				goes(oskar);
			}
			return;
		}
		long now = level.getGameTime();
		if (way.since() == 0L) {
			set(server, way.came(now));
			return;
		}
		if (!way.asked()) {
			finds(server, level, way, oskar, now);
			return;
		}
		if (way.coils() == null) {
			int[] middle = PangaeaWay.middle(server);
			if (middle != null && level.players().stream().anyMatch(p -> Math.hypot(p.getX() - middle[0], p.getZ() - middle[1]) < SEEKS)) {
				BlockPos at = PangaeaWay.ground(level, middle[0], middle[1]);
				if (at != null) {
					PangaeaWay.raise(level, at);
					set(server, way.at(at));
				}
			}
			if (about >= 0 && server.getTickCount() - about > STAYS) {
				goes(oskar);
			}
			return;
		}
		double near = level.players().stream().filter(p -> !p.isSpectator()).mapToDouble(p -> Math.sqrt(p.distanceToSqr(Vec3.atCenterOf(way.coils())))).min().orElse(Double.MAX_VALUE);
		if (about >= 0 && oskar != null && near > GONE && oskar.distanceToSqr(Vec3.atCenterOf(way.coils())) < GONE * GONE) {
			goes(oskar);
		} else if (near < OUT && oskar == null) {
			comes(server, level, Vec3.atBottomCenterOf(way.coils().offset(3, 1, 0)));
		} else if (about >= 0 && oskar != null && oskar.distanceToSqr(Vec3.atCenterOf(way.coils())) > 100.0) {
			// (he was still wherever he'd found somebody)
			goes(oskar);
		}
	}

	/** Before he's been asked: he comes up to somebody on the joined land, and waits to be talked to. */
	private static void finds(MinecraftServer server, ServerLevel level, Way way, @Nullable PathfinderMob oskar, long now) {
		if (about >= 0) {
			if (server.getTickCount() - about > STAYS || oskar == null) {
				goes(oskar);
			}
			return;
		}
		if (now - way.since() < AFTER || now - way.came() < AGAIN || oskar != null || level.isDarkOutside()) {
			return;
		}
		for (ServerPlayer player : level.players()) {
			if (player.isSpectator() || !player.onGround() || !level.canSeeSky(player.blockPosition())) {
				continue;
			}
			double a = Math.toRadians(player.getYRot() + 90.0);
			int x = (int) Math.floor(player.getX() + Math.cos(a) * BESIDE), z = (int) Math.floor(player.getZ() + Math.sin(a) * BESIDE);
			int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
			if (Math.abs(y - player.getY()) < 5 && level.getFluidState(new BlockPos(x, y - 1, z)).isEmpty() && comes(server, level, new Vec3(x + 0.5, y, z + 0.5))) {
				set(server, way.came(now));
				ZFighterKingdoms.say(Farwatch.ABOUT.get(Farwatch.Who.OSKAR), Component.translatable(KEY + "found"), COLOR, 32.0);
				return;
			}
		}
	}

	private static boolean comes(MinecraftServer server, ServerLevel level, Vec3 at) {
		PathfinderMob mob = Farwatch.come(level, Farwatch.Who.OSKAR, at, level.getRandom().nextFloat() * 360.0F);
		if (mob == null) {
			return false;
		}
		about = server.getTickCount();
		mob.setPersistenceRequired();
		level.sendParticles(ParticleTypes.REVERSE_PORTAL, at.x, at.y + 1.0, at.z, 40, 0.3, 0.8, 0.3, 0.05);
		level.playSound(null, BlockPos.containing(at), SoundEvents.COMPARATOR_CLICK, SoundSource.NEUTRAL, 1.2F, 0.7F);
		return true;
	}

	private static void goes(@Nullable PathfinderMob oskar) {
		about = -1;
		if (oskar != null && !oskar.isRemoved()) {
			Farwatch.ABOUT.remove(Farwatch.Who.OSKAR);
			oskar.discard();
		}
	}

	// ---------------------------------------------------------------- talking to him

	/** What he has to say about the joined land, as answers to add to his own; none while there isn't one. */
	static List<ZFighterNpcs.Option> options(ServerPlayer player, LivingEntity npc) {
		MinecraftServer server = player.level().getServer();
		Way way = way(server);
		if (!PangaeaWay.open() || way.done() || LastIncursion.sealed(server) || winding >= 0) {
			return List.of();
		}
		if (!way.asked()) {
			return List.of(ZFighterNpcs.Option.of(KEY + "opt.back", true, () -> warns(player, npc)));
		}
		return List.of(ZFighterNpcs.Option.of(KEY + "opt.how", true, () -> stands(player, npc)));
	}

	/** Whether they want to hear it from him before anything else. */
	static @Nullable Component first(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		if (PangaeaWay.open() && LastIncursion.sealed(server)) {
			return Component.translatable(KEY + "sealed");
		}
		return PangaeaWay.open() && !way(server).done() && !way(server).asked() ? Component.translatable(KEY + (Farwatch.roll(server).holder(Farwatch.Who.OSKAR) == 0 ? "first" : "heir")) : null;
	}

	/** He can, once, and it'll kill him; and it isn't his to decide. */
	private static void warns(ServerPlayer player, LivingEntity npc) {
		List<ZFighterNpcs.Option> options = new ArrayList<>(List.of(
			ZFighterNpcs.Option.of(KEY + "opt.die", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "die"), List.of(needs(player, npc)))),
			ZFighterNpcs.Option.of(KEY + "opt.lose", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "lose"), List.of(needs(player, npc)))),
			needs(player, npc)));
		options.addAll(other(player, npc));
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "warns"), options);
	}

	private static ZFighterNpcs.Option needs(ServerPlayer player, LivingEntity npc) {
		return ZFighterNpcs.Option.of(KEY + "opt.needs", true, () -> {
			MinecraftServer server = player.level().getServer();
			if (!PangaeaWay.open() || way(server).done()) {
				return;
			}
			set(server, way(server).begun());
			int[] middle = PangaeaWay.middle(server);
			ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "needs", middle == null ? 0 : middle[0], middle == null ? 0 : middle[1]), List.of(
				ZFighterNpcs.Option.of(KEY + "opt.how", true, () -> stands(player, npc))));
		});
	}

	/** Who has agreed and who hasn't; and, once all have, the doing of it. */
	private static void stands(ServerPlayer player, LivingEntity npc) {
		MinecraftServer server = player.level().getServer();
		if (!PangaeaWay.open() || !npc.isAlive()) {
			return;
		}
		Way way = way(server);
		List<String> missing = missing(server);
		boolean mine = way.players().contains(player.getStringUUID());
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		options.add(ZFighterNpcs.Option.of(KEY + (mine ? "opt.no" : "opt.yes"), true, () -> {
			set(server, way(server).player(player.getStringUUID(), !mine));
			stands(player, npc);
		}));
		options.addAll(other(player, npc));
		Component words;
		if (!missing.isEmpty()) {
			MutableComponent who = Component.empty();
			for (int i = 0; i < Math.min(4, missing.size()); i++) {
				who.append(i == 0 ? "" : ", ").append(PangaeaWay.name(missing.get(i)));
			}
			words = Component.translatable(KEY + (missing.size() > 4 ? "missing.more" : "missing"), who, missing.size() - 4);
			for (String world : missing.subList(0, Math.min(2, missing.size()))) {
				options.add(ZFighterNpcs.Option.of(KEY + "opt.where", true, () -> {
					int[] to = PangaeaWay.nearest(server.overworld(), player.blockPosition(), world);
					ZFighterNpcs.ask(player, npc, to == null ? Component.translatable(KEY + "nowhere") : Component.translatable(KEY + "where." + to[0], PangaeaWay.name(world),
						Math.max(1, Math.round(to[1] / 100.0F)) * 100), List.of(ZFighterNpcs.Option.of(KEY + "opt.how", true, () -> stands(player, npc))));
				}, PangaeaWay.name(world)));
			}
		} else if (!unasked(server).isEmpty()) {
			words = Component.translatable(KEY + "players", unasked(server).getFirst().getDisplayName());
		} else if (way.coils() == null || !npc.blockPosition().closerThan(way.coils(), 12.0)) {
			int[] middle = PangaeaWay.middle(server);
			words = Component.translatable(KEY + "coils", middle == null ? 0 : middle[0], middle == null ? 0 : middle[1]);
		} else {
			words = Component.translatable(KEY + "ready");
			options.add(ZFighterNpcs.Option.of(KEY + "opt.do", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "sure"), List.of(
				ZFighterNpcs.Option.of(KEY + "opt.sure", true, () -> begins(server, npc)),
				ZFighterNpcs.Option.of(KEY + "opt.wait", true, () -> ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "waits"), List.of()))))));
		}
		ZFighterNpcs.ask(player, npc, words, options);
	}

	// ---------------------------------------------------------------- doing it

	private static void begins(MinecraftServer server, LivingEntity npc) {
		Way way = way(server);
		// (somebody may have come, or changed their mind, while the question stood)
		if (winding < 0 && PangaeaWay.open() && !way.done() && way.coils() != null && missing(server).isEmpty() && unasked(server).isEmpty() && npc.isAlive()) {
			winding = 0;
		}
	}

	private static void winds(MinecraftServer server) {
		Way way = way(server);
		ServerLevel level = server.overworld();
		PathfinderMob oskar = Farwatch.ABOUT.get(Farwatch.Who.OSKAR);
		if (way.coils() == null || oskar == null || !oskar.isAlive() || !PangaeaWay.open()) {
			winding = -1;
			return;
		}
		Vec3 heart = Vec3.atBottomCenterOf(way.coils().above());
		float far = winding / (float) WINDS;
		oskar.getNavigation().stop();
		oskar.teleportTo(heart.x, heart.y + 0.6 * far, heart.z);
		oskar.setNoGravity(true);
		oskar.setDeltaMovement(Vec3.ZERO);
		for (int i = 0; i < SAYS.length; i++) {
			if (winding == SAYS[i]) {
				ZFighterKingdoms.say(oskar, Component.translatable(KEY + "winds." + i), COLOR, 64.0);
			}
		}
		int turns = 2 + Math.round(far * 6.0F);
		for (int i = 0; i < turns; i++) {
			// (backwards round him, closer and faster)
			double a = -(winding * (0.05 + far * 0.25)) + i * Math.PI * 2.0 / turns, r = 4.6 - far * 3.0;
			level.sendParticles(ParticleTypes.END_ROD, heart.x + Math.cos(a) * r, heart.y + 0.4 + (i % 4) * 0.8, heart.z + Math.sin(a) * r, 1, 0.0, 0.0, 0.0, 0.0);
		}
		int beat = Math.max(4, 20 - Math.round(far * 16.0F));
		if (winding % beat == 0) {
			level.playSound(null, BlockPos.containing(heart), SoundEvents.COMPARATOR_CLICK, SoundSource.NEUTRAL, 2.5F, 1.4F - far * 0.8F);
		}
		if (winding++ < WINDS) {
			return;
		}
		winding = -1;
		level.sendParticles(ParticleTypes.END_ROD, heart.x, heart.y + 1.0, heart.z, 160, 0.4, 0.8, 0.4, 0.35);
		level.playSound(null, BlockPos.containing(heart), SoundEvents.WARDEN_SONIC_BOOM, SoundSource.NEUTRAL, 4.0F, 0.5F);
		goes(oskar);
		Farwatch.died(server, Farwatch.Who.OSKAR);
		set(server, way.finished());
		PangaeaWay.back(server);
		com.jaymospowers.power.zfighter.farshore.FarShore.closes(server);
	}
}
