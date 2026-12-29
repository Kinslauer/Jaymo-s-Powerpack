package com.jaymospowers.power.zfighter.incursion;

import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.gifted.Gifted;
import com.jaymospowers.core.wounds.Karma;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import com.jaymospowers.power.zfighter.ZFighterSpace;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * They have the same plan as you (Andy's pick: "their heroes come down to break your world first"). On the last day one of a
 * living world's champions ({@link Parley}) comes down by the {@link StarGun star gun} with a charge, sets it, and stands over it for
 * {@link #FUSE}. They aren't wicked, and take nobody on who leaves them be. They can be talked round, if nobody has been breaking
 * their world, or by somebody who has carried people off it or is known to be just; or beaten, and then they give it up. If it goes
 * off, the gun is gone for the rest of this fall, and so is the time it had bought ({@link StarGun.Gun#bought}).
 * <p>
 * It comes once in a fall, only while the gun stands with somebody near it, and never from a world there's a deal with. Without
 * Kingdoms and MCA it doesn't come at all.
 */
public final class Charge {
	// ---- tuning ----
	/** How long it burns once it's set (ticks). */
	static final int FUSE = 3600;
	/** They come once somebody is this near the gun, down from this high, this far off it (blocks). */
	private static final double WITHIN = 96.0, LEAST = 14.0, MOST = 24.0;
	private static final int DROP = 26;
	/** They set it this near the gun, and get this long to walk there (ticks). */
	private static final double SETS = 4.0;
	private static final int WALKS = 700;
	/** What they can take, what they hit for, and with how much left they give up. */
	static final double HEALTH = 300.0;
	private static final float BLOW = 6.0F, YIELDS = 0.25F;
	/** They keep after whoever struck them this far (blocks). */
	private static final double KEEPS = 40.0;
	/** The gun's lost time is never taken past this much left (ticks of play). */
	static final int LEAVES = 6000;
	/** This much broken, and they've seen what you mean by it (share). */
	static final float SEEN_BREAKING = 0.05F;
	/** Toward the prize, for whoever sends them home. */
	private static final float DEED = 0.1F;
	private static final int EVERY = 5, LOOKS = 100, TELLS = 600, GOES = 60, LINES = 3, COLOR = 0xFFE8F0FF, LIGHT = 0xFFB070;

	/** On whoever has come with it. */
	public static final String TAG = "jaymospowers_falling_charge";
	private static final String K = "talk.jaymospowers.charge.";

	/** One who's down here with it. */
	private static final class Run {
		final int world, index;
		final PathfinderMob mob;
		final BlockPos gun;
		@Nullable Vec3 set;
		int left = FUSE, walked, going = -1;
		@Nullable UUID foe;
		final Set<UUID> refused = new HashSet<>();

		Run(int world, int index, PathfinderMob mob, BlockPos gun) {
			this.world = world;
			this.index = index;
			this.mob = mob;
			this.gun = gun;
		}
	}

	private static final Map<Integer, Run> RUNS = new HashMap<>();
	/** Left over from before a restart. */
	private static final List<Entity> STALE = new ArrayList<>();

	private Charge() {
	}

	static void init() {
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (source.getEntity() instanceof ServerPlayer player && of(entity) instanceof Run run && run.going < 0) {
				struck(player, run);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && of(entity) == null) {
				STALE.add(entity);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			RUNS.clear();
			STALE.clear();
		});
	}

	private static @Nullable Run of(Entity entity) {
		for (Run run : RUNS.values()) {
			if (run.mob == entity) {
				return run;
			}
		}
		return null;
	}

	/** Whether champion {@code index} of the one falling on {@code world} is down here with it. */
	static boolean away(int world, int index) {
		Run run = RUNS.get(world);
		return run != null && run.index == index;
	}

	// ---------------------------------------------------------------- its tick

	static void tick(MinecraftServer server) {
		List.copyOf(STALE).forEach(Entity::discard);
		STALE.clear();
		int now = server.getTickCount();
		if (now % EVERY != 0) {
			return;
		}
		for (Run run : List.copyOf(RUNS.values())) {
			if (step(server, run, now)) {
				RUNS.remove(run.world);
			}
		}
		if (now % LOOKS == 0) {
			for (Falls.Fall fall : Falls.all(server)) {
				if (due(fall) && !RUNS.containsKey(fall.state().target())) {
					comes(server, fall);
				}
			}
		}
	}

	/** Whether one could come from {@code fall}: a living world on its last day that has sent nobody yet, has no deal with you, and has a champion left. */
	static boolean due(Falls.Fall fall) {
		int deal = fall.talks().deal();
		return fall.state().what() == Incursion.Kind.LIVING && fall.state().near() >= Upfall.Stage.FOLK.from() && !fall.talks().sent()
			&& (deal == Parley.QUIET || deal == Parley.FIGHT) && !fall.site().open();
	}

	/** One comes down by the gun on the world {@code fall} is over, if it stands and somebody is near it. */
	static boolean comes(MinecraftServer server, Falls.Fall fall) {
		int world = fall.state().target();
		ServerLevel level = Incursion.level(server, world);
		StarGun.Gun gun = StarGun.of(server, world);
		if (level == null || gun == null || gun.hull() <= 0.0F || !level.isLoaded(gun.at())
			|| level.getNearestPlayer(gun.at().getX(), gun.at().getY(), gun.at().getZ(), WITHIN, e -> e.isAlive() && !e.isSpectator()) == null) {
			return false;
		}
		BlockPos spot = spot(level, Vec3.atCenterOf(gun.at()), LEAST, MOST);
		int index = Parley.spare(fall);
		if (spot == null || index < 0) {
			return false;
		}
		PathfinderMob mob = Parley.person(level, fall, index, Vec3.atBottomCenterOf(spot).add(0.0, DROP, 0.0), Landing.called(fall, index));
		if (mob == null) {
			return false;
		}
		Parley.stout(mob, HEALTH);
		Gifted.give(mob, Landing.gift(fall, index), Gifted.BOLD, true, true);
		mob.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400, 0, false, false));
		begin(server, world, index, mob, gun.at());
		level.playSound(null, spot.getX(), spot.getY() + 12.0, spot.getZ(), SoundEvents.RAID_HORN.value(), SoundSource.NEUTRAL, 24.0F, 1.2F);
		say(mob, "comes");
		return true;
	}

	/** Open ground {@code least} to {@code most} from {@code at}, or null. */
	static @Nullable BlockPos spot(ServerLevel level, Vec3 at, double least, double most) {
		RandomSource random = level.getRandom();
		for (int i = 0; i < 16; i++) {
			double a = random.nextDouble() * Math.PI * 2.0, r = Mth.lerp(random.nextDouble(), least, most);
			int x = Mth.floor(at.x + Math.cos(a) * r), z = Mth.floor(at.z + Math.sin(a) * r);
			BlockPos spot = level.hasChunk(x >> 4, z >> 4) ? ZFighterSpace.surface(level, x, z) : null;
			if (spot != null && level.canSeeSky(spot) && Math.abs(spot.getY() - at.y) < 12.0) {
				return spot;
			}
		}
		return null;
	}

	/** {@code mob} is champion {@code index} of the one falling on {@code world}, come for the gun at {@code gun}. */
	static void begin(MinecraftServer server, int world, int index, PathfinderMob mob, BlockPos gun) {
		mob.addTag(TAG);
		Falls.Fall fall = Falls.on(server, world);
		if (fall != null) {
			Parley.away(fall, index, mob);
		}
		RUNS.put(world, new Run(world, index, mob, gun));
	}

	/** The one who's come for {@code world}'s gun gets on with it for {@link #EVERY} ticks. */
	static void step(MinecraftServer server, int world) {
		Run run = RUNS.get(world);
		if (run != null && step(server, run, server.getTickCount())) {
			RUNS.remove(world);
		}
	}

	/** How long the one set for {@code world}'s gun has left (ticks), {@link #FUSE} before it's set, or -1: nobody has come. */
	static int left(int world) {
		Run run = RUNS.get(world);
		return run == null ? -1 : run.left;
	}

	/** Burns {@code ticks} off what the one at {@code world}'s gun has left. */
	static void burn(int world, int ticks) {
		Run run = RUNS.get(world);
		if (run != null) {
			run.left = Math.max(0, run.left - ticks);
		}
	}

	/** A moment of one; true once it's done with. */
	private static boolean step(MinecraftServer server, Run run, int now) {
		PathfinderMob mob = run.mob;
		if (!(mob.level() instanceof ServerLevel level)) {
			return true;
		}
		Falls.Fall fall = Falls.on(server, run.world);
		if (mob.isDeadOrDying()) {
			// nobody else can set it off, and their world has one fewer to hold its heart
			Landing.fallen(server, run.world, run.index);
			sent(server, run.world);
			fizzles(level, run);
			return true;
		}
		if (mob.isRemoved()) {
			// (out of sight with the ground they stood on: they'll come again)
			return true;
		}
		if (fall == null) {
			Parley.off(mob);
			return true;
		}
		if (run.going >= 0) {
			run.going -= EVERY;
			if (run.going < 0) {
				Parley.off(mob);
				return true;
			}
			mob.getNavigation().stop();
			return false;
		}
		int deal = fall.talks().deal();
		if (deal != Parley.QUIET && deal != Parley.FIGHT) {
			// (there's a deal up there since)
			home(server, run, "called");
			return false;
		}
		if (mob.getHealth() <= mob.getMaxHealth() * YIELDS) {
			if (run.foe != null) {
				Blows.remember(server, run.world, server.getPlayerList().getPlayer(run.foe), DEED);
			}
			home(server, run, "yields");
			return false;
		}
		StarGun.Gun gun = StarGun.of(server, run.world);
		if (gun == null || !gun.at().equals(run.gun)) {
			// (it's been taken down already)
			home(server, run, "gone");
			return false;
		}
		if (run.set != null && burns(server, level, run, now)) {
			return true;
		}
		ServerPlayer foe = run.foe == null ? null : server.getPlayerList().getPlayer(run.foe);
		if (foe != null && foe.isAlive() && !foe.isSpectator() && !foe.isCreative() && foe.level() == level && foe.distanceTo(mob) < KEEPS) {
			Parley.fight(level, mob, foe, BLOW);
			return false;
		}
		run.foe = null;
		mob.setTarget(null);
		if (run.set == null) {
			walks(level, run);
		} else if (mob.position().distanceTo(run.set) > 6.0) {
			mob.getNavigation().moveTo(run.set.x, run.set.y, run.set.z, 1.0);
		} else {
			mob.getNavigation().stop();
			if (level.getNearestPlayer(mob, 16.0) instanceof ServerPlayer near) {
				mob.getLookControl().setLookAt(near, 30.0F, 30.0F);
			}
		}
		return false;
	}

	private static void walks(ServerLevel level, Run run) {
		PathfinderMob mob = run.mob;
		Vec3 gun = Vec3.atBottomCenterOf(run.gun);
		run.walked += EVERY;
		if (mob.position().distanceTo(gun) > SETS) {
			if (run.walked < WALKS) {
				mob.getNavigation().moveTo(gun.x, gun.y, gun.z, 1.1);
				return;
			}
			// (something's in the way: over it)
			BlockPos over = spot(level, gun, 2.0, SETS);
			Vec3 to = over == null ? gun.add(0.0, 2.0, 0.0) : Vec3.atBottomCenterOf(over);
			mob.teleportTo(to.x, to.y, to.z);
		}
		run.set = mob.position();
		mob.getNavigation().stop();
		level.playSound(null, run.gun, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.HOSTILE, 3.0F, 0.7F);
		say(mob, "sets");
		tells(level, run);
	}

	/** Whoever's near is shown how long it has. */
	private static void tells(ServerLevel level, Run run) {
		for (ServerPlayer player : level.players()) {
			if (player.position().distanceTo(run.set) < WITHIN) {
				player.sendOverlayMessage(Component.translatable("message.jaymospowers.star_gun.charge", run.left / 20));
			}
		}
	}

	/** It burns down, quicker and quicker; true once it has gone off. */
	private static boolean burns(MinecraftServer server, ServerLevel level, Run run, int now) {
		run.left -= EVERY;
		Vec3 at = run.set.add(0.0, 0.6, 0.0);
		float gone = 1.0F - Math.max(0, run.left) / (float) FUSE;
		if (run.left > 0) {
			if (run.left % TELLS == 0) {
				tells(level, run);
			}
			if (now % 10 == 0) {
				MagicFx.orb(level, at, Mth.lerp(gone, 0.3F, 0.9F), LIGHT, 14);
			}
			if (now % (gone > 0.9F ? 5 : gone > 0.6F ? 10 : 20) == 0) {
				level.playSound(null, at.x, at.y, at.z, SoundEvents.RESPAWN_ANCHOR_AMBIENT, SoundSource.HOSTILE, 1.5F, 0.8F + gone);
			}
			return false;
		}
		say(run.mob, "off");
		Parley.off(run.mob);
		MagicFx.blast(level, at.x, at.y, at.z, 7.0F, LIGHT);
		level.explode(null, at.x, at.y, at.z, 4.0F, Level.ExplosionInteraction.NONE);
		goesOff(server, run.world);
		return true;
	}

	/** The gun on {@code world} is gone, and the time it had bought with it. */
	static void goesOff(MinecraftServer server, int world) {
		sent(server, world);
		double bought = StarGun.lost(server, world);
		Incursion.State state = Incursion.state(server, world);
		if (state.on()) {
			double least = Math.min(state.gap(), Incursion.PACE * LEAVES);
			Incursion.set(server, state.at(Math.max(least, state.gap() - bought)));
		}
	}

	private static void sent(MinecraftServer server, int world) {
		Falls.change(server, world, f -> f.with(f.talks().sent(true)));
	}

	private static void fizzles(ServerLevel level, Run run) {
		if (run.set != null) {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, run.set.x, run.set.y + 0.6, run.set.z, 30, 0.3, 0.3, 0.3, 0.02);
			level.playSound(null, run.set.x, run.set.y, run.set.z, SoundEvents.FIRE_EXTINGUISH, SoundSource.HOSTILE, 2.0F, 0.7F);
		}
	}

	/** They take it up again and go, saying {@code line} (null: they've said it). */
	private static void home(MinecraftServer server, Run run, @Nullable String line) {
		sent(server, run.world);
		run.going = GOES;
		run.foe = null;
		run.mob.setTarget(null);
		run.mob.getNavigation().stop();
		if (run.mob.level() instanceof ServerLevel level) {
			fizzles(level, run);
		}
		if (line != null) {
			say(run.mob, line);
		}
	}

	private static void struck(ServerPlayer player, Run run) {
		Parley.met(player, run.world, run.index);
		if (run.foe == null) {
			say(run.mob, "struck");
		}
		run.foe = player.getUUID();
	}

	private static void say(PathfinderMob mob, String what) {
		ZFighterKingdoms.say(mob, Component.translatable(K + what + "." + mob.getRandom().nextInt(LINES)), COLOR, WITHIN + DROP);
	}

	// ---------------------------------------------------------------- talking them round

	/**
	 * Whether they'd believe {@code player} means their world no harm: nobody has been breaking it or fighting them on it, or the
	 * player has carried people off it, or is known to be just.
	 */
	static boolean believes(Falls.Fall fall, ServerPlayer player) {
		return fall.talks().deal() != Parley.FIGHT && fall.state().cracked() < SEEN_BREAKING || fall.ferried().getOrDefault(player.getUUID(), 0.0F) > 0.0F || Karma.of(player) >= Karma.JUST;
	}

	/** {@code player} talks to whoever has come for the gun. False if {@code npc} isn't them. */
	public static boolean talk(ServerPlayer player, LivingEntity npc) {
		Run run = of(npc);
		if (run == null) {
			return false;
		}
		Parley.met(player, run.world, run.index);
		List<ZFighterNpcs.Option> options = new ArrayList<>();
		String line = run.going >= 0 ? "going" : run.foe != null ? "busy" : run.refused.contains(player.getUUID()) ? "refused" : "asks";
		if (line.equals("asks")) {
			if (Parley.quiet(player.level().getServer(), run.world)) {
				options.add(ZFighterNpcs.Option.of(K + "opt.push", true, () -> argue(player, run, true)));
			}
			options.add(ZFighterNpcs.Option.of(K + "opt.gun", true, () -> argue(player, run, false)));
		}
		if (run.going < 0 && run.foe == null) {
			options.add(ZFighterNpcs.Option.of(K + "opt.fight", true, () -> {
				if (RUNS.get(run.world) == run && run.going < 0) {
					struck(player, run);
				}
			}));
		}
		ZFighterNpcs.ask(player, npc, words(npc, line), options);
		return true;
	}

	private static Component words(LivingEntity npc, String line) {
		return Component.translatable(K + line + "." + npc.getRandom().nextInt(LINES));
	}

	/** {@code player} tells them it needn't be done: by pushing together, or that the gun never hurt anybody. */
	private static void argue(ServerPlayer player, Run run, boolean together) {
		if (RUNS.get(run.world) == run && run.going < 0 && run.foe == null) {
			ZFighterNpcs.ask(player, run.mob, words(run.mob, argued(player, run.world, together) ? together ? "agreed" : "sees" : "refused"), List.of());
		}
	}

	/** Whether that sends the one who's come for {@code world}'s gun home. */
	static boolean argued(ServerPlayer player, int world, boolean together) {
		MinecraftServer server = player.level().getServer();
		Run run = RUNS.get(world);
		Falls.Fall fall = Falls.on(server, world);
		if (run == null || fall == null || !believes(fall, player)) {
			if (run != null) {
				run.refused.add(player.getUUID());
			}
			return false;
		}
		if (together) {
			Parley.agree(server, world, Parley.TOGETHER);
		}
		Blows.remember(server, world, player, DEED);
		home(server, run, null);
		return true;
	}
}
