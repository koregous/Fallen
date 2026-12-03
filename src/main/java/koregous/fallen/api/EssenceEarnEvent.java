package koregous.fallen.api;

import koregous.fallen.model.Form;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.jetbrains.annotations.NotNull;

public final class EssenceEarnEvent extends Event implements Cancellable {
    private static final HandlerList HANDLERS = new HandlerList();
    private final Player player;
    private final Form form;
    private final String reason;
    private int amount;
    private boolean cancelled;

    public EssenceEarnEvent(Player player, Form form, int amount, String reason) {
        this.player = player;
        this.form = form;
        this.amount = amount;
        this.reason = reason;
    }

    public Player getPlayer() { return player; }
    public Form getForm() { return form; }
    public String getReason() { return reason; }
    public int getAmount() { return amount; }
    public void setAmount(int amount) { this.amount = amount; }
    @Override public boolean isCancelled() { return cancelled; }
    @Override public void setCancelled(boolean cancel) { this.cancelled = cancel; }
    @Override public @NotNull HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
