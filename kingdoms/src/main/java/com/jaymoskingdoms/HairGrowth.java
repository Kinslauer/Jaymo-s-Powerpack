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
 * </ul>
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
	/** The ties: a ponytail, a bun, two tails. */
	public static final int UNTIED = 0, PONYTAIL = 1, BUN = 2, TWO_TAILS = 3;
	/** MCA's own layers a tie uses: one tail, two tails (down the back) and a bun (on the back of the head). */
	static final String PONY_BACK = "mca:skins/layered_hair/back/15.png", TWO_BACK = "mca:skins/layered_hair/back/14.png",
		BUN_EXTRA = "mca:skins/layered_hair/extra/1.png";
	/** MCA's plain back layers that hair grows out into past the end of a style. */
	static final String[] GROWN_OUT = {"1", "2", "3", "4", "5", "6", "7", "9", "10", "11", "12", "13"};
	/** The five layers, in MCA's order: base, bangs, back, front, extra. */
	static final int BASE = 0, BANGS = 1, BACK = 2, FRONT = 3, EXTRA = 4;
	/** Starts that begin shaggy (Andy's A4 pick), and how long. */
	static final float ROUGH_LENGTH = 10.0F;

	/**
	 * Someone's hair: its {@code length} (body rows), grown up to {@code at} (game time), the {@code styled} layers they last
	 * chose (uncut), what is {@code shown} now, the {@code tie} and how many {@code ties} it took, and the {@code dye} we
	 * put on it and when.
	 */
	record State(float length, long at, List<String> styled, List<String> shown, int tie, int ties, int dye, long dyedAt) {
		static final Codec<State> CODEC = RecordCodecBuilder.create(i -> i.group(
			Codec.FLOAT.fieldOf("length").forGetter(State::length),
			Codec.LONG.fieldOf("at").forGetter(State::at),
			Codec.STRING.listOf().fieldOf("styled").forGetter(State::styled),
			Codec.STRING.listOf().fieldOf("shown").forGetter(State::shown),
			Codec.INT.optionalFieldOf("tie", UNTIED).forGetter(State::tie),
			Codec.INT.optionalFieldOf("ties", 0).forGetter(State::ties),
			Codec.INT.optionalFieldOf("dye", UNDYED).forGetter(State::dye),
			Codec.LONG.optionalFieldOf("dyed_at", 0L).forGetter(State::dyedAt)
		).apply(i, State::new));

		String styled(int layer) {
			return layer < this.styled.size() ? this.styled.get(layer) : "";
		}

		State withLength(float l) {
			return new State(l, this.at, this.styled, this.shown, this.tie, this.ties, this.dye, this.dyedAt);
		}

		State withStyled(String[] s) {
			return new State(this.length, this.at, List.of(s), this.shown, this.tie, this.ties, this.dye, this.dyedAt);
		}

		State withShown(String[] s) {
			return new State(this.length, this.at, this.styled, List.of(s), this.tie, this.ties, this.dye, this.dyedAt);
		}

		State withTie(int t, int n) {
			return new State(this.length, this.at, this.styled, this.shown, t, n, this.dye, this.dyedAt);
		}

		State withDye(int d, long when) {
			return new State(this.length, this.at, this.styled, this.shown, this.tie, this.ties, d, when);
		}

		State grownTo(float l, long when) {
			return new State(l, when, this.styled, this.shown, this.tie, this.ties, this.dye, this.dyedAt);
		}
	}

	static final AttachmentType<State> STATE = AttachmentRegistry.create(JaymosKingdoms.id("hair"),
		builder -> builder.persistent(State.CODEC).copyOnDeath());
	/** Set on a player whose start was a rough one, until their hair is first looked at with a look of their own. */
	static final AttachmentType<Boolean> ROUGH = AttachmentRegistry.create(JaymosKingdoms.id("hair_rough"),
		builder -> builder.persistent(Codec.BOOL));

	/** A comb (restyling within your length) or a tailor's chair ({@link HairSalon}), open for {@code player}. */
	record Session(int kind, @Nullable UUID tailor, int fee, long opened, boolean paid) {
		static final int COMB = 1, SALON = 2;
	}

	private static final Map<UUID, Session> SESSIONS = new HashMap<>();
	/** The dye someone had when an editor was sent in, so a comb or a tailor's editor can't colour hair. */
	private static final Map<UUID, Integer> DYE_BEFORE = new HashMap<>();

	public static Item SCISSORS, HAIR_TIE;

	/** Client → server: what the H menu's Hair page shows ({@link Info}). */
	public record Ask() implements CustomPacketPayload {
		public static final Type<Ask> TYPE = new Type<>(JaymosKingdoms.id("hair_ask"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Ask> CODEC = StreamCodec.unit(new Ask());

		@Override
		public Type<Ask> type() {
			return TYPE;
		}
	}

	/** Server → client: your hair's length (rows), how fast it grows (rows a day; 0: it doesn't), the tie, and days of dye left. */
	public record Info(float length, float rate, int tie, int dyeDays, boolean mca) implements CustomPacketPayload {
		public static final Type<Info> TYPE = new Type<>(JaymosKingdoms.id("hair_info"));
		public static final StreamCodec<RegistryFriendlyByteBuf, Info> CODEC = StreamCodec.composite(ByteBufCodecs.FLOAT, Info::length,
			ByteBufCodecs.FLOAT, Info::rate, ByteBufCodecs.VAR_INT, Info::tie, ByteBufCodecs.VAR_INT, Info::dyeDays, ByteBufCodecs.BOOL, Info::mca, Info::new);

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
		CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES).register(output -> {
			output.insertAfter(Items.SHEARS, SCISSORS);
			output.insertAfter(SCISSORS, HAIR_TIE);
		});
		PayloadTypeRegistry.serverboundPlay().register(Ask.TYPE, Ask.CODEC);
		PayloadTypeRegistry.clientboundPlay().register(Info.TYPE, Info.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Ask.TYPE, (payload, context) -> sendInfo(context.player()));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> loadConfig());
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			SESSIONS.clear();
			DYE_BEFORE.clear();
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % PLAYER_EVERY == 0 && McaCompat.LOADED) {
				for (ServerPlayer p : server.getPlayerList().getPlayers()) {
					step(p.level(), p);
				}
			}
		});
		UseItemCallback.EVENT.register((player, level, hand) -> {
			ItemStack stack = player.getItemInHand(hand);
			if (!McaCompat.LOADED || !(player instanceof ServerPlayer p) || !(level instanceof ServerLevel server)) {
				return InteractionResult.PASS;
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

	/** config/jaymoskingdoms/hair.json: {@code rows_per_day} and {@code dye_days}, written with the defaults if missing. */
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
			} else {
				Files.createDirectories(file.getParent());
				Files.writeString(file, "{\n  \"rows_per_day\": " + rowsPerDay + ",\n  \"dye_days\": " + dyeDays + "\n}\n");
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
		long now = level.getGameTime();
		float length = s.length();
		if (grows(who) && now > s.at()) {
			length = Math.min(cap(who, s), length + rowsPerDay * (now - s.at()) / (float)DAY);
		}
		s = s.grownTo(Math.max(length, s.length()), now);
		Integer dye = null;
		if (s.dye() != UNDYED && now - s.dyedAt() > dyeDays * DAY) {
			// the dye has washed out (an elder's grey comes back with OldAge's next look)
			if (McaHair.dye(who) == s.dye()) {
				dye = UNDYED;
			}
			s = s.withDye(UNDYED, 0L);
		}
		if (who instanceof ServerPlayer p && Boolean.TRUE.equals(p.getAttached(ROUGH))) {
			p.removeAttached(ROUGH);
			s = s.withLength(Math.max(s.length(), ROUGH_LENGTH));
		}
		show(who, s, dye);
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

	private static State fresh(ServerLevel level, String[] layers) {
		return new State(0.0F, level.getGameTime(), List.of(layers), List.of(layers), UNTIED, 0, UNDYED, 0L);
	}

	/** Their hair as {@code layers} shows it: that style, as long as it reaches (a dye of ours is kept). */
	private static State adopt(ServerLevel level, String[] layers, @Nullable State old) {
		String[] styled = new String[layers.length];
		for (int i = 0; i < layers.length; i++) {
			styled[i] = HairCuts.original(layers[i]);
		}
		int reach = reach(styled);
		float length = reach > 0 ? reach : styled[BANGS].isBlank() ? FRINGE - 1.0F : -1.0F;
		return new State(length, level.getGameTime(), List.of(styled), List.of(layers), UNTIED, 0,
			old == null ? UNDYED : old.dye(), old == null ? 0L : old.dyedAt());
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
		boolean bald = McaHair.man(who) && Math.floorMod(who.getUUID().getLeastSignificantBits(), BALD_ONE_IN) == 0
			&& s.styled(BACK).isBlank() && HairCuts.natural(s.styled(BASE)) == 0;
		return bald ? Math.min(0.0F, Math.max(s.length(), CROPPED)) : HairCuts.BODY_ROWS;
	}

	/** The layers MCA should show for {@code s}. */
	static String[] shown(State s, UUID who) {
		float l = s.length();
		int rows = l <= 0 ? 0 : Math.min(HairCuts.BODY_ROWS, (int)Math.floor(l));
		String[] out = new String[5];
		boolean tied = s.tie() != UNTIED && l >= TIE_LENGTH;
		out[BASE] = HairCuts.cut(s.styled(BASE), tied ? 0 : rows);
		out[BANGS] = l < FRINGE ? "" : s.styled(BANGS);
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
				default -> {
					out[BACK] = "";
					out[EXTRA] = BUN_EXTRA;
				}
			}
		}
		return out;
	}

	/** Saves {@code s} on {@code who} with what it shows, and has MCA show it (and {@code dye}, if not null) where it changed. */
	static void show(LivingEntity who, State s, @Nullable Integer dye) {
		String[] shown = shown(s, who.getUUID());
		String[] now = McaHair.layers(who);
		if (now != null && (!Arrays.equals(shown, now) || dye != null)) {
			McaHair.set(who, shown, dye);
		}
		who.setAttached(STATE, s.withShown(shown));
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
		player.getItemInHand(hand).hurtAndBreak(1, player, hand);
		player.getCooldowns().addCooldown(player.getItemInHand(hand), 10);
		ItemStack lock = Hair.lockOf(player.getUUID(), player.getName().getString());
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

	/** Sneaking with a comb in the air ({@code McaCombMixin}): the ties come out and back to {@code player}; true if any did. */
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
		if (s == null || !Arrays.equals(picked, s.styled().toArray(String[]::new)) && session == null) {
			s = adopt(editor.level(), picked, s);
		} else if (!Arrays.equals(picked, s.styled().toArray(String[]::new))) {
			s = s.withStyled(picked);
			if (session.kind() == Session.SALON && who == editor) {
				int reach = reach(picked);
				s = untied(who, s.withLength(Math.min(s.length(), reach > 0 ? reach : -1.0F)), true);
				HairSalon.charge(editor, session);
			}
		}
		Integer dye = null;
		if (session != null && dyeBefore != null && McaHair.dye(who) != dyeBefore) {
			dye = dyeBefore;
		}
		who.setAttached(STATE, s.withShown(now));
		show(who, s, dye);
	}

	// ---- the tailor's work (HairSalon) ---------------------------------------------------------------------------------

	/** A tailor trims {@code rows} off {@code player}'s hair (to no shorter than cropped). */
	static void trimBy(ServerPlayer player, float rows) {
		State s = state(player.level(), player);
		show(player, untied(player, s.withLength(Math.max(CROPPED, s.length() - rows)), false), null);
	}

	/** A tailor crops {@code player}'s hair close. */
	static void crop(ServerPlayer player) {
		State s = state(player.level(), player);
		show(player, untied(player, s.withLength(CROPPED), true), null);
	}

	/** A tailor dyes {@code player}'s hair {@code argb} (or washes a dye out: {@link #UNDYED}). */
	static void dye(ServerPlayer player, int argb) {
		State s = state(player.level(), player).withDye(argb, player.level().getGameTime());
		show(player, s, argb);
	}

	static float length(ServerPlayer player) {
		return McaHair.has(player) ? state(player.level(), player).length() : 0.0F;
	}

	// ---- starts and the H menu ----------------------------------------------------------------------------------------

	/** {@code player} starts the hard way ({@link LifeStory}): their hair is shaggy once they have a look of their own. */
	static void roughStart(ServerPlayer player, LifeStory.Start start) {
		if (start == LifeStory.Start.ROCK_BOTTOM || start == LifeStory.Start.SHIPWRECK || start == LifeStory.Start.BANISHED
			|| start == LifeStory.Start.CAST_OUT || start == LifeStory.Start.CHAINED) {
			player.setAttached(ROUGH, true);
		}
	}

	private static void sendInfo(ServerPlayer player) {
		boolean mca = McaCompat.LOADED && McaHair.has(player);
		State s = mca ? state(player.level(), player) : null;
		int dyeLeft = s == null || s.dye() == UNDYED ? 0
			: (int)Math.max(1, (dyeDays * DAY - (player.level().getGameTime() - s.dyedAt()) + DAY - 1) / DAY);
		ServerPlayNetworking.send(player, new Info(s == null ? 0.0F : s.length(), mca && grows(player) ? rowsPerDay : 0.0F,
			s == null ? UNTIED : s.tie(), dyeLeft, mca));
	}
}
