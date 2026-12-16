package koregous.fallen.ui;

import koregous.fallen.FallenPlugin;
import koregous.fallen.config.Msg;
import koregous.fallen.model.Form;
import koregous.fallen.model.PlayerData;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;

/**
 * Paper Dialog API version of the dusk choice. If this file fails to compile on your Paper build,
 * simply delete it: ChoiceUi loads it by reflection and falls back to chat buttons.
 */
@SuppressWarnings("UnstableApiUsage")
public final class DialogChoiceUi implements ChoiceUi.View {
    private final FallenPlugin plugin;

    public DialogChoiceUi(FallenPlugin plugin) { this.plugin = plugin; }

    @Override
    public void show(Player p, boolean first) {
        MiniMessage mm = MiniMessage.miniMessage();
        var cfg = plugin.getConfig();

        boolean perm = plugin.forms().permanent();
        List<DialogBody> body = new ArrayList<>();
        String intro = perm ? cfg.getString("messages.dialog-first-perm") // one-argument lookup: built-in fallback
                : cfg.getString(first ? "messages.dialog-first" : "messages.dialog-ask", "");
        body.add(DialogBody.plainMessage(Component.text(intro == null ? "" : intro)));
        // One line of body text: each button carries the form's name and role, the long description is its tooltip

        PlayerData d = plugin.store().get(p);
        if (perm) {
            // Permanent mode shows the whole roster: forms the player does not own yet are plain text lines
            // (not buttons) with their role and price. They are unlocked in the Forms screen.
            for (Form f : Form.monsters()) {
                if (!plugin.unlocks().available(d, f)) body.add(DialogBody.plainMessage(lockedLine(f)));
            }
        }

        List<ActionButton> buttons = new ArrayList<>();
        for (Form f : Form.monsters()) addButton(buttons, p, first, perm, f, f.color());
        addButton(buttons, p, first, perm, Form.HUMAN, NamedTextColor.GRAY);

        Component title = mm.deserialize(cfg.getString("messages.welcome-title", "Night falls"));
        Dialog dialog = Dialog.create(b -> b.empty()
                .base(DialogBase.builder(title)
                        .canCloseWithEscape(true)
                        .afterAction(DialogBase.DialogAfterAction.CLOSE)
                        .body(body)
                        .build())
                .type(DialogType.multiAction(buttons).columns(1).build()));
        p.showDialog(dialog);
        // the controls are shown once, as their own message, instead of padding the dialog
        if (first) p.sendMessage(Component.text(cfg.getString("messages.dialog-controls", ""), NamedTextColor.GRAY));
    }

    /** "Wraith (Assassin): 90 Essence. Unlock it in /forms." for a form the player does not own (permanent mode). */
    private Component lockedLine(Form f) {
        String role = plugin.getConfig().getString("messages.dialog-role-" + f.id(), "");
        return plugin.msg().raw("dialog-locked-perm", Msg.form(f), Msg.t("role", role), Msg.n("cost", plugin.unlocks().cost(f)));
    }

    /**
     * Night mode lists every form (locked ones as "Unlock" buttons). Permanent mode makes a button for each form
     * the player owns (the locked ones are text lines, see {@link #lockedLine}), and "Become human" only when this
     * is not the free first choice.
     */
    private void addButton(List<ActionButton> buttons, Player p, boolean first, boolean perm,
                           Form f, TextColor color) {
        if (perm && (f == Form.HUMAN ? first : !plugin.unlocks().available(plugin.store().get(p), f))) return;
        buttons.add(button(p, f, label(f, perm), color));
    }

    /** "Wraith · Assassin": the form and its one-word role (messages.dialog-role-<id>). */
    private String label(Form f, boolean perm) {
        if (f == Form.HUMAN) return perm ? "Become human" : "Stay human tonight";
        String role = plugin.getConfig().getString("messages.dialog-role-" + f.id(), "");
        return role.isEmpty() ? f.display() : f.display() + " \u00b7 " + role;
    }

    private ActionButton button(Player p, Form f, String label, TextColor color) {
        boolean perm = plugin.forms().permanent();
        boolean locked = !perm && f.isMonster() && !plugin.unlocks().owns(plugin.store().get(p), f);
        Component text = Component.text(
                locked ? "Unlock " + f.display() + " (" + plugin.unlocks().cost(f) + " Essence)" : label, color);
        String status;
        if (perm) {
            status = plugin.forms().firstChoicePending(plugin.store().get(p))
                    ? "Your first choice is free"
                    : f.isMonster() ? "Costs " + plugin.switches().cost(f) + " Essence to change into" : "Free to change into";
        } else {
            status = locked ? "Paid with Essence earned as a form you already have"
                    : f.isMonster() ? "Transform until dawn" : "Skip tonight";
        }
        String description = f.isMonster() ? plugin.getConfig().getString("messages.dialog-" + f.id(), "") : "";
        Component tip = description.isEmpty()
                ? Component.text(status)
                : Component.text(description).append(Component.newline()).append(Component.newline())
                        .append(Component.text(status, NamedTextColor.GRAY));
        return ActionButton.create(
                text,
                tip,
                220,
                DialogAction.customClick((view, audience) ->
                        Bukkit.getScheduler().runTask(plugin, () -> {
                            if (!p.isOnline()) return;
                            p.closeDialog();
                            if (locked) plugin.forms().unlock(p, f);
                            else plugin.forms().choose(p, f);
                        }), ClickCallback.Options.builder().build()));
    }
}
