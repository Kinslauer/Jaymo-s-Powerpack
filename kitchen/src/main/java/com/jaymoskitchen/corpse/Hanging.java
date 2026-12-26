package com.jaymoskitchen.corpse;

import com.jaymoskitchen.butchery.Butchery;
import com.jaymoskitchen.butchery.MeatHookBlock;
import com.jaymoskitchen.ragdoll.RagdollBody;
import com.jaymoskitchen.ragdoll.RagdollRig;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.51) Andy: "add a hanging carcass and a butchery inspired by theirs" (Alex's Butchery, ideas only). A carcass
 * hung on a {@link MeatHookBlock} hangs by its hind legs (a ragdoll held at the hook, so it swings and turns). It's
 * worked a step at a time with right-clicks, each wearing the tool:
 * <ol>
 * <li><b>Bleed it</b> (a cleaver): it drains for a while, into a {@link com.jaymoskitchen.butchery.BloodGrateBlock}
 * under it if there is one, else onto the ground ({@link #setOnSpill}: Jaymo's Powers lays it as lasting stains).</li>
 * <li><b>Take the head</b> (a cleaver), if it has one: the body's drawn without it ({@link #setOnHead}: Powers throws
 * it down as a severed head you can carry off).</li>
 * <li><b>Skin it</b> (a skinning knife), if it has anything to skin or pluck: its hide, wool or feathers.</li>
 * <li><b>Gut it</b> (a skinning knife): its offal, before any cut is made.</li>
 * <li><b>Three cuts</b> (a cleaver): meat, fat, bones and the rest, a third at a time, with a proper job's extras
 * (as a butcher table's); gone after the last.</li>
 * </ol>
 * Once it's drained it can be taken down and finished on the ground. Too big to lift (a cow taken off the ground, a
 * horse, a bear): it can be dragged up onto a hook, or bled where it lies with a cleaver and then cut up there.
 */
public final class Hanging {
	/** Its steps ({@link CorpseEntity#butcherStage}). The cuts are {@link #CUTS} steps from {@link #SKINNED}. */
	public static final int FRESH = 0, BLEEDING = 1, DRAINED = 2, HEADLESS = 3, SKINNED = 4, CUTS = 3;
	/** How long it bleeds (ticks): something small, most, and a big carcass. */
	static final int BLEED_SMALL = 200, BLEED_TICKS = 400, BLEED_BIG = 800;
	/** How much blood is in it (millibuckets), the same three ways (Alex's Butchery's 250, 1000, 2000). */
	static final int BLOOD_SMALL = 250, BLOOD = 1000, BLOOD_BIG = 2000;
	/** A drop falls every this many ticks; blood with no grate under it pools on the ground every this many. */
	static final int DRIP_EVERY = 4, SPILL_EVERY = 20;
	/** How far below the carcass a grate can be (blocks), and how far from a hook (past your own height) you can heave a dragged carcass onto it. */
	static final int GRATE_DEPTH = 4;
	public static final double DRAG_TO_HOOK = 3.0;
	/** A click this close to a hook's middle (blocks) counts as on it: the beam it hangs from, the ceiling behind it. */
	static final double HOOK_SLACK = 1.25;
	/** Bones left over after the last cut (at least one, up to this many more). */
	static final int BONES_MORE = 2;
	/** Skinned on the hook: this many more of each skin (a clean, whole one), and leather scraps (at least one, up to this many more). */
	static final int PRIME_EXTRA = 1, SCRAPS_MORE = 1;
	/** Knife strokes to take a skin off: a small body (a chicken, a rabbit) one fewer, a big carcass this many more, a poor knife (flint, bone) this many more. */
	static final int SKIN_STROKES = 3, SKIN_STROKES_BIG = 2, SKIN_STROKES_POOR = 2;
	/** Knives that skin slowly: flint and bone. */
	public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> POOR_KNIVES = net.minecraft.tags.TagKey.create(
		net.minecraft.core.registries.Registries.ITEM, com.jaymoskitchen.JaymosKitchen.id("poor_knives"));
	/** Offal from gutting it: a small body, most, and a big carcass. */
	static final int OFFAL_SMALL = 1, OFFAL = 2, OFFAL_BIG = 4;
	/** Animal fat from anything bigger than a chicken after the last cut (at least one, up to this many more). */
	static final int FAT_MORE = 1;

	/** (Kitchen 0.5.57) Other mods' hooks: extra butcher-table extras for whoever cuts, and a word when a carcass is finished. Kitchen knows nothing of who adds them. */
	private static final List<ToIntFunction<Player>> EXTRA_CUTS = new ArrayList<>();
	private static final List<BiConsumer<Player, Entity>> ON_DONE = new ArrayList<>();

	/**
	 * How practised a butcher someone is: Jaymo's Kingdoms' Butcher's Hand ranks. Andy: "only the skilled can do it at
	 * all everyone else uses the butcher table". With none, a carcass on a hook can't be worked; with nobody to say
	 * (Kitchen alone), everyone can.
	 */
	private static ToIntFunction<Player> skill = player -> 1;
	/** A skinning pull fewer per point of skill past the first (never under one pull); at this much, what a rough death spoiled is saved ({@link CleanKill}). */
	static final int SKILL_SAVES = 3;

	/** For other mods (by reflection): {@code ranks} says how practised a butcher a player is. */
	public static void setButcherSkill(ToIntFunction<Player> ranks) {
		skill = ranks;
	}

	static int skill(Player player) {
		return skill.applyAsInt(player);
	}

	/** (Kitchen 0.5.57) {@code extra} says how many more times the butcher-table extras are added for this player's hung carcass. */
	public static void addExtraCuts(ToIntFunction<Player> extra) {
		EXTRA_CUTS.add(extra);
	}

	/** (Kitchen 0.5.57) {@code done} is told of the player and the carcass when a hung carcass is finished. */
	public static void addOnDone(BiConsumer<Player, Entity> done) {
		ON_DONE.add(done);
	}
	/** (Jaymo's Powers) A drop of the carcass's blood falls from here. */
	private static @Nullable BiConsumer<Entity, Vec3> onDrip;
	/** (Jaymo's Powers) Blood with nowhere to go pools on the ground under here. */
	private static @Nullable BiConsumer<Entity, Vec3> onSpill;
	/** (Jaymo's Powers) The head comes off here. */
	private static @Nullable BiConsumer<Entity, Vec3> onHead;

	private Hanging() {
	}

	public static void setOnDrip(BiConsumer<Entity, Vec3> hook) {
		onDrip = hook;
	}

	public static void setOnSpill(BiConsumer<Entity, Vec3> hook) {
		onSpill = hook;
	}

	public static void setOnHead(BiConsumer<Entity, Vec3> hook) {
		onHead = hook;
	}

	/** Whether {@code corpse} can go on a hook at all: an animal's body that bleeds (not a fish, nor a machine). */
	static boolean hangable(CorpseEntity corpse) {
		return Butchery.on() && corpse.kind() == CorpseKind.ANIMAL && !corpse.isFish() && !corpse.isMachine() && !corpse.isHeavy();
	}

	/**
	 * Andy: "bodies should be hung so vampires that are squeamish can drain blood instead of directly feeding. it also makes
	 * for a good deterrent". A person's body (a player's, a villager's, a raider's, a zombie's: anything on two legs that
	 * isn't bare bones or a machine) hangs by its feet too. It's only bled ({@link #bleedPerson}), never butchered.
	 */
	static boolean hangsAsPerson(CorpseEntity corpse) {
		return (corpse.kind() == CorpseKind.PLAYER || corpse.kind() == CorpseKind.OTHER || corpse.kind() == CorpseKind.ZOMBIE)
			&& corpse.rigShape() == RagdollRig.Shape.HUMANOID && !corpse.isMachine() && !corpse.isHeavy();
	}

	/** (For Jaymo's Powers, by reflection: the holds of the Wroth.) Whether {@code corpse} can be hung and bled at all; never a player's, which has their things on it. */
	public static boolean canHang(CorpseEntity corpse) {
		return corpse.kind() != CorpseKind.PLAYER && (hangable(corpse) || Butchery.on() && hangsAsPerson(corpse));
	}

	/**
	 * (For Jaymo's Powers, by reflection: the holds of the Wroth.) Somebody who isn't a player hangs {@code corpse} on the hook at
	 * {@code hook} and opens its throat there. False if it won't hang.
	 */
	public static boolean drain(ServerLevel level, CorpseEntity corpse, BlockPos hook) {
		if (corpse.isRemoved() || corpse.strung() != null || !canHang(corpse) || !Butchery.isHook(level.getBlockState(hook))) {
			return false;
		}
		corpse.hangOn(hook);
		level.playSound(null, hook, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		if (corpse.butcherStage() == FRESH) {
			startBleeding(corpse, level, null, ItemStack.EMPTY);
		}
		return true;
	}

	/** {@code player} hangs {@code corpse} (carried or dragged) on the hook at {@code hook}. */
	public static boolean hang(CorpseEntity corpse, Player player, BlockPos hook) {
		if (!Butchery.on()) {
			// (Vanilla+: no butchering, nothing hangs)
			return false;
		}
		if (corpse.strung() != null || !hangable(corpse) && !hangsAsPerson(corpse)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.wont_hang"));
			return false;
		}
		if (!(corpse.level() instanceof ServerLevel level)) {
			return false;
		}
		corpse.hangOn(hook);
		level.playSound(null, hook, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1.0F, 0.8F);
		player.sendOverlayMessage(Component.translatable(corpse.butcherStage() == FRESH ? "message.jaymoskitchen.hook.hung"
			: "message.jaymoskitchen.hook.hung_again"));
		return true;
	}

	/**
	 * The meat hook a right-click with a carcass in hand meant: the one clicked, or (a hook is thin, and easy to miss
	 * looking up at it) the nearest one right by the click. Null for none, or a click on a butcher block.
	 */
	public static @Nullable BlockPos hookAt(Level level, BlockPos clicked, Vec3 hit) {
		if (!Butchery.on()) {
			return null;
		}
		BlockState state = level.getBlockState(clicked);
		if (Butchery.isHook(state)) {
			return clicked;
		}
		if (Corpses.isButcherBlock(state)) {
			return null;
		}
		BlockPos best = null;
		double bestDist = HOOK_SLACK * HOOK_SLACK;
		for (BlockPos pos : BlockPos.betweenClosed(clicked.offset(-1, -1, -1), clicked.offset(1, 1, 1))) {
			double dist = Vec3.atCenterOf(pos).distanceToSqr(hit);
			if (dist <= bestDist && Butchery.isHook(level.getBlockState(pos))) {
				best = pos.immutable();
				bestDist = dist;
			}
		}
		return best;
	}

	/** Where the hook holds the legs. */
	static Vec3 holdPoint(BlockPos hook) {
		return new Vec3(hook.getX() + 0.5, hook.getY() + MeatHookBlock.HOLD_AT, hook.getZ() + 0.5);
	}

	/** The points the hook holds it by: both hind legs (both feet, a snake's tail tip, a box's two bottom corners). */
	static int[] held(RagdollRig rig) {
		return switch (rig.shape) {
			case QUADRUPED -> new int[] {RagdollRig.BR_FOOT, RagdollRig.BL_FOOT};
			case HUMANOID -> new int[] {RagdollRig.R_FOOT, RagdollRig.L_FOOT};
			case BOX -> new int[] {RagdollRig.BOTTOM_RIGHT, RagdollRig.BOTTOM_LEFT};
			case CHAIN -> new int[] {rig.tailTip()};
		};
	}

	/** Server, each tick it hangs: held at the hook (let fall if the hook's gone), and bleeding if it's being bled. */
	static void tick(CorpseEntity corpse, ServerLevel level, RagdollBody body) {
		BlockPos hook = corpse.hook();
		if (hook == null) {
			return;
		}
		if (corpse.tickCount % 10 == 0 && !Butchery.isHook(level.getBlockState(hook))) {
			corpse.unhook();
			return;
		}
		Vec3 at = holdPoint(hook);
		int[] points = held(body.rig);
		for (int i = 0; i < points.length; i++) {
			// (the two legs a hair apart on the hook, so it hangs square)
			double side = points.length > 1 ? (i == 0 ? 0.06 : -0.06) : 0.0;
			body.grip(i, points[i], at.x + side, at.y, at.z);
		}
		if (corpse.butcherStage() == BLEEDING) {
			bleed(corpse, level, lowest(body));
		}
	}

	/**
	 * Server, each tick a carcass too big to hang is bled where it lies. (0.5.70) From its throat, beside the body: it
	 * bled from inside its middle, so the drops and the pool were all hidden under it.
	 */
	static void tickGround(CorpseEntity corpse, ServerLevel level) {
		if (corpse.butcherStage() == BLEEDING) {
			bleed(corpse, level, corpse.throatPoint());
		}
	}

	/**
	 * Its lowest point (its head, hanging): where the blood drips from. (0.5.70) The bottom of that part, not its middle,
	 * so the drops start outside the body.
	 */
	private static Vec3 lowest(RagdollBody body) {
		int low = 0;
		for (int i = 1; i < body.y.length; i++) {
			if (body.y[i] - body.rig.radius[i] < body.y[low] - body.rig.radius[low]) {
				low = i;
			}
		}
		return new Vec3(body.x[low], body.y[low] - body.rig.radius[low], body.z[low]);
	}

	/** One tick of bleeding: drops, the blood into a grate or onto the ground, and done when it's drained. */
	private static void bleed(CorpseEntity corpse, ServerLevel level, Vec3 from) {
		int total = corpse.bleedTotal();
		int left = corpse.bleedLeft() - 1;
		corpse.setBleedLeft(left);
		if (corpse.tickCount % DRIP_EVERY == 0) {
			if (onDrip != null) {
				onDrip.accept(corpse, from);
			} else {
				com.jaymoskitchen.KitchenBlood.send(level, corpse, from.x, from.y - 0.1, from.z, 1, 0.03, 0.0, 0.03, 0.0);
			}
		}
		// the blood that's come out by now, in grate levels, against what's been put somewhere already
		int blood = bloodIn(corpse);
		int out = total <= 0 ? 0 : Math.round((float) (total - Math.max(0, left)) / total * blood / Butchery.MB_PER_LEVEL);
		int pour = out - corpse.bloodPoured();
		if (pour > 0) {
			corpse.setBloodPoured(out);
			BlockPos grate = Butchery.grateUnder(level, from, GRATE_DEPTH);
			int spilt = grate == null ? pour : Butchery.pour(level, grate, pour);
			if (grate != null && spilt < pour) {
				level.playSound(null, grate, SoundEvents.HONEY_BLOCK_STEP, SoundSource.BLOCKS, 0.5F, 0.5F);
			}
			corpse.addSpilt(spilt);
		}
		if (corpse.spilt() > 0 && corpse.tickCount % SPILL_EVERY == 0) {
			corpse.addSpilt(-1);
			if (onSpill != null) {
				onSpill.accept(corpse, from);
			}
		}
		if (left <= 0) {
			corpse.setButcherStage(DRAINED);
			level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.POINTED_DRIPSTONE_DRIP_WATER, SoundSource.NEUTRAL, 1.0F, 0.6F);
			if (corpse.tooBigToLift() && corpse.hook() == null && !corpse.onTable()) {
				// bled where it lies: the proper job's extras go on it, and it's cut up there as before
				corpse.addLoot(corpse.blockExtras());
			}
		}
	}

	/** How much blood is in it (millibuckets). */
	static int bloodIn(CorpseEntity corpse) {
		return corpse.tooBigToLift() ? BLOOD_BIG : corpse.oneHanded() ? BLOOD_SMALL : BLOOD;
	}

	private static int bleedTicks(CorpseEntity corpse) {
		return corpse.tooBigToLift() ? BLEED_BIG : corpse.oneHanded() ? BLEED_SMALL : BLEED_TICKS;
	}

	/**
	 * A right-click on {@code corpse} with {@code held}: its next step, if this is a hung carcass (or one that's been
	 * started on: bled, being bled, or one too big to lift held a cleaver on). Null: none of this, it's used as before.
	 */
	static @Nullable InteractionResult use(CorpseEntity corpse, ServerLevel level, Player player, ItemStack held) {
		if (!Butchery.on()) {
			return null;
		}
		boolean hung = corpse.hook() != null;
		int stage = corpse.butcherStage();
		boolean cleaver = held.is(Butchery.CLEAVERS), knife = held.is(Butchery.SKINNING_KNIVES);
		if (skill(player) < 1) {
			// never learned the hook's work: it's the butcher block (or a rough job where it lies) for them
			if (hung && (cleaver || knife)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.unskilled"));
				return InteractionResult.SUCCESS_SERVER;
			}
			return null;
		}
		// Andy's Butchery pick (bu-table, ideas only): laid on a butcher block, it's worked a step at a time as on the hook
		// (bled there, head, skin, guts, cuts); an axe on the block still chops it up in one go, as ever
		boolean table = !hung && hangable(corpse) && corpse.onTable();
		if (!hung && !table) {
			if (stage == BLEEDING) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.draining", (corpse.bleedLeft() + 19) / 20));
				return InteractionResult.SUCCESS_SERVER;
			}
			if (stage == FRESH && cleaver && corpse.tooBigToLift() && !player.isShiftKeyDown() && hangable(corpse)) {
				// too big to hang (or not hung): bled where it lies
				startBleeding(corpse, level, player, held);
				return InteractionResult.SUCCESS_SERVER;
			}
			if (stage < DRAINED || corpse.tooBigToLift() || !(cleaver || knife)) {
				return null;
			}
		}
		if (!cleaver && !knife) {
			if (table) {
				// (on the table anything else, an axe above all, is the old way)
				return null;
			}
			player.sendOverlayMessage(Component.translatable(stage == FRESH ? "message.jaymoskitchen.hook.need_cleaver_bleed"
				: "message.jaymoskitchen.hook.need_tools"));
			return InteractionResult.SUCCESS_SERVER;
		}
		switch (stage) {
			case FRESH -> {
				if (!cleaver) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.need_cleaver_bleed"));
					return InteractionResult.SUCCESS_SERVER;
				}
				startBleeding(corpse, level, player, held);
				return InteractionResult.SUCCESS_SERVER;
			}
			case BLEEDING -> {
				player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.draining", (corpse.bleedLeft() + 19) / 20));
				return InteractionResult.SUCCESS_SERVER;
			}
			case DRAINED -> {
				if (hasHead(corpse)) {
					if (!cleaver) {
						player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.need_cleaver_head"));
						return InteractionResult.SUCCESS_SERVER;
					}
					takeHead(corpse, level, player, held, dropper(corpse, level));
					return InteractionResult.SUCCESS_SERVER;
				}
				corpse.setButcherStage(HEADLESS);
				return use(corpse, level, player, held);
			}
			case HEADLESS -> {
				if (hasSkin(corpse)) {
					if (!knife) {
						player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.need_knife"));
						return InteractionResult.SUCCESS_SERVER;
					}
					skin(corpse, level, player, held, skill(player), dropper(corpse, level));
					return InteractionResult.SUCCESS_SERVER;
				}
				corpse.setButcherStage(SKINNED);
				return use(corpse, level, player, held);
			}
			default -> {
				if (stage == SKINNED && !corpse.gutted()) {
					if (!knife) {
						player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.need_knife_gut"));
						return InteractionResult.SUCCESS_SERVER;
					}
					// held, in strokes (a body already part-gutted in the field goes on from there)
					return Gutting.work(corpse, level, player, held);
				}
				if (!cleaver) {
					player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.need_cleaver_cut"));
					return InteractionResult.SUCCESS_SERVER;
				}
				cut(corpse, level, player, held, dropper(corpse, level));
				return InteractionResult.SUCCESS_SERVER;
			}
		}
	}

	/**
	 * A right-click with a blade (a cleaver or a skinning knife) on a person's body hung on a hook: opened at the throat,
	 * it drains into a grate under it like a carcass (bottled from there), and that's all. Null: not that.
	 */
	static @Nullable InteractionResult bleedPerson(CorpseEntity corpse, ServerLevel level, Player player, ItemStack held) {
		if (!Butchery.on() || corpse.hook() == null || corpse.kind() == CorpseKind.ANIMAL || !hangsAsPerson(corpse)
			|| !held.is(Butchery.CLEAVERS) && !held.is(Butchery.SKINNING_KNIVES)) {
			return null;
		}
		switch (corpse.butcherStage()) {
			case FRESH -> startBleeding(corpse, level, player, held);
			case BLEEDING -> player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.draining", (corpse.bleedLeft() + 19) / 20));
			default -> player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.body_drained"));
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	private static void startBleeding(CorpseEntity corpse, ServerLevel level, @Nullable Player player, ItemStack tool) {
		corpse.settleYield();
		wear(tool, player);
		int ticks = bleedTicks(corpse);
		corpse.startBleeding(ticks);
		corpse.jolt(true);
		level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.AXE_STRIP.value(), SoundSource.NEUTRAL, 0.8F, 1.4F);
		level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.NEUTRAL, 0.7F, 0.6F);
		if (player == null) {
			return;
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskitchen.hook.bleeding", (ticks + 19) / 20,
			Butchery.grateUnder(level, corpse.position(), GRATE_DEPTH + 3) == null ? Component.translatable("message.jaymoskitchen.hook.no_grate")
				: Component.empty()));
	}

	/** Whether it still has a head to take (a four-legged or two-legged body that hasn't lost it). */
	static boolean hasHead(CorpseEntity corpse) {
		RagdollRig.Shape shape = corpse.rigShape();
		return (shape == RagdollRig.Shape.QUADRUPED || shape == RagdollRig.Shape.HUMANOID) && (corpse.missing() & 1) == 0;
	}

	private static void takeHead(CorpseEntity corpse, ServerLevel level, @Nullable Player player, ItemStack tool, Consumer<ItemStack> drop) {
		wear(tool, player);
		Vec3 at = corpse.headPoint();
		corpse.setMissing(corpse.missing() | 1);
		corpse.setButcherStage(HEADLESS);
		corpse.jolt(true);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.AXE_STRIP.value(), SoundSource.NEUTRAL, 1.0F, 0.7F);
		level.playSound(null, at.x, at.y, at.z, SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 0.7F, 0.6F);
		if (onHead != null) {
			onHead.accept(corpse, at);
		}
		tell(player, Component.translatable("message.jaymoskitchen.hook.head_off"));
	}

	static boolean hasSkin(CorpseEntity corpse) {
		for (ItemStack stack : corpse.lootView()) {
			if (stack.is(Butchery.SKINS)) {
				return true;
			}
		}
		return false;
	}

	private static void skin(CorpseEntity corpse, ServerLevel level, @Nullable Player player, ItemStack tool, int rank, Consumer<ItemStack> drop) {
		corpse.settleYield();
		int strokes = Math.max(1, SKIN_STROKES + (corpse.oneHanded() ? -1 : corpse.tooBigToLift() ? SKIN_STROKES_BIG : 0)
			+ (tool.is(POOR_KNIVES) ? SKIN_STROKES_POOR : 0) - (rank - 1));
		wear(tool, player);
		int made = corpse.addSkinStroke();
		if (made < strokes) {
			// the skin comes away a pull at a time
			corpse.jolt(false);
			level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.6F, 1.0F + made * 0.1F);
			level.sendParticles(ParticleTypes.CRIT, corpse.getX(), corpse.getY() + 0.3, corpse.getZ(), 2, 0.3, 0.3, 0.3, 0.05);
			tell(player, Component.translatable("message.jaymoskitchen.hook.skinning", made, strokes));
			return;
		}
		List<ItemStack> skins = corpse.takeLoot(stack -> stack.is(Butchery.SKINS));
		// (or skinned on a butcher block, done as properly)
		boolean prime = corpse.hook() != null || corpse.onTable();
		for (ItemStack skin : skins) {
			if (prime && skin.getMaxStackSize() > 1) {
				// hung and skinned with a knife, it comes off whole: a prime skin, one more than a rough job gets
				skin.grow(PRIME_EXTRA);
			}
			drop.accept(skin);
		}
		// and the trimmings, for mending leather
		drop.accept(new ItemStack(Butchery.LEATHER_SCRAPS, 1 + level.getRandom().nextInt(SCRAPS_MORE + 1)));
		corpse.setButcherStage(SKINNED);
		corpse.addDressed(CorpseEntity.DRESSED_SKINNED);
		// (and the butcher's hands are bloody: enough to write with)
		com.jaymoskitchen.blood.BloodWriting.bloodyHands(player, com.jaymoskitchen.KitchenBlood.of(corpse));
		corpse.jolt(false);
		level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.8F, 0.8F);
		level.sendParticles(ParticleTypes.CRIT, corpse.getX(), corpse.getY() + 0.3, corpse.getZ(), 6, 0.3, 0.3, 0.3, 0.05);
		tell(player, Component.translatable("message.jaymoskitchen.hook.skinned"));
	}

	/** Opened and emptied before the cuts: its offal. */
	private static void gut(CorpseEntity corpse, ServerLevel level, @Nullable Player player, ItemStack tool, Consumer<ItemStack> drop) {
		wear(tool, player);
		drop.accept(new ItemStack(Butchery.OFFAL, corpse.oneHanded() ? OFFAL_SMALL : corpse.tooBigToLift() ? OFFAL_BIG : OFFAL));
		// and the organs of its kind (Organs)
		for (net.minecraft.world.item.Item organ : Gutting.organs(corpse)) {
			drop.accept(new ItemStack(organ));
		}
		corpse.setGutted();
		com.jaymoskitchen.blood.BloodWriting.bloodyHands(player, com.jaymoskitchen.KitchenBlood.of(corpse));
		corpse.jolt(false);
		level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.SLIME_SQUISH, SoundSource.NEUTRAL, 0.8F, 0.7F);
		tell(player, Component.translatable("message.jaymoskitchen.hook.gutted"));
	}

	private static void cut(CorpseEntity corpse, ServerLevel level, @Nullable Player player, ItemStack tool, Consumer<ItemStack> drop) {
		corpse.settleYield();
		wear(tool, player);
		int done = corpse.butcherStage() - SKINNED;
		if (done == 0) {
			// done properly, hung and bled: what a butcher table gets out of it too
			corpse.addLoot(corpse.blockExtras());
			// (Kitchen 0.5.57) and what other mods add for this butcher
			int more = 0;
			// (blessings and perks are a player's: a villager butcher gets the table's extras once)
			for (ToIntFunction<Player> extra : player != null ? EXTRA_CUTS : List.<ToIntFunction<Player>>of()) {
				more += extra.applyAsInt(player);
			}
			for (int i = 0; i < more; i++) {
				corpse.addLoot(corpse.blockExtras());
			}
		}
		int cutsLeft = CUTS - done;
		corpse.jolt(true);
		level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.AXE_STRIP.value(), SoundSource.NEUTRAL, 0.9F,
			0.8F + done * 0.1F);
		level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.NEUTRAL, 0.6F, 0.7F);
		if (cutsLeft <= 1) {
			for (ItemStack stack : corpse.takeLoot(stack -> true)) {
				drop.accept(stack);
			}
			// (a player's body: what they carried falls out too)
			for (ItemStack stack : corpse.takeHotbar()) {
				drop.accept(stack);
			}
			drop.accept(new ItemStack(Items.BONE, 1 + level.getRandom().nextInt(BONES_MORE + 1)));
			if (!corpse.oneHanded() && com.jaymoskitchen.tanning.Tanning.ANIMAL_FAT != null) {
				// the fat cut away along the way (for tallow, and the tanner)
				drop.accept(new ItemStack(com.jaymoskitchen.tanning.Tanning.ANIMAL_FAT, 1 + level.getRandom().nextInt(FAT_MORE + 1)));
			}
			// (a practised hand also pulls the sinew)
			ItemStack sinew = Sinew.roll(corpse.sourceType(), level.getRandom());
			if (!sinew.isEmpty()) {
				drop.accept(sinew);
			}
			level.sendParticles(ParticleTypes.CRIT, corpse.getX(), corpse.getY() + 0.3, corpse.getZ(), 20, 0.4, 0.3, 0.4, 0.2);
			level.playSound(null, corpse.getX(), corpse.getY(), corpse.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.NEUTRAL, 1.0F, 1.0F);
			tell(player, Component.translatable("message.jaymoskitchen.hook.done"));
			for (BiConsumer<Player, Entity> listener : player != null ? ON_DONE : List.<BiConsumer<Player, Entity>>of()) {
				listener.accept(player, corpse);
			}
			CharredBones.butchered(level, corpse);
			return;
		}
		int pieces = (corpse.piecesLeft() + cutsLeft - 1) / cutsLeft;
		List<ItemStack> out = new ArrayList<>();
		for (int i = 0; i < pieces; i++) {
			ItemStack piece = corpse.nextPiece();
			if (piece.isEmpty()) {
				break;
			}
			out.add(piece);
		}
		for (ItemStack piece : out) {
			drop.accept(piece);
		}
		corpse.setButcherStage(corpse.butcherStage() + 1);
		tell(player, Component.translatable("message.jaymoskitchen.hook.cut", done + 1, CUTS));
	}

	/**
	 * A villager butcher's next step on a carcass hung on a hook ({@link Butchers}' own work for the town): the same steps a
	 * player takes, with no tool worn and no words, what comes off it handed to {@code drop}. {@code rank} is their skill
	 * as a player's ranks count it. False once there's nothing left to do (it's gone after the last cut).
	 */
	static boolean dressStep(CorpseEntity corpse, ServerLevel level, int rank, Consumer<ItemStack> drop) {
		if (corpse.isRemoved()) {
			return false;
		}
		ItemStack tool = ItemStack.EMPTY;
		switch (corpse.butcherStage()) {
			case FRESH -> startBleeding(corpse, level, null, tool);
			case BLEEDING -> {
				// (draining: nothing to do but wait)
			}
			case DRAINED -> {
				if (hasHead(corpse)) {
					takeHead(corpse, level, null, tool, drop);
				} else {
					corpse.setButcherStage(HEADLESS);
					return dressStep(corpse, level, rank, drop);
				}
			}
			case HEADLESS -> {
				if (hasSkin(corpse)) {
					skin(corpse, level, null, tool, rank, drop);
				} else {
					corpse.setButcherStage(SKINNED);
					return dressStep(corpse, level, rank, drop);
				}
			}
			default -> {
				if (corpse.butcherStage() == SKINNED && !corpse.gutted()) {
					gut(corpse, level, null, tool, drop);
				} else {
					cut(corpse, level, null, tool, drop);
				}
			}
		}
		return !corpse.isRemoved();
	}

	/** Whether the next step on {@code corpse} is a skinning knife's (the skin, the guts), not a cleaver's. */
	static boolean knifeNext(CorpseEntity corpse) {
		int stage = corpse.butcherStage();
		return stage == HEADLESS && hasSkin(corpse) || stage == SKINNED && !corpse.gutted();
	}

	private static Consumer<ItemStack> dropper(CorpseEntity corpse, ServerLevel level) {
		return stack -> corpse.spawnAtLocation(level, stack, 0.3F);
	}

	private static void wear(ItemStack tool, @Nullable Player player) {
		if (player != null) {
			tool.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
		}
	}

	private static void tell(@Nullable Player player, Component message) {
		if (player != null) {
			player.sendOverlayMessage(message);
		}
	}
}
