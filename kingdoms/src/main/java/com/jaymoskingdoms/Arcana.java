package com.jaymoskingdoms;

import com.jaymoskingdoms.fight.combat.Deafened;
import com.jaymoskingdoms.fight.combat.Will;
import com.jaymoskingdoms.night.undead.Thralls;
import com.jaymoskingdoms.player.skills.ArcaneExtras;
import com.jaymoskingdoms.player.skills.ClassForks;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.TreeLocks;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.hurtingprojectile.SmallFireball;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.5.37) The casters' things ({@link Sorcery}): their staffs (the necromancer's bone staff, the shaman's totem staff,
 * the court wizard's staff; carried, never dropped) and the spell scrolls a player takes from a slain caster. A scroll is
 * read once (right-click) and crumbles:
 * <ul>
 * <li><b>Raising</b> (a necromancer's): a zombie and a skeleton climb out of the ground to fight for you a minute (they
 * go for monsters and whoever fights you, never a player);</li>
 * <li><b>Draining</b> (a necromancer's): life drawn from what you're looking at, into you;</li>
 * <li><b>Fire</b> (a shaman's): three fire bolts in a fan;</li>
 * <li><b>Warding</b> (a court wizard's): absorption for you and the players beside you;</li>
 * <li><b>the Arcane Bolt</b> (a court wizard's): a lance of light at what you're looking at, twice as hard on the undead.</li>
 * </ul>
 * (0.7.103) A Scroll of Draining can also be written: paper, two bat wings ({@link #BAT_WING}, after Better With Mods'
 * bat wing: bats drop them) and a fermented spider eye.
 * <p>
 * (0.7.212) Restoration's three ({@link Restoration}): <b>Mending</b> (who you look at, or you, healed and a cut closed;
 * court wizards and clerics sell it), <b>Sanctuary</b> (a circle of light that heals and keeps the undead out; a court
 * wizard's) and <b>Restoration</b> (whole again, bones set, up if downed; rare). And the healer's staff, a wizard's staff
 * made over with a golden apple: it casts the same.
 * <p>
 * (0.7.231) Death's three ({@link Necromancy}): <b>Blight</b>, <b>Whispers</b>, <b>Death's Door</b> (a necromancer's,
 * now and then); blood's three ({@link Hemomancy}): <b>Hemorrhage</b>, <b>Blood Grip</b>, <b>Frenzy</b> (a blood
 * witch's). Forbidden: reading one is a crime where a realm's people see ({@link ForbiddenArts}).
 */
public final class Arcana {
	/** How far a scroll reaches (draining, arcane bolt). */
	static final double SCROLL_REACH = 24.0;
	/** Draining: damage and what you take back. Arcane bolt: damage (doubled on the undead). */
	static final float SCROLL_DRAIN = 8.0F, SCROLL_BOLT = 9.0F;
	/** Raising: how long your thralls stand. */
	static final int SCROLL_THRALL_LIFE = 20 * 60;
	/** Warding: how long, how strong, how far it spreads to other players. */
	static final int SCROLL_WARD_TICKS = 20 * 30, SCROLL_WARD_LEVEL = 2;
	static final double SCROLL_WARD_RANGE = 6.0;
	/** One scroll in this many from a caster is one of the magic rules' spells. */
	static final int NEW_SCROLL_ONE_IN = 4;
	/** A pause after reading one (ticks), so a stack isn't read all at once. */
	static final int SCROLL_COOLDOWN = 20;

	public static Item BONE_STAFF, TOTEM_STAFF, WIZARD_STAFF, HEALER_STAFF;
	public static Item SCROLL_RAISING, SCROLL_DRAINING, SCROLL_FIRE, SCROLL_WARDING, SCROLL_ARCANE;
	/** (0.7.212) Restoration's scrolls. */
	public static Item SCROLL_MENDING, SCROLL_SANCTUARY, SCROLL_RESTORATION;
	/** (0.7.231) Death's scrolls ({@link Necromancy}) and blood's ({@link Hemomancy}). */
	/** Bulwark, Tide Pearl and Harrying Gale ({@link SorceryPicks}). */
	public static Item SCROLL_BULWARK, SCROLL_TIDE_PEARL, SCROLL_HARRYING_GALE;
	public static Item SCROLL_BLIGHT, SCROLL_WHISPERS, SCROLL_SPEAK_WITH_DEAD, SCROLL_DEATHS_DOOR, SCROLL_HEMORRHAGE, SCROLL_BLOOD_GRIP, SCROLL_FRENZY;
	/** Dominion: a foe turned to your side a while (docs/Pawn-Plan.md H1, {@link Possession#dominion}). */
	public static Item SCROLL_DOMINION;
	/** Reap a Soul ({@link SoulJars}): a dying thing's soul stopped in a jar. */
	public static Item SCROLL_REAP_A_SOUL;
	/** The scrolls of the magic rules' spells ({@link NewSpells}), by spell. */
	static final java.util.Map<String, Item> NEW_SCROLLS = new java.util.HashMap<>();
	/** (0.7.103) A bat's wing (bats drop 0-1, more with Looting): the reagent of a written Scroll of Draining. */
	public static Item BAT_WING;

	private Arcana() {
	}

	static void register() {
		BONE_STAFF = item("bone_staff", p -> new Item(p.stacksTo(1)));
		TOTEM_STAFF = item("totem_staff", p -> new Item(p.stacksTo(1)));
		WIZARD_STAFF = item("wizard_staff", p -> new Item(p.stacksTo(1)));
		HEALER_STAFF = item("healer_staff", p -> new Item(p.stacksTo(1)));
		SCROLL_RAISING = item("scroll_of_raising", p -> new Scroll(p, "raising"));
		SCROLL_DRAINING = item("scroll_of_draining", p -> new Scroll(p, "draining"));
		SCROLL_FIRE = item("scroll_of_fire", p -> new Scroll(p, "fire"));
		SCROLL_WARDING = item("scroll_of_warding", p -> new Scroll(p, "warding"));
		SCROLL_ARCANE = item("scroll_of_arcane_bolt", p -> new Scroll(p, "arcane"));
		SCROLL_MENDING = item("scroll_of_mending", p -> new Scroll(p, "mending"));
		SCROLL_SANCTUARY = item("scroll_of_sanctuary", p -> new Scroll(p, "sanctuary"));
		SCROLL_RESTORATION = item("scroll_of_restoration", p -> new Scroll(p, "restoration"));
		SCROLL_BLIGHT = item("scroll_of_blight", p -> new Scroll(p, "blight"));
		SCROLL_WHISPERS = item("scroll_of_whispers", p -> new Scroll(p, "whispers"));
		SCROLL_SPEAK_WITH_DEAD = item("scroll_of_speak_with_dead", p -> new Scroll(p, "speak_with_dead"));
		SCROLL_DEATHS_DOOR = item("scroll_of_deaths_door", p -> new Scroll(p, "deaths_door"));
		SCROLL_DOMINION = item("scroll_of_dominion", p -> new Scroll(p, "dominion"));
		SCROLL_REAP_A_SOUL = item("scroll_of_reap_a_soul", p -> new Scroll(p, "reap_a_soul"));
		SCROLL_HEMORRHAGE = item("scroll_of_hemorrhage", p -> new Scroll(p, "hemorrhage"));
		SCROLL_BLOOD_GRIP = item("scroll_of_blood_grip", p -> new Scroll(p, "blood_grip"));
		SCROLL_FRENZY = item("scroll_of_frenzy", p -> new Scroll(p, "frenzy"));
		SCROLL_BULWARK = item("scroll_of_bulwark", p -> new Scroll(p, SorceryPicks.BULWARK));
		SCROLL_TIDE_PEARL = item("scroll_of_tide_pearl", p -> new Scroll(p, SorceryPicks.TIDE_PEARL));
		SCROLL_HARRYING_GALE = item("scroll_of_harrying_gale", p -> new Scroll(p, SorceryPicks.HARRYING_GALE));
		ResourceKey<Item> wing = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id("bat_wing"));
		BAT_WING = Registry.register(BuiltInRegistries.ITEM, wing, new Item(new Item.Properties().setId(wing)));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.INGREDIENTS).register(output -> output.insertAfter(Items.PHANTOM_MEMBRANE, BAT_WING));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT).register(output -> {
			Item after = Items.TOTEM_OF_UNDYING;
			for (Item item : List.of(SCROLL_RAISING, SCROLL_DRAINING, SCROLL_FIRE, SCROLL_WARDING, SCROLL_ARCANE, SCROLL_MENDING, SCROLL_SANCTUARY,
				SCROLL_RESTORATION, SCROLL_BLIGHT, SCROLL_WHISPERS, SCROLL_SPEAK_WITH_DEAD, SCROLL_DEATHS_DOOR, SCROLL_DOMINION, SCROLL_REAP_A_SOUL, SCROLL_HEMORRHAGE, SCROLL_BLOOD_GRIP, SCROLL_FRENZY,
				SCROLL_BULWARK, SCROLL_TIDE_PEARL, SCROLL_HARRYING_GALE, BONE_STAFF, TOTEM_STAFF, WIZARD_STAFF, HEALER_STAFF)) {
				output.insertAfter(after, item);
				after = item;
			}
		});
	}

	public static Item item(String name, Function<Item.Properties, Item> make) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, make.apply(new Item.Properties().setId(key).rarity(Rarity.UNCOMMON)));
	}

	/** A scroll from a slain caster of {@code role}. */
	static ItemStack scrollFor(int role, RandomSource random) {
		// now and then a caster carries one of the magic rules' spells instead
		if (random.nextInt(NEW_SCROLL_ONE_IN) == 0) {
			List<String> kept = switch (role) {
				case Sorcery.WIZARD -> List.of("counterspell", "dispel", "ward_line", "find_magic", "identify", "hut", "feather_fall", "misty_step", "fog",
					"create_food", "purify_food", "glass_shards", "glass_skin", "fire_ring", "fire_lance", HushWard.SPELL, MageBands.SPELL);
				case Sorcery.SHAMAN, Orcs.SHAMAN -> List.of("speak_animals", "spider_climb", "water_walk", "long_jump", "web", "grease", "spike_growth",
					"purify_food", "glass_spires", "molten_glass", "fire_pillars", "storm_cloak");
				case Sorcery.NECROMANCER -> List.of("darkness", "silence", "web", "black_flame");
				default -> List.<String>of();
			};
			if (!kept.isEmpty()) {
				return new ItemStack(NEW_SCROLLS.get(kept.get(random.nextInt(kept.size()))));
			}
		}
		// now and then a court wizard or a shaman carries one of the water, earth and air arts (ElementArts)
		if (role == Sorcery.WIZARD || role == Sorcery.SHAMAN || role == Orcs.SHAMAN) {
			ItemStack art = ElementArts.scrollFor(random);
			if (art != null) {
				return art;
			}
		}
		return new ItemStack(switch (role) {
			// (0.7.231) and now and then one of death's new three
			case Sorcery.NECROMANCER -> switch (random.nextInt(6)) {
				case 0, 1 -> SCROLL_RAISING;
				case 2, 3 -> SCROLL_DRAINING;
				case 4 -> switch (random.nextInt(4)) {
					case 0 -> SCROLL_BLIGHT;
					case 1 -> SCROLL_WHISPERS;
					case 2 -> SCROLL_REAP_A_SOUL;
					default -> SCROLL_SPEAK_WITH_DEAD;
				};
				default -> random.nextInt(3) == 0 ? SCROLL_DEATHS_DOOR : random.nextInt(3) == 0 ? SCROLL_DOMINION : SCROLL_BLIGHT;
			};
			case Sorcery.BLOOD_WITCH -> switch (random.nextInt(5)) {
				case 0, 1 -> SCROLL_HEMORRHAGE;
				case 2, 3 -> SCROLL_BLOOD_GRIP;
				default -> SCROLL_FRENZY;
			};
			case Sorcery.SHAMAN, Orcs.SHAMAN -> SCROLL_FIRE;
			// (0.7.212) a wizard's: warding, the arcane bolt, or (now and then) mending or sanctuary
			default -> random.nextInt(6) == 0 ? switch (random.nextInt(3)) {
				case 0 -> SCROLL_BULWARK;
				case 1 -> SCROLL_TIDE_PEARL;
				default -> SCROLL_HARRYING_GALE;
			} : switch (random.nextInt(6)) {
				case 0, 1 -> SCROLL_WARDING;
				case 2, 3 -> SCROLL_ARCANE;
				case 4 -> SCROLL_MENDING;
				default -> SCROLL_SANCTUARY;
			};
		});
	}

	/** (0.7.212) A staff that casts: the wizard's, or the healer's; a mage's wand casts as one ({@link MageWand}). */
	public static boolean isStaff(ItemStack stack) {
		return stack.is(WIZARD_STAFF) || stack.is(HEALER_STAFF) || stack.getItem() instanceof MageWand;
	}

	/** The spells by name ({@code raising}, {@code draining}, {@code fire}, {@code warding}, {@code arcane}). */
	public static final List<String> SPELLS = List.of("fire", "arcane", "warding", "draining", "raising", "mending", "sanctuary", "restoration",
		"blight", "whispers", "speak_with_dead", "deaths_door", "dominion", "hemorrhage", "blood_grip", "frenzy", "bulwark", "tide_pearl", "harrying_gale",
		"reap_a_soul");
	/** Every spell with a scroll, the magic rules' too. */
	public static List<String> allSpells() {
		List<String> all = new java.util.ArrayList<>(SPELLS);
		all.addAll(NewSpells.IDS);
		// the water, earth and air arts (ElementArts)
		all.addAll(ElementArts.ARTS.keySet());
		return all;
	}

	/**
	 * Casts {@code spell} for {@code player} at {@code power} (1 off a scroll; a Mage's staff casts harder): true if it
	 * took (a target was there).
	 */
	public static boolean cast(String spell, ServerLevel level, Player player, float power) {
		// (0.7.342) hushed by a Spellbreaker Blow (Will)
		if (Will.hushed(player)) {
			return false;
		}
		// ears ringing from a blast: the words go wrong, the spell fizzles
		if (Deafened.spoils(player)) {
			return true;
		}
		// (0.7.465) the spirit grabs your hand before the forbidden words are out
		if (ForbiddenArts.forbidden(spell) && ForbiddenArts.stayed(player)) {
			return false;
		}
		// (what Ernmore's school has taught them)
		power *= Academy.power(player);
		boolean took = switch (spell) {
			case "raising" -> raising(level, player, power);
			case "draining" -> draining(level, player, power);
			case "fire" -> fire(level, player, power);
			case "warding" -> warding(level, player, power);
			case "arcane" -> arcane(level, player, power);
			case "mending" -> Restoration.mending(level, player, power);
			case "sanctuary" -> Restoration.sanctuary(level, player, power);
			case "restoration" -> Restoration.restoration(level, player, power);
			case "blight" -> Necromancy.blightSpell(level, player, power);
			case "whispers" -> Necromancy.whispers(level, player);
			case "speak_with_dead" -> Necromancy.speakWithDead(level, player);
			case "deaths_door" -> Necromancy.deathsDoor(level, player, power);
			case "dominion" -> Possession.dominion(level, player, power);
			case "reap_a_soul" -> SoulJars.reap(level, player, power);
			case "hemorrhage" -> Hemomancy.hemorrhage(level, player, power, false);
			case "blood_grip" -> Hemomancy.gripSpell(level, player, power);
			case "frenzy" -> Hemomancy.frenzy(level, player, power);
			default -> MageSchools.ours(spell) ? MageSchools.cast(spell, level, player, power)
				: NewSpells.ours(spell) ? NewSpells.cast(spell, level, player, power)
				// the water, earth and air arts (ElementArts)
				: ElementArts.art(spell) ? ElementArts.cast(spell, level, player, power)
				: SorceryPicks.ours(spell) && SorceryPicks.cast(spell, level, player, power);
		};
		if (took) {
			// a guard who saw may take you for a witch (Quips)
			Quips.cast(level, player);
			// charm, hold, warding, mending ... are practice in their school too
			MageSchools.castOffered(player, spell);
			Academy.cast(player, spell);
		}
		return took;
	}

	/** The scroll that teaches {@code spell}. */
	public static Item scrollOf(String spell) {
		return switch (spell) {
			case "raising" -> SCROLL_RAISING;
			case "draining" -> SCROLL_DRAINING;
			case "fire" -> SCROLL_FIRE;
			case "warding" -> SCROLL_WARDING;
			case "mending" -> SCROLL_MENDING;
			case "sanctuary" -> SCROLL_SANCTUARY;
			case "restoration" -> SCROLL_RESTORATION;
			case "blight" -> SCROLL_BLIGHT;
			case "whispers" -> SCROLL_WHISPERS;
			case "speak_with_dead" -> SCROLL_SPEAK_WITH_DEAD;
			case "deaths_door" -> SCROLL_DEATHS_DOOR;
			case "dominion" -> SCROLL_DOMINION;
			case "reap_a_soul" -> SCROLL_REAP_A_SOUL;
			case "hemorrhage" -> SCROLL_HEMORRHAGE;
			case "blood_grip" -> SCROLL_BLOOD_GRIP;
			case "frenzy" -> SCROLL_FRENZY;
			case "bulwark" -> SCROLL_BULWARK;
			case "tide_pearl" -> SCROLL_TIDE_PEARL;
			case "harrying_gale" -> SCROLL_HARRYING_GALE;
			// the water, earth and air arts' scrolls (ElementArts)
			default -> ElementArts.SCROLLS.containsKey(spell) ? ElementArts.SCROLLS.get(spell) : NEW_SCROLLS.getOrDefault(spell, SCROLL_ARCANE);
		};
	}

	/** A spell scroll: read once, it crumbles (a Mage learns it instead, {@link Spellcraft#learn}). */
	static final class Scroll extends Item {
		final String spell;

		Scroll(Item.Properties properties, String spell) {
			super(properties.stacksTo(16));
			this.spell = spell;
		}

		@Override
		public InteractionResult use(Level level, Player player, InteractionHand hand) {
			ItemStack stack = player.getItemInHand(hand);
			if (!(level instanceof ServerLevel server)) {
				return InteractionResult.SUCCESS;
			}
			ServerPlayer reader = player instanceof ServerPlayer sp ? sp : null;
			if (reader != null && !TreeLocks.check(reader, TreeLocks.Lock.READ_SCROLL)) {
				// (Andy's skill-tree locks) reading a scroll is learned: Read Scrolls, at the root of Spellcraft (a Mage knows how)
				return InteractionResult.FAIL;
			}
			if (reader != null && !SpellParts.allow(reader, this.spell, stack)) {
				return InteractionResult.FAIL;
			}
			// a scroll above the reader's skill is a gamble, not a refusal
			if (reader != null && ScrollGamble.above(reader) && (Spellcraft.staffCaster(reader) && !Classes.of(reader).spells().contains(this.spell)
				|| Classes.is(reader, Classes.PlayerClass.SORCERER) && List.of("raising", "warding", "sanctuary", "restoration").contains(this.spell))) {
				ScrollGamble.Outcome outcome = ScrollGamble.roll(reader, server);
				if (outcome != ScrollGamble.Outcome.WORKS) {
					reader.getCooldowns().addCooldown(stack, SCROLL_COOLDOWN);
					stack.consume(1, player);
					return InteractionResult.SUCCESS;
				}
			} else if (reader != null && (Spellcraft.learn(reader, this.spell) || ElementSpells.learn(reader, this.spell))) {
				// (class trees) a Scholar's scroll sometimes isn't used up by the learning
				if (!ArcaneExtras.scrollKept(reader)) {
					stack.consume(1, player);
				}
				return InteractionResult.SUCCESS;
			}
			if (!cast(this.spell, server, player, 1.0F)) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.scroll_no_target"));
				return InteractionResult.FAIL;
			}
			server.sendParticles(Fx.GLYPH, player.getX(), player.getY() + 1.2, player.getZ(), 30, 0.4, 0.5, 0.4, 0.6);
			server.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 1.0F, 0.8F);
			player.getCooldowns().addCooldown(stack, SCROLL_COOLDOWN);
			// (Field Guide) a Druid of the Land with a country's beasts in their guide keeps one scroll a day
			if (reader == null || !com.jaymoskingdoms.fieldguide.FieldGuideTies.scrollKept(reader)) {
				stack.consume(1, player);
			}
			if (reader != null) {
				// (0.7.231) death's and blood's are forbidden everywhere
				Spellcraft.afterCast(reader, server, this.spell);
			}
			return InteractionResult.SUCCESS;
		}
	}

	/**
	 * What {@code player} is looking at (a living thing within reach), or null. One of the folk casting from a tome
	 * ({@link TomeCasters}) has no crosshair: what they "look at" is whom they cast the spell at.
	 */
	public static @Nullable LivingEntity sighted(LivingEntity player) {
		if (!(player instanceof Player)) {
			return TomeCasters.aim(player);
		}
		Vec3 eye = player.getEyePosition();
		Vec3 end = eye.add(player.getLookAngle().scale(SCROLL_REACH));
		AABB box = player.getBoundingBox().expandTowards(player.getLookAngle().scale(SCROLL_REACH)).inflate(1.0);
		EntityHitResult hit = ProjectileUtil.getEntityHitResult(player, eye, end, box,
			e -> e instanceof LivingEntity l && l.isAlive() && !e.isSpectator() && e.isPickable(), SCROLL_REACH * SCROLL_REACH);
		Entity e = hit == null ? null : hit.getEntity();
		return e instanceof LivingEntity l && player.hasLineOfSight(l) ? l : null;
	}

	static boolean raising(ServerLevel level, LivingEntity player, float power) {
		Climate climate = Climate.at(level, player.blockPosition());
		int life = (int) (SCROLL_THRALL_LIFE * power);
		// (a held spell: broken, the dead fall back)
		java.util.UUID master = player.getUUID();
		// one of the folk off a tome (TomeCasters): raised for their side, at their foe, and no held spell to break
		boolean byPlayer = player instanceof Player;
		int faction = byPlayer ? -1 : TomeCasters.faction(player);
		LivingEntity foe = byPlayer ? null : sighted(player);
		if (byPlayer) {
			Concentration.hold(player, "raising", life, () -> Thralls.release(level, master));
		}
		Thralls.raise(level, Sorcery.zombieOf(climate), Sorcery.groundNear(level, player), faction, master, byPlayer, life, foe);
		Thralls.raise(level, Sorcery.skeletonOf(climate), Sorcery.groundNear(level, player), faction, master, byPlayer, life, foe);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.EVOKER_PREPARE_SUMMON, SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	static boolean draining(ServerLevel level, LivingEntity player, float power) {
		LivingEntity target = sighted(player);
		if (target == null) {
			return false;
		}
		Sorcery.drain(level, player, target, SCROLL_DRAIN * power, SCROLL_DRAIN * power);
		return true;
	}

	static boolean fire(ServerLevel level, LivingEntity player, float power) {
		Vec3 look = player.getLookAngle();
		int spread = power > 1.0F ? 2 : 1;
		for (int i = -spread; i <= spread; i++) {
			Vec3 dir = look.yRot(i * 0.18F).normalize();
			SmallFireball bolt = new SmallFireball(level, player, dir);
			bolt.setPos(player.getX() + dir.x * 0.8, player.getEyeY() - 0.15, player.getZ() + dir.z * 0.8);
			level.addFreshEntity(bolt);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BLAZE_SHOOT, SoundSource.PLAYERS, 1.0F, 1.0F);
		return true;
	}

	private static boolean warding(ServerLevel level, Player player, float power) {
		java.util.List<Player> warded = level.getEntitiesOfClass(Player.class, player.getBoundingBox().inflate(SCROLL_WARD_RANGE), Entity::isAlive);
		// (a held spell: broken, the ward goes from all of them)
		Concentration.hold(player, "warding", (int) (SCROLL_WARD_TICKS * power), () -> warded.forEach(p -> p.removeEffect(MobEffects.ABSORPTION)));
		for (Player p : warded) {
			// (class trees) a Warder's ward soaks more
			p.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, (int) (SCROLL_WARD_TICKS * power), SCROLL_WARD_LEVEL + ClassForks.wardSoak(player)), player);
			level.sendParticles(Fx.LIGHT, p.getX(), p.getY() + 1.0, p.getZ(), 14, 0.4, 0.6, 0.4, 0.02);
		}
		Fx.spectacle("D5", level, player.position(), "nextsoft01/magicshield", 0.95F, 22); // D5
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 1.0F, 1.4F);
		return true;
	}

	static boolean arcane(ServerLevel level, LivingEntity player, float power) {
		LivingEntity target = sighted(player);
		if (target == null) {
			return false;
		}
		Vec3 start = player.getEyePosition().add(0.0, -0.3, 0.0);
		Vec3 step = target.getBoundingBox().getCenter().subtract(start);
		Fx.beam(level, start, start.add(step), Sorcery.BEAM_RADIUS, Sorcery.BOLT_COLOUR, Sorcery.BEAM_TICKS);
		target.hurtServer(level, level.damageSources().indirectMagic(player, player),
			(target.getType().builtInRegistryHolder().is(EntityTypeTags.UNDEAD) ? SCROLL_BOLT * 2.0F : SCROLL_BOLT) * power);
		level.sendParticles(Fx.CRACKLE, target.getX(), target.getY(0.6), target.getZ(), 12, 0.2, 0.3, 0.2, 0.2);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ILLUSIONER_CAST_SPELL, SoundSource.PLAYERS, 1.0F, 1.3F);
		return true;
	}
}
