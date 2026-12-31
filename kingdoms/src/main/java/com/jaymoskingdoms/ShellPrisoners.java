package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Let the prisoners out (Andy's pick, 2026-12-30): a town his drakes are down on is short of fighters, and somebody of its watch asks
 * whether you'd arm its jail. Whoever really is in its cells comes out ({@link Breakouts#release}), with others from its outlying lock-ups to
 * make up the number, and all of them on foot: up the cell stair, or in from the streets. They go for his drakes and the taken. Most stand till dawn and are pardoned: they stay, free. Some run when
 * nobody's looking. And one, some nights, turns on you. Begun and ended by Jaymo's Powers ({@code KingdomsThing}).
 */
public final class ShellPrisoners {
	// ---- tuning ----
	/** How many fight at the least and the most, how far off the one who asks may be, and how far they see. */
	private static final int LEAST = 4, MOST = 8;
	private static final double ASKER = 48.0, SEES = 44.0;
	/** Their fates: this many of a hundred run, and the chance that one of them turns. */
	private static final int RUN = 25;
	private static final float ONE_TURNS = 0.45F;
	/** When the runners go, and when the one shows himself (ticks, and this much more at random). */
	private static final int RUNS_AT = 700, TURNS_AT = 1100, SPREAD = 600, RUNNING = 240;
	/** Those from the outlying lock-ups come in from this far off (blocks), out of sight if they can. */
	private static final double FROM = 26.0, FROM_MOST = 42.0;
	private static final int TRIES = 12;
	/** How long somebody may take on the cell stair before the town's own way out is used (ticks), and how near the first to reach you speaks. */
	private static final int CLIMBS = 1800;
	private static final double SPEAKS = 9.0;
	private static final float BLOW = 6.0F;
	private static final int EVERY = 22;
	/** What the town thinks of you for each who stood, and for opening its cells to a man who turned. */
	private static final int THANKS = 2, BLAMES = 3;
	private static final String TAG = "jaymoskingdoms_shell_prisoner";

	private enum Fate {
		STANDS, RUNS, TURNS
	}

	private static final class One {
		final PathfinderMob mob;
		Fate fate;
		final long when;
		boolean shown;

		One(PathfinderMob mob, Fate fate, long when) {
			this.mob = mob;
			this.fate = fate;
			this.when = when;
		}
	}

	/** Somebody let out of a cell and still on the way up its stair. */
	private record Climber(PathfinderMob mob, Gaols.Gaol gaol, long since) {
	}

	private static final List<One> OUT = new ArrayList<>();
	private static final List<Climber> CLIMBING = new ArrayList<>();
	/** Which of them turns, counted as they join (-1: nobody), how many have joined, and whether one has spoken to you. */
	private static int turner = -1, joined;
	private static boolean spoke;
	private static ShellNightFolk.@Nullable Herald herald;
	private static @Nullable Faction town;
	private static @Nullable ServerPlayer opened;
	private static boolean refused;

	private ShellPrisoners() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity.entityTags().contains(TAG) && OUT.stream().noneMatch(one -> one.mob == entity)) {
				// (out when the server stopped: they've earned it)
				entity.removeTag(TAG);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> forget());
	}

	private static void forget() {
		OUT.clear();
		CLIMBING.clear();
		turner = -1;
		joined = 0;
		spoke = false;
		herald = null;
		town = null;
		opened = null;
		refused = false;
	}

	/** Called by Powers (reflection). */
	public static boolean begins(ServerLevel level, Vec3 at, int night) {
		forget();
		Faction f = Factions.at(level.getServer(), level, BlockPos.containing(at));
		if (f == null || !(level.getNearestPlayer(at.x, at.y, at.z, 96.0, e -> e instanceof Player p && !p.isSpectator() && p.isAlive()) instanceof ServerPlayer who)) {
			return false;
		}
		PathfinderMob asker = asker(level, who);
		if (asker == null) {
			return false;
		}
		town = f;
		int many = Math.min(MOST, LEAST + night / 2);
		herald = new ShellNightFolk.Herald(asker, who, p -> Menus.ask(p, asker, Introductions.called(p, asker), line("ask"), List.of(line("ask.more")), List.of(
			Menus.Choice.of(line("open"), by -> opens(level, by, f, many)),
			Menus.Choice.of(line("shut"), by -> {
				refused = true;
				ShellNightFolk.say(level, asker, by, "shell_prisoners.shut.answer", Speech.WHITE);
			}))));
		return true;
	}

	private static @Nullable PathfinderMob asker(ServerLevel level, ServerPlayer who) {
		return ShellNightFolk.nearest(level, who.position(), ASKER, 16.0, e -> e instanceof PathfinderMob mob && McaCompat.isGuard(mob) && !Downed.isDowned(mob) && !McaCompat.busy(mob)
			&& !mob.isSleeping()) instanceof PathfinderMob mob ? mob : null;
	}

	private static Component line(String key) {
		return Component.translatable("talk.jaymoskingdoms.shell_prisoners." + key);
	}

	/** The cells are open, and whoever's in them starts up the stair. */
	static void opens(ServerLevel level, ServerPlayer by, @Nullable Faction f, int many) {
		if (!OUT.isEmpty() || !CLIMBING.isEmpty()) {
			return;
		}
		opened = by;
		if (many > 2 && level.getRandom().nextFloat() < ONE_TURNS) {
			turner = level.getRandom().nextInt(many);
		}
		if (f != null) {
			for (Breakouts.Prisoner held : Breakouts.prisoners(level, f, by)) {
				if (held.crook() != null && OUT.size() + CLIMBING.size() < many) {
					comesUp(level, held.crook(), f, by);
				}
			}
		}
		for (int i = 0; i < many * 2 && OUT.size() + CLIMBING.size() < many; i++) {
			Vec3 at = outOfSight(level, by);
			PathfinderMob mob = at == null ? null : McaCompat.spawnGuard(level, at);
			if (mob != null) {
				// (the factory's guard, in a prisoner's clothes)
				for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND)) {
					mob.setItemSlot(slot, ItemStack.EMPTY);
				}
				mob.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
				joins(level, mob);
			}
		}
		level.playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 2.0F, 0.7F);
	}

	/** {@code crook}'s cell is opened and they come up its stair on foot. (A village's pit has no stair: up out of it the way anyone let go is.) */
	private static void comesUp(ServerLevel level, PathfinderMob crook, Faction f, ServerPlayer by) {
		Gaols.Gaol gaol = Gaols.known(level.getServer(), f.id());
		if (gaol == null || gaol.pit() || gaol.where(crook.position()) == Gaols.Where.ABOVE) {
			Breakouts.release(level, crook, f, by);
			joins(level, crook);
			return;
		}
		Breakouts.release(level, crook, f, by, true);
		CLIMBING.add(new Climber(crook, gaol, level.getGameTime()));
	}

	/** Those on the stair, a step on (once a second): at the top they're handed a blade like the rest. */
	private static void climbs(ServerLevel level) {
		for (Climber c : new ArrayList<>(CLIMBING)) {
			PathfinderMob mob = c.mob;
			if (!mob.isAlive() || mob.isRemoved()) {
				CLIMBING.remove(c);
				GaolStair.forget(mob);
				continue;
			}
			if (Downed.isDowned(mob) || GaolStair.climbing(mob)) {
				continue;
			}
			int cell = c.gaol.cellOf(mob.blockPosition());
			if (cell >= 0 && !level.getBlockState(c.gaol.door(cell)).getOptionalValue(DoorBlock.OPEN).orElse(true)) {
				// (it swings shut by itself behind them)
				Gaols.open(level, mob.blockPosition());
			}
			boolean up = GaolStair.go(level, c.gaol, mob, c.gaol.hatch(), Gaols.WALK);
			if (!up && level.getGameTime() - c.since > CLIMBS && !GaolStair.seen(level, c.gaol, mob, Vec3.atBottomCenterOf(c.gaol.hatch()))) {
				// (something's in the way down there, and nobody's looking)
				setsOut(level, c);
				up = true;
			}
			if (up) {
				CLIMBING.remove(c);
				GaolStair.forget(mob);
				joins(level, mob);
			}
		}
	}

	private static void setsOut(ServerLevel level, Climber c) {
		Vec3 top = Vec3.atBottomCenterOf(c.gaol.hatch());
		c.mob.getNavigation().stop();
		c.mob.teleportTo(top.x, top.y, top.z);
	}

	/** Ground in the streets round {@code by} that nobody can see, or the last tried if there's none. */
	private static @Nullable Vec3 outOfSight(ServerLevel level, ServerPlayer by) {
		Vec3 at = null;
		for (int i = 0; i < TRIES; i++) {
			Vec3 tried = ShellNightFolk.ground(level, by.position(), FROM, FROM_MOST);
			if (tried == null) {
				continue;
			}
			at = tried;
			Vec3 head = tried.add(0.0, 1.5, 0.0);
			if (level.players().stream().noneMatch(p -> !p.isSpectator() && p.isAlive() && p.distanceToSqr(tried) < GaolStair.SEES * GaolStair.SEES && GaolStair.clear(level, p, head))) {
				return tried;
			}
		}
		return at;
	}

	private static void joins(ServerLevel level, PathfinderMob mob) {
		mob.addTag(TAG);
		if (mob.getMainHandItem().isEmpty()) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.getRandom().nextInt(3) == 0 ? Items.IRON_AXE : Items.IRON_SWORD));
		}
		mob.setPersistenceRequired();
		Fate fate = joined++ == turner ? Fate.TURNS : level.getRandom().nextInt(100) < RUN ? Fate.RUNS : Fate.STANDS;
		OUT.add(new One(mob, fate, level.getGameTime() + (fate == Fate.RUNS ? RUNS_AT : TURNS_AT) + level.getRandom().nextInt(SPREAD)));
	}

	/** Called by Powers (reflection), every tick of it. */
	public static boolean tick(ServerLevel level) {
		if (OUT.isEmpty() && CLIMBING.isEmpty()) {
			return !refused && herald != null && herald.tick(level);
		}
		OUT.removeIf(one -> !one.mob.isAlive() || one.mob.isRemoved());
		long now = level.getGameTime();
		if (now % 20 == 0) {
			climbs(level);
		}
		for (One one : new ArrayList<>(OUT)) {
			PathfinderMob mob = one.mob;
			if (!spoke && opened != null && opened.level() == level && mob.distanceTo(opened) < SPEAKS) {
				spoke = true;
				ShellNightFolk.say(level, mob, opened, "shell_prisoners.out." + level.getRandom().nextInt(4), Speech.WHITE);
			}
			if (Downed.isDowned(mob)) {
				continue;
			}
			if (one.fate != Fate.STANDS && now >= one.when) {
				if (one.fate == Fate.RUNS) {
					runs(level, one, now);
				} else {
					turns(level, one);
				}
				continue;
			}
			LivingEntity foe = ShellNightFolk.nearest(level, mob.position(), SEES, 24.0, e -> ShellNightFolk.drake(e) || PowersCompat.reefTaken(e));
			if (foe != null) {
				ShellNightFolk.fights(level, mob, foe, BLOW, EVERY, 3.6);
			} else if (opened != null && mob.tickCount % 40 == 0 && mob.distanceTo(opened) > 12.0F && opened.level() == level) {
				mob.getNavigation().moveTo(opened, 1.0);
			}
		}
		return !OUT.isEmpty() || !CLIMBING.isEmpty();
	}

	private static void runs(ServerLevel level, One one, long now) {
		PathfinderMob mob = one.mob;
		if (!one.shown) {
			one.shown = true;
			ShellNightFolk.say(level, mob, opened, "shell_prisoners.runs." + level.getRandom().nextInt(2), Speech.WHITE);
		}
		if (mob.tickCount % 20 == 0) {
			Vec3 from = opened == null ? mob.position().add(1.0, 0.0, 0.0) : opened.position();
			Vec3 away = mob.position().subtract(from).multiply(1.0, 0.0, 1.0);
			away = away.lengthSqr() < 0.01 ? new Vec3(1.0, 0.0, 0.0) : away.normalize();
			mob.getNavigation().moveTo(mob.getX() + away.x * 14.0, mob.getY(), mob.getZ() + away.z * 14.0, 1.5);
		}
		if (now - one.when > RUNNING && mob.tickCount % 20 == 0 && level.players().stream().noneMatch(p -> !p.isSpectator() && p.isAlive()
			&& p.distanceToSqr(mob) < GaolStair.SEES * GaolStair.SEES && p.hasLineOfSight(mob))) {
			// (out of everyone's sight: away over the hills)
			OUT.remove(one);
			McaCompat.vanish(mob);
		}
	}

	private static void turns(ServerLevel level, One one) {
		if (opened == null || opened.level() != level || !opened.isAlive() || opened.isSpectator() || Downed.isDowned(opened)) {
			return;
		}
		if (!one.shown) {
			one.shown = true;
			ShellNightFolk.say(level, one.mob, opened, "shell_prisoners.turns." + level.getRandom().nextInt(2), Speech.RED);
			if (town != null) {
				Reputation.change(opened, town, -BLAMES);
			}
		}
		ShellNightFolk.fights(level, one.mob, opened, BLOW, EVERY, 2.8);
	}

	/** Called by Powers (reflection): it's day, or the sky's open. Whoever stood is pardoned, and whoever turned is gone. */
	public static void ends(ServerLevel level) {
		boolean told = false;
		for (Climber c : CLIMBING) {
			// (still on the stair at dawn: free, and up it)
			GaolStair.forget(c.mob);
			if (c.mob.isAlive() && !c.mob.isRemoved()) {
				setsOut(level, c);
			}
		}
		for (One one : OUT) {
			if (!one.mob.isAlive() || one.mob.isRemoved()) {
				continue;
			}
			one.mob.removeTag(TAG);
			if (one.fate == Fate.TURNS && one.shown || one.fate == Fate.RUNS) {
				one.mob.discard();
				continue;
			}
			one.mob.setTarget(null);
			one.mob.heal(one.mob.getMaxHealth());
			if (opened != null && town != null) {
				Reputation.change(opened, town, THANKS);
			}
			if (!told) {
				told = true;
				ShellNightFolk.say(level, one.mob, opened, "shell_prisoners.pardoned." + level.getRandom().nextInt(3), Speech.GOLD);
			}
		}
		forget();
	}

	/** Called by Powers (reflection): they're out, so his drakes come for them. */
	public static boolean fighting() {
		return !OUT.isEmpty();
	}

	/** (For the tests.) */
	static int out() {
		return OUT.size();
	}
}
