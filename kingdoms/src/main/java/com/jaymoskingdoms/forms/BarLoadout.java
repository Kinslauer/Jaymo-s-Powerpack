package com.jaymoskingdoms.forms;

import com.jaymoskingdoms.JaymosKingdoms;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;

/**
 * How a player arranged their skill bar: the order of its skills (spell ids, whatever gives them) and the ones they hid.
 * It only arranges what the bar would show; what a player may cast is still Spell Engine's and {@link FormSkills}' to say.
 * A skill never arranged comes after the arranged ones. Saved, kept through death, synced to its own player.
 * <p>
 * (picks page "Rebind and takedowns windows") A key put on the bar ({@link #addedOnly}) starts hidden: for those,
 * {@code hidden} lists the ones the player added instead ({@link #hides}), so the Skill Bar page's Show and Hide work alike.
 * <p>
 * {@code auto}: the keys combat mode has put on the bar for the player once (Andy, 2026-12-17: the first time you go into
 * combat mode your unlocked power keys are added, after what you arranged; {@code client/forms/CombatBar}). One listed
 * there is never put on again, so one the player hid stays hidden.
 */
public record BarLoadout(List<String> order, List<String> hidden, List<String> auto) {
	/** The most skills one arrangement holds, and the longest id in it. */
	static final int MOST = 256, ID_LENGTH = 128;
	public static final BarLoadout EMPTY = new BarLoadout(List.of(), List.of(), List.of());

	private static final Codec<BarLoadout> CODEC = RecordCodecBuilder.create(i -> i.group(
		Codec.STRING.listOf().optionalFieldOf("order", List.of()).forGetter(BarLoadout::order),
		Codec.STRING.listOf().optionalFieldOf("hidden", List.of()).forGetter(BarLoadout::hidden),
		Codec.STRING.listOf().optionalFieldOf("auto", List.of()).forGetter(BarLoadout::auto)
	).apply(i, BarLoadout::new));
	private static final StreamCodec<ByteBuf, List<String>> IDS = ByteBufCodecs.stringUtf8(ID_LENGTH).apply(ByteBufCodecs.list(MOST));
	private static final StreamCodec<ByteBuf, BarLoadout> STREAM_CODEC = StreamCodec.composite(
		IDS, BarLoadout::order, IDS, BarLoadout::hidden, IDS, BarLoadout::auto, BarLoadout::new);

	public static final AttachmentType<BarLoadout> LOADOUT = AttachmentRegistry.create(JaymosKingdoms.id("bar_loadout"),
		builder -> builder.persistent(CODEC).copyOnDeath().syncWith(STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Player → server: the bar as they arranged it. */
	public record Save(BarLoadout loadout) implements CustomPacketPayload {
		public static final Type<Save> TYPE = new Type<>(JaymosKingdoms.id("bar_loadout_save"));
		public static final StreamCodec<ByteBuf, Save> CODEC = STREAM_CODEC.map(Save::new, Save::loadout);

		@Override
		public Type<Save> type() {
			return TYPE;
		}
	}

	static void register() {
		PayloadTypeRegistry.serverboundPlay().register(Save.TYPE, Save.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(Save.TYPE, (payload, context) -> context.player().setAttached(LOADOUT,
			new BarLoadout(clean(payload.loadout().order()), clean(payload.loadout().hidden()), clean(payload.loadout().auto()))));
	}

	public static BarLoadout of(Player player) {
		return player.getAttachedOrElse(LOADOUT, EMPTY);
	}

	/** A copy fit to send or keep: real ids, each once, no more than fit. */
	public static List<String> clean(List<String> ids) {
		List<String> out = new ArrayList<>();
		for (String id : new LinkedHashSet<>(ids)) {
			if (out.size() < MOST && id.length() <= ID_LENGTH && Identifier.tryParse(id) != null) {
				out.add(id);
			}
		}
		return List.copyOf(out);
	}

	/** Whether skill {@code id} is one that stays off the bar till the player adds it: a key on the bar ({@code FormSkills#KEY_PREFIX}). */
	public static boolean addedOnly(String id) {
		return id.startsWith(JaymosKingdoms.MOD_ID + ":" + FormSkills.KEY_PREFIX);
	}

	/** Whether skill {@code id} is hidden: listed in {@code hidden}, or for one {@link #addedOnly}, not listed (not added yet). */
	public boolean hides(String id) {
		return this.hidden.contains(id) != addedOnly(id);
	}

	/** {@code skills} in this order, the hidden ones too. Skills never arranged keep their own order, last. */
	public <T> List<T> sorted(List<T> skills, Function<T, String> id) {
		List<T> out = new ArrayList<>(skills);
		out.sort(Comparator.comparingInt(s -> {
			int at = this.order.indexOf(id.apply(s));
			return at < 0 ? Integer.MAX_VALUE : at;
		}));
		return out;
	}

	/** {@code skills} as the bar shows them: in this order, without the hidden ones. */
	public <T> List<T> shown(List<T> skills, Function<T, String> id) {
		List<T> out = sorted(skills, id);
		out.removeIf(s -> hides(id.apply(s)));
		return out;
	}
}
