package com.jaymoskingdoms;

import com.jaymoskingdoms.player.skills.Feats;
import com.jaymoskingdoms.player.skills.Paths;
import com.jaymoskingdoms.player.skills.Skills;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Andy, 2026-12-03: "can we add a command to restore a dead character? this smp isnt intended to be hardcore, but deaths will
 * be final. this will be for testing." Jaymo's Powers keeps each character whose life ends (its dead characters, read only by
 * the ops' {@code /deadcharacters} command) and calls this (reflection) for what Kingdoms keeps of the player outside their own
 * marks, which a new life ({@link LifeStory#reincarnateAnew}) wipes or turns:
 * <ul>
 * <li>MCA's look, name and gender ({@link McaBridge#kept}), and their last rebirth, which villagers away forget on loading;</li>
 * <li>how many lives they have had (villagers' and folk's memories are of one life, {@link Recollections#LIVES}), when their last
 * life ended for the animals ({@link ForgottenLives#ENDED}) and for the companions ({@link Masterless#FORSAKEN});</li>
 * <li>where their story started them ({@link LifeStory#BORN}), and their balances and loans at the banks ({@link Banks},
 * {@link CityBank}).</li>
 * </ul>
 * Brought back, the overworld's books go back to the old life's, so everyone and everything still away remembers it when they
 * load. Those about at the rebirth forgot it at once (villagers' hearts, animals gone wild, companions lost, a party left), and
 * that stays. What an heir was paid stays theirs.
 */
public final class KeptLives {
	private KeptLives() {
	}

	/** What Kingdoms keeps of {@code player}'s character as it ends (before the new life wipes it). Called by Jaymo's Powers. */
	public static CompoundTag keep(ServerPlayer player) {
		MinecraftServer server = player.level().getServer();
		ServerLevel over = server.overworld();
		UUID id = player.getUUID();
		CompoundTag out = new CompoundTag();
		Integer lives = over.getAttachedOrElse(Recollections.LIVES, Map.of()).get(id);
		if (lives != null) {
			out.putInt("lives", lives);
		}
		Long ended = over.getAttachedOrElse(ForgottenLives.ENDED, Map.of()).get(id);
		if (ended != null) {
			out.putLong("ended", ended);
		}
		Long forsaken = over.getAttachedOrElse(Masterless.FORSAKEN, Map.of()).get(id.toString());
		if (forsaken != null) {
			out.putLong("forsaken", forsaken);
		}
		LifeStory.Born born = over.getAttachedOrElse(LifeStory.BORN, Map.of()).get(id.toString());
		if (born != null) {
			LifeStory.Born.CODEC.encodeStart(NbtOps.INSTANCE, born).result().ifPresent(tag -> out.put("born", tag));
		}
		out.put("banks", Banks.kept(server, id));
		out.put("city_bank", CityBank.kept(server, id));
		if (McaCompat.LOADED) {
			try {
				out.put("mca", McaBridge.kept(player));
			} catch (RuntimeException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't keep {}'s MCA look for a restore", player.getScoreboardName(), e);
			}
		}
		// (what they did will be a tale once the new life begins)
		PastLives.lifeEnds(player);
		out.putString("name", Identities.trueName(player).getString());
		return out;
	}

	/**
	 * An op restores {@code player}'s old character: Jaymo's Powers has put their own marks back already; here what
	 * {@link #keep} took goes back, the new life's story stops whatever it was still doing for them, and the perks that work
	 * through the body are put on as the old life had them. Called by Jaymo's Powers.
	 */
	public static void bringBack(ServerPlayer player, CompoundTag kept) {
		MinecraftServer server = player.level().getServer();
		ServerLevel over = server.overworld();
		UUID id = player.getUUID();
		putBack(over, Recollections.LIVES, id, kept.contains("lives") ? kept.getIntOr("lives", 0) : null);
		putBack(over, ForgottenLives.ENDED, id, kept.contains("ended") ? kept.getLongOr("ended", 0L) : null);
		putBack(over, Masterless.FORSAKEN, id.toString(), kept.contains("forsaken") ? kept.getLongOr("forsaken", 0L) : null);
		Tag born = kept.get("born");
		putBack(over, LifeStory.BORN, id.toString(), born == null ? null : LifeStory.Born.CODEC.parse(NbtOps.INSTANCE, born).result().orElse(null));
		Banks.bringBack(server, id, kept.getCompoundOrEmpty("banks"));
		CityBank.bringBack(server, id, kept.getCompoundOrEmpty("city_bank"));
		if (McaCompat.LOADED && kept.contains("mca")) {
			try {
				McaBridge.bringBack(player, kept.getCompoundOrEmpty("mca"));
			} catch (RuntimeException | LinkageError e) {
				JaymosKingdoms.LOGGER.warn("Couldn't bring back {}'s MCA look", player.getScoreboardName(), e);
			}
		}
		PastLives.broughtBack(player);
		// (the old life's own map went when it ended: the one the new life had goes too, as that life is over)
		LifeMarks.lifeChanged(player);
		LifeStory.lifeRestored(player);
		Skills.refresh(player);
		Feats.attributes(player);
		Paths.attributes(player);
	}

	/** {@code key}'s entry in the overworld's {@code books} becomes {@code value} (null: gone). */
	private static <K, V> void putBack(ServerLevel over, AttachmentType<Map<K, V>> books, K key, V value) {
		Map<K, V> all = new HashMap<>(over.getAttachedOrElse(books, Map.of()));
		if (value == null) {
			all.remove(key);
		} else {
			all.put(key, value);
		}
		over.setAttached(books, Map.copyOf(all));
	}
}
