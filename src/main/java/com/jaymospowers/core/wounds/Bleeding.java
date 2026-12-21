package com.jaymospowers.core.wounds;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.BladeBlood;
import com.jaymospowers.core.Dismember;
import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import org.jspecify.annotations.Nullable;

/**
 * Wounds, phase 4 (0.14.4): open cuts, and the festering that comes of dirty ones. Andy (2026-10-20): "I dont want any
 * modern medicine".
 * <ul>
 * <li><b>Bleeding</b> ({@link #BLEEDING}): a blade's blow, a shot or a zombie's claws that takes at least
 * {@link #BLEED_FROM} from a part opens a cut there. A cut loses {@link #BLEED_DAMAGE} every {@link #BLEED_TICKS} (through
 * {@link Wounds#hurtPart}, the {@code jaymospowers:bleeding} damage) until it has bled {@link #CUT_POINTS} in all, then
 * scabs over ({@link #SCABBED}); while open, its part never heals past {@link #CUT_CAP}. A hard blow on a scab tears it
 * open again, a fresh cut. A heavy bleed never scabs: it bleeds until it's stemmed. A severed stump bleeds {@link #STUMP_BLEED} and crusts over by
 * itself only after {@link #STUMP_CRUST_TICKS}, long enough that an untended stump can kill (Andy: "they crust over after
 * a while but you bleed longer so you might die"); cautery ({@link Treatment}) closes it at once. Bosses and the bloodless ({@link BladeBlood#BLOODLESS}) never
 * bleed.</li>
 * <li><b>Festering</b> ({@link #FESTERING}): a dirty cut (a zombie's, or one dressed with a rag: {@link #DIRTY}) rolls
 * {@link #FESTER_CHANCE} every bleed tick while it bleeds or is dressed. A festering part never heals above where it is;
 * its owner has a fever (Weakness, {@link #FEVER_DAMAGE} to the body every {@link #FEVER_TICKS}). Cured by spirits or
 * honey poured on it. A limb left festering {@link #FESTER_LIMB_TICKS} is lost to save the body.</li>
 * <li><b>Dressings</b> ({@link #BANDAGED}): a bandage or rag heals its part a little at a time
 * ({@link Treatment}).</li>
 * </ul>
 * Kingdoms' villagers bandage the downed they tend: the scoreboard tag {@link #BANDAGED_TAG} stops that body's bleeding
 * and gives it a bandage's heal.
 */
public final class Bleeding {
	/** (0.14.4) A cut opens on a part that a blade, a shot or claws took at least this much from (health points). */
	public static final float BLEED_FROM = 2.0F;
	/**
	 * (0.15.4) Sharpness (Just-In COMBAT's idea: a sharpened weapon makes its target bleed): any weapon with it cuts, and
	 * each level lowers {@link #BLEED_FROM} by this much, to no less than {@link #SHARP_BLEED_FROM_MIN}.
	 */
	public static final float SHARPNESS_BLEED_FROM = 0.3F, SHARP_BLEED_FROM_MIN = 0.5F;
	/**
	 * Andy (2026-12-18): "every blade should have a percentage chance to open a cut rather than every hit bleeding". A blow
	 * heavy enough to cut opens one only this often, by the kind of blade (any other blade {@link #BLADE_CHANCE}; a
	 * zombie's claws {@link #CLAWS_CHANCE}; a spiked or barbed weapon that isn't a blade {@link #SPIKED_CHANCE}), plus
	 * {@link #WEIGHT_CHANCE} for each health point the blow took over the least and {@link #SHARP_CHANCE} a level of
	 * Sharpness, times {@link #DEPTH_CHANCE} by what its edge is made of ({@link CutDepth#material}), never above
	 * {@link #CUT_CHANCE_MAX}. Shots aren't rolled: one past the least cuts every time.
	 */
	static final Map<com.jaymospowers.combat.WeaponKind, Float> KIND_CHANCE = Map.of(
		com.jaymospowers.combat.WeaponKind.DAGGER, 0.30F,
		com.jaymospowers.combat.WeaponKind.RAPIER, 0.30F,
		com.jaymospowers.combat.WeaponKind.SWORD, 0.35F,
		com.jaymospowers.combat.WeaponKind.POLEARM, 0.35F,
		com.jaymospowers.combat.WeaponKind.SPEAR, 0.35F,
		com.jaymospowers.combat.WeaponKind.CLAW, 0.40F,
		com.jaymospowers.combat.WeaponKind.AXE, 0.45F,
		com.jaymospowers.combat.WeaponKind.GREATSWORD, 0.50F);
	static final float BLADE_CHANCE = 0.35F, CLAWS_CHANCE = 0.30F, SPIKED_CHANCE = 0.35F;
	static final float WEIGHT_CHANCE = 0.04F, SHARP_CHANCE = 0.06F, CUT_CHANCE_MAX = 0.9F;
	/** By {@link CutDepth}: shallow (wood, stone, flint, bone), normal, deep (diamond, netherite, obsidian). */
	static final float[] DEPTH_CHANCE = {0.7F, 1.0F, 1.3F};
	/** (0.14.4) A cut's loss every {@link #BLEED_TICKS}, and a severed stump's. */
	public static final float BLEED_DAMAGE = 0.5F, STUMP_BLEED = 1.0F;
	/** (0.14.4) How often the bleeding bleeds (ticks). */
	public static final int BLEED_TICKS = 80;
	/**
	 * Andy (2026-12-21): "anytime it is applied it should bleed over time for 6 half hearts, then scab over, cuts can be
	 * reopened". What a plain cut bleeds in all (health points) before it scabs over by itself; held shut
	 * ({@link WoundHold}) it bleeds slower and takes longer to get there. Lying downed it still runs down at the cut's
	 * own pace (the downed lose blood instead of health, {@code BleedOut}), so it scabs in the same time.
	 */
	public static final float CUT_POINTS = 6.0F;
	/** How long a severed stump bleeds before it crusts over by itself (ticks): 90 s at {@link #STUMP_BLEED}, about 22 health. */
	public static final int STUMP_CRUST_TICKS = 1800;
	/**
	 * How long {@code body}'s wounds take to close by themselves, against anyone else's (1): a plain cut's
	 * {@link #CUT_POINTS} take that many times as long to bleed, and {@link #STUMP_CRUST_TICKS} is multiplied by it. Jaymo's Kingdoms sets this at server start (its {@code PowersCompat}, a
	 * Brute's Scar Tissue); without Kingdoms everyone's is 1.
	 */
	public static java.util.function.ToDoubleFunction<LivingEntity> closing = body -> 1.0;
	/**
	 * What each bleed tick's harm to {@code body} is multiplied by, against anyone else's (1). Jaymo's Kingdoms sets this at
	 * server start (a blood Sorcerer's Element's Hide); without Kingdoms everyone's is 1.
	 */
	public static java.util.function.ToDoubleFunction<LivingEntity> harm = body -> 1.0;
	/** (0.14.4) An open cut's part heals no further than this fraction (stitching or a bandage closes it). */
	public static final float CUT_CAP = 0.5F;
	/** (0.14.4) A dirty cut's chance to fester, each bleed tick. */
	public static final float FESTER_CHANCE = 0.05F;
	/** (Andy, 2026-11-23: "none for rags, with less chance of infection") A dirty cut under a rag festers at this chance instead. */
	public static final float RAG_FESTER_CHANCE = 0.025F;
	/**
	 * (0.14.4) A fever: this often (ticks), this much off the body. (0.14.5) Every minute, was every 20 s: a festering
	 * body can't heal, so a fever every 20 s downed a player from a single dirty cut on the chest within a minute or two.
	 */
	public static final int FEVER_TICKS = 1200;
	public static final float FEVER_DAMAGE = 1.0F;
	/** (0.14.4) A limb festering this long (a Minecraft day) is lost to save the body. */
	public static final int FESTER_LIMB_TICKS = 24000;
	/** (0.14.4) A part cleaned with spirits or honey can't turn dirty for this long (ticks). */
	public static final int CLEAN_TICKS = 6000;
	/** (0.14.4) Dressings heal this often (ticks). */
	static final int DRESS_STEP = 20;
	/**
	 * How long a stump bound by those who tended someone ({@link #bindStumps}) keeps its binding on show (ticks; a Minecraft
	 * day). Not saved: a reload takes it off, as it does a dressing's heal.
	 */
	public static final int STUMP_BINDING_TICKS = 24000;
	/** (0.14.4) Put on a body by Kingdoms' tending villagers: its bleeding stops, with a bandage's heal. */
	public static final String BANDAGED_TAG = "jaymospowers_bandaged";
	/**
	 * Scoreboard tags on a shot for the kind of wound it leaves ({@code gear/arrow/HeadFx}): one that tears (a swallowtail
	 * arrowhead) opens a cut on any part it hurts that mail or plate doesn't cover, however little it took; a narrow one
	 * (a bodkin) never opens one.
	 */
	public static final String TEARS = "jaymospowers.tears", NARROW = "jaymospowers.narrow_wound";
	public static final ResourceKey<DamageType> BLEEDING_DAMAGE = ResourceKey.create(Registries.DAMAGE_TYPE, JaymosPowers.id("bleeding"));

	// ---- heavy bleeding ---------------------------------------------------------------------------------------------------
	/*
	 * Andy (2026-12-06): "a new injury called a heavy bleed modeled after tarkov that scales from the damage inflicted, and
	 * requires multiple bandages or windlass to heal ... fairly rare or achieved through specific heavy, barbed or spiked
	 * weapons". A heavy bleed is a cut ({@link #BLEEDING}) with layers on it ({@link #HEAVY}): each layer is one more
	 * dressing it takes to stem it, and each makes it bleed harder. (Andy, 2026-12-21: "heavy bleeds dont scab up and tick
	 * as long as they are active so they need to be stemmed") It never closes by itself.
	 */
	/** A cut from an ordinary weapon may be heavy once it took at least this from its part (health points). */
	public static final float HEAVY_FROM = 6.0F;
	/** An ordinary cut's chance to be heavy at {@link #HEAVY_FROM}, more per point past it, and never more than the last. */
	public static final float HEAVY_CHANCE = 0.05F, HEAVY_CHANCE_STEP = 0.04F, HEAVY_CHANCE_MAX = 0.3F;
	/** A rending weapon's cut ({@link #rends}: heavy, barbed or spiked) may be heavy from this much, at these chances. */
	public static final float REND_FROM = 3.0F, REND_CHANCE = 0.25F, REND_CHANCE_STEP = 0.05F, REND_CHANCE_MAX = 0.6F;
	/** A heavy bleed's layers: one per this many health points the blow took, plus one, from the least to the most. */
	public static final float HEAVY_POINTS_PER_LAYER = 5.0F;
	public static final int HEAVY_LAYERS_MIN = 2, HEAVY_LAYERS_MAX = 4;
	/** A heavy bleed's loss every {@link #BLEED_TICKS}: this, and this more per layer (two layers 1.25, four 1.75). */
	public static final float HEAVY_BLEED = 0.75F, HEAVY_BLEED_PER_LAYER = 0.25F;
	/** How many layers needle and thread take off a heavy bleed (a bandage, a rag or yarrow takes one). */
	public static final int NEEDLE_LAYERS = 2;
	/** Bits per part in {@link #HEAVY}, and the mask of one part's layers. */
	static final int HEAVY_BITS = 3, HEAVY_MASK = 0b111;
	/**
	 * Heavy-weapon words in an item's id (a cutting weapon heavy enough to rend, beyond {@link com.jaymospowers.combat.WeaponKind}'s
	 * greatswords and polearms), and barbed and spiked ones; the item tag {@link #RENDING_TAG} adds any others.
	 */
	private static final String[] REND_WORDS = {"battleaxe", "battle_axe", "war_axe", "waraxe", "great_axe", "greataxe", "double_axe",
		"executioner", "barbed", "serrated", "sawtooth", "sawblade", "saw_blade", "jagged", "spiked", "morning_star", "morningstar",
		"studded_club", "harpoon", "broadhead", "swallowtail", "ripper"};
	/** Weapons that rend ({@link #rends}), for a datapack to add to. */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> RENDING_TAG = net.minecraft.tags.TagKey.create(Registries.ITEM,
		JaymosPowers.id("rending"));
	/** On a shot (an entity tag), a loosed broadhead's ({@code armory.BroadheadArrowItem}): its barbed head rends. */
	public static final String BROADHEAD_TAG = "jaymospowers_broadhead";
	/**
	 * The heavy bleeds' layers, {@link #HEAVY_BITS} per part (by {@link BodyPart#ordinal()}; 0: not heavy). Saved, server
	 * side (the body screen is sent what it shows). Not kept through death.
	 */
	public static final AttachmentType<Long> HEAVY = AttachmentRegistry.create(JaymosPowers.id("wounds_heavy_bleeding"),
		builder -> builder.persistent(Codec.LONG));

	/**
	 * (0.14.4) The bleeding parts (a bit per {@link BodyPart#ordinal()}; one that's severed is a stump). Saved, not kept
	 * through death. Synced to everyone: an open cut shows on the body until it is dressed or closes (the client's
	 * {@code DressingsLayer}).
	 */
	public static final AttachmentType<Integer> BLEEDING = AttachmentRegistry.create(JaymosPowers.id("wounds_bleeding"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/**
	 * The parts whose cut has scabbed over ({@link #CUT_POINTS} bled): a hard blow there tears it open again
	 * ({@link #onHit}). It goes once the part is whole again, or is gone. Saved, synced to everyone, not kept through death.
	 */
	public static final AttachmentType<Integer> SCABBED = AttachmentRegistry.create(JaymosPowers.id("wounds_scabbed"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** (0.14.4) The festering parts. Saved, synced to the owner (the fever's shimmer). */
	public static final AttachmentType<Integer> FESTERING = AttachmentRegistry.create(JaymosPowers.id("wounds_festering"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));
	/** (0.14.4) When each part began to fester (game time, by {@link BodyPart#ordinal()}; 0: not). Saved, server side. */
	public static final AttachmentType<List<Long>> FESTER_SINCE = AttachmentRegistry.create(JaymosPowers.id("wounds_fester_since"),
		builder -> builder.persistent(Codec.LONG.listOf()));
	/** (0.14.4) Dirty cuts (a zombie's, a rag's dressing): they may fester. Saved, server side. */
	public static final AttachmentType<Integer> DIRTY = AttachmentRegistry.create(JaymosPowers.id("wounds_dirty"),
		builder -> builder.persistent(Codec.INT));
	/** (0.14.4) Parts with a dressing on (healing). Saved, server side. */
	public static final AttachmentType<Integer> BANDAGED = AttachmentRegistry.create(JaymosPowers.id("wounds_bandaged"),
		builder -> builder.persistent(Codec.INT));
	/**
	 * (0.15.90) The parts wearing a dressing anyone can see (a bit per {@link BodyPart#ordinal()}), and, shifted up
	 * {@link #RAG_SHIFT}, which of those are rags. Put on with a dressing; it stays on after the dressing's heal is spent,
	 * until the part is whole, not bleeding and not festering (or it's gone). Saved, synced to everyone, not kept through
	 * death.
	 */
	public static final AttachmentType<Integer> WRAPPED = AttachmentRegistry.create(JaymosPowers.id("wounds_wrapped"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	public static final int RAG_SHIFT = 16;

	private static final int PARTS = BodyPart.values().length;
	/** Everyone bleeding, festering, dressed or dirty. Not saved: a reload finds them again. */
	private static final Set<LivingEntity> TRACKED = new HashSet<>();
	/** When each bleeding stump began to bleed (game time, by ordinal). Not saved: after a reload it counts from then. */
	private static final Map<LivingEntity, long[]> CUT_SINCE = new WeakHashMap<>();
	/** What each open plain cut has still to bleed before it scabs (health points, by ordinal). Not saved: a reload starts it afresh. */
	private static final Map<LivingEntity, float[]> CUT_LEFT = new WeakHashMap<>();
	/** Who opened each part's cut (by part ordinal), so a death by bleeding is theirs: the kill, its loot and advancements. */
	private static final Map<LivingEntity, java.util.UUID[]> OPENED_BY = new WeakHashMap<>();
	/** The one whose blow is opening a cut right now ({@link #onHit}); else the last to hurt the body counts. */
	private static @Nullable Entity opening;
	/** A dressing's heal left, and its heal per {@link #DRESS_STEP}, by ordinal. Not saved: a reload ends it. */
	private static final Map<LivingEntity, float[][]> DRESSING = new WeakHashMap<>();
	/** Until when each part stays clean (game time, by ordinal). Not saved. */
	private static final Map<LivingEntity, long[]> CLEANED = new WeakHashMap<>();
	/** Until when each bound stump keeps its binding on ({@link #STUMP_BINDING_TICKS}; game time, by ordinal). Not saved. */
	private static final Map<LivingEntity, long[]> BOUND = new WeakHashMap<>();

	private Bleeding() {
	}

	static void register() {
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (entity instanceof LivingEntity living && (bleeding(living) | festering(living) | bandaged(living) | dirty(living) | wrapped(living)
				| scabbed(living)) != 0) {
				TRACKED.add(living);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(Bleeding::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			TRACKED.clear();
			CUT_SINCE.clear();
			CUT_LEFT.clear();
			DRESSING.clear();
			CLEANED.clear();
			BOUND.clear();
		});
	}

	// ---- queries ----------------------------------------------------------------------------------------------------------

	public static int bleeding(Entity entity) {
		return entity.getAttachedOrElse(BLEEDING, 0);
	}

	/** The parts with a scab on (a bit per {@link BodyPart#ordinal()}). */
	public static int scabbed(Entity entity) {
		return entity.getAttachedOrElse(SCABBED, 0);
	}

	public static int festering(Entity entity) {
		return entity.getAttachedOrElse(FESTERING, 0);
	}

	public static int bandaged(Entity entity) {
		return entity.getAttachedOrElse(BANDAGED, 0);
	}

	public static int dirty(Entity entity) {
		return entity.getAttachedOrElse(DIRTY, 0);
	}

	/** (0.15.90) The parts wearing a dressing you can see (the low bits), and which are rags (above {@link #RAG_SHIFT}). */
	public static int wrapped(Entity entity) {
		return entity.getAttachedOrElse(WRAPPED, 0);
	}

	/** How many layers the heavy bleed on {@code part} has (0: none, or only a plain cut). */
	public static int heavy(Entity entity, BodyPart part) {
		return (int) (entity.getAttachedOrElse(HEAVY, 0L) >>> (part.ordinal() * HEAVY_BITS)) & HEAVY_MASK;
	}

	/** The parts bleeding heavily (a bit per {@link BodyPart#ordinal()}). */
	public static int heavyParts(Entity entity) {
		long all = entity.getAttachedOrElse(HEAVY, 0L);
		int mask = 0;
		for (BodyPart part : BodyPart.values()) {
			if ((all >>> (part.ordinal() * HEAVY_BITS) & HEAVY_MASK) != 0) {
				mask |= Breaks.bit(part);
			}
		}
		return mask;
	}

	private static void setHeavy(LivingEntity entity, BodyPart part, int layers) {
		int shift = part.ordinal() * HEAVY_BITS;
		long all = entity.getAttachedOrElse(HEAVY, 0L) & ~((long) HEAVY_MASK << shift) | (long) Math.max(0, Math.min(HEAVY_MASK, layers)) << shift;
		if (all == 0L) {
			if (entity.hasAttached(HEAVY)) {
				entity.removeAttached(HEAVY);
			}
		} else {
			entity.setAttached(HEAVY, all);
		}
	}

	/** Whether {@code weapon} rends: a heavy cutting weapon (a greatsword, a polearm, a war axe), or a barbed or spiked one. */
	public static boolean rends(@Nullable ItemStack weapon) {
		if (weapon == null || weapon.isEmpty()) {
			return false;
		}
		if (weapon.is(RENDING_TAG)) {
			return true;
		}
		com.jaymospowers.combat.WeaponKind kind = com.jaymospowers.combat.WeaponKind.of(weapon);
		if (kind == com.jaymospowers.combat.WeaponKind.GREATSWORD || kind == com.jaymospowers.combat.WeaponKind.POLEARM) {
			return true;
		}
		String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(weapon.getItem()).getPath();
		for (String word : REND_WORDS) {
			if (path.contains(word)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * A cut just opened (or reopened) on {@code part} by a blow that took {@code took} from it: whether it's a heavy bleed,
	 * and how heavy. Rare from an ordinary weapon and a hard blow ({@link #HEAVY_FROM}); likely from one that {@code rends}.
	 * A heavy bleed struck again gets a layer worse.
	 */
	private static void maybeHeavy(LivingEntity victim, BodyPart part, float took, boolean rends) {
		if ((bleeding(victim) & Breaks.bit(part)) == 0 || Breaks.missing(victim, part) || held(victim, part)) {
			return;
		}
		float from = rends ? REND_FROM : HEAVY_FROM;
		if (took < from) {
			return;
		}
		float chance = rends ? Math.min(REND_CHANCE_MAX, REND_CHANCE + REND_CHANCE_STEP * (took - from))
			: Math.min(HEAVY_CHANCE_MAX, HEAVY_CHANCE + HEAVY_CHANCE_STEP * (took - from));
		if (victim.getRandom().nextFloat() >= chance) {
			return;
		}
		int had = heavy(victim, part);
		int layers = Math.max(HEAVY_LAYERS_MIN, Math.min(HEAVY_LAYERS_MAX, 1 + (int) (took / HEAVY_POINTS_PER_LAYER)));
		layers = had > 0 ? Math.min(HEAVY_LAYERS_MAX, Math.max(layers, had + 1)) : layers;
		setHeavy(victim, part, layers);
		if (victim instanceof Player player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.heavy_bleeding", part.displayName(), layers)
				.withStyle(ChatFormatting.DARK_RED));
		}
	}

	/**
	 * One dressing's worth packed into the cut on {@code part} ({@code layers} of it: needle and thread does more): a heavy
	 * bleed loses that many layers and goes on bleeding while any are left; a plain cut stops. True if it has stopped.
	 */
	static boolean stem(LivingEntity entity, BodyPart part, int layers) {
		int had = heavy(entity, part);
		if (had > layers && (bleeding(entity) & Breaks.bit(part)) != 0) {
			setHeavy(entity, part, had - layers);
			return false;
		}
		return stop(entity, part, false);
	}

	/**
	 * A dressing packed into a heavy bleed that still bleeds ({@link #stem} said so): it shows on the part, linen or a rag,
	 * and a dirty rag may yet make it fester; it heals nothing till the bleeding's stemmed.
	 */
	static void pack(LivingEntity entity, BodyPart part, boolean dirty, boolean rag) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		int bit = Breaks.bit(part);
		set(entity, WRAPPED, wrapped(entity) & ~(bit << RAG_SHIFT) | bit | (rag ? bit << RAG_SHIFT : 0));
		if (dirty && !clean(entity, part.ordinal(), level.getGameTime())) {
			set(entity, DIRTY, dirty(entity) | bit);
		}
		TRACKED.add(entity);
	}

	/**
	 * A windlass on {@code part}, a limb (a strip of linen round it, twisted tight with a stick): its bleeding stops,
	 * however heavy, a stump's too, and it stays on, showing ({@link #WRAPPED}), until the limb is whole. True if it stopped.
	 */
	static boolean windlass(LivingEntity entity, BodyPart part) {
		boolean stump = Breaks.missing(entity, part);
		if (!stop(entity, part, true)) {
			return false;
		}
		int bit = Breaks.bit(part);
		if (stump && entity.level() instanceof ServerLevel level) {
			BOUND.computeIfAbsent(entity, e -> new long[PARTS])[part.ordinal()] = level.getGameTime() + STUMP_BINDING_TICKS;
		}
		set(entity, WRAPPED, wrapped(entity) & ~(bit << RAG_SHIFT) | bit);
		TRACKED.add(entity);
		return true;
	}

	/** The bleeding parts that are stumps (severed): cautery closes them, or they crust over after {@link #STUMP_CRUST_TICKS}. */
	static int stumps(LivingEntity entity) {
		int mask = bleeding(entity);
		int stumps = 0;
		for (BodyPart part : BodyPart.values()) {
			if ((mask & Breaks.bit(part)) != 0 && Breaks.missing(entity, part)) {
				stumps |= Breaks.bit(part);
			}
		}
		return stumps;
	}

	/** Whether {@code entity} can bleed at all: a body Wounds parts, with blood in it, not a creative player. */
	static boolean bleeds(LivingEntity entity) {
		BodyPlan plan = BodyPlan.of(entity);
		return plan != null && entity.isAlive() && BladeBlood.bleeds(entity)
			&& !(entity instanceof Player player && (player.isCreative() || player.isSpectator()));
	}

	private static void set(LivingEntity entity, AttachmentType<Integer> type, int mask) {
		if (mask == 0) {
			if (entity.hasAttached(type)) {
				entity.removeAttached(type);
			}
		} else if (entity.getAttachedOrElse(type, 0) != mask) {
			entity.setAttached(type, mask);
		}
	}

	private static boolean clean(LivingEntity entity, int ordinal, long now) {
		long[] until = CLEANED.get(entity);
		return until != null && until[ordinal] > now;
	}

	// ---- opening and closing ----------------------------------------------------------------------------------------------

	/**
	 * (0.14.4) A routed hit ({@link Wounds}): a blade's, a shot's or a zombie's claws that took enough from the part it
	 * landed on may open a cut there. Andy (2026-12-18): "every blade should have a percentage chance to open a cut rather
	 * than every hit bleeding": a blade, claws or a spiked weapon rolls {@link #cutChance}; a shot past the least still cuts
	 * every time. And "there should be no bleeding without a cut": the blow shows blood ({@link BladeBlood#cutBlood}) only
	 * where it leaves a cut or a stump open on the part it landed on.
	 */
	static void onHit(LivingEntity victim, BodyPlan plan, DamageSource source, @Nullable BodyPart landed, float[] was, float[] now, float damage) {
		if (landed == null || plan == BodyPlan.SIMPLE) {
			return;
		}
		int index = plan.index(landed);
		if (com.jaymospowers.combat.FireSear.sears(victim, source)) {
			// a hot blade cauterises as it cuts: no cut opens, and one already open where it lands is seared shut
			if (index >= 0 && was[index] > now[index]) {
				stop(victim, landed, false);
			}
			return;
		}
		ItemStack weapon = source.getWeaponItem();
		int sharpness = sharpness(victim, weapon);
		float bleedFrom = bleedFrom(victim, weapon, sharpness);
		Entity direct = source.getDirectEntity();
		if (index >= 0 && (scabbed(victim) & Breaks.bit(landed)) != 0 && was[index] - now[index] >= BLEED_FROM
			&& (source.getEntity() != null || direct != null)) {
			// (Andy, 2026-12-21: "cuts can be reopened") a hard blow on a scab, blade or not, tears it open: a fresh cut
			opening = source.getEntity();
			try {
				open(victim, landed, false);
			} finally {
				opening = null;
			}
			if ((bleeding(victim) & Breaks.bit(landed)) != 0) {
				BladeBlood.cutBlood(victim, source, damage);
				if (victim instanceof Player player) {
					player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.scab_torn", landed.displayName())
						.withStyle(ChatFormatting.RED));
				}
			}
			return;
		}
		// a heavy, barbed or spiked weapon, or a barbed head, rends: its cuts are likelier to bleed heavily
		boolean rends = direct instanceof Projectile ? direct.entityTags().contains(TEARS) || direct.entityTags().contains(BROADHEAD_TAG) : rends(weapon);
		if (index >= 0 && was[index] > now[index] && direct != null && direct.entityTags().contains(TEARS)
			&& !turnsPoints(victim, landed)) {
			// a tearing head opens whatever bare or padded flesh it hurts at all
			opening = source.getEntity();
			try {
				open(victim, landed, false);
			} finally {
				opening = null;
			}
			maybeHeavy(victim, landed, was[index] - now[index], true);
			if ((bleeding(victim) & Breaks.bit(landed)) != 0) {
				BladeBlood.cutBlood(victim, source, damage);
			}
			return;
		}
		if (index < 0) {
			return;
		}
		float loss = was[index] - now[index];
		Entity by = source.getEntity();
		if (direct != null && direct.entityTags().contains(NARROW)) {
			return;
		}
		boolean blade = weapon != null && (Dismember.blade(weapon) || sharpness > 0);
		if (blade && com.jaymospowers.combat.Blows.nearHilt(victim, source)) {
			// (a blade meeting the body near its hilt bruises, it doesn't cut: Andy's swing picks, combat.Blows#edge)
			return;
		}
		boolean claws = by instanceof Zombie && direct == by;
		// (a spiked club or morning star isn't a blade, but its spikes open the flesh)
		if (!blade && !claws && !(direct instanceof Projectile) && !rends) {
			return;
		}
		// (Andy, 2026-12-16: "Bladed attacks that hit armor shouldnt bleed") the armour over where it lands turns the cut
		if (!(direct instanceof Projectile) && armourTurns(victim, landed, weapon, claws)) {
			return;
		}
		int bit = Breaks.bit(landed);
		boolean fresh = (bleeding(victim) & bit) == 0;
		if (loss >= bleedFrom && (direct instanceof Projectile
			|| victim.getRandom().nextFloat() < cutChance(weapon, blade, claws, sharpness, loss - bleedFrom))) {
			opening = by;
			try {
				open(victim, landed, by instanceof Zombie);
			} finally {
				opening = null;
			}
			maybeHeavy(victim, landed, loss, rends);
			// a blade that just opened a bleeding cut shows it (Andy, 2026-12-01)
			if (fresh && blade && (bleeding(victim) & bit) != 0 && by instanceof LivingEntity striker) {
				com.jaymospowers.core.blood.CutBurst.burst(victim, striker, loss);
			}
		}
		// a blow that opened a cut, or landed on one already open, draws blood; one that cut nothing shows none
		if ((bleeding(victim) & bit) != 0) {
			BladeBlood.cutBlood(victim, source, damage);
		}
	}

	/**
	 * A blade's, claws' or spiked weapon's blow on someone lying downed ({@link Wounds} routes no parts then): it rolls
	 * {@link #cutChance} like any other and opens its cut on the body. Blood only where that cut opened or the body already
	 * bleeds. Shots past the least cut every time, as on their feet.
	 */
	static void onDownedHit(LivingEntity victim, DamageSource source, float damage) {
		if (damage <= 0.0F || !bleeds(victim) || com.jaymospowers.combat.FireSear.sears(victim, source)) {
			return;
		}
		BodyPlan plan = BodyPlan.of(victim);
		if (plan == null || plan == BodyPlan.SIMPLE || plan.index(BodyPart.BODY) < 0) {
			return;
		}
		ItemStack weapon = source.getWeaponItem();
		Entity direct = source.getDirectEntity();
		Entity by = source.getEntity();
		if (direct != null && direct.entityTags().contains(NARROW)) {
			return;
		}
		int sharpness = sharpness(victim, weapon);
		boolean blade = weapon != null && (Dismember.blade(weapon) || sharpness > 0);
		boolean claws = by instanceof Zombie && direct == by;
		boolean rends = direct instanceof Projectile ? direct.entityTags().contains(TEARS) || direct.entityTags().contains(BROADHEAD_TAG) : rends(weapon);
		if (!blade && !claws && !(direct instanceof Projectile) && !rends
			|| blade && com.jaymospowers.combat.Blows.nearHilt(victim, source)
			|| !(direct instanceof Projectile) && armourTurns(victim, BodyPart.BODY, weapon, claws)) {
			return;
		}
		float bleedFrom = bleedFrom(victim, weapon, sharpness);
		if (damage >= bleedFrom && (direct instanceof Projectile
			|| victim.getRandom().nextFloat() < cutChance(weapon, blade, claws, sharpness, damage - bleedFrom))) {
			opening = by;
			try {
				open(victim, BodyPart.BODY, by instanceof Zombie);
			} finally {
				opening = null;
			}
			maybeHeavy(victim, BodyPart.BODY, damage, rends);
		}
		if (bleeding(victim) != 0) {
			BladeBlood.cutBlood(victim, source, damage);
		}
	}

	/**
	 * A blade's blow on a body with no parts to cut (a fish, a slime, a creeper: {@link BodyPlan#SIMPLE}) or none we know:
	 * whether it "cuts", by the same roll, so it draws blood ({@link BladeBlood}). Nothing is left open on it.
	 */
	public static boolean cutsWhole(LivingEntity victim, DamageSource source, float damage) {
		ItemStack weapon = source.getWeaponItem();
		int sharpness = sharpness(victim, weapon);
		float bleedFrom = bleedFrom(victim, weapon, sharpness);
		return damage >= bleedFrom && victim.getRandom().nextFloat() < cutChance(weapon, true, false, sharpness, damage - bleedFrom);
	}

	/** {@code weapon}'s Sharpness level (0 for none or off the server). */
	private static int sharpness(LivingEntity victim, @Nullable ItemStack weapon) {
		return weapon == null || !(victim.level() instanceof ServerLevel level) ? 0
			: EnchantmentHelper.getItemEnchantmentLevel(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS), weapon);
	}

	/** The least a blow of {@code weapon} must take from a part to cut it: Sharpness and a deeper edge lower it. */
	private static float bleedFrom(LivingEntity victim, @Nullable ItemStack weapon, int sharpness) {
		float bleedFrom = sharpness > 0 ? Math.max(SHARP_BLEED_FROM_MIN, BLEED_FROM - SHARPNESS_BLEED_FROM * sharpness) : BLEED_FROM;
		// a deeper blade opens a cut at a lighter blow, a shallow one wants a harder
		return bleedFrom * CutDepth.bleedFromScale(victim.level(), weapon);
	}

	/**
	 * The chance a blow heavy enough to cut ({@code over} health points past the least) opens one: its kind's
	 * ({@link #KIND_CHANCE}), more for each point over, each level of Sharpness and a keener edge, never above
	 * {@link #CUT_CHANCE_MAX}.
	 */
	static float cutChance(@Nullable ItemStack weapon, boolean blade, boolean claws, int sharpness, float over) {
		float chance;
		if (claws && !blade) {
			chance = CLAWS_CHANCE;
		} else if (!blade) {
			chance = SPIKED_CHANCE;
		} else {
			com.jaymospowers.combat.WeaponKind kind = weapon == null ? null : com.jaymospowers.combat.WeaponKind.of(weapon);
			chance = kind == null ? BLADE_CHANCE : KIND_CHANCE.getOrDefault(kind, BLADE_CHANCE);
		}
		chance += WEIGHT_CHANCE * Math.max(over, 0.0F) + SHARP_CHANCE * sharpness;
		chance *= DEPTH_CHANCE[CutDepth.material(weapon)];
		return Math.min(CUT_CHANCE_MAX, chance);
	}

	/**
	 * Whether the armour over {@code part} of {@code victim} turns this blow's cut: any worn piece there (padding, mail,
	 * plate, and the harness layers under them) that the blow doesn't get through ({@code combat.Blows#cover}: the same
	 * crunch and armour-piercing slash the blow shows). A thrust finds the gaps in mail and plate, an axe's weight bites
	 * through plate, a sword's cut parts padding but not mail or plate. Claws ({@code claws}) are stopped by any armour
	 * ({@link #covered}). A blow on the face under an open helmet, and a broken piece, cover nothing.
	 */
	private static boolean armourTurns(LivingEntity victim, BodyPart part, @Nullable ItemStack weapon, boolean claws) {
		if (claws) {
			// (Andy's pick: any armour stops claws, padding too)
			return covered(victim, part);
		}
		com.jaymospowers.combat.WeaponKind kind = weapon == null ? com.jaymospowers.combat.WeaponKind.CLAW
			: com.jaymospowers.combat.WeaponKind.of(weapon);
		if (kind == null) {
			// (a blade we know no kind of, or a sharpened tool: it cuts)
			kind = com.jaymospowers.combat.WeaponKind.SWORD;
		}
		boolean bare = part == BodyPart.HEAD && com.jaymospowers.core.ArmourFace.skipped(victim);
		return !com.jaymospowers.combat.Blows.cover(victim, part, bare, kind).through();
	}

	/**
	 * Whether any worn armour lies over {@code part} of {@code victim} (padding, mail or plate, a harness layer included; a
	 * broken piece, or the face under an open helmet a blow just skipped, is bare).
	 */
	public static boolean covered(LivingEntity victim, BodyPart part) {
		boolean bare = part == BodyPart.HEAD && com.jaymospowers.core.ArmourFace.skipped(victim);
		return com.jaymospowers.combat.Blows.cover(victim, part, bare, com.jaymospowers.combat.WeaponKind.CLAW).outer()
			!= com.jaymospowers.core.ArmourKind.NONE;
	}

	/**
	 * A cut a power or a special move opens on {@code part} by itself (Xenoform's claws, a calculated strike, a bayonet's
	 * thrust, caltrops underfoot): Andy's pick (2026-12-16), "armour stops those too", so none opens where any armour
	 * lies over the part ({@link #covered}). Shots keep their own rules and call {@link #open}.
	 */
	public static void openStruck(LivingEntity entity, BodyPart part, boolean dirty) {
		if (!covered(entity, part)) {
			open(entity, part, dirty);
		}
	}

	/** Whether mail or plate lies over {@code part} of {@code victim} (points that tear slide off it). */
	private static boolean turnsPoints(LivingEntity victim, BodyPart part) {
		net.minecraft.world.entity.EquipmentSlot slot = switch (part) {
			case HEAD -> net.minecraft.world.entity.EquipmentSlot.HEAD;
			case LEFT_LEG, RIGHT_LEG, FRONT_LEGS, HIND_LEGS, LEGS -> net.minecraft.world.entity.EquipmentSlot.LEGS;
			case LEFT_FOOT, RIGHT_FOOT -> net.minecraft.world.entity.EquipmentSlot.FEET;
			default -> net.minecraft.world.entity.EquipmentSlot.CHEST;
		};
		com.jaymospowers.core.ArmourKind armour = com.jaymospowers.core.ArmourKind.worn(victim, slot);
		return armour == com.jaymospowers.core.ArmourKind.MAIL || armour == com.jaymospowers.core.ArmourKind.PLATE;
	}

	/** (0.14.4) Opens a cut on {@code part} ({@code dirty}: it may fester). A severed part bleeds as a stump ({@link #stump}) instead. */
	public static void open(LivingEntity entity, BodyPart part, boolean dirty) {
		if (!bleeds(entity) || !(entity.level() instanceof ServerLevel level) || BodyPlan.of(entity).index(part) < 0 || Breaks.missing(entity, part)) {
			return;
		}
		int bit = Breaks.bit(part);
		int mask = bleeding(entity);
		long now = level.getGameTime();
		// (a fresh blow on an open cut starts its bleeding over: CUT_POINTS from now)
		CUT_LEFT.computeIfAbsent(entity, e -> full())[part.ordinal()] = CUT_POINTS;
		if (dirty && !clean(entity, part.ordinal(), now)) {
			set(entity, DIRTY, dirty(entity) | bit);
		}
		TRACKED.add(entity);
		if ((mask & bit) != 0) {
			return;
		}
		boolean scab = (scabbed(entity) & bit) != 0;
		set(entity, SCABBED, scabbed(entity) & ~bit);
		set(entity, BLEEDING, mask | bit);
		creditOpener(entity, part);
		if (entity instanceof Player player && !scab) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.bleeding", part.displayName()).withStyle(ChatFormatting.RED));
		}
	}

	/**
	 * (Andy, 2026-12-08) A cut on {@code part} as something stuck in it comes out ({@code TakenCare}): a plain cut with
	 * {@code layers} 0, else a heavy bleed of that many layers (a big blade worked out of the flesh bleeds hardest).
	 */
	static void openPulled(LivingEntity entity, BodyPart part, int layers) {
		open(entity, part, false);
		if (layers > 0 && (bleeding(entity) & Breaks.bit(part)) != 0) {
			setHeavy(entity, part, Math.max(heavy(entity, part), layers));
		}
	}

	/** (0.14.4) A part just severed ({@link Dismember}): its stump bleeds until it's cauterised. Not the head (that's death). */
	public static void stump(LivingEntity entity, BodyPart part) {
		// Rubber-folk stumps close on themselves and mend (Cruor pick: "Rubber-folk skip it, since they mend")
		if (part.vital() || !bleeds(entity) || BodyPlan.of(entity).index(part) < 0 || com.jaymospowers.core.Dismember.rubber(entity)) {
			return;
		}
		set(entity, BLEEDING, bleeding(entity) | Breaks.bit(part));
		set(entity, SCABBED, scabbed(entity) & ~Breaks.bit(part));
		creditOpener(entity, part);
		TRACKED.add(entity);
	}

	/** A fresh {@link #CUT_LEFT} row: every part's cut has all of {@link #CUT_POINTS} to bleed. */
	private static float[] full() {
		float[] left = new float[PARTS];
		java.util.Arrays.fill(left, CUT_POINTS);
		return left;
	}

	/** How recent (ticks) a hurt must be for its giver to own a cut no blow opened. */
	static final int CREDIT_RECENT = 20;

	/** Notes who opened the cut on {@code part}: the blow opening it, else whoever last hurt the body. */
	private static void creditOpener(LivingEntity entity, BodyPart part) {
		// whoever last hurt it counts only if that was a moment ago (a limb rotting off later isn't their cut)
		Entity by = opening != null ? opening
			: entity.tickCount - entity.getLastHurtByMobTimestamp() <= CREDIT_RECENT ? entity.getLastHurtByMob() : null;
		if (by == null || by == entity) {
			OPENED_BY.computeIfPresent(entity, (e, ids) -> {
				ids[part.ordinal()] = null;
				return ids;
			});
			return;
		}
		OPENED_BY.computeIfAbsent(entity, e -> new java.util.UUID[PARTS])[part.ordinal()] = by.getUUID();
	}

	/** Whoever opened the cut on {@code part} of {@code body}, if they're still about: the one a bleed-out is credited to. */
	private static @Nullable Entity opener(ServerLevel level, LivingEntity body, BodyPart part) {
		java.util.UUID[] ids = OPENED_BY.get(body);
		java.util.UUID id = ids == null ? null : ids[part.ordinal()];
		return id == null ? null : level.getEntity(id);
	}

	/**
	 * Cuts that never close by themselves and bleed as hard as a stump, though a bandage still stops them (Blindness's
	 * fresh-carved eye sockets, {@code BlindnessDevotion}). Each answers for a body and a part.
	 */
	private static final List<java.util.function.BiPredicate<LivingEntity, BodyPart>> HELD_OPEN = new java.util.ArrayList<>();

	/** Adds a test for cuts held open ({@link #HELD_OPEN}). Call at start-up. */
	public static void holdOpen(java.util.function.BiPredicate<LivingEntity, BodyPart> test) {
		HELD_OPEN.add(test);
	}

	private static boolean held(LivingEntity body, BodyPart part) {
		for (java.util.function.BiPredicate<LivingEntity, BodyPart> test : HELD_OPEN) {
			if (test.test(body, part)) {
				return true;
			}
		}
		return false;
	}

	/** Stops {@code part}'s bleeding; a stump only if {@code stumps}. True if it was bleeding and has stopped. */
	static boolean stop(LivingEntity entity, BodyPart part, boolean stumps) {
		int bit = Breaks.bit(part);
		int mask = bleeding(entity);
		if ((mask & bit) == 0 || !stumps && Breaks.missing(entity, part)) {
			return false;
		}
		set(entity, BLEEDING, mask & ~bit);
		setHeavy(entity, part, 0);
		long[] since = CUT_SINCE.get(entity);
		if (since != null) {
			since[part.ordinal()] = 0L;
		}
		float[] left = CUT_LEFT.get(entity);
		if (left != null) {
			left[part.ordinal()] = CUT_POINTS;
		}
		return true;
	}

	/** Stops every part's bleeding ({@code stumps} too, or not). True if any stopped. */
	static boolean stopAll(LivingEntity entity, boolean stumps) {
		boolean any = false;
		for (BodyPart part : BodyPart.values()) {
			any |= stop(entity, part, stumps);
		}
		return any;
	}

	/**
	 * Andy (2026-11-19, woken in a village bed with both legs gone: "these good people took me in and im bleeding all over
	 * they bed ... i should have been bandaged no?"): every bleeding stump on {@code entity} bound tight by someone tending
	 * them, linen or (a rough job) {@code rag}. The bleeding stops and the binding shows on the stump's end
	 * ({@link #WRAPPED}; the client's {@code WoundMarksLayer}) for {@link #STUMP_BINDING_TICKS}, or until a limb is fitted
	 * over it. Only someone else does this: a player still closes their own stump with a hot blade. How many were bound.
	 */
	public static int bindStumps(LivingEntity entity, boolean rag) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return 0;
		}
		int stumps = stumps(entity);
		if (stumps == 0) {
			return 0;
		}
		long until = level.getGameTime() + STUMP_BINDING_TICKS;
		long[] bound = BOUND.computeIfAbsent(entity, e -> new long[PARTS]);
		int wrap = wrapped(entity);
		int n = 0;
		for (BodyPart part : BodyPart.values()) {
			int bit = Breaks.bit(part);
			if ((stumps & bit) == 0 || !stop(entity, part, true)) {
				continue;
			}
			bound[part.ordinal()] = until;
			wrap = wrap & ~(bit << RAG_SHIFT) | bit | (rag ? bit << RAG_SHIFT : 0);
			n++;
		}
		set(entity, WRAPPED, wrap);
		TRACKED.add(entity);
		return n;
	}

	/** Whether {@code part}, a stump, is still bound ({@link #bindStumps}) and has no limb fitted over it. */
	private static boolean bound(LivingEntity entity, BodyPart part, long now) {
		long[] bound = BOUND.get(entity);
		return bound != null && bound[part.ordinal()] > now && (com.jaymospowers.core.Prosthetics.fitted(entity) & Breaks.limb(part)) == 0;
	}

	/**
	 * (0.14.4) A dressing on {@code part}: {@code heal} health points over {@code ticks}, the part dressed ({@link #BANDAGED})
	 * till then; {@code dirty} (a rag): it may fester while it's on.
	 */
	static void dress(LivingEntity entity, BodyPart part, float heal, int ticks, boolean dirty) {
		dress(entity, part, heal, ticks, dirty, dirty);
	}

	/** (0.19.24) As above; {@code rag}: it looks like a rag whether or not it is dirty (a clean rag, boiled or washed, never festers). */
	static void dress(LivingEntity entity, BodyPart part, float heal, int ticks, boolean dirty, boolean rag) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return;
		}
		int i = part.ordinal();
		float[][] dressing = DRESSING.computeIfAbsent(entity, e -> new float[2][PARTS]);
		dressing[0][i] = heal;
		dressing[1][i] = heal * DRESS_STEP / Math.max(DRESS_STEP, ticks);
		set(entity, BANDAGED, bandaged(entity) | Breaks.bit(part));
		// (0.15.90) and it shows: linen, or a rag
		int bit = Breaks.bit(part);
		set(entity, WRAPPED, wrapped(entity) & ~(bit << RAG_SHIFT) | bit | (rag ? bit << RAG_SHIFT : 0));
		long now = level.getGameTime();
		if (dirty && !clean(entity, i, now)) {
			set(entity, DIRTY, dirty(entity) | Breaks.bit(part));
		} else if (!dirty) {
			// (clean linen: what was dirty in the cut is bound out of it)
			set(entity, DIRTY, dirty(entity) & ~Breaks.bit(part));
		}
		TRACKED.add(entity);
	}

	/** Whether {@code part} has a dressing still healing it. */
	static boolean dressed(LivingEntity entity, BodyPart part) {
		float[][] dressing = DRESSING.get(entity);
		return dressing != null && dressing[0][part.ordinal()] > 0.0F && (bandaged(entity) & Breaks.bit(part)) != 0;
	}

	/**
	 * (0.14.4) Spirits or honey poured on {@code part}: festering cured, the dirt washed out, and clean for
	 * {@link #CLEAN_TICKS}. True if there was festering or dirt to clean.
	 */
	static boolean clean(LivingEntity entity, BodyPart part) {
		return clean(entity, part, CLEAN_TICKS);
	}

	/** (0.19.24) As {@link #clean(LivingEntity, BodyPart)}, clean for {@code ward} ticks (garlic's ten minutes). */
	static boolean clean(LivingEntity entity, BodyPart part, int ward) {
		if (!(entity.level() instanceof ServerLevel level)) {
			return false;
		}
		int bit = Breaks.bit(part);
		boolean any = ((festering(entity) | dirty(entity)) & bit) != 0;
		unfester(entity, part);
		set(entity, DIRTY, dirty(entity) & ~bit);
		long[] until = CLEANED.computeIfAbsent(entity, e -> new long[PARTS]);
		until[part.ordinal()] = Math.max(until[part.ordinal()], level.getGameTime() + ward);
		return any;
	}

	/** (0.20.26) {@code part} festers now (a zombie's bite on one left for dead, Mortality). */
	static void festerNow(LivingEntity entity, BodyPart part) {
		fester(entity, part, entity.level().getGameTime());
	}

	private static void fester(LivingEntity entity, BodyPart part, long now) {
		int bit = Breaks.bit(part);
		set(entity, FESTERING, festering(entity) | bit);
		set(entity, DIRTY, dirty(entity) & ~bit);
		List<Long> since = new ArrayList<>(entity.getAttachedOrElse(FESTER_SINCE, List.of()));
		while (since.size() < PARTS) {
			since.add(0L);
		}
		since.set(part.ordinal(), now);
		entity.setAttached(FESTER_SINCE, List.copyOf(since));
		if (entity instanceof Player player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.festering", part.displayName()).withStyle(ChatFormatting.DARK_GREEN));
		}
	}

	private static void unfester(LivingEntity entity, BodyPart part) {
		int mask = festering(entity) & ~Breaks.bit(part);
		set(entity, FESTERING, mask);
		if (mask == 0) {
			entity.removeAttached(FESTER_SINCE);
		} else {
			List<Long> since = entity.getAttached(FESTER_SINCE);
			if (since != null && since.size() > part.ordinal() && since.get(part.ordinal()) != 0L) {
				List<Long> left = new ArrayList<>(since);
				left.set(part.ordinal(), 0L);
				entity.setAttached(FESTER_SINCE, List.copyOf(left));
			}
		}
	}

	/** (0.14.4) Parts grown back (Dismember's regrowth, as {@code mask} bits): no stump, nothing festering there. */
	static void regrown(LivingEntity entity, int mask) {
		set(entity, BLEEDING, bleeding(entity) & ~mask);
		set(entity, SCABBED, scabbed(entity) & ~mask);
		set(entity, WRAPPED, wrapped(entity) & ~(mask | mask << RAG_SHIFT));
		for (BodyPart part : BodyPart.values()) {
			if ((mask & Breaks.bit(part)) != 0) {
				setHeavy(entity, part, 0);
			}
			if ((mask & Breaks.bit(part)) != 0 && (festering(entity) & Breaks.bit(part)) != 0) {
				unfester(entity, part);
			}
		}
	}

	/** Every cut, fever, dressing and dirt gone (full healing, a debug command). */
	static void clearAll(LivingEntity entity) {
		entity.removeAttached(BLEEDING);
		entity.removeAttached(SCABBED);
		entity.removeAttached(HEAVY);
		entity.removeAttached(FESTERING);
		entity.removeAttached(FESTER_SINCE);
		entity.removeAttached(DIRTY);
		entity.removeAttached(BANDAGED);
		entity.removeAttached(WRAPPED);
		CUT_SINCE.remove(entity);
		CUT_LEFT.remove(entity);
		DRESSING.remove(entity);
	}

	/** (0.14.4) Kingdoms' villagers bandaged this body ({@link #BANDAGED_TAG}): its bleeding stops (stumps bound tight too) and the worst part gets a bandage's heal. */
	static void tended(LivingEntity entity) {
		if (!entity.entityTags().contains(BANDAGED_TAG)) {
			return;
		}
		entity.removeTag(BANDAGED_TAG);
		// (stumps bound tight, and it shows: Andy, 2026-11-19)
		bindStumps(entity, false);
		stopAll(entity, true);
		BodyPlan plan = BodyPlan.of(entity);
		if (plan == null) {
			return;
		}
		BodyPart worst = plan.part(0);
		float lowest = Float.MAX_VALUE;
		for (int i = 0; i < plan.size(); i++) {
			BodyPart part = plan.part(i);
			float fraction = Wounds.fraction(entity, part);
			if (!Breaks.missing(entity, part) && fraction < lowest) {
				lowest = fraction;
				worst = part;
			}
		}
		dress(entity, worst, Treatment.BANDAGE_HEAL, Treatment.BANDAGE_TICKS, false);
	}

	// ---- every tick -------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		if (TRACKED.isEmpty()) {
			return;
		}
		int t = server.getTickCount();
		boolean bleedTick = t % BLEED_TICKS == 0, dressTick = t % DRESS_STEP == 0, feverTick = t % FEVER_TICKS == 0;
		if (!bleedTick && !dressTick && !feverTick) {
			return;
		}
		for (LivingEntity body : new ArrayList<>(TRACKED)) {
			if (body.isRemoved() || !(body.level() instanceof ServerLevel level)) {
				TRACKED.remove(body);
				continue;
			}
			if (!body.isAlive()) {
				continue;
			}
			if (dressTick) {
				tended(body);
				dress(body);
				unwrap(body);
			}
			if (bleedTick && body.isAlive()) {
				bleed(level, body);
			}
			if (feverTick && body.isAlive()) {
				fever(level, body);
			}
			if ((bleeding(body) | festering(body) | bandaged(body) | dirty(body) | wrapped(body) | scabbed(body)) == 0) {
				TRACKED.remove(body);
				CUT_SINCE.remove(body);
				CUT_LEFT.remove(body);
				DRESSING.remove(body);
			}
		}
	}

	private static void dress(LivingEntity body) {
		int mask = bandaged(body);
		if (mask == 0) {
			return;
		}
		float[][] dressing = DRESSING.get(body);
		for (BodyPart part : BodyPart.values()) {
			int bit = Breaks.bit(part);
			if ((mask & bit) == 0) {
				continue;
			}
			int i = part.ordinal();
			if (dressing == null || dressing[0][i] <= 0.0F) {
				// (done, or lost to a reload)
				mask &= ~bit;
				continue;
			}
			float step = Math.min(dressing[0][i], dressing[1][i]);
			dressing[0][i] -= step;
			Wounds.healPart(body, part, step);
			if (dressing[0][i] <= 0.0F) {
				mask &= ~bit;
			}
		}
		set(body, BANDAGED, mask);
	}

	/**
	 * (0.15.90) A dressing comes off once its part is whole and clean (no cut, no festering), or the part is gone (unless
	 * it's a stump still bound, {@link #bindStumps}).
	 */
	private static void unwrap(LivingEntity body) {
		int scabs = scabbed(body);
		if (scabs != 0) {
			for (BodyPart part : BodyPart.values()) {
				int bit = Breaks.bit(part);
				if ((scabs & bit) != 0 && (Breaks.missing(body, part) || Wounds.fraction(body, part) >= 0.999F)) {
					// (healed over: the scab's gone)
					scabs &= ~bit;
				}
			}
			set(body, SCABBED, scabs);
		}
		int mask = wrapped(body);
		if (mask == 0) {
			return;
		}
		int open = bleeding(body) | festering(body) | bandaged(body);
		long now = body.level().getGameTime();
		for (BodyPart part : BodyPart.values()) {
			int bit = Breaks.bit(part);
			boolean gone = Breaks.missing(body, part);
			if ((mask & bit) != 0 && (gone ? !bound(body, part, now) : (open & bit) == 0 && Wounds.fraction(body, part) >= 0.999F)) {
				mask &= ~(bit | bit << RAG_SHIFT);
			}
		}
		set(body, WRAPPED, mask);
	}

	private static void bleed(ServerLevel level, LivingEntity body) {
		long now = level.getGameTime();
		int mask = bleeding(body);
		int bandaged = bandaged(body);
		// a dirty cut, while it's open or dressed, may fester
		int dirty = dirty(body) & (mask | bandaged);
		if (dirty != dirty(body)) {
			set(body, DIRTY, dirty);
		}
		for (BodyPart part : BodyPart.values()) {
			int bit = Breaks.bit(part);
			float chance = (bandaged & bit) != 0 && (wrapped(body) & bit << RAG_SHIFT) != 0 ? RAG_FESTER_CHANCE : FESTER_CHANCE;
			if ((dirty & bit) != 0 && (festering(body) & bit) == 0 && !clean(body, part.ordinal(), now)
				&& body.getRandom().nextFloat() < chance) {
				fester(body, part, now);
			}
		}
		if (mask == 0) {
			return;
		}
		// (the downed bleed out by Downed's own clock: their cuts drip nothing and take no health, but still run down)
		boolean downed = Downed.isDowned(body);
		long[] since = CUT_SINCE.computeIfAbsent(body, e -> new long[PARTS]);
		float[] left = CUT_LEFT.computeIfAbsent(body, e -> full());
		BodyPlan plan = BodyPlan.of(body);
		// (Jaymo's Kingdoms: a Brute's Scar Tissue closes sooner)
		double closes;
		try {
			closes = closing.applyAsDouble(body);
		} catch (RuntimeException e) {
			closes = 1.0;
		}
		closes = Math.max(0.05, closes);
		float share = WoundHold.share(body);
		int scabbing = 0;
		for (BodyPart part : BodyPart.values()) {
			int bit = Breaks.bit(part);
			if ((mask & bit) == 0) {
				continue;
			}
			if (plan == null || plan.index(part) < 0) {
				mask &= ~bit;
				continue;
			}
			boolean stump = Breaks.missing(body, part) || held(body, part);
			int i = part.ordinal();
			if (stump) {
				if (since[i] == 0L) {
					since[i] = now;
				}
				if (!held(body, part) && now - since[i] >= STUMP_CRUST_TICKS * closes) {
					// a stump crusts over by itself, much later
					mask &= ~bit;
					since[i] = 0L;
					continue;
				}
			} else if (heavy(body, part) == 0) {
				// a plain cut runs down by what it bleeds (held shut, slower), and scabs once it has bled CUT_POINTS
				left[i] -= (float) (BLEED_DAMAGE * share / closes);
				if (left[i] <= 0.0F) {
					scabbing |= bit;
				}
			}
			if (!downed && (!WoundHold.holding(body) || level.getRandom().nextFloat() < WoundHold.HOLD_SHARE)) {
				// (Dege: held shut, a cut drips half as often, {@link WoundHold})
				drip(level, body, part, stump || heavy(body, part) > 0);
			}
		}
		set(body, BLEEDING, mask);
		boolean harmless = downed || body instanceof Player player && (player.isCreative() || player.isSpectator());
		float harmed;
		try {
			// (and, on a player, as the survival setting says: Kitchen's SurvivalPreset)
			harmed = (float) harm.applyAsDouble(body) * (body instanceof Player ? com.jaymospowers.power.web.KitchenCompat.survivalScale() : 1.0F);
		} catch (RuntimeException e) {
			harmed = 1.0F;
		}
		for (BodyPart part : BodyPart.values()) {
			if (harmless || (mask & Breaks.bit(part)) == 0 || !body.isAlive() || Downed.isDowned(body)) {
				continue;
			}
			int layers = heavy(body, part);
			float loss = Breaks.missing(body, part) || held(body, part) ? STUMP_BLEED
				: layers > 0 ? HEAVY_BLEED + HEAVY_BLEED_PER_LAYER * layers : BLEED_DAMAGE;
			Wounds.hurtPart(body, part, loss * harmed * share, opener(level, body, part), BLEEDING_DAMAGE);
		}
		if (scabbing != 0 && body.isAlive()) {
			// its last drop bled: the cut scabs over
			for (BodyPart part : BodyPart.values()) {
				if ((scabbing & Breaks.bit(part)) != 0 && (bleeding(body) & Breaks.bit(part)) != 0) {
					scab(body, part);
				}
			}
		}
	}

	/** The plain cut on {@code part} has bled all it will: it closes and scabs over ({@link #SCABBED}). */
	private static void scab(LivingEntity body, BodyPart part) {
		stop(body, part, false);
		set(body, SCABBED, scabbed(body) | Breaks.bit(part));
		TRACKED.add(body);
		if (body instanceof Player player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.scabbed", part.displayName()).withStyle(ChatFormatting.GRAY));
		}
	}

	/**
	 * How long (ticks) until every bleeding cut on {@code body} has closed by itself: the longest plain cut's
	 * {@link #CUT_LEFT} at its bleeding pace, and a stump's crust. -1 if any never closes by itself (a heavy bleed, a cut
	 * held open); 0 if nothing bleeds. For the bleeding sign's countdown ({@link WoundSigns}).
	 */
	static int ticksToClose(LivingEntity body) {
		int mask = bleeding(body);
		if (mask == 0 || !(body.level() instanceof ServerLevel level)) {
			return 0;
		}
		double closes;
		try {
			closes = Math.max(0.05, closing.applyAsDouble(body));
		} catch (RuntimeException e) {
			closes = 1.0;
		}
		float[] left = CUT_LEFT.get(body);
		long[] since = CUT_SINCE.get(body);
		long now = level.getGameTime();
		float perTick = (float) (BLEED_DAMAGE * WoundHold.share(body) / closes) / BLEED_TICKS;
		int most = 0;
		for (BodyPart part : BodyPart.values()) {
			if ((mask & Breaks.bit(part)) == 0) {
				continue;
			}
			int i = part.ordinal();
			if (held(body, part) || !Breaks.missing(body, part) && heavy(body, part) > 0) {
				return -1;
			}
			int ticks;
			if (Breaks.missing(body, part)) {
				long from = since == null || since[i] == 0L ? now : since[i];
				ticks = (int) Math.max(0L, (long) (STUMP_CRUST_TICKS * closes) - (now - from));
			} else {
				float points = left == null ? CUT_POINTS : left[i];
				ticks = (int) Math.ceil(Math.max(0.0F, points) / perTick);
			}
			most = Math.max(most, ticks);
		}
		return most;
	}

	/** Blood running from {@code part}: (0.15.93) drops that pool on the ground under it ({@link BladeBlood#drip}). */
	private static void drip(ServerLevel level, LivingEntity body, BodyPart part, boolean stump) {
		double y = switch (part) {
			case HEAD -> 0.85;
			case BODY, LEFT_ARM, RIGHT_ARM, WINGS -> 0.6;
			case LEFT_FOOT, RIGHT_FOOT -> 0.08;
			default -> 0.3;
		};
		BladeBlood.drip(level, body, y, stump);
	}

	private static void fever(ServerLevel level, LivingEntity body) {
		int mask = festering(body);
		if (mask == 0) {
			return;
		}
		long now = level.getGameTime();
		// (0.19.24) bone broth cools it for a while: no weakness, no harm
		if (!Herbal.feverCooled(body)) {
			body.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, FEVER_TICKS + 40, 0, false, false, true));
			if (!(body instanceof Player player && (player.isCreative() || player.isSpectator())) && !Downed.isDowned(body)) {
				Wounds.hurtPart(body, BodyPart.BODY, FEVER_DAMAGE, null);
			}
		}
		if (!body.isAlive()) {
			return;
		}
		List<Long> since = body.getAttachedOrElse(FESTER_SINCE, List.of());
		for (BodyPart part : BodyPart.values()) {
			int i = part.ordinal();
			if ((mask & Breaks.bit(part)) == 0 || part.vital()) {
				continue;
			}
			long from = i < since.size() ? since.get(i) : 0L;
			if (from == 0L) {
				// (lost to an old save: count from now)
				fester(body, part, now);
				continue;
			}
			if (now - from >= FESTER_LIMB_TICKS) {
				rot(body, part);
			}
		}
	}

	/** (0.14.4) A limb festered too long: it's lost to save the body (a person's comes off; any other creature's is broken for good). */
	private static void rot(LivingEntity body, BodyPart part) {
		unfester(body, part);
		int limb = Breaks.limb(part);
		if (limb != 0 && limb != Dismember.HEAD && BodyPlan.of(body) == BodyPlan.HUMANOID) {
			Dismember.sever(body, limb, null);
			// (taken off clean: the rot's gone with it, the stump seared)
			BodyPart lost = Breaks.part(limb);
			if (lost != null) {
				stop(body, lost, true);
				unfester(body, lost);
			}
		} else {
			Wounds.breakPart(body, part, null);
		}
		if (body instanceof Player player) {
			player.sendOverlayMessage(Component.translatable("message.jaymospowers.wounds.rotted", part.displayName()).withStyle(ChatFormatting.DARK_RED));
		}
	}
}
