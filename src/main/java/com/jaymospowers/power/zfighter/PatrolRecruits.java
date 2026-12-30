package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.compat.KingdomsCompat;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.power.zfighter.incursion.Answer;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.UUIDUtil;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import org.jspecify.annotations.Nullable;

/**
 * Where the Patrol's people come from. Andy, 2026-12-29: "rarely ordinary people join so Sergeants recruit up to three noble and worthy each, and make
 * them patrolmen ... you can also see sergeants doing it or do it yourself when you level up."
 * <ul>
 * <li><b>Theirs.</b> Now and then, by day, a sergeant comes down in a town where a player is, walks up to somebody in it with it in them (Kingdoms'
 * {@code PatrolFolk}) and asks. Most say yes, and go up with him. Never somebody from a place a player rules.</li>
 * <li><b>Yours.</b> From Sergeant up, use your warrant card on somebody. Those with it in them say yes; a pod comes for them, and they're one of your three:
 * your own two or three to take along ({@link PatrolSquad}), who get on in the ranks as you close cases with them ({@link #serves}).</li>
 * <li>All of them are in the rock the next time you're there, under their own names, when they're not out with somebody ({@link PatrolPost}).</li>
 * </ul>
 */
public final class PatrolRecruits {
	// ---- tuning ----
	/** How many each has, how many of the Patrol's own are kept in mind, and how many arrests with you make an Officer of a Rookie. */
	static final int EACH = 3;
	private static final int KEPT = 12, OFFICER = 3;
	/** How often a sergeant may come (ticks, and the chance each time), how far off he looks, how long he stays, and the time between lines (ticks). */
	private static final int EVERY = 1200, STAY = 3600, SPEAKS = 70;
	private static final float CHANCE = 0.05F, NO = 0.2F;
	private static final double LOOKS = 40.0, SEEN = 48.0, NEAR = 3.0;
	private static final int LINES = 3, COLOR = 0xFFFFFFFF;

	/** One who's joined: who they are, how they look, whose they are (a player's id, or a sergeant's name), and the arrests they've been along for. */
	public record Recruit(UUID id, String name, CompoundTag look, String by, int arrests) {
		static final Codec<Recruit> CODEC = RecordCodecBuilder.create(i -> i.group(
			UUIDUtil.CODEC.fieldOf("id").forGetter(Recruit::id),
			Codec.STRING.fieldOf("name").forGetter(Recruit::name),
			CompoundTag.CODEC.optionalFieldOf("look", new CompoundTag()).forGetter(Recruit::look),
			Codec.STRING.fieldOf("by").forGetter(Recruit::by),
			Codec.INT.optionalFieldOf("arrests", 0).forGetter(Recruit::arrests)).apply(i, Recruit::new));

		int rank() {
			return this.arrests >= OFFICER ? 1 : 0;
		}
	}

	/** On the Overworld: everyone who's joined, oldest first. */
	static final AttachmentType<List<Recruit>> JOINED = AttachmentRegistry.create(JaymosPowers.id("patrol_recruits"), b -> b.persistent(Recruit.CODEC.listOf()));
	/** On a sergeant who's come for somebody: how far they've got in what they have to say, and when the next line is (game time). */
	private static final AttachmentType<List<Long>> SAID = AttachmentRegistry.create(JaymosPowers.id("patrol_enlist_said"), b -> b.persistent(Codec.LONG.listOf()));

	private PatrolRecruits() {
	}

	static void init() {
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !(player instanceof ServerPlayer sergeant) || !(entity instanceof PathfinderMob mob) || !(entity instanceof AbstractVillager)
				|| !player.getItemInHand(hand).is(ZFighterPatrol.LICENSE) || ZFighterPatrol.patrolman(entity)) {
				return InteractionResult.PASS;
			}
			asks(sergeant, mob);
			return InteractionResult.SUCCESS_SERVER;
		});
	}

	static List<Recruit> all(MinecraftServer server) {
		return server.overworld().getAttachedOrElse(JOINED, List.of());
	}

	/** {@code player}'s own. */
	static List<Recruit> of(ServerPlayer player) {
		return all(player.level().getServer()).stream().filter(one -> one.by().equals(player.getStringUUID())).toList();
	}

	static @Nullable Recruit byId(MinecraftServer server, UUID id) {
		return all(server).stream().filter(one -> one.id().equals(id)).findAny().orElse(null);
	}

	/** Those in the rock: everyone who's joined but those out with a player now, the newest first. */
	static List<Recruit> in(MinecraftServer server) {
		List<Recruit> in = new ArrayList<>(all(server));
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			PatrolSquad.Squad squad = player.getAttached(PatrolSquad.SQUAD);
			if (squad != null) {
				in.removeIf(one -> squad.mates().stream().anyMatch(mate -> mate.recruit().filter(one.id()::equals).isPresent()));
			}
		}
		return in.reversed();
	}

	/** {@code man}, one of the Patrol already, has {@code one}'s face and name. */
	static void wear(LivingEntity man, Recruit one) {
		KingdomsCompat.call("ZFighterFolk", "dress", new Class<?>[] {LivingEntity.class, String.class, CompoundTag.class}, null, man, one.name(), one.look());
		ZFighterPatrol.setRank(man, one.rank());
		man.setCustomName(Component.translatable("entity.jaymospowers.patrol_ranked", ZFighterPatrol.rankName(one.rank()), one.name()));
	}

	/** {@code player} has made an arrest or closed a case: whichever of their own were along have, too. */
	static void serves(ServerPlayer player) {
		PatrolSquad.Squad squad = player.getAttached(PatrolSquad.SQUAD);
		if (squad == null) {
			return;
		}
		MinecraftServer server = player.level().getServer();
		server.overworld().setAttached(JOINED, all(server).stream().map(one -> {
			if (squad.mates().stream().noneMatch(mate -> mate.recruit().filter(one.id()::equals).isPresent())) {
				return one;
			}
			Recruit now = new Recruit(one.id(), one.name(), one.look(), one.by(), one.arrests() + 1);
			if (now.rank() > one.rank()) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.patrol.recruit.officer", one.name()).withStyle(ChatFormatting.GOLD));
				for (PatrolSquad.Mate mate : squad.mates()) {
					if (mate.recruit().filter(one.id()::equals).isPresent() && player.level().getEntity(mate.entity()) instanceof LivingEntity man) {
						wear(man, now);
					}
				}
			}
			return now;
		}).toList());
	}

	private static boolean worthy(PathfinderMob mob) {
		return Gifted.power(mob) == null && Boolean.TRUE.equals(KingdomsCompat.call("PatrolFolk", "worthy", new Class<?>[] {PathfinderMob.class}, false, mob));
	}

	private static boolean spokenFor(PathfinderMob mob) {
		return Boolean.TRUE.equals(KingdomsCompat.call("PatrolFolk", "spokenFor", new Class<?>[] {PathfinderMob.class}, true, mob));
	}

	/** {@code mob} is one of the Patrol now, {@code by} whom: out of the town, and in mind. */
	private static void joins(ServerLevel level, PathfinderMob mob, String by) {
		CompoundTag look = KingdomsCompat.call("ZFighterFolk", "look", new Class<?>[] {Entity.class}, null, mob) instanceof CompoundTag tag ? tag : new CompoundTag();
		List<Recruit> all = new ArrayList<>(all(level.getServer()));
		all.add(new Recruit(mob.getUUID(), mob.getName().getString(), look, by, 0));
		// (the Patrol's own oldest have moved on to other rocks; a player's never do)
		while (all.stream().filter(PatrolRecruits::theirs).count() > KEPT) {
			all.remove(all.stream().filter(PatrolRecruits::theirs).findFirst().orElseThrow());
		}
		level.getServer().overworld().setAttached(JOINED, List.copyOf(all));
		mob.discard();
	}

	private static boolean theirs(Recruit one) {
		return one.by().length() < 36;
	}

	// ---------------------------------------------------------------- yours

	/** {@code player} holds their card out to {@code mob}. */
	private static void asks(ServerPlayer player, PathfinderMob mob) {
		if (ZFighterPatrol.standing(player) < PatrolSquad.LEADS) {
			tell(player, ZFighterPatrol.member(player) ? "rank" : "not_yours");
			return;
		}
		if (ZFighterPatrol.wanted(player)) {
			tell(player, "wanted");
			return;
		}
		if (of(player).size() >= EACH) {
			tell(player, "full");
			return;
		}
		if (!worthy(mob)) {
			ZFighterKingdoms.say(mob, line("no", mob), COLOR, 24.0);
			return;
		}
		ZFighterNpcs.ask(player, mob, line("me", mob), List.of(
			ZFighterNpcs.Option.of("talk.jaymospowers.recruit.opt.come", true, () -> {
				if (mob.isAlive() && !mob.isRemoved() && of(player).size() < EACH) {
					ServerLevel level = (ServerLevel) mob.level();
					if (Answer.lift(mob, () -> of(player).size() < EACH, () -> {
						joins(level, mob, player.getStringUUID());
						tell(player, "joined", mob.getName());
					})) {
						ZFighterKingdoms.say(mob, line("yes", mob), COLOR, 24.0);
					} else {
						tell(player, "no_room");
					}
				}
			}),
			ZFighterNpcs.Option.of("talk.jaymospowers.recruit.opt.think", true, () -> ZFighterKingdoms.say(mob, line("think", mob), COLOR, 24.0))));
	}

	private static Component line(String what, Entity mob) {
		return Component.translatable("talk.jaymospowers.recruit." + what + "." + mob.level().getRandom().nextInt(LINES));
	}

	private static void tell(ServerPlayer player, String what, Object... with) {
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.patrol.recruit." + what, with).withStyle(ChatFormatting.GOLD));
	}

	// ---------------------------------------------------------------- theirs

	static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || !ZFighterNpcs.villagers() || !server.overworld().isBrightOutside()) {
			return;
		}
		for (ServerPlayer player : server.overworld().players()) {
			if (!player.isSpectator() && player.getRandom().nextFloat() < CHANCE && comes(player)) {
				return;
			}
		}
	}

	/** A sergeant comes for somebody near {@code player}. False if there's nobody. */
	static boolean comes(ServerPlayer player) {
		ServerLevel level = player.level();
		PathfinderMob one = level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(LOOKS), mob -> mob instanceof AbstractVillager && mob.isAlive() && worthy(mob)
			&& level.canSeeSky(mob.blockPosition().above()) && !spokenFor(mob)).stream().min(Comparator.comparingDouble(player::distanceToSqr)).orElse(null);
		return one != null && ZFighterPatrol.arrive(level, one.blockPosition(), level.getRandom().nextInt(ZFighterPatrol.NAMES), ZFighterPatrol.Cause.ENLIST, one.getUUID(), STAY);
	}

	/** {@code man} has come for somebody: he walks up, says his piece, hears them out, and takes them up with him if they'll go. */
	static void enlists(ServerLevel level, PathfinderMob man, ZFighterPatrol.Visit visit, long now) {
		man.setTarget(null);
		PathfinderMob one = visit.target().map(level::getEntity).orElse(null) instanceof PathfinderMob mob && mob.isAlive() && man.distanceTo(mob) < SEEN ? mob : null;
		if (one == null) {
			man.setAttached(ZFighterPatrol.VISIT, visit.leaving(now + 100));
			return;
		}
		List<Long> said = man.getAttachedOrElse(SAID, List.of(0L, 0L));
		int at = said.get(0).intValue();
		if (at < 5 && man.distanceTo(one) > NEAR) {
			man.getNavigation().moveTo(one, 0.8);
			return;
		}
		if (at < 5) {
			man.getNavigation().stop();
			one.getNavigation().stop();
			man.getLookControl().setLookAt(one, 30.0F, 30.0F);
			one.getLookControl().setLookAt(man, 30.0F, 30.0F);
		}
		if (now < said.get(1)) {
			return;
		}
		switch (at) {
			case 0 -> ZFighterKingdoms.say(man, line("theirs.hello", man), COLOR, SEEN);
			case 1 -> ZFighterKingdoms.say(one, line("theirs.what", one), COLOR, SEEN);
			case 2 -> ZFighterKingdoms.say(man, line("theirs.asks", man), COLOR, SEEN);
			case 3 -> {
				boolean no = man.getRandom().nextFloat() < NO;
				ZFighterKingdoms.say(one, line(no ? "no" : "yes", one), COLOR, SEEN);
				if (no) {
					man.setAttached(ZFighterPatrol.VISIT, visit.leaving(now + 100));
					at = 9;
				}
			}
			case 4 -> ZFighterKingdoms.say(man, line("theirs.good", man), COLOR, SEEN);
			case 5 -> {
				// (off to the pod, side by side)
				var pod = net.minecraft.world.phys.Vec3.atBottomCenterOf(visit.pod());
				if (man.position().distanceTo(pod) > 4.0 || one.position().distanceTo(pod) > 5.0) {
					if (now < visit.leave() - 200) {
						man.getNavigation().moveTo(pod.x, pod.y, pod.z, 0.8);
						one.getNavigation().moveTo(pod.x, pod.y, pod.z, 0.8);
						return;
					}
				}
				joins(level, one, man.getName().getString());
				ZFighterPatrol.sent(man);
				return;
			}
			default -> {
				return;
			}
		}
		man.setAttached(SAID, List.of((long) at + 1, now + SPEAKS));
	}
}
