package com.jaymospowers.power.web;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.power.zfighter.fuel.PodFuel;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Somebody the Reef King's black has taken (Andy's picks, 2026-12-29): they wear it and fight for him, and it never wastes them as a
 * loose symbiote does its host. They can't be killed in it: beaten down, or washed by the white's pale burst
 * ({@link WebSymbioteCleanse}), the black lets go and they stand up themselves again ({@link #free}). On the Reef these are the lost, people it took long ago; once free they rest a while and the Farwatch takes them home.
 */
public final class Taken {
	// ---- tuning ----
	/** Somebody lost on the Reef, or taken out in our own world; or one the Bellwardens had in a cell, whom it never let go of ({@link ShellHunted#turnsBad}). */
	public static final int LOST = 1, HOME = 2, LOCKED_UP = 3;
	/** How far off they see somebody to fight (blocks), how fast they come (times their walk), and how often they look (ticks). */
	private static final double SEES = 32.0, COMES = 1.25;
	private static final int LOOKS = 10;
	/** What each of them freed takes off him in his next fight (share of his health), and the most they all can. */
	private static final double EACH = 0.015, ALL = 0.3;
	/** A bell rung or lightning this near frees this many of them, no beating needed. */
	private static final double RUNG = 14.0;
	private static final int BELL_FREES = 3;
	/** They still hear him for a day: left with nobody this near, a look every so often (ticks) may find them his again. */
	private static final int HEARS_FOR = 24_000, CALLS = 400;
	private static final double COMPANY = 28.0, BESIDE = 7.0;
	private static final float ANSWERS = 0.3F;
	/** Freed: the share of their health they get up with, and how long one of the lost rests before they're taken home (ticks). */
	private static final float UP_WITH = 0.4F;
	private static final int RESTS = 500;
	private static final int BLACK = 0x16121C, PALE = 0xFFF0C8;
	/** Before anything else has its say about dying. */
	private static final Identifier FIRST = JaymosPowers.id("reef_taken");

	/** On a mob: it's been taken, and where. */
	public static final AttachmentType<Integer> TAKEN = AttachmentRegistry.create(JaymosPowers.id("reef_taken"), b -> b.persistent(Codec.INT));
	/** On the Overworld: how many have been freed by hand, bell or lightning since he was last beaten. And on somebody freed out here: till when they still hear him (the game's time). */
	static final AttachmentType<Integer> LOOSED = AttachmentRegistry.create(JaymosPowers.id("reef_taken_loosed"), b -> b.persistent(Codec.INT));
	static final AttachmentType<Long> HEARS = AttachmentRegistry.create(JaymosPowers.id("reef_taken_hears"), b -> b.persistent(Codec.LONG));

	/** On the Overworld: whoever of ours he has in land that isn't loaded, by who they are, and where they were last ({@link ShellSpire} hears them there). */
	static final AttachmentType<Map<String, BlockPos>> AWAY = AttachmentRegistry.create(JaymosPowers.id("reef_taken_away"), b -> b.persistent(Codec.unboundedMap(Codec.STRING, BlockPos.CODEC)));

	/** On one of the lost who's been freed: when they're taken home (the game's time). */
	public static final AttachmentType<Long> GOES = AttachmentRegistry.create(JaymosPowers.id("reef_lost_goes"), b -> b.persistent(Codec.LONG));

	/** Told of everybody cut free, and who did it (null: nobody). */
	public static final List<BiConsumer<Mob, @Nullable ServerPlayer>> FREED = new ArrayList<>();

	private static final Set<Mob> THEM = Collections.newSetFromMap(new WeakHashMap<>()), LATE = Collections.newSetFromMap(new WeakHashMap<>());

	/** The sky has broken, and he's letting go of them all by himself. */
	private static boolean letting;

	private Taken() {
	}

	public static boolean is(net.minecraft.world.entity.Entity entity) {
		return entity.hasAttached(TAKEN);
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof Mob mob && (mob.hasAttached(TAKEN) || mob.hasAttached(GOES) || mob.hasAttached(HEARS))) {
				THEM.add(mob);
				away(level, mob, false);
				if (home(level) && mob.getAttachedOrElse(TAKEN, LOST) == HOME && !BlackShell.here(level.getServer())) {
					// (the sky broke while they were somewhere far off)
					LATE.add(mob);
				}
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof Mob mob) {
				if (THEM.remove(mob) && is(mob) && (mob.getRemovalReason() == null || mob.getRemovalReason() == net.minecraft.world.entity.Entity.RemovalReason.UNLOADED_TO_CHUNK)) {
					away(level, mob, true);
				}
			}
		});
		ServerLivingEntityEvents.ALLOW_DEATH.addPhaseOrdering(FIRST, net.fabricmc.fabric.api.event.Event.DEFAULT_PHASE);
		ServerLivingEntityEvents.ALLOW_DEATH.register(FIRST, (entity, source, amount) -> {
			if (!(entity instanceof Mob mob) || !is(mob) || !(mob.level() instanceof ServerLevel level)) {
				return true;
			}
			free(level, mob, source.getEntity() instanceof ServerPlayer player ? player : null);
			return false;
		});
		// lightning burns it out of them, and does them no harm
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof Mob mob && is(mob) && mob.level() instanceof ServerLevel level && source.is(net.minecraft.tags.DamageTypeTags.IS_LIGHTNING)) {
				free(level, mob, source.getEntity() instanceof ServerPlayer player ? player : null);
				return false;
			}
			return true;
		});
		FREED.add((mob, by) -> {
			if (mob.level() instanceof ServerLevel level && !letting) {
				ServerLevel home = level.getServer().overworld();
				home.setAttached(LOOSED, home.getAttachedOrElse(LOOSED, 0) + 1);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 40 == 0) {
				ShellNest.tidy(server.overworld());
			}
			for (Mob mob : new ArrayList<>(THEM)) {
				if (mob.isRemoved() || !(mob.level() instanceof ServerLevel level)) {
					THEM.remove(mob);
				} else {
					tick(level, mob);
				}
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> THEM.clear());
	}

	/** The black closes over {@code mob}: it's his now. A white one already on them he turns instead ({@link KingsWhite}). */
	public static void take(ServerLevel level, Mob mob, int where) {
		boolean white = whiteOn(mob);
		ShellBeasts.loosed(mob);
		mob.setAttached(TAKEN, where);
		mob.removeAttached(HEARS);
		WebInhabit.inhabit(level, mob, white ? WebSymbioteStrain.WHITE : WebSymbioteStrain.BLACK);
		THEM.add(mob);
	}

	/** Whether a loose white symbiote is on {@code mob}. */
	static boolean whiteOn(Mob mob) {
		return WebInhabit.isHost(mob) && WebSymbioteStrains.of(mob) == WebSymbioteStrain.WHITE;
	}

	/** It lets go of {@code mob}, whoever {@code by} beat, washed or called it out of them. Nobody gets up worse than they were. */
	public static void free(ServerLevel level, Mob mob, @Nullable ServerPlayer by) {
		int where = mob.getAttachedOrElse(TAKEN, HOME);
		mob.removeAttached(TAKEN);
		ShellNest.out(level, mob);
		if (Downed.isDowned(mob)) {
			Downed.undo(level, mob);
		}
		if (WebInhabit.isHost(mob)) {
			boolean white = whiteOn(mob);
			WebInhabit.loosen(level, mob);
			if (white) {
				// (a white one he had turned is itself again too, and goes its own way)
				WebSymbioteStrains.mark(WebSymbioteBlob.release(level, mob.position()), WebSymbioteStrain.WHITE).spurn(mob);
			}
		}
		mob.setTarget(null);
		calm(mob);
		mob.clearFire();
		mob.setHealth(Math.max(mob.getHealth(), Math.max(1.0F, mob.getMaxHealth() * UP_WITH)));
		Vec3 at = mob.position();
		level.sendParticles(ParticleTypes.SQUID_INK, at.x, at.y + 1.0, at.z, 34, 0.4, 0.7, 0.4, 0.1);
		MagicFx.pool(level, at.add(0.0, 0.05, 0.0), 1.8F, BLACK, 40);
		MagicFx.ring(level, at.add(0.0, 0.2, 0.0), 2.6F, PALE);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 1.2F, 0.5F);
		if (where == LOST) {
			// they sit and get their breath, and give up what they still had on them
			mob.setAttached(GOES, level.getGameTime() + RESTS);
			mob.setPermanentlyInvulnerable(true);
			mob.getNavigation().stop();
			mob.spawnAtLocation(level, keepsake(mob));
		} else if (level.dimension() == net.minecraft.world.level.Level.OVERWORLD && BlackShell.here(level.getServer()) && !letting) {
			mob.setAttached(HEARS, level.getGameTime() + HEARS_FOR);
		} else {
			THEM.remove(mob);
		}
		for (BiConsumer<Mob, @Nullable ServerPlayer> told : FREED) {
			told.accept(mob, by);
		}
	}

	/** Our own world, or the Nether under it, where his black gets in too ({@link ShellNether}). */
	private static boolean home(net.minecraft.world.level.Level level) {
		return level.dimension() == net.minecraft.world.level.Level.OVERWORLD || level.dimension() == net.minecraft.world.level.Level.NETHER;
	}

	/** The sky has broken: whoever he still has out in our own world is let go. */
	static void letGo(ServerLevel home) {
		letting = true;
		for (Mob mob : new ArrayList<>(THEM)) {
			if (mob.level() instanceof ServerLevel level && home(level) && mob.isAlive() && !mob.isRemoved() && mob.getAttachedOrElse(TAKEN, LOST) == HOME) {
				free(level, mob, null);
			}
			mob.removeAttached(HEARS);
		}
		letting = false;
		home.removeAttached(LOOSED);
		home.removeAttached(AWAY);
	}

	/** What share of his health the ones who've been freed have taken off him. */
	static double weakens(net.minecraft.server.MinecraftServer server) {
		return Math.min(ALL, EACH * server.overworld().getAttachedOrElse(LOOSED, 0));
	}

	/** Notes where {@code mob} was as the land they're in goes to sleep, or takes the note away as they're back. */
	private static void away(ServerLevel level, Mob mob, boolean gone) {
		if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD || mob.getAttachedOrElse(TAKEN, LOST) != HOME && gone) {
			return;
		}
		Map<String, BlockPos> was = level.getAttachedOrElse(AWAY, Map.<String, BlockPos>of());
		String who = mob.getStringUUID();
		if (gone ? !BlackShell.here(level.getServer()) : !was.containsKey(who)) {
			return;
		}
		Map<String, BlockPos> now = new HashMap<>(was);
		if (gone) {
			now.put(who, mob.blockPosition());
		} else {
			now.remove(who);
		}
		level.setAttached(AWAY, Map.copyOf(now));
	}

	/** Everybody of ours he has on {@code level}, in the land that's loaded. */
	static List<Mob> his(ServerLevel level) {
		return THEM.stream().filter(mob -> mob.level() == level && mob.isAlive() && !mob.isRemoved() && mob.getAttachedOrElse(TAKEN, LOST) == HOME).toList();
	}

	/** The nearest one of his own world's people or animals he still has, within {@code range} of {@code at}; those in cocoons first. */
	static @Nullable Mob nearest(ServerLevel level, Vec3 at, double range) {
		Mob best = null;
		double near = Double.MAX_VALUE;
		for (Mob mob : THEM) {
			if (mob.level() != level || !mob.isAlive() || mob.isRemoved() || mob.getAttachedOrElse(TAKEN, LOST) != HOME) {
				continue;
			}
			double d = mob.position().distanceTo(at);
			if (d > range) {
				continue;
			}
			d += mob.hasAttached(ShellNest.HELD) ? 0.0 : range;
			if (d < near) {
				best = mob;
				near = d;
			}
		}
		return best;
	}

	/** A bell has been rung at {@code at}: the nearest of them are free of him. */
	static int rung(ServerLevel level, Vec3 at) {
		List<Mob> near = new ArrayList<>(level.getEntitiesOfClass(Mob.class, net.minecraft.world.phys.AABB.ofSize(at, RUNG * 2.0, RUNG * 2.0, RUNG * 2.0), mob -> is(mob) && mob.position().distanceTo(at) <= RUNG));
		near.sort(java.util.Comparator.comparingDouble(mob -> mob.position().distanceToSqr(at)));
		int freed = 0;
		for (Mob mob : near) {
			if (freed++ >= BELL_FREES) {
				break;
			}
			free(level, mob, null);
		}
		return Math.min(freed, BELL_FREES);
	}

	/** One who was freed today, and still hears him: with nobody by them he may have them back. */
	private static void hears(ServerLevel level, Mob mob) {
		if (level.getGameTime() >= mob.getAttachedOrElse(HEARS, 0L) || !BlackShell.here(level.getServer())) {
			mob.removeAttached(HEARS);
			THEM.remove(mob);
			return;
		}
		if ((mob.tickCount + mob.getId()) % CALLS != 0) {
			return;
		}
		level.sendParticles(MagicFx.wisp(BLACK, 0.9F), mob.getX(), mob.getEyeY() + 0.3, mob.getZ(), 6, 0.2, 0.15, 0.2, 0.01);
		if (!company(level, mob) && level.getRandom().nextFloat() < ANSWERS && !ShellHoles.over(level, mob.position())) {
			mob.removeAttached(HEARS);
			take(level, mob, HOME);
		}
	}

	/** Whether somebody's with {@code mob}: one of you near, or anybody else right by them. */
	static boolean company(ServerLevel level, Mob mob) {
		for (Player player : level.players()) {
			if (player.isAlive() && !player.isSpectator() && player.distanceTo(mob) < COMPANY) {
				return true;
			}
		}
		return !level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(BESIDE), other -> other != mob && ShellNights.takeable(other) && !other.hasAttached(HEARS)).isEmpty();
	}

	private static ItemStack keepsake(Mob mob) {
		return switch (mob.getRandom().nextInt(8)) {
			case 0 -> new ItemStack(PodFuel.STAR_PIECE);
			case 1, 2 -> new ItemStack(Items.DIAMOND, 1 + mob.getRandom().nextInt(2));
			case 3 -> new ItemStack(Items.GOLDEN_APPLE);
			case 4 -> new ItemStack(ReefWorld.SCALE, 1 + mob.getRandom().nextInt(2));
			default -> new ItemStack(Items.EMERALD, 4 + mob.getRandom().nextInt(6));
		};
	}

	private static void tick(ServerLevel level, Mob mob) {
		Long goes = mob.getAttached(GOES);
		if (goes != null) {
			mob.getNavigation().stop();
			if (level.getGameTime() >= goes) {
				Vec3 at = mob.position();
				MagicFx.beam(level, at, at.add(0.0, 60.0, 0.0), 0.9F, PALE, 24);
				MagicFx.blast(level, at.add(0.0, 1.0, 0.0), 2.0F, PALE);
				level.playSound(null, at.x, at.y, at.z, SoundEvents.BEACON_ACTIVATE, SoundSource.NEUTRAL, 1.0F, 1.4F);
				THEM.remove(mob);
				mob.discard();
			}
			return;
		}
		if (!is(mob)) {
			if (mob.hasAttached(HEARS)) {
				hears(level, mob);
			} else {
				THEM.remove(mob);
			}
			return;
		}
		if (ShellNest.holds(level, mob)) {
			return;
		}
		if (LATE.remove(mob)) {
			free(level, mob, null);
			return;
		}
		if (Downed.isDowned(mob)) {
			// (knocked down some way that never came to dying: that's beaten too)
			free(level, mob, null);
			return;
		}
		if (mob.tickCount % LOOKS != 0) {
			return;
		}
		LivingEntity foe = foe(level, mob);
		mob.setTarget(foe);
		calm(mob);
		if (foe == null) {
			return;
		}
		mob.getNavigation().moveTo(foe, COMES);
		Brain<?> brain = mob.getBrain();
		if (brain.checkMemory(MemoryModuleType.WALK_TARGET, MemoryStatus.REGISTERED)) {
			// (a villager walks where its brain says, and would undo a path given only to its navigation)
			brain.setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(foe.position(), (float) COMES * 0.6F, 1));
		}
	}

	/** A villager forgets being hurt and any hostile it saw, so it fights on and doesn't run. */
	private static void calm(Mob mob) {
		Brain<?> brain = mob.getBrain();
		brain.eraseMemory(MemoryModuleType.HURT_BY);
		brain.eraseMemory(MemoryModuleType.HURT_BY_ENTITY);
		brain.eraseMemory(MemoryModuleType.NEAREST_HOSTILE);
	}

	/** Who they go for: the nearest player who isn't his, and out in our own world anybody at all who isn't. */
	private static @Nullable LivingEntity foe(ServerLevel level, Mob mob) {
		LivingEntity best = null;
		double near = SEES * SEES;
		for (Player player : level.players()) {
			double d = player.distanceToSqr(mob);
			if (d < near && player.isAlive() && !player.isCreative() && !player.isSpectator() && !Downed.isDowned(player) && !ReefHosts.spares(player)) {
				best = player;
				near = d;
			}
		}
		if (best != null || mob.getAttachedOrElse(TAKEN, LOST) == LOST) {
			return best;
		}
		for (Mob other : level.getEntitiesOfClass(Mob.class, mob.getBoundingBox().inflate(SEES * 0.6), other -> other != mob && other.isAlive() && WebInhabit.humanoid(other)
			&& !(other instanceof net.minecraft.world.entity.monster.Enemy) && !WebInhabit.isHost(other) && !Downed.isDowned(other))) {
			double d = other.distanceToSqr(mob);
			if (d < near) {
				best = other;
				near = d;
			}
		}
		return best;
	}
}
