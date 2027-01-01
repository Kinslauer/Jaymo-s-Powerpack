package com.jaymoskingdoms;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/**
 * Hair that grows (Andy's Immersive Hair Growth picks, 2026-12-02: our own build, the mod is All Rights Reserved). Everyone
 * with an MCA look, villagers and players alike, carries a length in body rows (from {@link #CROPPED}, a cropped head, to
 * {@link HairCuts#BODY_ROWS}, the hip) and the style they last chose. Their hair grows {@link #rowsPerDay} rows a day,
 * and what MCA shows is that style cut to the length ({@link HairCuts}): a short cut grows out over the days, and a long
 * style is shown as far as their hair reaches. Past where the style itself ends, plain hair grows down the back.
 * <ul>
 * <li>Scissors (or shears) used in the air trim your own hair; each cut leaves a lock of it ({@link Hair}).</li>
 * <li>A hair tie in the air ties it back: a ponytail, a bun if you sneak, a second tie for two tails. Sneak and use a comb
 * to take them out again (you get the ties back).</li>
 * <li>MCA's comb restyles, but only within the length you have: it never adds length, and it doesn't colour hair.</li>
 * <li>A tailor cuts hair and dyes it in natural shades that wash out ({@link HairSalon}).</li>
 * <li>A rough start (rock bottom, a shipwreck, banished, cast out, chained) begins shaggy. The undead, the Hollow and
 * anyone left for dead keep the hair they have, and a few men are born to go bald.</li>
 * <li>Men grow beards (stubble, short, full), drawn over the bangs in the hair's colour ({@link HairCuts#beard}): a razor
 * shaves, sneaking with scissors trims it back, a tailor does either. Villagers keep theirs as they like it.</li>
 * <li>Callings and lands have their looks ({@link #lookOf}): monks shaved, guards cropped, sailors in a tarred queue, the
 * north and the barbarians in braids, the blossom lands in topknots and buns.</li>
 * <li>Villagers with afro hair keep it tied down in a low bun ({@link #TUCKED}); one in ten of them, one villager in fifty,
 * wears it out, and says so.</li>
 * </ul>
 * With Immersive Hair Growth in the pack ({@link #IHG}; Andy, 2026-12-04: "put immersive hair growth in"), this state is
 * drawn as its 3D hair on everyone instead of as MCA's layers ({@link HairLooks}): its editor opens from the creator's Hair
 * page and in the tailor's chair, and the comb quick-styles ({@link #combSelf}). A player may wear MCA's own flat hair
 * instead ({@link #CLASSIC}), as it was before.
 */
public final class HairGrowth {
	/** The shortest hair (a cropped head: no fringe, nothing down the back), and the shortest that keeps its fringe. */
	public static final float CROPPED = -4.0F, FRINGE = -2.0F;
	/** Hair long enough to show anything below the head, and long enough to tie. */
	public static final float COLLAR = 2.0F, TIE_LENGTH = 4.0F;
	/** MCA's "no dye". */
	public static final int UNDYED = 0xFF000000;
	/** How fast hair grows (body rows a day), and how many days a dye lasts; both from config/jaymoskingdoms/hair.json. */
	static float rowsPerDay = 0.5F;
	static int dyeDays = 14;
	/** One day, in ticks. */
	static final long DAY = 24000L;
	/** How often a player's hair is looked at (ticks); a villager's ({@link #VILLAGER_EVERY}) is staggered by its id. */
	static final int PLAYER_EVERY = 600, VILLAGER_EVERY = 1200;
	/** How long a comb's or a tailor's fitting counts after it is opened (ticks). */
	static final int SESSION_TICKS = 20 * 60 * 10;
	/** One man in this many is born to go bald (MCA's men whose own hair is short). */
	static final int BALD_ONE_IN = 10;
	/** What scissors and shears take off (rows). */
	static final float SCISSOR_CUT = 2.0F, SHEAR_CUT = 4.0F;
	/**
	 * The ties: a ponytail, a bun, two tails (a hair tie's), and the ways of a land or a calling ({@link #lookOf}): one braid,
	 * two braids over the chest, a topknot, a sailor's tarred queue.
	 */
	public static final int UNTIED = 0, PONYTAIL = 1, BUN = 2, TWO_TAILS = 3, BRAID = 4, TWO_BRAIDS = 5, TOPKNOT = 6, QUEUE = 7;
	/** Two buns: a second tie on a bun (sneaking). */
	public static final int TWO_BUNS = 8;
	/**
	 * Whether Immersive Hair Growth is in (Andy, 2026-12-04: "put immersive hair growth in"): its 3D hair is drawn on
	 * everyone with an MCA look in place of MCA's hair layers, from this state ({@link HairLooks}). MCA then shows only a
	 * beard (and a wig).
	 */
	public static final boolean IHG = FabricLoader.getInstance().isModLoaded("immersivehairgrowth");
	/** MCA's own layers a tie uses: one tail, two tails (down the back) and a bun (on the back of the head). */
	static final String PONY_BACK = "mca:skins/layered_hair/back/15.png", TWO_BACK = "mca:skins/layered_hair/back/14.png",
		BUN_EXTRA = "mca:skins/layered_hair/extra/1.png";
	/** Our own layers (in MCA's lists too, so its editor offers them): a braid, a queue, two braids, a topknot. */
	static final String BRAID_BACK = JaymosKingdoms.MOD_ID + ":skins/layered_hair/back/braid.png",
		QUEUE_BACK = JaymosKingdoms.MOD_ID + ":skins/layered_hair/back/queue.png",
		BRAIDS_FRONT = JaymosKingdoms.MOD_ID + ":skins/layered_hair/front/two_braids.png",
		TOPKNOT_EXTRA = JaymosKingdoms.MOD_ID + ":skins/layered_hair/extra/topknot.png";
	/** A beard's days of growth to stubble, a short beard and a full one; it grows {@link #beardPerDay} a day. */
	static final float STUBBLE_DAYS = 1.0F, SHORT_DAYS = 5.0F, FULL_DAYS = 12.0F;
	static float beardPerDay = 1.0F;
	/** What a villager keeps their beard at (days): shaven, a trimmed short beard, a full one. */
	static final float SHAVEN = 0.0F, KEPT_SHORT = 8.0F, KEPT_FULL = 40.0F;
	/** The looks of a land or a calling ({@link #lookOf}); {@link #PLAIN} is MCA's own. */
	static final String PLAIN = "plain", MONK = "monk", GUARD = "guard", SAILOR = "sailor", NORTH = "north", BLOSSOM = "blossom",
		NOBLE = "noble";
	/**
	 * Afro hair kept tied down in a low bun, out of the way (Andy, 2026-12-09: "it should most often be tied down and out of
	 * the way. only 2% wear it out and comment on it"): every villager with afro hair takes it up ({@link #tucks}) but the few
	 * who wear it out ({@link HairLooks#wearsAfroOut}); hair down to the collar and past is tied, a close crop stays as it is.
	 */
	static final String TUCKED = "tucked";
	/** The shortest afro that is tied down (rows: the collar; shorter is a close crop). */
	static final float TUCK_FROM = 1.0F;
	/** A wig (Andy's C6 pick): curled hair to the shoulder blades, over the whole head; whatever the hair under it is. */
	public static final String WIG_BACK = JaymosKingdoms.MOD_ID + ":skins/layered_hair/back/wig.png";
	/** MCA's plain back layers that hair grows out into past the end of a style. */
	static final String[] GROWN_OUT = {"1", "2", "3", "4", "5", "6", "7", "9", "10", "11", "12", "13"};
	/** The five layers, in MCA's order: base, bangs, back, front, extra. */
	static final int BASE = 0, BANGS = 1, BACK = 2, FRONT = 3, EXTRA = 4;
	/** Starts that begin shaggy (Andy's A4 pick), and how long. */
	static final float ROUGH_LENGTH = 10.0F;

	/**
	 * How the hair is worn as Immersive Hair Growth draws it ({@link HairLooks}): its type ({@code structure}: straight, wavy,
	 * afro or curly; "" picks one by their UUID), the comb's {@code style} on loose hair and {@code bangs} on tied hair,
	 * where a tie sits ({@code pose}: top, middle, bottom; -1 where that tie usually sits), and the {@code natural} colour
	 * picked in MCA's creator (RGB; 0 is MCA's own, by their genes), which is what a dye washes out to.
	 */
	public record Shape(String structure, int style, int bangs, int pose, int natural) {
		public static final Shape NONE = new Shape("", 0, 0, -1, 0);
		static final Codec<Shape> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.STRING.optionalFieldOf("structure", "").forGetter(Shape::structure),
			Codec.INT.optionalFieldOf("style", 0).forGetter(Shape::style),
			Codec.INT.optionalFieldOf("bangs", 0).forGetter(Shape::bangs),
			Codec.INT.optionalFieldOf("pose", -1).forGetter(Shape::pose),
			Codec.INT.optionalFieldOf("natural", 0).forGetter(Shape::natural)
		).apply(i, Shape::new));

		Shape withStyle(int st, int b) {
			return new Shape(this.structure, st, b, this.pose, this.natural);
		}
	}

	/**
	 * The hair picked in MCA's creator ({@link HairLooks}): its length (rows), tie and shape. Kept while the player is still
	 * making their character (a look MCA makes again, such as for the other gender, gets it back), then put on for good.
	 */
	record Pick(float length, int tie, Shape shape) {
		static final Codec<Pick> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.fieldOf("length").forGetter(Pick::length),
			Codec.INT.fieldOf("tie").forGetter(Pick::tie),
			Shape.CODEC.fieldOf("shape").forGetter(Pick::shape)
		).apply(i, Pick::new));
	}

	/**
	 * Someone's hair: its {@code length} (body rows), grown up to {@code at} (game time), the {@code styled} layers they last
	 * chose (uncut), what is {@code shown} now, the {@code tie} and how many {@code ties} it took, and the {@code dye} we
	 * put on it and when.
	 */
	record State(float length, long at, List<String> styled, List<String> shown, int tie, int ties, int dye, long dyedAt, float beard,
		String look, Shape shape) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.fieldOf("length").forGetter(State::length),
			Codec.LONG.fieldOf("at").forGetter(State::at),
			Codec.STRING.listOf().fieldOf("styled").forGetter(State::styled),
			Codec.STRING.listOf().fieldOf("shown").forGetter(State::shown),
			Codec.INT.optionalFieldOf("tie", UNTIED).forGetter(State::tie),
			Codec.INT.optionalFieldOf("ties", 0).forGetter(State::ties),
			Codec.INT.optionalFieldOf("dye", UNDYED).forGetter(State::dye),
			Codec.LONG.optionalFieldOf("dyed_at", 0L).forGetter(State::dyedAt),
			Codec.FLOAT.optionalFieldOf("beard", 0.0F).forGetter(State::beard),
			Codec.STRING.optionalFieldOf("look", "").forGetter(State::look),
			Shape.CODEC.optionalFieldOf("shape", Shape.NONE).forGetter(State::shape)
		).apply(i, State::new));

		String styled(int layer) {
			return layer < this.styled.size() ? this.styled.get(layer) : "";
		}

		State withLength(float l) {
			return new State(l, this.at, this.styled, this.shown, this.tie, this.ties, this.dye, this.dyedAt, this.beard, this.look, this.shape);
		}

		State withStyled(String[] s) {
			return new State(this.length, this.at, List.of(s), this.shown, this.tie, this.ties, this.dye, this.dyedAt, this.beard, this.look, this.shape);
		}

		State withShown(String[] s) {
			return new State(this.length, this.at, this.styled, List.of(s), this.tie, this.ties, this.dye, this.dyedAt, this.beard, this.look, this.shape);
		}

		State withTie(int t, int n) {
			return new State(this.length, this.at, this.styled, this.shown, t, n, this.dye, this.dyedAt, this.beard, this.look, this.shape);
		}

		State withDye(int d, long when) {
			return new State(this.length, this.at, this.styled, this.shown, this.tie, this.ties, d, when, this.beard, this.look, this.shape);
		}

		State grownTo(float l, float b, long when) {
			return new State(l, when, this.styled, this.shown, this.tie, this.ties, this.dye, this.dyedAt, b, this.look, this.shape);
		}

		State withBeard(float b) {
			return new State(this.length, this.at, this.styled, this.shown, this.tie, this.ties, this.dye, this.dyedAt, b, this.look, this.shape);
		}

		State withLook(String l) {
			return new State(this.length, this.at, this.styled, this.shown, this.tie, this.ties, this.dye, this.dyedAt, this.beard, l, this.shape);
		}

		State withShape(Shape sh) {
			return new State(this.length, this.at, this.styled, this.shown, this.tie, this.ties, this.dye, this.dyedAt, this.beard, this.look, sh);
		}

		/** The beard's stage ({@link HairCuts#NO_BEARD} to {@link HairCuts#FULL_BEARD}). */
		int beardStage() {
			return this.beard >= FULL_DAYS ? HairCuts.FULL_BEARD : this.beard >= SHORT_DAYS ? HairCuts.SHORT_BEARD
				: this.beard >= STUBBLE_DAYS ? HairCuts.STUBBLE : HairCuts.NO_BEARD;
		}
	}

	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("hair"),
		builder -> builder.persistent(State.CODEC).copyOnDeath());
	/** Set on a player whose start was a rough one, until their hair is first looked at with a look of their own. */
	static final AttachmentType<Boolean> ROUGH = AttachmentRegistry.create(JaymosKingdoms.id("hair_rough"),
		builder -> builder.persistent(Codec.BOOL));
	/** When someone's hair was last cut (game time): a fresh cut is noticed ({@link #impression}). */
	static final AttachmentType<Long> CUT_AT = AttachmentRegistry.create(JaymosKingdoms.id("hair_cut_at"),
		builder -> builder.persistent(Codec.LONG));
	/** A monk's vow taken ({@link #vow}) before {@code player} had a look of their own: their head is shaved once they do. */
	static final AttachmentType<Boolean> VOWED = AttachmentRegistry.create(JaymosKingdoms.id("hair_vowed"),
		builder -> builder.persistent(Codec.BOOL));
	/** The tie a player's heritage or start wears its hair in ({@link #roughStart}), until their hair is first looked at. */
	static final AttachmentType<Integer> START_TIE = AttachmentRegistry.create(JaymosKingdoms.id("hair_start_tie"),
		builder -> builder.persistent(Codec.INT));
	/** The hair a player picked in MCA's creator ({@link Pick}). */
	static final AttachmentType<Pick> START_PICK = AttachmentRegistry.create(JaymosKingdoms.id("hair_start_pick"),
		builder -> builder.persistent(Pick.CODEC));
	/** The beard a man picked in MCA's creator ({@link StartBeard}, days of growth), put on once his hair is next looked at. */
	static final AttachmentType<Float> START_BEARD = AttachmentRegistry.create(JaymosKingdoms.id("hair_start_beard"),
		builder -> builder.persistent(Codec.FLOAT));
	/**
	 * A player who wears MCA's own flat hair instead of the 3D hair (Andy, 2026-12-10: "players should also still be able to
	 * choose the default hair options"): set when they pick one of MCA's styles, taken off when they press Done in the 3D
	 * hair editor ({@link HairLooks#apply}). Villagers always wear the 3D hair.
	 */
	static final AttachmentType<Boolean> CLASSIC = AttachmentRegistry.create(JaymosKingdoms.id("hair_classic"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath());
	/**
	 * Whether a player's hair is tied now ({@link #tied}), kept beside {@link #STATE} each time it is shown, so the ] wheel's
	 * hair gesture (Powers' {@code core.Emotes}) reads Untie hair while it's tied and Tie hair while it's down (Andy,
	 * 2026-12-13: "While your hair is tied, the option should say untie, and vice versa"). Saved, and synced to that player alone.
	 */
	static final AttachmentType<Boolean> TIED = AttachmentRegistry.create(JaymosKingdoms.id("hair_tied"),
		builder -> builder.persistent(Codec.BOOL).copyOnDeath()
			.syncWith(ByteBufCodecs.BOOL, net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate.targetOnly()));

	/** Whether {@code who}'s hair is drawn as Immersive Hair Growth's 3D hair: everyone's, with it in, but a player who picked MCA's own. */
	public static boolean threeD(LivingEntity who) {
		return IHG && !(who instanceof Player p && Boolean.TRUE.equals(p.getAttached(CLASSIC)));
	}

	/**
	 * {@code player} now wears MCA's flat hair ({@code classic}) or the 3D hair. Going flat forgets the 3D hair picked in the
	 * creator, so the MCA style they pick next is their hair as it is; either way MCA's layers are laid out again for it.
	 */
	static void classic(ServerPlayer player, boolean classic) {
		if (!IHG || Boolean.TRUE.equals(player.getAttached(CLASSIC)) == classic) {
			return;
		}
		if (classic) {
			player.setAttached(CLASSIC, true);
			player.removeAttached(START_PICK);
		} else {
			player.removeAttached(CLASSIC);
		}
		if (McaCompat.LOADED && McaHair.has(player)) {
			show(player, state(player.level(), player), null);
		}
	}

	/** A comb (restyling within your length) or a tailor's chair ({@link HairSalon}), open for {@code player}. */
	record Session(int kind, @Nullable UUID tailor, int fee, long opened, boolean paid) {
		static final int COMB = 1, SALON = 2;
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	/**
	 * What the tailor's chair will make of someone's hair ({@link HairSalon}): picked and paid for, but not shown until the
	 * tailor has done the work ({@link BarberChair}), with the dye to put on, if any.
	 */
	record Pending(State state, @Nullable Integer dye, float cutRows, boolean burn, @Nullable UUID tailor) {
	}

	private static final Map<UUID, Pending> PENDING = new HashMap<>();
	/** The dye someone had when an editor was sent in, so a comb or a tailor's editor can't colour hair. */
	private static final Map<UUID, Integer> DYE_BEFORE = new HashMap<>();

	public static Item SCISSORS, HAIR_TIE, RAZOR, WIG;

	/** Client → server: what the H menu's Hair page shows ({@link Info}). */
	public record Ask() implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("hair_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.unit(new Ask());

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Client → server: the beard picked on the Hair page of MCA's creator (a stage, {@link HairCuts#NO_BEARD} to {@link HairCuts#FULL_BEARD}). */
	public record StartBeard(int stage) implements CustomPacketPayload {
		public static final Type<StartBeard> TYPE = new Type<>(JaymosKingdoms.id("hair_start_beard"));
		public static final StreamCodec<RegistryFriendlyByteBuf, StartBeard> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, StartBeard::stage,
			StartBeard::new);

		@Override
		public Type<StartBeard> type() {
			return TYPE;
		}
	}

	/** Server → client: your hair's length (rows), how fast it grows (rows a day; 0: it doesn't), the tie, days of dye left, and your beard's stage (-1: none grows). */
	public record Info(float length, float rate, int tie, int dyeDays, boolean mca, int beard) implements CustomPacketPayload {
		public static final Type<Info> TYPE = new Type<>(JaymosKingdoms.id("hair_info"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Info> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Info::length,
			ByteBufCodecs.FLOAT, Info::rate, ByteBufCodecs.VAR_INT, Info::tie, ByteBufCodecs.VAR_INT, Info::dyeDays, ByteBufCodecs.BOOL, Info::mca,
			ByteBufCodecs.VAR_INT, Info::beard, Info::new);

		@Override
		public Type<Info> type() {
			return TYPE;
		}
	}

	private HairGrowth() {
	}

	static void register() {
		SCISSORS = item("scissors", new Item.Properties().durability(238));
		HAIR_TIE = item("hair_tie", new Item.Properties().stacksTo(16));
		RAZOR = item("razor", new Item.Properties().durability(64));
		// a wig sits on the head like a hat, drawn as hair (show), not as armour
		WIG = item("wig", new Item.Properties().stacksTo(1).component(net.minecraft.core.component.DataComponents.EQUIPPABLE,
			net.minecraft.world.item.equipment.Equippable.builder(net.minecraft.world.entity.EquipmentSlot.HEAD)
				.setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER).build()));
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.insertAfter(Items.SHEARS, SCISSORS);
			output.insertAfter(SCISSORS, RAZOR);
			output.insertAfter(RAZOR, HAIR_TIE);
			output.insertAfter(HAIR_TIE, WIG);
		});
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Info.TYPE, Info.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> sendInfo(context.player()));
		PayloadTypeRegistry.serverboundPlay().register(StartBeard.TYPE, StartBeard.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(StartBeard.TYPE, (payload, context) -> startBeard(context.player(), payload.stage()));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> loadConfig());
		if (IHG && McaCompat.LOADED) {
			HairLooks.register();
		}
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SESSIONS.clear();
			DYE_BEFORE.clear();
			PENDING.clear();
			AFRO_SAID.clear();
		});
		// leaving mid-sitting: the work is done all the same
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> finishCut(handler.player));
		// a wig put on or taken off shows at once
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.EQUIPMENT_CHANGE.register((entity, slot, previous, next) -> {
			if (slot == net.minecraft.world.entity.EquipmentSlot.HEAD && (previous.is(WIG) || next.is(WIG)) && McaCompat.LOADED
				&& entity.level() instanceof ServerLevel level && McaHair.has(entity)) {
				show(entity, state(level, entity), null);
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PLAYER_EVERY == 0 && McaCompat.LOADED) {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					if (PENDING.containsKey(p.getUUID()) && session(p) == null && !BarberChair.cutting(p)) {
						// a sitting left without the work being done (the chair's screen never closed): do it now
						finishCut(p);
					}
					step(p.level(), p);
				}
			}
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!McaCompat.LOADED || !(player instanceof ServerPlayer p) || !(level instanceof ServerLevel server)) {
				return InteractionResult.PASS;
			}
			if (stack.is(RAZOR) || stack.is(SCISSORS) && p.isShiftKeyDown() && bearded(p)) {
				return shaveSelf(server, p, hand, stack.is(RAZOR)) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			}
			if (stack.is(SCISSORS) || stack.is(Items.SHEARS)) {
				return trimSelf(server, p, hand, stack.is(SCISSORS) ? SCISSOR_CUT : SHEAR_CUT) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			}
			if (stack.is(HAIR_TIE)) {
				return tieUp(server, p, hand) ? InteractionResult.SUCCESS : InteractionResult.PASS;
			}
			return InteractionResult.PASS;
		});
	}

	private static Item item(String name, Item.Properties props) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, JaymosKingdoms.id(name));
		return Registry.register(BuiltInRegistries.ITEM, key, new Item(props.setId(key)));
	}

	/** config/jaymoskingdoms/hair.json: {@code rows_per_day}, {@code dye_days} and {@code beard_per_day}, written with the defaults if missing. */
	private static void loadConfig() {
		Path file = FabricLoader.getInstance().getConfigDir().resolve("jaymoskingdoms").resolve("hair.json");
		try {
			if (Files.exists(file)) {
				JsonObject o = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				if (o.has("rows_per_day")) {
					rowsPerDay = Math.max(0.0F, o.get("rows_per_day").getAsFloat());
				}
				if (o.has("dye_days")) {
					dyeDays = Math.max(1, o.get("dye_days").getAsInt());
				}
				if (o.has("beard_per_day")) {
					beardPerDay = Math.max(0.0F, o.get("beard_per_day").getAsFloat());
				}
			} else {
				Files.createDirectories(file.getParent());
				Files.writeString(file, "{\n  \"rows_per_day\": " + rowsPerDay + ",\n  \"dye_days\": " + dyeDays + ",\n  \"beard_per_day\": "
					+ beardPerDay + "\n}\n");
			}
		} catch (Exception e) {
			JaymosKingdoms.LOGGER.warn("Couldn't read {}; hair keeps its defaults", file, e);
		}
	}

	// ---- growing ---------------------------------------------------------------------------------------------------------

	/** A villager's step ({@code VillagerWorkMixin}): their hair is looked at once a minute, staggered. */
	public static void villagerTick(ServerLevel level, LivingEntity villager) {
		if (McaCompat.LOADED && (level.getGameTime() + villager.getId()) % VILLAGER_EVERY == 0) {
			step(level, villager);
		}
	}

	/** {@code who}'s hair grows for the time gone by, a dye washes out if its days are up, and MCA shows the result. */
	static void step(ServerLevel level, LivingEntity who) {
		if (!who.isAlive() || !McaHair.has(who)) {
			return;
		}
		State s = state(level, who);
		if (!(who instanceof Player)) {
			s = keepLook(level, who, s);
			if (TUCKED.equals(s.look())) {
				s = tuck(s);
			}
			if (who instanceof net.minecraft.world.entity.npc.villager.Villager v) {
				afroRemark(level, v, s);
			}
		}
		long now = level.getGameTime();
		float length = s.length(), beard = s.beard();
		boolean bearded = bearded(who);
		if (grows(who) && now > s.at()) {
			length = Math.min(cap(who, s), length + rowsPerDay * (now - s.at()) / (float)DAY);
			if (bearded) {
				beard = Math.min(beardCap(who, s), beard + beardPerDay * (now - s.at()) / (float)DAY);
			}
		}
		// hair is only cut by someone (a monk's or a guard's way cuts it in keepLook); a villager's beard is kept as they keep it
		s = s.grownTo(Math.max(length, s.length()), !bearded ? 0.0F : who instanceof Player ? Math.max(beard, s.beard()) : beard, now);
		Integer dye = null;
		if (s.dye() != UNDYED && now - s.dyedAt() > dyeDays * DAY) {
			// the dye has washed out (an elder's grey comes back with OldAge's next look)
			if (McaHair.dye(who) == s.dye()) {
				dye = UNDYED;
			}
			s = s.withDye(UNDYED, 0L);
		}
		Float startBeard = who instanceof ServerPlayer p ? p.getAttached(START_BEARD) : null;
		if (startBeard != null) {
			// the beard picked in MCA's creator (a hard start still leaves it full, below)
			who.removeAttached(START_BEARD);
			if (bearded) {
				s = s.withBeard(startBeard);
			}
		}
		s = picked(who, s);
		if (who instanceof ServerPlayer p && Boolean.TRUE.equals(p.getAttached(ROUGH))) {
			p.removeAttached(ROUGH);
			s = s.withLength(Math.max(s.length(), ROUGH_LENGTH));
			if (bearded) {
				s = s.withBeard(Math.max(s.beard(), FULL_DAYS));
			}
		}
		if (who instanceof ServerPlayer p && Boolean.TRUE.equals(p.getAttached(VOWED))) {
			p.removeAttached(VOWED);
			s = s.withLength(CROPPED).withBeard(0.0F).withTie(UNTIED, 0);
		}
		Integer startTie = who instanceof ServerPlayer p ? p.getAttached(START_TIE) : null;
		if (startTie != null) {
			who.removeAttached(START_TIE);
			if (s.tie() == UNTIED && s.length() >= TIE_LENGTH) {
				s = s.withTie(startTie == BRAID && !McaHair.male(who) ? TWO_BRAIDS : startTie, 0);
			}
		}
		show(who, s, dye);
		if (who instanceof net.minecraft.world.entity.npc.villager.Villager v) {
			HairErrands.consider(level, v, s);
		}
	}

	/** {@code who}'s hair as we keep it; first time (or after something else gave them a new look), taken from MCA's look. */
	static State state(ServerLevel level, LivingEntity who) {
		State s = who.getAttached(STATE);
		String[] now = McaHair.layers(who);
		if (now == null) {
			return s == null ? fresh(level, new String[] {"", "", "", "", ""}) : s;
		}
		if (s == null || !Arrays.equals(now, s.shown().toArray(String[]::new))) {
			// a new look from somewhere else (MCA's creator, a borrowed face, a changeling's own): their hair is what it shows
			s = adopt(level, now, s);
			who.setAttached(STATE, s);
		}
		return s;
	}

	/** {@code player}'s hair as we keep it, or (no MCA look yet: still in the creator) a fresh head of it. */
	static State stateOrFresh(ServerPlayer player) {
		State s = player.getAttached(STATE);
		return McaHair.has(player) ? state(player.level(), player) : s != null ? s : fresh(player.level(), new String[] {"", "", "", "", ""});
	}

	private static State fresh(ServerLevel level, String[] layers) {
		return new State(0.0F, level.getGameTime(), List.of(layers), List.of(layers), UNTIED, 0, UNDYED, 0L, 0.0F, "", Shape.NONE);
	}

	/** Their hair as {@code layers} shows it: that style, as long as it reaches (a dye of ours is kept). */
	private static State adopt(ServerLevel level, String[] layers, @Nullable State old) {
		String[] styled = new String[layers.length];
		for (int i = 0; i < layers.length; i++) {
			styled[i] = HairCuts.original(layers[i]);
		}
		int reach = reach(styled);
		float length = reach > 0 ? reach : styled[BANGS].isBlank() ? FRINGE - 1.0F : -1.0F;
		// a beard isn't part of MCA's look: it stays, and so does the look of their land or calling
		return new State(length, level.getGameTime(), List.of(styled), List.of(layers), UNTIED, 0,
			old == null ? UNDYED : old.dye(), old == null ? 0L : old.dyedAt(), old == null ? 0.0F : old.beard(), old == null ? "" : old.look(),
			old == null ? Shape.NONE : old.shape());
	}

	/** How far down the body a style reaches (rows), by its base, back and front. */
	static int reach(String[] styled) {
		return Math.max(HairCuts.natural(styled[BASE]), Math.max(HairCuts.natural(styled[BACK]), HairCuts.natural(styled[FRONT])));
	}

	/** Whether {@code who}'s hair grows: not the undead, the Hollow, or anyone left for dead. */
	static boolean grows(LivingEntity who) {
		if (Restoration.undead(who) || VillagerHeritage.of(who) == Heritage.Kind.HOLLOW) {
			return false;
		}
		return !(who instanceof Player p && PowersCompat.dead(p));
	}

	/** How long {@code who}'s hair can grow: to the hip, or (a man born to go bald, whose own hair is short) no further than short. */
	private static float cap(LivingEntity who, State s) {
		// a wayfarer's hair keeps to their own look (WayfarerLooks)
		Float fixed = WayfarerLooks.length(who);
		if (fixed != null) {
			return fixed;
		}
		boolean bald = McaHair.man(who) && Math.floorMod(who.getUUID().getLeastSignificantBits(), BALD_ONE_IN) == 0
			&& s.styled(BACK).isBlank() && HairCuts.natural(s.styled(BASE)) == 0;
		if (bald) {
			return Math.min(0.0F, Math.max(s.length(), CROPPED));
		}
		// a monk keeps his head shaved, and a guard his hair cropped
		if (MONK.equals(s.look())) {
			return CROPPED;
		}
		if (GUARD.equals(s.look()) && McaHair.man(who)) {
			return -1.0F;
		}
		return HairCuts.BODY_ROWS;
	}

	// ---- beards (Andy's A3 pick) -----------------------------------------------------------------------------------------

	/** Whether {@code who} grows a beard: grown men by MCA's reckoning, players included (by the look they chose). */
	static boolean bearded(LivingEntity who) {
		return !who.isBaby() && McaHair.male(who);
	}

	/** How long a villager lets their beard grow (days), as their land or calling keeps it or as they like it; a player's grows on. */
	private static float beardCap(LivingEntity who, State s) {
		if (who instanceof Player) {
			return Float.MAX_VALUE;
		}
		Float fixed = WayfarerLooks.beard(who);
		if (fixed != null) {
			return fixed;
		}
		int pick = (int)Math.floorMod(who.getUUID().getMostSignificantBits() >>> 8, 20L);
		return switch (s.look()) {
			case MONK -> SHAVEN;
			case NORTH -> KEPT_FULL;
			case GUARD -> pick < 10 ? KEPT_SHORT : SHAVEN;
			case BLOSSOM -> pick < 6 ? KEPT_SHORT : SHAVEN;
			case SAILOR -> pick < 7 ? KEPT_FULL : pick < 14 ? KEPT_SHORT : SHORT_DAYS - 1.0F;
			default -> pick < 5 ? KEPT_FULL : pick < 10 ? KEPT_SHORT : SHAVEN;
		};
	}

	// ---- the looks of a land or a calling (Andy's D1 pick) -----------------------------------------------------------------

	/**
	 * What {@code who} wears for their calling (a monk, a guard, a sailor) or their land (the north's and the barbarians'
	 * braids, the blossom lands' topknots and buns), or {@link #PLAIN} (MCA's own look). A calling always shows; a land's way
	 * is taken up by most of its people, not all. The land is only looked at once (after that it's in {@code s}).
	 */
	static String lookOf(ServerLevel level, LivingEntity who, State s) {
		String look = ownLook(level, who, s);
		return PLAIN.equals(look) && tucks(who, s) ? TUCKED : look;
	}

	private static String ownLook(ServerLevel level, LivingEntity who, State s) {
		if (who instanceof Worker w && (w.role() == IllagerSites.MONK || w.role() == IllagerSites.PRIOR || w.role() == IllagerSites.HERBALIST)) {
			return MONK;
		}
		// judges, lords and crowned heads wear a wig
		if (Rulers.is(who) || "judge".equals(who.getAttached(ZFighterFolk.PART))) {
			return NOBLE;
		}
		if (Downed.isGuard(who)) {
			return GUARD;
		}
		if (Crewmen.tagged(who) || who instanceof Worker w && Pirates.isSailor(w.role())) {
			return SAILOR;
		}
		if (!s.look().isEmpty() && !s.look().equals(MONK) && !s.look().equals(GUARD) && !s.look().equals(SAILOR) && !s.look().equals(NOBLE)) {
			return s.look();
		}
		if (Math.floorMod(who.getUUID().getLeastSignificantBits() >>> 16, 10L) >= 7) {
			return PLAIN;
		}
		Faction f = who instanceof Worker w && level.getServer() != null ? Factions.get(level.getServer(), w.factionId()) : null;
		if (f != null && f.type() == FactionType.BARBARIAN) {
			return NORTH;
		}
		Climate land = Climate.at(level, f != null ? f.seat() : who.blockPosition());
		return land == Climate.TAIGA || land == Climate.SNOWY ? NORTH : land == Climate.CHERRY ? BLOSSOM : PLAIN;
	}

	/** Whether {@code who} (not a player) keeps afro hair tied down ({@link #TUCKED}): all but the few who wear it out. */
	static boolean tucks(LivingEntity who, State s) {
		return IHG && !(who instanceof Player) && HairLooks.afro(who, s) && !HairLooks.wearsAfroOut(who);
	}

	/** {@code s} tied down in a low bun, if it's loose and down to the collar (a bun needs {@link #TIE_LENGTH}: it's let grow to that). */
	static State tuck(State s) {
		if (s.tie() != UNTIED || s.length() < TUCK_FROM) {
			return s;
		}
		Shape sh = s.shape();
		return s.withLength(Math.max(s.length(), TIE_LENGTH)).withTie(BUN, 0)
			.withShape(new Shape(sh.structure(), 0, sh.bangs(), HairLooks.LOW, sh.natural()));
	}

	/** A villager takes up the look of their calling or land when it changes ({@link #lookOf}); after that it's theirs to restyle. */
	private static State keepLook(ServerLevel level, LivingEntity who, State s) {
		String look = lookOf(level, who, s);
		if (look.equals(s.look())) {
			return s;
		}
		boolean man = McaHair.man(who), first = s.look().isEmpty();
		State out = s.withLook(look);
		switch (look) {
			case MONK -> out = out.withStyled(new String[] {"", "", "", "", ""}).withLength(CROPPED).withTie(UNTIED, 0);
			case GUARD -> out = man ? out.withLength(Math.min(out.length(), -1.0F)).withTie(UNTIED, 0)
				: out.withLength(Math.max(out.length(), TIE_LENGTH)).withTie(BUN, 0);
			case SAILOR -> out = out.withLength(Math.max(out.length(), 6.0F)).withTie(QUEUE, 0);
			case NORTH -> out = out.withLength(Math.max(out.length(), 9.0F)).withTie(man ? BRAID : TWO_BRAIDS, 0);
			case BLOSSOM -> out = out.withLength(Math.max(out.length(), 6.0F))
				.withTie(man || Math.floorMod(who.getUUID().getMostSignificantBits(), 2L) == 0 ? TOPKNOT : BUN, 0);
			default -> {
			}
		}
		if (first && bearded(who)) {
			// someone met for the first time already wears the beard they keep
			out = out.withBeard(Math.min(beardCap(who, out), KEPT_FULL));
		}
		return out;
	}


	/**
	 * (A wayfarer's fixed look, {@link WayfarerLooks}) {@code who}'s hair set as given: MCA's {@code layers}, {@code length}
	 * rows, tied {@code tie}, worn {@code shape} (its natural colour shown as their own), a beard of {@code beard} days on a
	 * man; their own look from then on ({@link WayfarerLooks#HAIR_LOOK}), never a land's or a calling's.
	 */
	static void fix(ServerLevel level, LivingEntity who, String[] layers, float length, int tie, Shape shape, float beard) {
		if (!McaHair.has(who)) {
			return;
		}
		State s = state(level, who).withStyled(layers).withLength(length).withTie(tie, 0).withShape(shape)
			.withBeard(bearded(who) ? beard : 0.0F).withLook(WayfarerLooks.HAIR_LOOK).withDye(UNDYED, 0L);
		show(who, s, null);
	}

	/** The layers MCA should show for {@code s}. */
	static String[] shown(State s, UUID who) {
		return shown(s, who, false, IHG);
	}

	/** The layers MCA should show for {@code s}, under a wig if {@code wig} (the wig hides the hair's back and front, ties and all). */
	static String[] shown(State s, UUID who, boolean wig, boolean threeD) {
		if (threeD) {
			// Immersive Hair Growth draws the hair itself (HairLooks); MCA keeps the beard, a wig, and the base of the hair
			// as a cap painted on the scalp under the 3D hair ({@link #scalp})
			return new String[] {scalp(s, who), HairCuts.beard("", s.beardStage()), wig ? WIG_BACK : "", "", ""};
		}
		float l = s.length();
		int rows = l <= 0 ? 0 : Math.min(HairCuts.BODY_ROWS, (int)Math.floor(l));
		String[] out = new String[5];
		boolean tied = s.tie() != UNTIED && l >= TIE_LENGTH;
		out[BASE] = HairCuts.cut(s.styled(BASE), tied ? 0 : rows);
		out[BANGS] = HairCuts.beard(l < FRINGE ? "" : s.styled(BANGS), s.beardStage());
		out[FRONT] = l < COLLAR || tied ? "" : HairCuts.cut(s.styled(FRONT), rows);
		String back = "";
		if (l >= COLLAR) {
			back = s.styled(BACK);
			int baseReach = HairCuts.natural(s.styled(BASE));
			if ((back.isBlank() || HairCuts.natural(back) < rows) && Math.max(baseReach, HairCuts.natural(back)) < rows) {
				// grown past the end of the style: plain hair down the back, their own by their UUID
				back = "mca:skins/layered_hair/back/" + GROWN_OUT[Math.floorMod(who.getMostSignificantBits(), GROWN_OUT.length)] + ".png";
			}
			back = HairCuts.cut(back, rows);
		}
		out[BACK] = back;
		out[EXTRA] = l < 0 ? "" : s.styled(EXTRA);
		if (tied) {
			switch (s.tie()) {
				case PONYTAIL -> out[BACK] = HairCuts.cut(PONY_BACK, rows);
				case TWO_TAILS -> out[BACK] = HairCuts.cut(TWO_BACK, rows);
				case BRAID -> out[BACK] = HairCuts.cut(BRAID_BACK, rows);
				case QUEUE -> out[BACK] = HairCuts.cut(QUEUE_BACK, rows);
				case TWO_BRAIDS -> {
					out[BACK] = "";
					out[FRONT] = HairCuts.cut(BRAIDS_FRONT, rows);
				}
				case TOPKNOT -> {
					out[BACK] = "";
					out[EXTRA] = TOPKNOT_EXTRA;
				}
				default -> {
					out[BACK] = "";
					out[EXTRA] = BUN_EXTRA;
				}
			}
		}
		if (wig) {
			out[BACK] = WIG_BACK;
			out[FRONT] = "";
			out[EXTRA] = "";
		}
		return out;
	}

	/** MCA's short base hair (the cap over the top, back and sides of the head), one per person by UUID, for anyone without one. */
	private static final int MCA_BASES = 6;

	/**
	 * Under Immersive Hair Growth: MCA's base layer for {@code s}, cut to the head (no rows down the body), to lie under the 3D
	 * hair. Andy (2026-12-10): "hair clips still clip as they dont follow the player's head so there are various baldspots".
	 * The mod's hair is modelled over a player skin that has hair painted on: its strands leave gaps (the sides above the
	 * ears, between the locks at the back) where that painted hair shows. An MCA body's skin is bare, so every gap, and
	 * every lock swinging off the head, showed bare scalp. MCA's base is that painted hair, in the hair's colour. Nothing
	 * for a shaved or bald head (nothing of the mod's shows either).
	 */
	static String scalp(State s, UUID who) {
		if (s.length() <= CROPPED) {
			return "";
		}
		return scalpOf(s.styled(BASE), who);
	}

	/** MCA's base layer {@code base} cut to the head (MCA's short base for {@code who} by UUID if blank): {@link #scalp}'s cap. */
	public static String scalpOf(@Nullable String base, UUID who) {
		if (base == null || base.isBlank()) {
			base = "mca:skins/layered_hair/base/" + (1 + Math.floorMod(who.getLeastSignificantBits() >>> 8, MCA_BASES)) + ".png";
		}
		return HairCuts.cut(base, 0);
	}

	/** Whether {@code who} wears a wig: one on their head, or (a judge, a lord, a crowned head) as their station does. */
	static boolean wigged(LivingEntity who, State s) {
		return NOBLE.equals(s.look()) || who.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD).is(WIG);
	}

	/** Saves {@code s} on {@code who} with what it shows, and has MCA show it (and {@code dye}, if not null) where it changed. */
	static void show(LivingEntity who, State s, @Nullable Integer dye) {
		String[] shown = shown(s, who.getUUID(), wigged(who, s), threeD(who));
		String[] now = McaHair.layers(who);
		int natural = s.shape().natural();
		if (natural != 0 && s.dye() == UNDYED && (dye == null || dye == UNDYED) && now != null) {
			// the colour picked in the creator is their own: what MCA shows with no dye on, and what a dye washes out to
			int own = UNDYED | natural;
			if (dye != null || McaHair.dye(who) != own) {
				dye = own;
			}
		}
		if (now != null && (!Arrays.equals(shown, now) || dye != null)) {
			McaHair.set(who, shown, dye);
		}
		State saved = s.withShown(shown);
		who.setAttached(STATE, saved);
		if (who instanceof Player && !Boolean.valueOf(tied(saved)).equals(who.getAttached(TIED))) {
			who.setAttached(TIED, tied(saved));
		}
		if (IHG) {
			HairLooks.sync(who, saved);
		}
	}

	// ---- cutting and tying -----------------------------------------------------------------------------------------------

	/** Scissors or shears used in the air: {@code player} trims {@code cut} rows off their own hair and keeps the lock. */
	private static boolean trimSelf(ServerLevel level, ServerPlayer player, InteractionHand hand, float cut) {
		if (!McaHair.has(player) || player.getCooldowns().isOnCooldown(player.getItemInHand(hand))) {
			return false;
		}
		State s = state(level, player);
		if (s.length() <= CROPPED) {
			player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.too_short"), true);
			return true;
		}
		s = untied(player, s.withLength(Math.max(CROPPED, s.length() - cut)), false);
		show(player, s, null);
		player.setAttached(CUT_AT, level.getGameTime());
		player.getItemInHand(hand).hurtAndBreak(1, player, hand);
		player.getCooldowns().addCooldown(player.getItemInHand(hand), 10);
		ItemStack lock = Hair.lockOf(player.getUUID(), CharacterNames.nameOf(player).getString());
		if (!player.getInventory().add(lock)) {
			player.drop(lock, false, net.minecraft.util.Prediction.SERVER_ONLY);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.6F, 1.4F);
		player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.now", lengthName(s.length())), true);
		return true;
	}

	/** A hair tie used in the air: a ponytail (a bun if sneaking); a second tie on a ponytail makes two tails. */
	private static boolean tieUp(ServerLevel level, ServerPlayer player, InteractionHand hand) {
		if (!McaHair.has(player)) {
			return false;
		}
		State s = state(level, player);
		if (s.length() < TIE_LENGTH) {
			player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.cant_tie"), true);
			return true;
		}
		int tie;
		if (s.tie() == UNTIED) {
			tie = player.isShiftKeyDown() ? BUN : PONYTAIL;
		} else if (s.tie() == PONYTAIL && !player.isShiftKeyDown()) {
			tie = TWO_TAILS;
		} else if (s.tie() == BUN && player.isShiftKeyDown()) {
			tie = TWO_BUNS;
		} else {
			player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.tied_already"), true);
			return true;
		}
		s = s.withTie(tie, s.ties() + 1);
		show(player, s, null);
		if (!player.isCreative()) {
			player.getItemInHand(hand).shrink(1);
		}
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.3F);
		return true;
	}

	/**
	 * A razor used in the air shaves {@code player}'s beard off; scissors used sneaking trim it back a stage (a full beard to
	 * a short one, a short one to stubble).
	 */
	private static boolean shaveSelf(ServerLevel level, ServerPlayer player, InteractionHand hand, boolean razor) {
		if (!McaHair.has(player) || player.getCooldowns().isOnCooldown(player.getItemInHand(hand))) {
			return false;
		}
		State s = state(level, player);
		if (!bearded(player) || s.beardStage() == HairCuts.NO_BEARD || !razor && s.beardStage() == HairCuts.STUBBLE) {
			player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.no_beard"), true);
			return true;
		}
		s = s.withBeard(razor ? 0.0F : trimmedBeard(s));
		show(player, s, null);
		player.getItemInHand(hand).hurtAndBreak(1, player, hand);
		player.getCooldowns().addCooldown(player.getItemInHand(hand), 10);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.PLAYERS, 0.4F, 1.8F);
		player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.beard_now", beardName(s.beardStage())), true);
		return true;
	}

	/** {@code s}'s beard trimmed back a stage (days of growth). */
	private static float trimmedBeard(State s) {
		return switch (s.beardStage()) {
			case HairCuts.FULL_BEARD -> SHORT_DAYS;
			case HairCuts.SHORT_BEARD -> STUBBLE_DAYS;
			default -> 0.0F;
		};
	}

	/** A beard's stage as a word: clean-shaven, stubble, a short beard, a full beard. */
	public static Component beardName(int stage) {
		String key = switch (stage) {
			case HairCuts.STUBBLE -> "stubble";
			case HairCuts.SHORT_BEARD -> "short";
			case HairCuts.FULL_BEARD -> "full";
			default -> "none";
		};
		return Component.translatable("hair.jaymoskingdoms.beard." + key);
	}

	/**
	 * Sneaking with a comb in the air ({@code McaCombMixin}), and Powers' ] wheel's Untie hair (by reflection): the ties come out
	 * and back to {@code player}; true if any did.
	 */
	public static boolean untie(ServerPlayer player) {
		if (!McaCompat.LOADED || !McaHair.has(player)) {
			return false;
		}
		State s = state(player.level(), player);
		if (s.tie() == UNTIED) {
			return false;
		}
		show(player, untied(player, s, true), null);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.5F, 1.0F);
		return true;
	}

	/**
	 * (For Powers' ] wheel, by reflection) Whether {@code player}'s hair is tied, as last shown ({@link #TIED}): on the client
	 * for yourself, and on the server. Null while we keep no hair for them (no MCA look), so the wheel goes by its own.
	 */
	public static @Nullable Boolean tiedNow(Player player) {
		return player.getAttached(TIED);
	}

	/**
	 * (For Powers' ] wheel, by reflection: its Tie hair gesture, once the tie is pulled snug) {@code player} ties their hair
	 * back with a hair tie from their pack, as one used in the air does ({@link #tieUp}): a ponytail, a bun if sneaking. Too
	 * short, or no hair tie on them (in creative none is needed), and they're told so. False while we keep no hair for them.
	 */
	public static boolean tieByGesture(ServerPlayer player) {
		if (!McaCompat.LOADED || !McaHair.has(player)) {
			return false;
		}
		State s = state(player.level(), player);
		if (tied(s)) {
			return true;
		}
		if (s.length() < TIE_LENGTH) {
			player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.cant_tie"), true);
			return true;
		}
		int slot = -1;
		for (int i = 0; i < player.getInventory().getContainerSize() && slot < 0; i++) {
			if (player.getInventory().getItem(i).is(HAIR_TIE)) {
				slot = i;
			}
		}
		if (slot < 0 && !player.isCreative()) {
			player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.need_tie"), true);
			return true;
		}
		show(player, s.withTie(player.isShiftKeyDown() ? BUN : PONYTAIL, s.ties() + 1), null);
		if (!player.isCreative()) {
			player.getInventory().getItem(slot).shrink(1);
		}
		return true;
	}

	/** {@code s} with its ties out (always if {@code always}, else only once the hair is too short to hold them), given back. */
	static State untied(LivingEntity who, State s, boolean always) {
		if (s.tie() == UNTIED || !always && s.length() >= TIE_LENGTH) {
			return s;
		}
		if (who instanceof ServerPlayer p && s.ties() > 0) {
			ItemStack ties = new ItemStack(HAIR_TIE, s.ties());
			if (!p.getInventory().add(ties)) {
				p.drop(ties, false, net.minecraft.util.Prediction.SERVER_ONLY);
			}
		}
		return s.withTie(UNTIED, 0);
	}

	/** Their hair's length as a word: cropped, short, collar, shoulder, mid-back, long, to the hip. */
	public static Component lengthName(float length) {
		String key = length < FRINGE ? "cropped" : length < 1 ? "short" : length < TIE_LENGTH ? "collar" : length < 7 ? "shoulder"
			: length < 10 ? "midback" : length < HairCuts.BODY_ROWS ? "long" : "hip";
		return Component.translatable("hair.jaymoskingdoms.length." + key);
	}

	// ---- the comb, with Immersive Hair Growth (Andy, 2026-12-04: tools just quick-style) ----------------------------------

	/** The longest loose hair a comb styles (Immersive Hair Growth's lengths: its styles stop there); longer, tie it back. */
	static final int LONGEST_STYLED = 5;

	/** {@code length} (rows) as one of Immersive Hair Growth's lengths: 0 (bald) to 8 (extra long). */
	public static int looksLength(float length) {
		return length <= CROPPED ? 0 : length < FRINGE ? 1 : length < 1.0F ? 2 : length < TIE_LENGTH ? 3 : length < 6.0F ? 4
			: length < 8.0F ? 5 : length < 10.0F ? 6 : length < HairCuts.BODY_ROWS ? 7 : 8;
	}

	/** One of Immersive Hair Growth's lengths (0 to 8) as rows: the shortest hair that shows as it. */
	public static float rowsOf(int looksLength) {
		return switch (Math.clamp(looksLength, 0, 8)) {
			case 0 -> CROPPED;
			case 1 -> -3.0F;
			case 2 -> -1.0F;
			case 3 -> COLLAR;
			case 4 -> TIE_LENGTH;
			case 5 -> 6.0F;
			case 6 -> 8.0F;
			case 7 -> 10.0F;
			default -> HairCuts.BODY_ROWS;
		};
	}

	/** Whether {@code s} is tied (a tie holds only on hair long enough). */
	static boolean tied(State s) {
		return s.tie() != UNTIED && s.length() >= TIE_LENGTH;
	}

	/** {@code s} combed once more: the next style on loose hair, the next bangs on tied hair; null if it can't be. */
	static @Nullable State combed(LivingEntity who, State s) {
		int l = looksLength(s.length());
		if (wigged(who, s)) {
			return null;
		}
		if (tied(s)) {
			return s.withShape(s.shape().withStyle(s.shape().style(), (s.shape().bangs() + 1) % 4));
		}
		if (l < 3 || l > LONGEST_STYLED) {
			return null;
		}
		return s.withShape(s.shape().withStyle((s.shape().style() + 1) % 5, s.shape().bangs()));
	}

	/** What {@code s} is combed into now: a style's name, or the bangs' on tied hair (Immersive Hair Growth's own words). */
	static Component combName(State s) {
		return tied(s) ? Component.translatable("screen.immersivehairgrowth.bangs." + s.shape().bangs())
			: Component.translatable("screen.immersivehairgrowth.style." + s.shape().style());
	}

	/** Why {@code s} can't be combed: too short, too long to style loose (tie it back), or under a wig. */
	static Component cantComb(LivingEntity who, State s) {
		return Component.translatable(wigged(who, s) ? "hair.jaymoskingdoms.comb.wig" : looksLength(s.length()) < 3 ? "hair.jaymoskingdoms.comb.short"
			: "hair.jaymoskingdoms.comb.long");
	}

	/** MCA's comb in the air ({@code McaCombMixin}): {@code player}'s hair is combed into its next style. */
	public static void combSelf(ServerPlayer player, InteractionHand hand) {
		ItemStack comb = player.getItemInHand(hand);
		if (!McaCompat.LOADED || !McaHair.has(player) || player.getCooldowns().isOnCooldown(comb)) {
			return;
		}
		State s = state(player.level(), player);
		State combed = combed(player, s);
		if (combed == null) {
			player.sendSystemMessage(cantComb(player, s), true);
			return;
		}
		show(player, combed, null);
		player.getCooldowns().addCooldown(comb, 10);
		player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.4F, 1.6F);
		player.sendSystemMessage(Component.translatable("hair.jaymoskingdoms.combed", combName(combed)), true);
	}

	/** Someone combs {@code who}'s hair into its next style; null if it can't be, else what it's combed into. */
	static @Nullable Component combOther(ServerLevel level, LivingEntity who) {
		State s = state(level, who);
		State combed = combed(who, s);
		if (combed == null) {
			return null;
		}
		show(who, combed, null);
		level.playSound(null, who.getX(), who.getEyeY(), who.getZ(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.4F, 1.6F);
		return combName(combed);
	}

	// ---- MCA's creator (HairLooks: Immersive Hair Growth's editor is its Hair page) ---------------------------------------

	/** Whether {@code player} is still making their character (MCA's creator, or our story before it). */
	static boolean inCreator(ServerPlayer player) {
		return LifeStory.making(player) || McaCompat.destinyPending(player);
	}

	/** {@code player} picked {@code pick} on the creator's Hair page: kept for MCA's look, and put on now if they have one. */
	static void pick(ServerPlayer player, Pick pick) {
		player.setAttached(START_PICK, pick);
		if (McaCompat.LOADED && McaHair.has(player)) {
			State s = picked(player, state(player.level(), player));
			show(player, s, s.shape().natural() != 0 ? UNDYED | s.shape().natural() : null);
		} else if (IHG) {
			HairLooks.syncPick(player);
		}
	}

	/** {@code s} with the hair {@code who} picked in the creator, if any (forgotten once the creator is done). */
	static State picked(LivingEntity who, State s) {
		Pick pick = who instanceof ServerPlayer p ? p.getAttached(START_PICK) : null;
		if (pick == null) {
			return s;
		}
		if (!inCreator((ServerPlayer)who)) {
			who.removeAttached(START_PICK);
		}
		State out = s.withLength(pick.length()).withShape(pick.shape());
		return out.withTie(pick.tie() != UNTIED && pick.length() >= TIE_LENGTH ? pick.tie() : UNTIED, 0);
	}

	// ---- MCA's editors (McaEditorHairMixin) --------------------------------------------------------------------------------

	/** A comb was used in the air or on someone ({@code McaCombMixin}): what {@code player} picks in MCA's editor keeps its length. */
	public static void combing(ServerPlayer player) {
		SESSIONS.put(player.getUUID(), new Session(Session.COMB, null, 0, player.level().getGameTime(), false));
	}

	static void openSalon(ServerPlayer player, UUID tailor, int fee) {
		SESSIONS.put(player.getUUID(), new Session(Session.SALON, tailor, fee, player.level().getGameTime(), false));
	}

	static @Nullable Session session(ServerPlayer player) {
		Session s = SESSIONS.get(player.getUUID());
		if (s != null && player.level().getGameTime() - s.opened() > SESSION_TICKS) {
			SESSIONS.remove(player.getUUID());
			return null;
		}
		return s;
	}

	static void paid(ServerPlayer player) {
		Session s = SESSIONS.get(player.getUUID());
		if (s != null) {
			SESSIONS.put(player.getUUID(), new Session(s.kind(), s.tailor(), s.fee(), s.opened(), true));
		}
	}

	/**
	 * MCA's editor sends {@code data} for {@code target}: our cut hair goes back to the uncut style in it, so MCA keeps and
	 * shows the style, and {@link #afterEdit} cuts it again.
	 */
	public static void beforeEdit(ServerPlayer editor, @Nullable Entity target, CompoundTag data) {
		if (!McaCompat.LOADED || !(target instanceof LivingEntity who) || !McaHair.has(who)) {
			return;
		}
		State s = state(editor.level(), who);
		McaHair.uncut(data, s.shown().toArray(String[]::new), s.styled().toArray(String[]::new));
		DYE_BEFORE.put(editor.getUUID(), McaHair.dye(who));
	}

	/**
	 * MCA has applied an editor's data to {@code target}. A new style picked with a comb keeps its length; one picked in a
	 * tailor's chair cuts the hair to it (it never adds length); one picked anywhere else (MCA's creator) is their hair as
	 * it is. Neither a comb nor a tailor's editor colours hair. Then the hair is cut to its length again.
	 */
	public static void afterEdit(ServerPlayer editor, @Nullable Entity target) {
		Integer dyeBefore = DYE_BEFORE.remove(editor.getUUID());
		if (!McaCompat.LOADED || !(target instanceof LivingEntity who) || !McaHair.has(who)) {
			return;
		}
		State s = who.getAttached(STATE);
		String[] now = McaHair.layers(who);
		if (now == null) {
			return;
		}
		String[] picked = new String[now.length];
		for (int i = 0; i < now.length; i++) {
			picked[i] = HairCuts.original(now[i]);
		}
		Session session = session(editor);
		if (session != null && session.kind() == Session.SALON && who == editor && s != null) {
			// the tailor's chair: the style is cut to (never longer than the hair reaches), but shows only once the tailor has
			// done the work (BarberChair); until then MCA shows the hair as it was
			State base = salonState(editor);
			if (!Arrays.equals(picked, base.styled().toArray(String[]::new))) {
				int reach = reach(picked);
				float l = Math.min(base.length(), reach > 0 ? reach : -1.0F);
				salonSet(editor, untied(who, base.withStyled(picked).withLength(l), true), null, base.length() - l);
				HairSalon.charge(editor, session);
			}
			who.setAttached(STATE, s.withShown(now));
			show(who, s, dyeBefore != null && McaHair.dye(who) != dyeBefore ? dyeBefore : null);
			return;
		}
		if (s == null || !Arrays.equals(picked, s.styled().toArray(String[]::new)) && session == null) {
			s = adopt(editor.level(), picked, s);
		} else if (!Arrays.equals(picked, s.styled().toArray(String[]::new))) {
			s = s.withStyled(picked);
		}
		Integer dye = null;
		if (session != null && dyeBefore != null && McaHair.dye(who) != dyeBefore) {
			dye = dyeBefore;
		}
		who.setAttached(STATE, s.withShown(now));
		show(who, picked(who, s), dye);
	}

	// ---- the tailor's work (HairSalon): picked now, shown once it's done (BarberChair) ------------------------------------

	/** What {@code player}'s hair will be once the chair's work is done: what's waiting on the tailor, else as it is. */
	static State salonState(ServerPlayer player) {
		Pending p = PENDING.get(player.getUUID());
		return p != null ? p.state() : state(player.level(), player);
	}

	/** The chair's work on {@code player} so far comes to {@code s} (and {@code dye}, if not null), with {@code cut} rows more off. */
	static void salonSet(ServerPlayer player, State s, @Nullable Integer dye, float cut) {
		Pending old = PENDING.get(player.getUUID());
		Session session = session(player);
		PENDING.put(player.getUUID(), new Pending(s, dye != null ? dye : old == null ? null : old.dye(),
			(old == null ? 0.0F : old.cutRows()) + Math.max(0.0F, cut), old != null && old.burn(),
			session != null ? session.tailor() : old == null ? null : old.tailor()));
	}

	/** Whether the chair has work waiting to be done on {@code player}. */
	static boolean pending(ServerPlayer player) {
		return PENDING.containsKey(player.getUUID());
	}

	/** How many rows the chair's work so far takes off {@code player}'s hair. */
	static float pendingCut(ServerPlayer player) {
		Pending p = PENDING.get(player.getUUID());
		return p == null ? 0.0F : p.cutRows();
	}

	/** What's cut off {@code player} in the chair this sitting goes in the fire, not the basket ({@link HairBasket}). */
	static void burnPending(ServerPlayer player) {
		Pending p = PENDING.get(player.getUUID());
		if (p != null) {
			PENDING.put(player.getUUID(), new Pending(p.state(), p.dye(), p.cutRows(), true, p.tailor()));
		}
	}

	/**
	 * The tailor has done the work ({@link BarberChair}, or {@code player} left before it was done): the new look shows, the
	 * cut is fresh ({@link #impression}), and the hair cut off lies in the tailor's basket for a day unless it was paid to
	 * be burned.
	 */
	static void finishCut(ServerPlayer player) {
		Pending p = PENDING.remove(player.getUUID());
		if (p == null || !McaCompat.LOADED || !McaHair.has(player)) {
			return;
		}
		show(player, p.state(), p.dye());
		if (p.cutRows() > 0.0F) {
			player.setAttached(CUT_AT, player.level().getGameTime());
			if (!p.burn() && p.tailor() != null) {
				HairBasket.add(player.level(), p.tailor(), player.getUUID(), CharacterNames.nameOf(player).getString(), p.cutRows());
			}
		}
	}

	/** A tailor trims {@code rows} off {@code player}'s hair (to no shorter than cropped). */
	static void trimBy(ServerPlayer player, float rows) {
		State s = salonState(player);
		float l = Math.max(CROPPED, s.length() - rows);
		salonSet(player, untied(player, s.withLength(l), false), null, s.length() - l);
	}

	/** A tailor crops {@code player}'s hair close. */
	static void crop(ServerPlayer player) {
		State s = salonState(player);
		salonSet(player, untied(player, s.withLength(CROPPED), true), null, s.length() - CROPPED);
	}

	/** A tailor dyes {@code player}'s hair {@code argb} (or washes a dye out: {@link #UNDYED}). */
	static void dye(ServerPlayer player, int argb) {
		salonSet(player, salonState(player).withDye(argb, player.level().getGameTime()), argb, 0.0F);
	}

	/** A tailor shaves {@code player} clean (true) or trims their beard back a stage; false if there's no beard to do it to. */
	static boolean shave(ServerPlayer player, boolean clean) {
		State s = salonState(player);
		if (!bearded(player) || s.beardStage() == HairCuts.NO_BEARD || !clean && s.beardStage() == HairCuts.STUBBLE) {
			return false;
		}
		salonSet(player, s.withBeard(clean ? 0.0F : trimmedBeard(s)), null, 0.0F);
		return true;
	}

	// ---- someone else's hair (HairStyling, HairErrands) ---------------------------------------------------------------

	/** {@code who}'s hair has {@code rows} cut off by someone else (to no shorter than cropped); false if there's nothing to cut. */
	static boolean cutOther(ServerLevel level, LivingEntity who, float rows) {
		State s = state(level, who);
		if (s.length() <= CROPPED) {
			return false;
		}
		show(who, untied(who, s.withLength(Math.max(CROPPED, s.length() - rows)), false), null);
		who.setAttached(CUT_AT, level.getGameTime());
		return true;
	}

	/** {@code who}'s hair is cut to {@code length} by someone else, if it's longer; false if it wasn't. */
	static boolean cutTo(ServerLevel level, LivingEntity who, float length) {
		State s = state(level, who);
		if (s.length() <= length) {
			return false;
		}
		show(who, untied(who, s.withLength(Math.max(CROPPED, length)), false), null);
		who.setAttached(CUT_AT, level.getGameTime());
		return true;
	}

	/** Someone ties {@code who}'s loose hair back in a ponytail; false if it's too short or tied already. */
	static boolean tieOther(ServerLevel level, LivingEntity who) {
		State s = state(level, who);
		if (s.length() < TIE_LENGTH || s.tie() != UNTIED) {
			return false;
		}
		// a player gets the tie back when it comes out; a villager keeps it
		show(who, s.withTie(PONYTAIL, who instanceof Player ? 1 : 0), null);
		return true;
	}

	/** Someone shaves {@code who}'s beard off; false if there's none. */
	static boolean shaveOther(ServerLevel level, LivingEntity who) {
		State s = state(level, who);
		if (!bearded(who) || s.beardStage() == HairCuts.NO_BEARD) {
			return false;
		}
		show(who, s.withBeard(0.0F), null);
		return true;
	}

	// ---- people noticing, mourning and vows (Andy's D2 and D3 picks) -------------------------------------------------

	/** The tidy-minded: they notice how someone keeps their hair. */
	static final java.util.Set<String> TIDY = java.util.Set.of("sensitive", "anxious", "crabby", "introverted", "grumpy", "shy");
	/** Hearts a first impression moves, and how far past their style's own length hair has gone wild (rows). */
	static final int IMPRESSION_HEARTS = 4;
	static final float WILD_ROWS = 4.0F;

	/**
	 * {@code player} has just been introduced to {@code villager}: someone tidy-minded thinks a little better of a fresh cut
	 * (within a day) and a little worse of loose hair long gone wild, and says so.
	 */
	static void impression(ServerPlayer player, net.minecraft.world.entity.npc.villager.Villager villager) {
		if (!McaCompat.LOADED || !McaHair.has(player) || !TIDY.contains(McaCompat.personality(villager))) {
			return;
		}
		ServerLevel level = player.level();
		State s = state(level, player);
		Long cut = player.getAttached(CUT_AT);
		boolean fresh = cut != null && level.getGameTime() - cut < DAY;
		boolean wild = s.tie() == UNTIED && !wigged(player, s) && s.length() >= Math.max(reach(s.styled().toArray(String[]::new)), 1) + WILD_ROWS;
		if (!fresh && !wild) {
			return;
		}
		McaCompat.hearts(villager, player, fresh ? IMPRESSION_HEARTS : -IMPRESSION_HEARTS);
		Speech.tell(level, villager, player, Component.translatable("hair.jaymoskingdoms.impression." + (fresh ? "fresh" : "wild")
			+ "." + level.getRandom().nextInt(2)), Speech.WHITE);
	}

	/** A proud afro-wearer's remarks: at most one a day each, a one-in-this chance a minute with a player this near (blocks). */
	static final long AFRO_GAP = DAY;
	static final int AFRO_ONE_IN = 4;
	static final double AFRO_NEAR = 6.0;
	static final int AFRO_INTROS = 4, AFRO_PASSING = 6;
	/** When each proud afro-wearer last spoke of it (game time). */
	private static final Map<UUID, Long> AFRO_SAID = new HashMap<>();

	/** Whether {@code who} is one of the few who wear their afro out ({@link #TUCKED}): loose, down to the collar or past. */
	static boolean afroOut(LivingEntity who, State s) {
		return IHG && !(who instanceof Player) && PLAIN.equals(s.look()) && !tied(s) && s.length() >= TUCK_FROM && !wigged(who, s)
			&& HairLooks.afro(who, s) && HairLooks.wearsAfroOut(who);
	}

	/**
	 * {@code player} has just been introduced to {@code villager}: one of the few who wear their afro out says so (Andy,
	 * 2026-12-09: "only 2% wear it out and comment on it"). True if they did (a tidy-minded one's word on your hair waits).
	 */
	static boolean afroPride(ServerPlayer player, net.minecraft.world.entity.npc.villager.Villager villager) {
		if (!McaCompat.LOADED || !McaHair.has(villager)) {
			return false;
		}
		ServerLevel level = player.level();
		if (!afroOut(villager, state(level, villager))) {
			return false;
		}
		AFRO_SAID.put(villager.getUUID(), level.getGameTime());
		Speech.tell(level, villager, player, Component.translatable("hair.jaymoskingdoms.afro.intro." + level.getRandom().nextInt(AFRO_INTROS)),
			Speech.WHITE);
		return true;
	}

	/** (Each minute, {@link #step}) one of the few who wear their afro out now and then remarks on it to a player close by. */
	private static void afroRemark(ServerLevel level, net.minecraft.world.entity.npc.villager.Villager v, State s) {
		if (!afroOut(v, s) || level.getRandom().nextInt(AFRO_ONE_IN) != 0 || !Pondering.calm(v) || Emergencies.in(v)) {
			return;
		}
		long now = level.getGameTime();
		Long last = AFRO_SAID.get(v.getUUID());
		if (last != null && now - last < AFRO_GAP) {
			return;
		}
		Player near = level.getNearestPlayer(v.getX(), v.getY(), v.getZ(), AFRO_NEAR,
			e -> e instanceof ServerPlayer p && !p.isSpectator() && v.hasLineOfSight(p));
		if (near instanceof ServerPlayer p) {
			AFRO_SAID.put(v.getUUID(), now);
			Speech.tell(level, v, p, Component.translatable("hair.jaymoskingdoms.afro.passing." + level.getRandom().nextInt(AFRO_PASSING)), Speech.WHITE);
		}
	}

	/** {@code villager}, widowed, cuts their hair short for the burial. */
	static void mourn(ServerLevel level, net.minecraft.world.entity.npc.villager.Villager villager) {
		if (!McaCompat.LOADED || !McaHair.has(villager)) {
			return;
		}
		if (cutTo(level, villager, 0.0F)) {
			level.playSound(null, villager.getX(), villager.getY(), villager.getZ(), SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 0.5F, 1.2F);
		}
	}

	/** {@code player} takes a monk's vow: their head and chin are shaved (once they have a look of their own, if not yet). */
	public static void vow(ServerPlayer player) {
		if (!McaCompat.LOADED) {
			return;
		}
		if (!McaHair.has(player)) {
			player.setAttached(VOWED, true);
			return;
		}
		State s = state(player.level(), player);
		show(player, untied(player, s.withLength(CROPPED).withBeard(0.0F), true), null);
		player.setAttached(CUT_AT, player.level().getGameTime());
	}

	static float length(ServerPlayer player) {
		return McaHair.has(player) ? state(player.level(), player).length() : 0.0F;
	}

	// ---- starts and the H menu ----------------------------------------------------------------------------------------

	/**
	 * {@code player} sets out ({@link LifeStory}): on a hard road their hair is shaggy (and a man's beard full) once they have a
	 * look of their own; a whaler's or a Frostborn's or Warriorborn's hair is tied their people's way.
	 */
	static void roughStart(ServerPlayer player, LifeStory.Start start) {
		if (start == LifeStory.Start.ROCK_BOTTOM || start == LifeStory.Start.SHIPWRECK || start == LifeStory.Start.BANISHED
			|| start == LifeStory.Start.CAST_OUT || start == LifeStory.Start.CHAINED) {
			player.setAttached(ROUGH, true);
		}
		// the ways of your people (Andy's D1 pick): whalers wear a sailor's queue, the Frostborn and the Warriorborn braid their
		// hair; only if it's long enough to, and the comb takes it out
		Heritage.Kind heritage = Heritage.of(player);
		int tie = start == LifeStory.Start.WHALERS ? QUEUE
			: heritage == Heritage.Kind.FROSTBORN || heritage == Heritage.Kind.WARRIORBORN ? BRAID : UNTIED;
		if (tie != UNTIED) {
			player.setAttached(START_TIE, tie);
		}
	}

	/**
	 * Andy: "where is the hair customization?" A man picks his beard on the Hair page of MCA's creator ({@link StartBeard}):
	 * while he is still making his character it is put on as that many days' growth, and grows on from there. Only then; in
	 * play a beard is grown, or taken off with a razor, scissors or at the tailor's.
	 */
	static void startBeard(ServerPlayer player, int stage) {
		if (!McaCompat.LOADED || !(LifeStory.making(player) || McaCompat.destinyPending(player))) {
			return;
		}
		float days = switch (Math.clamp(stage, HairCuts.NO_BEARD, HairCuts.FULL_BEARD)) {
			case HairCuts.STUBBLE -> STUBBLE_DAYS;
			case HairCuts.SHORT_BEARD -> SHORT_DAYS;
			case HairCuts.FULL_BEARD -> FULL_DAYS;
			default -> 0.0F;
		};
		player.setAttached(START_BEARD, days);
	}

	private static void sendInfo(ServerPlayer player) {
		boolean mca = McaCompat.LOADED && McaHair.has(player);
		State s = mca ? state(player.level(), player) : null;
		int dyeLeft = s == null || s.dye() == UNDYED ? 0
			: (int)Math.max(1, (dyeDays * DAY - (player.level().getGameTime() - s.dyedAt()) + DAY - 1) / DAY);
		ServerPlayNetworking.send(player, new Info(s == null ? 0.0F : s.length(), mca && grows(player) ? rowsPerDay : 0.0F,
			s == null ? UNTIED : s.tie(), dyeLeft, mca, s != null && bearded(player) ? s.beardStage() : -1));
	}
}
