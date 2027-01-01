package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.ArcaneExtras;
import com.jaymoskingdoms.player.skills.AttributePractice;
import com.jaymoskingdoms.player.skills.ClassCasters;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.night.undead.Reaper;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.Paths;
import com.jaymoskingdoms.player.skills.Skills;
import com.jaymoskingdoms.player.skills.Stats;
import com.mojang.serialization.Codec;
import java.util.Map;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/**
 * (0.7.212) Mana and attunement. Andy (2026-10-26): "some kind of attunement system, adding mana for users that either
 * spawn as wizards or sorcerers, or find an amethyst deposit, this imbues the user with mana overloading them and their
 * field of view with a blue hue, then dissipating. mana is displayed as the glowing ki that z fighters had previously. now
 * it is only visible by those who are ALSO attuned. same goes for some of their abilities. the glow is more faint than
 * before, and intensifies with the user's mana. upon unlocking it becomes another bar in the attributes tree. This allows
 * non wizards and sorcerers to use spells, but only after some acquisition, and they will never be as strong as a natural
 * sorcerer or learned wizard."
 * <ul>
 * <li><b>Attuned:</b> a Mage or a Sorcerer the moment they take the class (a <i>natural</i>); anyone else with the knack
 * for it ({@link #apt}: Andy, 2026-11-22, "Only 30% of players and MCA can get it from amethyst and now they have to either
 * punch it in the world or have it enter their inventory") who strikes amethyst in the world or carries it
 * ({@link #AMETHYST_ITEMS}); an MCA villager with the knack carrying it ({@link ManaFolk}). Attunement overloads them: their mana fills to
 * {@link #OVERLOAD} times its most, their sight goes blue (the client's {@code ManaClient}), and the extra bleeds away.</li>
 * <li><b>Mana:</b> casting costs it ({@link #COST}, {@link #spend}); it comes back by itself. A natural holds
 * {@link #NATURAL_MAX} and gets it back faster; one who found it holds {@link #FOUND_MAX}. The Arcana attribute
 * ({@link Stats.Stat#ARCANA}, shown only to the attuned) raises both.</li>
 * <li><b>Seen by the attuned only:</b> a faint glow round the attuned, brighter the fuller their mana ({@link #GLOW}), and
 * the quiet signs of their magic ({@link #sendSeen}): an imbued blade's trail, Lifebloom's threads.</li>
 * <li><b>Spells for the rest:</b> an attuned player who isn't a Mage or Sorcerer learns a scroll's spell by reading it
 * and casts it from a staff, as hard as a scroll ({@link Spellcraft#ATTUNED_POWER}), never as hard as a Mage.</li>
 * </ul>
 * (0.7.244) Andy: "court wizards and clerics should have to be attuned as well. meaning other magic users can see their
 * glow, and know their power level from the intensity of the glow ... amethyst should be now crushable for mana. add a type
 * of mana sickness for punishing over zealous casters ... Arcana increases that minimum, so you now glow for others the most
 * dim at your weakest. A mana infused wand ... mana can be regenerated using meditation from the survival tree. when
 * casting a spell the aura should ripple, indicating the caster's intent."
 * <ul>
 * <li><b>Power:</b> every attuned being has a {@link #POWER} (1-{@link #MAX_POWER}), synced to all: a player's from their
 * most mana (so Arcana raises it), the casting folk's from what they are ({@link ManaFolk}). The glow never sinks below
 * what their power shows; the attuned read a stranger's strength from it.</li>
 * <li><b>Amethyst:</b> an attuned player crushes a shard in their fist (use it) for {@link #CRUSH_MANA}, even past full; what
 * goes past full strains them ({@link ManaSickness}).</li>
 * <li><b>Meditation</b> (Jaymo's Powers' Meditate key, opened in Survival): mana comes back {@link #MEDITATE_REGEN} times as
 * fast, by rank, and strain eases faster.</li>
 * <li><b>Intent:</b> every cast ripples the caster's aura ({@link #RIPPLE}), coloured by what it's for: harm, healing,
 * warding, or will (summoning, knowing, moving mana).</li>
 * <li>Mana sickness ({@link ManaSickness}), alchemy's vis and corruption ({@link ManaAlchemy}), the mana wand
 * ({@link ManaWand}).</li>
 * </ul>
 */
public final class Mana {
	/**
	 * The most mana a natural (Mage, Sorcerer) and one who found it hold, and what each Arcana point adds. (0.7.540) Arcana
	 * runs 0-100 now ({@link Stats#MAX}): a point is a tenth of an old one, and a full 100 gives half again the old full 10.
	 */
	public static final float NATURAL_MAX = 100.0F, FOUND_MAX = 50.0F, NATURAL_PER_POINT = 1.5F, FOUND_PER_POINT = 0.75F;
	/** Mana back per second, a natural's and a finder's, and what each Arcana point adds. */
	public static final float NATURAL_REGEN = 2.0F, FOUND_REGEN = 1.0F, REGEN_PER_POINT = 0.0225F;
	/** Attunement fills mana to this share of its most; over the most it bleeds away this much a second. */
	static final float OVERLOAD = 1.5F, SPILL = 3.0F;
	/** How long the blue overload lasts on screen and in the glow (ticks). */
	public static final int OVERLOAD_TICKS = 200;
	/** How often an amethyst carried is looked for (ticks). */
	static final int AMETHYST_EVERY = 40;
	/** (Andy, 2026-11-22) The share of players and folk who can be attuned by amethyst at all ({@link #apt}). */
	static final int APT_PERCENT = 30;
	/** Amethyst that attunes the apt when carried, and the blocks that do when struck. */
	static final java.util.Set<net.minecraft.world.item.Item> AMETHYST_ITEMS = java.util.Set.of(Items.AMETHYST_SHARD, Items.AMETHYST_BLOCK,
		Items.AMETHYST_CLUSTER, Items.LARGE_AMETHYST_BUD, Items.MEDIUM_AMETHYST_BUD, Items.SMALL_AMETHYST_BUD, Items.BUDDING_AMETHYST);
	static final java.util.Set<net.minecraft.world.level.block.Block> AMETHYST_BLOCKS = java.util.Set.of(Blocks.BUDDING_AMETHYST, Blocks.AMETHYST_BLOCK,
		Blocks.AMETHYST_CLUSTER, Blocks.LARGE_AMETHYST_BUD, Blocks.MEDIUM_AMETHYST_BUD, Blocks.SMALL_AMETHYST_BUD);
	/** How far off the attuned see another's magic (blocks). */
	static final double SEEN_RANGE = 48.0;
	/** The glow's steps (synced): 0 none ... {@code GLOW_STEPS} full. */
	public static final int GLOW_STEPS = 10;
	/** (0.7.244) A player's power: one step for every this much of their most mana (a finder 2, a fresh caster 4). */
	static final float MANA_PER_POWER = 25.0F;
	public static final int MAX_POWER = 10;
	/** (0.7.244) Mana from one amethyst shard crushed in the fist, and the wait between crushes (ticks). */
	static final float CRUSH_MANA = 10.0F;
	static final int CRUSH_COOLDOWN = 10;
	/** (0.7.244) Mana comes back this many times as fast while meditating, by Meditation rank (0-3). */
	static final float[] MEDITATE_REGEN = {1.0F, 3.0F, 4.0F, 5.0F};
	/** (0.7.244) A cast's intent, shown in the ripple of the caster's aura. */
	public static final int HARM = 0, HEAL = 1, WARD = 2, WILL = 3;

	/**
	 * What each spell costs: a staff cast (Mage or attuned) and the Sorcerer's keys. A scroll read once costs nothing: the
	 * magic is in the scroll.
	 */
	static final Map<String, Float> COST = Map.ofEntries(
		Map.entry("fire", 10.0F), Map.entry("arcane", 8.0F), Map.entry("warding", 30.0F), Map.entry("draining", 15.0F),
		Map.entry("raising", 40.0F), Map.entry("mending", 15.0F), Map.entry("sanctuary", 35.0F), Map.entry("restoration", 60.0F),
		// the Sorcerer's
		Map.entry("imbue", 20.0F), Map.entry("bolt", 8.0F), Map.entry("mend", 15.0F), Map.entry("renewal", 30.0F),
		Map.entry("rekindle", 40.0F),
		// (0.7.231) death's (blood's are paid in blood: Hemomancy.COST)
		Map.entry("blight", 15.0F), Map.entry("whispers", 5.0F), Map.entry("speak_with_dead", 12.0F), Map.entry("deaths_door", 50.0F), Map.entry("dominion", 40.0F), Map.entry("reap_a_soul", 25.0F), Map.entry("reap", 10.0F), Map.entry("raise", 30.0F),
		// (patch 6) lightning's
		Map.entry("bolt_step", 14.0F), Map.entry("storm_ring", 30.0F),
		// earth's, water's and air's (SorceryPicks)
		Map.entry("bulwark", 30.0F), Map.entry("tide_pearl", 20.0F), Map.entry("harrying_gale", 25.0F));

	/** (0.7.244) What each spell or key is for (the rest: harm). */
	static final Map<String, Integer> INTENT = Map.ofEntries(
		Map.entry("mending", HEAL), Map.entry("restoration", HEAL), Map.entry("mend", HEAL), Map.entry("renewal", HEAL),
		Map.entry("rekindle", HEAL), Map.entry("warding", WARD), Map.entry("sanctuary", WARD), Map.entry("deaths_door", WARD), Map.entry("bulwark", WARD),
		Map.entry("raising", WILL), Map.entry("raise", WILL), Map.entry("whispers", WILL), Map.entry("dominion", WILL), Map.entry("speak_with_dead", WILL));

	/** Whether a player is attuned. Saved, kept through death, synced to everyone (who sees whose glow). */
	public static final AttachmentType<Boolean> ATTUNED = AttachmentRegistry.create(JaymosKingdoms.id("attuned"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath().syncWith(ByteBufCodecs.BOOL, AttachmentSyncPredicate.all()));
	/** Their mana now. Saved, kept through death, synced to them (the K screen). */
	public static final AttachmentType<Float> MANA = AttachmentRegistry.create(JaymosKingdoms.id("mana"),
		builder -> builder.persistent(Codec.FLOAT).copyOnDeath().syncWith(ByteBufCodecs.FLOAT, AttachmentSyncPredicate.targetOnly()));
	/** How full their mana is, in {@link #GLOW_STEPS} (more than that: overloaded). Synced to everyone, for the glow. */
	public static final AttachmentType<Integer> GLOW = AttachmentRegistry.create(JaymosKingdoms.id("mana_glow"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** When they were last overloaded (game time). Synced to everyone: the blue sight, the flare of the glow. */
	public static final AttachmentType<Long> OVERLOADED = AttachmentRegistry.create(JaymosKingdoms.id("mana_overloaded"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/**
	 * (0.7.244) How strong an attuned being is (1-{@link #MAX_POWER}), shown in how bright their glow sits at its least.
	 * Saved (on folk), synced to everyone.
	 */
	public static final AttachmentType<Integer> POWER = AttachmentRegistry.create(JaymosKingdoms.id("mana_power"),
		builder -> builder.persistent(Codec.INT).syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.all()));
	/** (0.7.244) Their last cast: game time times 4, plus its intent ({@link #HARM}...). Synced to everyone, for the ripple. */
	public static final AttachmentType<Long> RIPPLE = AttachmentRegistry.create(JaymosKingdoms.id("mana_ripple"),
		builder -> builder.syncWith(ByteBufCodecs.VAR_LONG, AttachmentSyncPredicate.all()));

	/** The overload's blue motes. */
	public static final ParticleOptions MOTE = Fx.wisp(0x4C8DFF, 1.0F);

	private Mana() {
	}

	static void register() {
		ManaSickness.register();
		ManaFolk.register();
		ManaWand.register();
		MageWand.register();
		// (their attachments, registered as the classes load)
		JaymosKingdoms.LOGGER.debug("mana attachments: {} {}", ManaSickness.SICK, ManaAlchemy.ATTUNING);
		// (Andy, 2026-11-22) amethyst struck in the world attunes one with the knack for it
		net.fabricmc.fabric.api.event.player.AttackBlockCallback.EVENT.register((player, world, hand, pos, direction) -> {
			if (player instanceof ServerPlayer sp && !attuned(sp) && apt(sp) && !Necromancy.necromancer(sp) && !StoryGround.unseen(sp)
				&& AMETHYST_BLOCKS.contains(world.getBlockState(pos).getBlock())) {
				attune(sp);
			}
			return InteractionResult.PASS;
		});
		// (0.7.244) an amethyst shard crushed in the fist
		UseItemCallback.EVENT.register((player, world, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!stack.is(Items.AMETHYST_SHARD) || !attuned(player) || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp) {
				crush(sp, stack);
			}
			return InteractionResult.SUCCESS;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, access, environment) -> dispatcher.register(Commands.literal("kingdom")
			.then(Commands.literal("mana").requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
				.then(Commands.literal("attune").executes(c -> attuneCommand(c.getSource(), c.getSource().getPlayerOrException()))
					.then(Commands.argument("player", EntityArgument.player()).executes(c -> attuneCommand(c.getSource(), EntityArgument.getPlayer(c, "player")))))
				.then(Commands.literal("fill").executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					set(p, max(p));
					return 1;
				}))
				.then(Commands.literal("clear").executes(c -> {
					ServerPlayer p = c.getSource().getPlayerOrException();
					p.removeAttached(ATTUNED);
					p.removeAttached(MANA);
					p.removeAttached(GLOW);
					p.removeAttached(POWER);
					return 1;
				})))));
	}

	private static int attuneCommand(CommandSourceStack source, ServerPlayer player) {
		attune(player);
		source.sendSuccess(() -> Component.literal(player.getGameProfile().name() + " is attuned"), true);
		return 1;
	}

	// ---- who and how much -------------------------------------------------------------------------------------------

	public static boolean attuned(Entity entity) {
		return entity.getAttachedOrElse(ATTUNED, false);
	}

	/** The elemental powers (Jaymo's Powers' Smoke, Gravity and Cryokinesis): their holders can't see mana at all. */
	static final java.util.Set<String> ELEMENTAL = java.util.Set.of("smoke", "gravity", "cryo");

	/**
	 * Andy (2026-11-11): "elemental power users have the weakest ki auras and cannot view mana abilities or spirits because
	 * of the way their ki manifests". Their ki went to the element that found them and doesn't look for anything else, so
	 * whether they are attuned or read magic, no one's mana glow, wings, spirit or mage hands shows on their screen.
	 */
	public static boolean blindToMana(Player viewer) {
		// Set.of throws on a null lookup, and a player with no power has a null one
		String power = PowersCompat.power(viewer);
		return power != null && ELEMENTAL.contains(power);
	}

	/** Whether {@code viewer} sees others' mana and spirits: attuned or reading magic, and not an elemental power user. */
	public static boolean seesMana(Player viewer) {
		return (attuned(viewer) || ManaAlchemy.readsMagic(viewer)) && !blindToMana(viewer);
	}

	/**
	 * Andy (2026-11-14): "death sorcerers are NOT attuned. death magic is not ki, but it does draw on mana". A Death
	 * Sorcerer holds mana and casts from it as any Sorcerer does, but is never attuned: no flare, no glow for others to
	 * read, no sight of anyone else's mana or spirits, and an amethyst seam doesn't take. Whether {@code player} has mana
	 * of their own to spend: the attuned, and the Death Sorcerer.
	 */
	public static boolean hasMana(Player player) {
		return attuned(player) || Necromancy.necromancer(player);
	}

	/**
	 * Andy (2026-11-16): "only the attuned and death magicians should ever see the ki ghosts". Whether {@code viewer} sees
	 * the dead who linger (the ghost at a grave, a player out of their body or waiting in Limbo) and hears what they say:
	 * the attuned, and the Death Sorcerer, whose craft is the dead.
	 */
	public static boolean seesGhosts(Player viewer) {
		return attuned(viewer) || Necromancy.necromancer(viewer);
	}

	/** A natural: a Mage or Sorcerer with mana (attuned, or a Death Sorcerer's). */
	public static boolean natural(Player player) {
		return hasMana(player) && (Classes.is(player, PlayerClass.MAGE) || Classes.is(player, PlayerClass.SORCERER) || ClassCasters.natural(player));
	}

	public static float current(Player player) {
		return player.getAttachedOrElse(MANA, 0.0F);
	}

	/** The most mana {@code player} holds (0 without any, {@link #hasMana}). */
	public static float max(Player player) {
		if (!hasMana(player)) {
			return 0.0F;
		}
		int points = Stats.value(player, Stats.Stat.ARCANA);
		// (0.7.244) corruption eats into it
		return ((natural(player) ? NATURAL_MAX + NATURAL_PER_POINT * points : FOUND_MAX + FOUND_PER_POINT * points) + AttributePractice.arcanaMana(player)) * ManaAlchemy.left(player);
	}

	/** (0.7.244) How strong {@code entity}'s magic is (0 unattuned): a player's from their most mana, folk's as they are. */
	public static int power(LivingEntity entity) {
		if (!attuned(entity)) {
			return 0;
		}
		if (entity instanceof Player player) {
			return Math.clamp(Math.round(max(player) / MANA_PER_POWER), 1, MAX_POWER);
		}
		return entity.getAttachedOrElse(POWER, 1);
	}

	/** Mana back per second. */
	public static float regen(Player player) {
		if (!hasMana(player)) {
			return 0.0F;
		}
		return (natural(player) ? NATURAL_REGEN : FOUND_REGEN) + REGEN_PER_POINT * Stats.value(player, Stats.Stat.ARCANA) + AttributePractice.arcanaRegen(player);
	}

	/**
	 * Takes {@code cost} from {@code player}'s mana; false (and a word on the screen) if they haven't enough, or aren't
	 * attuned. Creative players cast for free.
	 */
	public static boolean spend(ServerPlayer player, float cost) {
		if (!afford(player, cost)) {
			return false;
		}
		take(player, cost);
		return true;
	}

	/** (0.7.244) Pays for {@code what} (a spell or a Sorcerer's key) and ripples the aura with its intent; false if they can't. */
	static boolean cast(ServerPlayer player, String what) {
		// (Hunter's Road 7) snuffed by Powers' magic snuffer: nothing is cast
		if (PowersCompat.snuffed(player)) {
			return false;
		}
		// (0.7.342) hushed by a Spellbreaker Blow (Will)
		if (Will.hushed(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.will.hushed").withStyle(ChatFormatting.DARK_AQUA));
			return false;
		}
		// (0.7.570) a Sorcerer's keys are paid from the reserve of their element first, when it holds enough (Absorption)
		if (Absorption.payKey(player, cost(what) * DivineBorn.spellCost(player, what))) {
			ripple(player, intent(what));
			return true;
		}
		// (0.7.262) healing magic is cheaper for the Divine-born
		if (!spend(player, cost(what) * DivineBorn.spellCost(player, what))) {
			return false;
		}
		ripple(player, intent(what));
		return true;
	}

	/**
	 * (0.7.245) Pays {@code cost} for something outside the spell lists (a spirit's move) and ripples the aura with
	 * {@code intent}; false (and a word on the screen) if they can't.
	 */
	public static boolean pay(ServerPlayer player, float cost, int intent) {
		if (!spend(player, cost)) {
			return false;
		}
		ripple(player, intent);
		return true;
	}

	/** (0.7.245) Takes {@code amount} from {@code player}'s mana with no ripple and no strain (a spirit's upkeep, a release). */
	public static void drain(ServerPlayer player, float amount) {
		if (!player.isCreative() && hasMana(player)) {
			set(player, current(player) - amount);
		}
	}

	/** (0.7.245) Whether {@code player} could pay {@code cost} now, quietly (no word on the screen). */
	public static boolean canPay(ServerPlayer player, float cost) {
		return player.isCreative() || hasMana(player) && !ManaSickness.burntOut(player) && current(player) >= price(player, cost);
	}

	/** (0.7.244) What a cast at this {@code cost} really takes from {@code player}: dearer sick, or near the corrupt. */
	static float price(ServerPlayer player, float cost) {
		return cost * ManaSickness.costTimes(player) * ManaAlchemy.smother(player) * Paths.manaFactor(player) * Reaper.costTimes(player);
	}

	/** Whether {@code player} has {@code cost} to spend (a word on the screen if not). Creative players always have. */
	static boolean afford(ServerPlayer player, float cost) {
		if (player.isCreative()) {
			return true;
		}
		if (!hasMana(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mana.unattuned").withStyle(ChatFormatting.BLUE));
			return false;
		}
		if (ManaSickness.burntOut(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mana.burnt_out").withStyle(ChatFormatting.DARK_AQUA));
			return false;
		}
		float now = current(player), price = price(player, cost);
		if (now < price) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mana.low", Math.round(now), Math.round(price)).withStyle(ChatFormatting.BLUE));
			return false;
		}
		return true;
	}

	/** Takes {@code cost} (what {@link #afford} said they had). */
	static void take(ServerPlayer player, float cost) {
		if (!player.isCreative()) {
			float price = price(player, cost);
			AttributePractice.spentMana(player, price);
			if (ManaAlchemy.smother(player) > 1.0F) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mana.smothered").withStyle(ChatFormatting.DARK_PURPLE));
			}
			set(player, current(player) - price);
			// (0.7.245) casting while the spirit stirs in its sleep wakes it sooner
			com.jaymoskingdoms.spirits.SpiritSickness.pushed(player, price);
			// (0.7.244) every cast strains: cast too much too fast and it makes you sick
			ManaSickness.strain(player, price);
		}
	}

	/**
	 * (0.7.244) Mana poured into {@code player} from outside (amethyst, a wand), up to {@link #OVERLOAD} times their most;
	 * what goes past full strains them. How much went in.
	 */
	public static float give(ServerPlayer player, float amount) {
		float max = max(player), now = current(player);
		float in = Math.max(0.0F, Math.min(amount, max * OVERLOAD - now));
		if (in <= 0.0F) {
			return 0.0F;
		}
		set(player, now + in);
		float over = Math.min(in, now + in - max);
		if (over > 0.0F) {
			ManaSickness.strain(player, over);
		}
		return in;
	}

	/** (0.7.244) What {@code what} (a spell, a key, an element) is for. */
	static int intent(String what) {
		// the water, earth and air arts and the element staves' spells (ElementArts)
		int art = ElementArts.intent(what);
		if (art >= 0 && !INTENT.containsKey(what)) {
			return art;
		}
		if (MageSchools.intent(what) >= 0) {
			return MageSchools.intent(what);
		}
		return INTENT.getOrDefault(what, NewSpells.INTENT.getOrDefault(what, HARM));
	}

	/** (0.7.244) {@code caster}'s aura ripples with a cast's {@code intent} (once a tick; only the attuned have an aura). */
	public static void ripple(LivingEntity caster, int intent) {
		if (!(caster.level() instanceof ServerLevel level)) {
			return;
		}
		if (!(caster instanceof Player)) {
			ManaFolk.attuneIfMagic(caster);
		}
		if (!attuned(caster)) {
			return;
		}
		long stamp = level.getGameTime() * 4L + intent;
		Long last = caster.getAttached(RIPPLE);
		if (last == null || last / 4L != level.getGameTime()) {
			caster.setAttached(RIPPLE, stamp);
		}
	}

	/** (0.7.244) An amethyst shard crushed in the fist: mana, a chime, violet dust. */
	private static void crush(ServerPlayer player, ItemStack stack) {
		if (player.getCooldowns().isOnCooldown(stack)) {
			return;
		}
		float in = player.isCreative() ? CRUSH_MANA : give(player, CRUSH_MANA);
		if (in <= 0.0F) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.mana.brimming").withStyle(ChatFormatting.BLUE));
			return;
		}
		if (!player.isCreative()) {
			stack.shrink(1);
		}
		player.getCooldowns().addCooldown(stack, CRUSH_COOLDOWN);
		player.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
		ServerLevel level = (ServerLevel)player.level();
		net.minecraft.world.phys.Vec3 hand = player.getEyePosition().add(player.getLookAngle().scale(0.5)).subtract(0.0, 0.3, 0.0);
		level.sendParticles(new net.minecraft.core.particles.ItemParticleOption(ParticleTypes.ITEM, Items.AMETHYST_SHARD), hand.x, hand.y, hand.z, 10,
			0.1, 0.1, 0.1, 0.05);
		sendSeen(level, MOTE, hand.x, hand.y, hand.z, 6, 0.15, 0.15, 0.15, 0.02);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_CLUSTER_BREAK, SoundSource.PLAYERS, 0.8F, 1.2F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0F, 0.8F);
	}

	/** The cost of {@code what} (a spell, or a Sorcerer's key: imbue, bolt, mend, renewal, rekindle). */
	static float cost(String what) {
		// the water, earth and air arts and the element staves' spells (ElementArts)
		float art = ElementArts.cost(what);
		if (art >= 0.0F && !COST.containsKey(what)) {
			return art;
		}
		if (!COST.containsKey(what) && MageSchools.cost(what) >= 0.0F) {
			return MageSchools.cost(what);
		}
		return COST.getOrDefault(what, NewSpells.COST.getOrDefault(what, 10.0F));
	}

	public static void set(ServerPlayer player, float mana) {
		player.setAttached(MANA, Math.max(0.0F, mana));
		glow(player);
	}

	/** Keeps the synced glow step in line with the mana. */
	private static void glow(ServerPlayer player) {
		float max = max(player);
		int step = max <= 0.0F ? 0 : Math.round(Math.min(OVERLOAD, current(player) / max) * GLOW_STEPS);
		if (player.getAttachedOrElse(GLOW, -1) != step) {
			player.setAttached(GLOW, step);
		}
		// (0.7.244) and their power, for how bright it sits at its least
		int power = power(player);
		if (player.getAttachedOrElse(POWER, -1) != power) {
			player.setAttached(POWER, power);
		}
	}

	// ---- attuning ---------------------------------------------------------------------------------------------------

	/** {@code player} is attuned now (again, if they were): overloaded with mana, their sight blue till it settles. */
	public static void attune(ServerPlayer player) {
		attune(player, null);
	}

	/** {@link #attune(ServerPlayer)}, telling a first-timer {@code how} (a message key) instead of the amethyst's song. */
	static void attune(ServerPlayer player, @org.jspecify.annotations.Nullable String how) {
		boolean first = !attuned(player);
		player.setAttached(ATTUNED, true);
		set(player, max(player) * OVERLOAD);
		ServerLevel level = (ServerLevel)player.level();
		player.setAttached(OVERLOADED, level.getGameTime());
		level.sendParticles(MOTE, player.getX(), player.getY() + 1.0, player.getZ(), 60, 0.5, 0.8, 0.5, 0.05);
		level.sendParticles(Fx.LIGHT, player.getX(), player.getY() + 1.0, player.getZ(), 20, 0.4, 0.6, 0.4, 0.08);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.2F, 0.7F);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.8F, 1.5F);
		if (first && !"".equals(how)) {
			// (0.7.477; "" for a quiet attuning, the ki's way)
			player.sendSystemMessage(Component.translatable(natural(player) ? "message.jaymoskingdoms.mana.attuned.natural"
				: how != null ? how : "message.jaymoskingdoms.mana.attuned").withStyle(ChatFormatting.AQUA));
		}
	}

	/**
	 * (0.7.477) Ki is the magic of this world (Andy's universe rules, from the Gemini handoff): a Z Fighter attunes the
	 * moment the power is theirs (learning to fly with it is still Mastery's), and a Wind Controller once their power
	 * wakes, their magic only ever worked through the wind ({@link Spellcraft}). Both quietly: no chat line, only the flare.
	 */
	static boolean kiAttunes(Player player) {
		String power = PowersCompat.power(player);
		return "zfighter".equals(power) || "wind".equals(power);
	}

	/** Every tick, for each player: a caster attuned, mana coming back (or bleeding off an overload), the amethyst felt. */
	public static void tick(ServerPlayer player) {
		long now = player.level().getGameTime();
		// (Andy 2026-11-14) a Death Sorcerer is never attuned: one who was (taken before this, or at a seam) is no longer,
		// but keeps the mana; a fresh one starts full
		boolean deathBound = Necromancy.necromancer(player);
		if (deathBound && attuned(player)) {
			player.removeAttached(ATTUNED);
			player.removeAttached(OVERLOADED);
		}
		if (deathBound && !player.hasAttached(MANA)) {
			set(player, max(player));
		}
		if (!attuned(player) && !deathBound) {
			// (0.7.247) never while a newcomer can't see it: the flare waits till they're out from the story's screens
			if (Classes.is(player, PlayerClass.MAGE) || Classes.is(player, PlayerClass.SORCERER) || ClassCasters.natural(player)) {
				if (!StoryGround.unseen(player)) {
					attune(player);
				}
			} else if ((now + player.getId()) % 20L == 0L && kiAttunes(player) && !StoryGround.unseen(player)) {
				attune(player, "");
			} else if ((now + player.getId()) % AMETHYST_EVERY == 0L && apt(player) && carriesAmethyst(player) && !StoryGround.unseen(player)) {
				attune(player);
			} else {
				// (0.7.244) or slowly, carrying alchemy's vis
				ManaAlchemy.unattunedTick(player, now);
			}
			return;
		}
		if (now % 20L != 0L) {
			return;
		}
		ManaSickness.tick(player);
		float max = max(player), mana = current(player);
		// (0.7.244) meditating brings it back faster, sickness slower or not at all; vis feeds it, flux drains it
		float back = regen(player) * MEDITATE_REGEN[meditating(player)] * ManaSickness.regenTimes(player) * com.jaymoskingdoms.spirits.SpiritSickness.regenTimes(player)
			// (class trees) a Sorcerer's Wellspring: twice as fast standing in their element
			* ArcaneExtras.wellspring(player);
		// (the Verdant World's pulse trees feed a caster who stands among them: PulseSprings)
		float alchemy = ManaAlchemy.perSecond(player) + PulseSprings.draw(player);
		if (mana > max) {
			set(player, Math.max(max, mana - SPILL + Math.min(0.0F, alchemy)));
			if (player.level() instanceof ServerLevel level && player.getRandom().nextInt(3) == 0) {
				sendSeen(level, MOTE, player.getX(), player.getY() + 1.0, player.getZ(), 4, 0.4, 0.6, 0.4, 0.02);
			}
		} else if (mana < max || alchemy < 0.0F) {
			set(player, Mth.clamp(mana + back + alchemy, 0.0F, max));
		} else {
			glow(player);
		}
	}

	/** (0.7.244) {@code player}'s Meditation rank while they're settled into it (Jaymo's Powers' Meditate), else 0. */
	static int meditating(ServerPlayer player) {
		return PowersCompat.meditating(player) ? Math.clamp(Skills.rank(player, "meditation"), 1, MEDITATE_REGEN.length - 1) : 0;
	}

	/** (Andy, 2026-11-22) Whether {@code e} has the knack for amethyst's attuning: {@link #APT_PERCENT} of players and folk, fixed by who they are. */
	public static boolean apt(Entity e) {
		return Math.floorMod(e.getUUID().hashCode() * 31 + 0x2B7E, 100) < APT_PERCENT;
	}

	private static boolean carriesAmethyst(ServerPlayer player) {
		for (ItemStack stack : player.getInventory()) {
			if (AMETHYST_ITEMS.contains(stack.getItem())) {
				return true;
			}
		}
		return false;
	}

	// ---- seen by the attuned ----------------------------------------------------------------------------------------

	/** Particles only the attuned near by can see (the quiet signs of magic). */
	public static void sendSeen(ServerLevel level, ParticleOptions particle, double x, double y, double z, int count, double dx, double dy, double dz,
		double speed) {
		for (ServerPlayer viewer : level.players()) {
			if (attuned(viewer) && viewer.distanceToSqr(x, y, z) < SEEN_RANGE * SEEN_RANGE) {
				level.sendParticles(viewer, particle, false, false, x, y, z, count, dx, dy, dz, speed);
			}
		}
	}
}
