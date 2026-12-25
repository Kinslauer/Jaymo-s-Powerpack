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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import io.netty.buffer.ByteBuf;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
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
 * <p>
 * Andy's picks (2026-12-18, "same in Vanilla+"): anything with an edge or a point sticks ({@link #biting}), from the
 * combat-mode throw, Hold Drop to Throw KKP's hold-Q with half a charge ({@code HoldDropLodgeMixin}) and a trident; hard
 * armour where it lands can turn it to their feet ({@link #turned}); the arms and legs are spots of their own
 * ({@link #spotFor}); what it does there is {@link LodgedHurts}. You pull your own out from the ] wheel ({@link PullOwn}).
 */
public final class Lodged {
	/** Most weapons stuck in one body. */
	static final int MOST = 3;
	/** Pulling one free hurts them this much. */
	static final float PULL_HURT = 2.0F;

	/** Where each stuck weapon sits ({@link #SPOTS}), one for each in {@link #LODGED}; a missing one sits where its place in line says. */
	public static final int BACK = -1, CHEST = 3, FACE = 4, NAPE = 5;
	/** The limbs' spots: the left and right arm, the left and right leg (only on bodies shaped like a person's, {@link #spotFor}). */
	public static final int ARM_L = 6, ARM_R = 7, LEG_L = 8, LEG_R = 9;
	/** What a spot is part of ({@link #region}): the head, an arm, a leg, the trunk. */
	public static final int HEAD = 0, ARM = 1, LEG = 2, TRUNK = 3;
	/** Words in an item's name that make a thrown weapon bite and stay in (besides the axes). */
	static final String[] BITING_WORDS = {"dagger", "knife", "kunai", "hatchet", "cleaver", "tomahawk", "throwing_axe", "throwing_star",
		"shuriken", "sickle", "claw_hammer", "throwing_stick"};
	/** Words for a point or an edge in a weapon's name, for those {@code Dismember.blade} doesn't know by tag (unless it's blunt). */
	static final String[] POINT_WORDS = {"spear", "javelin", "pike", "lance", "trident", "harpoon", "dart", "glaive", "halberd", "scythe",
		"sword", "blade", "katana", "rapier", "sabre", "saber", "scimitar", "machete", "dirk", "stiletto", "tanto", "shiv"};
	/** A thrown weapon that struck at or above this share of the body's height struck the head. */
	static final float HEAD_FROM = 0.78F;
	/** Under this share of the body's height it struck a leg (on a body shaped like a person's). */
	static final float LEG_UNDER = 0.4F;
	/** This far to one side of the middle (blocks, across a player-wide body), between the legs and the head, it struck an arm. */
	static final double ARM_OUT = 0.18;
	/** A body this tall or taller and this narrow or narrower is shaped like a person's: it has arms and legs to be struck in. */
	static final float PERSON_TALL = 1.4F, PERSON_NARROW = 0.8F;
	/** A throw sticks only with at least this much of a full charge behind it (Hold Drop to Throw's hold-Q). */
	public static final float STICK_CHARGE = 0.5F;
	/** Hard armour where it lands turns it: this much chance per point of armour, per point of toughness, and at most. */
	static final float TURN_ARMOR = 0.03F, TURN_TOUGHNESS = 0.1F, TURN_MOST = 0.75F;

	/** What's stuck in a body (shown to everyone). */
	public static final AttachmentType<List<ItemStack>> LODGED = AttachmentRegistry.create(JaymosPowers.id("lodged"),
		builder -> builder.persistent(ItemStack.CODEC.listOf()).syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** Where what's stuck in a body sits, one for each stuck weapon ({@link #BACK}, {@link #CHEST}, {@link #FACE}, {@link #NAPE}). */
	public static final AttachmentType<List<Integer>> SPOTS = AttachmentRegistry.create(JaymosPowers.id("lodged_spots"),
		builder -> builder.persistent(Codec.INT.listOf()).syncWith(ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), AttachmentSyncPredicate.all()));

	private Lodged() {
	}

	/** The ] wheel's Pull it out: the last blade stuck in you comes out. */
	public record PullOwn() implements CustomPacketPayload {
		public static final Type<PullOwn> TYPE = new Type<>(JaymosPowers.id("lodged_pull_own"));
		public static final StreamCodec<ByteBuf, PullOwn> CODEC = StreamCodec.unit(new PullOwn());

		@Override
		public Type<PullOwn> type() {
			return TYPE;
		}
	}

	public static void init() {
		LodgedHurts.init();
		PayloadTypeRegistry.serverboundPlay().register(PullOwn.TYPE, PullOwn.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(PullOwn.TYPE, (payload, ctx) -> pullOwn(ctx.player()));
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
		LodgedHurts.track(body);
		return true;
	}

	/** What {@code spot} is part of: {@link #HEAD}, {@link #ARM}, {@link #LEG} or {@link #TRUNK} (the back, the chest). */
	public static int region(int spot) {
		return switch (spot) {
			case FACE, NAPE -> HEAD;
			case ARM_L, ARM_R -> ARM;
			case LEG_L, LEG_R -> LEG;
			default -> TRUNK;
		};
	}

	/** How many weapons are stuck in {@code body}'s {@link #region}s, by region (head, arm, leg, trunk). Either side (synced). */
	public static int[] counts(LivingEntity body) {
		int[] counts = new int[4];
		List<ItemStack> stuck = stuck(body);
		if (stuck.isEmpty()) {
			return counts;
		}
		for (int spot : spots(body, stuck.size())) {
			counts[region(spot)]++;
		}
		return counts;
	}

	/** Whether something is stuck in one of {@code body}'s legs (no sprinting, no dodging). Either side. */
	public static boolean inLeg(LivingEntity body) {
		return counts(body)[LEG] > 0;
	}

	/** {@code player} pulls the last blade stuck in them out (the ] wheel): it hurts, and it ends what it was doing. */
	static void pullOwn(ServerPlayer player) {
		if (!player.isAlive() || !(player.level() instanceof ServerLevel level) || stuck(player).isEmpty()) {
			return;
		}
		ItemStack out = takeLast(player);
		// the blade is in hand (or the pack) before the pull hurts: a pull that kills drops it with the rest of their things
		if (player.getMainHandItem().isEmpty()) {
			player.setItemInHand(InteractionHand.MAIN_HAND, out);
		} else if (!player.getInventory().add(out)) {
			player.drop(out, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		player.hurtServer(level, level.damageSources().generic(), PULL_HURT);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 0.7F);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, player.getX(), player.getY(0.6), player.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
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

	static ItemStack takeLast(LivingEntity body) {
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
	 * A thrown weapon ({@code thrown}, carrying {@code weapon}) struck {@code body} and left it alive, at {@code hit}, flying
	 * {@code way}: one that bites stays in where it struck, or hard armour there turns it and it drops at their feet. Either
	 * way the thrown one is gone and this is true; false leaves it to bounce off as before. Not in someone in creative or
	 * spectator, nor in a body that has no flesh to hold it (an armour stand).
	 */
	public static boolean stickThrown(Entity thrown, LivingEntity body, ItemStack weapon, Vec3 hit, Vec3 way) {
		if (thrown.isRemoved()) {
			// (something took it as it struck: a throwing stick stakes a vampire, Jaymo's Kingdoms' Stakes)
			return true;
		}
		if (!(body.level() instanceof ServerLevel level) || !body.isAlive() || !biting(weapon) || weapon.is(ItemTags.ARROWS)
			|| body instanceof ArmorStand || body instanceof Player player && (player.isCreative() || player.isSpectator())
			|| stuck(body).size() >= MOST) {
			return false;
		}
		int spot = spotFor(body, hit, way);
		if (turned(body, spot)) {
			ItemEntity dropped = new ItemEntity(level, body.getX(), body.getY() + 0.2, body.getZ(), weapon.copyWithCount(1));
			dropped.setDeltaMovement((level.getRandom().nextDouble() - 0.5) * 0.1, 0.15, (level.getRandom().nextDouble() - 0.5) * 0.1);
			dropped.setDefaultPickUpDelay();
			level.addFreshEntity(dropped);
			level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.ANVIL_LAND, SoundSource.NEUTRAL, 0.3F, 1.8F);
			level.sendParticles(ParticleTypes.CRIT, hit.x, hit.y, hit.z, 6, 0.1, 0.1, 0.1, 0.2);
			thrown.discard();
			return true;
		}
		if (!lodge(body, weapon, spot)) {
			return false;
		}
		level.playSound(null, hit.x, hit.y, hit.z, SoundEvents.TRIDENT_HIT, SoundSource.NEUTRAL, 0.8F, 0.9F);
		LodgedHurts.struck(level, body, spot, thrown instanceof Projectile projectile && projectile.getOwner() instanceof LivingEntity by ? by : null);
		thrown.discard();
		return true;
	}

	/** Whether hard armour where {@code spot} is (a helmet, a chestplate for the trunk and arms, leggings) turns what struck {@code body}. */
	static boolean turned(LivingEntity body, int spot) {
		EquipmentSlot slot = switch (region(spot)) {
			case HEAD -> EquipmentSlot.HEAD;
			case LEG -> EquipmentSlot.LEGS;
			default -> EquipmentSlot.CHEST;
		};
		ItemStack worn = body.getItemBySlot(slot);
		if (worn.isEmpty()) {
			return false;
		}
		double[] hard = new double[2];
		worn.forEachModifier(slot, (attribute, modifier) -> {
			if (modifier.operation() != AttributeModifier.Operation.ADD_VALUE) {
				return;
			}
			if (attribute.is(Attributes.ARMOR)) {
				hard[0] += modifier.amount();
			} else if (attribute.is(Attributes.ARMOR_TOUGHNESS)) {
				hard[1] += modifier.amount();
			}
		});
		float chance = Math.min(TURN_MOST, (float) (hard[0] * TURN_ARMOR + hard[1] * TURN_TOUGHNESS));
		return chance > 0.0F && body.getRandom().nextFloat() < chance;
	}

	/** Whether a thrown {@code stack} bites into what it strikes and stays: anything with an edge or a point, and the old biters by name. */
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
		if (com.jaymoskitchen.pw.core.Fractures.blunt(stack)) {
			return false;
		}
		if (com.jaymoskitchen.pw.core.Dismember.blade(stack) || stack.is(ItemTags.SPEARS) || stack.is(Items.TRIDENT)) {
			return true;
		}
		for (String word : POINT_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Where something flying {@code way} that struck {@code body} at {@code hit} sits: the head (the face or the back of
	 * it); on a body shaped like a person's, low down a leg, and to one side between an arm; else the trunk, from in front
	 * or behind.
	 */
	static int spotFor(LivingEntity body, Vec3 hit, Vec3 way) {
		double yaw = Math.toRadians(body.yBodyRot);
		double forwardX = -Math.sin(yaw), forwardZ = Math.cos(yaw);
		// flying against the way it faces: it came from in front
		boolean front = way.x * forwardX + way.z * forwardZ < 0.0;
		double up = (hit.y - body.getY()) / Math.max(0.1, body.getBbHeight());
		if (up >= HEAD_FROM) {
			return front ? FACE : NAPE;
		}
		if (body.getBbHeight() >= PERSON_TALL && body.getBbWidth() <= PERSON_NARROW) {
			// across the body: its own right is to the right of the way it faces
			double across = (hit.x - body.getX()) * -Math.cos(yaw) + (hit.z - body.getZ()) * -Math.sin(yaw);
			if (up < LEG_UNDER) {
				return across >= 0.0 ? LEG_R : LEG_L;
			}
			if (Math.abs(across) > ARM_OUT * body.getBbWidth() / 0.6) {
				return across > 0.0 ? ARM_R : ARM_L;
			}
		}
		return front ? CHEST : BACK;
	}
}
