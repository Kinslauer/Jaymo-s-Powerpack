package com.jaymospowers.armory;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.finisher.Finishers;
import com.jaymospowers.core.wounds.BodyPart;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.jspecify.annotations.Nullable;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

/**
 * (0.18.118, Motion patch 8) Stuck weapons. Andy: "You can throw daggers at them or sometimes the run through
 * animation will leave your sword stuck in them because you are less experienced, axes get stuck with higher frequencies
 * but both low."
 * <ul>
 * <li>Some zombies rise with a weapon stuck in them ({@link #ZOMBIE_CHANCE}): on first sight of a player they wrench it
 * out and fight with it, and it drops when they die.</li>
 * <li>A thrown weapon that bites ({@link #biting}: a dagger, a knife, a hatchet, an axe, a cleaver...) and leaves what it
 * struck alive stays in it, anyone at all (Andy, 2026-12-01, after a Dying Light clip of a hammer left in a runner's head),
 * where it struck ({@link #SPOTS}: the face, the back of the head, the chest, the back), until somebody pulls it out.</li>
 * <li>Whatever is stuck in a living body ({@link #LODGED}, shown to all) is pulled free by an empty hand's use, which
 * hurts them; it drops where they die.</li>
 * <li>A finisher's killing stroke can leave your weapon stuck in the body: Run Through {@link #RUN_THROUGH}, Stabbed
 * Through {@link #STAB_THROUGH}, Executioner {@link #EXECUTIONER}, each shrinking with the bladed kills you've made
 * ({@link #KILLS}). It stays standing in the body until you go and take it.</li>
 * </ul>
 * Andy (2026-12-18, a clip of a dagger bouncing off an NPC): "Thrown bladed weapons that land should embed within targets
 * and make it harder for them to continue fighting before removing." His picks: anything with an edge or a point sticks
 * ({@link #biting}), from either throw (Hold Drop to Throw KKP's hold-Q too, {@code HoldDropLodgeMixin}, and a trident),
 * once the throw had half a charge; hard armour where it lands can turn it ({@link #turned}), and then it drops at their
 * feet. It hinders by where it went in ({@link LodgedHurts}): the head, an arm ({@link #ARM_L}, {@link #ARM_R}), a leg
 * ({@link #LEG_L}, {@link #LEG_R}) or the body. Pulling one out ends that and leaves a bleeding cut, deeper for a big blade
 * or the head ({@code TakenCare.bleedPulled}).
 */
public final class Lodged {
	/** Most weapons stuck in one body. */
	static final int MOST = 3;
	/** A natural zombie's chance to rise with a weapon in it. */
	static final float ZOMBIE_CHANCE = 0.07F;
	/** What's stuck in them: worn down to between these (of its durability). */
	static final float WORN_MIN = 0.3F, WORN_MAX = 0.8F;
	/** How often zombies with a weapon in them look about (ticks). */
	static final int EVERY = 10;
	/** Pulling one free hurts them this much. */
	static final float PULL_HURT = 2.0F;
	/** Chances a killing stroke leaves the weapon in them, by finisher, before experience. */
	static final float RUN_THROUGH = 0.05F, STAB_THROUGH = 0.08F, EXECUTIONER = 0.12F;
	/** The chance halves after this many bladed finisher kills, thirds after twice as many, and so on. */
	static final int EXPERIENCE = 12;
	/** What zombies rise with in them. */
	static final String[] ZOMBIE_WEAPONS = {"minecraft:iron_sword", "minecraft:stone_sword", "minecraft:iron_axe", "minecraft:stone_axe",
		"jaymospowers:iron_dagger", "jaymospowers:flint_hatchet", "minecraft:golden_sword"};

	/** Where each stuck weapon sits ({@link #spotFor}), one for each in {@link #LODGED}; a missing one sits where its place in line says. */
	public static final int BACK = -1, CHEST = 3, FACE = 4, NAPE = 5;
	/** The limbs' spots: the left and right arm, the left and right leg (only on bodies that have them, {@link #spotFor}). */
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
	/** Under this share of the body's height it struck a leg (on a body that has legs). */
	static final float LEG_UNDER = 0.4F;
	/** This far to one side of the middle (blocks, across the body), between the legs and the head, it struck an arm. */
	static final double ARM_OUT = 0.18;
	/** A throw sticks only with at least this much of a full charge behind it (Hold Drop to Throw's hold-Q). */
	public static final float STICK_CHARGE = 0.5F;
	/** Hard armour where it lands turns it: this much chance per point of armour, per point of toughness, and at most. */
	static final float TURN_ARMOR = 0.03F, TURN_TOUGHNESS = 0.1F, TURN_MOST = 0.75F;

	/** What's stuck in a body (shown to everyone). */
	public static final AttachmentType<List<ItemStack>> LODGED = AttachmentRegistry.create(JaymosPowers.id("lodged"),
		builder -> builder.persistent(ItemStack.CODEC.listOf()).syncWith(ItemStack.OPTIONAL_LIST_STREAM_CODEC, AttachmentSyncPredicate.all()));
	/** Where what's stuck in a body sits, one for each stuck weapon ({@link #BACK}, {@link #CHEST}, {@link #FACE}, {@link #NAPE}). */
	public static final AttachmentType<List<Integer>> SPOTS = AttachmentRegistry.create(JaymosPowers.id("lodged_spots"),
		builder -> builder.persistent(Codec.INT.listOf()).syncWith(net.minecraft.network.codec.ByteBufCodecs.VAR_INT.apply(
			net.minecraft.network.codec.ByteBufCodecs.list()), AttachmentSyncPredicate.all()));
	/** A zombie that will wrench out what's in it when it sees a player. */
	public static final AttachmentType<Boolean> DRAWS = AttachmentRegistry.create(JaymosPowers.id("lodged_draws"),
		builder -> builder.persistent(Codec.BOOL));
	/** A player's bladed finisher kills (experience against getting stuck). */
	public static final AttachmentType<Integer> KILLS = AttachmentRegistry.create(JaymosPowers.id("blade_kills"),
		builder -> builder.persistent(Codec.INT).copyOnDeath());

	private static final Set<Mob> DRAWING = Collections.newSetFromMap(new WeakHashMap<>());

	private Lodged() {
	}

	public static void init() {
		LodgedHurts.init();
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity body) {
				unlodgeArrows(body);
			}
			if (entity instanceof Mob mob && mob.hasAttached(DRAWS)) {
				DRAWING.add(mob);
			}
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> DRAWING.remove(entity));
		ServerTickEvents.END_SERVER_TICK.register(Lodged::tick);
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
				|| !(entity instanceof LivingEntity body) || !body.isAlive() || stuck(body).isEmpty()
				|| com.jaymospowers.core.wounds.Downed.isDowned(body)) {
				// (someone downed: a tap pulls it, after the press is let go, so a hold can drag them instead: pullOnTap)
				return InteractionResult.PASS;
			}
			if (world instanceof ServerLevel level) {
				pull(level, player, body);
			}
			return InteractionResult.SUCCESS;
		});
	}

	/**
	 * Andy (2026-11-20): "right click hold should always be drag, tap can loot". Chosen from the body menu on someone
	 * downed or tied ({@code core.BodyMenu}, a tap of use): the last blade stuck in them comes out into an empty main hand.
	 */
	public static void pullOnTap(ServerLevel level, Player player, LivingEntity body) {
		if (player.getMainHandItem().isEmpty() && body.isAlive() && !stuck(body).isEmpty()) {
			pull(level, player, body);
		}
	}

	/** What's stuck in {@code body}. */
	public static List<ItemStack> stuck(LivingEntity body) {
		List<ItemStack> stuck = body.getAttached(LODGED);
		return stuck == null ? List.of() : stuck;
	}

	/**
	 * Sticks {@code stack} in {@code body}, if there's room. An arrow isn't held like a stuck blade (it showed as a flat
	 * item on the back, like a carried tool): it goes in as one of the game's own stuck arrows, which work loose by
	 * themselves.
	 */
	public static boolean lodge(LivingEntity body, ItemStack stack) {
		return lodge(body, stack, BACK);
	}

	/** {@link #lodge}, at {@code spot} ({@link #BACK}, {@link #CHEST}, {@link #FACE}, {@link #NAPE}). */
	public static boolean lodge(LivingEntity body, ItemStack stack, int spot) {
		if (!stack.isEmpty() && stack.is(ItemTags.ARROWS)) {
			body.setArrowCount(body.getArrowCount() + 1);
			return true;
		}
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

	/** The body part {@code spot} is in, for the wound pulling it leaves (the trunk for the back and the chest). */
	public static BodyPart part(int spot) {
		return switch (spot) {
			case FACE, NAPE -> BodyPart.HEAD;
			case ARM_L -> BodyPart.LEFT_ARM;
			case ARM_R -> BodyPart.RIGHT_ARM;
			case LEG_L -> BodyPart.LEFT_LEG;
			case LEG_R -> BodyPart.RIGHT_LEG;
			default -> BodyPart.BODY;
		};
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

	/** Arrows a body was given as stuck blades before {@link #lodge} sent them to the game's own stuck arrows: moved there. */
	private static void unlodgeArrows(LivingEntity body) {
		List<ItemStack> stuck = stuck(body);
		if (stuck.isEmpty()) {
			return;
		}
		List<ItemStack> kept = new ArrayList<>(stuck.size());
		int arrows = 0;
		for (ItemStack stack : stuck) {
			if (stack.is(ItemTags.ARROWS)) {
				arrows++;
			} else {
				kept.add(stack);
			}
		}
		if (arrows == 0) {
			return;
		}
		if (kept.isEmpty()) {
			body.removeAttached(LODGED);
		} else {
			body.setAttached(LODGED, List.copyOf(kept));
		}
		body.setArrowCount(body.getArrowCount() + arrows);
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

	/**
	 * Everything stuck in {@code body} taken out at once (Andy, 2026-12-08: those who carry you off alive pull it all before you
	 * wake): the stuck weapons, each with where it sat ({@link #FACE} and {@link #NAPE} the head, else the trunk), last in first.
	 * Arrows (the game's own stuck arrows) aren't in it: {@code body.setArrowCount(0)} does those.
	 */
	public static List<Pulled> takeAll(LivingEntity body) {
		List<ItemStack> stuck = stuck(body);
		if (stuck.isEmpty()) {
			return List.of();
		}
		List<Integer> spots = spots(body, stuck.size());
		List<Pulled> out = new ArrayList<>(stuck.size());
		for (int i = stuck.size() - 1; i >= 0; i--) {
			out.add(new Pulled(stuck.get(i).copy(), spots.get(i)));
		}
		body.removeAttached(LODGED);
		body.removeAttached(SPOTS);
		if (body instanceof Mob mob) {
			mob.removeAttached(DRAWS);
		}
		return out;
	}

	/** The last weapon stuck in {@code body} taken out ({@link #takeAll}'s one at a time), or null if none. */
	public static @Nullable Pulled takeOne(LivingEntity body) {
		List<ItemStack> stuck = stuck(body);
		if (stuck.isEmpty()) {
			return null;
		}
		int spot = spots(body, stuck.size()).get(stuck.size() - 1);
		ItemStack out = takeLast(body);
		return out.isEmpty() ? null : new Pulled(out, spot);
	}

	/** A weapon taken out of a body, and where it sat ({@link #BACK}, {@link #CHEST}, {@link #FACE}, {@link #NAPE}). */
	public record Pulled(ItemStack stack, int spot) {
		/** Whether it sat in the head. */
		public boolean head() {
			return spot == FACE || spot == NAPE;
		}

		/** The body part it sat in ({@link Lodged#part}). */
		public BodyPart part() {
			return Lodged.part(this.spot);
		}
	}

	/** {@code player} pulls the last weapon stuck in {@code body} free. */
	private static void pull(ServerLevel level, Player player, LivingEntity body) {
		Pulled pulled = takeOne(body);
		if (pulled == null) {
			return;
		}
		player.setItemInHand(InteractionHand.MAIN_HAND, pulled.stack());
		player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		body.hurtServer(level, level.damageSources().playerAttack(player), PULL_HURT);
		// (Andy's pick: pulling it hurts and opens a bleeding cut, deeper for a big blade or the head, but ends the hindrance)
		com.jaymospowers.core.wounds.TakenCare.bleedPulled(body, pulled);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.PLAYERS, 0.8F, 0.7F);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, body.getX(), body.getY(0.6), body.getZ(), 3, 0.2, 0.2, 0.2, 0.1);
		if (body instanceof Mob mob) {
			mob.removeAttached(DRAWS);
		}
	}

	/**
	 * A thrown weapon ({@code thrown}, carrying {@code weapon}) struck {@code body} and left it alive, at {@code hit}, flying
	 * {@code way}: one that bites stays in where it struck, or hard armour there turns it and it drops at their feet. Either
	 * way the thrown one is gone and this is true; false leaves it to bounce off as before (it doesn't bite, there's no room,
	 * or nothing is there to hold it). Not in someone in creative or spectator, nor in a body that has no flesh to hold it
	 * (an armour stand).
	 */
	public static boolean stickThrown(Entity thrown, LivingEntity body, ItemStack weapon, Vec3 hit, Vec3 way) {
		if (thrown.isRemoved()) {
			// (something took it as it struck: a throwing stick stakes a vampire, Jaymo's Kingdoms' Stakes)
			return true;
		}
		if (!(body.level() instanceof ServerLevel level) || !body.isAlive() || !biting(weapon) || weapon.is(ItemTags.ARROWS)
			|| body instanceof net.minecraft.world.entity.decoration.ArmorStand
			|| body instanceof Player player && (player.isCreative() || player.isSpectator()) || stuck(body).size() >= MOST) {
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
		LodgedHurts.struck(level, body, spot, thrown instanceof net.minecraft.world.entity.projectile.Projectile projectile
			&& projectile.getOwner() instanceof LivingEntity by ? by : null);
		thrown.discard();
		return true;
	}

	/**
	 * Whether hard armour where {@code spot} is turns what struck {@code body} there: the piece worn on that part (a helmet,
	 * a chestplate for the trunk and arms, leggings), by its armour and its toughness ({@link #TURN_ARMOR},
	 * {@link #TURN_TOUGHNESS}, at most {@link #TURN_MOST}). Nothing worn there turns nothing.
	 */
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

	/**
	 * Whether a thrown {@code stack} bites into what it strikes and stays: anything with an edge or a point (Andy's pick:
	 * swords, daggers, knives, axes, spears, javelins, tridents, sickles, throwing stars), and the old biters by name (a
	 * claw hammer); a blunt weapon bounces off and staggers as ever.
	 */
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
		if (com.jaymospowers.core.wounds.Knockout.isBlunt(stack)) {
			return false;
		}
		if (com.jaymospowers.core.Dismember.blade(stack) || stack.is(ItemTags.SPEARS) || stack.is(Items.TRIDENT)
			|| KnifeGuard.isKnife(stack.getItem()) || KnifeGuard.isSpear(stack.getItem())) {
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
	 * it); low down, a leg, and to one side between, an arm (on a body that has them, by its wounds' body plan); else the
	 * trunk, from in front or behind.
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
		// across the body: its own right is to the right of the way it faces
		double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
		double across = (hit.x - body.getX()) * rightX + (hit.z - body.getZ()) * rightZ;
		com.jaymospowers.core.wounds.BodyPlan plan = com.jaymospowers.core.wounds.BodyPlan.of(body);
		if (plan != null && up < LEG_UNDER && plan.index(BodyPart.LEFT_LEG) >= 0 && plan.index(BodyPart.RIGHT_LEG) >= 0) {
			return across >= 0.0 ? LEG_R : LEG_L;
		}
		if (plan != null && Math.abs(across) > ARM_OUT * body.getBbWidth() / 0.6 && plan.index(BodyPart.LEFT_ARM) >= 0
			&& plan.index(BodyPart.RIGHT_ARM) >= 0) {
			return across > 0.0 ? ARM_R : ARM_L;
		}
		return front ? CHEST : BACK;
	}

	/** Called as a mob finishes spawning: a natural zombie may rise with a weapon in it. */
	public static void spawned(Mob mob, EntitySpawnReason reason, RandomSource random) {
		if (!(mob instanceof Zombie) || reason != EntitySpawnReason.NATURAL && reason != EntitySpawnReason.CHUNK_GENERATION
			|| !mob.getMainHandItem().isEmpty() || random.nextFloat() >= ZOMBIE_CHANCE) {
			return;
		}
		Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(ZOMBIE_WEAPONS[random.nextInt(ZOMBIE_WEAPONS.length)]));
		if (item == Items.AIR) {
			item = Items.IRON_SWORD;
		}
		ItemStack stack = new ItemStack(item);
		if (stack.isDamageableItem()) {
			stack.setDamageValue((int)(stack.getMaxDamage() * (WORN_MIN + random.nextFloat() * (WORN_MAX - WORN_MIN))));
		}
		if (lodge(mob, stack)) {
			mob.setAttached(DRAWS, true);
			DRAWING.add(mob);
		}
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % EVERY != 0 || DRAWING.isEmpty()) {
			return;
		}
		for (Mob mob : List.copyOf(DRAWING)) {
			if (!mob.isAlive() || !mob.hasAttached(DRAWS) || !(mob.level() instanceof ServerLevel level)) {
				DRAWING.remove(mob);
				continue;
			}
			if (mob.getTarget() instanceof Player target && mob.hasLineOfSight(target) && mob.getMainHandItem().isEmpty()) {
				draw(level, mob);
			}
		}
	}

	/** It wrenches the weapon out of itself and takes it up. */
	private static void draw(ServerLevel level, Mob mob) {
		mob.removeAttached(DRAWS);
		DRAWING.remove(mob);
		ItemStack out = takeLast(mob);
		if (out.isEmpty()) {
			return;
		}
		mob.setItemSlot(EquipmentSlot.MAINHAND, out);
		// (it drops when they die, for you to take up)
		mob.setDropChance(EquipmentSlot.MAINHAND, 2.0F);
		mob.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.TRIDENT_RETURN, SoundSource.HOSTILE, 0.9F, 0.6F);
		level.sendParticles(ParticleTypes.DAMAGE_INDICATOR, mob.getX(), mob.getY(0.6), mob.getZ(), 4, 0.2, 0.2, 0.2, 0.1);
	}

	/**
	 * A finisher's killing stroke landed: the blade may stay in the body, left standing in it where it falls, until
	 * {@code player} takes it.
	 */
	public static void killingStroke(ServerLevel level, ServerPlayer player, LivingEntity body, Finishers.Kind kind) {
		float chance = switch (kind) {
			case SWORD -> RUN_THROUGH;
			case IMPALE -> STAB_THROUGH;
			case AXE -> EXECUTIONER;
			default -> 0.0F;
		};
		ItemStack weapon = player.getMainHandItem();
		if (chance <= 0.0F || weapon.isEmpty() || player.isCreative()) {
			return;
		}
		int kills = player.getAttachedOrElse(KILLS, 0);
		player.setAttached(KILLS, kills + 1);
		if (level.getRandom().nextFloat() >= chance / (1.0F + kills / (float) EXPERIENCE)) {
			return;
		}
		ThrownWeapon stuck = new ThrownWeapon(level, player, weapon.copy());
		player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		stuck.pickup = AbstractArrow.Pickup.ALLOWED;
		stuck.spent();
		stuck.setPos(body.getX(), body.getY() + body.getBbHeight() * 0.5 + 0.6, body.getZ());
		stuck.setDeltaMovement(0.0, -1.0, 0.0);
		level.addFreshEntity(stuck);
		level.playSound(null, body.getX(), body.getY(), body.getZ(), SoundEvents.TRIDENT_HIT, SoundSource.PLAYERS, 0.9F, 0.6F);
		player.sendOverlayMessage(Component.translatable("message.jaymospowers.lodged.stuck", weapon.getHoverName()).withStyle(ChatFormatting.GRAY));
	}
}
