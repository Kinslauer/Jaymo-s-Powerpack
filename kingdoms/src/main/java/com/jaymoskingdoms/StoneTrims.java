package com.jaymoskingdoms;

import com.jaymoskingdoms.money.Money;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.npc.villager.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;

/**
 * Trimming a Stoneborn's stone ({@link StoneGrowth}) with a pickaxe, Andy's picks (2026-12-11): hold a pickaxe, sneak and
 * keep the use button down with nothing in front of you, and {@link #HOLD_TICKS} of chipping take your own stone back a
 * stage; the same on another Stoneborn (a player, or a villager who likes you) trims theirs. Each trim wears the pickaxe
 * one use, like mining a block. Let go, stop sneaking or put the pickaxe away and the trim stops. A villager can trim you
 * through talk too ({@code McaDialogueMixin}): one who likes you for nothing, a mason for anyone for a coin.
 */
public final class StoneTrims {
	/** Ticks of chipping a trim takes (two seconds); how long the use button may go unheard before the trim stops (it repeats every 4). */
	static final int HOLD_TICKS = 40, LET_GO_TICKS = 7;
	/** A chip's sound every this many ticks. */
	static final int CHIP_EVERY = 5;
	/** MCA hearts a villager needs for you to trim them, or for them to trim you for nothing. */
	public static final int LIKES_HEARTS = 10;
	/** How far another may be to be trimmed (blocks). */
	static final double REACH = 3.5;

	/** A trim under way: whose stone (an entity id), when it began, when the button was last heard. */
	private record Trim(int target, long began, long heard) {
	}

	private static final Map<UUID, Trim> UNDER_WAY = new HashMap<>();

	/** MCA's main-menu answer: trim my stone. */
	public static final String ANSWER = "jaymoskingdoms_trim_stone";
	/** What a mason asks of one who isn't a friend (silver coins). */
	static final int MASON_FEE = 1;

	private StoneTrims() {
	}

	/** Whether {@code v} offers to trim {@code player}'s stone: there's some to trim, and they like you or are a mason. */
	public static boolean canOffer(ServerPlayer player, Villager v) {
		return StoneGrowth.trimmable(player) && !v.isBaby() && (McaBridge.hearts(v, player) >= LIKES_HEARTS || mason(v));
	}

	private static boolean mason(Villager v) {
		return v.getVillagerData().profession().is(VillagerProfession.MASON);
	}

	/** "Trim my stone": {@code v} chips a stage off {@code player}, free for a friend, a coin to a mason; what they say to it. */
	public static Component byTalk(ServerPlayer player, Villager v) {
		if (!StoneGrowth.trimmable(player)) {
			return Component.translatable("talk.jaymoskingdoms.trim_stone.nothing");
		}
		boolean friend = McaBridge.hearts(v, player) >= LIKES_HEARTS;
		if (!friend) {
			if (!mason(v)) {
				return Component.translatable("talk.jaymoskingdoms.trim_stone.nothing");
			}
			if (!Money.charge(player, Money.worth(MASON_FEE))) {
				return Component.translatable("talk.jaymoskingdoms.trim_stone.poor");
			}
		}
		StoneGrowth.trim(player);
		v.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		return Component.translatable(friend ? "talk.jaymoskingdoms.trim_stone.friend" : "talk.jaymoskingdoms.trim_stone.paid");
	}

	static void register() {
		UseItemCallback.EVENT.register((player, level, hand) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !pickaxe(player) || !StoneGrowth.grows(player)
				|| StoneGrowth.stage(player) <= StoneGrowth.TRIMMED
				|| player.pick(player.blockInteractionRange(), 1.0F, false).getType() != HitResult.Type.MISS) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp) {
				hold(sp, sp);
			}
			return InteractionResult.SUCCESS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !pickaxe(player) || !(entity instanceof LivingEntity target) || !StoneGrowth.grows(target)
				|| StoneGrowth.stage(target) <= StoneGrowth.TRIMMED) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp) {
				if (target instanceof Villager v && McaBridge.hearts(v, sp) < LIKES_HEARTS) {
					// a villager who doesn't like you won't hold still for it
					return InteractionResult.PASS;
				}
				hold(sp, target);
			}
			return InteractionResult.SUCCESS;
		});
		ServerTickEvents.END_SERVER_TICK.register(StoneTrims::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> UNDER_WAY.clear());
	}

	private static boolean pickaxe(Player player) {
		return player.getMainHandItem().is(ItemTags.PICKAXES) && !player.isSpectator();
	}

	/** The use button heard again: a trim of {@code target} by {@code by} starts or goes on. */
	private static void hold(ServerPlayer by, LivingEntity target) {
		long now = by.level().getGameTime();
		Trim t = UNDER_WAY.get(by.getUUID());
		if (t == null || t.target() != target.getId()) {
			t = new Trim(target.getId(), now, now);
		} else {
			t = new Trim(t.target(), t.began(), now);
		}
		UNDER_WAY.put(by.getUUID(), t);
	}

	private static void tick(MinecraftServer server) {
		Iterator<Map.Entry<UUID, Trim>> it = UNDER_WAY.entrySet().iterator();
		while (it.hasNext()) {
			Map.Entry<UUID, Trim> e = it.next();
			ServerPlayer by = server.getPlayerList().getPlayer(e.getKey());
			Trim t = e.getValue();
			Entity target = by == null ? null : by.level().getEntity(t.target());
			long now = by == null ? 0L : by.level().getGameTime();
			boolean self = target == by;
			if (by == null || !(target instanceof LivingEntity living) || !living.isAlive() || !pickaxe(by) || now - t.heard() > LET_GO_TICKS
				|| self && !by.isShiftKeyDown() || !self && by.distanceTo(target) > REACH) {
				it.remove();
				continue;
			}
			ServerLevel level = (ServerLevel) by.level();
			long held = now - t.began();
			if (held % CHIP_EVERY == 0) {
				level.playSound(null, living.getX(), living.getY(), living.getZ(), SoundEvents.STONE_HIT, SoundSource.PLAYERS, 0.7F,
					0.9F + level.getRandom().nextFloat() * 0.3F);
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, StoneGrowth.stoneOf(living).defaultBlockState()), living.getX(),
					living.getY() + living.getBbHeight() * 0.85, living.getZ(), 3, 0.2, 0.15, 0.2, 0.02);
				by.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			if (held >= HOLD_TICKS) {
				it.remove();
				if (StoneGrowth.trim(living)) {
					ItemStack tool = by.getMainHandItem();
					tool.hurtAndBreak(1, by, EquipmentSlot.MAINHAND);
				}
			}
		}
	}
}
