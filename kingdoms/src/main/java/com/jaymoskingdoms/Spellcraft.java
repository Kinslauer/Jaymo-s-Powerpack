package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Abilities;
import com.jaymoskingdoms.player.skills.ArcaneExtras;
import com.jaymoskingdoms.player.skills.ClassCasters;
import com.jaymoskingdoms.player.skills.ClassForks;
import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.player.skills.ClassTrees;
import com.jaymoskingdoms.player.skills.Classes.PlayerClass;
import com.jaymoskingdoms.bosses.Knowledge;
import com.jaymoskingdoms.player.skills.Classes;
import com.jaymoskingdoms.player.skills.PactArts;
import com.jaymoskingdoms.player.skills.Paths;
import com.jaymoskingdoms.player.skills.Sigils;
import com.jaymoskingdoms.player.skills.TreeLocks;
import com.jaymoskingdoms.player.skills.Warlocks;
import com.jaymoskingdoms.storm.StormShock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.6.0, stage 2) The casting classes' magic ({@link Classes}).
 *
 * <p><b>The Mage's staff:</b> a wizard's staff in a Mage's hand casts (right-click) the spell on it, one of those they
 * know ({@link Classes.Chosen#spells}); sneak and right-click turns to the next. A Mage casts harder than a scroll
 * ({@link #MAGE_POWER}) and each spell has its own cooldown. A Mage who reads a scroll learns its spell instead of
 * spending it ({@link #learn}); a scroll of a spell they know is read as anyone's.
 *
 * <p><b>The Sorcerer's Imbue:</b> on the {@code J} key a Sorcerer charges the blade in their hand with their element
 * (picked with the class: water, fire, earth, air, lightning or ice; 0.7.212 restoration; 0.7.231 death, {@link Necromancy}, and
 * blood, {@link Hemomancy}) for a while; every blow it lands carries the
 * element ({@link #strike}), and the blade trails its colour. (Class trees) The Imbue is held now and learned at Sorcerer level
 * 5; a tap throws the sigil ({@link Sigils}), which took the place of sneak and {@code J}'s bolt.
 *
 * <p>(0.7.49) The element lives on the blade itself ({@link Charge}, in the stack's custom data), not on the Sorcerer:
 * dropped, handed over or picked up from a corpse, it keeps burning in anyone's hand until it wears off. So a Sorcerer
 * keeps one imbued blade at a time; imbuing another takes the element out of the last one, wherever it is.
 */
public final class Spellcraft {
	/** A Mage's spells hit this much harder (and last longer) than a scroll's. */
	public static final float MAGE_POWER = 1.75F;
	/** (0.7.184) A Mage's boon, Echo: one staff cast in this many leaves no cooldown behind. */
	public static final int MAGE_ECHO_ONE_IN = 4;
	/** A Mage's cooldown for each spell (ticks). */
	static final Map<String, Integer> MAGE_COOLDOWN = Map.ofEntries(Map.entry("fire", 60), Map.entry("arcane", 40), Map.entry("warding", 20 * 45),
		Map.entry("draining", 20 * 8), Map.entry("raising", 20 * 90), Map.entry("mending", 20 * 6), Map.entry("sanctuary", 20 * 60),
		Map.entry("restoration", 20 * 60 * 5),
		// (0.7.231) death's and blood's
		Map.entry("blight", 20 * 10), Map.entry("whispers", 20 * 3), Map.entry("speak_with_dead", 20 * 20), Map.entry("deaths_door", 20 * 60 * 5), Map.entry("dominion", 20 * 60), Map.entry("reap_a_soul", 20 * 30), Map.entry("hemorrhage", 20 * 8),
		Map.entry("blood_grip", 20 * 6), Map.entry("frenzy", 20 * 60),
		// earth's, water's and air's (SorceryPicks)
		Map.entry("bulwark", 20 * 40), Map.entry("tide_pearl", 20 * 15), Map.entry("harrying_gale", 20 * 20));
	/** (0.7.212) An attuned player who isn't a Mage ({@link Mana}) casts from a staff only as hard as a scroll, and waits this much longer between casts. */
	static final float ATTUNED_POWER = 1.0F, ATTUNED_COOLDOWN = 1.5F;
	/** How long an imbued blade keeps its element (ticks); the Imbue's own cooldown; death's and blood's sneak keys'. */
	static final int IMBUE_TICKS = 20 * 120, IMBUE_COOLDOWN = 20 * 10, BOLT_COOLDOWN = 40;
	/** The elements' numbers: fire's burn (s) and extra damage; water's slow (ticks) and the hurt to what fears water;
	 * earth's stagger (ticks); air's lift; lightning's damage, how far it chains and to how many; ice's freeze (ticks). */
	static final float FIRE_SECONDS = 4.0F, FIRE_DAMAGE = 1.0F, WATER_DAMAGE = 6.0F, LIGHTNING_DAMAGE = 3.0F;
	public static final int WATER_SLOW = 60, EARTH_STAGGER = 40, ICE_FREEZE = 300, LIGHTNING_CHAIN = 2;
	/** (0.6.8) One blow in this many bursts with the element; the rest only spark. A thrown bolt always does. */
	static final int PROC_ONE_IN = 20;
	/** (0.6.8) Air instead lifts on every this-many-th blow, so the next one lands in the air: an air combo. */
	static final int AIR_EVERY = 2;
	/** (0.6.8) How long a lightning burst blinds, in ticks (0.3 s). */
	static final int LIGHTNING_BLIND = 6;
	static final double AIR_LIFT = 0.9, LIGHTNING_RANGE = 4.0;
	/** (0.7.60) Fire's burst catches up to {@code FIRE_SPREAD} more creatures within {@code FIRE_SPREAD_RANGE} (players
	 * spared), each lit for {@link #FIRE_SECONDS} and burnt for {@link #FIRE_DAMAGE}. */
	static final int FIRE_SPREAD = 3;
	static final double FIRE_SPREAD_RANGE = 4.0;
	/** (0.7.60) Ice's burst: its damage and slow (ticks), and the chill on creatures within {@code ICE_CHILL_RANGE} (players
	 * spared): their freeze and slow (ticks). */
	static final float ICE_DAMAGE = 2.0F;
	static final int ICE_SLOW = 80, ICE_CHILL_FREEZE = 140, ICE_CHILL_SLOW = 60, ICE_CHILL_COUNT = 4;
	static final double ICE_CHILL_RANGE = 3.0;

	/** Player → server: the Imbue key ({@code bolt}: with sneak, the bolt). */
	public record Imbue(boolean bolt) implements CustomPacketPayload {
		public static final Type<Imbue> TYPE = new Type<>(JaymosKingdoms.id("imbue"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Imbue> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.bolt), buf -> new Imbue(buf.readBoolean()));

		@Override
		public Type<Imbue> type() {
			return TYPE;
		}
	}

	/** Player → server: sneak and the class key held for {@link Abilities#HOLD_TICKS} ({@code second}: the second class's key). */
	public record Held(boolean second) implements CustomPacketPayload {
		public static final Type<Held> TYPE = new Type<>(JaymosKingdoms.id("class_key_held"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Held> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeBoolean(p.second), buf -> new Held(buf.readBoolean()));

		@Override
		public Type<Held> type() {
			return TYPE;
		}
	}

	/** The custom data key an imbued blade keeps its {@link Charge} under. */
	static final String CHARGE_KEY = "jaymoskingdoms_imbue";
	/** How often (ticks) a player's whole inventory is checked for blades whose element has gone out. */
	static final int SWEEP_EVERY = 20;

	/** An imbued blade's element: whose it is, until when, and which of their imbues ({@code stamp}, the game time of it). */
	public record Charge(UUID sorcerer, String name, String element, long until, long stamp) {
	}

	/** Sorcerer → their one imbued blade (its stamp) and when it wears off. A blade whose stamp isn't here has gone cold. */
	private record Current(long stamp, long until) {
	}

	private static final Map<UUID, Current> IMBUED = new HashMap<>();
	/** Blows landed since an air blade's last lift, by player. */
	private static final Map<UUID, Integer> AIR_BLOWS = new HashMap<>();

	private Spellcraft() {
	}

	public static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Imbue.TYPE, Imbue.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Imbue.TYPE, (payload, context) -> imbue(context.player(), payload.bolt()));
		PayloadTypeRegistry.serverboundPlay().register(Held.TYPE, Held.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Held.TYPE, (payload, context) -> Abilities.held(context.player(), payload.second()));
		Mana.register();
		com.jaymoskingdoms.spirits.Spirits.register();
		Restoration.register();
		Necromancy.register();
		Hemomancy.register();
		SorceryPicks.register();
		// the water, earth and air arts, the element staves and wands, and the Avatar (ElementArts)
		ElementArts.register();
		// (0.7.570) every other element absorbed and thrown as the blood is
		Absorption.register();
		// the Mage's staff (0.7.212: and an attuned caster's)
		UseItemCallback.EVENT.register((player, world, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			// (mage wands) a Sorcerer casts the spells they have kept through one, since a staff's spells aren't theirs to hold
			if (stack.getItem() instanceof MageWand && Classes.is(player, PlayerClass.SORCERER)) {
				if (player instanceof ServerPlayer sp && world instanceof ServerLevel level) {
					MageWand.sorcerer(sp, level, stack);
				}
				return InteractionResult.SUCCESS;
			}
			if (!Arcana.isStaff(stack) || !staffCaster(player)) {
				return InteractionResult.PASS;
			}
			if (player instanceof ServerPlayer sp && world instanceof ServerLevel level) {
				if (sp.isShiftKeyDown()) {
					turn(sp);
				} else {
					castStaff(sp, level, stack);
				}
			}
			return InteractionResult.SUCCESS;
		});
		// an imbued blade's blows
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, baseDamage, damageTaken, blocked) -> {
			// whoever swings it: the element is the blade's, not the hand's
			if (source.getEntity() instanceof LivingEntity attacker && source.getDirectEntity() == attacker && entity != attacker
				&& damageTaken > 0.0F && !blocked && entity.level() instanceof ServerLevel level) {
				String element = live(attacker.getMainHandItem(), level.getGameTime());
				if (element == null) {
					// (class trees) Twin Imbue: the off hand's blade burns too
					element = live(attacker.getOffhandItem(), level.getGameTime());
				}
				if (element == null) {
					return;
				}
				// (0.7.231) a death blade blights every blow it lands, a blood blade cuts
				if (element.equals("death")) {
					Necromancy.bladeBlow(entity);
				} else if (element.equals("blood")) {
					Hemomancy.bladeBlow(entity);
				}
				boolean burst;
				if (element.equals("air")) {
					int blows = AIR_BLOWS.merge(attacker.getUUID(), 1, Integer::sum);
					burst = blows % AIR_EVERY == 0;
				} else {
					burst = attacker.getRandom().nextInt(PROC_ONE_IN) == 0;
				}
				if (burst) {
					strike(level, attacker, entity, element, false);
				} else {
					level.sendParticles(particle(element), entity.getX(), entity.getY(0.6), entity.getZ(), 2, 0.2, 0.2, 0.2, 0.02);
				}
			}
		});
	}

	public static void clear() {
		IMBUED.clear();
		AIR_BLOWS.clear();
		StormArts.clear();
		SorceryPicks.clear();
		// the water, earth and air arts (ElementArts)
		ElementArts.clear();
	}

	/** Updraft ({@link AirArts}): {@code player}'s next blow with an air blade lifts, whatever count the blows were at. */
	static void primeAir(UUID player) {
		int c = AIR_BLOWS.getOrDefault(player, 0);
		AIR_BLOWS.put(player, c + (AIR_EVERY - 1 - Math.floorMod(c, AIR_EVERY)));
	}

	// ---- the Mage -----------------------------------------------------------------------------------------------

	/**
	 * (0.7.212) Who casts from a staff: a Mage, or anyone attuned ({@link Mana}) but a Sorcerer, whose magic is their
	 * {@code J}.
	 */
	static boolean staffCaster(Player player) {
		return Classes.is(player, PlayerClass.MAGE) || ClassCasters.caster(player) || Mana.attuned(player) && !Classes.is(player, PlayerClass.SORCERER);
	}

	/** A Cleric's, a Druid's or a Warlock's focus in hand casts the spell it is turned to ({@link CastingFocus}). */
	public static void castFocus(ServerPlayer player, ServerLevel level, ItemStack focus) {
		if (ClassCasters.caster(player)) {
			castStaff(player, level, focus);
		}
	}

	/** A focus casts {@code spell} (one of its holder's), not the one it is turned to: a Cleric's medallion board ({@link MedallionBoard}). */
	public static void castFocus(ServerPlayer player, ServerLevel level, ItemStack focus, String spell) {
		if (ClassCasters.caster(player)) {
			castStaff(player, level, focus, spell);
		}
	}

	/** Turns a focus to the next spell its holder knows. */
	public static void turnFocus(ServerPlayer player) {
		if (ClassCasters.caster(player)) {
			turn(player);
		}
	}

	/**
	 * A Mage (0.7.212: or another staff caster) reading a scroll of a spell they don't know: they learn it. False for anyone
	 * else, or a spell they know.
	 */
	static boolean learn(ServerPlayer player, String spell) {
		Classes.Chosen c = Classes.of(player);
		if (!staffCaster(player) || c.spells().contains(spell) || !ClassCasters.mayLearn(player, spell)) {
			return false;
		}
		if (!Knowledge.has(player, Knowledge.HIGHER_ARTS)) {
			// (0.7.492) learning a spell for good is a higher art (Knowledge 4): until then the scroll is read once, as anyone's
			Knowledge.refuse(player, Knowledge.HIGHER_ARTS);
			return false;
		}
		List<String> spells = new ArrayList<>(c.spells());
		spells.add(spell);
		player.setAttached(Classes.CLASS, new Classes.Chosen(c.cls(), c.option(), List.copyOf(spells), c.selected()));
		ServerLevel level = (ServerLevel) player.level();
		level.sendParticles(Fx.GLYPH, player.getX(), player.getY() + 1.2, player.getZ(), 40, 0.4, 0.5, 0.4, 0.8);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.4F);
		player.sendSystemMessage(Component.translatable("message.jaymoskingdoms.spell.learned", spellName(spell)).withStyle(ChatFormatting.LIGHT_PURPLE));
		ClassTrees.give(player, Classes.PlayerClass.MAGE, ClassTrees.XP_SCROLL);
		return true;
	}

	public static Component spellName(String spell) {
		return Component.translatable("class.jaymoskingdoms.option." + spell);
	}

	/** Turns the staff to the next spell the Mage knows. */
	private static void turn(ServerPlayer player) {
		Classes.Chosen c = Classes.of(player);
		if (c.spells().size() < 2) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spell.only", spellName(c.spell())));
			return;
		}
		Classes.Chosen next = new Classes.Chosen(c.cls(), c.option(), c.spells(), Math.floorMod(c.selected() + 1, c.spells().size()));
		player.setAttached(Classes.CLASS, next);
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.spell.turned", spellName(next.spell())));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8F, 1.2F);
	}

	private static void castStaff(ServerPlayer player, ServerLevel level, ItemStack staff) {
		castStaff(player, level, staff, Classes.of(player).spell());
	}

	private static void castStaff(ServerPlayer player, ServerLevel level, ItemStack staff, String spell) {
		if (spell.isEmpty() || ElementSpells.lanceKey(player)) {
			return;
		}
		if (player.getCooldowns().isOnCooldown(staff)) {
			return;
		}
		if (spell.equals(MageSchools.STONEWINGS) && !PowersCompat.godTierReady(player, spell)) {
			return;
		}
		// (0.7.212) mana first: a Mage casts harder than anyone else attuned
		boolean mage = Classes.is(player, PlayerClass.MAGE);
		// (0.7.231) blood spells are paid in blood, not mana
		boolean blood = ForbiddenArts.blood(spell);
		// a Warlock's magic is bought from a patron, in pact slots, not mana ({@link Warlocks})
		boolean pact = ClassCasters.pact(player, spell);
		float cost = pact ? 0.0F : blood ? Hemomancy.cost(spell) : Mana.cost(spell);
		// (class trees) the Warlock's Arcanum: once a day, sneaking, a great cast with no slot and no debt
		boolean arcanum = pact && PactArts.arcanum(player);
		// (class trees) the Hand of the Patron: after a debt settled and a rest, one cast for nothing
		boolean free = pact && !arcanum && ArcaneExtras.handReady(player);
		if (!arcanum && !free && (pact ? !Warlocks.afford(player) : !blood && !Mana.afford(player, cost) || blood && !pact && player.getHealth() - cost < Hemomancy.MIN_LEFT && !player.isCreative())) {
			if (blood && !pact) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.blood.too_little").withStyle(ChatFormatting.DARK_RED));
			}
			return;
		}
		// words, a free hand and what the spell spends
		if (!SpellParts.allow(player, spell, null)) {
			return;
		}
		// (class trees) a Warder's wards last longer
		float wardPower = mage ? ClassForks.wardPower(player, spell) : 1.0F;
		if (!Arcana.cast(spell, level, player, ClassCasters.power(player, mage, ATTUNED_POWER) * wardPower * (blood && !pact ? Hemomancy.power(player) : 1.0F)
			* (arcanum ? PactArts.ARCANUM_POWER : 1.0F) * MageWand.power(staff))) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.scroll_no_target"));
			return;
		}
		SpellParts.spend(player, spell);
		if (arcanum) {
			PactArts.arcanumCast(player, level);
		} else if (free) {
			ArcaneExtras.handSpent(player, level);
		} else if (pact) {
			Warlocks.pay(player, spell);
		} else if (blood) {
			Hemomancy.pay(player, cost);
		} else {
			Mana.take(player, cost);
		}
		// (class trees) a Battlemage's shield stays up through the cast
		ArcaneExtras.cast(player);
		Casting.gesture(player, Casting.of(spell), Casting.colour(spell));
		level.sendParticles(Fx.GLYPH, player.getX(), player.getY() + 1.2, player.getZ(), 16, 0.3, 0.4, 0.3, 0.5);
		if (!mage && "wind".equals(PowersCompat.power(player))) {
			// (0.7.477) a Wind Controller's magic only ever goes out through the wind: a gust carries the spell off the staff
			net.minecraft.world.phys.Vec3 look = player.getViewVector(1.0F);
			for (int i = 1; i <= 4; i++) {
				level.sendParticles(ParticleTypes.GUST, player.getX() + look.x * i, player.getEyeY() + look.y * i, player.getZ() + look.z * i, 1, 0.1, 0.1, 0.1, 0.0);
			}
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BREEZE_WIND_CHARGE_BURST, SoundSource.PLAYERS, 0.5F, 1.3F);
		}
		if (mage && player.getRandom().nextInt(MAGE_ECHO_ONE_IN) == 0) {
			// the spell echoes: no cooldown this time
			level.sendParticles(Fx.LIGHT, player.getX(), player.getY() + 1.2, player.getZ(), 10, 0.4, 0.5, 0.4, 0.05);
		} else {
			// the water, earth and air arts' own waits (ElementArts)
			int cooldown = MAGE_COOLDOWN.getOrDefault(spell, NewSpells.COOLDOWN.getOrDefault(spell, MageSchools.wait(spell, ElementArts.wait(spell, 40))));
			player.getCooldowns().addCooldown(staff, Math.round(cooldown * ClassCasters.cooldown(player, mage, ATTUNED_COOLDOWN) * MageWand.cooldown(staff)));
		}
		MageWand.glint(level, player, staff);
		afterCast(player, level, spell);
	}

	// ---- the Sorcerer ---------------------------------------------------------------------------------------------

	/** The charge a stack carries, read as it is (it may have worn off or gone cold): null for none. */
	public static @Nullable Charge charge(ItemStack stack) {
		if (stack.isEmpty()) {
			return null;
		}
		CustomData data = stack.get(DataComponents.CUSTOM_DATA);
		if (data == null) {
			return null;
		}
		return data.copyTag().getCompound(CHARGE_KEY).flatMap(t -> t.getString("sorcerer").map(id -> {
			try {
				return new Charge(UUID.fromString(id), t.getStringOr("name", ""), t.getStringOr("element", ""),
					t.getLongOr("until", 0L), t.getLongOr("stamp", 0L));
			} catch (IllegalArgumentException e) {
				return null;
			}
		})).orElse(null);
	}

	/** The element still burning in a stack at {@code now}, or null: worn off, or its Sorcerer has imbued another since. */
	static @Nullable String live(ItemStack stack, long now) {
		Charge c = charge(stack);
		if (c == null || c.until() <= now || c.element().isEmpty()) {
			return null;
		}
		Current current = IMBUED.get(c.sorcerer());
		// no entry: the server restarted since (or it ran out); the blade's own clock decides
		return current == null || current.stamp() == c.stamp() ? c.element() : null;
	}

	private static void write(ItemStack stack, Charge c) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> {
			CompoundTag t = new CompoundTag();
			t.putString("sorcerer", c.sorcerer().toString());
			t.putString("name", c.name());
			t.putString("element", c.element());
			t.putLong("until", c.until());
			t.putLong("stamp", c.stamp());
			tag.put(CHARGE_KEY, t);
		});
	}

	/** Takes any imbued element out of {@code stack} (a dispel); true if there was one. */
	static boolean unimbue(ItemStack stack) {
		if (charge(stack) == null) {
			return false;
		}
		strip(stack);
		return true;
	}

	private static void strip(ItemStack stack) {
		CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(CHARGE_KEY));
	}

	/** Takes a dead charge off a stack; true if there was one. */
	private static boolean stripIfDead(ItemStack stack, long now) {
		if (charge(stack) != null && live(stack, now) == null) {
			strip(stack);
			return true;
		}
		return false;
	}

	/** The Sorcerer's element (as a first class or a second), or "" for anyone else. */
	public static String element(ServerPlayer player) {
		return Classes.optionOf(player, PlayerClass.SORCERER);
	}

	/** A blade the Imbue takes: a sword, or anything the classes count as a blade. */
	public static boolean blade(ItemStack stack) {
		return stack.is(ItemTags.SWORDS) || stack.is(ClassPerks.LIGHT_BLADES) || stack.is(ClassPerks.TWO_HANDED);
	}

	public static void imbue(ServerPlayer player, boolean bolt) {
		// the key is every class's own button: the second set of classes answer it before the Sorcerer's imbue does
		if (Abilities.key(player, bolt)) {
			return;
		}
		sorcerer(player, bolt);
	}

	/**
	 * The Sorcerer's own answer to the class key (class trees, {@link Sigils}): a tap throws the sigil, off the blade or
	 * from the open hand, whatever the element; sneak and the key their element's own key or, with Ward Sigil, lays a sigil
	 * on the ground, and throws the sigil when there's neither (where the old bolt was). Holding the key imbues the blade
	 * ({@link #holdImbue}); sneak and the key held is the element's open-hand working ({@link #working}). Death's tap
	 * raises a body and restoration's keys heal, as before.
	 */
	public static void sorcerer(ServerPlayer player, boolean bolt) {
		String element = element(player);
		if (element.isEmpty() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		// (Andy's skill-tree locks) death and blood are the Forbidden Arts; the element's own workings come with Absorbing
		// (the old Sorcery perk); the sigil is every Sorcerer's from the start
		if (ForbiddenArts.forbidden(element) && !TreeLocks.check(player, TreeLocks.Lock.FORBIDDEN)) {
			return;
		}
		// a cast in the window is answered first, if they know counterspell
		if (Counterspell.key(player, level)) {
			return;
		}
		boolean arts = TreeLocks.has(player, TreeLocks.Lock.SORCERY);
		if (!bolt && element.equals("death")) {
			// (Andy 2026-11-14: "they shouldnt get a blade imbuement") death's tap raises a body instead
			Necromancy.tapKey(player, level);
			return;
		}
		if (element.equals(WildMagic.WILD)) {
			// the wild bloodline's sigil takes a different element every time (their Hide and Wellspring follow it)
			element = WildMagic.element(level.getRandom());
			ArcaneExtras.wildCast(player, element);
		}
		// (Mythos p4) a blank blueprint in hand takes the element instead
		if (com.jaymoskingdoms.powder.Explosives.inscribe(player, element)) {
			return;
		}
		if (element.equals("restoration")) {
			// (0.7.212) the healer's keys: Mend, and Renewal or Rekindle; their healing is their sigil, theirs from the start
			Restoration.key(player, level, bolt);
			return;
		}
		if (bolt) {
			// (0.7.231) death and blood have keys of their own first: Reap or Raise; Grip or Hemorrhage
			// (patch 6) lightning's: Bolt Step when no one is in sight
			if (arts && element.equals("blood") && BruteRite.key(player, level)) {
				return;
			}
			if (arts && (element.equals("death") && Necromancy.key(player, level) || element.equals("blood") && Hemomancy.key(player, level)
				|| element.equals("lightning") && StormArts.stepKey(player, level))) {
				return;
			}
			if (ClassTrees.has(player, Sigils.WARD) > 0) {
				Sigils.ward(player, level, element);
				return;
			}
			// water's, earth's and air's quick art: Spring Burst, Stone Skin, Updraft (ElementArts)
			if (ElementArts.sneakKey(player, level, element)) {
				return;
			}
			Sigils.cast(player, level, element, false);
			return;
		}
		// (Mythos c2) a fire Sorcerer's Flame Volley, while it's ready, is thrown in the sigil's place
		if ("fire".equals(element(player)) && FireVolleys.tap(player, level)) {
			return;
		}
		Sigils.cast(player, level, element, false);
	}

	/**
	 * The element a Sorcerer's skill-bar entry works with ({@link BarAbilities}), once what the class key asks first is asked:
	 * a Fire Lance's knot is shoved, the Forbidden Arts are learned for death and blood, and {@code working} (all but the
	 * sigil and the healer's keys) wants Absorbing. Null when it goes no further.
	 */
	public static @Nullable String barElement(ServerPlayer player, boolean working) {
		String element = element(player);
		if (element.isEmpty() || player.isSpectator() || !player.isAlive() || ElementSpells.lanceKey(player)
			|| ForbiddenArts.forbidden(element) && !TreeLocks.check(player, TreeLocks.Lock.FORBIDDEN)
			|| working && !TreeLocks.check(player, TreeLocks.Lock.SORCERY)) {
			return null;
		}
		return element;
	}

	/** The skill bar's Sigil and Ward Sigil: the sigil thrown, or ({@code ward}) laid on the ground, whatever else the class key would do. */
	public static void barSigil(ServerPlayer player, boolean ward) {
		String element = barElement(player, false);
		if (element == null || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		if (element.equals(WildMagic.WILD)) {
			element = WildMagic.element(level.getRandom());
			ArcaneExtras.wildCast(player, element);
		}
		if (ward) {
			Sigils.ward(player, level, element);
		} else {
			Sigils.cast(player, level, element, false);
		}
	}

	/** The spells {@code player} could put on the skill bar: those kept as a Sorcerer, and those a staff or a focus casts for them. */
	public static List<String> barSpells(ServerPlayer player) {
		List<String> out = new ArrayList<>(ElementSpells.known(player));
		if (staffCaster(player)) {
			for (String spell : Classes.of(player).spells()) {
				if (!spell.isEmpty() && !out.contains(spell)) {
					out.add(spell);
				}
			}
		}
		return out;
	}

	/**
	 * A spell on the skill bar ({@link BarAbilities}): a Sorcerer's kept spell as the Magic screen casts it, and a staff caster's
	 * through the staff, wand or focus in either hand, as if it were turned to that spell.
	 */
	public static void barSpell(ServerPlayer player, String spell) {
		if (player.isSpectator() || !player.isAlive() || !(player.level() instanceof ServerLevel level) || !barSpells(player).contains(spell)) {
			return;
		}
		if (spell.equals(DeathsRaiment.ID) && DeathsRaiment.off(player)) {
			// (the staff it was cast from waits with the rest, so it ends without one in hand)
			return;
		}
		if (ElementSpells.known(player).contains(spell)) {
			ElementSpells.castKnown(player, level, spell);
			return;
		}
		for (net.minecraft.world.InteractionHand hand : net.minecraft.world.InteractionHand.values()) {
			ItemStack held = player.getItemInHand(hand);
			if (Arcana.isStaff(held) || held.getItem() instanceof CastingFocus && ClassCasters.caster(player)) {
				castStaff(player, level, held, spell);
				return;
			}
		}
		player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.bar.no_staff").withStyle(ChatFormatting.GRAY));
	}

	/** The elements with a working on sneak and the key held ({@link #working}). */
	public static boolean hasWorking(String element) {
		return "lightning".equals(element) || SorceryPicks.spellOf(element) != null;
	}

	/**
	 * Sneak and the class key held: the element's own working, which comes with Absorbing (lightning's Storm Ring, earth's
	 * Bulwark, water's Tide Pearl, air's Harrying Gale; they were on the tap with no blade in hand, which is the sigil's
	 * now). False when they have none, and sneak and the key answers as a tap.
	 */
	public static boolean working(ServerPlayer player) {
		String element = element(player);
		if (!hasWorking(element) || !TreeLocks.has(player, TreeLocks.Lock.SORCERY) || !(player.level() instanceof ServerLevel level)) {
			return false;
		}
		// a cast in the window is answered first, if they know counterspell
		if (Counterspell.key(player, level)) {
			return true;
		}
		return element.equals("lightning") ? StormArts.ring(player, level) : SorceryPicks.key(player, level, element);
	}

	/**
	 * The class key held (class trees: Imbue, level 5): the blade in hand soaks up the element for {@link #IMBUE_TICKS}
	 * (twice that with Lingering Imbue; the off hand's blade too with Twin Imbue). With Elemental Burst, held on a blade
	 * already burning, the imbue ends early in a blast round you ({@link Sigils#burst}).
	 */
	public static void suitStrike(ServerPlayer wearer, LivingEntity foe, String element) {
		if (wearer.level() instanceof ServerLevel level) strike(level, wearer, foe, element, false);
	}

	private static boolean imbueSuit(ServerPlayer caster, ServerLevel level, String element) {
		if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("jaymospowers")) return false;
		for (ServerPlayer wearer : level.players()) {
			if (wearer == caster || !wearer.isShiftKeyDown() || wearer.distanceToSqr(caster) > 16
				|| !caster.hasLineOfSight(wearer) || caster.getLookAngle().dot(wearer.getBoundingBox().getCenter()
					.subtract(caster.getEyePosition()).normalize()) < 0.94) continue;
			try {
				var method = Class.forName("com.jaymospowers.power.nanite.server.SuitWork")
					.getMethod("imbue", ServerPlayer.class, String.class, boolean.class);
				if (!Boolean.TRUE.equals(method.invoke(null, wearer, element, false))) continue;
				if (!ClassTrees.check(caster, Sigils.IMBUE) || caster.getCooldowns().isOnCooldown(Arcana.WIZARD_STAFF.getDefaultInstance())
					|| !pay(caster, element, "imbue")) return true;
				method.invoke(null, wearer, element, true);
				caster.getCooldowns().addCooldown(Arcana.WIZARD_STAFF.getDefaultInstance(), Paths.imbueCooldown(caster, IMBUE_COOLDOWN));
				Casting.gesture(caster, Casting.Gesture.SWEEP, Absorption.colour(element));
				afterCast(caster, level, element);
				return true;
			} catch (ReflectiveOperationException | LinkageError unavailable) {
				return false;
			}
		}
		return false;
	}

	public static void holdImbue(ServerPlayer player) {
		String element = element(player);
		if (element.isEmpty() || element.equals("death") || element.equals("restoration") || !(player.level() instanceof ServerLevel level)) {
			// death takes no blade imbuement (Andy), restoration's blade never takes a charge
			return;
		}
		if (ForbiddenArts.forbidden(element) && !TreeLocks.check(player, TreeLocks.Lock.FORBIDDEN)) {
			return;
		}
		ItemStack held = player.getMainHandItem();
		if (imbueSuit(player, level, element)) return;
		// an element staff or wand of their own element takes the imbue as a blade does (ElementStaves)
		if (!blade(held) && !ElementStaves.focus(player, held)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.imbue.no_blade"));
			return;
		}
		if (!ClassTrees.check(player, Sigils.IMBUE)) {
			return;
		}
		long now = level.getGameTime();
		Charge had = charge(held);
		boolean sameBlade = had != null && had.sorcerer().equals(player.getUUID()) && live(held, now) != null;
		if (sameBlade && ClassTrees.has(player, Sigils.BURST) > 0) {
			// Elemental Burst: the imbue let go all at once, harder the more of it was left
			endImbue(player);
			Sigils.burst(player, level, had.element(), (had.until() - now) / (float) Math.max(1L, had.until() - had.stamp()));
			return;
		}
		if (element.equals(WildMagic.WILD)) {
			element = WildMagic.element(level.getRandom());
			ArcaneExtras.wildCast(player, element);
		}
		if (player.getCooldowns().isOnCooldown(Arcana.WIZARD_STAFF.getDefaultInstance())) {
			return;
		}
		if (!pay(player, element, "imbue")) {
			return;
		}
		Current before = IMBUED.get(player.getUUID());
		// one blade at a time: this one takes the element, the last one goes cold wherever it is
		int lasts = Paths.imbueTicks(player, IMBUE_TICKS);
		if (ClassTrees.has(player, Sigils.LINGER) > 0) {
			lasts = Math.round(lasts * Sigils.LINGER_FACTOR);
		}
		IMBUED.put(player.getUUID(), new Current(now, now + lasts));
		Charge charge = new Charge(player.getUUID(), player.getGameProfile().name(), element, now + lasts, now);
		write(held, charge);
		if (ClassTrees.has(player, Sigils.TWIN) > 0 && blade(player.getOffhandItem())) {
			// Twin Imbue: the same imbue (one stamp) burns in both hands
			write(player.getOffhandItem(), charge);
		}
		Inventory inv = player.getInventory();
		for (int i = 0; i < inv.getContainerSize(); i++) {
			stripIfDead(inv.getItem(i), now);
		}
		player.getCooldowns().addCooldown(Arcana.WIZARD_STAFF.getDefaultInstance(), Paths.imbueCooldown(player, IMBUE_COOLDOWN));
		Casting.gesture(player, Casting.Gesture.SWEEP, Absorption.colour(element));
		level.sendParticles(particle(element), player.getX(), player.getY() + 1.0, player.getZ(), 30, 0.4, 0.6, 0.4, 0.05);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), sound(element), SoundSource.PLAYERS, 0.8F, 1.1F);
		boolean moved = !sameBlade && before != null && before.until() > now;
		player.sendOverlayMessage(Component.translatable(moved ? "message.jaymoskingdoms.imbue.moved" : "message.jaymoskingdoms.imbue.done", spellName(element)));
		afterCast(player, level, element);
	}

	/** Ends {@code player}'s imbue now: their blade (both, with Twin Imbue) goes cold. */
	static void endImbue(ServerPlayer player) {
		IMBUED.remove(player.getUUID());
		for (ItemStack stack : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
			Charge c = charge(stack);
			if (c != null && c.sorcerer().equals(player.getUUID())) {
				strip(stack);
			}
		}
	}

	/** The element burning in a blade {@code player} holds (either hand) that is their own imbue, or null. */
	public static @Nullable String ownImbue(ServerPlayer player) {
		long now = player.level().getGameTime();
		for (ItemStack stack : new ItemStack[] {player.getMainHandItem(), player.getOffhandItem()}) {
			Charge c = charge(stack);
			if (c != null && c.sorcerer().equals(player.getUUID()) && live(stack, now) != null) {
				return c.element();
			}
		}
		return null;
	}

	/** (0.7.231) A Sorcerer's key paid for: in mana, or (blood) in blood ({@link Hemomancy#pay}). */
	public static boolean pay(ServerPlayer player, String element, String what) {
		// (0.7.465) the spirit stays a death or blood Sorcerer's hand (the Grue is near)
		if (ForbiddenArts.forbidden(element) && ForbiddenArts.stayed(player)) {
			return false;
		}
		return element.equals("blood") ? Hemomancy.pay(player, Hemomancy.cost(what)) : Mana.cast(player, what);
	}

	/** (0.7.231) After a cast: sorcery where a realm frowns on it; death and blood magic are forbidden everywhere ({@link ForbiddenArts}). */
	public static void afterCast(ServerPlayer player, ServerLevel level, String spellOrElement) {
		// (class trees) a cast is the caster's class experience: a Sorcerer's element, else a Mage's spell
		if (Classes.PlayerClass.SORCERER.options.contains(spellOrElement)) {
			ClassTrees.giveEvery(player, Classes.PlayerClass.SORCERER, ClassTrees.XP_SIGIL, "cast", 20L);
		} else {
			ClassTrees.giveEvery(player, Classes.PlayerClass.MAGE, ClassTrees.XP_SPELL, "cast", 20L);
			// a Cleric's prayers: friends healed and blessed
			ClassTrees.giveEvery(player, Classes.PlayerClass.CLERIC, ClassTrees.XP_HEAL, "cast", 20L);
		}
		Paths.cast(player, level);
		// the Avatar: restoration's landed cast may wake its echo (the other elements wake on the blow, Avatar)
		Avatar.afterCast(player, level, spellOrElement);
		// a cast may surge into something else (the wild bloodline, a cursed place)
		WildMagic.cast(player, level);
		// (0.7.244) the caster's aura ripples with what the cast is for (an element's blade or bolt: harm; restoration: healing)
		Mana.ripple(player, Mana.intent(spellOrElement));
		if (ForbiddenArts.forbidden(spellOrElement)) {
			ForbiddenArts.cast(player, level, ForbiddenArts.blood(spellOrElement), 0);
		} else {
			Theft.sorcery(player, level, player.blockPosition());
		}
	}

	/** {@code element} bursting on a blow {@code player} landed on {@code target} ({@code bolt}: thrown, not struck). */
	public static void strike(ServerLevel level, LivingEntity player, LivingEntity target, String element, boolean bolt) {
		if (player instanceof ServerPlayer sp) {
			// (class trees) a sigil or an imbued blow that lands
			ClassTrees.giveBlow(sp, Classes.PlayerClass.SORCERER, ClassTrees.XP_SIGIL);
		}
		// the fire and ice Sorcerers' tree passives: how hard it bites the scorched or chilled, then what the strike lays
		float bite = SorcererElements.taken(target, element);
		if (player instanceof ServerPlayer sp) {
			SorcererElements.struck(sp, target, element);
		}
		Vec3 away = target.position().subtract(player.position()).normalize();
		switch (element) {
			case "fire" -> {
				Fx.spectacle("D1", level, target.position(), "nextsoft01/magicfire1", 0.65F, 22); // D1
				target.igniteForSeconds(FIRE_SECONDS);
				target.hurtServer(level, level.damageSources().indirectMagic(player, player), FIRE_DAMAGE * bite);
				// (0.7.60) the flames leap to what's near
				int caught = 0;
				for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(FIRE_SPREAD_RANGE),
					e -> e != target && e != player && e.isAlive() && !(e instanceof ServerPlayer) && !e.fireImmune())) {
					other.igniteForSeconds(FIRE_SECONDS);
					other.hurtServer(level, level.damageSources().indirectMagic(player, player), FIRE_DAMAGE);
					level.sendParticles(ParticleTypes.FLAME, other.getX(), other.getY(0.6), other.getZ(), 8, 0.2, 0.3, 0.2, 0.03);
					if (++caught >= FIRE_SPREAD) {
						break;
					}
				}
			}
			case "water" -> {
				target.clearFire();
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, WATER_SLOW, 1), player);
				if (target.isSensitiveToWater() || target.fireImmune()) {
					target.hurtServer(level, level.damageSources().indirectMagic(player, player), WATER_DAMAGE);
				}
			}
			case "earth" -> {
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, EARTH_STAGGER, 2), player);
				target.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, EARTH_STAGGER, 0), player);
				target.setDeltaMovement(target.getDeltaMovement().add(away.x * 0.6, -0.4, away.z * 0.6));
				target.syncVelocity = true;
			}
			case "air" -> {
				Fx.spectacle("D1", level, target.position(), "nextsoft01/magictornade", 0.35F, 22); // D1
				target.setDeltaMovement(target.getDeltaMovement().add(away.x * 0.3, AIR_LIFT, away.z * 0.3));
				target.syncVelocity = true;
			}
			case "lightning" -> {
				// a Stormborn takes no lightning spell; a shocked body takes more, and may be shocked again (storm.StormShock)
				if (StormShock.lightningProof(target)) {
					return;
				}
				Fx.spectacle("D1", level, target.position(), "nextsoft01/magicthunder", 0.3F, 21); // D1
				target.hurtServer(level, level.damageSources().indirectMagic(player, player), LIGHTNING_DAMAGE * StormShock.bonus(target));
				StormShock.roll(target, player, bolt ? StormShock.BOLT_SHOCK : StormShock.IMBUE_SHOCK);
				target.addEffect(new MobEffectInstance(MobEffects.BLINDNESS, LIGHTNING_BLIND, 0), player);
				LightningBolt flash = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.TRIGGERED);
				if (flash != null) {
					flash.setVisualOnly(true);
					flash.setPos(target.getX(), target.getY(), target.getZ());
					level.addFreshEntity(flash);
				}
				int chained = 0;
				for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(LIGHTNING_RANGE),
					e -> e != target && e != player && e.isAlive() && !(e instanceof ServerPlayer) && !StormShock.lightningProof(e))) {
					other.hurtServer(level, level.damageSources().indirectMagic(player, player), LIGHTNING_DAMAGE * StormShock.bonus(other));
					StormShock.roll(other, player, StormShock.CHAIN_SHOCK);
					level.sendParticles(Fx.CRACKLE, other.getX(), other.getY(0.6), other.getZ(), 10, 0.2, 0.3, 0.2, 0.2);
					if (++chained >= LIGHTNING_CHAIN) {
						break;
					}
				}
				// Forked Spark: now and then it jumps on to one more foe
				StormShock.forkedSpark(level, player, target);
			}
			case "ice" -> {
				// (0.7.60) frozen through (long enough to take the cold's own damage), and a bite of it now
				Fx.spectacle("D1", level, target.position(), "nextsoft01/magiccold", 0.34F, 28); // D1
				target.setTicksFrozen(Math.max(target.getTicksFrozen(), ICE_FREEZE));
				target.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ICE_SLOW, 2), player);
				target.hurtServer(level, level.damageSources().indirectMagic(player, player), ICE_DAMAGE * bite);
				// and a chill on what's near
				int chilled = 0;
				for (LivingEntity other : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(ICE_CHILL_RANGE),
					e -> e != target && e != player && e.isAlive() && !(e instanceof ServerPlayer))) {
					other.setTicksFrozen(Math.max(other.getTicksFrozen(), ICE_CHILL_FREEZE));
					other.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, ICE_CHILL_SLOW, 0), player);
					level.sendParticles(ParticleTypes.SNOWFLAKE, other.getX(), other.getY(0.6), other.getZ(), 8, 0.2, 0.3, 0.2, 0.02);
					if (++chilled >= ICE_CHILL_COUNT) {
						break;
					}
				}
			}
			case "death" -> Necromancy.burst(level, player, target);
			case "blood" -> Hemomancy.burst(level, player, target);
			default -> {
				return;
			}
		}
		level.sendParticles(particle(element), target.getX(), target.getY(0.6), target.getZ(), bolt ? 16 : 8, 0.3, 0.3, 0.3, 0.05);
	}

	/** The element's look. */
	static ParticleOptions particle(String element) {
		return switch (element) {
			case "fire" -> ParticleTypes.FLAME;
			case "water" -> ParticleTypes.SPLASH;
			case "earth" -> Fx.miasma(0x8B6A3C, 1.2F);
			case "air" -> ParticleTypes.CLOUD;
			case "lightning" -> Fx.CRACKLE;
			case "ice" -> ParticleTypes.SNOWFLAKE;
			case "restoration" -> Restoration.GOLD_MOTE;
			case "death" -> Necromancy.VIOLET_MOTE;
			case "blood" -> Hemomancy.bloodMote();
			default -> Fx.GLYPH;
		};
	}

	public static SoundEvent sound(String element) {
		return switch (element) {
			case "fire" -> SoundEvents.BLAZE_SHOOT;
			case "water" -> SoundEvents.GENERIC_SPLASH;
			case "earth" -> SoundEvents.ANVIL_LAND;
			case "air" -> SoundEvents.BREEZE_SHOOT;
			case "lightning" -> SoundEvents.LIGHTNING_BOLT_IMPACT;
			case "ice" -> SoundEvents.GLASS_BREAK;
			case "restoration" -> SoundEvents.AMETHYST_BLOCK_CHIME;
			case "death" -> SoundEvents.WITHER_SHOOT;
			case "blood" -> SoundEvents.WARDEN_HEARTBEAT;
			default -> SoundEvents.ILLUSIONER_CAST_SPELL;
		};
	}

	/** The imbued blade's trail in anyone's hand; dead charges taken off; the Sorcerer told when theirs wears off. */
	public static void tick(ServerPlayer player) {
		long now = player.level().getGameTime();
		Current mine = IMBUED.get(player.getUUID());
		if (mine != null && mine.until() <= now) {
			IMBUED.remove(player.getUUID());
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.imbue.faded"));
		}
		ItemStack held = player.getMainHandItem();
		stripIfDead(held, now);
		if (now % SWEEP_EVERY == 0L) {
			Inventory inv = player.getInventory();
			for (int i = 0; i < inv.getContainerSize(); i++) {
				stripIfDead(inv.getItem(i), now);
			}
			stripIfDead(player.containerMenu.getCarried(), now);
			remember(player, now);
		}
		String element = live(held, now);
		if (element != null && now % 4L == 0L && player.level() instanceof ServerLevel level) {
			Vec3 hand = player.position().add(player.getLookAngle().scale(0.6)).add(0.0, 1.0, 0.0);
			// (0.7.212) a blade's quiet trail is for the attuned to see
			Mana.sendSeen(level, particle(element), hand.x, hand.y, hand.z, 1, 0.15, 0.2, 0.15, 0.01);
		}
	}

	/**
	 * (class trees) Blade Memory: while the Sorcerer's own imbued blade is put away (in the pack, in neither hand), it
	 * doesn't burn down: its clock and theirs are pushed on by the sweep that just passed (a second class's by its share).
	 */
	private static void remember(ServerPlayer player, long now) {
		Current mine = IMBUED.get(player.getUUID());
		float memory = Math.min(1.0F, ClassTrees.power(player, ArcaneExtras.MEMORY));
		if (mine == null || memory <= 0.0F || own(player, player.getMainHandItem(), mine) || own(player, player.getOffhandItem(), mine)) {
			return;
		}
		long more = Math.round(SWEEP_EVERY * memory);
		Inventory inv = player.getInventory();
		boolean kept = false;
		for (int i = 0; i < inv.getContainerSize(); i++) {
			ItemStack stack = inv.getItem(i);
			if (own(player, stack, mine)) {
				Charge c = charge(stack);
				write(stack, new Charge(c.sorcerer(), c.name(), c.element(), c.until() + more, c.stamp()));
				kept = true;
			}
		}
		if (kept) {
			IMBUED.put(player.getUUID(), new Current(mine.stamp(), mine.until() + more));
		}
	}

	private static boolean own(ServerPlayer player, ItemStack stack, Current mine) {
		Charge c = charge(stack);
		return c != null && c.sorcerer().equals(player.getUUID()) && c.stamp() == mine.stamp();
	}

	/** The element of an imbued blade someone holds (or, a player, carries), for a HUD or a look; null for none. */
	public static @Nullable String imbuedElement(Entity entity) {
		if (!(entity instanceof LivingEntity living)) {
			return null;
		}
		long now = living.level().getGameTime();
		String element = live(living.getMainHandItem(), now);
		if (element == null) {
			element = live(living.getOffhandItem(), now);
		}
		if (element == null && living instanceof ServerPlayer player) {
			Inventory inv = player.getInventory();
			for (int i = 0; i < inv.getContainerSize() && element == null; i++) {
				element = live(inv.getItem(i), now);
			}
		}
		return element;
	}
}
