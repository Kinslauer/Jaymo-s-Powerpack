package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Being watched back (Andy's beat sheet, 2026-12-02): the other side of a tale notices you too. While a foe of one of
 * your tales still stands, or a price is on your head and its hour hasn't come, a hooded figure may take to following
 * you: keeping its distance, turning away and slipping off when you look straight at it, running if you go for it.
 * Catch up with it and it talks: who sent it, if you ask. A tale's watcher may also have been to your home first: the
 * door's found open when you come back to it. A tale is watched once.
 */
final class Shadowers {
	/** How often a watcher is thought of (ticks) and the chance then; the mark a watched tale's run gets. */
	static final int LOOK_TICKS = 20 * 5;
	static final float CHANCE = 0.006F;
	static final String MARK = "~shadowed";
	/** Where it starts (blocks behind you), how far it keeps (nearest, farthest), how near counts as caught, how long it tails you (ticks). */
	static final int START_NEAR = 22, START_FAR = 30;
	static final double KEEP_NEAR = 12.0, KEEP_FAR = 20.0, CAUGHT = 2.6, LOST = 48.0;
	static final int TAIL_TICKS = 20 * 180, GONE_TICKS = 20 * 12;
	/** Looked at this straight (cosine) and in sight: it turns away; it gives up after being seen this many times. */
	static final double SEEN_COS = 0.97;
	static final int SEEN_MOST = 3;
	/** You coming at it this fast (blocks a tick) within this near: it runs. */
	static final double CHARGE_SPEED = 0.2, CHARGE_RANGE = 10.0;
	/** Its walking speeds: tailing, slipping off, running. */
	static final float TAIL_SPEED = 0.5F, SLIP_SPEED = 0.6F, RUN_SPEED = 0.9F;
	/** Its hood's dye; how near your bed the open door is looked for (blocks). */
	static final int HOOD = 0x2A2A30;
	static final int DOOR_NEAR = 8, HOME_SEEN = 14;

	private enum State {
		TAIL, SLIP, RUN, CAUGHT, GONE
	}

	private static final class Shadow {
		final UUID player;
		final Mob mob;
		final @Nullable String foe;
		State state = State.TAIL;
		long until, stateUntil;
		int seen;
		Vec3 lastPlayer;

		Shadow(UUID player, Mob mob, @Nullable String foe, long now, Vec3 at) {
			this.player = player;
			this.mob = mob;
			this.foe = foe;
			this.until = now + TAIL_TICKS;
			this.lastPlayer = at;
		}
	}

	private static final Map<UUID, Shadow> ACTIVE = new HashMap<>();
	/** Player → their bed, where a watcher has left the door open (shown when they come home). */
	private static final Map<UUID, BlockPos> DOOR = new HashMap<>();

	private Shadowers() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Shadowers::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			ACTIVE.clear();
			DOOR.clear();
		});
	}

	/** {@code mob} is a watcher (it's left alone by other work). */
	static boolean is(Mob mob) {
		for (Shadow s : ACTIVE.values()) {
			if (s.mob == mob) {
				return true;
			}
		}
		return false;
	}

	private static void tick(MinecraftServer server) {
		ServerLevel level = Factions.level(server);
		long now = level.getGameTime();
		if (!ACTIVE.isEmpty() && now % 5 == 0) {
			for (Iterator<Shadow> it = ACTIVE.values().iterator(); it.hasNext();) {
				Shadow s = it.next();
				if (!step(server, level, s, now)) {
					it.remove();
					if (s.mob.isAlive()) {
						McaCompat.vanish(s.mob);
					}
				}
			}
		}
		if (now % LOOK_TICKS == 0) {
			for (ServerPlayer player : level.players()) {
				door(level, player);
				if (!ACTIVE.containsKey(player.getUUID()) && level.getRandom().nextFloat() < CHANCE) {
					begin(level, player, now);
				}
			}
		}
	}

	/** Maybe someone takes to following {@code player}. */
	private static void begin(ServerLevel level, ServerPlayer player, long now) {
		if (!player.isAlive() || player.isSpectator() || player.isCreative() || Approaches.unreachable(player) || Approaches.fighting(player)) {
			return;
		}
		String[] tale = Tales.foeAhead(player, MARK);
		boolean contract = tale == null && Assassins.watching(player);
		if (tale == null && !contract) {
			return;
		}
		BlockPos at = behind(level, player, level.getRandom());
		Villager v = at == null ? null : McaCompat.talePerson(level, Vec3.atBottomCenterOf(at), null, null, "", false);
		if (v == null) {
			return;
		}
		Assassins.disguise(v);
		v.setCustomName(Component.translatable("entity.jaymoskingdoms.hooded_figure"));
		ItemStack hood = new ItemStack(Items.LEATHER_HELMET);
		hood.set(DataComponents.DYED_COLOR, new DyedItemColor(HOOD));
		v.setItemSlot(EquipmentSlot.HEAD, hood);
		v.setDropChance(EquipmentSlot.HEAD, 0.0F);
		ACTIVE.put(player.getUUID(), new Shadow(player.getUUID(), v, tale == null ? null : tale[1], now, player.position()));
		if (tale != null) {
			Tales.markRun(player, tale[0], MARK);
			bed(player).ifPresent(bed -> DOOR.put(player.getUUID(), bed));
		}
	}

	/** One step of a watcher (every 5 ticks); false when it's over. */
	private static boolean step(MinecraftServer server, ServerLevel level, Shadow s, long now) {
		ServerPlayer player = server.getPlayerList().getPlayer(s.player);
		Mob mob = s.mob;
		if (player == null || !player.isAlive() || player.level() != level || !mob.isAlive() || mob.isRemoved() || mob.getTarget() != null
			|| mob.getLastHurtByMob() != null) {
			return false;
		}
		double d = mob.distanceTo(player);
		Vec3 moved = player.position().subtract(s.lastPlayer);
		s.lastPlayer = player.position();
		switch (s.state) {
			case TAIL -> {
				if (now > s.until || d > LOST || s.seen >= SEEN_MOST) {
					leave(s, player, now);
					return true;
				}
				if (d <= CAUGHT) {
					caught(level, s, player, now);
					return true;
				}
				// (you coming straight at it: it runs)
				Vec3 toIt = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
				double closing = toIt.lengthSqr() < 1.0E-4 ? 0.0 : moved.dot(toIt.normalize()) / 5.0;
				if (d < CHARGE_RANGE && closing > CHARGE_SPEED) {
					s.state = State.RUN;
					s.stateUntil = now + GONE_TICKS;
					walk(mob, away(mob, player, 30.0), RUN_SPEED);
					return true;
				}
				// (looked straight at: it turns away and slips off a way)
				Vec3 look = player.getViewVector(1.0F);
				Vec3 to = mob.getEyePosition().subtract(player.getEyePosition());
				if (to.length() > 0.1 && look.dot(to.normalize()) > SEEN_COS && player.hasLineOfSight(mob)) {
					s.seen++;
					s.state = State.SLIP;
					// (caught slipping off, if you're sharp enough to: Glimpses)
					Glimpses.roll(player, mob, mob.getEyePosition(), Glimpses.TICKS);
					s.stateUntil = now + 20 * 4;
					Vec3 side = new Vec3(-to.z, 0.0, to.x).normalize().scale(level.getRandom().nextBoolean() ? 8.0 : -8.0);
					walk(mob, BlockPos.containing(mob.position().add(side).add(to.multiply(1.0, 0.0, 1.0).normalize().scale(4.0))), SLIP_SPEED);
					return true;
				}
				if (d > KEEP_FAR) {
					walk(mob, player.blockPosition(), TAIL_SPEED);
				} else if (d < KEEP_NEAR) {
					walk(mob, away(mob, player, 4.0), TAIL_SPEED);
				} else {
					stop(mob);
					// (watching you, but not when you might see)
					mob.getLookControl().setLookAt(player, 10.0F, 10.0F);
				}
			}
			case SLIP -> {
				if (d <= CAUGHT) {
					caught(level, s, player, now);
				} else if (now >= s.stateUntil) {
					s.state = State.TAIL;
				}
			}
			case RUN, GONE -> {
				if (now >= s.stateUntil || d > LOST) {
					return false;
				}
				if (s.state == State.RUN && d <= CAUGHT) {
					caught(level, s, player, now);
				}
			}
			case CAUGHT -> {
				stop(mob);
				mob.getLookControl().setLookAt(player, 30.0F, 30.0F);
				if (now >= s.stateUntil || d > Menus.REACH * 1.5) {
					leave(s, player, now);
				}
			}
		}
		return true;
	}

	/** Caught up with: it stops, and talks if you ask. */
	private static void caught(ServerLevel level, Shadow s, ServerPlayer player, long now) {
		s.state = State.CAUGHT;
		s.stateUntil = now + 20 * 30;
		Mob mob = s.mob;
		stop(mob);
		RandomSource random = level.getRandom();
		Menus.ask(player, mob, Component.translatable("shadow.jaymoskingdoms.caught." + random.nextInt(3)), List.of(
			Menus.Choice.of(Component.translatable("shadow.jaymoskingdoms.who"), p -> {
				if (s.state == State.CAUGHT) {
					Component said = s.foe != null ? Component.translatable("shadow.jaymoskingdoms.sent.tale." + random.nextInt(3), s.foe)
						: Component.translatable("shadow.jaymoskingdoms.sent.contract." + random.nextInt(2));
					Speech.tell(level, mob, p, said, Speech.RED);
					leave(s, p, level.getGameTime());
				}
			}),
			Menus.Choice.of(Component.translatable("shadow.jaymoskingdoms.off"), p -> {
				if (s.state == State.CAUGHT) {
					Speech.tell(level, mob, p, Component.translatable("shadow.jaymoskingdoms.going"), Speech.WHITE);
					leave(s, p, level.getGameTime());
				}
			})));
	}

	private static void leave(Shadow s, ServerPlayer player, long now) {
		s.state = State.GONE;
		s.stateUntil = now + GONE_TICKS;
		walk(s.mob, away(s.mob, player, 40.0), SLIP_SPEED);
	}

	/** {@code player} comes home after a watcher has been there: the door is found open, with a creak. */
	private static void door(ServerLevel level, ServerPlayer player) {
		BlockPos bed = DOOR.get(player.getUUID());
		if (bed == null || player.level().dimension() != Level.OVERWORLD || player.blockPosition().distSqr(bed) > HOME_SEEN * HOME_SEEN) {
			return;
		}
		DOOR.remove(player.getUUID());
		for (BlockPos p : BlockPos.betweenClosed(bed.offset(-DOOR_NEAR, -2, -DOOR_NEAR), bed.offset(DOOR_NEAR, 2, DOOR_NEAR))) {
			BlockState st = level.getBlockState(p);
			if (st.getBlock() instanceof DoorBlock door && !st.getValue(DoorBlock.OPEN) && st.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER
				&& door.type().canOpenByHand()) {
				door.setOpen(null, level, st, p.immutable(), true);
				level.playSound(null, p, SoundEvents.WOODEN_DOOR_OPEN, SoundSource.BLOCKS, 0.6F, 0.6F);
				return;
			}
		}
	}

	private static java.util.Optional<BlockPos> bed(ServerPlayer player) {
		ServerPlayer.RespawnConfig cfg = player.getRespawnConfig();
		return cfg == null || cfg.forced() || cfg.respawnData().dimension() != Level.OVERWORLD ? java.util.Optional.empty()
			: java.util.Optional.of(cfg.respawnData().pos());
	}

	/** Open ground behind {@code player}, out of their sight line. */
	private static @Nullable BlockPos behind(ServerLevel level, ServerPlayer player, RandomSource random) {
		for (int i = 0; i < 10; i++) {
			float yaw = player.getYRot() + 180.0F + (random.nextFloat() - 0.5F) * 100.0F;
			double r = START_NEAR + random.nextDouble() * (START_FAR - START_NEAR);
			BlockPos at = Construction.standable(level, BlockPos.containing(player.position().add(Vec3.directionFromRotation(0.0F, yaw).scale(r))), 4);
			if (Loaded.made(level, at) && Math.abs(at.getY() - player.getBlockY()) <= 6 && level.getFluidState(at).isEmpty()) {
				return at;
			}
		}
		return null;
	}

	private static BlockPos away(Mob mob, ServerPlayer player, double far) {
		Vec3 off = mob.position().subtract(player.position()).multiply(1.0, 0.0, 1.0);
		off = off.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : off.normalize();
		return BlockPos.containing(mob.position().add(off.scale(far)));
	}

	private static void walk(Mob mob, BlockPos to, float speed) {
		if (mob instanceof Villager v) {
			v.getBrain().setMemory(MemoryModuleType.WALK_TARGET, new WalkTarget(to, speed, 1));
		} else {
			mob.getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, speed + 0.3);
		}
	}

	private static void stop(Mob mob) {
		if (mob instanceof Villager v) {
			v.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
		}
		mob.getNavigation().stop();
	}
}
