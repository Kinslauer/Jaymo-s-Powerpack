package com.jaymoskingdoms.fight.tactics;

import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.Faction;
import com.jaymoskingdoms.Factions;
import com.jaymoskingdoms.Folk;
import com.jaymoskingdoms.player.gear.Javelins;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.player.faith.PatronChampion;
import com.jaymoskingdoms.PowderMagazine;
import com.jaymoskingdoms.player.skills.RogueExtras;
import com.jaymoskingdoms.Rulers;
import com.jaymoskingdoms.ScalebaneArcher;
import com.jaymoskingdoms.Worker;
import com.jaymoskingdoms.player.gear.WornGear;
import com.mojang.serialization.Codec;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.illager.Illusioner;
import net.minecraft.world.entity.monster.illager.Pillager;
import net.minecraft.world.entity.monster.piglin.Piglin;
import net.minecraft.world.entity.monster.skeleton.AbstractSkeleton;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.npc.villager.Villager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Andy (2026-11-12): "mobs should also have finite ammunition, meaning skeletons should carry tattered quivers, and a mob
 * who throws their weapon loses it until they pick it up or replenish otherwise." Nothing in the pack shoots or throws
 * for free any more (the players' side is Powers' {@code compat/SpellThrows}).
 * <ul>
 * <li><b>What they carry</b> ({@link #AMMO}, saved on the mob): arrows (skeletons,
 * pillagers, piglins, illusioners, the folk's archers, MCA's archers, guards and crewmen with a bow or crossbow, Scalebane
 * archers, the Gorgon), javelins (a guard's
 * javelins, tridents or rocks) and shot (muskets and pistols). Each kind is filled once, the first time it's asked
 * for ({@link #full}), and every shot or throw spends one ({@link #spend}). With none left the mob can't loose that kind:
 * skeletons and pillagers fight with what's in their hands, the folk draw their blades.</li>
 * <li><b>Quivers on skeletons</b> (Andy, 2026-12-25: "less skeletons should spawn with quivers, those that do have unlimited
 * arrows, all else keep up to 16 or whatever they pick up"): one bow skeleton in {@link #QUIVER_ONE_IN} wears one
 * ({@link #QUIVER}) and never runs out ({@link #endless}); so that it isn't a mine of arrows, what it shoots
 * sticks like any arrow but always breaks when it's pulled out, of the ground or of a body (Andy, 2026-12-25: "quiver skeleton
 * arrows should always break, not just be impossible to pick up"; {@link #snap}). The rest carry
 * {@link #SKELETON_ARROWS} loose, and all they can gather besides.</li>
 * <li><b>Getting them back</b>: what they shoot and throw can be picked up now, by anyone. A mob short of something
 * picks up what it walks over (its own arrows, a player's, a dropped stack), and one that's run dry goes looking for
 * them within {@link #FETCH_RANGE} once it has no foe ({@link #tick}). The folk and the villages' guards also restock
 * from their stores, one every {@link #RESTOCK_TICKS} while nothing is after them.</li>
 * <li><b>Powder</b> (Andy, 2026-11-15: "There should be ways for them to resupply, either from powder garrisons in
 * kingdoms or looting"): shot and musketoon balls are made from gunpowder, {@link #SHOT_PER_POWDER} and
 * {@link #BALLS_PER_POWDER} to a measure, never from nothing. A gunman of a realm draws it from his realm's powder
 * garrison ({@link PowderMagazine}, its own building beside the storehouse, which the weaponsmith keeps filled) while
 * he's within {@link #GARRISON_RANGE} of it and nothing is after him, a measure every {@link #RESTOCK_TICKS}, and one
 * who's run dry walks back to it ({@link #garrison}); an empty magazine, or none, gives nothing. Anyone short of shot also picks up gunpowder lying about
 * (a fallen gunman's pouch, a creeper's leavings) and goes looking for it once dry, like arrows.</li>
 * <li><b>Thrown weapons</b>: a drowned's trident and an orc captain's axe leave their hands ({@link #lost}) and lie where
 * they land, until the mob (or someone else) picks them up.</li>
 * <li><b>Thrown things that aren't arrows</b>: a witch carries a few splash potions ({@link Kind#POTIONS}) and brews one
 * back now and then while nothing is after her; with none left she backs away from her foe. A Hornkin hurler carries
 * a few globs of magma ({@link Kind#BOMBS}) and scoops more only while calm, fighting hand to hand when out. A captain who
 * throws rocks carries a few ({@link Kind#ROCKS}); each lands as a cobblestone that he (or anyone) can pick up again.
 * The Ogre King tears his boulders out of the ground beside him ({@code OgreHolds}), leaving the hole.</li>
 * <li><b>Knives</b>: the Cinder-Shade's Ember Knives are real daggers she carries ({@link Kind#KNIVES}, Andy 2026-11-12:
 * they count), heated in her hands so they burn what they hit; each lands as the dagger it was, and she gathers them
 * up again once nothing is after her. With none left she can't cast the fan. Rogues (a Knife chief, an assassin) throw a
 * Fan of Knives of up to three of theirs the same way ({@link FanOfKnives}).</li>
 * </ul>
 * Not counted: powers and sorcery.
 */
public final class MobAmmo {
	/** What a mob shoots or throws. */
	public enum Kind {
		ARROWS("arrows"), JAVELINS("javelins"), SHOT("shot"), POTIONS("potions"), BOMBS("bombs"), ROCKS("rocks"), KNIVES("knives"), BALLS("balls"), BLAZE("blaze"),
		BOOMERANGS("boomerangs");

		public final String key;

		Kind(String key) {
			this.key = key;
		}
	}

	/** Arrows on a skeleton with no quiver, a pillager's, a piglin's, an illusioner's: least and most. */
	public static final int[] SKELETON_ARROWS = {8, 16}, PILLAGER_BOLTS = {8, 14}, PIGLIN_BOLTS = {6, 10}, ILLUSIONER_ARROWS = {12, 18};
	/**
	 * The folk's archers; crewmen and every other villager with a bow or crossbow (MCA's archers and guards draw the crewmen's quiver);
	 * a Scalebane archer; the Gorgon (her volleys come out of it too); anyone else.
	 */
	static final int[] FOLK_ARROWS = {12, 20}, CREW_ARROWS = {10, 16}, SCALEBANE_ARROWS = {16, 24}, GORGON_ARROWS = {60, 80},
		OTHER_ARROWS = {8, 14};
	/**
	 * A guard's javelins (or tridents, or rocks), and a gunman's shot (Andy, 2026-11-15: "mobs with guns should spawn
	 * with less ammo"; was 6 to 10).
	 */
	static final int[] JAVELINS = {2, 3}, SHOT = {3, 5};
	/** The boomerangs a desert bandit or a ranger carries ({@link Boomerangs}). */
	static final int[] BOOMERANGS = {2, 3};
	/** A caravan guard's balls for his musketoon ({@link Musketoon}): heavy, so few (was 3 to 5). */
	static final int[] BALLS = {2, 3};
	/** A Flame Avatar Tinkerer's blaze rods and powder for the fire cannon ({@link FireCannon}). */
	static final int[] BLAZE = {5, 8};
	/** A witch's splash potions, a Hornkin hurler's magma, a rock-throwing captain's rocks. */
	static final int[] POTIONS = {4, 7}, BOMBS = {5, 8}, ROCKS = {3, 5};
	/** The Cinder-Shade's throwing knives (her Ember Knives throw five at a time). */
	static final int[] KNIVES = {10, 15};
	/** A rogue's throwing knives (a Knife chief's, an assassin's): his Fan of Knives throws up to three ({@link FanOfKnives}). */
	static final int[] ROGUE_KNIVES = {3, 6};
	/** How often (ticks) carriers are looked over, how near (blocks) a thing must be to be picked up, how far one goes for it. */
	static final int CHECK_TICKS = 10;
	static final double PICKUP_RANGE = 1.6, FETCH_RANGE = 16.0, FETCH_SPEED = 1.0;
	/** Folk and guards restock one of each kind short this often (ticks) while nothing is after them. */
	static final int RESTOCK_TICKS = 600;
	/** Shot and musketoon balls a measure of gunpowder makes. */
	public static final int SHOT_PER_POWDER = 4, BALLS_PER_POWDER = 2;
	/** A realm's gunman draws powder from its powder magazine within this far of it (blocks). */
	static final double GARRISON_RANGE = 48.0;
	/**
	 * On an arrow that always breaks when it's pulled out: the tag Kitchen and Powers read an arrow's chance to come out of a
	 * body whole from, at none.
	 */
	static final String SNAP_TAG = RogueExtras.SALVAGE_TAG + "0";
	/** A resting arrow or javelin (one this slow) can be picked up. */
	static final double RESTING = 0.01;

	/** What each kind of ammo a mob has left, and what it started with ({@code <kind>_full}). */
	public static final AttachmentType<Map<String, Integer>> AMMO = AttachmentRegistry.create(JaymosKingdoms.id("ammo"),
		builder -> builder.persistent(Codec.unboundedMap(Codec.STRING, Codec.INT)));
	/** On a bow skeleton: whether it came with a quiver on its back ({@link #loaded}). Saved, synced so clients draw it. */
	public static final AttachmentType<Boolean> QUIVER = AttachmentRegistry.create(JaymosKingdoms.id("skeleton_quiver"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Remaining durability of a bow skeleton's worn quiver against direct hits to its back hitbox. */
	static final AttachmentType<Integer> QUIVER_HP = AttachmentRegistry.create(JaymosKingdoms.id("quiver_hp"),
		builder -> builder.persistent(Codec.INT));
	/** True once a bow skeleton's quiver has been broken off its back (synced so clients stop drawing it). */
	public static final AttachmentType<Boolean> QUIVER_BROKEN = AttachmentRegistry.create(JaymosKingdoms.id("quiver_broken"),
		builder -> builder.persistent(Codec.BOOL).syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));

	/** Worn on some bow skeletons' backs and dropped in their inventory (heavily worn, to be scrapped for materials). */
	public static Item TATTERED_QUIVER;
	/** Durability of a tattered quiver (so its worn bar shows how ruined it is). */
	static final int TATTERED_QUIVER_DURABILITY = 64;
	/** Live hit points of a skeleton's quiver: tattered ones break easily (4-12), rare intact ones take more (32). */
	static final int TATTERED_QUIVER_HP_MIN = 4, TATTERED_QUIVER_HP_MAX = 12, INTACT_QUIVER_HP = 32;
	/** Of the bow skeletons, one in this many wears a quiver. */
	static final int QUIVER_ONE_IN = 4;
	/** Bow skeletons that may wear a tattered quiver (matches {@code client/QuiverLayer}). */
	public static final Set<EntityType<?>> QUIVER_CARRIERS = Set.of(EntityTypes.SKELETON, EntityTypes.STRAY, EntityTypes.BOGGED, EntityTypes.PARCHED);
	/** Rare chance a dying bow skeleton's quiver is still usable (Kitchen's real quiver) instead of tattered scrap. */
	static final float USABLE_QUIVER_CHANCE = 0.02F;
	private static final Identifier KITCHEN_QUIVER_ID = Identifier.fromNamespaceAndPath("jaymoskitchen", "quiver");
	private static final Identifier KITCHEN_LEATHER_SCRAPS_ID = Identifier.fromNamespaceAndPath("jaymoskitchen", "leather_scraps");
	private static final String SHARE_HAS_SKELETON_QUIVER = "jaymos:has_skeleton_quiver";
	private static final String SHARE_DAMAGE_SKELETON_QUIVER = "jaymos:damage_skeleton_quiver";

	/** Mobs that are short of something: looked over every {@link #CHECK_TICKS}. */
	private static final Set<Mob> SHORT = java.util.Collections.newSetFromMap(new WeakHashMap<>());
	/** A weapon a mob threw and must pick up again: the item it was. */
	private static final Map<Mob, Item> LOST = new WeakHashMap<>();
	/** A thrown thing that breaks where it lands (a captain's axe thrown as a snowball) and what it leaves there. */
	private static final Map<Projectile, ItemStack> LEAVES = new WeakHashMap<>();
	private static final Map<Projectile, Vec3> LAST = new WeakHashMap<>();
	/** When each restocking mob last restocked (game time). */
	private static final Map<Mob, Long> RESTOCKED = new WeakHashMap<>();

	private MobAmmo() {
	}

	public static void register() {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("tattered_quiver"));
		TATTERED_QUIVER = Registry.register(BuiltInRegistries.ITEM, key, new Item(new Item.Properties().setId(key).stacksTo(1).durability(TATTERED_QUIVER_DURABILITY)) {
			@Override
			public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display, Consumer<Component> builder, TooltipFlag flag) {
				builder.accept(Component.translatable("tooltip.jaymoskingdoms.tattered_quiver").withStyle(ChatFormatting.GRAY));
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register(MobAmmo::loaded);
		ServerTickEvents.END_SERVER_TICK.register(MobAmmo::tick);

		// Shared hooks for Jaymo's Powers' quiver hitbox (no compile dependency between mods)
		FabricLoader.getInstance().getObjectShare().put(SHARE_HAS_SKELETON_QUIVER,
			(Predicate<LivingEntity>) MobAmmo::wearsQuiver);
		FabricLoader.getInstance().getObjectShare().put(SHARE_DAMAGE_SKELETON_QUIVER,
			(BiConsumer<LivingEntity, Object[]>) (entity, args) -> {
				if (entity instanceof Mob mob && mob.level() instanceof ServerLevel level && args != null && args.length >= 2
					&& args[0] instanceof Float dmg && args[1] instanceof Vec3 at) {
					damageQuiver(level, mob, dmg, at);
				}
			});
	}

	/** Whether this skeleton's quiver has been broken off its back. */
	public static boolean quiverBroken(Entity entity) {
		return Boolean.TRUE.equals(entity.getAttached(QUIVER_BROKEN));
	}

	/** Whether this skeleton has a quiver on its back, still whole. */
	public static boolean wearsQuiver(Entity entity) {
		return QUIVER_CARRIERS.contains(entity.getType()) && Boolean.TRUE.equals(entity.getAttached(QUIVER)) && !quiverBroken(entity);
	}

	/** Whether {@code mob}'s arrows never run out: a skeleton with its quiver on, until someone empties it ({@link #emptyQuiver}). */
	static boolean endless(Mob mob, Kind kind) {
		return kind == Kind.ARROWS && wearsQuiver(mob) && left(mob, kind) > 0;
	}

	/**
	 * Direct hit to a bow skeleton's quiver hitbox on its back: wears its remaining durability and, if low enough,
	 * snaps it off, scattering all remaining arrows and preventing the skeleton from firing.
	 */
	public static void damageQuiver(ServerLevel level, Mob mob, float damage, Vec3 at) {
		if (!wearsQuiver(mob)) {
			return;
		}
		Integer current = mob.getAttached(QUIVER_HP);
		int hp = current != null ? current
			: mob.getRandom().nextFloat() < USABLE_QUIVER_CHANCE ? INTACT_QUIVER_HP
			: TATTERED_QUIVER_HP_MIN + mob.getRandom().nextInt(TATTERED_QUIVER_HP_MAX - TATTERED_QUIVER_HP_MIN + 1);
		int wear = Math.max(1, Math.round(damage));
		hp -= wear;
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.LEATHER), at.x, at.y, at.z, 8, 0.15, 0.2, 0.15, 0.08);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.HOSTILE, 0.9F, 0.85F);
		if (hp > 0) {
			mob.setAttached(QUIVER_HP, hp);
			return;
		}
		mob.setAttached(QUIVER_HP, 0);
		mob.setAttached(QUIVER_BROKEN, true);
		int arrows = emptyQuiver(mob);
		if (arrows > 0) {
			ItemEntity drop = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(Items.ARROW, arrows));
			drop.setDeltaMovement((mob.getRandom().nextDouble() - 0.5) * 0.25, 0.22, (mob.getRandom().nextDouble() - 0.5) * 0.25);
			drop.setDefaultPickUpDelay();
			level.addFreshEntity(drop);
		}
		Item scrap = BuiltInRegistries.ITEM.getOptional(KITCHEN_LEATHER_SCRAPS_ID).orElse(Items.STRING);
		ItemEntity strap = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(scrap, 1));
		strap.setDefaultPickUpDelay();
		level.addFreshEntity(strap);
		level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.LEATHER), at.x, at.y, at.z, 16, 0.25, 0.25, 0.25, 0.12);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.ITEM_BREAK, SoundSource.HOSTILE, 1.0F, 0.9F);
	}

	/**
	 * From {@code LivingEntityDeathLootMixin}, as a mob's loot drops: a bow skeleton leaves its quiver in its inventory
	 * (captured onto its corpse by Jaymo's Kitchen). Almost always heavily damaged scrap to deconstruct; only rarely a usable quiver.
	 */
	public static void died(ServerLevel level, LivingEntity entity) {
		if (!wearsQuiver(entity)) {
			return;
		}
		ItemStack quiver = null;
		if (entity.getRandom().nextFloat() < USABLE_QUIVER_CHANCE) {
			Item usable = BuiltInRegistries.ITEM.getOptional(KITCHEN_QUIVER_ID).orElse(null);
			if (usable != null && usable != Items.AIR) {
				quiver = new ItemStack(usable);
			}
		}
		if (quiver == null) {
			quiver = new ItemStack(TATTERED_QUIVER);
			WornGear.wearHeavily(quiver, entity.getRandom());
		}
		entity.spawnAtLocation(level, quiver);
	}

	// ---- counting ----------------------------------------------------------------------------------------------------------

	/** How many of {@code kind} {@code mob} has left (filling it the first time). */
	public static int left(Mob mob, Kind kind) {
		Map<String, Integer> ammo = mob.getAttached(AMMO);
		Integer left = ammo == null ? null : ammo.get(kind.key);
		if (left != null) {
			return left;
		}
		int full = full(mob, kind, mob.getRandom());
		set(mob, kind, full, full);
		return full;
	}

	/** Whether {@code mob} carries {@code kind} at all (has been filled with it), without filling it. */
	public static boolean carries(Mob mob, Kind kind) {
		Map<String, Integer> ammo = mob.getAttached(AMMO);
		return ammo != null && ammo.containsKey(kind.key);
	}

	/** Whether {@code mob} has any of {@code kind} left. */
	public static boolean has(Mob mob, Kind kind) {
		return left(mob, kind) > 0;
	}

	/** Spends one of {@code kind} for a shot or throw ({@link #endless} ones aside); false (and nothing spent) when there's none left. */
	public static boolean spend(Mob mob, Kind kind) {
		if (endless(mob, kind)) {
			return true;
		}
		int left = left(mob, kind);
		if (left <= 0) {
			return false;
		}
		set(mob, kind, left - 1, fullOf(mob, kind));
		SHORT.add(mob);
		if (left == 1 && mob instanceof AbstractSkeleton skeleton) {
			// the bow goes down: it fights with it in its hands
			skeleton.reassessWeaponGoal();
		}
		return true;
	}

	/** Gives {@code mob} {@code count} more of {@code kind}, never past what it started with. */
	public static void give(Mob mob, Kind kind, int count) {
		int left = left(mob, kind), full = fullOf(mob, kind);
		set(mob, kind, Math.min(full, left + count), full);
		if (left == 0 && mob instanceof AbstractSkeleton skeleton) {
			skeleton.reassessWeaponGoal();
		}
	}

	/**
	 * Puts {@code count} of {@code kind} that {@code mob} has picked up off the ground into its pouch, up to {@code most} (or what
	 * it started with, if more), without the stock {@link #left} hands a mob the first time it's asked: rocks gathered to throw
	 * ({@link Javelins}). Short of them after, it picks up more where it walks, as with anything it carries.
	 */
	public static void pocket(Mob mob, Kind kind, int count, int most) {
		boolean had = carries(mob, kind);
		int left = had ? left(mob, kind) : 0;
		int full = had ? Math.max(fullOf(mob, kind), most) : most;
		set(mob, kind, Math.min(full, left + count), full);
	}

	/**
	 * Andy (2026-11-19): "you should be able to take their bows". The arrows a downed {@code mob} would give up to a player
	 * taking its weapons: what's left in its quiver if it has ever had one, else a full one if it has a bow or crossbow in
	 * hand or is a born bowman (a skeleton, a pillager, an illusioner) that never loosed a shot. Nothing is taken.
	 */
	public static int quiver(Mob mob) {
		if (carries(mob, Kind.ARROWS) || ranged(mob.getMainHandItem()) || ranged(mob.getOffhandItem()) || mob instanceof AbstractSkeleton
			|| mob instanceof Pillager || mob instanceof Illusioner) {
			return left(mob, Kind.ARROWS);
		}
		return 0;
	}

	/**
	 * Empties {@code mob}'s quiver ({@link #quiver}) for a player taking its weapons: how many arrows there were. Once it's
	 * up it goes short, as after shooting them all: it picks arrows up again or restocks as it would.
	 */
	public static int emptyQuiver(Mob mob) {
		int arrows = quiver(mob);
		if (arrows > 0) {
			set(mob, Kind.ARROWS, 0, fullOf(mob, Kind.ARROWS));
			SHORT.add(mob);
			if (mob instanceof AbstractSkeleton skeleton) {
				skeleton.reassessWeaponGoal();
			}
		}
		return arrows;
	}

	private static boolean ranged(ItemStack stack) {
		return stack.getItem() instanceof net.minecraft.world.item.ProjectileWeaponItem;
	}

	private static int fullOf(Mob mob, Kind kind) {
		Map<String, Integer> ammo = mob.getAttached(AMMO);
		Integer full = ammo == null ? null : ammo.get(kind.key + "_full");
		return full == null ? left(mob, kind) : full;
	}

	private static void set(Mob mob, Kind kind, int left, int full) {
		Map<String, Integer> ammo = new HashMap<>(mob.getAttachedOrElse(AMMO, Map.of()));
		ammo.put(kind.key, left);
		ammo.put(kind.key + "_full", full);
		mob.setAttached(AMMO, ammo);
	}

	/** What {@code mob} starts with of {@code kind}. */
	static int full(Mob mob, Kind kind, RandomSource random) {
		int[] range = switch (kind) {
			case JAVELINS -> JAVELINS;
			case BOOMERANGS -> BOOMERANGS;
			case SHOT -> SHOT;
			case POTIONS -> POTIONS;
			case BOMBS -> BOMBS;
			case ROCKS -> ROCKS;
			case BALLS -> BALLS;
			case BLAZE -> BLAZE;
			case KNIVES -> mob instanceof PatronChampion ? KNIVES : ROGUE_KNIVES;
			case ARROWS -> {
				if (mob instanceof AbstractSkeleton) {
					yield SKELETON_ARROWS;
				} else if (mob instanceof Pillager) {
					yield PILLAGER_BOLTS;
				} else if (mob instanceof Piglin) {
					yield PIGLIN_BOLTS;
				} else if (mob instanceof Illusioner) {
					yield ILLUSIONER_ARROWS;
				} else if (mob instanceof Folk) {
					yield FOLK_ARROWS;
				} else if (mob instanceof ScalebaneArcher) {
					yield SCALEBANE_ARROWS;
				} else if (mob instanceof com.jaymoskingdoms.beasts.Gorgon) {
					yield GORGON_ARROWS;
				}
				yield mob instanceof Villager ? CREW_ARROWS : OTHER_ARROWS;
			}
		};
		return range[0] + random.nextInt(range[1] - range[0] + 1);
	}

	/**
	 * Whether a stack is {@code kind}: arrows are any arrow, javelins any javelin, trident, rock or thrown weapon (Arsenal#thrown); shot and balls are
	 * gunpowder ({@link #perItem}).
	 */
	public static boolean is(ItemStack stack, Kind kind) {
		return switch (kind) {
			case ARROWS -> stack.is(ItemTags.ARROWS);
			case JAVELINS -> stack.is(Items.TRIDENT) || stack.is(Items.COBBLESTONE)
				|| BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("javelin") || Arsenal.thrownWeapon(stack);
			case BOOMERANGS -> BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().contains("boomerang");
			case POTIONS -> stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION);
			case ROCKS -> stack.is(Items.COBBLESTONE) || stack.is(Items.MOSSY_COBBLESTONE) || stack.is(Items.COBBLED_DEEPSLATE)
				|| Javelins.looseRock(stack);
			case KNIVES -> knife(stack);
			case SHOT, BALLS -> stack.is(Items.GUNPOWDER);
			case BOMBS, BLAZE -> false;
		};
	}

	/** How many of {@code kind} one item of it makes: a measure of gunpowder makes several shot or balls. */
	static int perItem(Kind kind) {
		return switch (kind) {
			case SHOT -> SHOT_PER_POWDER;
			case BALLS -> BALLS_PER_POWDER;
			default -> 1;
		};
	}

	/** A knife or dagger anyone could throw (never Sora's Dagger, Ashfang or the Hidden Blade, which aren't for throwing). */
	public static boolean knife(ItemStack stack) {
		String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
		return (path.contains("knife") || path.contains("dagger")) && !path.contains("soras") && !path.contains("ashfang")
			&& !path.contains("hidden_blade") && !path.endsWith("_blade");
	}

	// ---- thrown weapons ----------------------------------------------------------------------------------------------------

	/** {@code mob} has thrown the weapon it held ({@code item}): its hand is empty until it picks one up again. */
	public static void lost(Mob mob, Item item) {
		mob.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		LOST.put(mob, item);
		SHORT.add(mob);
	}

	/** {@code thrown} breaks where it lands (a snowball standing in for a weapon) and leaves {@code stack} there. */
	public static void leaves(Projectile thrown, ItemStack stack) {
		LEAVES.put(thrown, stack);
		LAST.put(thrown, thrown.position());
	}

	// ---- shots in the world ------------------------------------------------------------------------------------------------

	/** Pillagers that have been given a fight for when their bolts run out. */
	private static final Set<Mob> ARMED = java.util.Collections.newSetFromMap(new WeakHashMap<>());

	/**
	 * The game's own bowmen's arrows, MCA's villagers' (each spent from their quiver: {@code McaShieldFireMixin}) and the drowned's
	 * tridents lie where they land to be picked up again (a multishot crossbow's extra bolts stay unpickable, as they were never
	 * counted); a pillager out
	 * of bolts clubs with its crossbow (a skeleton out of arrows already fights with its bow: {@code SkeletonQuiverMixin}).
	 */
	private static void loaded(Entity entity, ServerLevel level) {
		if (QUIVER_CARRIERS.contains(entity.getType()) && entity instanceof Mob bones && !bones.hasAttached(QUIVER)) {
			bones.setAttached(QUIVER, ranged(bones.getMainHandItem()) && bones.getRandom().nextInt(QUIVER_ONE_IN) == 0);
		}
		if (entity instanceof Pillager pillager && ARMED.add(pillager)) {
			((com.jaymoskingdoms.mixin.MobAccessor) pillager).jaymoskingdoms$goals().addGoal(3,
				new net.minecraft.world.entity.ai.goal.MeleeAttackGoal(pillager, 1.0, false) {
					@Override
					public boolean canUse() {
						return !has(pillager, Kind.ARROWS) && super.canUse();
					}

					@Override
					public boolean canContinueToUse() {
						return !has(pillager, Kind.ARROWS) && super.canContinueToUse();
					}
				});
		}
		if (entity instanceof AbstractArrow arrow && arrow.getOwner() instanceof Mob owner && (owner instanceof AbstractSkeleton
			|| owner instanceof Pillager || owner instanceof Piglin || owner instanceof Illusioner || owner instanceof Drowned)) {
			if (endless(owner, Kind.ARROWS)) {
				arrow.addTag(SNAP_TAG);
			}
			// (the tag is saved: one that comes back with its chunk breaks all the same, whatever has become of the quiver)
			arrow.pickup = snaps(arrow) ? AbstractArrow.Pickup.DISALLOWED : AbstractArrow.Pickup.ALLOWED;
		} else if (entity instanceof AbstractArrow arrow && arrow.pickup == AbstractArrow.Pickup.DISALLOWED && McaCompat.isMca(arrow.getOwner())) {
			arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		}
	}

	/** Whether {@code arrow} always breaks when it's pulled out: one shot from a quiver that never runs out ({@link #endless}). */
	public static boolean snaps(AbstractArrow arrow) {
		return arrow.entityTags().contains(SNAP_TAG);
	}

	/** Someone tries to pull {@code arrow} up from where it stuck, and it breaks: a crack, splinters, nothing left of it. */
	public static void snap(AbstractArrow arrow) {
		if (arrow.level() instanceof ServerLevel level) {
			level.sendParticles(new ItemParticleOption(ParticleTypes.ITEM, Items.STICK), arrow.getX(), arrow.getY(), arrow.getZ(), 6, 0.05, 0.05, 0.05, 0.06);
			level.playSound(null, arrow.getX(), arrow.getY(), arrow.getZ(), SoundEvents.WOOD_BREAK, SoundSource.PLAYERS, 0.5F, 1.6F);
			arrow.discard();
		}
	}

	/** A bow goal that only shoots while {@code mob} has arrows (a Scalebane archer's, the Gorgon's). */
	public static <T extends net.minecraft.world.entity.monster.Monster & net.minecraft.world.entity.monster.RangedAttackMob>
		net.minecraft.world.entity.ai.goal.RangedBowAttackGoal<T> bowGoal(T mob, double speed, int interval, float range) {
		return new net.minecraft.world.entity.ai.goal.RangedBowAttackGoal<>(mob, speed, interval, range) {
			@Override
			public boolean canUse() {
				return has(mob, Kind.ARROWS) && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return has(mob, Kind.ARROWS) && super.canContinueToUse();
			}
		};
	}

	/** Fighting hand to hand once {@code mob}'s arrows are spent. */
	public static net.minecraft.world.entity.ai.goal.MeleeAttackGoal meleeWhenDry(net.minecraft.world.entity.PathfinderMob mob) {
		return new net.minecraft.world.entity.ai.goal.MeleeAttackGoal(mob, 1.1, true) {
			@Override
			public boolean canUse() {
				return !has(mob, Kind.ARROWS) && super.canUse();
			}

			@Override
			public boolean canContinueToUse() {
				return !has(mob, Kind.ARROWS) && super.canContinueToUse();
			}
		};
	}

	/** A shot of a mob's that should lie where it lands for anyone to pick up (the folk's, crewmen's, Scalebane's). */
	public static void canBePickedUp(Projectile shot) {
		if (shot instanceof AbstractArrow arrow && !(arrow.getOwner() instanceof Mob owner && endless(owner, Kind.ARROWS))) {
			arrow.pickup = AbstractArrow.Pickup.ALLOWED;
		}
	}

	private static void tick(MinecraftServer server) {
		if (!LEAVES.isEmpty()) {
			for (Iterator<Map.Entry<Projectile, ItemStack>> it = LEAVES.entrySet().iterator(); it.hasNext();) {
				Map.Entry<Projectile, ItemStack> e = it.next();
				Projectile thrown = e.getKey();
				if (!thrown.isRemoved()) {
					LAST.put(thrown, thrown.position());
					continue;
				}
				it.remove();
				Vec3 at = LAST.remove(thrown);
				if (at != null && thrown.level() instanceof ServerLevel level) {
					ItemEntity item = new ItemEntity(level, at.x, at.y, at.z, e.getValue());
					item.setDefaultPickUpDelay();
					level.addFreshEntity(item);
				}
			}
		}
		if (SHORT.isEmpty() || server.getTickCount() % CHECK_TICKS != 0) {
			return;
		}
		for (Iterator<Mob> it = SHORT.iterator(); it.hasNext();) {
			Mob mob = it.next();
			if (mob.isRemoved() || !mob.isAlive()) {
				it.remove();
				continue;
			}
			if (!(mob.level() instanceof ServerLevel level) || Downed.isDowned(mob)) {
				continue;
			}
			if (!look(level, mob)) {
				it.remove();
			}
		}
	}

	/** One short mob: picks up what's at its feet, restocks, goes looking. False once it wants for nothing. */
	private static boolean look(ServerLevel level, Mob mob) {
		Item lost = LOST.get(mob);
		if (lost != null && !mob.getMainHandItem().isEmpty()) {
			// it has armed itself some other way
			LOST.remove(mob);
			lost = null;
		}
		Map<String, Integer> ammo = mob.getAttachedOrElse(AMMO, Map.of());
		boolean wants = lost != null;
		boolean dry = lost != null;
		for (Kind kind : Kind.values()) {
			Integer left = ammo.get(kind.key);
			if (left != null && left < fullOf(mob, kind)) {
				wants = true;
				dry |= left == 0 && kind != Kind.BOMBS && kind != Kind.BLAZE;
			}
		}
		if (!wants) {
			return false;
		}
		LivingEntity foe = Rulers.target(mob);
		boolean calm = foe == null || !foe.isAlive();
		restock(level, mob, ammo, calm);
		Entity nearest = null;
		double best = Double.MAX_VALUE;
		AABB around = mob.getBoundingBox().inflate(dry && calm ? FETCH_RANGE : PICKUP_RANGE);
		for (Entity e : level.getEntities(mob, around, e -> e instanceof ItemEntity || e instanceof AbstractArrow)) {
			ItemStack stack = stackOf(e);
			if (stack == null || !wanted(mob, ammo, lost, stack)) {
				continue;
			}
			double d = mob.distanceToSqr(e);
			if (d <= PICKUP_RANGE * PICKUP_RANGE) {
				take(level, mob, e, stack, lost);
				return true;
			}
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		if (nearest != null && mob.getNavigation().isDone()) {
			mob.getNavigation().moveTo(nearest, FETCH_SPEED);
		}
		return true;
	}

	/**
	 * The nearest thrown weapon of {@code mob}'s (a javelin, trident or boomerang) lying at rest within {@link #FETCH_RANGE} of it
	 * that it could pick up, of a kind it carries (so it would pick it up when it gets there), or null. For a fighter going back for
	 * what it threw while its foe is not on top of it ({@link WeaponSense}).
	 */
	static @Nullable Entity nearestThrown(ServerLevel level, Mob mob) {
		Entity nearest = null;
		double best = Double.MAX_VALUE;
		boolean javelins = carries(mob, Kind.JAVELINS), boomerangs = carries(mob, Kind.BOOMERANGS);
		for (Entity e : level.getEntities(mob, mob.getBoundingBox().inflate(FETCH_RANGE), e -> e instanceof ItemEntity || e instanceof AbstractArrow)) {
			ItemStack stack = stackOf(e);
			if (stack == null || !(javelins && is(stack, Kind.JAVELINS) && !stack.is(Items.COBBLESTONE) || boomerangs && is(stack, Kind.BOOMERANGS))) {
				continue;
			}
			double d = mob.distanceToSqr(e);
			if (d < best) {
				best = d;
				nearest = e;
			}
		}
		return nearest;
	}

	/** The stack an item or a resting arrow/javelin/trident would give, or null if it can't be picked up. */
	private static @Nullable ItemStack stackOf(Entity e) {
		if (e instanceof ItemEntity item) {
			return item.hasPickUpDelay() ? null : item.getItem();
		}
		if (e instanceof AbstractArrow arrow && arrow.pickup == AbstractArrow.Pickup.ALLOWED && !snaps(arrow)
			&& arrow.getDeltaMovement().lengthSqr() < RESTING) {
			return arrow.getPickupItemStackOrigin();
		}
		return null;
	}

	private static boolean wanted(Mob mob, Map<String, Integer> ammo, @Nullable Item lost, ItemStack stack) {
		if (lost != null && stack.is(lost)) {
			return true;
		}
		for (Kind kind : Kind.values()) {
			if (kind == Kind.ARROWS && quiverBroken(mob)) {
				continue;
			}
			Integer left = ammo.get(kind.key);
			if (left != null && left < fullOf(mob, kind) && is(stack, kind)) {
				return true;
			}
		}
		return false;
	}

	private static void take(ServerLevel level, Mob mob, Entity e, ItemStack stack, @Nullable Item lost) {
		if (lost != null && stack.is(lost)) {
			mob.setItemInHand(InteractionHand.MAIN_HAND, stack.copyWithCount(1));
			LOST.remove(mob);
			used(e, stack, 1);
		} else {
			for (Kind kind : Kind.values()) {
				Map<String, Integer> ammo = mob.getAttachedOrElse(AMMO, Map.of());
				Integer left = ammo.get(kind.key);
				if (left == null || !is(stack, kind)) {
					continue;
				}
				if (kind == Kind.ARROWS && mob instanceof AbstractSkeleton skeleton) {
					// (a skeleton keeps all it finds)
					int found = e instanceof ItemEntity ? stack.getCount() : 1;
					set(mob, kind, left + found, fullOf(mob, kind));
					if (left == 0) {
						skeleton.reassessWeaponGoal();
					}
					used(e, stack, found);
					break;
				}
				int room = fullOf(mob, kind) - left;
				int per = perItem(kind);
				int count = Math.min((room + per - 1) / per, e instanceof ItemEntity ? stack.getCount() : 1);
				if (count > 0) {
					give(mob, kind, count * per);
					used(e, stack, count);
				}
				break;
			}
		}
		mob.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		level.playSound(null, mob.getX(), mob.getY(), mob.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.HOSTILE, 0.2F, 1.4F);
	}

	private static void used(Entity e, ItemStack stack, int count) {
		if (e instanceof ItemEntity item && stack.getCount() > count) {
			ItemStack rest = stack.copy();
			rest.shrink(count);
			item.setItem(rest);
		} else {
			e.discard();
		}
	}

	/**
	 * Folk and a village's guards fetch more from their stores while nothing is after them; a witch brews a potion back
	 * and a Hornkin scoops up magma the same way.
	 */
	private static void restock(ServerLevel level, Mob mob, Map<String, Integer> ammo, boolean calm) {
		if (!calm || !(mob instanceof Folk || mob instanceof Villager || mob instanceof net.minecraft.world.entity.monster.Witch
			|| mob instanceof com.jaymoskingdoms.nether.Hornkin)) {
			return;
		}
		long now = level.getGameTime();
		Long last = RESTOCKED.get(mob);
		if (last == null) {
			RESTOCKED.put(mob, now);
			return;
		}
		if (now - last < RESTOCK_TICKS) {
			return;
		}
		RESTOCKED.put(mob, now);
		for (Kind kind : List.of(Kind.values())) {
			if (kind == Kind.ROCKS || kind == Kind.KNIVES) {
				// rocks and knives are only ever picked up again
				continue;
			}
			if (kind == Kind.SHOT || kind == Kind.BALLS) {
				// powder only from the realm's powder garrison
				Integer short_ = ammo.get(kind.key);
				if (short_ != null && short_ < fullOf(mob, kind)) {
					garrison(level, mob, kind, short_ == 0);
				}
				continue;
			}
			Integer left = ammo.get(kind.key);
			if (left != null && left < fullOf(mob, kind)) {
				give(mob, kind, 1);
			}
		}
	}

	/**
	 * A realm's gunman short of {@code kind}: near his realm's powder magazine he draws a measure of gunpowder from it
	 * (none there, none had); further off, one that's run {@code dry} heads back to it.
	 */
	private static void garrison(ServerLevel level, Mob mob, Kind kind, boolean dry) {
		if (!(mob instanceof Worker worker) || worker.factionId() < 0 || Factions.level(level.getServer()) != level) {
			return;
		}
		Faction f = Factions.get(level.getServer(), worker.factionId());
		BlockPos magazine = f == null || f.fallen() ? null : PowderMagazine.nearest(level, f, mob.blockPosition());
		if (magazine == null) {
			return;
		}
		if (mob.blockPosition().closerThan(magazine, GARRISON_RANGE)) {
			if (PowderMagazine.take(level, f, 1) > 0) {
				give(mob, kind, perItem(kind));
			}
		} else if (dry && mob instanceof net.minecraft.world.entity.PathfinderMob walker && walker.getNavigation().isDone()) {
			walker.getNavigation().moveTo(magazine.getX() + 0.5, magazine.getY(), magazine.getZ() + 0.5, FETCH_SPEED);
		}
	}
}
