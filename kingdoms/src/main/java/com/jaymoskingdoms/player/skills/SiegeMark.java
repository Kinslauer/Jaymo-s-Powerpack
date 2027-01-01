package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.FieldMortar;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.ScreenGlow;
import com.jaymoskingdoms.powder.PocketMortar;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Siege Mark (Tinkerer tree, Mythos track c2, after Mercenaries &amp; Artificers' Siege Cascade; our own code): with a
 * field-mortar shell in hand, sneak and the class key marks the foes in a cone before you ({@link #RANGE} blocks, about
 * {@link #CONE_DEGREES} degrees across), the nearest {@link #MOST}. Your pocket mortar and any field mortar you set down,
 * within {@link #MORTAR_REACH} blocks, answer: one real shell (from your pack, the one in hand first) at each marked foe,
 * {@link #SHOT_EVERY} ticks apart, the mortars taking turns. The marked glow on your screen till the shells are down.
 */
public final class SiegeMark {
	/** The Tinkerer node. */
	public static final String NODE = "tinker_siege_mark";
	/** The cone: how far (blocks) and how wide (degrees, edge to edge). */
	static final double RANGE = 24.0, CONE_DEGREES = 30.0;
	/** How near a mortar must be to answer (blocks). */
	static final double MORTAR_REACH = 32.0;
	/** The most foes one mark picks, the ticks between its shells, the wait before the next mark, how long the marked glow. */
	static final int MOST = 4, SHOT_EVERY = 10, WAIT = 40, GLOW_TICKS = 100;
	/** The mark's colour. */
	static final int RED = 0xD8402A;

	/** A shell on its way: which mortar, at whom, from whose pack, when. */
	private record Shot(ServerLevel level, UUID player, UUID mortar, UUID foe, long at) {
	}

	private static final List<Shot> SHOTS = new ArrayList<>();
	private static final Map<UUID, Long> WAITS = new HashMap<>();

	private SiegeMark() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(SiegeMark::tick);
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			SHOTS.clear();
			WAITS.clear();
		});
	}

	/** Sneak and the class key: a mark, if {@code player} has the node and a shell in hand. False leaves the key to the Field Kit. */
	static boolean key(ServerPlayer player) {
		if (ClassTrees.has(player, NODE) <= 0 || !(player.level() instanceof ServerLevel level) || shellHand(player) == null) {
			return false;
		}
		long now = level.getGameTime();
		if (WAITS.getOrDefault(player.getUUID(), 0L) > now) {
			return true;
		}
		List<Entity> mortars = mortars(level, player);
		if (mortars.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.siege_mark.no_mortar"));
			return true;
		}
		List<LivingEntity> foes = foes(level, player);
		int shells = player.isCreative() ? MOST : shells(player);
		if (foes.size() > shells) {
			foes = foes.subList(0, shells);
		}
		if (foes.isEmpty()) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.siege_mark.no_foe"));
			return true;
		}
		WAITS.put(player.getUUID(), now + WAIT);
		List<Integer> ids = new ArrayList<>();
		for (int i = 0; i < foes.size(); i++) {
			LivingEntity foe = foes.get(i);
			ids.add(foe.getId());
			SHOTS.add(new Shot(level, player.getUUID(), mortars.get(i % mortars.size()).getUUID(), foe.getUUID(), now + (long) (i + 1) * SHOT_EVERY));
			Fx.ring(level, foe.position().add(0.0, 0.1, 0.0), 1.2F, RED);
		}
		ScreenGlow.show(player, ids, GLOW_TICKS);
		level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.SPYGLASS_USE, SoundSource.PLAYERS, 1.0F, 0.8F);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.siege_mark.marked", foes.size()));
		return true;
	}

	/** The hand holding a field-mortar shell, or null. */
	private static @Nullable InteractionHand shellHand(ServerPlayer player) {
		for (InteractionHand hand : InteractionHand.values()) {
			if (player.getItemInHand(hand).is(FieldMortar.SHELL)) {
				return hand;
			}
		}
		return null;
	}

	/** The shells {@code player} carries. */
	private static int shells(ServerPlayer player) {
		int n = 0;
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(FieldMortar.SHELL)) {
				n += stack.getCount();
			}
		}
		return n;
	}

	/** Takes one shell from {@code player}: the one in hand first, then the pack (a creative player needs none). */
	private static boolean takeShell(ServerPlayer player) {
		if (player.isCreative()) {
			return true;
		}
		InteractionHand hand = shellHand(player);
		if (hand != null) {
			player.getItemInHand(hand).shrink(1);
			return true;
		}
		for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
			ItemStack stack = player.getInventory().getItem(i);
			if (stack.is(FieldMortar.SHELL)) {
				stack.shrink(1);
				return true;
			}
		}
		return false;
	}

	/** {@code player}'s pocket mortar and the field mortars they set down, within reach, nearest first. */
	private static List<Entity> mortars(ServerLevel level, ServerPlayer player) {
		AABB box = player.getBoundingBox().inflate(MORTAR_REACH);
		double r2 = MORTAR_REACH * MORTAR_REACH;
		List<Entity> out = new ArrayList<>();
		out.addAll(level.getEntitiesOfClass(PocketMortar.class, box, m -> player.getUUID().equals(m.owner()) && m.distanceToSqr(player) <= r2));
		out.addAll(level.getEntitiesOfClass(FieldMortar.class, box, m -> m.answers(level, player) && m.distanceToSqr(player) <= r2));
		out.sort(Comparator.comparingDouble(m -> m.distanceToSqr(player)));
		return out;
	}

	/** The foes in the cone before {@code player} that they can see, nearest first, at most {@link #MOST}. */
	private static List<LivingEntity> foes(ServerLevel level, ServerPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle();
		double cos = Math.cos(Math.toRadians(CONE_DEGREES / 2.0));
		List<LivingEntity> out = new ArrayList<>(level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(RANGE), e -> {
			if (e == player || !e.isAlive() || e.isSpectator() || SmokeScreen.allied(player, e)) {
				return false;
			}
			boolean foe = e instanceof Enemy || e instanceof Mob mob && mob.getTarget() != null && SmokeScreen.allied(player, mob.getTarget());
			Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
			return foe && to.length() <= RANGE && to.normalize().dot(look) >= cos && player.hasLineOfSight(e);
		}));
		out.sort(Comparator.comparingDouble(e -> e.distanceToSqr(player)));
		return out.size() > MOST ? out.subList(0, MOST) : out;
	}

	private static void tick(MinecraftServer server) {
		if (SHOTS.isEmpty()) {
			return;
		}
		List<Shot> due = new ArrayList<>();
		SHOTS.removeIf(shot -> {
			if (shot.level.getGameTime() >= shot.at) {
				due.add(shot);
				return true;
			}
			return false;
		});
		for (Shot shot : due) {
			ServerPlayer player = server.getPlayerList().getPlayer(shot.player);
			Entity mortar = shot.level.getEntity(shot.mortar);
			Entity foe = shot.level.getEntity(shot.foe);
			if (player == null || mortar == null || !mortar.isAlive() || !(foe instanceof LivingEntity target) || !target.isAlive()
				|| !takeShell(player)) {
				continue;
			}
			if (mortar instanceof PocketMortar pocket) {
				pocket.markShot(shot.level, player, target.position());
			} else if (mortar instanceof FieldMortar field) {
				field.markShot(shot.level, player, target.position());
			}
		}
	}
}
