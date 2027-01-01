package com.jaymoskingdoms.player.skills;

import com.jaymoskingdoms.ArtKeys;
import com.jaymoskingdoms.Fx;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.PowersCompat;
import com.jaymoskingdoms.bosses.Legendary;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.forms.Forms;
import com.jaymoskingdoms.night.vampires.NightGifts;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Brute's four berserker skills (RPG classes patch 3, docs/RpgClasses-Plan.md "rpg-classes-3"; Andy, 2026-12-02: "I intended for
 * brute to be a berserker type"), each a Fury perk ({@link Fury}) that, once learned, puts its skill on the RPG Series' skill bar
 * (Spell Engine, one more spell source beside the learned spells and the weapon forms: {@code jaymoskingdoms:brute_<skill>}, delivered
 * here). Spell Engine shows each one's wait on its slot; a skill that can't go delivers nothing, so its wait doesn't start. They are
 * martial, not spells: no words and no free hand needed ({@link SpellParts#engineBlocked}), so a Brute with an axe in each hand uses them.
 * <ul>
 * <li><b>Blood Price</b> (B3): pay {@link #BLOOD_PRICE} of your greatest health (never the last of it) for a blow twice as hard
 * ({@link #BLOOD_BLOW}, the next one within {@link #BLOOD_PRIMED} ticks), and absorption equal to the health paid for
 * {@link #BLOOD_WARD_TICKS} ticks.</li>
 * <li><b>Haul In</b> (B4): a {@link #HAUL_ARC}-degree sweep {@link #HAUL_REACH} blocks in front. Foes it hits are dragged
 * {@link #HAUL_PULL} blocks toward you and cracked: {@link #CRACK} less armour for {@link #CRACK_TICKS} ticks (an attribute
 * modifier on their armour).</li>
 * <li><b>Reckoning</b> (B5): absorption equal to the health you are missing, for {@link #RECKONING_TICKS} ticks; when it ends, half of
 * whatever is left of it ({@link #RECKONING_HEAL}) heals you.</li>
 * <li><b>Headsman's Leap</b> (B7): a leap of up to {@link #LEAP_REACH} blocks onto the foe you look at, and a blow as you land
 * ({@link #LEAP_BLOW} of your attack). A yellow tell first (Jaymo's Powers' {@code AttackTells.yellow}): it can't be blocked, only
 * parried or dodged. On a foe under {@link #CRIT_UNDER} of its health it is always a critical blow ({@link #CRIT}). On a downed
 * humanoid it is an execution, through Powers' own (its {@code Downed.execute}, the end of every finisher, credited to you); with a
 * cutting weapon and Executioner learned (the perk that opens the weapons' finishers), the head comes off first, as an axe's finisher
 * takes it ({@code Dismember.sever}).</li>
 * </ul>
 */
public final class BruteSkills {
	/** Blood Price: the share of greatest health paid, how much harder the next blow lands, how long it waits for it (ticks), how long the ward lasts (ticks). */
	static final float BLOOD_PRICE = 0.15F, BLOOD_BLOW = 2.0F;
	static final int BLOOD_PRIMED = 20 * 8, BLOOD_WARD_TICKS = 20 * 15;
	/** Haul In: reach (blocks), the arc (degrees, all of it), what each foe takes (times your attack), how far they're dragged (blocks), and how near they come at most. */
	static final double HAUL_REACH = 4.0, HAUL_ARC = 120.0, HAUL_PULL = 3.0, HAUL_CLOSEST = 1.5;
	static final float HAUL_DAMAGE = 0.75F;
	/** Haul In: a drag's speed for each block it should carry the foe along the ground (vanilla's ground friction slides a push about 2.2 times its speed). */
	static final double PULL_PER_BLOCK = 0.45, PULL_LIFT = 0.1;
	/** Haul In's crack: the share of armour lost, and for how long (ticks). */
	static final double CRACK = 0.2;
	static final int CRACK_TICKS = 20 * 6;
	/** Reckoning: how long the absorption lasts (ticks), and the share of what's left that heals as it ends. */
	static final int RECKONING_TICKS = 20 * 8;
	static final float RECKONING_HEAL = 0.5F;
	/** Headsman's Leap: reach (blocks), the crouch before it (ticks, the yellow tell held through it), speed (blocks a tick), the longest flight (ticks), how near is landed. */
	static final double LEAP_REACH = 8.0, LEAP_SPEED = 1.1, LEAP_ARRIVE = 2.2;
	static final int LEAP_WINDUP = 6, LEAP_TICKS = 24;
	/** Headsman's Leap: the blow (times your attack), the health share under which it always crits, and the crit's multiple. */
	static final float LEAP_BLOW = 1.5F, CRIT_UNDER = 0.3F, CRIT = 1.5F;
	/** An execution with no Powers to end it: a blow this large. */
	static final float EXECUTE_BLOW = 1000.0F;
	/** The Rage's colour, for the skills' effects. */
	static final int COLOUR = 0xC0301A, BLOOD = 0x8A0A12;
	/** Powers' {@code Guard.UNBLOCKABLE_TAG}: a blow thrown with this tag on its attacker can't be blocked (a yellow blow). */
	static final String UNBLOCKABLE_TAG = "jaymospowers.unblockable";
	/** The bar's spells: {@code jaymoskingdoms:brute_<skill>}. */
	static final String PREFIX = "brute_";
	static final String BLOOD_PRICE_SKILL = "blood_price", HAUL_IN_SKILL = "haul_in", RECKONING_SKILL = "reckoning", LEAP_SKILL = "headsmans_leap";
	/** The source's name in Spell Engine's list, and the custom delivery every skill names. */
	static final String SOURCE = "jaymoskingdoms_brute";
	static final Identifier HANDLER = JaymosKingdoms.id("brute_skill");
	/** The modifier ids: the wards' room for absorption, and the crack on a foe's armour. */
	static final String BLOOD_WARD_ID = "brute_blood_ward", RECKONING_ID = "brute_reckoning";
	static final Identifier CRACK_ID = JaymosKingdoms.id("brute_crack");

	/** A ward of absorption: how much of it is left, until when (game time), and the share that heals as it ends. */
	private static final class Ward {
		float left;
		final long until;
		final float heals;

		Ward(float left, long until, float heals) {
			this.left = left;
			this.until = until;
			this.heals = heals;
		}
	}

	/** A leap: at whom, when it leaves the ground, and when it gives up (game time). */
	private record Leap(LivingEntity target, long go, long until) {
	}

	private static final Map<UUID, Long> PRIMED = new HashMap<>();
	private static final Map<UUID, Ward> BLOOD_WARDS = new HashMap<>(), RECKONINGS = new HashMap<>();
	private static final Map<UUID, Leap> LEAPS = new HashMap<>();
	private static final Map<LivingEntity, Long> CRACKED = new WeakHashMap<>();

	private static java.lang.invoke.@Nullable MethodHandle yellow, execute, dismemberable;
	private static boolean lookedForPowers;

	private BruteSkills() {
	}

	public static void register() {
		ServerTickEvents.END_SERVER_TICK.register(BruteSkills::tick);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> forget(handler.player.getUUID()));
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			PRIMED.clear();
			BLOOD_WARDS.clear();
			RECKONINGS.clear();
			LEAPS.clear();
			CRACKED.clear();
		});
		if (FabricLoader.getInstance().isModLoaded("spell_engine")) {
			Hooks.init();
		}
	}

	private static void forget(UUID id) {
		PRIMED.remove(id);
		BLOOD_WARDS.remove(id);
		RECKONINGS.remove(id);
		LEAPS.remove(id);
	}

	// ---- the bar ----------------------------------------------------------------------------------------------------------

	/** The skill a spell id stands for ({@code jaymoskingdoms:brute_<skill>}), or null. */
	static @Nullable String skillOf(@Nullable Identifier spell) {
		if (spell == null || !spell.getNamespace().equals(JaymosKingdoms.MOD_ID) || !spell.getPath().startsWith(PREFIX)) {
			return null;
		}
		String name = spell.getPath().substring(PREFIX.length());
		return nodeOf(name) == null ? null : name;
	}

	/** Whether {@code spell} is one of the Brute's skills (martial: no words or free hand asked, {@link SpellParts#engineBlocked}). */
	public static boolean ours(@Nullable Identifier spell) {
		return skillOf(spell) != null;
	}

	/** The Fury perk that teaches {@code skill}, or null. */
	private static @Nullable String nodeOf(String skill) {
		return switch (skill) {
			case BLOOD_PRICE_SKILL -> Fury.BLOOD_PRICE;
			case HAUL_IN_SKILL -> Fury.HAUL_IN;
			case RECKONING_SKILL -> Fury.RECKONING;
			case LEAP_SKILL -> Fury.HEADSMANS_LEAP;
			default -> null;
		};
	}

	/** The skills on {@code player}'s bar: each one whose perk is learned. */
	public static List<String> spells(Player player) {
		List<String> out = new ArrayList<>();
		for (String skill : List.of(BLOOD_PRICE_SKILL, HAUL_IN_SKILL, RECKONING_SKILL, LEAP_SKILL)) {
			String node = nodeOf(skill);
			if (node != null && ClassTrees.has(player, node) > 0) {
				out.add(JaymosKingdoms.MOD_ID + ":" + PREFIX + skill);
			}
		}
		return out;
	}

	/** Casts {@code skill}: false when it can't go (the bar's wait doesn't start). */
	static boolean cast(ServerPlayer brute, String skill) {
		String node = nodeOf(skill);
		if (node == null || ClassTrees.has(brute, node) <= 0 || !brute.isAlive() || !(brute.level() instanceof ServerLevel level)) {
			return false;
		}
		return switch (skill) {
			case BLOOD_PRICE_SKILL -> bloodPrice(level, brute);
			case HAUL_IN_SKILL -> haulIn(level, brute);
			case RECKONING_SKILL -> reckoning(level, brute);
			case LEAP_SKILL -> leap(level, brute);
			default -> false;
		};
	}

	// ---- Blood Price -------------------------------------------------------------------------------------------------------

	private static boolean bloodPrice(ServerLevel level, ServerPlayer brute) {
		float paid = Math.min(brute.getMaxHealth() * BLOOD_PRICE, brute.getHealth() - 1.0F);
		if (paid <= 0.0F) {
			brute.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.brute.too_weak"));
			return false;
		}
		brute.setHealth(brute.getHealth() - paid);
		long now = level.getGameTime();
		PRIMED.put(brute.getUUID(), now + BLOOD_PRIMED);
		ward(brute, BLOOD_WARDS, BLOOD_WARD_ID, paid, now + BLOOD_WARD_TICKS, 0.0F);
		Vec3 at = brute.position().add(0.0, 1.0, 0.0);
		level.sendParticles(PowersCompat.blood(BLOOD, 1.2F), at.x, at.y, at.z, 18, 0.3, 0.4, 0.3, 0.0);
		Fx.ring(level, brute.position().add(0.0, 0.1, 0.0), 1.4F, COLOUR);
		level.playSound(null, brute.getX(), brute.getY(), brute.getZ(), SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH, SoundSource.PLAYERS, 1.0F, 0.6F);
		level.playSound(null, brute.getX(), brute.getY(), brute.getZ(), SoundEvents.PIGLIN_BRUTE_ANGRY, SoundSource.PLAYERS, 0.8F, 0.9F);
		return true;
	}

	/**
	 * (From {@link Fury#dealt}) {@code brute}'s own blow on {@code target}: Blood Price's doubled blow, spent on the first that
	 * lands after it.
	 */
	static float dealt(ServerPlayer brute, LivingEntity target, float amount) {
		Long primed = PRIMED.get(brute.getUUID());
		if (primed != null) {
			PRIMED.remove(brute.getUUID());
			if (primed >= brute.level().getGameTime()) {
				amount *= BLOOD_BLOW;
				brute.level().sendParticles(PowersCompat.blood(BLOOD, 1.4F), target.getX(), target.getY(0.6), target.getZ(), 14, 0.3, 0.3, 0.3, 0.0);
			}
		}
		return amount;
	}

	// ---- Haul In -----------------------------------------------------------------------------------------------------------

	private static boolean haulIn(ServerLevel level, ServerPlayer brute) {
		Vec3 look = brute.getLookAngle().multiply(1.0, 0.0, 1.0);
		if (look.lengthSqr() < 1.0E-4) {
			look = Vec3.directionFromRotation(0.0F, brute.getYRot());
		}
		look = look.normalize();
		double arc = Math.cos(Math.toRadians(HAUL_ARC / 2.0));
		float damage = (float) brute.getAttributeValue(Attributes.ATTACK_DAMAGE) * HAUL_DAMAGE;
		brute.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Fx.wave(level, brute.position().add(0.0, 0.9, 0.0), look, HAUL_REACH, 3.0F, COLOUR, 8);
		level.playSound(null, brute.getX(), brute.getY(), brute.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1.0F, 0.7F);
		for (LivingEntity foe : CombatArts.foes(level, brute, brute.getBoundingBox().inflate(HAUL_REACH + 1.0))) {
			Vec3 to = foe.position().subtract(brute.position()).multiply(1.0, 0.0, 1.0);
			double d = to.length();
			if (d > HAUL_REACH + foe.getBbWidth() / 2.0 || d > 1.0E-3 && to.scale(1.0 / d).dot(look) < arc || !brute.hasLineOfSight(foe)) {
				continue;
			}
			CombatArts.strike(level, brute, foe, damage);
			if (!foe.isAlive()) {
				continue;
			}
			double pull = Math.min(HAUL_PULL, d - HAUL_CLOSEST);
			if (pull > 0.0 && d > 1.0E-3 && !Legendary.boss(foe)) {
				Vec3 in = to.scale(-1.0 / d).scale(pull * PULL_PER_BLOCK);
				foe.setDeltaMovement(in.x, PULL_LIFT, in.z);
				foe.needsSync = true;
			}
			crack(level, foe);
		}
		return true;
	}

	/** Haul In's crack: {@code foe}'s armour is {@link #CRACK} less for {@link #CRACK_TICKS} ticks. */
	private static void crack(ServerLevel level, LivingEntity foe) {
		AttributeInstance armour = foe.getAttribute(Attributes.ARMOR);
		if (armour == null) {
			return;
		}
		armour.addOrUpdateTransientModifier(new AttributeModifier(CRACK_ID, -CRACK, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
		CRACKED.put(foe, level.getGameTime() + CRACK_TICKS);
		Vec3 at = foe.getBoundingBox().getCenter();
		level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 10, 0.25, 0.3, 0.25, 0.1);
		level.playSound(null, foe.getX(), foe.getY(), foe.getZ(), SoundEvents.ARMOR_EQUIP_CHAIN.value(), SoundSource.PLAYERS, 0.8F, 0.6F);
	}

	// ---- Reckoning ---------------------------------------------------------------------------------------------------------

	private static boolean reckoning(ServerLevel level, ServerPlayer brute) {
		float missing = brute.getMaxHealth() - brute.getHealth();
		if (missing < 1.0F) {
			brute.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.brute.unhurt"));
			return false;
		}
		ward(brute, RECKONINGS, RECKONING_ID, missing, level.getGameTime() + RECKONING_TICKS, RECKONING_HEAL);
		Fx.blast(level, brute.position().add(0.0, 1.0, 0.0), 1.6F, COLOUR);
		level.playSound(null, brute.getX(), brute.getY(), brute.getZ(), SoundEvents.RAVAGER_ROAR, SoundSource.PLAYERS, 0.8F, 1.3F);
		return true;
	}

	/** Gives {@code brute} {@code amount} absorption (with the room for it) until {@code until}, kept in {@code wards} under {@code id}. */
	private static void ward(ServerPlayer brute, Map<UUID, Ward> wards, String id, float amount, long until, float heals) {
		Ward old = wards.remove(brute.getUUID());
		if (old != null) {
			// a fresh ward replaces the old: what was left of it goes first
			brute.setAbsorptionAmount(Math.max(0.0F, brute.getAbsorptionAmount() - Math.min(old.left, brute.getAbsorptionAmount())));
		}
		Skills.modifier(brute, Attributes.MAX_ABSORPTION, id, amount, AttributeModifier.Operation.ADD_VALUE);
		brute.setAbsorptionAmount(brute.getAbsorptionAmount() + amount);
		wards.put(brute.getUUID(), new Ward(amount, until, heals));
	}

	/** Each ward's tick: it can't hold more than the absorption left; at its end what is left of it goes (Reckoning: half of it heals). */
	private static void wards(MinecraftServer server, Map<UUID, Ward> wards, String id) {
		for (Iterator<Map.Entry<UUID, Ward>> it = wards.entrySet().iterator(); it.hasNext();) {
			Map.Entry<UUID, Ward> e = it.next();
			ServerPlayer brute = server.getPlayerList().getPlayer(e.getKey());
			Ward ward = e.getValue();
			if (brute == null) {
				it.remove();
				continue;
			}
			ward.left = Math.min(ward.left, brute.getAbsorptionAmount());
			if (brute.isAlive() && brute.level().getGameTime() < ward.until) {
				continue;
			}
			it.remove();
			float left = Math.max(0.0F, ward.left);
			brute.setAbsorptionAmount(Math.max(0.0F, brute.getAbsorptionAmount() - left));
			Skills.modifier(brute, Attributes.MAX_ABSORPTION, id, 0.0, AttributeModifier.Operation.ADD_VALUE);
			if (ward.heals > 0.0F && left > 0.0F && brute.isAlive()) {
				brute.heal(left * ward.heals);
				brute.level().sendParticles(ParticleTypes.HEART, brute.getX(), brute.getY(1.0), brute.getZ(), 3, 0.3, 0.3, 0.3, 0.0);
			}
		}
	}

	// ---- Headsman's Leap ---------------------------------------------------------------------------------------------------

	private static boolean leap(ServerLevel level, ServerPlayer brute) {
		if (LEAPS.containsKey(brute.getUUID())) {
			return false;
		}
		LivingEntity foe = ArtKeys.sight(brute, LEAP_REACH, e -> !ArtKeys.mine(brute, e));
		if (foe == null) {
			ArtKeys.refuse(brute, "no_foe");
			return false;
		}
		long now = level.getGameTime();
		LEAPS.put(brute.getUUID(), new Leap(foe, now + LEAP_WINDUP, now + LEAP_WINDUP + LEAP_TICKS));
		tellYellow(level, brute);
		level.playSound(null, brute.getX(), brute.getY(), brute.getZ(), SoundEvents.PIGLIN_BRUTE_ANGRY, SoundSource.PLAYERS, 1.0F, 0.8F);
		return true;
	}

	private static void leaping(ServerPlayer brute, Leap leap) {
		ServerLevel level = brute.level();
		LivingEntity target = leap.target;
		long now = level.getGameTime();
		if (!brute.isAlive() || !target.isAlive() || target.level() != level || now >= leap.until) {
			LEAPS.remove(brute.getUUID());
			return;
		}
		if (now < leap.go) {
			// the crouch: still, gathering
			NightGifts.push(brute, new Vec3(0.0, Math.min(0.0, brute.getDeltaMovement().y), 0.0));
			return;
		}
		Vec3 centre = target.getBoundingBox().getCenter();
		Vec3 to = centre.subtract(brute.position().add(0.0, brute.getBbHeight() * 0.5, 0.0));
		if (to.length() > LEAP_ARRIVE) {
			// up and over the first half, then down onto them
			Vec3 aim = to.length() > LEAP_REACH * 0.5 ? to.add(0.0, 1.5, 0.0) : to;
			NightGifts.fallsSoftly(brute);
			NightGifts.push(brute, aim.normalize().scale(LEAP_SPEED));
			return;
		}
		LEAPS.remove(brute.getUUID());
		NightGifts.push(brute, Vec3.ZERO);
		land(level, brute, target);
	}

	/** The leap comes down on {@code target}: an execution on a downed humanoid, else the blow (always a crit on one nearly done). */
	private static void land(ServerLevel level, ServerPlayer brute, LivingEntity target) {
		brute.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
		Fx.ring(level, target.position().add(0.0, 0.1, 0.0), 1.8F, COLOUR);
		PowersCompat.shake(brute, 0.6F);
		// (a player the server won't let be executed takes the blow, if anything)
		if (downed(target) && humanoid(target) && PowersCompat.mayExecute(brute, target)) {
			execute(level, brute, target);
			return;
		}
		float amount = (float) brute.getAttributeValue(Attributes.ATTACK_DAMAGE) * LEAP_BLOW;
		boolean crit = target.getHealth() < target.getMaxHealth() * CRIT_UNDER;
		if (crit) {
			amount *= CRIT;
		}
		boolean tagged = brute.addTag(UNBLOCKABLE_TAG);
		try {
			target.damageCooldownTime = 0;
			target.hurtServer(level, brute.damageSources().playerAttack(brute), amount);
		} finally {
			if (tagged) {
				brute.removeTag(UNBLOCKABLE_TAG);
			}
		}
		Vec3 at = target.getBoundingBox().getCenter();
		if (crit) {
			level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 16, 0.3, 0.4, 0.3, 0.25);
			level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_CRIT, SoundSource.PLAYERS, 1.0F, 0.8F);
		}
		level.playSound(null, at.x, at.y, at.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.7F);
	}

	/** Whether {@code target} lies downed or helpless (Powers' downed, its crippled; Kingdoms' downed without Powers). */
	private static boolean downed(LivingEntity target) {
		return PowersCompat.downedState(target) > 0 || PowersCompat.helpless(target);
	}

	/**
	 * The execution: as a finisher ends ({@code Finishers}' killing beat), the head first if {@code brute} holds something that cuts
	 * and has learned Executioner, then the death, credited to {@code brute} ({@code Downed.execute}). Without Powers, a killing blow.
	 */
	public static void execute(ServerLevel level, ServerPlayer brute, LivingEntity target) {
		ItemStack held = brute.getMainHandItem();
		boolean cuts = held.is(Forms.AXES) || held.is(Forms.BLADES) || held.is(ItemTags.SWORDS);
		boolean headsman = cuts && (brute.isCreative() || Skills.rank(brute, Skills.Perk.EXECUTIONER) > 0);
		Vec3 neck = target.getEyePosition();
		if (headsman) {
			PowersCompat.sever(target, PowersCompat.HEAD_PART, brute);
		}
		if (target.isAlive() && !powersExecute(level, target, brute)) {
			target.damageCooldownTime = 0;
			target.hurtServer(level, brute.damageSources().playerAttack(brute), EXECUTE_BLOW);
		}
		PowersCompat.impactFrame(level, neck);
		level.playSound(null, neck.x, neck.y, neck.z, SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 1.0F, 0.5F);
	}

	// ---- Powers, by reflection (Kingdoms runs without it) ------------------------------------------------------------------

	private static void lookForPowers() {
		if (lookedForPowers) {
			return;
		}
		lookedForPowers = true;
		if (!FabricLoader.getInstance().isModLoaded("jaymospowers")) {
			return;
		}
		java.lang.invoke.MethodHandles.Lookup lookup = java.lang.invoke.MethodHandles.publicLookup();
		try {
			yellow = lookup.findStatic(Class.forName("com.jaymospowers.combat.AttackTells"), "yellow",
				java.lang.invoke.MethodType.methodType(void.class, ServerLevel.class, Vec3.class, int.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' yellow attack tell (older Powers?)", e);
		}
		try {
			execute = lookup.findStatic(Class.forName("com.jaymospowers.core.wounds.Downed"), "execute",
				java.lang.invoke.MethodType.methodType(void.class, ServerLevel.class, LivingEntity.class, Player.class));
			dismemberable = lookup.findStatic(Class.forName("com.jaymospowers.core.Dismember"), "canLoseParts",
				java.lang.invoke.MethodType.methodType(boolean.class, LivingEntity.class));
		} catch (ReflectiveOperationException | LinkageError e) {
			JaymosKingdoms.LOGGER.warn("Couldn't find Jaymo's Powers' executions (older Powers?)", e);
		}
	}

	/** The leap's yellow tell at {@code brute}, held through the crouch; a plain gold ring without Powers. */
	private static void tellYellow(ServerLevel level, ServerPlayer brute) {
		lookForPowers();
		Vec3 at = brute.getEyePosition().add(brute.getLookAngle().scale(0.5)).add(0.0, -0.2, 0.0);
		try {
			if (yellow != null) {
				yellow.invoke(level, at, LEAP_WINDUP);
				return;
			}
		} catch (Throwable e) {
			// the ring below
		}
		Fx.ring(level, at, 0.6F, 0xF2C230);
	}

	/** Powers' {@code Downed.execute}: false without it. */
	private static boolean powersExecute(ServerLevel level, LivingEntity target, ServerPlayer by) {
		lookForPowers();
		try {
			if (execute != null) {
				execute.invoke(level, target, (Player) by);
				return true;
			}
		} catch (Throwable e) {
			JaymosKingdoms.LOGGER.debug("Jaymo's Powers' execution failed", e);
		}
		return false;
	}

	/** Whether {@code target} is built like a person (Powers' {@code Dismember.canLoseParts}); without Powers, anyone Kingdoms downs is. */
	private static boolean humanoid(LivingEntity target) {
		lookForPowers();
		try {
			if (dismemberable != null) {
				return (boolean) dismemberable.invoke(target);
			}
		} catch (Throwable e) {
			return false;
		}
		return true;
	}

	// ---- the tick ----------------------------------------------------------------------------------------------------------

	private static void tick(MinecraftServer server) {
		wards(server, BLOOD_WARDS, BLOOD_WARD_ID);
		wards(server, RECKONINGS, RECKONING_ID);
		if (!LEAPS.isEmpty()) {
			for (Map.Entry<UUID, Leap> e : List.copyOf(LEAPS.entrySet())) {
				ServerPlayer brute = server.getPlayerList().getPlayer(e.getKey());
				if (brute == null) {
					LEAPS.remove(e.getKey());
				} else {
					leaping(brute, e.getValue());
				}
			}
		}
		if (!CRACKED.isEmpty()) {
			for (Iterator<Map.Entry<LivingEntity, Long>> it = CRACKED.entrySet().iterator(); it.hasNext();) {
				Map.Entry<LivingEntity, Long> e = it.next();
				LivingEntity foe = e.getKey();
				if (foe.isRemoved() || !foe.isAlive() || foe.level().getGameTime() >= e.getValue()) {
					AttributeInstance armour = foe.getAttribute(Attributes.ARMOR);
					if (armour != null) {
						armour.removeModifier(CRACK_ID);
					}
					it.remove();
				}
			}
		}
	}

	/** Kept apart so Spell Engine's classes load only when it's there. */
	private static final class Hooks {
		static void init() {
			net.spell_engine.internals.container.SpellContainerSource.addSource(new net.spell_engine.internals.container.SpellContainerSource.Entry(SOURCE,
				(player, name) -> {
					List<String> spells = spells(player);
					return spells.isEmpty() ? List.of() : List.of(new net.spell_engine.internals.container.SpellContainerSource.SourcedContainer(name, null,
						new net.spell_engine.api.spell.container.SpellContainer(net.spell_engine.api.spell.container.SpellContainer.ContentType.NONE, "", "", "", 0,
							spells, 0)));
				}, BruteSkills::spells), net.spell_engine.internals.container.SpellContainerSource.MAIN_HAND.name());
			net.spell_engine.api.spell.event.SpellHandlers.registerCustomDelivery(HANDLER, (level, spell, caster, targets, context, position) -> {
				String skill = skillOf(spell.unwrapKey().map(key -> key.identifier()).orElse(null));
				return skill != null && caster instanceof ServerPlayer player && cast(player, skill);
			});
		}
	}
}
