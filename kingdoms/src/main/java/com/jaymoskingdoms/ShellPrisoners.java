package com.jaymoskingdoms;

import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Let the prisoners out (Andy's pick, 2026-12-30): a town his drakes are down on is short of fighters, and somebody of its watch asks
 * whether you'd arm its jail. Whoever really is in its cells comes out ({@link Breakouts#release}), with others from its outlying lock-ups to
 * make up the number, and they go for his drakes and the taken. Most stand till dawn and are pardoned: they stay, free. Some run when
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

	private static final List<One> OUT = new ArrayList<>();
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

	/** The cells are open. */
	static void opens(ServerLevel level, ServerPlayer by, @Nullable Faction f, int many) {
		if (!OUT.isEmpty()) {
			return;
		}
		opened = by;
		if (f != null) {
			for (Breakouts.Prisoner held : Breakouts.prisoners(level, f, by)) {
				if (held.crook() != null && OUT.size() < many) {
					Breakouts.release(level, held.crook(), f, by);
					Vec3 at = ShellNightFolk.ground(level, by.position(), 4.0, 9.0);
					if (at != null) {
						held.crook().teleportTo(at.x, at.y, at.z);
						joins(level, held.crook());
					}
				}
			}
		}
		for (int i = 0; i < many * 2 && OUT.size() < many; i++) {
			Vec3 at = ShellNightFolk.ground(level, by.position(), 5.0, 12.0);
			PathfinderMob mob = at == null ? null : McaCompat.spawnGuard(level, at);
			if (mob != null) {
				joins(level, mob);
			}
		}
		if (OUT.size() > 2 && level.getRandom().nextFloat() < ONE_TURNS) {
			OUT.get(level.getRandom().nextInt(OUT.size())).fate = Fate.TURNS;
		}
		level.playSound(null, by.getX(), by.getY(), by.getZ(), SoundEvents.IRON_DOOR_OPEN, SoundSource.NEUTRAL, 2.0F, 0.7F);
		if (!OUT.isEmpty()) {
			ShellNightFolk.say(level, OUT.getFirst().mob, by, "shell_prisoners.out." + level.getRandom().nextInt(4), Speech.WHITE);
		}
	}

	private static void joins(ServerLevel level, PathfinderMob mob) {
		mob.addTag(TAG);
		for (EquipmentSlot slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.OFFHAND)) {
			mob.setItemSlot(slot, ItemStack.EMPTY);
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(level.getRandom().nextInt(3) == 0 ? Items.IRON_AXE : Items.IRON_SWORD));
		mob.setPersistenceRequired();
		boolean runs = level.getRandom().nextInt(100) < RUN;
		OUT.add(new One(mob, runs ? Fate.RUNS : Fate.STANDS, level.getGameTime() + (runs ? RUNS_AT : TURNS_AT) + level.getRandom().nextInt(SPREAD)));
	}

	/** Called by Powers (reflection), every tick of it. */
	public static boolean tick(ServerLevel level) {
		if (OUT.isEmpty()) {
			return !refused && herald != null && herald.tick(level);
		}
		OUT.removeIf(one -> !one.mob.isAlive() || one.mob.isRemoved());
		long now = level.getGameTime();
		for (One one : new ArrayList<>(OUT)) {
			PathfinderMob mob = one.mob;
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
		return !OUT.isEmpty();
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
		if (now - one.when > RUNNING && (opened == null || mob.distanceTo(opened) > 28.0F || now - one.when > RUNNING * 3)) {
			OUT.remove(one);
			level.sendParticles(ParticleTypes.POOF, mob.getX(), mob.getY() + 1.0, mob.getZ(), 8, 0.3, 0.6, 0.3, 0.02);
			mob.discard();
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
