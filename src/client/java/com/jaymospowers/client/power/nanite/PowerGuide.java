package com.jaymospowers.client.power.nanite;

import java.util.List;
import com.jaymospowers.power.nanite.Txt;
import com.jaymospowers.power.nanite.form.NanoFeatures;

/**
 * Every power, in plain words: its name, how you start it, and what it does. The powers screen and
 * {@code /nano help} both read from here, so the two always say the same thing. Keys are filled in with
 * whatever the player has them bound to.
 */
public final class PowerGuide {
	private PowerGuide() {
	}

	/** One power: its switch (a {@link NanoFeatures} bit), its name, how to start it (short), and more about it. */
	public record Power(long bit, String name, String how, String more) {
	}

	private static String key(final net.minecraft.client.KeyMapping key) {
		return key.getTranslatedKeyMessage().getString();
	}

	/** How to use a power with its own key: "press V", or (with no key set) the power wheel. */
	private static String press(final net.minecraft.client.KeyMapping key) {
		return key.isUnbound() ? wheel() : Txt.s("guide.press", "press %s", key(key));
	}

	private static String wheel() {
		return Txt.s("guide.pick_on_wheel", "pick it on the power wheel");
	}

	/**
	 * Where powers cost energy (survival; see EnergyRules), what each one takes, added to what it does. Shown unless
	 * you're somewhere they're free (creative, or a world with costs switched off).
	 */
	private static String cost(final String cost) {
		final net.minecraft.client.player.LocalPlayer player = net.minecraft.client.Minecraft.getInstance().player;
		if (player != null && !com.jaymospowers.power.nanite.form.EnergyRules.fair(player)) {
			return "";
		}
		return Txt.s("guide.survival", " Survival: %s", cost);
	}

	private static String amount(final float value) {
		return value == Math.rint(value) ? Integer.toString((int) value) : String.format(java.util.Locale.ROOT, "%.1f", value);
	}

	/**
	 * A cost in plain words, worked out from the real numbers (EnergyRules): "8 energy", "1 energy, then 1 a second",
	 * "1 energy, then 1 every 4 seconds".
	 */
	static String energy(final float start, final float perSecond) {
		if (perSecond <= 0.0F) {
			return Txt.s("guide.energy", "%s energy", amount(start));
		}
		return perSecond >= 1.0F ? Txt.s("guide.energy_then_per_second", "%s energy, then %s a second", amount(start), amount(perSecond))
			: Txt.s("guide.energy_then_every", "%s energy, then 1 every %s seconds", amount(start), amount(1.0F / perSecond));
	}

	/** What cold does to nanites, in a few lines (for the powers screen and /nano help; see ChillRules). */
	public static String cold() {
		return Txt.s("guide.cold", "Cold chills your nanites for a moment (2.5 seconds; less if you're chilled again right away): a snowball, a"
			+ " Stray's arrow, a freezing hit, or powder snow while you're in it. Chilled, the big reshaping powers stop until you warm"
			+ " up: slipping and arrows passing through, tiny, the swarm, the bridge, disguises and copies, the chameleon, the arm"
			+ " shield, thrusters, the grapple and the decoy. You still step up a block, glide, and keep the suit, tools and legs;"
			+ " soft landings take in half. Medical Nanites, a kinetic blast, lava, fire or a fall of 8 blocks warm you up at once,"
			+ " and water cuts it short. Just being somewhere snowy does nothing.");
	}

	/** What energy is, in a line (for the powers screen and /nano help). */
	public static String energy() {
		return Txt.s("guide.energy_about", "In survival, powers run on nanite energy, 100 at most until they grow. There's no bar: the light in your cubes shows it, dimmer as it runs down and stuttering when it's nearly out, and your skin slips to cubes now and then when it's almost gone. Quick powers take a lump, the"
			+ " ones you stay in take a little every second. It refills when you stop using powers and stand on something, a"
			+ " little faster out in the sun, from the minerals you've fed them: right-click holding redstone, glowstone dust, amethyst,"
			+ " lapis, quartz, an emerald or a diamond. Fed other things (the wheel's Growth page), they grow: more energy, a faster"
			+ " refill, a farther scan, cheaper boosters, softer landings. In creative, or with /nanoworld costs off, everything is free.");
	}

	private static Power power(final long bit, final String id, final String name, final String how, final String more, final String cost) {
		return new Power(bit, Txt.s("power." + id, name), how, Txt.s("power." + id + ".more", more) + (cost != null ? cost(cost) : ""));
	}

	/**
	 * The powers, roughly from the ones you'll meet first to the newest. (Andy's nanite suit pick x9) the legs a crisis
	 * opens aren't listed until they have: they come before you know they exist.
	 */
	public static List<Power> powers() {
		final List<Power> all = new java.util.ArrayList<>(everyPower());
		final net.minecraft.world.entity.player.Player self = net.minecraft.client.Minecraft.getInstance().player;
		all.removeIf(power -> (power.bit() & com.jaymospowers.power.nanite.form.NanoOpening.CRISIS) != 0
			&& (self == null || !com.jaymospowers.power.nanite.form.NanoOpening.open(self, power.bit())));
		return all;
	}

	/** Every power, the ones a crisis opens too (for Tock's card on a power that has just opened). */
	public static List<Power> everyPower() {
		final float second = 20.0F;
		var guard = com.jaymospowers.client.combat.GuardKeyClient.key();
		final String wallKey = guard == null ? "F" : key(guard);
		final String emoteKey = key(NanoInput.EMOTE_KEY);
		final String suitKey = key(NanoInput.SUIT_KEY);
		final String decoyKey = key(NanoInput.DECOY_KEY);
		final String sizeKey = key(NanoInput.SIZE_KEY);
		final String bridgeKey = key(NanoInput.BRIDGE_KEY);
		return List.of(
			power(NanoFeatures.SWARM, "swarm", "Scout swarm", Txt.s("power.swarm.how", "hold crouch and press jump"),
				Txt.s("power.swarm.more", "Your body becomes a flying cloud of its cubes that fits through one-block holes; mobs can't target you. Jump rises,"
					+ " crouch sinks. Touching Lattice, jump to ride along it at 30 blocks a second: look the way you want at a fork, crouch to"
					+ " drop out. The same keys again pull you back together.") + " " + limbThrusters(second), null,
				Txt.s("guide.cost_line", "%s.", energy(com.jaymospowers.power.nanite.form.EnergyRules.SWARM_START, com.jaymospowers.power.nanite.form.EnergyRules.SWARM * second))),
			power(NanoFeatures.GLIDER, "glider", "Glider", Txt.s("power.glider.how", "jump while falling"),
				"A wing of cubes catches the air and you sail where you look. Look down to dive faster, up to float slower. Landing ends it."
					+ " (A real elytra wins.) With an elytra inside you it flies as that elytra does, opens anywhere in the air, and wears it;"
					+ " sprint boosts it, and a firework of your cubes bursts behind you and hurts what's near it.",
				Txt.s("power.glider.cost", "free; each boost takes %s energy.", amount(com.jaymospowers.power.nanite.form.EnergyRules.ELYTRA_BOOST))),
			power(NanoFeatures.CUSHION, "cushion", "Soft landing", Txt.s("power.cushion.how", "happens by itself"),
				Txt.s("power.cushion.more", "Land a fall of more than 3 blocks and your cubes soak it up: you dip, a ripple runs out across the ground, and you keep"
					+ " going without getting hurt.") + Txt.s("power.cushion.chilled", " Chilled, they only soak up half of it."), "",
				Txt.s("power.cushion.cost", "%s; without enough, the rest of the fall hurts.", heartCost())),
			power(NanoFeatures.BOAT, "boat", "Boat", Txt.s("power.boat.how", "happens by itself in water"),
				"Floating at the top of water, you become a boat with oars and move fast. Press jump to get out and swim as yourself (a"
					+ " quick tap of jump gets you back in), or crouch to dive. It ends on dry land. A friend can right-click you to ride in the"
					+ " back while you steer, and a companion or a pet that follows you climbs in by itself.", null),
			power(NanoFeatures.TOOLS, "tools", "Bare-hand tools", Txt.s("power.tools.how", "dig or hit with an empty hand"),
				"Your arm becomes the right tool for the block (pickaxe, axe, shovel, hoe), or a blade when you hit a mob. Works up on"
					+ " six legs, on thrusters, on the grapple, squeezed into a gap and as a mob copy too, and digs as fast in the air as"
					+ " on the ground. The power wheel's Inside page (or crouch and the suit key) takes in a tool, weapon, shield, bow,"
					+ " shulker box, elytra or lightning rod you hold: your bare hand then works with it, each prints in your hand when you pick it, and its"
					+ " enchantments work for your nanites. They stay in when you die, a tenth worn; the box doesn't.",
				Txt.s("power.tools.cost", "your arm copies the best tool (or sword) you carry, enchantments and all, and that tool wears down as if you"
					+ " used it (never its last use). Carrying none, it works like stone tools.")),
			power(NanoFeatures.LEGS, "legs", "Nanite legs", Txt.s("power.legs.how", "the power wheel, or its key in Controls"),
				"Your lower half pours into nanites: same legs, lit cubes, quiet steps and no fall damage, and free to stay in. Other"
					+ " legs wait in the swarm for when you need them.",
				Txt.s("power.legs.cost", "free.")),
			power(NanoFeatures.FOUR_LEGS, "four_legs", "Four back legs", Txt.s("power.four_legs.how", "in the legs form, the power wheel or its key in Controls"),
				"Four pointed legs pour out of your back. They hold you against pushes, blasts, wind and currents, strike what you"
					+ " strike a beat later, set you down from any fall with whoever you carry, hold you on a wall or under a ceiling"
					+ " while you sneak there, push you up quicker after a knock-down, and grab and pull at a foe you hold attack on"
					+ " (its weapon, or the foe itself). On the wheel, \"all out\" has each leg pick its own hostile. Hit hard enough"
					+ " they burst into loose cubes that crawl back to you.",
				Txt.s("power.four_legs.cost", "free to keep out; %s energy each hold, the all-out %s a second, %s to pour them back after they burst.",
					amount(com.jaymospowers.power.nanite.form.BackLegs.BRACE_COST), amount(com.jaymospowers.power.nanite.form.BackLegs.ALL_OUT_DRAIN * 20.0F),
					amount(com.jaymospowers.power.nanite.form.BackLegs.RETURN_COST))),
			power(NanoFeatures.SIX_LEGS, "six_legs", "Six legs", Txt.s("power.six_legs.how", "in the legs form, crouch + jump, or walk into a tall wall"),
				"Six legs from your waist lift you two blocks up and walk you anywhere, up walls (three of them reach over your"
					+ " shoulders) and along ceilings. Sneak to get lower. Gliding into a wall rises and climbs it too. Up on six, the"
					+ " legs do everything the four do.",
				Txt.s("power.six_legs.cost", "a trickle of energy (you settle down safely when it runs out).")),
			power(NanoFeatures.PUNCH, "punch", "Long punch", Txt.s("power.punch.how", "hold left mouse (Sneak + hold in combat mode or with another power)"),
				"Your arm shoots out as a strand of nanite cubes, fist first (or whatever weapon you hold, which strikes with it), up to"
					+ " 8 blocks along your aim. It hits the first creature in line with your own blow and a little push, snatches an item"
					+ " back to your hand, or takes hold of a ledge and pulls you up onto it. Works in your own body, in the legs form, up"
					+ " on six legs, on thrusters and gliding.",
				Txt.s("power.punch.cost", "free; 2 seconds before the next (1 once every nanite power is open).")),
			power(NanoFeatures.BARRAGE, "barrage", "Nanite barrage", Txt.s("power.barrage.how", "keep holding after a long punch lands"),
				"Both arms pour into nanites and pound everything in a narrow cone up to 5 blocks ahead, a full punch of yours and"
					+ " more every few ticks for 2 seconds (or until you let go); the last blow throws them. What it pounds can't get"
					+ " away, a raised shield or guard breaks after about a second, and another barrage meeting yours starts a clash."
					+ " You can turn and walk slowly while it runs.",
				Txt.s("power.barrage.cost", "%s energy to start; 6 seconds before the next.", amount(com.jaymospowers.power.nanite.form.PunchRules.COST))),
			power(NanoFeatures.SQUEEZE, "squeeze", "Squeeze", Txt.s("power.squeeze.how", "crouch-walk into a gap too low for you"),
				"You become a small cube that fits through 1-block-high gaps. Stop crouching once there's room to stand.", null),
			power(NanoFeatures.BLOCK, "block", "Block disguise", Txt.s("power.block.how", "double-tap crouch at a block"),
				"You become a copy of the full block you're looking at (up to 16 blocks away). A single tap locks you onto the block grid."
					+ " Mobs that didn't see you change ignore you. Double-tap crouch again to change back.", null),
			power(NanoFeatures.MIMIC, "mimic", "Copy a player", Txt.s("power.mimic.how", "double-tap crouch at a player"),
				"Your cubes copy their skin (a mannequin works too). Double-tap crouch looking away for your own skin again.", null),
			power(NanoFeatures.COPY_NAME, "copyname", "Copy their name too", Txt.s("power.copyname.how", "goes with copying a player"),
				"When you copy someone, the name over your head becomes theirs as well. Off: your own name stays.", null),
			power(NanoFeatures.MOB_COPY, "mobcopy", "Copy a mob", Txt.s("power.mobcopy.how", "double-tap crouch at a mob"),
				"You become a copy of it (up to iron golem size): its size, color and sounds too, and mobs of that kind leave you alone,"
					+ " unless you hit one or it saw you change. Double-tap crouch looking away to change back.",
				Txt.s("guide.cost_line", "%s.", energy(com.jaymospowers.power.nanite.form.EnergyRules.MOB_START, com.jaymospowers.power.nanite.form.EnergyRules.MOB * second))),
			power(NanoFeatures.THRUST, "thrust", "Thrusters", Txt.s("power.thrust.how", "jump twice quickly"),
				"Jets of nanites fire from your palms and feet (jump while gliding works too; right above the ground, hold the second"
					+ " jump a moment). Fly where you look; jump climbs, crouch"
					+ " sinks, sprint boosts, let go to hover. Land, or jump twice again, to stop.",
				Txt.s("power.thrust.cost", "%s (%s boosting). If it runs out in the air, the glider catches you.",
					energy(com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START, com.jaymospowers.power.nanite.form.EnergyRules.THRUST * second),
					amount(com.jaymospowers.power.nanite.form.EnergyRules.THRUST_BOOST * second))),
			power(NanoFeatures.GRAPPLE, "grapple", "Grapple arm", Txt.s("power.grapple.how2", "hold right-click at a far block or mob with an empty hand"
					+ " (suited up, crouch as you do), or double-click a mob to pull it to you"),
				"Your arm shoots out as a strand of cubes (up to 64 blocks), grabs a block or a mob, and holds on until you let go of the button."
					+ " If that's up above you, you swing from it the way you look, and the strand keeps your feet off the ground; if it's about"
					+ " level with you, it pulls you along to it. Let go early in the upswing to go fast, later to go high: you keep your speed."
					+ " Hold jump to pull yourself all the way in (at a ledge you're pulled up over the edge), crouch to let out more strand. Under a"
					+ " ceiling you hang there, and a mob that flies carries you along. In the air, aimed at the sky, it grabs the best spot ahead of"
					+ " you, and it works underwater too. Double-click a mob to pull it to you instead: it locks on to a hostile one near your aim and"
					+ " squeezes it on the way, and if you keep holding, it stays in your grip. A golem is too heavy for that.",
				Txt.s("power.grapple.cost2", "%s energy a shot, and a little more while it pulls you in or you keep a mob in your grip. Swinging is free.",
					amount(com.jaymospowers.power.nanite.form.EnergyRules.GRAPPLE))),
			power(NanoFeatures.WALL, "wall", "Arm shield", Txt.s("power.wall.how", "hold %s", wallKey),
				Txt.s("power.wall.more", "Suit up with empty hands. Guard grows a forearm shield. Use fires a tagging dart. Crouch to use the grapple instead."),
				Txt.s("power.wall.cost", "2 energy per block, 5 per dart.")),
			power(NanoFeatures.BRIDGE, "bridge", "Bridge", NanoInput.BRIDGE_KEY.isUnbound() ? Txt.s("power.bridge.how", "crouch at an edge and keep pushing forward")
				: Txt.s("power.bridge.how_key", "crouch at an edge and keep pushing forward, or press %s", bridgeKey),
				Txt.s("power.bridge.more", "Your body stretches out the way you look as a bridge anyone can walk on, up to %s"
					+ " blocks: across a gap, over water or lava, or as a ramp up or down to the spot you're looking at. It pulls in"
					+ " a moment after you step off (it waits while others are on it).", com.jaymospowers.power.nanite.server.NanoServer.BRIDGE_SPAN)
					+ (NanoInput.BRIDGE_KEY.isUnbound() ? "" : Txt.s("power.bridge.more_key", " %s again pulls it in.", bridgeKey)),
				"", Txt.s("guide.cost_line", "%s.", perBlock(com.jaymospowers.power.nanite.form.EnergyRules.BRIDGE_PER_BLOCK))),
			power(NanoFeatures.PLATFORM, "platform", "Building platform", Txt.s("power.platform.how", "pick it on the power wheel"),
				"Your legs spread into a 3 by 3 pad of cubes under your feet, and it stays put in the air: build from it, place and break"
					+ " blocks as on the ground. Its edges hold you as if you were crouching. Hold jump to raise it and hold crouch to lower"
					+ " it, a block a second; tap a direction twice to slide it a block that way. Friends can stand on it and ride along."
					+ " Jump twice (or pick it again) to take it in: a soft landing catches you.",
				Txt.s("guide.cost_line", "%s.", energy(com.jaymospowers.power.nanite.form.EnergyRules.PLATFORM_START, com.jaymospowers.power.nanite.form.EnergyRules.PLATFORM * second))),
			power(NanoFeatures.PULL, "pull", "Drops come to you", Txt.s("power.pull.how", "happens by itself"),
				"Anything lying within 3 blocks that you can see and have room for comes to you along a thread of cubes. Never what a person"
					+ " dropped or owns, and not while you're disguised as a block or a mob. Tell them what to leave alone in \"What your nanites"
					+ " pick up\", on this screen or the power wheel's Gathering page: walking over it still picks it up, unless you switch that off there too.", null),
			power(NanoFeatures.JUNK, "junk", "Eat junk", Txt.s("power.junk.how", "happens by itself, once switched on (it starts off)"),
				"You keep one stack of each kind of junk, and whatever you pick up past that your nanites eat instead, with a crunch. Junk is"
					+ " cobblestone, cobbled deepslate, dirt, gravel, andesite, diorite, granite, tuff and netherrack to begin with: paint other kinds"
					+ " Eat in \"What your nanites pick up\", which also shows what's been eaten today. Never anything named or enchanted, or what a"
					+ " person dropped or owns.", null),
			power(NanoFeatures.REACH, "reach", "Long reach", Txt.s("power.reach.how", "happens by itself"),
				"Your nanites stretch your arm: you reach blocks 2 farther than usual, to dig, build and use them. Past your usual reach the block"
					+ " you're looking at is outlined in amethyst light, and a thin strand of cubes flicks out from your hand to it. Not for hitting things.", null),
			power(NanoFeatures.SCAN, "scan", "Scan", press(NanoInput.SCAN_KEY),
				"A ring of light sweeps out: ores and creatures within 24 blocks light up through walls for 8 seconds, with lava near you. Underground,"
					+ " water shows too and the caves around you are sketched in dotted lines (fainter where you've been). Home shows on your screen, with how"
					+ " far. From high up in the suit it spreads over the land below instead. Only you see it.",
				Txt.s("power.scan.cost", "%s energy, and ores show within 16 blocks (diamonds, emeralds and ancient debris within 8), farther as their Scan grows.",
					amount(com.jaymospowers.power.nanite.form.EnergyRules.SCAN))),
			power(NanoFeatures.SUIT, "suit", "Suit", press(NanoInput.SUIT_KEY),
				Txt.s("power.suit.more", "Your nanites build armor in every armor slot you've left empty (as strong as iron), plus a mask: air under water, night"
					+ " vision and a heads-up display. Zoom in it (Sneak and Left Alt) and the mouse wheel picks 2, 4 or 8 times, with a name and"
					+ " how far beside the crosshair. High up, it marks what's below. %s takes it off. Holding an enchanted book, %s"
					+ " soaks its enchantments into your nanites instead, each on the part of you that does that job: armor ones on the"
					+ " suit, tool and sword ones on your empty hand (Efficiency, Fortune, Silk Touch, Sharpness, Fire Aspect, Looting...),"
					+ " mace ones on the superhero landing, bow and crossbow ones on the kinetic blast. So do enchanted Nanites when you"
					+ " absorb them. Ones that can't go together (Sharpness and Smite) are both kept: the power wheel's other pages"
					+ " switch which one is on.",
					NanoInput.SUIT_KEY.isUnbound() ? Txt.s("power.suit.same_again", "The same again") : Txt.s("power.suit.key_again", "%s again", suitKey),
					NanoInput.SUIT_KEY.isUnbound() ? Txt.s("power.suit.same_key", "the same key") : suitKey)
					+ Txt.s("power.suit.skin", " Hard hits dent plates. Minerals feed repairs. To offer a worn piece, crouch with empty hands and press its key. Keep crouching for a Sorcerer to Imbue it, or use a town Librarian or Court Wizard by a table for one coin.")
					+ Txt.s("power.suit.seal", " Helmet and chest together seal out water, thin air, fire smoke, lingering poison clouds and deep space from a 3-minute air store that refills in open air. Fully suited and sealed, the suit takes reentry burn for 2 energy a second. Blacking out from no air pours helmet and chest on and brings you round in 3 seconds (once every 10 minutes).")
					+ Txt.s("power.suit.colors", " Pick its colors on the powers screen, under Suit colors."),
				"", Txt.s("power.suit.cost", "the armor is only as strong as gold, the sealed air store holds 3 minutes, and reentry takes 2 energy a second.")),
			power(NanoFeatures.SAY, "say", "Say it big", NanoInput.EMOTE_KEY.isUnbound() ? "/nano say GG" : Txt.s("power.say.how_key", "/nano say GG, or press %s", emoteKey),
				Txt.s("power.say.more", "Your body spells it out in giant letters above you for a few seconds (<3 makes a heart). %smoving ends it early.",
					NanoInput.EMOTE_KEY.isUnbound() ? "" : Txt.s("power.say.repeat", "%s repeats the last one; ", emoteKey)), "", null),
			power(NanoFeatures.CHAMELEON, "chameleon", "Chameleon", Txt.s("power.chameleon.how", "crouch and hold still, or hold still on a wall"),
				"Your cubes take on the colors of whatever is behind you, so you nearly vanish, and mobs more than 4 blocks away lose"
					+ " you. On a wall you blend into the wall. Moving, standing up, swinging or getting hurt brings you back. (Not while"
					+ " you're placing blocks.)", null),
			power(NanoFeatures.LANDING, "landing", "Superhero landing", Txt.s("power.landing.how", "hold crouch as you land a big fall"),
				"Fall more than 4 blocks holding crouch, or come down out of the sky on thrusters or the glider holding crouch: you"
					+ " land on one knee with a shockwave that throws back everything near you and hurts monsters. The higher you came"
					+ " from, the harder it hits. No fall damage. With a mace inside you it's a mace's smash: it hits as hard as the mace"
					+ " would for that fall, farther out the higher you came from, and the soft ground gives in a crater. Pets, townsfolk and golems are spared.",
				Txt.s("power.landing.cost", "soaking the fall takes energy, like a soft landing.")),
			power(NanoFeatures.KINETIC, "kinetic", "Kinetic charge", Txt.s("power.kinetic.how", "take hits, then crouch and punch"),
				"Hits you take charge your cubes, in any form, and so do shots that hit your arm shield (they glow violet as it fills)."
					+ " Crouch and punch to let it all out as a blast in front of you, on the ground, on thrusters or gliding. The more you"
					+ " stored, the farther and harder it hits.", null),
			power(NanoFeatures.SWARM_SHOT, "swarmshot", "Swarm shot", Txt.s("power.swarmshot.how", "aim, then pick it on the power wheel"),
				Txt.s("power.swarmshot.more", "Throw a ball of your nanites at what you're looking at, up to %s blocks off. It curves in on a mob, bursts"
					+ " into a swarm that stings it four times in a second, then flies back into you. Aimed at things lying on the ground,"
					+ " or at a mob it kills, it brings back up to %s of them. It hits an end crystal or a fireball the way an arrow would,"
					+ " and rings a bell. It leaves townsfolk, golems, pets and your party alone unless you're fighting them. Up to %s can be"
					+ " out at once.", (int) com.jaymospowers.power.nanite.form.SwarmShotRules.RANGE, com.jaymospowers.power.nanite.form.SwarmShotRules.FETCH_MAX,
					com.jaymospowers.power.nanite.form.SwarmShotRules.MAX_OUT), "",
				Txt.s("guide.energy", "%s energy", amount(com.jaymospowers.power.nanite.form.EnergyRules.SWARM_SHOT)) + "."),
			power(NanoFeatures.DECOY, "decoy", "Decoy", press(NanoInput.DECOY_KEY),
				Txt.s("power.decoy.more", "Half your cubes step off as a running copy of you that monsters chase instead. You're see-through until it comes back"
					+ " (after 12 seconds, when you %s, or when it's torn apart). Works while gliding, flying"
					+ " or up on six legs too: it drops to the ground and runs.",
					NanoInput.DECOY_KEY.isUnbound() ? Txt.s("power.decoy.call_back", "call it back") : Txt.s("power.decoy.press_again", "press %s again", decoyKey)),
				"", Txt.s("guide.energy", "%s energy", amount(com.jaymospowers.power.nanite.form.EnergyRules.DECOY)) + "."),
			power(NanoFeatures.SIZE, "size", "Tiny", NanoInput.SIZE_KEY.isUnbound() ? wheel()
				: Txt.s("power.size.how", "press %s", sizeKey),
				"Pack your cubes into a mini you that fits through a hole a block high. Press it again for your own size. Works"
					+ " gliding and on thrusters too.",
				Txt.s("power.size.cost", "%s.", amount(com.jaymospowers.power.nanite.form.EnergyRules.TINY_START))),
			power(NanoFeatures.FLOW, "flow", "Flow over rough ground", Txt.s("power.flow.how", "happens by itself"),
				Txt.s("power.flow.more", "Your cubes pour up over what's in your way, so forests and mountainsides go as easily as plains: walking you flow up"
					+ " a block without jumping, running (or pushing into a ledge a moment) up two, and a jump at a two-block ledge pours"
					+ " you up over its edge. Crouching keeps you to ordinary steps.") + Txt.s("power.flow.chilled", " Chilled, you only flow up one block."), "", null),
			power(NanoFeatures.SLIP, "slip", "Slip through", Txt.s("power.slip.how", "walk into bars, a fence, leaves or any gap"),
				"Your cubes stream through the gaps to the other side: iron bars, chains, fences and gates, copper grates, leaves,"
					+ " doors and trapdoors with holes in them, and any gap a block leaves: a slab or a stair turned so you can see past"
					+ " it, the sliver round a chest, a cauldron's legs. Locks and cells don't hold you. Crouch and hold still on a"
					+ " trapdoor or leaves to sink through. Solid blocks and solid doors still stop you.", null),
			power(NanoFeatures.ARROWS, "arrows", "Arrows pass through", Txt.s("power.arrows.how", "happens by itself, out of the suit"),
				"Arrows slip through your cubes the way you slip through bars: a hole opens as one reaches you, it flies on through and"
					+ " out the other side without hurting you, and the hole closes behind it. Only with the suit off: its plates stop an"
					+ " arrow the hard way. Works in your own shape, the swarm, the glider, on thrusters and on the grapple, not disguised"
					+ " as a block or a mob, and an arrow you catch on a raised guard is caught as ever. Tridents, thrown blades, bullets,"
					+ " Tracker Arrows and Nanite Arrows still hit. A Stray's arrows are cold: they hit, and chill you.",
				Txt.s("power.arrows.cost", "%s energy an arrow; without enough, arrows hit you.", amount(com.jaymospowers.power.nanite.form.ArrowRules.COST))),
			power(NanoFeatures.SEEDS, "seeds", "Seed Nanites", Txt.s("power.seeds.how", "use the Seed Nanites item on a block or on water"),
				"Put a pinch of nanites into a block (one each; blocks side by side are one piece) or into a pond (one for all of"
					+ " it). Then, with an empty hand, look at it and right-click to lift it: it floats where you look. Right-click to"
					+ " set it down (or pour the water) where you look, left-click to throw it, crouch + left-click to send it back,"
					+ " and the mouse wheel moves it nearer or farther (or, looking at your water, picks how much). Your own nanite"
					+ " walls open to let you through, and your own nanite water holds you up (crouch to sink in). Only you can move"
					+ " what you put them in. Not chests and other blocks that store things, doors, beds or anything unbreakable."
					+ " Sand and gravel keep them when they fall. A Nanite Magnet takes them back out.",
				Txt.s("power.seeds.cost", "%s energy to lift, plus %s; %s to throw.", amount(com.jaymospowers.power.nanite.form.EnergyRules.SEED_LIFT),
					perBlock(com.jaymospowers.power.nanite.form.EnergyRules.SEED_PER_BLOCK), amount(com.jaymospowers.power.nanite.form.EnergyRules.SEED_THROW))),
			power(NanoFeatures.LAVA_SHELL, "lavashell", "Lava shell", Txt.s("power.lavashell.how", "happens by itself, when you fall into lava"),
				Txt.s("power.lavashell.more", "Your cubes harden into a glowing shell around you for up to 2 seconds: lava and fire can't hurt you inside it, and it"
					+ " pushes you up and back toward where you last stood. When it comes down your nanites put out the flames. Then it"
					+ " needs 30 seconds before it can come back, so it saves you from a slip, not a swim. It needs at least %s energy"
					+ " to come up, and cracks if your energy runs out.", amount(com.jaymospowers.power.nanite.server.LavaShellServer.LEAST)), "",
				Txt.s("power.lavashell.cost", "%s energy a second while it's up.", amount(com.jaymospowers.power.nanite.server.LavaShellServer.COST))),
			power(NanoFeatures.COCOON, "cocoon", "Nanite cocoon", Txt.s("power.cocoon.how", "happens by itself, when you die"),
				Txt.s("power.cocoon.more", "Die, and your nanites close round everything you carried in a cocoon beside your body. Nothing burns it, breaks"
					+ " it or blows it up, and in lava or a long fall it forms on solid ground near by. Right-click it to take everything back. Your"
					+ " team can open it too, and your party while you're in the game. Anyone else has to hold right-click and cut it open, about %s seconds bare-handed and half"
					+ " that with a blade, and looters who find it will cut into it as well. Near it you see a beam of light over it, and a scan"
					+ " shows it however far off it is. Up to %s at once: past that your things stay on your body.",
					com.jaymospowers.power.nanite.server.CocoonServer.CUT_TICKS / 20, com.jaymospowers.power.nanite.server.CocoonServer.MOST), "",
				Txt.s("power.cocoon.cost", "holds %s of your energy until it's opened.", amount(com.jaymospowers.power.nanite.form.EnergyRules.COCOON))),
			power(NanoFeatures.LIGHTNING, "lightning", "Draw lightning", Txt.s("power.lightning.how", "take a lightning rod in, then stand out in a thunderstorm"),
				"Out under the sky in a thunderstorm, lightning that would strike within 48 blocks of you strikes you instead. The rod"
					+ " grounds it through your cubes, so it doesn't hurt you or set you alight: your energy goes 50 past its most and drains"
					+ " back down over 30 seconds, your kinetic charge fills, and sparks run over you. It's still lightning: it lights fires,"
					+ " and hits anyone near you. With Channeling, a kinetic blast while you're overcharged calls down all its bolts, storm or"
					+ " not. Off, the rod only grounds lightning that happens to hit you.", null)
		);
	}

	/** A power whose "more" is already put together in the player's language (key filled in): the same, without looking it up. */
	private static Power power(final long bit, final String id, final String name, final String how, final String more, final String unused,
		final String cost) {
		return new Power(bit, Txt.s("power." + id, name), how, more + (cost != null ? cost(cost) : ""));
	}

	/** The scout swarm's limb thrusters, until the real thrusters open (Andy 2026-12-13; ThrustRules). */
	private static String limbThrusters(final float second) {
		return Txt.s("power.swarm.limbs", "Until the thrusters open, the swarm can also fly you on just your hands and feet: jump twice quickly, as"
			+ " for thrusters, and they pour into streams of cubes that push you along as fast as the swarm. Your whole body stays out in the"
			+ " open: mobs can target you, hits land %s times as hard, one of %s hearts or more scatters the streams and drops you, and"
			+ " letting go you sink slowly. Costs %s (%s on the boosters).",
			amount(com.jaymospowers.power.nanite.form.ThrustRules.LIMBS_HURT), amount(com.jaymospowers.power.nanite.form.ThrustRules.LIMBS_KNOCKOUT / 2.0F),
			energy(com.jaymospowers.power.nanite.form.EnergyRules.THRUST_START, com.jaymospowers.power.nanite.form.EnergyRules.LIMBS * second),
			amount(com.jaymospowers.power.nanite.form.EnergyRules.LIMBS_BOOST * second));
	}

	/** "1 energy for every 4 blocks", or "2 energy a block". */
	private static String perBlock(final float each) {
		return each >= 1.0F ? Txt.s("guide.energy_a_block", "%s energy a block", amount(each))
			: Txt.s("guide.energy_every_blocks", "1 energy for every %s blocks", amount(1.0F / each));
	}

	/** What a soft landing costs: "1 energy for each heart it saves", or "2 energy for each half heart it saves". */
	private static String heartCost() {
		final net.minecraft.world.entity.player.Player self = net.minecraft.client.Minecraft.getInstance().player;
		final float perHalfHeart = self != null ? com.jaymospowers.power.nanite.form.EnergyRules.perDamage(self) : com.jaymospowers.power.nanite.form.Upgrades.perDamage(0);
		return perHalfHeart >= 1.0F ? Txt.s("guide.energy_half_heart", "%s energy for each half heart it saves", amount(perHalfHeart))
			: Txt.s("guide.energy_heart", "%s energy for each heart it saves", amount(perHalfHeart * 2.0F));
	}
}
