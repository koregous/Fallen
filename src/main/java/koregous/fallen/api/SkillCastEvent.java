package koregous.fallen.api;

import koregous.fallen.model.Skill;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class SkillCastEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final Skill skill;
    private final int tier;
    private boolean cancelled;

    public SkillCastEvent(Player player, Skill skill, int tier) {
        this.player = player;
        this.skill = skill;
        this.tier = tier;
    }

    public Player getPlayer() { return player; }
    public Skill getSkill() { return skill; }
    public int getTier() { return tier; }
    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }
    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
