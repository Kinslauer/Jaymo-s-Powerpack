package com.jaymospowers.power.zfighter;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * A story fight (Andy's Z Fighter beat sheet, Z7 to Z10): a foe a quest sends against a fighter, from his arrival
 * ({@link ZFighterScenes#arrive}) and his words before it ({@link ZFighterWords}) to what's done with him after.
 * <ul>
 * <li><b>A bean at the last breath (Z7):</b> once a saga, when the fighter goes down in it with a friend near (a master,
 * or a companion of theirs), the friend runs in and presses a Hermit Bean into their hand: a short glance to them, the
 * fighter is up and whole, and the foe turns on the friend. No one near, nothing happens.</li>
 * <li><b>The downed foe (Z9):</b> he goes down, not dies, and that is the win. Then the choice is the fighter's: bring
 * him round (sneak and hold use, as anyone downed) and he thanks them and leaves; finish him (the execution); or walk
 * away and he picks himself up and limps off. Each is remembered ({@link ZFighterMemory}).</li>
 * <li><b>Word of it (Z8):</b> no line to the whole server. Townsfolk who saw it talk about it for a few days (Kingdoms'
 * town talk), the master hears and says so, a child plays at being the fighter and the folk round a master copy the
 * technique they last told a saga with.</li>
 * <li><b>The master watches (Z10):</b> a master who has taught the fighter much comes to watch from afar: as the foe
 * falls the fighter feels him (a sense glance toward him), and he says so when they next meet.</li>
 * </ul>
 */
public final class ZFighterStoryFight {
	/** On a story foe who has gone down (sagas leave him be when a step moves on). */
	public static final String FALLEN_TAG = "jaymospowers_story_fallen";
	/** A friend comes this far for the bean (blocks), and has this long to reach you (ticks). */
	static final double FRIEND_NEAR = 32.0, FRIEND_REACH = 2.4;
	static final int FRIEND_TICKS = 200;
	/** Left lying: he's taken as walked away from once you're this far, or this long has passed (ticks). */
	static final double WALKED_OFF = 48.0;
	static final int LEFT_TICKS = 20 * 60 * 3;
	/** A spared or left foe walks off for this long, then is gone (ticks). */
	static final int LEAVING_TICKS = 200;
	/** A watching master can be this far off (blocks). */
	static final double WATCHER_FAR = 160.0;
	/** Children and pupils: how often a fighter with fresh news is looked for (ticks), how near, and the wait after one plays. */
	static final int PLAY_EVERY = 400, PLAY_GAP = 20 * 120;
	static final double PLAY_NEAR = 16.0;
	static final int CHILD_LINES = 3, PUPIL_LINES = 2, TALK_LINES = 3;

	/** Told when a story foe goes down (or backs down): the win. Sagas count it. */
	public static final List<BiConsumer<ServerPlayer, LivingEntity>> FELL = new ArrayList<>();

	private static final class Fight {
		final UUID player;
		final LivingEntity foe;
		final String key;
		final int story;
		boolean fallen, leaving;
		@Nullable String outcome;
		long since;
		@Nullable Mob friend;
		long friendUntil;

		Fight(UUID player, LivingEntity foe, String key, int story) {
			this.player = player;
			this.foe = foe;
			this.key = key;
			this.story = story;
		}
	}

	private static final Map<UUID, Fight> FIGHTS = new HashMap<>();
	private static final Map<UUID, Long> PLAYED = new HashMap<>();

	private ZFighterStoryFight() {
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(ZFighterStoryFight::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			Fight fight = FIGHTS.get(entity.getUUID());
			if (fight != null && fight.outcome == null && entity.level() instanceof ServerLevel level) {
				ServerPlayer player = level.getServer().getPlayerList().getPlayer(fight.player);
				if (player != null) {
					outcome(player, fight, ZFighterMemory.KILLED);
				}
				FIGHTS.remove(entity.getUUID());
			}
		});
		Downed.BROUGHT_ROUND_LISTENERS.add((player, body) -> {
			Fight fight = FIGHTS.get(body.getUUID());
			if (fight != null && fight.fallen && fight.outcome == null) {
				outcome(player, fight, ZFighterMemory.SPARED);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			FIGHTS.clear();
			PLAYED.clear();
		});
	}

	/**
	 * {@code foe} comes for {@code player} in a story ({@code story}: the saga's index, for the once-a-saga bean): he
	 * arrives by {@code entrance} named {@code name}, says his words as the foe {@code key} ({@code grievance}: see
	 * {@link ZFighterWords#begin}), and the fight runs from there.
	 */
	public static void begin(ServerPlayer player, LivingEntity foe, String key, Component name, ZFighterScenes.Entrance entrance, int story,
			@Nullable String grievance) {
		Fight fight = new Fight(player.getUUID(), foe, key, story);
		FIGHTS.put(foe.getUUID(), fight);
		ZFighterScenes.arrive(player, foe, name, entrance);
		ZFighterWords.begin(player, foe, key, grievance, how -> {
			if (ZFighterWords.HOME.equals(how) && foe instanceof Mob mob) {
				// (H3) he gave the fight up: he walks home with you, and the step is done when he meets the master
				FIGHTS.remove(foe.getUUID());
				ZFighterCrown.follow(player, mob);
				return;
			}
			if (!ZFighterWords.FIGHT.equals(how) && !fight.fallen) {
				// no blow struck: he gave the day up; that is the win, and he goes
				fight.fallen = true;
				fight.outcome = how;
				fight.since = foe.level().getGameTime();
				fight.leaving = true;
				foe.addTag(FALLEN_TAG);
				for (BiConsumer<ServerPlayer, LivingEntity> listener : FELL) {
					listener.accept(player, foe);
				}
				leave(foe, player);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		Iterator<Fight> it = FIGHTS.values().iterator();
		while (it.hasNext()) {
			Fight fight = it.next();
			LivingEntity foe = fight.foe;
			ServerPlayer player = server.getPlayerList().getPlayer(fight.player);
			if (foe.isRemoved() || player == null) {
				it.remove();
				continue;
			}
			ServerLevel level = (ServerLevel)foe.level();
			long now = level.getGameTime();
			if (fight.outcome != null) {
				// spared or left: once he's up he walks off, and is gone
				if (foe instanceof Mob mob) {
					mob.setTarget(null);
				}
				if (Downed.isDowned(foe)) {
					continue;
				}
				if (!fight.leaving) {
					fight.leaving = true;
					fight.since = now;
					leave(foe, player);
				} else if (now - fight.since > LEAVING_TICKS) {
					level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, foe.getX(), foe.getY() + 0.8, foe.getZ(), 10, 0.3, 0.5, 0.3, 0.02);
					foe.discard();
					it.remove();
				}
				continue;
			}
			if (!fight.fallen) {
				if (Downed.isDowned(foe)) {
					fall(player, fight);
				} else {
					bean(player, fight, level, now);
				}
				continue;
			}
			// down and waiting on the fighter's choice
			if (foe instanceof Mob mob) {
				mob.setTarget(null);
			}
			if (!Downed.isDowned(foe) && foe.isAlive()) {
				// he got himself up: walked away from
				outcome(player, fight, ZFighterMemory.LEFT);
			} else if (player.level() != level || player.distanceToSqr(foe) > WALKED_OFF * WALKED_OFF || now - fight.since > LEFT_TICKS) {
				// (he stays down where he fell, by the rule, until he comes to; the choice is made)
				fight.outcome = ZFighterMemory.LEFT;
				ZFighterMemory.foe(player, fight.key, ZFighterMemory.LEFT);
				told(player, fight, ZFighterMemory.LEFT);
				fight.since = now;
			}
		}
		if (server.overworld().getGameTime() % PLAY_EVERY == 0) {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				play(player);
			}
		}
	}

	/** He's down: that's the win. A watching master is felt. */
	private static void fall(ServerPlayer player, Fight fight) {
		fight.fallen = true;
		fight.since = player.level().getGameTime();
		fight.foe.addTag(FALLEN_TAG);
		if (fight.foe instanceof Mob mob) {
			mob.setTarget(null);
		}
		for (BiConsumer<ServerPlayer, LivingEntity> listener : FELL) {
			listener.accept(player, fight.foe);
		}
		UUID watcher = ZFighterMemory.watcher(player);
		Entity master = watcher == null ? null : player.level().getEntity(watcher);
		if (master != null && master.isAlive() && master.distanceToSqr(player) <= WATCHER_FAR * WATCHER_FAR) {
			ZFighterScenes.sense(player, master.getEyePosition(), 0.5F, false);
			ZFighterMemory.watched(player, true);
		}
	}

	/** The fighter chose (or the foe died): remembered, talked of, and a spared foe thanks them and goes. */
	private static void outcome(ServerPlayer player, Fight fight, String outcome) {
		fight.outcome = outcome;
		fight.since = player.level().getGameTime();
		ZFighterMemory.foe(player, fight.key, outcome);
		told(player, fight, outcome);
		if ("hollow".equals(fight.key)) {
			// (H5) the crown cracked, or drunk dark by the ward
			ZFighterCrown.ended(player, fight.foe, outcome);
		}
		if (!ZFighterMemory.KILLED.equals(outcome)) {
			String own = "words.jaymospowers." + fight.key + "." + outcome;
			Component line = Component.translatable(net.minecraft.locale.Language.getInstance().has(own) ? own : "words.jaymospowers.foe." + outcome);
			if (!ZFighterKingdoms.say(fight.foe, line, 0xFFD966, 24.0)) {
				player.sendOverlayMessage(Component.translatable("words.jaymospowers.said", fight.foe.getDisplayName(), line));
			}
			if (!Downed.isDowned(fight.foe)) {
				fight.leaving = true;
				leave(fight.foe, player);
			}
		}
	}

	/** The townsfolk who saw it talk of it. */
	private static void told(ServerPlayer player, Fight fight, String outcome) {
		List<Component> lines = new ArrayList<>();
		int pick = player.getRandom().nextInt(TALK_LINES);
		lines.add(Component.translatable("town.jaymospowers.zfighter." + outcome + "." + pick, player.getDisplayName(), fight.foe.getDisplayName()));
		ZFighterKingdoms.fightSeen(player, fight.foe.blockPosition(), lines);
	}

	/** He goes: away from the fighter, at a walk. */
	private static void leave(LivingEntity foe, ServerPlayer player) {
		if (foe instanceof PathfinderMob mob) {
			Vec3 away = foe.position().subtract(player.position()).horizontal();
			away = away.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			Vec3 to = foe.position().add(away.scale(24.0));
			mob.setTarget(null);
			mob.getNavigation().moveTo(to.x, to.y, to.z, 0.8);
		}
	}

	// ---- the bean ---------------------------------------------------------------------------------------------------

	/** Down in a story fight with a friend near: once a saga, the friend runs in with a bean. */
	private static void bean(ServerPlayer player, Fight fight, ServerLevel level, long now) {
		if (fight.friend != null) {
			Mob friend = fight.friend;
			if (!friend.isAlive() || !Downed.isDowned(player) || now > fight.friendUntil) {
				fight.friend = null;
				return;
			}
			if (friend.distanceTo(player) > FRIEND_REACH) {
				if (now % 10 == 0) {
					friend.getNavigation().moveTo(player, 1.4);
				}
				return;
			}
			// pressed into your hand: up and whole
			friend.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
			Downed.getUp(level, player);
			ItemStack bean = new ItemStack(ZFighterItems.HERMIT_BEAN);
			bean.getItem().finishUsingItem(bean, level, player);
			if (fight.foe instanceof Mob mob) {
				mob.setTarget(friend);
			}
			ZFighterScenes.glance(player, friend);
			fight.friend = null;
			return;
		}
		if (!Downed.isDowned(player) || fight.story < 0 || ZFighterMemory.beanStory(player) == fight.story) {
			return;
		}
		Mob friend = friend(player);
		if (friend != null) {
			ZFighterMemory.beanGiven(player, fight.story);
			fight.friend = friend;
			fight.friendUntil = now + FRIEND_TICKS;
			friend.getNavigation().moveTo(player, 1.4);
			ZFighterScenes.glance(player, friend);
		}
	}

	/** A friend who could truly be there: a master near, or a companion of theirs. */
	private static @Nullable Mob friend(ServerPlayer player) {
		Mob best = null;
		double bestDistance = Double.MAX_VALUE;
		for (Mob mob : player.level().getEntitiesOfClass(Mob.class, player.getBoundingBox().inflate(FRIEND_NEAR), e -> e.isAlive() && !Downed.isDowned(e))) {
			boolean master = mob.entityTags().contains(ZFighterMasters.TAG) || mob.entityTags().contains(ZFighterMasters.DARK_TAG);
			boolean companion = mob instanceof OwnableEntity owned && !(mob instanceof Animal) && player.equals(owned.getOwner());
			double d = mob.distanceToSqr(player);
			if ((master || companion) && d < bestDistance) {
				best = mob;
				bestDistance = d;
			}
		}
		return best;
	}

	// ---- word of it ---------------------------------------------------------------------------------------------------

	/** A fighter with fresh news: a child plays at being them, and the folk round a master copy their technique. */
	private static void play(ServerPlayer player) {
		if (ZFighterMemory.freshDeed(player) == null || player.isSpectator()) {
			return;
		}
		ServerLevel level = player.level();
		long now = level.getGameTime();
		if (now - PLAYED.getOrDefault(player.getUUID(), Long.MIN_VALUE / 2) < PLAY_GAP) {
			return;
		}
		List<Villager> near = level.getEntitiesOfClass(Villager.class, player.getBoundingBox().inflate(PLAY_NEAR),
			v -> v.isAlive() && !v.isSleeping() && v.hasLineOfSight(player) && !Downed.isDowned(v));
		for (Villager v : near) {
			if (v.isBaby()) {
				// a child plays at being you: your name shouted, a pretend blast from small hands
				PLAYED.put(player.getUUID(), now);
				v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
				Vec3 hands = v.getEyePosition().add(v.getLookAngle().scale(0.5)).add(0.0, -0.3, 0.0);
				level.sendParticles(MagicFx.mote(0xBFE6FF, 0.4F), hands.x, hands.y, hands.z, 6, 0.15, 0.1, 0.15, 0.02);
				Component line = Component.translatable("words.jaymospowers.child." + player.getRandom().nextInt(CHILD_LINES), player.getDisplayName());
				ZFighterKingdoms.say(v, line, 0xFFFFFF, PLAY_NEAR);
				return;
			}
		}
		int technique = ZFighterMemory.bestTechnique(player);
		if (technique < 0) {
			return;
		}
		for (LivingEntity master : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(PLAY_NEAR),
			e -> e.isAlive() && e.entityTags().contains(ZFighterMasters.TAG))) {
			for (Villager v : near) {
				if (v != master && !v.isBaby() && v.distanceToSqr(master) <= 64.0) {
					// a pupil of his tries your technique in his sparring
					PLAYED.put(player.getUUID(), now);
					v.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
					Vec3 front = v.position().add(v.getLookAngle().horizontal().scale(1.2)).add(0.0, 1.0, 0.0);
					MagicFx.ring(level, front, 0.8F, 0xBFE6FF);
					level.playSound(null, v.getX(), v.getY(), v.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST.value(), SoundSource.NEUTRAL, 0.4F, 1.6F);
					Component line = Component.translatable("words.jaymospowers.pupil." + player.getRandom().nextInt(PUPIL_LINES), player.getDisplayName(),
						Component.translatable(ZFighterLineage.techniqueKey(player, technique)));
					ZFighterKingdoms.say(v, line, 0xFFFFFF, PLAY_NEAR);
					return;
				}
			}
		}
	}

	/** Whether {@code foe} is a story foe still in his fight (not yet down). */
	public static boolean fighting(LivingEntity foe) {
		Fight fight = FIGHTS.get(foe.getUUID());
		return fight != null && !fight.fallen;
	}
}
