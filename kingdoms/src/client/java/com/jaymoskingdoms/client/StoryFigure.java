package com.jaymoskingdoms.client;

import com.jaymoskingdoms.Heritage;
import com.jaymoskingdoms.HeritageVariants;
import com.jaymoskingdoms.McaCompat;
import com.jaymoskingdoms.Currency;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.282) The figure of you on the life story's pages ({@link LifeStoryScreen}). Andy: "make it act out? or at least
 * find different gear". Each answer is a little scene ({@link #SCENES}, by {@code question.answer}): what you wear, what
 * you hold, and what you do (walk, work, swing, raise the thing held, look up or down), all the while looking slowly
 * about. A birthplace walks in plain clothes so the heritage shows. (0.7.286) With MCA the figure is a stand-in MCA
 * villager in job clothes for the scene ({@link McaStoryFigure}): before MCA's creator the player has no MCA body to draw.
 * Without MCA it's you: your heritage, gear and arm are lent to the figure only while it's drawn (nothing of it reaches
 * the server: client attachments aren't synced, a client swing isn't sent, and equipping on the client makes no
 * sound), then put back.
 */
public final class StoryFigure {
	/** How long one slow look from side to side takes (ms), and how far it turns (a fraction of the box's width each way). */
	static final long TURN_MS = 9000L;
	/** How far (in GUI pixels from the box's centre) the slow look sweeps to each side: about 25 degrees of head turn. */
	static final float TURN_PX = 28F;
	/** How far above the box's centre the look sits, so the figure looks a little up and out at you. */
	static final float LOOK_RISE = 10F;
	/** The box's height to the figure's scale. */
	static final float SCALE = 0.42F;
	/** Between strokes while working, and between swings (ms); one step of walking (ms) and its stride. */
	static final long WORK_MS = 650L, SWING_MS = 1400L, STEP_MS = 50L;
	static final float STRIDE = 0.9F;
	/** How far up or down the figure looks when its scene says so (pixels of the look point above or below its eyes). */
	static final float LOOK_UP = 60F, LOOK_DOWN = 40F;

	/** What a scene's figure does. */
	enum Act {
		/** Stands, looking about. */
		STAND,
		/** Walks along. */
		WALK,
		/** Strokes away at work with what it holds, looking down at it. */
		WORK,
		/** Swings what it holds (or a fist), now and then. */
		SWING,
		/** Raises what it holds as if using it: draws the bow, blocks with the shield, drinks, sounds the horn. */
		USE,
		/** Blocks with what's in the off hand. */
		GUARD,
		/** Stands looking up. */
		LOOK_UP,
		/** Stands looking down at what it holds. */
		LOOK_DOWN
	}

	/**
	 * A scene: the act, and the gear (null slots left bare): head, chest, legs, feet, main hand, off hand. (0.7.364)
	 * {@code bare}: everything worn and held before it is stripped, clothes too; {@code missing}: the Jaymo's Powers parts
	 * (its {@code Dismember} bits) the figure is drawn without.
	 */
	record Scene(Act act, @Nullable Item head, @Nullable Item chest, @Nullable Item legs, @Nullable Item feet, @Nullable Item main, @Nullable Item off,
		boolean bare, int missing) {
		Scene(Act act, @Nullable Item head, @Nullable Item chest, @Nullable Item legs, @Nullable Item feet, @Nullable Item main, @Nullable Item off) {
			this(act, head, chest, legs, feet, main, off, false, 0);
		}
	}

	/** (0.7.364) Powers' arm bits ({@code Dismember.RIGHT_ARM}, {@code LEFT_ARM}). */
	static final int RIGHT_ARM = 2, LEFT_ARM = 4;
	/** (0.7.402) How big a dropped item lies on the floor, in blocks (the figure's own scale), and how flat it lies (1: upright). */
	static final float DROPPED_SIZE = 0.75F, DROPPED_FLAT = 0.55F;
	/** (0.7.402) How far beside the feet a dropped item lies, in blocks. */
	static final float DROPPED_OUT = 0.55F;

	static final Map<String, Scene> SCENES = new HashMap<>();
	/** (0.7.286) The MCA job whose clothes the stand-in wears, by answer key ({@code "none"}: everyday clothes). */
	static final Map<String, String> JOBS = new HashMap<>();

	/**
	 * When each figure last swung, stepped and was ticked (ms). (2026-12-17) Kept per figure: the gender page draws a man and
	 * a woman in one frame, and with one clock for both only the first drawn ever got its step and tick.
	 */
	private static final Map<LivingEntity, long[]> clocks = new java.util.WeakHashMap<>();

	private static long[] clock(LivingEntity entity) {
		return clocks.computeIfAbsent(entity, e -> new long[3]);
	}

	private StoryFigure() {
	}

	private static void scene(String key, Act act, @Nullable Item main, @Nullable Item off, @Nullable Item head, @Nullable Item chest, @Nullable Item legs, @Nullable Item feet) {
		SCENES.put(key, new Scene(act, head, chest, legs, feet, main, off));
	}

	private static void scene(String key, Act act, @Nullable Item main) {
		scene(key, act, main, null, null, null, null, null);
	}

	static {
		// (0.7.498) the merchant, the evicted and the trader hold a coin (realm silver) now, not an emerald
		Item lh = Items.LEATHER_HELMET, lc = Items.LEATHER_CHESTPLATE, ll = Items.LEATHER_LEGGINGS, lb = Items.LEATHER_BOOTS;
		// raised by
		scene("raised.farmers", Act.WORK, Items.IRON_HOE, null, null, null, ll, lb);
		scene("raised.smiths", Act.WORK, Items.IRON_PICKAXE, null, null, lc, null, null);
		scene("raised.fisherfolk", Act.LOOK_DOWN, Items.FISHING_ROD, null, null, null, null, lb);
		scene("raised.hunters", Act.USE, Items.BOW, null, lh, lc, null, null);
		scene("raised.merchants", Act.STAND, Currency.SILVER.item(), Items.BOOK, null, lc, null, null);
		scene("raised.soldiers", Act.SWING, Items.IRON_SWORD, Items.SHIELD, Items.IRON_HELMET, Items.CHAINMAIL_CHESTPLATE, null, null);
		scene("raised.healers", Act.USE, Items.POTION);
		scene("raised.wizard", Act.LOOK_DOWN, Items.ENCHANTED_BOOK);
		scene("raised.outlaws", Act.WALK, Items.STONE_SWORD, null, lh, null, null, null);
		scene("raised.nobles", Act.STAND, null, null, Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, null, null);
		scene("raised.foundling", Act.WALK, null);
		// childhood
		scene("childhood.roofs", Act.LOOK_UP, Items.FEATHER);
		scene("childhood.caves", Act.WORK, Items.WOODEN_PICKAXE, Items.TORCH, null, null, null, null);
		scene("childhood.fights", Act.SWING, null);
		scene("childhood.books", Act.LOOK_DOWN, Items.WRITABLE_BOOK);
		scene("childhood.swimming", Act.WALK, Items.KELP, null, Items.TURTLE_HELMET, null, null, null);
		scene("childhood.storms", Act.LOOK_UP, Items.COPPER_INGOT);
		scene("childhood.fire", Act.LOOK_DOWN, Items.TORCH);
		scene("childhood.snow", Act.SWING, Items.SNOWBALL, null, null, null, null, lb);
		scene("childhood.bells", Act.WORK, Items.BELL);
		scene("childhood.blades", Act.SWING, Items.WOODEN_SWORD);
		// youth: the class
		scene("youth.cutpurses", Act.WALK, Items.STONE_SWORD, null, lh, lc, null, null);
		scene("youth.levy", Act.SWING, Items.IRON_AXE, Items.SHIELD, Items.IRON_HELMET, Items.CHAINMAIL_CHESTPLATE, null, null);
		scene("youth.apprentice", Act.LOOK_DOWN, Items.ENCHANTED_BOOK);
		scene("youth.hermit", Act.SWING, Items.BLAZE_ROD);
		scene("youth.hunted", Act.USE, Items.BOW, null, lh, lc, null, lb);
		scene("youth.winter", Act.WORK, Items.STONE_AXE, null, lh, lc, ll, lb);
		scene("youth.pits", Act.GUARD, Items.IRON_AXE, Items.SHIELD, null, lc, null, null);
		scene("youth.gunsmith", Act.USE, Items.CROSSBOW, null, lh, null, null, null);
		scene("youth.messenger", Act.USE, Items.GOAT_HORN, null, null, null, null, lb);
		scene("youth.acolyte", Act.USE, Items.CANDLE);
		scene("youth.squire", Act.GUARD, Items.IRON_SWORD, Items.SHIELD, null, Items.IRON_CHESTPLATE, null, null);
		scene("youth.bargain", Act.LOOK_DOWN, Items.ECHO_SHARD);
		scene("youth.sprig", Act.WORK, Items.OAK_SAPLING, null, null, null, ll, lb);
		scene("youth.boxer", Act.SWING, null);
		scene("youth.bench", Act.WORK, Items.IRON_INGOT, Items.PISTON, null, lc, null, null);
		// then one day
		scene("turn.bite", Act.LOOK_DOWN, null);
		scene("turn.weapon", Act.SWING, Items.IRON_SWORD);
		scene("turn.fall", Act.LOOK_UP, Items.FEATHER);
		scene("turn.storm", Act.SWING, Items.WIND_CHARGE);
		scene("turn.clock", Act.LOOK_DOWN, Items.CLOCK);
		scene("turn.bell", Act.WORK, Items.BELL);
		scene("turn.sea", Act.WALK, Items.NAUTILUS_SHELL, null, Items.TURTLE_HELMET, null, null, null);
		scene("turn.fists", Act.SWING, null);
		scene("turn.smoke", Act.LOOK_DOWN, Items.CHARCOAL);
		scene("turn.blizzard", Act.LOOK_UP, null, null, lh, lc, ll, lb);
		scene("turn.fate", Act.LOOK_UP, Items.ENDER_EYE);
		// the road
		scene("road.city", Act.WALK, Items.GOLD_NUGGET, null, null, lc, null, null);
		scene("road.banished", Act.WALK, null);
		scene("road.cave", Act.WORK, Items.WOODEN_PICKAXE, Items.TORCH, null, null, null, null);
		scene("road.shipwreck", Act.LOOK_DOWN, null);
		// (0.7.407) no leggings, so the body you made shows under the iron
		scene("road.sworn", Act.GUARD, Items.IRON_SWORD, Items.SHIELD, Items.IRON_HELMET, Items.IRON_CHESTPLATE, null, Items.IRON_BOOTS);
		scene("road.honor_squire", Act.STAND, Items.IRON_SWORD, Items.SHIELD, null, null, null, null);
		scene("road.village", Act.WORK, Items.IRON_HOE);
		scene("road.monolith", Act.LOOK_UP, null);
		scene("road.wild", Act.WALK, Items.COMPASS);
		scene("road.skyfall", Act.LOOK_UP, Items.AMETHYST_SHARD);
		scene("road.timelost", Act.LOOK_DOWN, Items.RECOVERY_COMPASS);
		scene("road.burned", Act.WALK, Items.CHARCOAL);
		scene("road.snowed", Act.STAND, Items.LANTERN, null, lh, lc, ll, lb);
		// (0.7.364) Andy: "he should really have nothing at all": no clothes, nothing held
		SCENES.put("road.captive", new Scene(Act.LOOK_DOWN, null, null, null, null, null, null, true, 0));
		// (0.7.364) Andy: "the pickaxe or sword or harpoon make sense. not the trident"
		scene("road.whalers", Act.USE, com.jaymoskingdoms.whaling.Whaling.HARPOON_ITEM, null, null, lc, null, lb);
		// (0.7.364) Andy: "he shouldnt still have his limb"; (0.7.402) the sword arm, so what the hand held lies on the floor
		SCENES.put("road.unarmed", new Scene(Act.STAND, null, null, null, null, null, null, false, RIGHT_ARM));
		// (0.7.412) the hard roads: chained is bare like the captive (its chains are StoryChains'), rock bottom is
		// short a limb with nothing in hand, the sentenced hold the bars, the evicted carry their purse and a bundle, the hideout's
		// guest wears an outlaw's cap, the cast out walk on with nothing
		SCENES.put("road.chained", new Scene(Act.LOOK_DOWN, null, null, null, null, null, null, true, 0));
		SCENES.put("road.rock_bottom", new Scene(Act.STAND, null, null, null, null, null, null, false, LEFT_ARM));
		scene("road.sentenced", Act.STAND, Items.IRON_BARS);
		scene("road.evicted", Act.WALK, Currency.SILVER.item(), Items.BUNDLE, null, null, null, null);
		scene("road.hideout", Act.STAND, Items.STONE_SWORD, null, lh, null, null, null);
		scene("road.cast_out", Act.WALK, null);
		// (0.7.443) raised by the camps: a stone axe in hand
		scene("road.greenskin", Act.STAND, Items.STONE_AXE);
		// (0.7.414) the kit roads: the family blade held out, a trader with a coin and a bundle, a pup's bone, the nobodies' wooden sword and rags
		scene("road.heirloom", Act.STAND, Items.IRON_SWORD);
		scene("road.trader", Act.WALK, Currency.SILVER.item(), Items.BUNDLE, null, lc, null, lb);
		scene("road.pup", Act.LOOK_DOWN, Items.BONE);
		scene("road.nobodies", Act.WALK, Items.WOODEN_SWORD);
		// (0.7.417) the powered roads: a test subject with a flask in hand, an android with an iron ingot, the cursed looking up at the moon
		scene("road.lab", Act.LOOK_DOWN, Items.POTION);
		scene("road.android", Act.STAND, Items.IRON_INGOT);
		scene("road.moon_cursed", Act.LOOK_UP, null);
		scene("road.bitten", Act.STAND, null);
		scene("road.fate", Act.LOOK_UP, Items.ENDER_EYE);
		// (0.7.356) the other worlds' starts (0.7.349)
		scene("road.moon", Act.WORK, Items.STONE_PICKAXE, null, null, null, null, null);
		scene("road.verdant", Act.WALK, Items.VINE);
		scene("road.rustfall", Act.WORK, Items.IRON_PICKAXE, null, null, null, ll, null);
		scene("road.maw", Act.LOOK_UP, Items.CRYING_OBSIDIAN);
		scene("road.demon", Act.SWING, null, null, null, null, null, null);
		scene("road.afterlife", Act.LOOK_UP, Items.TOTEM_OF_UNDYING);
	}

	private static void jobs(String job, String... answers) {
		for (String a : answers) {
			JOBS.put(a, job);
		}
	}

	static {
		jobs("farmer", "farmers", "village", "sprig");
		jobs("armorer", "smiths");
		jobs("fisherman", "fisherfolk", "swimming", "sea", "shipwreck", "whalers");
		jobs("archer", "hunters", "hunted");
		jobs("cartographer", "merchants", "city");
		jobs("guard", "soldiers", "levy", "pits", "squire", "boxer", "sworn", "weapon", "blades", "fights", "fists");
		jobs("cleric", "healers", "nobles", "bell", "bells", "temple", "shrine", "acolyte", "bargain");
		jobs("librarian", "wizard", "apprentice", "books", "clock", "timelost", "hermit", "scholars");
		jobs("leatherworker", "outlaws", "cutpurses", "captive", "banished", "chained", "hideout");
		jobs("miner", "caves", "cave", "monolith", "bite", "mountain", "forge");
		jobs("shepherd", "winter", "snowed", "blizzard", "snow", "north", "foundling");
		jobs("toolsmith", "gunsmith", "bench");
		jobs("fletcher", "messenger", "wild", "nobodies");
		// (0.7.414) a trader dresses as a cartographer-merchant, the heirloom's heir as a guard, the pup's keeper as a shepherd
		jobs("cartographer", "trader");
		jobs("guard", "heirloom", "honor_squire");
		// (0.7.417) the lab's subject as a librarian-scholar's hand, an android as a toolsmith, the cursed as a shepherd (a night watcher)
		jobs("librarian", "lab");
		jobs("toolsmith", "android");
		jobs("shepherd", "moon_cursed");
		jobs("shepherd", "pup");
		jobs("butcher", "fire", "smoke", "burned");
		// (0.7.448) the heritages' own raisers
		jobs("toolsmith", "tinkerer");
		jobs("leatherworker", "vatkin");
		jobs("fletcher", "acrobats");
		jobs("cartographer", "ringmaster");
		jobs("cleric", "keepers", "grovekeepers", "elders", "barrows", "sunpriests");
		jobs("armorer", "hornkin", "starwrights");
		jobs("shepherd", "wolves");
		jobs("guard", "chieftain", "master");
	}

	/** The job clothes for {@code scene} ({@code question.answer}). */
	static String job(String scene) {
		return JOBS.getOrDefault(scene.substring(scene.indexOf('.') + 1), "none");
	}

	/**
	 * A class's figure on its picker: the class's gear (armour on its slots, the first weapon or tool in the main hand, a shield
	 * in the other) worn and held while it stands looking about.
	 */
	static Scene classScene(List<ItemStack> kit) {
		Item[] gear = new Item[6];
		for (ItemStack stack : kit) {
			if (stack.isEmpty()) {
				continue;
			}
			net.minecraft.world.item.equipment.Equippable equippable = stack.get(net.minecraft.core.component.DataComponents.EQUIPPABLE);
			int slot = equippable == null ? -1 : switch (equippable.slot()) {
				case HEAD -> 0;
				case CHEST -> 1;
				case LEGS -> 2;
				case FEET -> 3;
				default -> -1;
			};
			if (slot >= 0) {
				if (gear[slot] == null) {
					gear[slot] = stack.getItem();
				}
			} else if (stack.getItem() == Items.SHIELD) {
				gear[5] = stack.getItem();
			} else if (gear[4] == null && held(stack.getItem()) != null) {
				gear[4] = stack.getItem();
			}
		}
		return new Scene(Act.STAND, gear[0], gear[1], gear[2], gear[3], gear[4], gear[5]);
	}

	/** {@code scene}'s scene: a birthplace walks in plain clothes, an answer without its own stands holding its picture. */
	static Scene of(String scene, ItemStack icon) {
		Scene found = SCENES.get(scene);
		if (found != null) {
			return found;
		}
		if (scene.isEmpty() || scene.startsWith("born.")) {
			return new Scene(Act.WALK, null, null, null, null, null, null);
		}
		return new Scene(Act.STAND, null, null, null, null, icon.isEmpty() ? null : icon.getItem(), null);
	}

	/**
	 * (0.7.364) Andy: "have every choice influence the model displayed, so it builds instead of resetting every page. It
	 * should culminate with a different look on the end screen every time." The scenes of every answer so far, in
	 * order, laid one over the other: each one's gear goes on over what came before (a bare one strips it all first),
	 * lost parts stay lost, and the last one says what the figure does. Only the last falls back to holding its picture.
	 */
	static Scene compose(List<String> scenes, ItemStack icon) {
		Item[] gear = new Item[6];
		Act act = Act.WALK;
		boolean bare = false;
		int missing = 0;
		for (int i = 0; i < scenes.size(); i++) {
			Scene sc = i == scenes.size() - 1 ? of(scenes.get(i), icon) : SCENES.get(scenes.get(i));
			if (sc == null) {
				continue;
			}
			if (sc.bare()) {
				java.util.Arrays.fill(gear, null);
			}
			bare = sc.bare();
			Item[] put = {sc.head(), sc.chest(), sc.legs(), sc.feet(), held(sc.main()), held(sc.off())};
			for (int g = 0; g < put.length; g++) {
				if (put[g] != null) {
					gear[g] = put[g];
					bare = false;
				}
			}
			missing |= sc.missing();
			act = sc.act();
		}
		return new Scene(act, gear[0], gear[1], gear[2], gear[3], gear[4], gear[5], bare, missing);
	}

	/**
	 * (0.7.364) The clothes job for the stand-in, built up the same way: who raised you, then the trade you learned, then
	 * where the road starts, each over the last ("none": everyday clothes).
	 */
	static String job(List<String> scenes) {
		String job = "none";
		for (String scene : scenes) {
			if ((scene.startsWith("raised.") || scene.startsWith("youth.") || scene.startsWith("road.")) && JOBS.containsKey(scene.substring(scene.indexOf('.') + 1))) {
				job = job(scene);
			}
		}
		return job;
	}

	/** What the fair dresses the one it raised in (the last upbringing among {@code scenes}), or nothing. */
	private static List<ItemStack> fairWear(List<String> scenes) {
		List<ItemStack> wear = List.of();
		for (String scene : scenes) {
			if (scene.startsWith("raised.")) {
				wear = com.jaymoskingdoms.HeraldryWear.fairWear(scene.substring("raised.".length()));
			}
		}
		return wear;
	}

	/**
	 * You in the box {@code x0,y0}-{@code x1,y1}, as heritage {@code kind}'s look {@code look} (null: as you are),
	 * playing {@code scenes} ({@code question.answer} each, built up in order: {@link #compose}; {@code icon} the last
	 * answer's picture); (0.7.304) a man ({@code gender} 0) or a woman (1), or guessed from your id (-1).
	 */
	static void draw(GuiGraphicsExtractor graphics, LocalPlayer player, Heritage.@Nullable Kind kind, int look, List<String> scenes, ItemStack icon,
		int x0, int y0, int x1, int y1, int gender) {
		draw(graphics, player, kind, look, scenes, icon, x0, y0, x1, y1, gender, false, null);
	}

	/**
	 * A picker screen's figure: you as heritage {@code kind}'s look {@code look} (null: as you are), dressed and acting as
	 * {@code scene} says (null: plain clothes, walking). The same lending of heritage, gear and arm as the story's pages.
	 */
	static void drawAs(GuiGraphicsExtractor graphics, LocalPlayer player, Heritage.@Nullable Kind kind, int look, @Nullable Scene scene,
		int x0, int y0, int x1, int y1) {
		draw(graphics, player, kind, look, List.of(), ItemStack.EMPTY, x0, y0, x1, y1, -1, false, scene);
	}

	/**
	 * (0.7.364) Andy: "not everyone needs to be holding something, it wouldnt make sense to just have vines or crying
	 * obsidian, but the pickaxe or sword or harpoon make sense". What a figure may hold: a tool or a weapon (a shield, a
	 * bow, a rod), or a light to see by; anything else (a keepsake, a block, the answer's picture) is left out.
	 */
	static @Nullable Item held(@Nullable Item item) {
		if (item == null || item == Items.TRIDENT) {
			return null;
		}
		if (item == Items.TORCH || item == Items.LANTERN || item == Items.SOUL_LANTERN || item == com.jaymoskingdoms.whaling.Whaling.HARPOON_ITEM) {
			return item;
		}
		ItemStack stack = new ItemStack(item);
		boolean gear = stack.has(net.minecraft.core.component.DataComponents.TOOL) || stack.has(net.minecraft.core.component.DataComponents.WEAPON)
			|| item instanceof net.minecraft.world.item.ShieldItem || item instanceof net.minecraft.world.item.BowItem
			|| item instanceof net.minecraft.world.item.CrossbowItem || item instanceof net.minecraft.world.item.FishingRodItem;
		return gear ? item : null;
	}

	/**
	 * (0.7.356) You yourself, after MCA's creator: your own body as the creator made it, playing {@code scene}; lent
	 * heritage {@code kind}'s look {@code look} only for this draw (null: your own).
	 */
	static void drawYou(GuiGraphicsExtractor graphics, LocalPlayer player, Heritage.@Nullable Kind kind, int look, List<String> scenes, ItemStack icon,
		int x0, int y0, int x1, int y1) {
		draw(graphics, player, kind, look, scenes, icon, x0, y0, x1, y1, -1, true, null);
	}

	private static void draw(GuiGraphicsExtractor graphics, LocalPlayer player, Heritage.@Nullable Kind kind, int look, List<String> scenes, ItemStack icon,
		int x0, int y0, int x1, int y1, int gender, boolean you, @Nullable Scene override) {
		Scene sc = override != null ? override : compose(scenes, icon);
		// (0.7.364) a different cut of the trade's clothes for each upbringing and trade, so the last page differs life to life
		StringBuilder life = new StringBuilder();
		for (String scene : scenes) {
			if (scene.startsWith("raised.") || scene.startsWith("youth.")) {
				life.append(scene).append('|');
			}
		}
		int seed = life.toString().hashCode();
		LivingEntity target = McaCompat.LOADED && !you ? McaStoryFigure.figure(player, kind, look, sc.bare() ? McaStoryFigure.BARE : job(scenes), gender, seed) : null;
		boolean standIn = target != null;
		if (target == null) {
			target = player;
		}
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
		// (0.7.407) Andy: "issue in the creator populating the custom skin": the sworn road's full iron hid the body you'd
		// just made, face and all, so you yourself are never drawn in a helmet
		Item[] gear = {you ? null : sc.head(), sc.chest(), sc.legs(), sc.feet(), sc.main(), sc.off()};
		// (0.7.402) Andy: "if the origin gives them an item in this hand it should comically be on the floor": a hand whose
		// arm is gone lets go of what it held, and it lies at the feet on that side
		boolean rightMain = target.getMainArm() == HumanoidArm.RIGHT;
		Item[] dropped = new Item[2];
		for (int h = 0; h < 2; h++) {
			boolean right = (h == 0) == rightMain;
			if ((sc.missing() & (right ? RIGHT_ARM : LEFT_ARM)) != 0) {
				dropped[h] = gear[4 + h];
				gear[4 + h] = null;
			}
		}
		ItemStack[] was = new ItemStack[slots.length];
		String heritageWas = player.getAttached(Heritage.HERITAGE), variantWas = player.getAttached(HeritageVariants.VARIANT);
		boolean using = false, lent = !standIn && kind != null;
		for (int i = 0; i < slots.length; i++) {
			was[i] = target.getItemBySlot(slots[i]);
			// (a stone or wooden tool is Jaymo's Powers' Tinkers one, as in the world)
			wear(target, slots[i], gear[i] == null ? ItemStack.EMPTY : com.jaymoskingdoms.player.gear.Crude.stack(gear[i]));
		}
		// whoever the fair raised wears its dress over the trade's clothes, as the story will put it on them (HeraldryWear.fairWear)
		List<ItemStack> fair = sc.bare() ? List.of() : fairWear(scenes);
		List<ItemStack> harnessWas = fair.isEmpty() ? null : target.getAttached(com.jaymoskingdoms.Harness.WORN);
		if (!fair.isEmpty()) {
			List<ItemStack> fairHarness = new java.util.ArrayList<>(com.jaymoskingdoms.Harness.worn(target));
			for (ItemStack piece : fair) {
				com.jaymoskingdoms.Harness.Slot place = com.jaymoskingdoms.Harness.slotOf(piece);
				if (place != null) {
					fairHarness.set(place.ordinal(), piece);
				}
			}
			target.setAttached(com.jaymoskingdoms.Harness.WORN, List.copyOf(fairHarness));
		}
		// (0.7.364) a lost limb lent while drawn (Powers draws a body without its lost parts), and your own clothes taken off
		// for a bare scene
		AttachmentType<Integer> missingType = sc.missing() != 0 ? missingType() : null;
		Integer missingWas = missingType == null ? null : target.getAttached(missingType);
		if (missingType != null) {
			target.setAttached(missingType, (missingWas == null ? 0 : missingWas) | sc.missing());
		}
		Runnable dress = you && sc.bare() && McaCompat.LOADED ? McaStoryFigure.undress(player) : null;
		if (lent) {
			HeritageVariants.Variant v = HeritageVariants.at(kind, look);
			player.setAttached(Heritage.HERITAGE, kind.key());
			player.setAttached(HeritageVariants.VARIANT, v == null ? HeritageVariants.BASE : v.key());
		}
		try {
			long now = System.currentTimeMillis();
			long[] clock = clock(target);
			if (standIn && now - clock[2] >= STEP_MS) {
				clock[2] = now;
				McaStoryFigure.tick(target);
			}
			act(target, sc.act(), now);
			if ((sc.act() == Act.USE || sc.act() == Act.GUARD) && !target.isUsingItem()) {
				InteractionHand hand = sc.act() == Act.GUARD ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
				if (!target.getItemInHand(hand).isEmpty()) {
					target.startUsingItem(hand);
					using = target.isUsingItem();
				}
			}
			// (a slow look from side to side, as if the mouse swept past it, raised or lowered as the scene says)
			double t = (now % TURN_MS) / (double)TURN_MS * Math.PI * 2;
			// (Andy 2026-12-16, the big figures of the split gender page: heads twisted off their necks) the game turns the head
			// by the look's distance in pixels (atan of it over 40), whatever the box's size, so the look is kept to fixed pixels
			// from the box's centre: a box sized look swung a big figure's head round as far as it goes and tipped it down
			float cx = (x0 + x1) / 2F, cy = (y0 + y1) / 2F - LOOK_RISE;
			float sweep = sc.act() == Act.WORK || sc.act() == Act.LOOK_DOWN ? 0.4F : 1F;
			float lookX = cx + (float)Math.sin(t) * TURN_PX * sweep;
			float lookY = cy + (float)Math.sin(t * 2) * 6F + switch (sc.act()) {
				case LOOK_UP -> -LOOK_UP;
				case WORK, LOOK_DOWN -> LOOK_DOWN;
				default -> 0F;
			};
			int size = Math.max(10, (int)((y1 - y0) * SCALE));
			// (Andy, 2026-11-12) the chained road's figure in its irons
			StoryChains.drawing = scenes.contains("road.chained") ? target : null;
			// (Andy 2026-12-18, "model disappeared" on the road page while in spectator) a spectator is drawn as a bare head
			// at most, so you are drawn as if you weren't spectating, only for this draw (SpectatorFigureMixin)
			unspectating = target;
			InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x0, y0, x1, y1, size, 0.0625F, lookX, lookY, target);
			unspectating = null;
			StoryChains.drawing = null;
			for (int h = 0; h < 2; h++) {
				if (dropped[h] != null) {
					// the figure faces you, so its right side is on your left
					boolean right = (h == 0) == rightMain;
					float feet = (y0 + y1) / 2F + (target.getBbHeight() / Math.max(0.01F, target.getScale()) / 2F + 0.0625F) * size;
					dropped(graphics, com.jaymoskingdoms.player.gear.Crude.stack(dropped[h]), (x0 + x1) / 2F + (right ? -1 : 1) * DROPPED_OUT * size, feet, size, right);
				}
			}
		} finally {
			StoryChains.drawing = null;
			unspectating = null;
			if (using) {
				target.stopUsingItem();
			}
			for (int i = 0; i < slots.length; i++) {
				wear(target, slots[i], was[i]);
			}
			if (lent) {
				restore(player, Heritage.HERITAGE, heritageWas);
				restore(player, HeritageVariants.VARIANT, variantWas);
			}
			if (missingType != null) {
				restore(target, missingType, missingWas);
			}
			if (!fair.isEmpty()) {
				restore(target, com.jaymoskingdoms.Harness.WORN, harnessWas);
			}
			if (dress != null) {
				dress.run();
			}
		}
	}

	/**
	 * (0.7.402) {@code stack} lying on the floor at {@code x}, its bottom on {@code feet}: turned so its length lies along
	 * the ground (an item's picture runs corner to corner), flattened as if seen from a little above, pointing away from
	 * the figure on its {@code right} side or left.
	 */
	private static void dropped(GuiGraphicsExtractor graphics, ItemStack stack, float x, float feet, int size, boolean right) {
		float s = size * DROPPED_SIZE / 16F;
		graphics.pose().pushMatrix();
		graphics.pose().translate(x, feet - 8F * s * DROPPED_FLAT);
		graphics.pose().scale(right ? -s : s, s * DROPPED_FLAT);
		graphics.pose().rotate((float)Math.PI / 4F);
		graphics.pose().translate(-8F, -8F);
		graphics.item(stack, 0, 0);
		graphics.pose().popMatrix();
	}

	/** The figure being drawn this moment, which reads as not spectating (SpectatorFigureMixin); null otherwise. */
	public static @Nullable Object unspectating;

	private static @Nullable AttachmentType<Integer> missing;
	private static boolean lookedForMissing;

	/** (0.7.364) Powers' {@code Dismember.MISSING} (lost parts, a bitmask), looked up once; null without Powers. */
	@SuppressWarnings("unchecked")
	private static @Nullable AttachmentType<Integer> missingType() {
		if (!lookedForMissing) {
			lookedForMissing = true;
			if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) {
				try {
					missing = (AttachmentType<Integer>)Class.forName("com.jaymospowers.core.Dismember").getField("MISSING").get(null);
				} catch (ReflectiveOperationException | LinkageError | ClassCastException e) {
					missing = null;
				}
			}
		}
		return missing;
	}

	/**
	 * (0.7.472) Andy: "the bio built start still glitches on the preview ... you said it was fixed but this is still broken".
	 * While the story is up you hang in stasis, flying ({@code StoryStasis}), and the road page draws you yourself. Fresh
	 * Animations (through Entity Model Features) reads that flight and played its flying pose on you in the preview, leaning
	 * and lifting the figure out of its frame; it moves the bones' pivots, which MCA's bodies, the armour and the Bio-built
	 * form's parts each take differently, so the form came apart. The 0.7.457 check was made without Fresh Animations. So
	 * EMF pauses for you while the story screen is up ({@link EmfBladePause}), and the figure only acts out its scene, as
	 * the stand-in does.
	 */
	public static boolean drawingYou(Object entity) {
		Minecraft minecraft = Minecraft.getInstance();
		return entity != null && entity == minecraft.player && minecraft.gui.screen() instanceof LifeStoryScreen;
	}

	/** The story closed: a stand-in figure is let go. */
	static void closed() {
		if (McaCompat.LOADED) {
			McaStoryFigure.release();
		}
	}

	/** Moves the figure's limbs for {@code act}: a stride every {@link #STEP_MS} while walking, a swing now and then. */
	private static void act(LivingEntity player, Act act, long now) {
		long[] clock = clock(player);
		if (act == Act.WALK) {
			if (now - clock[1] >= STEP_MS) {
				clock[1] = now;
				player.walkAnimation.update(STRIDE, 1.0F, 1.0F);
			}
		} else if (act == Act.WORK || act == Act.SWING) {
			if (now - clock[0] >= (act == Act.WORK ? WORK_MS : SWING_MS) && !player.isSwinging()) {
				clock[0] = now;
				player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
			}
		}
	}

	private static <T> void restore(LivingEntity entity, AttachmentType<T> type, @Nullable T was) {
		if (was == null) {
			entity.removeAttached(type);
		} else {
			entity.setAttached(type, was);
		}
	}

	/**
	 * Puts a stack in the figure's slot for the drawing. setItemSlot stores the stack, then fires onEquipItem, which other
	 * mods hook (Horseman reads its config there and throws when that isn't loaded on the client yet): a throw from that
	 * hook must not take the screen down, and the stack is already in place by then.
	 */
	private static void wear(LivingEntity target, EquipmentSlot slot, ItemStack stack) {
		try {
			target.setItemSlot(slot, stack);
		} catch (RuntimeException e) {
			// another mod's equip hook failed; the figure is still dressed
		}
	}
}
