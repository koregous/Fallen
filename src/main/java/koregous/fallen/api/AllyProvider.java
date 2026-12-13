package koregous.fallen.api;

import org.bukkit.entity.Player;

/** Implement (e.g. in Realm) to say who counts as a friend for Hunter's Howl's buffs and heal share. Without one, see skills.hunters_howl.ally-fallback. */
public interface AllyProvider {
    boolean isAlly(Player caster, Player other);
}
