package com.jaymoskitchen.corpse;

import com.jaymoskitchen.JaymosKitchen;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import com.jaymoskitchen.ragdoll.KeelOver;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import com.jaymoskitchen.ragdoll.RagdollShapes;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.networking.v1.EntityTrackingEvents;
import net.minecraft.core.Registry;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.storage.TagValueOutput;

/**
 * Corpses: mobs no longer vanish when they die, they leave a body that has to be dealt with (see
 * {@link CorpseKind}). Registers the corpse entity, the carried-corpse item, the butcher block, and the tags.
 */
public final class Corpses {
	/** Mobs whose death is their own code (they never reach the game's) but leave a body all the same. */
	public static final TagKey<EntityType<?>> OWN_DEATH = tag("own_death");
	/**
	 * Mobs whose death is their own and who get back up from it (Mutant Monsters' mutant zombie, on a spare life): they lie
	 * where they fell and rise again, so they leave a body only once one of them is blown apart or has lost its head or a
	 * half of itself ({@link #downForGood}): then it stays down there and then (Andy, 2026-12-03, of the mutant zombies:
	 * "Yes make your mutant changes").
	 */
	public static final TagKey<EntityType<?>> GETS_UP = tag("gets_up");
	/** Mobs that die the vanilla way: bosses, slimes (they split), and so on. */
	public static final TagKey<EntityType<?>> NO_CORPSE = tag("no_corpse");
	public static final TagKey<EntityType<?>> ZOMBIE_CORPSES = tag("zombie_corpses");
	public static final TagKey<EntityType<?>> SKELETON_CORPSES = tag("skeleton_corpses");
	/**
	 * Other long-dead things built like a person (another mod's draugr, its undead raiders) whose bodies come apart as a
	 * zombie's does, without being a zombie's body in any other way (they don't get back up or burn in the sun). Not the
	 * newly turned: a villager who became a zombie yesterday is still whole.
	 */
	public static final TagKey<EntityType<?>> COMES_APART = tag("comes_apart");
	/** Animals too big for one butcher block: they need a 2x2 table, and are heavier to carry. */
	public static final TagKey<EntityType<?>> BIG_CARCASSES = tag("big_carcasses");
	/** Bodies so big that eaters go for the belly, not the limbs (Jaymo's Powers' big dinosaurs): {@code CorpseEntity.gutsFirst}. */
	public static final TagKey<EntityType<?>> GUTS_FIRST = tag("guts_first");
	/** Giants and sea beasts: their big bones are left when they are cut up (see {@code CorpseEntity.GIANT_BONES}). */
	public static final TagKey<EntityType<?>> GIANT_CARCASSES = tag("giant_carcasses");
	/**
	 * Bodies too heavy to lift by hand (iron golems): no carrying, no pocketing, no butchering. A power can still
	 * take one ({@link CorpseEntity#takeBy}: Jaymo's Powers lets only Gravity do it).
	 */
	public static final TagKey<EntityType<?>> HEAVY_CORPSES = tag("heavy_corpses");
	/**
	 * (0.5.42) Machines and golems (copper golems, clockwork golems, androids, mechs, sentries...): built, not born. They
	 * deconstruct the way an iron golem does: searched once, everything falls out and the rest comes apart and is gone.
	 * They never rot, burn, bleed or get butchered, and scavengers leave them be. Every heavy corpse counts as one too;
	 * a machine that isn't heavy can still be lifted and carried.
	 */
	public static final TagKey<EntityType<?>> MACHINE_CORPSES = tag("machine_corpses");
	/** (0.5.24) What butchers an animal's corpse: any axe, and Jaymo's Powers' primitive and bone knives. */
	public static final TagKey<Item> BUTCHERING_TOOLS = TagKey.create(Registries.ITEM, JaymosKitchen.id("butchering_tools"));
	/**
	 * (0.5.77) Andy: "i need a way to cook and eat this crab with just a fire and a rock, the most primitive barebones
	 * survival with small mobs should be possible". A loose rock (Jaymo's Powers' ground rocks) cracks open any small
	 * animal's body, one you could carry in one hand (a crab, a chicken, a rabbit, a frog...): a rough job, never on a
	 * butcher block's terms. See {@code CorpseEntity#crack}.
	 */
	public static final TagKey<Item> CRACKING_ROCKS = TagKey.create(Registries.ITEM, JaymosKitchen.id("cracking_rocks"));
	/**
	 * Fish, vanilla and modded (Alex's Mobs' flying fish, catfish...), on top of anything built on vanilla's fish class:
	 * looted in one click and gone (see {@link CorpseKind#FISH}).
	 */
	public static final TagKey<EntityType<?>> FISH_CORPSES = tag("fish_corpses");
	/**
	 * (0.5.66) Small critters, looted in one click and gone like a fish (crickets, mice, snails, butterflies...). Any
	 * creature whose kind is under {@link #SMALL_CRITTER_SIZE} both ways counts without being listed (see
	 * {@link #isSmallCritter}).
	 */
	public static final TagKey<EntityType<?>> SMALL_CORPSES = tag("small_corpses");
	/**
	 * (0.5.66) A kind narrower and shorter than this (in blocks) is a small critter. Just under a rabbit (0.4 by 0.5), so
	 * rabbits, chickens and frogs still leave a body to butcher.
	 */
	public static final float SMALL_CRITTER_SIZE = 0.5F;
	/**
	 * Birds, whatever their size: never a small critter nor picked up as an item (Andy: "birds are not small enough"), and
	 * drawn lying on their side when dead. A small one is carried by the neck, like a chicken.
	 */
	public static final TagKey<EntityType<?>> BIRDS = tag("birds");
	/**
	 * Monsters whose bodies are carcasses, butchered for their meat like an animal's ({@link CorpseKind#ANIMAL}): Jaymo's
	 * Kingdoms' gritshell and old turtle (Andy's pick, 2026-12-17).
	 */
	public static final TagKey<EntityType<?>> BUTCHERED = tag("butchered");
	/** (0.5.5) Villagers, whose bodies zombies go for first and whose graves (MCA's) a zombie's meal empties ({@link Scavengers}). */
	public static final TagKey<EntityType<?>> VILLAGERS = tag("villagers");

	/** A corpse's look is the mob's saved data as text; anything longer than this is cut down to the basics. */
	public static final int MAX_LOOK_LENGTH = 30000;
	/** Saved data that's large and has nothing to do with how the mob looks. */
	private static final Set<String> HEAVY_KEYS = Set.of("Brain", "brain", "Offers", "offers", "Gossips", "gossips",
		"attributes", "Attributes", "active_effects", "ActiveEffects", "Passengers", "Leash", "leash");

	public static EntityType<CorpseEntity> CORPSE;
	/** The loot screen a tap on a body opens ({@link CorpseLootMenu}); the client's menu is told the body's network id. */
	public static net.fabricmc.fabric.api.menu.v1.ExtendedMenuType<CorpseLootMenu, Integer> LOOT_MENU;
	public static DataComponentType<CorpseData> CORPSE_DATA;
	public static Item CORPSE_ITEM;
	/** The oak butcher block (the original one); every wood has its own, all in {@link #BUTCHER_BLOCKS}. */
	public static Block BUTCHER_BLOCK;
	/** Ash left when a burnt-out corpse is disturbed (see {@link CorpseEntity#leaveAshPile}). */
	public static Block ASH_PILE;
	/** Woods with a butcher block, in creative-tab order. Oak's is plain "butcher_block". */
	public static final List<String> WOODS = List.of("oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove",
		"cherry", "pale_oak", "crimson", "warped");
	public static final TagKey<Block> BUTCHER_BLOCKS = TagKey.create(Registries.BLOCK, JaymosKitchen.id("butcher_blocks"));

	private Corpses() {
	}

	private static TagKey<EntityType<?>> tag(String name) {
		return TagKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id(name));
	}

	/**
	 * Where Jaymo's Powers' context hints ask what a tap does to a body ({@link CorpseEntity#tapDoes}): a
	 * {@code ToIntFunction<Entity>} in Fabric Loader's object share (Powers compiles against an older Kitchen jar).
	 */
	public static final String SHARE_TAP = "jaymoskitchen:corpse_tap";
	/**
	 * Where Powers' context hints ask whether a body is small enough to be picked up like an item
	 * ({@link CorpseEntity#handSized}): a {@code Predicate<Entity>}, shared the same way.
	 */
	public static final String SHARE_HAND_SIZED = "jaymoskitchen:corpse_hand_sized";

	public static void register() {
		CorpseSearch.register();
		CharredBones.register();
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(SHARE_TAP,
			(java.util.function.ToIntFunction<net.minecraft.world.entity.Entity>) e -> e instanceof CorpseEntity corpse ? corpse.tapDoes() : CorpseEntity.TAP_LOOT);
		net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().put(SHARE_HAND_SIZED,
			(java.util.function.Predicate<net.minecraft.world.entity.Entity>) e -> e instanceof CorpseEntity corpse && corpse.handSized());
		ResourceKey<EntityType<?>> corpseKey = ResourceKey.create(Registries.ENTITY_TYPE, JaymosKitchen.id("corpse"));
		CORPSE = Registry.register(BuiltInRegistries.ENTITY_TYPE, corpseKey,
			EntityType.Builder.<CorpseEntity>of(CorpseEntity::new, MobCategory.MISC)
				.sized(1.0F, 0.4F)
				.clientTrackingRange(8)
				.updateInterval(1)
				.noSummon()
				.build(corpseKey));
		LOOT_MENU = Registry.register(BuiltInRegistries.MENU, JaymosKitchen.id("corpse_loot"),
			new net.fabricmc.fabric.api.menu.v1.ExtendedMenuType<>(CorpseLootMenu::new, net.minecraft.network.codec.ByteBufCodecs.VAR_INT));
		// (0.5.1) someone coming into range sees a resting body's points at once, not at its next resend
		EntityTrackingEvents.START_TRACKING.register((tracked, player) -> {
			if (tracked instanceof CorpseEntity corpse) {
				corpse.sendRagdollTo(player);
			}
		});

		CORPSE_DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, JaymosKitchen.id("corpse"),
			DataComponentType.<CorpseData>builder()
				.persistent(CorpseData.CODEC)
				.networkSynchronized(CorpseData.STREAM_CODEC)
				.build());

		ResourceKey<Item> corpseItemKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("corpse"));
		CORPSE_ITEM = Registry.register(BuiltInRegistries.ITEM, corpseItemKey,
			new CorpseItem(new Item.Properties().stacksTo(1).setId(corpseItemKey)));

		List<Item> butcherBlocks = new ArrayList<>();
		for (String wood : WOODS) {
			String id = wood.equals("oak") ? "butcher_block" : wood + "_butcher_block";
			boolean nether = wood.equals("crimson") || wood.equals("warped");
			ResourceKey<Block> blockKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id(id));
			BlockBehaviour.Properties properties = BlockBehaviour.Properties.of()
				.mapColor(MapColor.WOOD)
				.instrument(NoteBlockInstrument.BASS)
				.strength(2.5F)
				.sound(nether ? SoundType.STEM : SoundType.WOOD)
				.setId(blockKey);
			Block block = Registry.register(BuiltInRegistries.BLOCK, blockKey, new Block(nether ? properties : properties.ignitedByLava()));
			if (wood.equals("oak")) {
				BUTCHER_BLOCK = block;
			}
			ResourceKey<Item> blockItemKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id(id));
			butcherBlocks.add(Registry.register(BuiltInRegistries.ITEM, blockItemKey,
				new BlockItem(block, new Item.Properties().useBlockDescriptionPrefix().setId(blockItemKey))));
		}

		// burnt corpses leave an ash pile where they lay
		ResourceKey<Block> ashKey = ResourceKey.create(Registries.BLOCK, JaymosKitchen.id("ash_pile"));
		ASH_PILE = Registry.register(BuiltInRegistries.BLOCK, ashKey,
			new AshPileBlock(BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(0.5F)
				.sound(SoundType.SAND).randomTicks().setId(ashKey)));
		ResourceKey<Item> ashItemKey = ResourceKey.create(Registries.ITEM, JaymosKitchen.id("ash_pile"));
		Registry.register(BuiltInRegistries.ITEM, ashItemKey,
			new BlockItem(ASH_PILE, new Item.Properties().setId(ashItemKey).useBlockDescriptionPrefix()));

		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS).register(output -> {
			ItemStack after = new ItemStack(Items.CRAFTING_TABLE);
			// (stacks are made here, not at registration: items can't be stacked before components are bound)
			for (Item item : butcherBlocks) {
				ItemStack stack = new ItemStack(item);
				output.insertAfter(after, stack);
				after = stack;
			}
		});
	}

	/** Any wood's butcher block. */
	public static boolean isButcherBlock(BlockState state) {
		return state.is(BUTCHER_BLOCKS);
	}

	/**
	 * An entity carrying this (scoreboard) tag leaves no corpse, player or mob: how other mods mark bodies that should
	 * vanish (Jaymo's Powers' Darktide shades and risen shadows).
	 */
	public static final String NO_CORPSE_TAG = "jaymoskitchen.no_corpse";
	/**
	 * (Andy, 2026-12-09: "dead players and npcs should still reanimate after dying, but only if they were infected already
	 * ... they should also rot at 3x slower rate than any other npcs") A body carrying this (scoreboard) tag died infected:
	 * other mods mark it (Jaymo's Kingdoms: the Hollow's blight, or a zombie Hollow) and get it up themselves. It rots
	 * {@code CorpseEntity.SLOW_ROT}x slower.
	 */
	public static final String INFECTED_TAG = "jaymoskitchen.infected";
	/**
	 * (0.5.61) Places other mods say no body is left in (Powers' Other World, where the Judge stands: Andy, "player corpses
	 * dont spawn in the otherworld"). Whoever dies there, player or mob, leaves no corpse (a player's hotbar drops with the
	 * rest), and a body already lying there never gets up.
	 */
	private static final java.util.List<java.util.function.Predicate<net.minecraft.world.entity.Entity>> NO_BODIES =
		new java.util.concurrent.CopyOnWriteArrayList<>();

	/** For other mods (by reflection): where {@code entity} is, no corpse is left and none rises. */
	public static void addNoCorpseZone(java.util.function.Predicate<net.minecraft.world.entity.Entity> zone) {
		NO_BODIES.add(zone);
	}

	/** Whether {@code entity} stands where no body is left ({@link #addNoCorpseZone}). */
	public static boolean inNoCorpseZone(net.minecraft.world.entity.Entity entity) {
		for (java.util.function.Predicate<net.minecraft.world.entity.Entity> zone : NO_BODIES) {
			if (zone.test(entity)) {
				return true;
			}
		}
		return false;
	}

	/** (0.4.37) Prefix of the tags marking parts a body has lost ({@code head}, {@code right_arm}, ...; Jaymo's Powers sets them). */
	public static final String MISSING_TAG = "jaymoskitchen.missing.";
	/**
	 * Beside a {@link #MISSING_TAG}: a blade took that part off (Jaymo's Powers and the Kitchen's own severing set it), so
	 * the body's stump is drawn cut clean, not torn ({@code client.gore.torn}). The same names follow it.
	 */
	public static final String CLEAN_TAG = "jaymoskitchen.clean.";
	/** The parts ({@link #MISSING_TAG}) nothing gets up without: the head, or a half of the body (head to toe, or shoulder to hip). */
	private static final String[] FATAL_LOSSES = {"head", "right_side", "left_side", "right_diagonal", "left_diagonal"};

	/**
	 * Whether {@code body}, dying, can never get back up ({@link #GETS_UP}): it's being blown apart ({@link Gibs#blownApart}),
	 * or it has lost its head or a half of itself.
	 */
	public static boolean downForGood(LivingEntity body, float damage) {
		for (String part : FATAL_LOSSES) {
			if (body.entityTags().contains(MISSING_TAG + part)) {
				return true;
			}
		}
		return Gibs.blownApart(body, damage);
	}
	/**
	 * (0.5.23) Prefix of the tag Jaymo's Kingdoms puts on a body an Archer's killing shot nailed to a wall, followed by the
	 * way it faces out from the wall in whole degrees: its corpse hangs there ({@link CorpseEntity#pin}).
	 */
	public static final String PINNED_TAG = "jaymoskitchen.pinned.";

	/**
	 * Prefix of the tag another mod puts on a body that dies already lying on the ground (Jaymo's Powers: someone downed
	 * and finished where they lay), followed by {@code u} or {@code d} (face up or down), a dot, and the way its head
	 * points in whole degrees: its corpse starts lying just so ({@link #deathBody}) instead of standing and toppling.
	 */
	public static final String LYING_TAG = "jaymoskitchen.lying.";

	/**
	 * Prefix of the tag another mod puts on a body that dies sat against a wall (Jaymo's Powers: someone downed there),
	 * followed by the wall's face as a 2D direction index (the way out of the wall): its corpse stays sat against it
	 * ({@link CorpseEntity#sitAgainst}).
	 */
	public static final String PROPPED_TAG = "jaymoskitchen.propped.";

	/** (Used up) the wall {@code mob}'s {@link #PROPPED_TAG} says it sat against, or null. */
	static net.minecraft.core.@org.jspecify.annotations.Nullable Direction proppedFrom(LivingEntity mob) {
		for (String tag : java.util.List.copyOf(mob.entityTags())) {
			if (tag.startsWith(PROPPED_TAG)) {
				mob.removeTag(tag);
				try {
					return net.minecraft.core.Direction.from2DDataValue(Integer.parseInt(tag.substring(PROPPED_TAG.length())));
				} catch (NumberFormatException ignored) {
					return null;
				}
			}
		}
		return null;
	}

	/** The body {@code mob}'s {@link #LYING_TAG} asks for (the tag used up), or null if it carries none or it can't be read. */
	private static @org.jspecify.annotations.Nullable RagdollBody lyingFrom(LivingEntity mob, RagdollRig rig) {
		for (String tag : java.util.List.copyOf(mob.entityTags())) {
			if (tag.startsWith(LYING_TAG)) {
				mob.removeTag(tag);
				String rest = tag.substring(LYING_TAG.length());
				try {
					float yaw = Float.parseFloat(rest.substring(2));
					return RagdollBody.lying(rig, mob.getX(), mob.getY(), mob.getZ(), yaw, rest.charAt(0) == 'u', mob.getRandom().nextLong());
				} catch (RuntimeException ignored) {
					return null;
				}
			}
		}
		return null;
	}

	/** (0.5.23) Pins {@code corpse} as {@code body}'s {@link #PINNED_TAG} says, if it carries one (which is then used up). */
	static void pinFrom(LivingEntity body, CorpseEntity corpse) {
		for (String tag : java.util.List.copyOf(body.entityTags())) {
			if (tag.startsWith(PINNED_TAG)) {
				body.removeTag(tag);
				try {
					corpse.pin(Float.parseFloat(tag.substring(PINNED_TAG.length())));
				} catch (NumberFormatException ignored) {
				}
				return;
			}
		}
	}
	static final String[] PARTS = {"head", "right_arm", "left_arm", "right_leg", "left_leg"};

	/** The parts {@code entity} has lost, from its tags, as {@link CorpseEntity#missing()} bits. */
	public static int missingParts(LivingEntity entity) {
		int missing = 0;
		for (int i = 0; i < PARTS.length; i++) {
			if (entity.entityTags().contains(MISSING_TAG + PARTS[i])) {
				missing |= 1 << i;
			}
		}
		// split head to toe (Jaymo's Powers): the half of the head and trunk that's gone, drawn by Powers
		if (entity.entityTags().contains(MISSING_TAG + "right_side")) {
			missing |= CorpseEntity.PART_RIGHT_SIDE;
		}
		if (entity.entityTags().contains(MISSING_TAG + "left_side")) {
			missing |= CorpseEntity.PART_LEFT_SIDE;
		}
		// cut from shoulder to hip (Jaymo's Powers): the piece above the slant is gone, drawn by Powers
		if (entity.entityTags().contains(MISSING_TAG + "right_diagonal")) {
			missing |= CorpseEntity.PART_RIGHT_DIAGONAL;
		}
		if (entity.entityTags().contains(MISSING_TAG + "left_diagonal")) {
			missing |= CorpseEntity.PART_LEFT_DIAGONAL;
		}
		return missing;
	}

	/** (0.5.42) A robot or golem ({@link #MACHINE_CORPSES}, heavy corpses included). */
	public static boolean isMachine(@org.jspecify.annotations.Nullable EntityType<?> type) {
		return type != null && (type.builtInRegistryHolder().is(MACHINE_CORPSES) || type.builtInRegistryHolder().is(HEAVY_CORPSES));
	}

	/**
	 * (0.5.66) A small critter's body: {@link #SMALL_CORPSES}, or any wild kind (not a monster, a machine, a zombie or a
	 * skeleton) under {@link #SMALL_CRITTER_SIZE} both ways. It goes by the kind's size, so a baby or a shrunk mob of a
	 * bigger kind still leaves a body.
	 */
	public static boolean isSmallCritter(@org.jspecify.annotations.Nullable EntityType<?> type) {
		if (type == null) {
			return false;
		}
		var holder = type.builtInRegistryHolder();
		if (holder.is(BIRDS)) {
			return false;
		}
		if (holder.is(SMALL_CORPSES)) {
			return true;
		}
		if (type.getCategory() == MobCategory.MONSTER || type.getCategory() == MobCategory.MISC || isMachine(type)
			|| holder.is(ZOMBIE_CORPSES) || holder.is(SKELETON_CORPSES) || holder.is(BIG_CARCASSES)) {
			return false;
		}
		var size = type.getDimensions();
		return size.width() < SMALL_CRITTER_SIZE && size.height() < SMALL_CRITTER_SIZE;
	}

	/** A bird ({@link #BIRDS}). */
	public static boolean isBird(@org.jspecify.annotations.Nullable EntityType<?> type) {
		return type != null && type.builtInRegistryHolder().is(BIRDS);
	}

	/** Whether this entity leaves a corpse when it dies (players, listed mobs and tagged ones don't). */
	public static boolean leavesCorpse(LivingEntity entity) {
		return entity instanceof Mob && !(entity instanceof Player) && !entity.is(NO_CORPSE) && !entity.entityTags().contains(NO_CORPSE_TAG)
			&& entity.level() instanceof ServerLevel;
	}

	/**
	 * (0.5.65) For other mods (by reflection, only plain Java and Minecraft types): told (the one who died, its new body)
	 * just before the body is added to the world, so they can carry onto it what the living body had. Jaymo's Powers: the
	 * blood it was covered in (Andy: "the corpses should stay bloodied").
	 */
	public static final java.util.List<java.util.function.BiConsumer<LivingEntity, net.minecraft.world.entity.Entity>> ON_BODY =
		new java.util.concurrent.CopyOnWriteArrayList<>();

	/** Runs the {@link #ON_BODY} hooks; one failing never stops the body appearing. */
	static void tellBody(LivingEntity dead, CorpseEntity corpse) {
		for (java.util.function.BiConsumer<LivingEntity, net.minecraft.world.entity.Entity> hook : ON_BODY) {
			try {
				hook.accept(dead, corpse);
			} catch (RuntimeException e) {
				// another mod's hook
			}
		}
	}

	/** A bird at least this wide or tall (blocks) is a big one ({@link #birdMeat}): a crane, an eagle, an emu, not a parrot or a chicken. */
	static final float BIG_BIRD_WIDTH = 0.9F, BIG_BIRD_HEIGHT = 1.2F;

	/**
	 * Andy (2026-12-11, of a bird he shot out of the sky): "there should be a way to eat raw corpses. im not sure there was
	 * any way i could have eaten the bird". Most birds ({@link #BIRDS}: parrots, crows, pigeons, cranes, seagulls) drop only
	 * feathers, so their bodies held no meat to butcher or eat. Andy's pick (2026-12-11): a grown bird whose loot has no food
	 * in it gets raw chicken, one for a small bird and two for a big one ({@link #BIG_BIRD_WIDTH}). A chick has none, as a
	 * chick's own loot has none; a chicken keeps its own.
	 */
	static void birdMeat(LivingEntity mob, List<ItemStack> kept) {
		if (!isBird(mob.getType()) || mob.isBaby()) {
			return;
		}
		for (ItemStack stack : kept) {
			if (stack.has(net.minecraft.core.component.DataComponents.FOOD)) {
				return;
			}
		}
		boolean big = mob.getBbWidth() >= BIG_BIRD_WIDTH || mob.getBbHeight() >= BIG_BIRD_HEIGHT;
		kept.add(new ItemStack(Items.CHICKEN, big ? 2 : 1));
	}

	/** Replaces a mob that has finished dying with its corpse, holding the loot it would have dropped. */
	public static void spawnCorpse(LivingEntity mob, List<ItemStack> loot) {
		spawnCorpse(mob, loot, 0.0F);
	}

	/** As above, {@code lastHurt} the damage of the blow that killed it (how hard it was struck down). */
	public static void spawnCorpse(LivingEntity mob, List<ItemStack> loot, float lastHurt) {
		if (!(mob.level() instanceof ServerLevel level)) {
			return;
		}
		CorpseEntity corpse = new CorpseEntity(CORPSE, level);
		corpse.snapTo(mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot, 0.0F);
		CorpseKind kind = CorpseKind.of(mob);
		List<ItemStack> kept = new ArrayList<>();
		for (ItemStack stack : loot) {
			// a skeleton's bones come out by hand, one at a time, instead
			if (!stack.isEmpty() && !(kind == CorpseKind.SKELETON && stack.is(Items.BONE))) {
				kept.add(stack);
			}
		}
		// an enderman fades out where it died: what it carried drops loose, there's no body to search
		boolean fades = mob.getType().builtInRegistryHolder().is(Passing.FADES_OUT);
		if (fades) {
			for (ItemStack stack : kept) {
				level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, mob.getX(), mob.getY() + 0.3, mob.getZ(), stack));
			}
			kept = new ArrayList<>();
		}
		// one that dies in powder snow, or frozen through, is an ice statue
		boolean frozen = !fades && !mob.isOnFire() && !isMachine(mob.getType()) && (mob.isFullyFrozen() || mob.isInPowderSnow
			|| mob.wasInPowderSnow);
		// a blaze's or a breeze's rods fall free and roll out round it: the ones it would have dropped among them
		boolean rodsFall = !fades && !frozen && RodFall.falls(mob.getType());
		if (rodsFall) {
			RodFall.fall(level, mob, kept);
		}
		boolean butchery = com.jaymoskitchen.butchery.Butchery.on();
		if (!fades && butchery) {
			birdMeat(mob, kept);
		}
		// (Vanilla+, no butchering: the body keeps just what the mob dropped, however it died)
		String death = kind == CorpseKind.ANIMAL && butchery ? CleanKill.of(mob) : CleanKill.CLEAN;
		// how it died costs it hide or meat (a wolf's kill, a burnt one, one beaten to death)
		List<ItemStack> spoiled = CleanKill.spoil(death, kept);
		corpse.setUp(look(mob), kind, kept, level.getRandom().nextInt(3) + 1);
		corpse.setDeath(death, spoiled);
		corpse.setWear(Wear.withFlag(Wear.withFlag(Wear.withFlag(0, Wear.FADING_BIT, fades), Wear.FROZEN_BIT, frozen), Wear.RODS_GONE_BIT, rodsFall));
		corpse.setMissing(missingParts(mob));
		// (0.5.23) the arrows it died with stay in it
		corpse.setArrows(com.jaymoskitchen.archery.StuckArrows.of(mob));
		corpse.setArrowItems(com.jaymoskitchen.archery.StuckArrows.items(mob));
		LivingEntity killer = mob.getKillCredit();
		// a pet's kill is its owner's
		corpse.setKiller(killer, killer instanceof Player
			|| killer instanceof net.minecraft.world.entity.TamableAnimal tame && tame.isTame());
		if (mob.isOnFire() && corpse.burns()) {
			// died burning (a zombie in the sun): keeps burning on the ground
			corpse.setRemainingFireTicks(mob.getRemainingFireTicks());
		}
		corpse.markJustDied();
		corpse.setOrigin(mob);
		// on its feet, it sways and keels over first, then goes limp; anything else falls as it dies
		// (one a blast killed is thrown, not left to sway on its feet: BlastThrows)
		KeelOver keel = com.jaymoskitchen.ragdoll.BlastThrows.killedByBlast(mob) ? null : keelFor(mob);
		if (keel != null) {
			net.minecraft.world.entity.EntityDimensions size = mob.getDimensions(Pose.STANDING);
			RagdollRig rig = RagdollShapes.rig(mob.getType(), size.width(), size.height());
			corpse.startRagdoll(RagdollBody.standing(rig, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot), keel);
		} else {
			corpse.startRagdoll(deathBody(mob));
		}
		net.minecraft.core.Direction propped = proppedFrom(mob);
		if (propped != null) {
			// died sat against a wall (downed there): it stays sat
			corpse.sitAgainst(propped);
		}
		pinFrom(mob, corpse);
		// Andy's pick (2026-12-10): a skeleton comes apart only under a crushing blow or a blast; struck down any other way
		// it falls whole (and can rise again), and breaks only when something hits it hard where it lies
		DamageSource killing = mob.getLastDamageSource();
		boolean apart = corpse.kind() == CorpseKind.SKELETON && killing != null
			&& (killing.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) || CorpseEntity.crushingBlow(killing, lastHurt));
		if (!frozen) {
			tellBody(mob, corpse);
		}
		level.addFreshEntity(corpse);
		if (apart) {
			net.minecraft.world.phys.Vec3 from = killing.getSourcePosition();
			net.minecraft.world.phys.Vec3 away = from == null ? net.minecraft.world.phys.Vec3.ZERO : corpse.position().subtract(from).multiply(1.0, 0.0, 1.0);
			corpse.comeApart(level, away.lengthSqr() < 1.0E-4 ? net.minecraft.world.phys.Vec3.ZERO : away.normalize(), Math.min(1.6, 0.6 + lastHurt / 20.0));
			return;
		}
		if (frozen) {
			// stiff in the pose it died in
			corpse.stiffen(1.0F);
		}
		DamageSource last = mob.getLastDamageSource();
		if (last != null && (last.is(DamageTypes.FALLING_ANVIL) || last.is(DamageTypes.FALLING_BLOCK) || last.is(DamageTypes.FALLING_STALACTITE))) {
			// killed by something falling on it: it lies squashed
			corpse.crush(level);
		}
	}

	/**
	 * The pose each body was in as it began to die ({@link #noteDying}): a mob's turns {@code DYING} by the time its corpse
	 * is made, so one crawling or lying flat would otherwise start standing and pop up (Andy, 2026-11-18: "the death
	 * ragdoll when enemies and players are prone or crawling should keep them in that position").
	 */
	private static final java.util.Map<LivingEntity, Pose> DYING_POSE = new java.util.WeakHashMap<>();

	/** (LivingEntityMixin, as {@code die} begins) remembers the pose {@code body} died in. */
	public static void noteDying(LivingEntity body) {
		if (!body.level().isClientSide() && body.getPose() != Pose.DYING) {
			DYING_POSE.put(body, body.getPose());
		}
	}

	/** The pose {@code body} died in ({@link #noteDying}), or its pose now if none was noted. */
	static Pose poseAtDeath(LivingEntity body) {
		return DYING_POSE.getOrDefault(body, body.getPose());
	}

	/** Whether {@code body} died lying flat: crawling (the swimming pose, or down on its belly from a leg shot), asleep or gliding. */
	static boolean diedFlat(LivingEntity body) {
		Pose pose = poseAtDeath(body);
		return pose == Pose.SWIMMING || pose == Pose.SLEEPING || pose == Pose.FALL_FLYING || com.jaymoskitchen.archery.LegShots.isCrawling(body);
	}

	/** Knocked back faster than this (blocks a tick) by the killing blow, a body is thrown down, not keeled over. */
	private static final double KEEL_MAX_KNOCK = 0.3;
	/** A humanoid falls along the killing blow's knockback when it had at least this much (blocks a tick). */
	private static final double KEEL_KNOCK_WAY = 0.01;

	/**
	 * How a mob dying on its feet keels over before it goes limp ({@link KeelOver}): every mob standing on the ground,
	 * not one killed by a blow (it falls with the blow at once), already down (limp, crawling, lying, swimming), nailed to a wall,
	 * riding, flying or in water, and not a snake (it's already on the ground). Null for those, which fall as before.
	 */
	static @org.jspecify.annotations.Nullable KeelOver keelFor(LivingEntity mob) {
		if (!mob.onGround() || mob.isInWater() || mob.isInLava() || mob.isPassenger()
			|| com.jaymoskitchen.ragdoll.MobRagdolls.body(mob) != null
			|| com.jaymoskitchen.archery.LegShots.isCrawling(mob)) {
			return null;
		}
		// (its pose is already DYING by now: the pose it died in is asked instead)
		if (mob.isSleeping() || mob.isFallFlying() || mob.isSwimming() || diedFlat(mob)) {
			return null;
		}
		for (String tag : mob.entityTags()) {
			if (tag.startsWith(LYING_TAG) || tag.startsWith(PINNED_TAG) || tag.startsWith(PROPPED_TAG)) {
				return null;
			}
		}
		Vec3 v = mob.getDeltaMovement();
		double knock = Math.sqrt(v.x * v.x + v.z * v.z);
		if (knock > KEEL_MAX_KNOCK || blowFrom(mob) != null) {
			// Andy: killed by a blow, "they should instantly be affected by the ragdoll, so the momentum carries them in
			// the proper direction": only a death from nowhere (fire, poison, hunger, drowning) keels over
			return null;
		}
		net.minecraft.world.entity.EntityDimensions size = mob.getDimensions(Pose.STANDING);
		RagdollRig rig = RagdollShapes.rig(mob.getType(), size.width(), size.height());
		if (rig.chain()) {
			return null;
		}
		boolean way = knock >= KEEL_KNOCK_WAY;
		return new KeelOver(rig, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot, way ? v.x : 0.0, way ? v.z : 0.0,
			mob.getRandom().nextLong());
	}

	/** Where the blow that killed {@code mob} came from (the attacker, the arrow, the blast), or null for a death from nowhere. */
	private static @org.jspecify.annotations.Nullable Vec3 blowFrom(LivingEntity mob) {
		net.minecraft.world.damagesource.DamageSource last = mob.getLastDamageSource();
		return last == null ? null : last.getSourcePosition();
	}

	/** (0.5.1) A topple this hard (blocks a tick) at the head, and how much of it the rest of the body takes. */
	private static final double TOPPLE_MIN = 0.08, TOPPLE_MAX = 0.14;
	private static final float TOPPLE_SHARE = 0.3F;
	/** (0.5.74) The share of a dying mob's speed (its killing knockback in it) its body keeps, and the most it rises (blocks a tick). */
	private static final double DEATH_CARRY = 0.6, DEATH_LIFT = 0.05;

	/**
	 * (0.5.1) The ragdoll a dying mob (or player) starts as: standing as it stood, moving as it was moving, then toppled
	 * with a push at the head along its death knockback (any way if it had none). One lying or swimming starts lying, and so
	 * does one marked as lying where it died ({@link #LYING_TAG}).
	 */
	public static RagdollBody deathBody(LivingEntity mob) {
		// a mob that dies lying limp (knocked down by a heavy blow) leaves exactly that body
		RagdollBody limp = com.jaymoskitchen.ragdoll.MobRagdolls.body(mob);
		if (limp != null) {
			return limp;
		}
		net.minecraft.world.entity.EntityDimensions size = mob.getDimensions(Pose.STANDING);
		RagdollRig rig = RagdollShapes.rig(mob.getType(), size.width(), size.height());
		net.minecraft.util.RandomSource random = mob.getRandom();
		// (the pose it died in: by now a mob's is DYING)
		boolean down = diedFlat(mob);
		Vec3 v = mob.getDeltaMovement();
		// Andy: downed enemies "popped up after, instead of being beaten into the ground": one that died lying stays lying
		RagdollBody body = lyingFrom(mob, rig);
		if (body != null) {
			down = true;
			// (Andy, 2026-12-26: "most corpses sit flat where they died"): laid out as they lay, it goes limp there
			body.slump(random.nextLong());
		} else if (down) {
			// (one down on its belly from a leg shot stays face down)
			boolean faceUp = !com.jaymoskitchen.archery.LegShots.isCrawling(mob) && random.nextBoolean();
			body = RagdollBody.lying(rig, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot, faceUp, random.nextLong()).slump(random.nextLong());
		} else {
			body = RagdollBody.standing(rig, mob.getX(), mob.getY(), mob.getZ(), mob.yBodyRot);
		}
		// (0.5.74) Andy: "you should just fall where you stand or a bit further if knocked back": the killing blow's
		// knockback carries the body only partway, and its hop (vanilla lifts anyone it knocks back) is left out
		body.setSpeed(v.x * DEATH_CARRY, Math.min(v.y, DEATH_LIFT), v.z * DEATH_CARRY);
		// Andy (2026-12-10, "keep the blast throws"): killed by a blast, it is thrown far, part by part, walls sheltering it
		if (com.jaymoskitchen.ragdoll.BlastThrows.deathThrow(mob, body)) {
			return body;
		}
		if (riderThrow(mob, body)) {
			return body;
		}
		if (!down) {
			double dx = v.x, dz = v.z;
			double length = Math.sqrt(dx * dx + dz * dz);
			Vec3 from = blowFrom(mob);
			Blow blow = blow(mob, body);
			if (blow != null && blow.flying) {
				// an arrow (any shot): the body falls the way it was flying
				dx = blow.dx;
				dz = blow.dz;
				length = Math.sqrt(dx * dx + dz * dz);
			}
			if (length < 0.01 && from != null) {
				// a blow that hardly moved it (it stood its ground, or was charging in): it still falls away from it
				dx = mob.getX() - from.x;
				dz = mob.getZ() - from.z;
				length = Math.sqrt(dx * dx + dz * dz);
			}
			if (length < 0.01) {
				double angle = random.nextDouble() * Math.PI * 2.0;
				dx = Math.cos(angle);
				dz = Math.sin(angle);
				length = 1.0;
			}
			double push = TOPPLE_MIN + random.nextDouble() * (TOPPLE_MAX - TOPPLE_MIN);
			int head = switch (rig.shape) {
				case HUMANOID -> RagdollRig.HEAD;
				case QUADRUPED -> RagdollRig.SNOUT;
				case BOX, CHAIN -> RagdollRig.TOP_RIGHT;
			};
			// Andy's pick from Ragdoll Deaths (2026-12-10): the killing blow lands on the part it struck, where it struck (a
			// blow to the head snaps it back, one to the legs sweeps them out), still no harder than before
			int at = blow != null ? blow.point : head;
			body.hit(body.x[at], body.y[at], body.z[at], dx / length * push, 0.0, dz / length * push, TOPPLE_SHARE);
		}
		return body;
	}

	/** The killing blow as it met the body: the point it struck and, for a shot, the way it flew (flat). */
	private record Blow(int point, boolean flying, double dx, double dz) {
	}

	/**
	 * Where the blow that killed {@code mob} met its body (Ragdoll Deaths' DeathBlow): a shot along its flight; a player's
	 * blow where they were looking; anything else's at the chest from its eyes. Null for a death with no blow or a blast.
	 */
	private static @org.jspecify.annotations.Nullable Blow blow(LivingEntity mob, RagdollBody body) {
		DamageSource last = mob.getLastDamageSource();
		if (last == null || last.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) || last.getSourcePosition() == null) {
			return null;
		}
		net.minecraft.world.entity.Entity direct = last.getDirectEntity(), attacker = last.getEntity();
		double height = mob.getDimensions(Pose.STANDING).height();
		Vec3 chest = mob.position().add(0.0, height * 0.72, 0.0);
		Vec3 origin, aim;
		boolean flying = last.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE) && direct != null;
		if (flying) {
			Vec3 flight = direct.getDeltaMovement();
			aim = flight.length() > 0.05 ? flight.normalize() : chest.subtract(direct.position()).normalize();
			origin = direct.position().subtract(aim.scale(4.0));
		} else {
			origin = attacker != null ? attacker.getEyePosition() : last.getSourcePosition();
			aim = attacker instanceof Player ? attacker.getLookAngle() : chest.subtract(origin).normalize();
		}
		if (!Double.isFinite(aim.x) || aim.lengthSqr() < 1.0E-6) {
			return null;
		}
		int best = -1;
		double bestD = Double.MAX_VALUE;
		RagdollRig rig = body.rig;
		for (int i = 0; i < rig.count; i++) {
			if (body.lost(i)) {
				continue;
			}
			double rx = body.x[i] - origin.x, ry = body.y[i] - origin.y, rz = body.z[i] - origin.z;
			double t = Math.max(0.0, rx * aim.x + ry * aim.y + rz * aim.z);
			double ox = rx - aim.x * t, oy = ry - aim.y * t, oz = rz - aim.z * t;
			// how far the blow's line passes from the point's own ball
			double d = Math.sqrt(ox * ox + oy * oy + oz * oz) - rig.radius[i];
			if (d < bestD) {
				bestD = d;
				best = i;
			}
		}
		if (best < 0) {
			return null;
		}
		return new Blow(best, flying, aim.x, aim.z);
	}

	/** A rider thrown from a mount leaves it this much faster away from the blow, and hops this much (blocks a tick). */
	private static final double RIDER_THROW = 0.16, RIDER_HOP = 0.1;

	/**
	 * Andy's pick from Ragdoll Deaths (2026-12-10): a rider who dies on a mount is pushed off with the mount's speed (and
	 * a little away from the blow), one who dies in a boat or a cart slumps out of the seat as it moves. True if
	 * {@code mob} was riding and {@code body} now leaves with it.
	 */
	private static boolean riderThrow(LivingEntity mob, RagdollBody body) {
		net.minecraft.world.entity.Entity vehicle = mob.getVehicle();
		if (vehicle == null) {
			return false;
		}
		// how far the vehicle carried its rider in the last tick
		Vec3 carried = vehicle.position().subtract(vehicle.xo, vehicle.yo, vehicle.zo);
		double vx = carried.x, vy = Math.max(0.0, carried.y), vz = carried.z;
		if (vehicle instanceof LivingEntity) {
			double ax, az;
			Vec3 from = blowFrom(mob);
			if (from != null && (mob.getX() - from.x) * (mob.getX() - from.x) + (mob.getZ() - from.z) * (mob.getZ() - from.z) > 1.0E-4) {
				ax = mob.getX() - from.x;
				az = mob.getZ() - from.z;
			} else {
				// no blow: off to one side of the mount
				double yaw = Math.toRadians(vehicle.getYRot() + (mob.getRandom().nextBoolean() ? 90.0 : -90.0));
				ax = -Math.sin(yaw);
				az = Math.cos(yaw);
			}
			double l = Math.sqrt(ax * ax + az * az);
			vx += ax / l * RIDER_THROW;
			vz += az / l * RIDER_THROW;
			vy += RIDER_HOP;
		}
		body.setSpeed(vx, vy, vz);
		// it tips out of the seat the way it leaves
		double l = Math.sqrt(vx * vx + vz * vz);
		if (l > 1.0E-3) {
			int head = body.rig.shape == RagdollRig.Shape.HUMANOID ? RagdollRig.HEAD
				: body.rig.shape == RagdollRig.Shape.QUADRUPED ? RagdollRig.SNOUT : RagdollRig.TOP_RIGHT;
			double push = TOPPLE_MIN;
			body.hit(body.x[head], body.y[head], body.z[head], vx / l * push, 0.0, vz / l * push, TOPPLE_SHARE);
		}
		return true;
	}

	/** The mob's saved data, trimmed, with its type id: enough for clients to draw it and for a zombie to rise. */
	public static String look(LivingEntity mob) {
		TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, mob.registryAccess());
		mob.saveWithoutId(output);
		CompoundTag tag = output.buildResult();
		// (0.4.50) a mob's size is part of its look (Kingdoms' small spiders, grown apes): its scale stays
		ListTag scale = new ListTag();
		for (Tag attribute : tag.getListOrEmpty("attributes")) {
			if (attribute instanceof CompoundTag entry && entry.getStringOr("id", "").equals("minecraft:scale")) {
				scale.add(entry);
			}
		}
		boolean poisoned = PoisonedParts.diedPoisoned(mob);
		for (String key : HEAVY_KEYS) {
			tag.remove(key);
		}
		if (poisoned) {
			// (a scalpel takes a part from a body that died poisoned: see PoisonedParts)
			tag.putBoolean(PoisonedParts.POISONED_KEY, true);
		}
		if (!scale.isEmpty()) {
			tag.put("attributes", scale);
		}
		tag.putString("id", EntityType.getKey(mob.getType()).toString());
		String look = tag.toString();
		if (look.length() > MAX_LOOK_LENGTH) {
			CompoundTag minimal = new CompoundTag();
			minimal.putString("id", EntityType.getKey(mob.getType()).toString());
			// (0.5.5) and who it was, so its grave can still be found
			minimal.store("UUID", net.minecraft.core.UUIDUtil.CODEC, mob.getUUID());
			look = minimal.toString();
		}
		return look;
	}
}
