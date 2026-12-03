package com.jaymoskingdoms;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.npc.InventoryCarrier;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/**
 * Bumping into people (Andy's pick C6, after Fable II's crowds). Sprint into someone carrying something and they drop it:
 * it tumbles to the ground, they're put out (tension a step up, {@link Hails}), and they gather it up again after a few
 * seconds. Crouch by it first and you pick it up for them: a heart for the kindness. Weapons and umbrellas are held
 * too firmly to drop. (There's no shove in the game for this to answer to, so a sprint is what does it.)
 */
public final class Bumps {
	/** How close a sprint must come (blocks past the two boxes touching). */
	static final double TOUCH = 0.3;
	/** They gather it up after this long, and up to this much more (ticks). */
	static final int GATHER = 40, GATHER_SPREAD = 40;
	/** Crouched this long by it (ticks), you've picked it up for them. */
	static final int CROUCH = 10;
	static final double CROUCH_REACH = 1.6, OWNER_REACH = 8.0;
	/** One bump puts this much tension on; one person drops nothing again for this long (ticks). */
	static final float TENSION = 1.0F;
	static final long AGAIN = 100L;
	static final int LINES = 3;

	/** A dropped thing: whose, when they'll gather it, and how long someone's crouched by it. */
	private static final class Drop {
		final UUID owner;
		final UUID bumper;
		final long gatherAt;
		int crouched;
		boolean walking;

		Drop(UUID owner, UUID bumper, long gatherAt) {
			this.owner = owner;
			this.bumper = bumper;
			this.gatherAt = gatherAt;
		}
	}

	/** The dropped item entity → its drop. Not kept (a restart leaves it lying). */
	private static final Map<UUID, Drop> DROPS = new HashMap<>();
	/** Owner → when they last dropped something. */
	private static final Map<UUID, Long> LAST = new HashMap<>();

	private Bumps() {
	}

	static void register() {
		ServerTickEvents.END_SERVER_TICK.register(Bumps::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			DROPS.clear();
			LAST.clear();
		});
	}

	private static void tick(MinecraftServer server) {
		for (ServerPlayer player : server.getPlayerList().getPlayers()) {
			if (player.isSprinting() && !player.isSpectator() && !player.isPassenger()) {
				bump(player);
			}
		}
		if (DROPS.isEmpty()) {
			return;
		}
		for (Iterator<Map.Entry<UUID, Drop>> it = DROPS.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Drop> e = it.next();
			Drop d = e.getValue();
			ItemEntity item = null;
			PathfinderMob owner = null;
			for (ServerLevel level : server.getAllLevels()) {
				if (level.getEntity(e.getKey()) instanceof ItemEntity ie) {
					item = ie;
					owner = level.getEntity(d.owner) instanceof PathfinderMob m ? m : null;
					break;
				}
			}
			if (item == null || !item.isAlive()) {
				it.remove();
				continue;
			}
			ServerLevel level = (ServerLevel)item.level();
			if (owner == null || !owner.isAlive() || Downed.isDowned(owner) || owner.distanceTo(item) > OWNER_REACH * 2) {
				// no one to gather it: it's anyone's after a while
				it.remove();
				item.setPickUpDelay(20 * 60);
				continue;
			}
			// someone crouched by it picks it up for them
			ServerPlayer helper = null;
			for (ServerPlayer p : level.players()) {
				if (p.isShiftKeyDown() && p.distanceTo(item) <= CROUCH_REACH && owner.distanceTo(p) <= OWNER_REACH) {
					helper = p;
					break;
				}
			}
			d.crouched = helper == null ? 0 : d.crouched + 1;
			if (helper != null && d.crouched >= CROUCH) {
				it.remove();
				giveBack(level, owner, item);
				Speech.sayTo(level, owner, helper, Component.translatable("bump.jaymoskingdoms.thanks." + level.getRandom().nextInt(LINES)), Speech.WHITE);
				McaCompat.hearts(owner, helper, 1);
				if (!helper.getUUID().equals(d.bumper)) {
					Hails.nudge(owner, helper, -0.5F);
				}
				continue;
			}
			long now = level.getGameTime();
			owner.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(item, true), 20L);
			if (now < d.gatherAt) {
				continue;
			}
			// they gather it up themselves
			if (owner.distanceTo(item) <= CROUCH_REACH || now > d.gatherAt + 100L) {
				it.remove();
				giveBack(level, owner, item);
				Speech.say(level, owner, Component.translatable("bump.jaymoskingdoms.gathered." + level.getRandom().nextInt(LINES)), Speech.WHITE, 12.0);
			} else if (!d.walking || now % 20L == 0L) {
				d.walking = true;
				owner.getBrain().eraseMemory(MemoryModuleType.WALK_TARGET);
				owner.getNavigation().moveTo(item, 0.6);
			}
		}
	}

	/** {@code player}, sprinting, runs into anyone carrying something. */
	private static void bump(ServerPlayer player) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, player.getBoundingBox().inflate(TOUCH),
			m -> m.isAlive() && Temperaments.humanoid(m) && !m.isSleeping() && !Downed.isDowned(m) && !Captives.bound(m) && !Hails.foe(m, player))) {
			ItemStack held = m.getMainHandItem();
			Long last = LAST.get(m.getUUID());
			if (held.isEmpty() || held.has(DataComponents.WEAPON) || held.is(Parasols.UMBRELLAS) || last != null && now - last < AGAIN
				|| HandInHand.held(m)) {
				continue;
			}
			LAST.put(m.getUUID(), now);
			m.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
			Vec3 away = player.getDeltaMovement().multiply(1.0, 0.0, 1.0).normalize().scale(0.25);
			ItemEntity item = new ItemEntity(level, m.getX(), m.getY() + 1.0, m.getZ(), held, away.x, 0.25, away.z);
			item.setNeverPickUp();
			level.addFreshEntity(item);
			DROPS.put(item.getUUID(), new Drop(m.getUUID(), player.getUUID(), now + GATHER + level.getRandom().nextInt(GATHER_SPREAD)));
			level.playSound(null, m.getX(), m.getY(), m.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.6F, 0.6F);
			Speech.sayTo(level, m, player, Component.translatable("bump.jaymoskingdoms.dropped." + level.getRandom().nextInt(LINES)), Speech.YELLOW);
			Hails.nudge(m, player, TENSION);
		}
	}

	private static void giveBack(ServerLevel level, PathfinderMob owner, ItemEntity item) {
		if (owner.getMainHandItem().isEmpty()) {
			owner.setItemInHand(InteractionHand.MAIN_HAND, item.getItem().copy());
		} else if (owner instanceof InventoryCarrier carrier) {
			carrier.getInventory().addItem(item.getItem().copy());
		} else {
			// (their hand's full again, and nowhere to put it: it stays where it lies, anyone's)
			item.setPickUpDelay(20);
			return;
		}
		item.discard();
		level.playSound(null, owner.getX(), owner.getY(), owner.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.5F, 1.2F);
	}
}
