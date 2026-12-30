package com.jaymospowers.power.zfighter.farwatch.hold;

import com.jaymospowers.power.zfighter.PatrolBaton;
import com.jaymospowers.power.zfighter.PatrolPost;
import com.jaymospowers.power.zfighter.ZFighterKingdoms;
import com.jaymospowers.power.zfighter.ZFighterNpcs;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The training floor (Andy's pick, 2026-12-30: "to spar and try the baton with nobody hurt"): on it, a blow from anybody lands and does no harm. Each one's a
 * touch, and the first to {@link #TOUCHES} has it, whether you're sparring with each other or with one of the Patrol. A baton's lent to whoever wants to try one,
 * and is handed back at the door.
 */
public final class HoldSpar {
	// ---- tuning ----
	static final int TOUCHES = 5;
	/** How soon after a touch there can be another on the same one (ticks), and how long a bout lasts with nobody touching (ticks). */
	private static final int AGAIN = 10, STALE = 20 * 60;
	/** One of the Patrol: how near he comes (blocks), and how long between his blows, at his ease and when he means it (ticks). */
	private static final double REACH = 2.4;
	private static final int EASY = 30, HARD = 16;
	private static final double SHOVE = 0.35, RING = 18.0;
	private static final String KEY = "talk.jaymospowers.hold.", LENT = "jaymospowers_lent";
	private static final int COLOR = 0xFFE8E0D0;

	/** Two at it: how many each has landed, and when the last one was. */
	private static final class Bout {
		final UUID one, other;
		int ones, others, last;

		Bout(UUID one, UUID other, int now) {
			this.one = one;
			this.other = other;
			this.last = now;
		}
	}

	/** One of the Patrol, out on the floor for {@code player}. */
	private static final class Partner {
		final PathfinderMob man;
		final boolean hard;
		int next, over;

		Partner(PathfinderMob man, boolean hard, int next) {
			this.man = man;
			this.hard = hard;
			this.next = next;
		}
	}

	private static final List<Bout> BOUTS = new ArrayList<>();
	private static final Map<UUID, Partner> PARTNERS = new HashMap<>();
	private static final Map<UUID, Integer> TOUCHED = new HashMap<>();
	private static final Set<UUID> LENDING = new HashSet<>();

	private HoldSpar() {
	}

	static void init() {
		ServerLivingEntityEvents.ALLOW_DAMAGE.register(HoldSpar::hurts);
	}

	/** Whether what {@code source} does to {@code entity} hurts them: not a blow on the training floor, which is a touch instead. */
	static boolean hurts(LivingEntity entity, DamageSource source, float amount) {
		if (!(source.getEntity() instanceof LivingEntity by) || by == entity || !on(entity) || !(entity instanceof ServerPlayer) && !partner(entity)) {
			return true;
		}
		touch((ServerLevel) entity.level(), by, entity, source, amount);
		return false;
	}

	static void forget() {
		BOUTS.clear();
		PARTNERS.clear();
		TOUCHED.clear();
		LENDING.clear();
	}

	/** Whether {@code entity} is on the training floor. */
	static boolean on(Entity entity) {
		double y = entity.getY() - HoldLand.BASE;
		return FarwatchHold.inside(entity) && y > HoldPlan.TRAINING && y < HoldPlan.TRAINING + 12 && entity.getX() * entity.getX() + entity.getZ() * entity.getZ() < RING * RING;
	}

	private static boolean partner(Entity entity) {
		for (Partner one : PARTNERS.values()) {
			if (one.man == entity) {
				return true;
			}
		}
		return false;
	}

	// ---------------------------------------------------------------- a touch

	private static void touch(ServerLevel hold, LivingEntity by, LivingEntity on, DamageSource source, float amount) {
		int now = hold.getServer().getTickCount();
		if (now - TOUCHED.getOrDefault(on.getUUID(), -AGAIN) < AGAIN) {
			return;
		}
		TOUCHED.put(on.getUUID(), now);
		hold.broadcastDamageEvent(on, source);
		on.knockback(SHOVE, by.getX() - on.getX(), by.getZ() - on.getZ(), source, amount);
		on.syncVelocity = true;
		hold.playSound(null, on.getX(), on.getY(), on.getZ(), SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8F, 1.2F);
		Bout bout = bout(by.getUUID(), on.getUUID());
		if (bout == null) {
			BOUTS.add(bout = new Bout(by.getUUID(), on.getUUID(), now));
		}
		bout.last = now;
		if (bout.one.equals(by.getUUID())) {
			bout.ones++;
		} else {
			bout.others++;
		}
		tells(by, on, bout);
		tells(on, by, bout);
		if (Math.max(bout.ones, bout.others) >= TOUCHES) {
			BOUTS.remove(bout);
			hold.playSound(null, on.getX(), on.getY(), on.getZ(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1.0F, 1.2F);
			done(by, on);
		}
	}

	/** The bout between {@code a} and {@code b}, or null. */
	private static @Nullable Bout bout(UUID a, UUID b) {
		for (Bout bout : BOUTS) {
			if (bout.one.equals(a) && bout.other.equals(b) || bout.one.equals(b) && bout.other.equals(a)) {
				return bout;
			}
		}
		return null;
	}

	/** How many {@code who} has landed on {@code whom} in the bout they're at. */
	static int touches(LivingEntity who, LivingEntity whom) {
		Bout bout = bout(who.getUUID(), whom.getUUID());
		return bout == null ? 0 : bout.one.equals(who.getUUID()) ? bout.ones : bout.others;
	}

	private static void tells(LivingEntity who, LivingEntity against, Bout bout) {
		if (who instanceof ServerPlayer player) {
			boolean first = bout.one.equals(who.getUUID());
			int own = first ? bout.ones : bout.others, theirs = first ? bout.others : bout.ones;
			String how = own >= TOUCHES ? "won" : theirs >= TOUCHES ? "beaten" : "touch";
			player.sendOverlayMessage(Component.translatable("hold.jaymospowers.spar." + how, own, theirs, against.getDisplayName())
				.withStyle(how.equals("won") ? ChatFormatting.GREEN : how.equals("beaten") ? ChatFormatting.RED : ChatFormatting.GOLD));
		}
	}

	private static void done(LivingEntity won, LivingEntity lost) {
		for (Partner one : PARTNERS.values()) {
			if (one.over == 0 && (one.man == won || one.man == lost)) {
				one.over = one.man.level().getServer().getTickCount();
				ZFighterKingdoms.say(one.man, Component.translatable(KEY + (one.man == won ? "spar.won." : "spar.lost.") + one.man.getRandom().nextInt(3)), COLOR, 24.0);
			}
		}
	}

	// ---------------------------------------------------------------- one of the Patrol

	/** {@code player} talks to one of those training. */
	static void talk(ServerPlayer player, LivingEntity npc) {
		if (PARTNERS.containsKey(player.getUUID())) {
			ZFighterKingdoms.say(npc, Component.translatable(KEY + "spar.busy"), COLOR, 16.0);
			return;
		}
		ZFighterNpcs.ask(player, npc, Component.translatable(KEY + "spar.hello." + npc.getRandom().nextInt(2)), List.of(
			ZFighterNpcs.Option.of(KEY + "opt.spar", true, () -> starts(player, false)),
			ZFighterNpcs.Option.of(KEY + "opt.spar_hard", true, () -> starts(player, true)),
			ZFighterNpcs.Option.of(KEY + "opt.baton", !player.getInventory().contains(stack -> stack.is(PatrolBaton.ITEM)), () -> lends(player))));
	}

	private static void starts(ServerPlayer player, boolean hard) {
		if (!on(player) || PARTNERS.containsKey(player.getUUID())) {
			return;
		}
		ServerLevel hold = player.level();
		PathfinderMob man = PatrolPost.partner(hold, FarwatchHold.at(new HoldPlan.Spot(-9.5, HoldPlan.TRAINING + 1.0, 0.5, -90.0F)), -90.0F, hard ? 1 : 0);
		if (man != null) {
			PARTNERS.put(player.getUUID(), new Partner(man, hard, hold.getServer().getTickCount() + 60));
			ZFighterKingdoms.say(man, Component.translatable(KEY + "spar.begin", TOUCHES), COLOR, 24.0);
		}
	}

	private static void lends(ServerPlayer player) {
		ItemStack baton = new ItemStack(PatrolBaton.ITEM);
		CustomData.update(DataComponents.CUSTOM_DATA, baton, tag -> tag.putBoolean(LENT, true));
		if (player.getInventory().add(baton)) {
			LENDING.add(player.getUUID());
		}
	}

	static boolean lent(ItemStack stack) {
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		return data != null && data.copyTag().getBooleanOr(LENT, false);
	}

	static void tick(MinecraftServer server, int now) {
		if (now % 20 == 0) {
			BOUTS.removeIf(bout -> now - bout.last > STALE);
			TOUCHED.values().removeIf(at -> now - at > AGAIN);
			LENDING.removeIf(id -> {
				ServerPlayer player = server.getPlayerList().getPlayer(id);
				if (player == null || on(player)) {
					return false;
				}
				// (handed back at the door)
				for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
					if (lent(player.getInventory().getItem(i))) {
						player.getInventory().setItem(i, ItemStack.EMPTY);
					}
				}
				return true;
			});
		}
		PARTNERS.entrySet().removeIf(entry -> {
			Partner one = entry.getValue();
			ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
			boolean over = one.over > 0 && now - one.over > 50;
			if (one.man.isRemoved() || over || player == null || !player.isAlive() || !on(player)) {
				one.man.discard();
				return true;
			}
			if (one.over == 0 && now % 2 == 0) {
				fights(one, player, now);
			} else if (one.over > 0) {
				one.man.getNavigation().stop();
			}
			return false;
		});
	}

	private static void fights(Partner one, ServerPlayer player, int now) {
		PathfinderMob man = one.man;
		man.getLookControl().setLookAt(player, 30.0F, 30.0F);
		if (!on(man)) {
			Vec3 back = FarwatchHold.at(new HoldPlan.Spot(-4.5, HoldPlan.TRAINING + 1.0, 0.5, 0.0F));
			man.teleportTo(back.x, back.y, back.z);
		}
		if (man.distanceTo(player) > REACH) {
			if (now % 6 == 0) {
				man.getNavigation().moveTo(player, one.hard ? 1.3 : 1.0);
			}
			return;
		}
		man.getNavigation().stop();
		if (now < one.next || !man.hasLineOfSight(player)) {
			return;
		}
		one.next = now + (one.hard ? HARD : EASY) + man.getRandom().nextInt(12);
		man.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.hurtServer(player.level(), player.level().damageSources().mobAttack(man), 1.0F);
	}
}
