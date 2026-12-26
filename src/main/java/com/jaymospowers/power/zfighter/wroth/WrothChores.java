package com.jaymospowers.power.zfighter.wroth;

import com.jaymoskitchen.corpse.CorpseEntity;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** What the people of a hold of the {@link Wroth} can be seen doing between fights: one thing at a time, a walk to each place it takes them and something done there. */
final class WrothChores {
	// ---- tuning ----
	/** About one time in so many looks (each five ticks) somebody idle finds something to do. */
	private static final int FINDS = 60;
	/** They give up on a place they can't get to after this long (ticks). */
	private static final int GIVES_UP = 500;
	private static final double WALKS = 0.65;

	/** One place: where, how near is near enough (blocks), how long they're at it (ticks), what they carry on the way and have in hand there (their own weapon if ""), and what comes of it. */
	record Stop(Supplier<BlockPos> at, double near, int takes, String carries, String holds, Consumer<PathfinderMob> does) {
	}

	/** The places in turn, the body it's about if there is one, and whether it takes them away from home. */
	record Chore(List<Stop> stops, @Nullable CorpseEntity body, boolean trip) {
		Chore(List<Stop> stops) {
			this(stops, null, false);
		}

		Chore(List<Stop> stops, CorpseEntity body) {
			this(stops, body, false);
		}
	}

	private static final class Doing {
		final Chore chore;
		final ItemStack hand;
		int stop, till, since;

		Doing(Chore chore, ItemStack hand, int now) {
			this.chore = chore;
			this.hand = hand;
			this.since = now;
		}
	}

	private static final Map<UUID, Doing> DOING = new HashMap<>();

	private WrothChores() {
	}

	static void clear() {
		DOING.clear();
	}

	/** Whether somebody's busy with {@code body}. */
	static boolean busy(UUID body) {
		return DOING.values().stream().anyMatch(d -> d.chore.body() != null && d.chore.body().getUUID().equals(body));
	}

	/** Whether {@code mob} is away from home on something. */
	static boolean trip(PathfinderMob mob) {
		Doing doing = DOING.get(mob.getUUID());
		return doing != null && doing.chore.trip();
	}

	static void give(PathfinderMob mob, Chore chore) {
		DOING.put(mob.getUUID(), new Doing(chore, mob.getMainHandItem().copy(), mob.level().getServer().getTickCount()));
		carry(mob, chore.stops().getFirst().carries());
		mob.getNavigation().stop();
	}

	private static void carry(PathfinderMob mob, String item) {
		if (!item.isEmpty()) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(item))));
			// (what they're bringing home is there to be taken off them)
			mob.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
		}
	}

	/** {@code mob} has something better to do: what they carried is let fall, and what they held is back in hand. */
	static void drop(PathfinderMob mob) {
		Doing doing = DOING.remove(mob.getUUID());
		if (doing != null) {
			mob.setItemSlot(EquipmentSlot.MAINHAND, doing.hand);
			mob.setDropChance(EquipmentSlot.MAINHAND, 0.1F);
			CorpseEntity body = doing.chore.body();
			if (body != null && body.carrier() == mob) {
				body.throwAt(mob.position().add(mob.getLookAngle().scale(1.2)));
			}
		}
	}

	/** Every five ticks for one with nobody to fight. True while they're busy. */
	static boolean tick(ServerLevel level, WrothHolds.Hold hold, PathfinderMob mob) {
		DOING.keySet().removeIf(id -> level.getEntity(id) == null);
		int now = level.getServer().getTickCount();
		Doing doing = DOING.get(mob.getUUID());
		if (doing == null) {
			if (level.getRandom().nextInt(FINDS) != 0) {
				return false;
			}
			Chore chore = level.getRandom().nextBoolean() ? WrothWays.chore(level, hold, mob) : null;
			if (chore == null) {
				chore = WrothBlood.chore(level, hold, mob);
			}
			if (chore == null) {
				return false;
			}
			give(mob, chore);
			return true;
		}
		Stop stop = doing.chore.stops().get(doing.stop);
		if (doing.till > 0) {
			mob.getNavigation().stop();
			if (now >= doing.till) {
				stop.does().accept(mob);
				doing.till = 0;
				doing.since = now;
				if (++doing.stop >= doing.chore.stops().size()) {
					drop(mob);
				} else {
					carry(mob, doing.chore.stops().get(doing.stop).carries());
				}
			}
			return true;
		}
		BlockPos at = stop.at().get();
		Vec3 to = Vec3.atBottomCenterOf(at);
		if (mob.position().distanceTo(to) <= stop.near() || mob.getNavigation().isDone() && now - doing.since > 40 && mob.position().distanceTo(to) <= stop.near() + 2.5) {
			mob.getLookControl().setLookAt(to.x, to.y + 0.5, to.z);
			if (!stop.holds().isEmpty()) {
				mob.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(stop.holds()))));
				mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			doing.till = now + stop.takes();
		} else if (now - doing.since > (doing.chore.trip() ? GIVES_UP * 5 : GIVES_UP)) {
			drop(mob);
		} else if (mob.getNavigation().isDone()) {
			mob.getNavigation().moveTo(to.x, to.y, to.z, WALKS);
		}
		return true;
	}
}
