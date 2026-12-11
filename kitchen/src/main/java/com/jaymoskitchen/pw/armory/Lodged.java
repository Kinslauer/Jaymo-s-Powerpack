package com.jaymoskitchen.pw.armory;

import com.jaymoskitchen.pw.JaymosPowers;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * Weapons stuck in a body: Kitchen's port of Powers' Lodged, for the weapon throw ({@link ThrownWeapon}). A thrown weapon
 * that bites ({@link #biting}: an axe, a dagger, a knife, a hatchet, a cleaver...) and leaves what it struck alive stays in
 * it, where it struck ({@link #SPOTS}: the face, the back of the head, the chest, the back), until somebody pulls it out
 * with an empty hand's use, which hurts them. It drops where they die. Shown to everyone (client {@code LodgedLayer}).
 * <p>
 * Left out of Powers' (they aren't the throw): zombies rising with a weapon in them, and a finisher's killing stroke
 * leaving the blade in the body.
 */
public final class Lodged {
	/** Most weapons stuck in one body. */
	static final int MOST = 3;
	/** Pulling one free hurts them this much. */
	static final float PULL_HURT = 2.0F;

	/** Where each stuck weapon sits ({@link #SPOTS}), one for each in {@link #LODGED}; a missing one sits where its place in line says. */
	public static final int BACK = -1, CHEST = 3, FACE = 4, NAPE = 5;
	/** Words in an item's name that make a thrown weapon bite and stay in (besides the axes). */
	static final String[] BITING_WORDS = {"dagger", "knife", "kunai", "hatchet", "cleaver", "tomahawk", "throwing_axe", "throwing_star",
		"shuriken", "sickle", "claw_hammer"};
	/** A thrown weapon that struck at or above this share of the body's height struck the head. */
	static final float HEAD_FROM = 0.78F;

	/** What's stuck in a body (shown to everyone). */
	public static final AttachmentType<List<ItemStack>> LODGED = AttachmentRegistry.create(JaymosPowers.id("lodged"),
		builder -> builder.persistent(ItemStack.CODEC.listOf()).syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** Where what's stuck in a body sits, one for each stuck weapon ({@link #BACK}, {@link #CHEST}, {@link #FACE}, {@link #NAPE}). */
	public static final AttachmentType<List<Integer>> SPOTS = AttachmentRegistry.create(JaymosPowers.id("lodged_spots"),
		builder -> builder.persistent(Codec.INT.listOf()).syncWith(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	private Lodged() {
	}

	public static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register((dead, source) -> {
			List<ItemStack> stuck = dead.getAttached(LODGED);
			if (stuck != null && dead.level() instanceof ServerLevel level) {
				dead.removeAttached(LODGED);
				dead.removeAttached(SPOTS);
				stuck.forEach(stack -> dead.spawnAtLocation(level, stack.copy()));
			}
		});
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty() || player.isSpectator()
				|| !(entity instanceof LivingEntity body) || !body.isAlive() || stuck(body).isEmpty()) {
				return InteractionResult.PASS;
			}
			if (world instanceof ServerLevel level) {
				pull(level, player, body);
			}
			return InteractionResult.SUCCESS;
		});
	}

	/** What's stuck in {@code body}. */
	public static List<ItemStack> stuck(LivingEntity body) {
		List<ItemStack> stuck = body.getAttached(LODGED);
		return stuck == null ? List.of() : stuck;
	}

	/** Sticks {@code stack} in {@code body} at {@code spot} ({@link #BACK}, {@link #CHEST}, {@link #FACE}, {@link #NAPE}), if there's room. */
	public static boolean lodge(LivingEntity body, ItemStack stack, int spot) {
		List<ItemStack> stuck = new ArrayList<>(stuck(body));
		if (stuck.size() >= MOST || stack.isEmpty()) {
			return false;
		}
		List<Integer> spots = spots(body, stuck.size());
		stuck.add(stack.copyWithCount(1));
		spots.add(spot);
		body.setAttached(LODGED, List.copyOf(stuck));
		body.setAttached(SPOTS, List.copyOf(spots));
		return true;
	}

	/** Where the first {@code count} weapons stuck in {@code body} sit (a missing one, or one past a cleared list, at {@link #BACK}). */
	public static List<Integer> spots(LivingEntity body, int count) {
		List<Integer> had = body.getAttachedOrElse(SPOTS, List.of());
		List<Integer> out = new ArrayList<>(count + 1);
		for (int i = 0; i < count; i++) {
			out.add(i < had.size() ? had.get(i) : BACK);
		}
		return out;
	}

	private static ItemStack takeLast(LivingEntity body) {
		List<ItemStack> stuck = new ArrayList<>(stuck(body));
		if (stuck.isEmpty()) {
			return ItemStack.EMPTY;
		}
		List<Integer> spots = spots(body, stuck.size());
		ItemStack out = stuck.removeLast();
		spots.removeLast();
		if (stuck.isEmpty()) {
			body.removeAttached(LODGED);
			body.removeAttached(SPOTS);
		} else {
			body.setAttached(LODGED, List.copyOf(stuck));
			body.setAttached(SPOTS, List.copyOf(spots));
		}
		return out;
	}

	/** {@code player} pulls the last weapon stuck in {@code body} free, into their empty hand. */
	private static void pull(ServerLevel level, Player player, LivingEntity body) {
		ItemStack out = takeLast(body);
		if (out.isEmpty()) {
			return;
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, out);
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		body.hurtServer(level, level.damageSources().playerAttack(player), PULL_HURT);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 0.7F);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, body.getX(), body.getY(0.6), body.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
	}

	/**
	 * A thrown weapon struck {@code body} and left it alive, at {@code hit}, flying {@code way}: one that bites stays in,
	 * where it struck. Not in someone in creative or spectator, nor in a body that has no flesh to hold it (an armour stand).
	 */
	static boolean thrownIn(LivingEntity body, ItemStack weapon, Vec3 hit, Vec3 way) {
		if (!body.isAlive() || !biting(weapon) || body instanceof ArmorStand
			|| body instanceof Player player && (player.isCreative() || player.isSpectator())) {
			return false;
		}
		return lodge(body, weapon, spotFor(body, hit, way));
	}

	/** Whether a thrown {@code stack} bites into what it strikes and stays: the axes, and blades and claws by their names. */
	public static boolean biting(ItemStack stack) {
		if (stack.isEmpty()) {
			return false;
		}
		if (stack.is(ItemTags.AXES)) {
			return true;
		}
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		for (String word : BITING_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/** Where something flying {@code way} that struck {@code body} at {@code hit} sits: the head or the trunk, from in front or behind. */
	static int spotFor(LivingEntity body, Vec3 hit, Vec3 way) {
		double yaw = Math.toRadians(body.yBodyRot);
		double forwardX = -Math.sin(yaw), forwardZ = Math.cos(yaw);
		// flying against the way it faces: it came from in front
		boolean front = way.x * forwardX + way.z * forwardZ < 0.0;
		boolean head = hit.y >= body.getY() + body.getBbHeight() * HEAD_FROM;
		return head ? front ? FACE : NAPE : front ? CHEST : BACK;
	}
}
