package com.jaymospowers.power.zfighter;

import com.jaymospowers.JaymosPowers;
import com.jaymospowers.core.fx.MagicFx;
import com.jaymospowers.core.wounds.Downed;
import com.jaymospowers.core.wounds.Karma;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * The Keeper's blessing as a scene (Z Fighter beat sheet L1). He turns to you and lays a hand on your head; a soft light
 * settles over you, a deep chime sounds, and your camera sits low and still, looking up at the two of you. Then he says
 * one line about the biggest thing you did in the last day ({@link #DEEDS}, biggest first): a tyrant beaten, someone
 * hurt, someone brought round, a lie told, a job done, or a quiet day. Gone more than {@link #BUSY_DAYS} days since his
 * last blessing, he says first that the wind said you were busy.
 * <p>
 * Deeds are kept as the game time each last happened ({@link #KEPT}): a tyrant from {@link ZFighterRaids#defeated}, a
 * job from {@link ZFighterSideQuests} paying, someone brought round from {@link Downed#BROUGHT_ROUND_LISTENERS}, someone
 * hurt from {@link Karma} going down by {@link #HURT_KARMA} or more at once, a lie from Jaymo's Kingdoms' tales (its
 * {@code PowersCompat.deed}).
 */
public final class ZFighterBlessing {
	/** The deeds he can name, biggest first. */
	static final String[] DEEDS = {"tyrant", "hurt", "saved", "lie", "job"};
	static final long DAY = 24000L;
	/** Days without a blessing before he notices. */
	static final long BUSY_DAYS = 2L;
	/** A drop in karma this big at once counts as hurting someone. */
	static final float HURT_KARMA = -2.0F;
	/** How long the camera sits low (ticks), and the wait before he speaks. */
	static final int SCENE_TICKS = 70, SPEAKS = 25, BUSY_GAP = 45;
	static final int LIGHT = 0xFFF2C8;
	/** (W5) The pale light of a cool blessing, the week after he names a selfish wish, and how many curt lines he has for it. */
	static final int COOL_LIGHT = 0xBFD4E6, COOL_LINES = 3;

	/** When each deed last happened (game time), by its name. */
	public static final AttachmentType<CompoundTag> KEPT = AttachmentRegistry.create(JaymosPowers.id("zfighter_deeds"),
		builder -> builder.persistent(CompoundTag.CODEC).copyOnDeath());

	private ZFighterBlessing() {
	}

	static void init() {
		Downed.BROUGHT_ROUND_LISTENERS.add((player, body) -> deed(player, "saved"));
		Karma.LISTENERS.add((player, by) -> {
			if (by <= HURT_KARMA) {
				deed(player, "hurt");
			}
		});
	}

	/** {@code player} did {@code kind} ({@link #DEEDS}) just now. Public for Jaymo's Kingdoms (a lie, from its tales). */
	public static void deed(ServerPlayer player, String kind) {
		CompoundTag tag = player.getAttached(KEPT);
		tag = tag == null ? new CompoundTag() : tag.copy();
		tag.putLong(kind, player.level().getGameTime());
		player.setAttached(KEPT, tag);
	}

	/** The biggest deed of {@code player}'s last day, or "quiet". */
	static String biggest(ServerPlayer player) {
		CompoundTag tag = player.getAttached(KEPT);
		long now = player.level().getGameTime();
		if (tag != null) {
			for (String kind : DEEDS) {
				long at = tag.getLongOr(kind, Long.MIN_VALUE / 2);
				if (now - at <= DAY) {
					return kind;
				}
			}
		}
		return "quiet";
	}

	/**
	 * (From {@link ZFighterSites}' blessing) The scene: his hand, the light, the chime, the low still camera, and his line
	 * about your day. {@code last}: when he last blessed you (game time), or null.
	 */
	static void scene(ServerPlayer player, @Nullable LivingEntity keeper, @Nullable Long last) {
		ServerLevel level = player.level();
		long now = level.getGameTime();
		Vec3 head = player.getEyePosition().add(0.0, 0.35, 0.0);
		// (W5) a selfish wish he hasn't named yet he names now, and for a week his blessings are cool: no hand on your head,
		// a pale light, a lower chime, a curt line in place of the one about your day
		String selfish = ZFighterDragonRise.nameSelfish(player);
		boolean cool = ZFighterDragonRise.cool(player);
		if (keeper != null) {
			Vec3 to = player.position().subtract(keeper.position());
			float yaw = (float)(Mth.atan2(to.z, to.x) * Mth.RAD_TO_DEG) - 90.0F;
			keeper.setYRot(yaw);
			keeper.setYBodyRot(yaw);
			keeper.setYHeadRot(yaw);
			if (!cool) {
				keeper.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, true);
			}
			// low by the two of them, to one side, looking up
			Vec3 mid = player.position().add(keeper.position()).scale(0.5);
			Vec3 flat = to.horizontal();
			Vec3 side = flat.lengthSqr() < 1.0E-4 ? new Vec3(1.0, 0.0, 0.0) : new Vec3(-flat.z, 0.0, flat.x).normalize();
			ZFighterScenes.low(player, mid.add(side.scale(2.4)).add(0.0, 0.3, 0.0), player, SCENE_TICKS);
		}
		if (!cool) {
			level.sendParticles(MagicFx.LIGHT, head.x, head.y, head.z, 14, 0.18, 0.08, 0.18, 0.005);
		}
		level.sendParticles(MagicFx.wisp(cool ? COOL_LIGHT : LIGHT, 1.0F), head.x, head.y - 0.3, head.z, cool ? 4 : 8, 0.3, 0.4, 0.3, 0.0);
		level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.BELL_RESONATE, SoundSource.PLAYERS, 0.8F, cool ? 0.4F : 0.5F);
		if (!cool) {
			level.playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.AMETHYST_BLOCK_RESONATE, SoundSource.PLAYERS, 1.0F, 0.6F);
		}
		boolean busy = last != null && now - last > BUSY_DAYS * DAY;
		Component deed = Component.translatable("bless.jaymospowers.deed." + biggest(player));
		if (selfish != null) {
			Component wish = Component.translatable("wish.jaymospowers.zfighter." + selfish);
			ZFighterSagaBeats.later(SPEAKS, () -> say(player, keeper, Component.translatable("bless.jaymospowers.selfish", wish)));
			ZFighterSagaBeats.later(SPEAKS + BUSY_GAP, () -> say(player, keeper, Component.translatable("bless.jaymospowers.selfish.after")));
		} else if (cool) {
			ZFighterSagaBeats.later(SPEAKS, () -> say(player, keeper, Component.translatable("bless.jaymospowers.cool." + player.getRandom().nextInt(COOL_LINES))));
		} else if (busy) {
			ZFighterSagaBeats.later(SPEAKS, () -> say(player, keeper, Component.translatable("bless.jaymospowers.busy")));
			ZFighterSagaBeats.later(SPEAKS + BUSY_GAP, () -> say(player, keeper, deed));
		} else {
			ZFighterSagaBeats.later(SPEAKS, () -> say(player, keeper, deed));
		}
	}

	private static void say(ServerPlayer player, @Nullable LivingEntity keeper, Component line) {
		if (player.isRemoved()) {
			return;
		}
		if (keeper != null && keeper.isAlive()) {
			ZFighterTales.tell(player, keeper, line);
		} else {
			player.sendSystemMessage(line);
		}
	}
}
