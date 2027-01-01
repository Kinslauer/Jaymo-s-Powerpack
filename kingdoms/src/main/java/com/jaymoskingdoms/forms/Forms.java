package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.player.skills.ClassPerks;
import com.jaymoskingdoms.fight.combat.CombatArts;
import com.jaymoskingdoms.Downed;
import com.jaymoskingdoms.JaymosKingdoms;
import com.jaymoskingdoms.Parties;
import com.jaymoskingdoms.PowersCompat;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.Mannequin;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * (0.7.381) Weapon Forms, the engine (Andy's picks from Ultimate Battle, ideas only: docs/WeaponForms-Plan.md). A <i>form</i>
 * is one learned fighting move, tied to a weapon family ({@link Family}), an art or a masterstroke ({@link Kind}).
 * Nobody has a belt at first: learning your first form ({@link #teach}, from a teacher or {@code /forms teach})
 * unlocks it.
 *
 * <ul>
 * <li>The forms loadout (once "the Five-Art Belt"; Andy, 2026-12-01: "Forms loadout"): {@value #BELT_SLOTS} slots in {@link Book}. Slots are changed in the belt menu (the character menu's Forms tab), or at a
 * training post, a sparring dummy or any mannequin, by sneaking and using one with an empty hand (the belt screen opens).
 * <li>(0.7.550) The skill bar: with Spell Engine in the pack (the RPG Series), a form weapon in hand puts the forms you know
 * for it on Spell Engine's skill bar ({@link FormSkills}), belt order first, on its keys (1, 2, 3...; right-click stays the
 * weapon's guard; bare fists only while locked on, where right-click is the first form). {@link BarLoadout} keeps their order.
 * <li>Practice: a form that lands adds practice ({@link #landed}; a real foe counts {@value #FOE_PRACTICE}, a dummy
 * {@value #DUMMY_PRACTICE}) and ranks it up to {@value #RANKS}; each rank hits a little harder and reaches a little further.
 * <li>Masterstrokes only fire on a fallen foe ({@link #masterTarget}): downed, or K.O.'d by Powers' poise.
 * <li>Form Cancels: a form pressed within {@value #CANCEL_TICKS} ticks of a landed chain blow ({@link CombatArts#sinceLanded})
 * skips its wind-up. A dash or roll (Powers' dodge) during a wind-up cancels it, and its cooldown is given back.
 * <li>The chain counter by the crosshair is fed from {@link #chained}.
 * </ul>
 * Powers' lock-on, poise and shake are reached through {@link PowersCompat}; Kingdoms runs without Powers.
 */
public final class Forms {
	public static final int BELT_SLOTS = 5;
	public static final int RANKS = 3;
	/** The two forms anyone can be taught first, so the system can be tested. */
	public static final List<String> STARTER_FORMS = List.of("sheath_draw", "crescent_sweep");

	/** A form pressed this many ticks after a chain blow landed skips its wind-up. */
	static final long CANCEL_TICKS = 14L;
	/** Each rank past the first: this much more damage, and this much more reach (blocks). */
	static final float RANK_DAMAGE = 0.15F;
	static final double RANK_REACH = 0.3;
	/** Practice a landed form earns: on a real foe, and on a dummy. */
	static final int FOE_PRACTICE = 2, DUMMY_PRACTICE = 1;
	/** Rank 2 needs one form's practice figure, rank 3 this many times it. */
	public static final int RANK_THREE_FACTOR = 3;
	/** How near a training post, sparring dummy or mannequin you must stand to change the belt or to practise on a post (blocks). */
	static final double TRAIN_RANGE = 5.0;
	/** A form won't fire below this much food (creative aside). */
	static final int MIN_FOOD = 4;
	/** How far ahead a masterstroke looks for a fallen foe (blocks), and how straight ahead it must be (cosine). */
	static final double MASTER_REACH = 4.5, MASTER_FACING = 0.5;
	/** (0.7.406) How far along the look an aimed-at creature counts as a form's target, and how much the aim may be off. */
	static final double AIM_REACH = 10.0, AIM_SLACK = 0.4;
	/** Powers' block and tag for its training post and sparring dummy (read by name: Kingdoms never needs Powers). */
	static final String TRAINING_POST = "jaymospowers:training_post", SPARRING_TAG = "jaymospowers_sparring";
	/** Powers' Afterimage decoys are mannequins too: never a dummy to practise on or set the belt at. */
	static final String AFTERIMAGE_TAG = "jaymospowers_afterimage";

	/** The weapon families; a form works with the weapons its family recognises. */
	public enum Family {
		/** Swords (the katana of Balkon's WeaponMod among them, through {@link #BLADES}). */
		BLADE,
		SPEAR,
		/** An empty main hand. */
		FIST,
		/** Daggers and the like: the {@code light_blades} tag the Thief class reads. */
		KNIFE,
		CLAW,
		/** Maces, flanged maces, cudgels, warhammers ({@link #BLUNT_WEAPONS}): Andy, 2026-12-01. */
		BLUNT,
		/** Axes, war axes, hatchets, battleaxes ({@link #AXES}): Andy, 2026-12-01, a family of their own. */
		AXE,
		/** War scythes, the tinkered scythe, the Hornscythe, the Gravelight ({@link #SCYTHES}): Andy, 2026-12-09, a family of their own. */
		SCYTHE;

		public boolean holds(ItemStack main) {
			return switch (this) {
				// (a flanged mace or a cudgel is in the swords tag, but it's a blunt weapon)
				case BLADE -> main.is(BLADES) && !main.is(BLUNT_WEAPONS) && !main.is(AXES) && !main.is(SCYTHES);
				case SPEAR -> main.is(SPEARS) || main.is(STAVES);
				case FIST -> main.isEmpty() || main.is(FISTS);
				case KNIFE -> main.is(ClassPerks.LIGHT_BLADES);
				case CLAW -> main.is(CLAWS);
				case BLUNT -> main.is(BLUNT_WEAPONS);
				case AXE -> main.is(AXES) && !main.is(BLUNT_WEAPONS);
				case SCYTHE -> main.is(SCYTHES);
			};
		}

		public String key() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}
	}

	public enum Kind {
		ART,
		/** Fires only on a fallen foe. */
		MASTERSTROKE
	}

	/**
	 * One form. {@code windUp} is how long it takes to come out (ticks; a Form Cancel skips it), {@code hunger} the food
	 * exhaustion it costs, {@code practice} the practice rank 2 needs (rank 3 needs {@value #RANK_THREE_FACTOR} times that).
	 */
	public record Form(String id, Family family, Kind kind, int cooldown, int windUp, float hunger, int practice) {
		public Component name() {
			return Component.translatable("form.jaymoskingdoms." + id);
		}
	}

	/** Item tags: the weapons of each family (we add Balkon's katanas and spears, optionally; Powers' pieces are in {@code light_blades}). */
	public static final TagKey<Item> BLADES = tag("form_blades"), SPEARS = tag("form_spears"), CLAWS = tag("form_claws"),
		/** (0.7.383) Cestus-like fist weapons: an empty hand is a fist as well. */
		FISTS = tag("form_fists");

	/** The long two-ended weapons of the spear family: quarterstaffs, glaives, halberds (what a Mill Charge turns). */
	public static final TagKey<Item> STAVES = tag("form_staves");

	/** The blunt family's weapons (maces, flanged maces, cudgels, the sledge hammer, the bec de corbin, warhammers; no flails), and the axe family's. */
	public static final TagKey<Item> BLUNT_WEAPONS = tag("form_blunt"), AXES = tag("form_axes");

	/** The scythe family's weapons (the war scythes are in the swords tag too, but they aren't blades here). */
	public static final TagKey<Item> SCYTHES = tag("form_scythes");

	private static TagKey<Item> tag(String name) {
		return TagKey.create(Registries.ITEM, JaymosKingdoms.id(name));
	}

	/** Every form, in the order they are listed. */
	private static final Map<String, Form> FORMS = new LinkedHashMap<>();

	static {
		BladeForms.addTo(FORMS);
		SpecialCuts.addTo(FORMS);
		SpearForms.addTo(FORMS);
		FistForms.addTo(FORMS);
		KnifeForms.addTo(FORMS);
		ClawForms.addTo(FORMS);
		BluntForms.addTo(FORMS);
		AxeForms.addTo(FORMS);
		ScytheForms.addTo(FORMS);
	}

	/**
	 * A player's forms: the practice of each one they know (a taught form has an entry, even at 0), and the belt ("" for a bare
	 * slot). Saved, kept through death and synced to its own player.
	 */
	public record Book(Map<String, Integer> practice, List<String> belt) {
		public static final Book EMPTY = new Book(Map.of(), List.of());
		static final Codec<Book> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.unboundedMap(Codec.STRING, Codec.INT).optionalFieldOf("practice", Map.of()).forGetter(Book::practice),
			Codec.STRING.listOf().optionalFieldOf("belt", List.of()).forGetter(Book::belt)
		).apply(i, Book::new));
		static final StreamCodec<FriendlyByteBuf, Book> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.map(HashMap::new, ByteBufCodecs.STRING_UTF8, ByteBufCodecs.VAR_INT), b -> new HashMap<>(b.practice()),
			ByteBufCodecs.STRING_UTF8.apply(ByteBufCodecs.list()), Book::belt,
			(practice, belt) -> new Book(Map.copyOf(practice), belt));

		/** The belt always has {@value Forms#BELT_SLOTS} slots. */
		public Book {
			List<String> padded = new ArrayList<>(belt);
			while (padded.size() < BELT_SLOTS) {
				padded.add("");
			}
			belt = List.copyOf(padded.subList(0, BELT_SLOTS));
		}

		public boolean knows(String id) {
			return practice.containsKey(id);
		}

		/** The forms known, in registry order. */
		public List<String> known() {
			List<String> list = new ArrayList<>();
			for (String id : FORMS.keySet()) {
				if (practice.containsKey(id)) {
					list.add(id);
				}
			}
			return list;
		}

		public int rank(String id) {
			Form form = FORMS.get(id);
			Integer done = practice.get(id);
			if (form == null || done == null) {
				return 0;
			}
			return done >= form.practice() * RANK_THREE_FACTOR ? 3 : done >= form.practice() ? 2 : 1;
		}

		Book with(Map<String, Integer> practice) {
			return new Book(Map.copyOf(practice), belt);
		}

		Book withBelt(List<String> belt) {
			return new Book(practice, belt);
		}
	}

	public static final AttachmentType<Book> BOOK = AttachmentRegistry.create(JaymosKingdoms.id("forms"),
		builder -> builder.persistent(Book.CODEC).copyOnDeath().syncWith(Book.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/**
	 * Player → server: the attack button has been held down with a sword (Andy, 2026-11-12: Wheel Cut on "Hold attack",
	 * like the warhammer's overhead charge): a Wheel Cut begins its wind-up, if they know it ({@link #cast}).
	 */
	public record HoldAttack() implements CustomPacketPayload {
		public static final Type<HoldAttack> TYPE = new Type<>(JaymosKingdoms.id("form_hold_attack"));
		public static final StreamCodec<RegistryFriendlyByteBuf, HoldAttack> CODEC = StreamCodec.unit(new HoldAttack());

		@Override
		public Type<HoldAttack> type() {
			return TYPE;
		}
	}

	/** Player → server (the belt screen): put {@code form} ("" for none) in {@code slot}. */
	public record Assign(int slot, String form) implements CustomPacketPayload {
		public static final Type<Assign> TYPE = new Type<>(JaymosKingdoms.id("form_assign"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Assign> CODEC = CustomPacketPayload.codec(
			(p, buf) -> {
				buf.writeVarInt(p.slot);
				buf.writeUtf(p.form);
			}, buf -> new Assign(buf.readVarInt(), buf.readUtf()));

		@Override
		public Type<Assign> type() {
			return TYPE;
		}
	}

	/** Server → player: open the belt screen (they sneaked and used a training post or dummy). */
	public record OpenBelt() implements CustomPacketPayload {
		public static final Type<OpenBelt> TYPE = new Type<>(JaymosKingdoms.id("form_open_belt"));
		public static final StreamCodec<RegistryFriendlyByteBuf, OpenBelt> CODEC = StreamCodec.unit(new OpenBelt());

		@Override
		public Type<OpenBelt> type() {
			return TYPE;
		}
	}

	/** Server → player: their chain of linked blows is now {@code links} long (the counter by the crosshair). */
	public record Chain(int links) implements CustomPacketPayload {
		public static final Type<Chain> TYPE = new Type<>(JaymosKingdoms.id("form_chain"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Chain> CODEC = CustomPacketPayload.codec(
			(p, buf) -> buf.writeVarInt(p.links), buf -> new Chain(buf.readVarInt()));

		@Override
		public Type<Chain> type() {
			return TYPE;
		}
	}

	/** A form still winding up. */
	private record Windup(UUID who, Form form, long at) {
	}

	/** Player → game time each form is ready again. */
	private static final Map<UUID, Map<String, Long>> READY = new HashMap<>();
	private static final List<Windup> WINDUPS = new ArrayList<>();

	private Forms() {
	}

	/** Practice waits for the night's sleep ({@link com.jaymoskingdoms.player.skills.Slept}): this much on a form a day at the most. */
	private static final String WAITS = "form";
	static final float PRACTICE_A_DAY = 80.0F;

	public static void register() {
		com.jaymoskingdoms.player.skills.Slept.kind(WAITS, PRACTICE_A_DAY, true, (player, due) -> grown(player, due.getKey(), Math.round(due.getValue())));
		PayloadTypeRegistry.serverboundPlay().register(HoldAttack.TYPE, HoldAttack.CODEC);
		PayloadTypeRegistry.serverboundPlay().register(Assign.TYPE, Assign.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(OpenBelt.TYPE, OpenBelt.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Chain.TYPE, Chain.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(HoldAttack.TYPE, (payload, context) -> {
			ServerPlayer player = context.player();
			if (book(player).knows(SpecialCuts.WHEEL_CUT.id()) && Family.BLADE.holds(player.getMainHandItem())) {
				cast(player, SpecialCuts.WHEEL_CUT.id());
			}
		});
		ServerPlayNetworking.registerGlobalReceiver(Assign.TYPE, (payload, context) -> assign(context.player(), payload.slot(), payload.form()));
		ServerTickEvents.END_SERVER_TICK.register(Forms::tick);
		BarLoadout.register();
		SpearForms.register();
		BladeForms.register();
		SpecialCuts.register();
		FistForms.register();
		KnifeForms.register();
		ClawForms.register();
		BluntForms.register();
		ScytheForms.register();
		FormBlows.register();
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			READY.remove(handler.player.getUUID());
			WINDUPS.removeIf(w -> w.who().equals(handler.player.getUUID()));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			READY.clear();
			WINDUPS.clear();
		});
		// the belt opens on a sneaking use, empty-handed, of a training post or a mannequin (a sparring dummy); a Z Fighter's
		// use of a post is Powers' drill screen, so a Z Fighter sets the belt at a mannequin
		UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
			if (player instanceof ServerPlayer sp && wantsBelt(sp, hand == net.minecraft.world.InteractionHand.MAIN_HAND)
				&& !"zfighter".equals(com.jaymoskingdoms.PowersCompat.power(sp))
				&& BuiltInRegistries.BLOCK.getKey(level.getBlockState(hit.getBlockPos()).getBlock()).toString().equals(TRAINING_POST)) {
				return openBelt(sp);
			}
			return InteractionResult.PASS;
		});
		UseEntityCallback.EVENT.register((player, level, hand, entity, hit) -> {
			if (player instanceof ServerPlayer sp && entity instanceof Mannequin && dummy(entity) && wantsBelt(sp, hand == net.minecraft.world.InteractionHand.MAIN_HAND)) {
				return openBelt(sp);
			}
			return InteractionResult.PASS;
		});
	}

	// ---- the public interface (the veteran guards' drills call these) --------------------------------------------------

	public static Form get(String formId) {
		return FORMS.get(formId);
	}

	/** Every form's id, in order. */
	public static List<String> ids() {
		return List.copyOf(FORMS.keySet());
	}

	public static Book book(Player player) {
		return player.getAttachedOrElse(BOOK, Book.EMPTY);
	}

	/** Whether {@code player} knows the form. */
	public static boolean knows(Player player, String formId) {
		return book(player).knows(formId);
	}

	/** {@code player}'s rank in the form: 0 unknown, 1 to {@value #RANKS}. */
	public static int rank(Player player, String formId) {
		return book(player).rank(formId);
	}

	/** The forms {@code player} knows, in order. */
	public static List<String> known(Player player) {
		return book(player).known();
	}

	/**
	 * Teaches {@code player} the form. True if it is new to them. Their first form unlocks the belt and goes
	 * in slot 0; later ones go in the first bare slot, if any. Told on the action bar.
	 */
	public static boolean teach(ServerPlayer player, String formId) {
		Form form = FORMS.get(formId);
		Book before = book(player);
		if (form == null || before.knows(formId)) {
			return false;
		}
		Map<String, Integer> practice = new HashMap<>(before.practice());
		practice.put(formId, 0);
		List<String> belt = new ArrayList<>(before.belt());
		int bare = belt.indexOf("");
		if (bare >= 0) {
			belt.set(bare, formId);
		}
		player.setAttached(BOOK, before.with(practice).withBelt(belt));
		boolean first = before.practice().isEmpty();
		player.sendOverlayMessage(Component.translatable(first ? "message.jaymoskingdoms.form.first" : "message.jaymoskingdoms.form.learned",
			form.name()).withStyle(ChatFormatting.GOLD));
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
		// (0.7.516) taught by anyone but its own perk: the perk on the skill web is marked taught, free
		com.jaymoskingdoms.player.skills.Learnables.formTaught(player, formId);
		return true;
	}

	/** Takes the form back (and off the belt). False if they didn't know it. */
	public static boolean forget(ServerPlayer player, String formId) {
		Book before = book(player);
		if (!before.knows(formId)) {
			return false;
		}
		Map<String, Integer> practice = new HashMap<>(before.practice());
		practice.remove(formId);
		List<String> belt = new ArrayList<>(before.belt());
		belt.replaceAll(id -> id.equals(formId) ? "" : id);
		Book after = before.with(practice).withBelt(belt);
		player.setAttached(BOOK, practice.isEmpty() ? Book.EMPTY : after);
		return true;
	}

	/** Practice {@code amount} on the form, with the next night's sleep. Nothing if they don't know it. */
	public static void practice(ServerPlayer player, String formId, int amount) {
		Book before = book(player);
		Form form = FORMS.get(formId);
		if (form == null || amount <= 0 || !before.knows(formId)) {
			return;
		}
		// (0.7.384) practice in a joined school's family is standing there, but only from real fights and teachers (a post or dummy alone earns none)
		if (amount >= FOE_PRACTICE) {
			Schools.practiced(player, form.family(), amount);
		}
		com.jaymoskingdoms.player.skills.Slept.bank(player, WAITS, formId, amount);
	}

	/** Slept on: {@code amount} more practice of the form (rank ups are announced). */
	private static void grown(ServerPlayer player, String formId, int amount) {
		Book before = book(player);
		Form form = FORMS.get(formId);
		if (form == null || !before.knows(formId)) {
			return;
		}
		Map<String, Integer> practice = new HashMap<>(before.practice());
		practice.merge(formId, amount, Integer::sum);
		Book after = before.with(practice);
		player.setAttached(BOOK, after);
		if (after.rank(formId) > before.rank(formId)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.rank", form.name(), after.rank(formId)).withStyle(ChatFormatting.GOLD));
			player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.5F, 1.8F);
		}
	}

	/**
	 * (0.7.550) The forms {@code player} has on the skill bar with what's in their hand: the belt's forms that fit it, in belt
	 * order (with none of them fitting, the first {@value #BELT_SLOTS} known that do). A bare hand's fist forms only while locked on (Andy: "give it to fists but only
	 * when locked on"), so right-click stays free for doors and villagers the rest of the time. Empty with no form weapon.
	 */
	public static List<String> barForms(Player player) {
		ItemStack main = player.getMainHandItem();
		if ((main.isEmpty() || lockOnly(main)) && !PowersCompat.lockedOn(player)) {
			return List.of();
		}
		// (weapon requirements) no forms with a weapon its wielder falls short of
		if (com.jaymoskingdoms.player.gear.GearDemands.shortNow(player)) {
			return List.of();
		}
		Book book = book(player);
		List<String> out = new ArrayList<>();
		for (String id : book.belt()) {
			Form form = FORMS.get(id);
			if (form != null && book.knows(id) && form.family().holds(main) && ClawForms.fits(form, main) && !out.contains(id)) {
				out.add(id);
			}
		}
		if (!out.isEmpty()) {
			// (Andy: "the icons are too numerous now") only the belt shows; the rest wait in the belt menu
			return out;
		}
		// nothing on the belt fits this weapon: the first few forms known for it, so a new weapon is never left bare
		for (String id : book.known()) {
			if (out.size() < BELT_SLOTS && FORMS.get(id).family().holds(main) && !out.contains(id)) {
				out.add(id);
			}
		}
		return out;
	}

	/** Powers' Chain Axe: its skill bar only while locked on ({@link #barOff}). */
	private static final Identifier CHAIN_AXE = Identifier.fromNamespaceAndPath("jaymospowers", "chain_axe");

	/**
	 * A weapon whose skill bar (forms and its RPG Series weapon skill) shows only while locked on. Andy: "the chain axe
	 * shouldnt have the toolbar attack until you lock on, that way your right click still throws the chain": Spell Engine
	 * gives the use key to the bar's first skill when the held item has no use pose of its own, so the chain axe's whirl
	 * and throw never started.
	 */
	public static boolean lockOnly(ItemStack main) {
		return !main.isEmpty() && BuiltInRegistries.ITEM.getKey(main.getItem()).equals(CHAIN_AXE);
	}

	/** Whether {@code player}'s skill bar stays empty now: a {@link #lockOnly} weapon in hand and no lock. */
	public static boolean barOff(Player player) {
		return lockOnly(player.getMainHandItem()) && !PowersCompat.lockedOn(player);
	}

	/** (0.7.550) Whether {@code main} is a weapon some form family takes (a bare hand isn't, here). */
	public static boolean formWeapon(ItemStack main) {
		if (main.isEmpty()) {
			return false;
		}
		for (Family family : Family.values()) {
			if (family.holds(main)) {
				return true;
			}
		}
		return false;
	}

	/** Whether {@code target} lies fallen: downed, or knocked out by Powers' poise or wounds. */
	public static boolean fallen(LivingEntity target) {
		return target.isAlive() && (Downed.isDowned(target) || PowersCompat.poiseBroken(target) || PowersCompat.helpless(target));
	}

	/**
	 * The nearest fallen foe straight ahead of {@code player} within {@link #MASTER_REACH}, or null: what a masterstroke needs.
	 * Never their own pet, a party member, or a player they may not hurt.
	 */
	public static @Nullable LivingEntity masterTarget(ServerPlayer player) {
		if (!(player.level() instanceof ServerLevel level)) {
			return null;
		}
		Vec3 look = player.getLookAngle();
		LivingEntity best = null;
		double bestDistance = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, player.getBoundingBox().inflate(MASTER_REACH), e -> e != player && fallen(e)
			&& !friendly(player, e) && !(e instanceof Player other && !player.canHarmPlayer(other)))) {
			Vec3 to = e.getBoundingBox().getCenter().subtract(player.getEyePosition());
			double d = to.length();
			if (d <= MASTER_REACH && d > 1.0E-3 && to.scale(1.0 / d).dot(look) > MASTER_FACING && d < bestDistance) {
				best = e;
				bestDistance = d;
			}
		}
		return best;
	}

	// ---- helpers for the families' forms --------------------------------------------------------------------------------

	/** What a form of {@code multiple} of {@code player}'s attack deals at {@code rank}. */
	static float damage(ServerPlayer player, float multiple, int rank) {
		return (float)player.getAttributeValue(Attributes.ATTACK_DAMAGE) * multiple * (1.0F + RANK_DAMAGE * (rank - 1));
	}

	/** {@code base} blocks of reach at {@code rank}. */
	static double reach(double base, int rank) {
		return base + RANK_REACH * (rank - 1);
	}

	/**
	 * The foes a form may hit in {@code box}: the Combat Arts' foes, the mannequins (sparring dummies) there, and (0.7.406)
	 * whatever {@code player} is locked onto or aiming at in it, hostile or not (a deer, a wolf, a rival), short of a pet
	 * of theirs or a party member.
	 */
	static List<LivingEntity> targets(ServerLevel level, ServerPlayer player, AABB box) {
		List<LivingEntity> list = new ArrayList<>(CombatArts.foes(level, player, box));
		for (Mannequin dummy : level.getEntitiesOfClass(Mannequin.class, box, e -> e.isAlive() && dummy(e) && !list.contains(e))) {
			list.add(dummy);
		}
		LivingEntity lock = PowersCompat.lockTarget(player);
		Vec3 eye = player.getEyePosition();
		Vec3 far = eye.add(player.getLookAngle().scale(AIM_REACH));
		for (LivingEntity aimed : level.getEntitiesOfClass(LivingEntity.class, box, e -> e != player && e.isAlive() && !list.contains(e)
			&& !(e instanceof Mannequin) && !friendly(player, e))) {
			if (aimed == lock || aimed.getBoundingBox().inflate(AIM_SLACK).clip(eye, far).isPresent()) {
				list.add(aimed);
			}
		}
		// locked on, a form only finds the locked foe (a flail or the chain axe aside: CombatArts.strikesOnly)
		if (lock != null && !CombatArts.wide(player.getMainHandItem())) {
			list.removeIf(e -> e != lock);
		}
		return list;
	}

	/** (0.7.406) Whether a form of {@code player}'s should pass {@code entity} by: their own pet, or a party member. */
	private static boolean friendly(ServerPlayer player, LivingEntity entity) {
		if (entity instanceof OwnableEntity pet && player.getUUID().equals(pet.getOwnerReference() == null ? null : pet.getOwnerReference().getUUID())) {
			return true;
		}
		return entity instanceof ServerPlayer other && Parties.allied(player, other);
	}

	/** Practice from a form that landed on {@code hits} (the best one: a sweep through three foes isn't three lessons). */
	static void landed(ServerPlayer player, Form form, List<LivingEntity> hits) {
		int best = 0;
		for (LivingEntity hit : hits) {
			best = Math.max(best, hit instanceof Mannequin ? DUMMY_PRACTICE : FOE_PRACTICE);
		}
		if (hits.isEmpty() && nearPost(player)) {
			best = DUMMY_PRACTICE;
		}
		practice(player, form.id(), best);
	}

	/** Whether {@code player} stands near a training post, a sparring dummy or a mannequin: where the belt can be changed. */
	/** Whether {@code entity} (a mannequin) is a practice dummy, not someone's Afterimage decoy. */
	static boolean dummy(net.minecraft.world.entity.Entity entity) {
		return !entity.entityTags().contains(AFTERIMAGE_TAG) && !entity.entityTags().contains(KnifeForms.DECOY_TAG);
	}

	public static boolean trainingSpot(ServerPlayer player) {
		return nearPost(player) || !player.level().getEntitiesOfClass(Mannequin.class, player.getBoundingBox().inflate(TRAIN_RANGE), Forms::dummy).isEmpty();
	}

	private static boolean nearPost(ServerPlayer player) {
		BlockPos at = player.blockPosition();
		int r = (int)TRAIN_RANGE;
		for (BlockPos pos : BlockPos.betweenClosed(at.offset(-r, -2, -r), at.offset(r, 2, r))) {
			if (BuiltInRegistries.BLOCK.getKey(player.level().getBlockState(pos).getBlock()).toString().equals(TRAINING_POST)) {
				return true;
			}
		}
		return false;
	}

	/** Tells the chain counter: {@code links} blows now. Called by {@link CombatArts} each time a blow links on. */
	public static void chained(ServerPlayer player, int links) {
		if (ServerPlayNetworking.canSend(player, Chain.TYPE)) {
			ServerPlayNetworking.send(player, new Chain(links));
		}
	}

	// ---- belt ----------------------------------------------------------------------------------------------------------

	private static boolean wantsBelt(ServerPlayer player, boolean mainHand) {
		return mainHand && player.isShiftKeyDown() && player.getMainHandItem().isEmpty() && !player.isSpectator() && !book(player).practice().isEmpty();
	}

	private static InteractionResult openBelt(ServerPlayer player) {
		if (ServerPlayNetworking.canSend(player, OpenBelt.TYPE)) {
			ServerPlayNetworking.send(player, new OpenBelt());
		}
		return InteractionResult.SUCCESS_SERVER;
	}

	private static void assign(ServerPlayer player, int slot, String formId) {
		Book book = book(player);
		if (slot < 0 || slot >= BELT_SLOTS || !(formId.isEmpty() || book.knows(formId)) || player.isSpectator()) {
			return;
		}
		// (Andy: "stances should be set through a menu": the belt menu works anywhere, not only beside a post or a dummy)
		List<String> belt = new ArrayList<>(book.belt());
		if (!formId.isEmpty()) {
			// (a form sits in one slot only: it moves)
			belt.replaceAll(id -> id.equals(formId) ? "" : id);
		}
		belt.set(slot, formId);
		player.setAttached(BOOK, book.withBelt(belt));
	}

	// ---- firing --------------------------------------------------------------------------------------------------------

	/**
	 * (0.7.550) A form cast from Spell Engine's skill bar ({@link FormSkills}). True if it went off (or began winding up), so the bar's cooldown starts; false
	 * leaves the bar's cooldown untouched (and says why on the action bar).
	 */
	public static boolean cast(ServerPlayer player, String formId) {
		if (SpearForms.tug(player) || SpecialCuts.stop(player)) {
			return false;
		}
		return tryForm(player, formId);
	}

	/** (0.7.550) Tugs back a spear a Pinning Throw left in a foe. True if there was one. */
	public static boolean tug(ServerPlayer player) {
		return SpearForms.tug(player);
	}

	private static boolean tryForm(ServerPlayer player, String id) {
		Book book = book(player);
		if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
			return false;
		}
		// (0.7.386) inside a Divine-born's Eight-Sign Circle no form can be used
		if (PowersCompat.sealed(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.sealed").withStyle(ChatFormatting.GOLD));
			return false;
		}
		// (0.7.406) two broken arms can't swing a weapon, so they can't do a form either
		if (PowersCompat.armless(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.armless").withStyle(ChatFormatting.GRAY));
			return false;
		}
		Form form = FORMS.get(id);
		if (form == null || !book.knows(id)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.bare").withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!form.family().holds(player.getMainHandItem()) || !SpecialCuts.fits(form, player.getMainHandItem())
			|| !ClawForms.fits(form, player.getMainHandItem())) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.weapon", form.name()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		// (weapon requirements) short of what the weapon asks: no forms with it
		if (com.jaymoskingdoms.player.gear.GearDemands.shortNow(player)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.gear.no_forms", player.getMainHandItem().getHoverName())
				.withStyle(ChatFormatting.GRAY));
			return false;
		}
		long now = level.getGameTime();
		long left = READY.computeIfAbsent(player.getUUID(), u -> new HashMap<>()).getOrDefault(id, 0L) - now;
		if (left > 0) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.wait", form.name(), (left + 19) / 20).withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (form.kind() == Kind.MASTERSTROKE && masterTarget(player) == null) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.masterstroke").withStyle(ChatFormatting.GRAY));
			return false;
		}
		if (!player.isCreative() && player.getFoodData().getFoodLevel() < MIN_FOOD) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.hungry").withStyle(ChatFormatting.GRAY));
			return false;
		}
		// (0.7.382) Couched Lance is the one form that wants a mount; the others can't be done from a saddle
		if (form == SpearForms.COUCHED_LANCE ? !SpearForms.mounted(player) : player.isPassenger()) {
			if (form == SpearForms.COUCHED_LANCE) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.mounted").withStyle(ChatFormatting.GRAY));
			}
			return false;
		}
		if (player.isFallFlying()) {
			return false;
		}
		// a special cut that costs feathers: there must be the wind for it
		if (!SpecialCuts.ready(player, form)) {
			player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.winded", form.name()).withStyle(ChatFormatting.GRAY));
			return false;
		}
		// the cooldown is set now (no second press during the wind-up); the food is spent when the form goes off
		READY.get(player.getUUID()).put(id, now + form.cooldown());
		// Form Cancel: right after a chain blow landed, the wind-up is skipped
		boolean cancel = CombatArts.sinceLanded(player) <= CANCEL_TICKS;
		if (cancel || form.windUp() <= 0) {
			if (cancel) {
				player.sendOverlayMessage(Component.translatable("message.jaymoskingdoms.form.cancel", form.name()).withStyle(ChatFormatting.GOLD));
			}
			perform(player, form);
			return true;
		}
		WINDUPS.add(new Windup(player.getUUID(), form, now + form.windUp()));
		SpecialCuts.windingUp(level, player, form);
		if (FormBlows.heavy(form)) {
			FormBlows.windingUp(level, player, form);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.6F, 1.8F);
		return true;
	}

	/** Breaks off {@code form}'s wind-up on {@code player} (its cooldown stays spent). True if it was winding up. */
	static boolean interrupt(ServerPlayer player, Form form) {
		return WINDUPS.removeIf(w -> w.who().equals(player.getUUID()) && w.form() == form);
	}

	private static void perform(ServerPlayer player, Form form) {
		// (0.7.386) a wind-up that ran on into an Eight-Sign Circle comes to nothing (no hunger spent)
		if (PowersCompat.sealed(player)) {
			return;
		}
		player.causeFoodExhaustion(form.hunger());
		int rank = Math.max(1, rank(player, form.id()));
		if (form.family() == Family.BLADE) {
			if (SpecialCuts.owns(form)) {
				SpecialCuts.perform(player, form, rank);
			} else {
				BladeForms.perform(player, form, rank);
			}
		} else if (form.family() == Family.SPEAR) {
			SpearForms.perform(player, form, rank);
		}
		if (form.family() == Family.FIST) {
			FistForms.perform(player, form, rank);
		}
		if (form.family() == Family.KNIFE) {
			KnifeForms.perform(player, form, rank);
		}
		if (form.family() == Family.CLAW) {
			ClawForms.perform(player, form, rank);
		}
		if (form.family() == Family.BLUNT) {
			BluntForms.perform(player, form, rank);
		}
		if (form.family() == Family.AXE) {
			AxeForms.perform(player, form, rank);
		}
		if (form.family() == Family.SCYTHE) {
			ScytheForms.perform(player, form, rank);
		}
	}

	private static void tick(MinecraftServer server) {
		for (Iterator<Windup> it = WINDUPS.iterator(); it.hasNext(); ) {
			Windup w = it.next();
			ServerPlayer player = server.getPlayerList().getPlayer(w.who());
			// a form ends with its weapon out of the hand, and a dash cancels a wind-up (Andy's rule of 2026-11-29)
			if (player == null || !player.isAlive() || !w.form().family().holds(player.getMainHandItem()) || PowersCompat.dodging(player)) {
				it.remove();
				if (player != null) {
					SpecialCuts.cutShort(player, w.form());
				}
				// a wind-up cut short gives its cooldown back
				Map<String, Long> ready = player == null ? null : READY.get(w.who());
				if (ready != null) {
					ready.remove(w.form().id());
				}
			} else if (player.level().getGameTime() >= w.at()) {
				it.remove();
				perform(player, w.form());
			}
		}
	}
}
